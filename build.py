# -*- coding: utf-8 -*-
"""藏页 CangYe —— APK 构建脚本

不依赖 Gradle：aapt2 编译资源 -> javac 编译 -> d8 生成 dex -> zipalign 对齐 -> apksigner 签名。

用法:
    python build.py            # 构建 APK 到 dist/
    python build.py install    # 构建并用 adb 覆盖安装到已连接设备

环境要求:
    - JDK 11+（优先读 JAVA_HOME，否则找 Android Studio 自带的 jbr）
    - Android SDK，需 build-tools + platform（优先读 ANDROID_HOME / local.properties）
"""
import os
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent
APP_NAME = "CangYe"
VERSION = "0.4.4"
VERSION_CODE = "12"
MIN_SDK = "26"
TARGET_SDK = "34"

KS = ROOT / "keystore" / "webnest.jks"
KS_PASS = "webnest2026"
KS_ALIAS = "webnest"


def first_existing(paths):
    for p in paths:
        if not p:
            continue
        path = Path(p)
        if path.exists():
            return path
    return None


def find_jdk():
    env = os.environ.get("JAVA_HOME")
    cand = first_existing([
        env,
        r"D:/Tools/Android_Studio/jbr",
        r"C:/Program Files/Android/Android Studio/jbr",
        r"C:/Program Files/Java/jdk-21",
        r"C:/Program Files/Java/jdk-17",
    ])
    if cand and (cand / "bin" / "javac.exe").exists():
        return cand
    javac = shutil.which("javac")
    if javac:
        return Path(javac).resolve().parent.parent
    sys.exit("找不到 JDK：请设置 JAVA_HOME 指向 JDK 11+")


def find_sdk():
    local = ROOT / "local.properties"
    sdk_dir = None
    if local.exists():
        for line in local.read_text(encoding="utf-8", errors="replace").splitlines():
            if line.strip().startswith("sdk.dir="):
                sdk_dir = line.split("=", 1)[1].strip()
    cand = first_existing([
        sdk_dir,
        os.environ.get("ANDROID_HOME"),
        os.environ.get("ANDROID_SDK_ROOT"),
        r"D:/Tools/Android_Studio_SDK",
        str(Path.home() / "AppData" / "Local" / "Android" / "Sdk"),
        r"C:/Android/Sdk",
    ])
    if not cand:
        sys.exit("找不到 Android SDK：请设置 ANDROID_HOME 或在 local.properties 写 sdk.dir")
    return cand


def newest_dir(parent):
    if not parent.exists():
        return None
    if parent.name.startswith("android-"):
        return parent
    items = sorted([p for p in parent.iterdir() if p.is_dir()], key=lambda p: p.name)
    return items[-1] if items else None


def resolve_toolchain():
    jdk = find_jdk()
    sdk = find_sdk()

    bt = newest_dir(sdk / "build-tools")
    if not bt or not (bt / "aapt2.exe").exists():
        sys.exit("Android SDK 缺少 build-tools")

    platforms = [p for p in (sdk / "platforms").iterdir()
                 if (p / "android.jar").exists()] if (sdk / "platforms").exists() else []
    if not platforms:
        sys.exit("Android SDK 缺少 platform（android.jar）")
    platforms.sort(key=lambda p: p.name)
    android_jar = platforms[-1] / "android.jar"
    return jdk, sdk, bt, android_jar


JDK, SDK, BT, ANDROID_JAR = resolve_toolchain()

BUILD = ROOT / "build"
DIST = ROOT / "dist"

ENV = dict(os.environ)
ENV["JAVA_HOME"] = str(JDK)
ENV["PATH"] = str(JDK / "bin") + os.pathsep + str(BT) + os.pathsep + ENV.get("PATH", "")


def run(cmd, cwd=None):
    printable = " ".join(str(c) for c in cmd)
    print(">> " + (printable if len(printable) < 180 else printable[:177] + "..."))
    p = subprocess.run([str(c) for c in cmd], cwd=str(cwd or ROOT), env=ENV,
                       capture_output=True, text=True, encoding="utf-8", errors="replace")
    out = (p.stdout or "") + (p.stderr or "")
    if p.returncode != 0:
        print(out)
        sys.exit("构建失败: %s" % cmd[0])
    if out.strip():
        print(out.strip()[:1500])
    return out


