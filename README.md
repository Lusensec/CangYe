# 藏页 CangYe

> 一个「只存页面、不做搜索」的 Android 浏览器。

[English](README.en.md) | 简体中文

把想反复看的网页存成卡片，点一下直接进页面。没有地址栏、没有搜索框、没有首页推荐流。

<p align="center">
  <img src="docs/icon-preview.png" width="120" alt="藏页图标" onerror="this.style.display='none'">
</p>

## 它要解决的问题

普通浏览器是「先想搜什么」，藏页是「我想回那个页面」。

日报、文档、教程、看板、后台系统——这些东西你每天都要开，但它们不值得每次从地址栏开始敲。藏页把它们的入口固定在首屏，用起来像一个只属于你的 App 抽屉。

## 功能

- **保存网页**：粘贴网址即存，自动抓取页面标题和站点图标
- **分组与过滤**：自定义分组（阅读 / 工具 / 工作…），按标题、网址、分组实时筛选
- **拖动排序**：长按卡片拖动，目标位置高亮 + 松手震动反馈，拖到边缘自动滚动；也可在 `⋮` 菜单里上移/下移一位
- **沉浸浏览**：点卡片直接进网页，无地址栏；返回键逐级后退，连点回到列表
- **纯本地**：数据存在 App 私有目录，不联网上传、不需要账号
- **导入导出**：一键导出 JSON 备份，换手机靠它迁移
- **深色界面**：默认深色，晚上看不刺眼

## 安装

前往 [Releases](https://github.com/Lusensec/CangYe/releases) 下载最新的 `CangYe-vX.Y.Z.apk`，在手机上允许「安装未知来源应用」即可。

- 最低支持 Android 8.0（API 26）
- 体积约 50 KB，无第三方依赖、无广告、无统计上报

## 自行构建

不依赖 Gradle，直接调 aapt2 / javac / d8 / apksigner 完成构建。

```bash
python build.py          # 构建，输出到 dist/
python build.py install  # 构建并用 adb 覆盖安装到已连接设备
```

环境要求：

| 依赖 | 说明 |
| --- | --- |
| Python 3.8+ | 跑构建脚本 |
| JDK 11+ | 读 `JAVA_HOME`，否则自动探测 Android Studio 自带的 `jbr` |
| Android SDK | 需 `build-tools` 与 `platforms`，读 `ANDROID_HOME` 或 `local.properties` 的 `sdk.dir` |

构建链路：`aapt2 compile` → `aapt2 link` → `javac` → `d8` → 打包注入 `classes.dex` → `zipalign` → `apksigner`。整个过程约 10 秒，不需要联网拉依赖。

## 项目结构

```
AndroidManifest.xml
res/
  layout/          首页、列表项、浏览页、编辑弹窗
  drawable/        背景、图标、自适应启动图标
  values/          颜色、字符串、主题
java/com/webnest/app/
  MainActivity.java   首页：卡片列表 / 分组 chips / 搜索 / 拖拽排序 / 导入导出
  WebActivity.java    浏览页：无地址栏 WebView、进度条、返回键接管
  LinkStore.java      本地 JSON 仓库（tmp + rename 原子写入）
  LinkAdapter.java    列表适配器（图标异步加载 + 复用）
  IconLoader.java     favicon 异步加载，内存 LRU + 磁盘缓存
  Util.java           URL 归一化、标题抓取、favicon、剪贴板、外链
build.py              构建脚本（工具链自动探测）
```

## 数据与隐私

所有收藏保存在 App 私有目录的 `webnest_links.json`，不需要账号、不上传。唯一的网络请求是：添加网页时抓取你指定的那个站点的标题与 favicon。

## 版本

最新版本见 [Releases](https://github.com/Lusensec/CangYe/releases)。App 首页标题旁显示版本号，与 Release tag 一致。

## 签名说明

仓库**不包含**签名证书（`keystore/` 已在 `.gitignore` 中）。自行构建时脚本会自动生成 `keystore/webnest.jks`。若要让自己的构建产物能覆盖安装官方 APK，需要同一份证书。

## License

[MIT](LICENSE)
