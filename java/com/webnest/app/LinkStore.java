package com.webnest.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/** 本地 JSON 文件仓库：所有收藏只存在手机本地，不联网上传。 */
public class LinkStore {

    private static LinkStore instance;

    private final File file;
    private final List<Link> links = new ArrayList<>();

    private LinkStore(Context ctx) {
        file = new File(ctx.getFilesDir(), "webnest_links.json");
        load();
    }

    public static synchronized LinkStore get(Context ctx) {
        if (instance == null) {
            instance = new LinkStore(ctx.getApplicationContext());
        }
        return instance;
    }

    public synchronized List<Link> all() {
        return new ArrayList<>(links);
    }

    public synchronized int size() {
        return links.size();
    }

    public synchronized Link find(String id) {
        for (Link l : links) {
            if (l.id.equals(id)) return l;
        }
        return null;
    }

    public synchronized List<String> groups() {
        LinkedHashSet<String> set = new LinkedHashSet<>();
        for (Link l : links) {
            String g = l.group == null ? "" : l.group.trim();
            if (!g.isEmpty()) set.add(g);
        }
        return new ArrayList<>(set);
    }

    public synchronized void add(Link l) {
        links.add(0, l);
        save();
    }

    public synchronized void update(Link l) {
        for (int i = 0; i < links.size(); i++) {
            if (links.get(i).id.equals(l.id)) {
                links.set(i, l);
                break;
            }
        }
        save();
    }

    public synchronized void remove(String id) {
        for (int i = 0; i < links.size(); i++) {
            if (links.get(i).id.equals(id)) {
                links.remove(i);
                break;
            }
        }
        save();
    }

    /** 把 id 对应的条目移动到 targetId 所在的位置。 */
    public synchronized void moveTo(String id, String targetId) {
        if (id == null || targetId == null || id.equals(targetId)) return;
        int from = -1;
        int to = -1;
        for (int i = 0; i < links.size(); i++) {
            if (links.get(i).id.equals(id)) from = i;
            if (links.get(i).id.equals(targetId)) to = i;
        }
        if (from < 0 || to < 0) return;
        Link moved = links.remove(from);
        int insert = Math.max(0, Math.min(to, links.size()));
        links.add(insert, moved);
        save();
    }

    /** 按偏移量移动，用于菜单里的上移/下移。 */
    public synchronized void moveBy(String id, int delta) {
        int from = -1;
        for (int i = 0; i < links.size(); i++) {
            if (links.get(i).id.equals(id)) {
                from = i;
                break;
            }
        }
        if (from < 0) return;
        int to = Math.max(0, Math.min(links.size() - 1, from + delta));
        if (to == from) return;
        Link moved = links.remove(from);
        links.add(to, moved);
        save();
    }

    public synchronized String exportJson() {
        JSONArray arr = new JSONArray();
        for (Link l : links) {
            arr.put(l.toJson());
        }
        JSONObject root = new JSONObject();
        try {
            root.put("app", "webnest");
            root.put("version", 1);
            root.put("exportedAt", System.currentTimeMillis());
            root.put("links", arr);
        } catch (Exception ignored) {
        }
        return root.toString();
    }

    /** 导入备份，按 URL 去重，返回新增条数。 */
    public synchronized int importJson(String text) {
        if (text == null) return 0;
        JSONArray arr = null;
        try {
            String t = text.trim();
            if (t.startsWith("[")) {
                arr = new JSONArray(t);
            } else {
                JSONObject root = new JSONObject(t);
                arr = root.optJSONArray("links");
            }
        } catch (Exception e) {
            return 0;
        }
        if (arr == null) return 0;

        LinkedHashSet<String> known = new LinkedHashSet<>();
        for (Link l : links) {
            known.add(l.url == null ? "" : l.url);
        }
        int added = 0;
        List<Link> parsed = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            Link l = Link.fromJson(o);
            String u = Util.normalizeUrl(l.url);
            if (u == null) continue;
            if (known.contains(u)) continue;
            l.url = u;
            if (l.title == null || l.title.trim().isEmpty()) l.title = Util.domain(u);
            known.add(u);
            parsed.add(l);
        }
        links.addAll(parsed);
        added = parsed.size();
        if (added > 0) save();
        return added;
    }

    private void load() {
        if (!file.exists()) return;
        try {
            FileInputStream fis = new FileInputStream(file);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = fis.read(buf)) > 0) bos.write(buf, 0, n);
            fis.close();
            String text = new String(bos.toByteArray(), StandardCharsets.UTF_8);
            JSONArray arr = new JSONArray(text);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Link l = Link.fromJson(o);
                if (l.url != null && !l.url.isEmpty()) links.add(l);
            }
        } catch (Exception ignored) {
        }
    }

    private void save() {
        try {
            JSONArray arr = new JSONArray();
            for (Link l : links) arr.put(l.toJson());
            File tmp = new File(file.getParentFile(), "webnest_links.tmp");
            FileOutputStream fos = new FileOutputStream(tmp);
            fos.write(arr.toString().getBytes(StandardCharsets.UTF_8));
            fos.flush();
            fos.close();
            if (!tmp.renameTo(file)) {
                file.delete();
                tmp.renameTo(file);
            }
        } catch (Exception ignored) {
        }
    }
}