def build():
    print("JDK   : %s" % JDK)
    print("SDK   : %s" % SDK)
    print("BT    : %s" % BT.name)

    for d in (BUILD, DIST):
        d.mkdir(parents=True, exist_ok=True)
    res_zip = BUILD / "res.zip"
    base_apk = BUILD / "base.apk"
    for f in (res_zip, base_apk):
        if f.exists():
            f.unlink()

    print("== 1/7 编译资源")
    run([BT / "aapt2.exe", "compile", "--dir", ROOT / "res", "-o", res_zip])

    print("== 2/7 链接资源与清单")
    gen = BUILD / "gen"
    if gen.exists():
        shutil.rmtree(gen, ignore_errors=True)
    gen.mkdir(parents=True, exist_ok=True)
    run([BT / "aapt2.exe", "link",
         "-o", base_apk,
         "-I", ANDROID_JAR,
         "--manifest", ROOT / "AndroidManifest.xml",
         "--java", gen,
         "--min-sdk-version", MIN_SDK,
         "--target-sdk-version", TARGET_SDK,
         "--version-code", VERSION_CODE,
         "--version-name", VERSION,
         "--auto-add-overlay",
         res_zip])

    print("== 3/7 编译 Java")
    classes = BUILD / "classes"
    if classes.exists():
        shutil.rmtree(classes, ignore_errors=True)
    classes.mkdir(parents=True, exist_ok=True)
    sources = sorted(str(p) for p in (ROOT / "java").rglob("*.java"))
    sources += sorted(str(p) for p in gen.rglob("*.java"))
    run([JDK / "bin" / "javac.exe", "-encoding", "UTF-8", "-source", "8", "-target", "8",
         "-nowarn", "-classpath", ANDROID_JAR, "-d", classes] + sources)

    print("== 4/7 生成 dex")
    jar = BUILD / "classes.jar"
    if jar.exists():
        jar.unlink()
    run([JDK / "bin" / "jar.exe", "cf", jar, "-C", classes, "."])
    dexdir = BUILD / "dex"
    if dexdir.exists():
        shutil.rmtree(dexdir, ignore_errors=True)
    dexdir.mkdir(parents=True, exist_ok=True)
    run([BT / "d8.bat", "--lib", ANDROID_JAR, "--min-api", MIN_SDK, "--output", dexdir, jar])

    print("== 5/7 打包")
    unsigned = BUILD / "unsigned.apk"
    if unsigned.exists():
        unsigned.unlink()
    with zipfile.ZipFile(base_apk, "r") as zin, \
            zipfile.ZipFile(unsigned, "w", zipfile.ZIP_DEFLATED) as zout:
        for item in zin.infolist():
            if item.filename == "classes.dex":
                continue
            zout.writestr(item, zin.read(item.filename))
        zout.write(dexdir / "classes.dex", "classes.dex")

    print("== 6/7 对齐")
    aligned = BUILD / "aligned.apk"
    if aligned.exists():
        aligned.unlink()
    run([BT / "zipalign.exe", "-f", "4", unsigned, aligned])

    print("== 7/7 签名")
    if not KS.exists():
        KS.parent.mkdir(parents=True, exist_ok=True)
        print("   keystore 不存在，生成新签名证书")
        run([JDK / "bin" / "keytool.exe", "-genkeypair", "-v",
             "-keystore", KS, "-alias", KS_ALIAS, "-keyalg", "RSA", "-keysize", "2048",
             "-validity", "10000", "-storepass", KS_PASS, "-keypass", KS_PASS,
             "-dname", "CN=CangYe,OU=Dev,O=CangYe,L=Shenzhen,ST=Guangdong,C=CN"])
    out_apk = DIST / ("%s-v%s.apk" % (APP_NAME, VERSION))
    if out_apk.exists():
        out_apk.unlink()
    run([BT / "apksigner.bat", "sign",
         "--ks", KS, "--ks-key-alias", KS_ALIAS,
         "--ks-pass", "pass:" + KS_PASS, "--key-pass", "pass:" + KS_PASS,
         "--out", out_apk, aligned])
    run([BT / "apksigner.bat", "verify", "%s" % out_apk])

    print("\n构建完成: %s (%.1f KB)" % (out_apk, out_apk.stat().st_size / 1024.0))
    return out_apk


def adb_install(apk):
    adb = SDK / "platform-tools" / "adb.exe"
    if not adb.exists():
        adb = Path("adb")
    run([adb, "install", "-r", apk])


if __name__ == "__main__":
    apk_path = build()
    if len(sys.argv) > 1 and sys.argv[1] == "install":
        adb_install(apk_path)
