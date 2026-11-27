package com.webnest.app;

import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * 版本检查与更新下载。
 *
 * 直连 GitHub 的 releases/latest 接口（不用 GraphQL，未登录也能读），
 * 下载交给系统 DownloadManager：免自写进度条、断点续传由系统负责、通知栏自带进度。
 * 整个模块不引第三方库。
 */
public final class Updater {

    private static final String API =
            "https://api.github.com/repos/Lusensec/CangYe/releases/latest";
    private static final String RELEASES_PAGE =
            "https://github.com/Lusensec/CangYe/releases/latest";

    /** 一次 release 里我们关心的字段。 */
    public static class Release {
        public String tag = "";
        public String name = "";
        public String notes = "";
        /** 没有 APK 附件时为 null。 */
        public String apkUrl;
        public String apkName = "CangYe.apk";
        public long apkSize;
        public int[] version = new int[]{0, 0, 0};
        public String versionText = "";
    }

    /** 结果回调，永远在主线程。error 非空表示失败，此时 release 为 null。 */
    public interface Callback {
        void onResult(Release release, String error);
    }

    private Updater() {
    }

    public static String releasesPage() {
        return RELEASES_PAGE;
    }

    // ---------------- 检查 ----------------

    public static void check(final Callback cb) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                Release rel = null;
                String error = null;
                HttpURLConnection conn = null;
                try {
                    conn = (HttpURLConnection) new URL(API).openConnection();
                    conn.setConnectTimeout(8000);
                    conn.setReadTimeout(8000);
                    conn.setInstanceFollowRedirects(true);
                    // GitHub 要求带 UA，否则直接 403
                    conn.setRequestProperty("User-Agent", "CangYe-Android");
                    conn.setRequestProperty("Accept", "application/vnd.github+json");
                    int code = conn.getResponseCode();
                    if (code == 403 || code == 429) {
                        error = "请求过于频繁，请稍后再试";
                    } else if (code == 404) {
                        error = "仓库里还没有已发布的版本";
                    } else if (code != 200) {
                        error = "服务器返回 " + code;
                    } else {
                        rel = parse(read(conn.getInputStream()));
                        if (rel == null) error = "返回内容无法解析";
                    }
                } catch (Exception e) {
                    error = "连不上 GitHub，请检查网络或代理";
                } finally {
                    if (conn != null) conn.disconnect();
                }
                final Release r = rel;
                final String err = error;
                new Handler(Looper.getMainLooper()).post(new Runnable() {
                    @Override
                    public void run() {
                        cb.onResult(r, err);
                    }
                });
            }
        }).start();
    }

    private static Release parse(String json) {
        if (json == null) return null;
        try {
            JSONObject o = new JSONObject(json);
            Release r = new Release();
            r.tag = o.optString("tag_name", "");
            r.name = o.optString("name", r.tag);
            r.notes = o.optString("body", "");
            r.versionText = r.tag.startsWith("v") || r.tag.startsWith("V")
                    ? r.tag.substring(1) : r.tag;
            r.version = parseVersion(r.versionText);
            JSONArray assets = o.optJSONArray("assets");
            if (assets != null) {
                for (int i = 0; i < assets.length(); i++) {
                    JSONObject a = assets.optJSONObject(i);
                    if (a == null) continue;
                    String n = a.optString("name", "");
                    if (!n.toLowerCase().endsWith(".apk")) continue;
                    r.apkUrl = a.optString("browser_download_url", null);
                    r.apkName = n;
                    r.apkSize = a.optLong("size", 0);
                    break;
                }
            }
            return r;
        } catch (Exception e) {
            return null;
        }
    }

    /** "v0.4.0" / "0.4.0-beta" → {0,4,0}，缺失段补 0。 */
    public static int[] parseVersion(String v) {
        int[] out = new int[]{0, 0, 0};
        if (v == null) return out;
        String s = v.trim();
        if (s.startsWith("v") || s.startsWith("V")) s = s.substring(1);
        int cut = s.indexOf('-');
        if (cut > 0) s = s.substring(0, cut);
        String[] parts = s.split("\\.");
        for (int i = 0; i < out.length && i < parts.length; i++) {
            try {
                out[i] = Integer.parseInt(parts[i].trim());
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    /** remote 比 local 新则为 true。 */
    public static boolean isNewer(int[] remote, int[] local) {
        for (int i = 0; i < 3; i++) {
            int a = i < remote.length ? remote[i] : 0;
            int b = i < local.length ? local[i] : 0;
            if (a != b) return a > b;
        }
        return false;
    }

    // ---------------- 下载与安装 ----------------

    /** 入队下载，返回 downloadId，失败返回 -1。 */
    public static long download(Context ctx, Release rel) {
        if (rel == null || rel.apkUrl == null) return -1;
        try {
            DownloadManager dm =
                    (DownloadManager) ctx.getSystemService(Context.DOWNLOAD_SERVICE);
            if (dm == null) return -1;
            String name = (rel.apkName == null || rel.apkName.isEmpty())
                    ? "CangYe.apk" : rel.apkName;
            DownloadManager.Request req = new DownloadManager.Request(Uri.parse(rel.apkUrl));
            req.setTitle("藏页 " + rel.versionText);
            req.setDescription("正在下载更新");
            req.setMimeType("application/vnd.android.package-archive");
            req.setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            // 公共下载目录：不需要 FileProvider，系统安装器能直接读
            req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
            req.setAllowedOverMetered(true);
            req.setAllowedOverRoaming(true);
            return dm.enqueue(req);
        } catch (Exception e) {
            return -1;
        }
    }

    /** 调起系统安装器装已下载的 APK。 */
    public static boolean install(Context ctx, long downloadId) {
        try {
            DownloadManager dm =
                    (DownloadManager) ctx.getSystemService(Context.DOWNLOAD_SERVICE);
            if (dm == null) return false;
            Uri uri = dm.getUriForDownloadedFile(downloadId);
            if (uri == null) return false;
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            ctx.startActivity(i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** 系统是否允许我们拉起安装器（Android 8+ 需要用户在设置里放行）。 */
    public static boolean canInstall(Context ctx) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true;
        try {
            return ctx.getPackageManager().canRequestPackageInstalls();
        } catch (Exception e) {
            return true;
        }
    }

    public static void openInstallSettings(Context ctx) {
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + ctx.getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Exception ignored) {
        }
    }

    // ---------------- 工具 ----------------

    /** 把 release 正文的 markdown 压成对话框里能看的纯文本。 */
    public static String plainNotes(String md) {
        if (md == null) return "";
        String[] lines = md.replace("\r\n", "\n").split("\n");
        StringBuilder sb = new StringBuilder();
        for (String raw : lines) {
            String line = raw.trim();
            if (line.startsWith("```")) continue;
            if (line.matches("^\\|?[\\s:\\-|]+\\|?$")) continue;
            if (line.startsWith("|")) {
                line = line.replace("|", " ").replaceAll("\\s+", " ").trim();
                if (line.isEmpty()) continue;
            }
            boolean heading = line.startsWith("#");
            if (heading) line = line.replaceAll("^#+\\s*", "");
            line = line.replace("**", "").replace("`", "");
            if (line.startsWith("- ")) line = "· " + line.substring(2);
            if (heading && sb.length() > 0) sb.append('\n');
            sb.append(line).append('\n');
            if (heading) sb.append('\n');
        }
        String out = sb.toString().replaceAll("\n{3,}", "\n\n").trim();
        return out.length() > 2400 ? out.substring(0, 2400) + "\n…" : out;
    }

    public static String sizeText(long bytes) {
        if (bytes <= 0) return "";
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return (bytes / 1024) + " KB";
        return String.format(java.util.Locale.US, "%.1f MB", bytes / 1048576.0);
    }

    private static String read(InputStream in) {
        if (in == null) return null;
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            in.close();
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }
}
