package com.webnest.app;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.net.Uri;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Util {

    private static final String UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/122.0 Mobile Safari/537.36";

    private static final int[] LETTER_COLORS = {
            0xFF4C8DFF, 0xFF22C1A8, 0xFFF5A623, 0xFFE0567B,
            0xFF8E7BFF, 0xFF36B37E, 0xFF4DD0E1, 0xFFFF8A65
    };

    private Util() {
    }

    /** 补全协议，非法则返回 null。 */
    public static String normalizeUrl(String input) {
        if (input == null) return null;
        String s = input.trim();
        if (s.isEmpty()) return null;
        if (s.startsWith("//")) s = "https:" + s;
        if (!s.matches("(?i)^[a-z][a-z0-9+.\\-]*://.*")) {
            s = "https://" + s;
        }
        try {
            URL u = new URL(s);
            String host = u.getHost();
            if (host == null || host.isEmpty()) return null;
            if (!host.contains(".") && !"localhost".equals(host)) return null;
            return s;
        } catch (Exception e) {
            return null;
        }
    }

    public static String domain(String url) {
        String n = normalizeUrl(url);
        if (n == null) return url == null ? "" : url;
        try {
            String h = new URL(n).getHost();
            if (h == null) return "";
            return h.startsWith("www.") ? h.substring(4) : h;
        } catch (Exception e) {
            return "";
        }
    }

    public static String md5(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] d = md.digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) {
                String h = Integer.toHexString(b & 0xFF);
                if (h.length() == 1) sb.append('0');
                sb.append(h);
            }
            return sb.toString();
        } catch (Exception e) {
            return String.valueOf(s.hashCode());
        }
    }

    /** 抓取网页标题，失败返回 null。 */
    public static String fetchTitle(String rawUrl) {
        String url = normalizeUrl(rawUrl);
        if (url == null) return null;
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(7000);
            conn.setReadTimeout(7000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", UA);
            conn.setRequestProperty("Accept", "text/html,application/xhtml+xml,*/*");
            conn.connect();
            String ct = conn.getContentType();
            byte[] bytes = readUpTo(conn.getInputStream(), 300 * 1024);
            if (bytes == null || bytes.length == 0) return null;

            String enc = charsetOf(ct);
            if (enc == null) {
                String head = new String(bytes, 0, Math.min(bytes.length, 4096), StandardCharsets.ISO_8859_1);
                enc = detectMetaCharset(head);
            }
            if (enc == null) enc = "UTF-8";
            String html;
            try {
                html = new String(bytes, enc);
            } catch (Exception e) {
                html = new String(bytes, StandardCharsets.UTF_8);
            }
            Matcher m = Pattern.compile("<title[^>]*>(.*?)</title>",
                    Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(html);
            if (!m.find()) return null;
            String t = unescape(m.group(1)).replaceAll("\\s+", " ").trim();
            if (t.isEmpty()) return null;
            if (t.length() > 120) t = t.substring(0, 120);
            return t;
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /** 取站点图标，带磁盘缓存；失败返回 null。 */
    public static Bitmap loadFavicon(Context ctx, String rawUrl) {
        String url = normalizeUrl(rawUrl);
        if (url == null) return null;
        File cacheFile = new File(ctx.getCacheDir(), "fav_" + md5(url) + ".png");
        if (cacheFile.exists() && cacheFile.length() > 0) {
            Bitmap cached = BitmapFactory.decodeFile(cacheFile.getAbsolutePath());
            if (cached != null) return cached;
        }
        String host;
        boolean https;
        try {
            URL u = new URL(url);
            host = u.getHost();
            https = "https".equalsIgnoreCase(u.getProtocol());
        } catch (Exception e) {
            return null;
        }
        Bitmap bmp = downloadBitmap((https ? "https://" : "http://") + host + "/favicon.ico");
        if (bmp == null) bmp = downloadBitmap((https ? "https://" : "http://") + host + "/apple-touch-icon.png");
        if (bmp == null) return null;
        bmp = shrink(bmp, 96);
        try {
            FileOutputStream fos = new FileOutputStream(cacheFile);
            bmp.compress(Bitmap.CompressFormat.PNG, 90, fos);
            fos.flush();
            fos.close();
        } catch (Exception ignored) {
        }
        return bmp;
    }

    /** 无图标时生成首字母色块。 */
    public static Bitmap letterBitmap(String url) {
        String host = domain(url);
        int size = 96;
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(LETTER_COLORS[(host.hashCode() & 0x7fffffff) % LETTER_COLORS.length]);
        c.drawRoundRect(new RectF(0, 0, size, size), 26, 26, p);
        p.setColor(0xFFFFFFFF);
        p.setTextSize(48);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        String ch = host.isEmpty() ? "?" : host.substring(0, 1).toUpperCase();
        Paint.FontMetrics fm = p.getFontMetrics();
        c.drawText(ch, size / 2f, size / 2f - (fm.ascent + fm.descent) / 2f, p);
        return bmp;
    }

    public static void copyText(Context ctx, String text) {
        try {
            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("url", text));
            Toast.makeText(ctx, "已复制链接", Toast.LENGTH_SHORT).show();
        } catch (Exception ignored) {
        }
    }

    public static void openExternal(Context ctx, String url) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            ctx.startActivity(i);
        } catch (Exception e) {
            Toast.makeText(ctx, "没有可用的浏览器", Toast.LENGTH_SHORT).show();
        }
    }

    public static String readClipboardUrl(Context ctx) {
        try {
            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip()) return null;
            ClipData clip = cm.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) return null;
            CharSequence t = clip.getItemAt(0).coerceToText(ctx);
            if (t == null) return null;
            String s = t.toString().trim();
            if (s.length() > 2000) return null;
            return normalizeUrl(s) == null ? null : s;
        } catch (Exception e) {
            return null;
        }
    }

    private static byte[] readUpTo(InputStream in, int limit) {
        if (in == null) return null;
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            int total = 0;
            while ((n = in.read(buf)) > 0) {
                bos.write(buf, 0, n);
                total += n;
                if (total >= limit) break;
            }
            in.close();
            return bos.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }

    private static Bitmap downloadBitmap(String src) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(src).openConnection();
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(5000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", UA);
            conn.connect();
            if (conn.getResponseCode() / 100 != 2) return null;
            Bitmap b = BitmapFactory.decodeStream(conn.getInputStream());
            if (b != null && (b.getWidth() < 8 || b.getHeight() < 8)) return null;
            return b;
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static Bitmap shrink(Bitmap src, int max) {
        int w = src.getWidth();
        int h = src.getHeight();
        if (w <= max && h <= max) return src;
        float s = Math.min((float) max / w, (float) max / h);
        int nw = Math.max(1, (int) (w * s));
        int nh = Math.max(1, (int) (h * s));
        Bitmap out = Bitmap.createScaledBitmap(src, nw, nh, true);
        if (out != src) src.recycle();
        return out;
    }

    private static String charsetOf(String contentType) {
        if (contentType == null) return null;
        String lower = contentType.toLowerCase();
        int i = lower.indexOf("charset=");
        if (i < 0) return null;
        String cs = contentType.substring(i + 8).trim();
        int semi = cs.indexOf(';');
        if (semi >= 0) cs = cs.substring(0, semi);
        cs = cs.replace("\"", "").replace("'", "").trim();
        return cs.isEmpty() ? null : cs;
    }

    private static String detectMetaCharset(String head) {
        Matcher m = Pattern.compile("(?i)charset\\s*=\\s*[\"']?([\\w\\-]+)").matcher(head);
        if (m.find()) return m.group(1);
        return null;
    }

    public static String unescape(String s) {
        if (s == null) return "";
        String t = s
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&apos;", "'");
        Matcher m = Pattern.compile("&#(x?)([0-9a-fA-F]+);").matcher(t);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            try {
                int code = Integer.parseInt(m.group(2), m.group(1).isEmpty() ? 10 : 16);
                m.appendReplacement(sb, Matcher.quoteReplacement(new String(Character.toChars(code))));
            } catch (Exception e) {
                m.appendReplacement(sb, "");
            }
        }
        m.appendTail(sb);
        return sb.toString();
    }
}
