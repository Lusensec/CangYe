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
    /** 分组是有序的独立数据结构，允许存在空分组（新建分组后可以先不装东西）。 */
    private final List<String> groupOrder = new ArrayList<>();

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

    // ---------------- 网页 ----------------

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

    public synchronized void add(Link l) {
        ensureGroup(l.group);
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
        ensureGroup(l.group);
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

    // ---------------- 分组 ----------------

    /** 按存储顺序返回分组名（不含「未分组」）。 */
    public synchronized List<String> groups() {
        return new ArrayList<>(groupOrder);
    }

    public synchronized boolean hasGroup(String name) {
        return name != null && groupOrder.contains(name);
    }

    /** 新建分组；已存在则忽略。返回是否真的新建了。 */
    public synchronized boolean addGroup(String name) {
        String n = trim(name);
        if (n.isEmpty()) return false;
        if (groupOrder.contains(n)) return false;
        groupOrder.add(n);
        save();
        return true;
    }

    /** 重命名分组，同时改掉组内网页的分组名，保持原顺序位置。 */
    public synchronized boolean renameGroup(String from, String to) {
        String a = trim(from);
        String b = trim(to);
        if (a.isEmpty() || b.isEmpty() || a.equals(b)) return false;
        int at = groupOrder.indexOf(a);
        if (at < 0) return false;
        if (groupOrder.contains(b)) {
            // 目标名已存在：把组内网页合并过去，删掉旧组
            for (Link l : links) {
                if (a.equals(trim(l.group))) l.group = b;
            }
            groupOrder.remove(at);
        } else {
            groupOrder.set(at, b);
            for (Link l : links) {
                if (a.equals(trim(l.group))) l.group = b;
            }
        }
        save();
        return true;
    }

    /** 删除分组，组内网页退回「未分组」，网页本身不删除。 */
    public synchronized void removeGroup(String name) {
        String n = trim(name);
        if (n.isEmpty()) return;
        groupOrder.remove(n);
        for (Link l : links) {
            if (n.equals(trim(l.group))) l.group = "";
        }
        save();
    }

    public synchronized int countInGroup(String group) {
        String g = trim(group);
        int n = 0;
        for (Link l : links) {
            if (g.equals(trim(l.group))) n++;
        }
        return n;
    }

    public synchronized boolean hasUngrouped() {
        return countInGroup("") > 0;
    }

    // ---------------- 排序 / 移动 ----------------

    /** 把 id 移到 targetId 之前，并跟随它的分组（拖进别的文件夹＝改分组）。 */
    public synchronized void moveTo(String id, String targetId) {
        if (id == null || targetId == null || id.equals(targetId)) return;
        int from = -1;
        for (int i = 0; i < links.size(); i++) {
            if (links.get(i).id.equals(id)) from = i;
        }
        if (from < 0) return;
        Link moved = links.remove(from);
        int to = -1;
        for (int i = 0; i < links.size(); i++) {
            if (links.get(i).id.equals(targetId)) to = i;
        }
        if (to < 0) {
            links.add(from, moved);
            return;
        }
        moved.group = trim(links.get(to).group);
        ensureGroup(moved.group);
        links.add(to, moved);
        save();
    }

    /** 拖到分组标题上：移动到该分组末尾。 */
    public synchronized void moveIntoGroup(String id, String group) {
        if (id == null) return;
        int from = -1;
        for (int i = 0; i < links.size(); i++) {
            if (links.get(i).id.equals(id)) from = i;
        }
        if (from < 0) return;
        String g = trim(group);
        Link moved = links.remove(from);
        moved.group = g;
        ensureGroup(g);
        int last = -1;
        for (int i = 0; i < links.size(); i++) {
            if (g.equals(trim(links.get(i).group))) last = i;
        }
        links.add(last < 0 ? links.size() : last + 1, moved);
        save();
    }

    /**
     * 拖拽调整分组顺序：把 group 整体挪到 targetGroup 之前（after=false）或之后（after=true）。
     * targetGroup 传空串表示「未分组」——它永远渲染在最后，所以语义是移到所有分组末尾。
     * 只动 groupOrder，组内网页的分组字段不变，因此整块跟随移动。
     */
    public synchronized void moveGroupTo(String group, String targetGroup, boolean after) {
        String a = trim(group);
        String b = trim(targetGroup);
        if (a.isEmpty()) return;
        if (a.equals(b)) return;
        int from = groupOrder.indexOf(a);
        if (from < 0) return;
        groupOrder.remove(from);

        int to;
        if (b.isEmpty()) {
            // 「未分组」是渲染时的虚拟分组，永远在最后
            to = groupOrder.size();
        } else {
            int at = groupOrder.indexOf(b);
            if (at < 0) {
                to = groupOrder.size();
            } else {
                to = after ? at + 1 : at;
            }
        }
        if (to < 0) to = 0;
        if (to > groupOrder.size()) to = groupOrder.size();
        groupOrder.add(to, a);
        save();
    }

    /** 分组整体上移/下移一位，用于菜单操作。 */
    public synchronized void moveGroupBy(String group, int delta) {
        String a = trim(group);
        if (a.isEmpty()) return;
        int from = groupOrder.indexOf(a);
        if (from < 0) return;
        int to = from + (delta < 0 ? -1 : 1);
        if (to < 0 || to >= groupOrder.size()) return;
        groupOrder.remove(from);
        groupOrder.add(to, a);
        save();
    }

    /** 同组内按偏移量移动，用于菜单里的上移/下移（不会跨组）。 */
    public synchronized void moveBy(String id, int delta) {
        int from = -1;
        for (int i = 0; i < links.size(); i++) {
            if (links.get(i).id.equals(id)) {
                from = i;
                break;
            }
        }
        if (from < 0) return;
        String g = trim(links.get(from).group);
        List<Integer> sameGroup = new ArrayList<>();
        for (int i = 0; i < links.size(); i++) {
            if (g.equals(trim(links.get(i).group))) sameGroup.add(i);
        }
        int posInGroup = sameGroup.indexOf(from);
        int targetPos = posInGroup + (delta < 0 ? -1 : 1);
        if (posInGroup < 0 || targetPos < 0 || targetPos >= sameGroup.size()) return;
        int to = sameGroup.get(targetPos);
        Link moved = links.remove(from);
        links.add(Math.max(0, Math.min(to, links.size())), moved);
        save();
    }

    // ---------------- 备份 ----------------

    public synchronized String exportJson() {
        JSONArray arr = new JSONArray();
        for (Link l : links) {
            arr.put(l.toJson());
        }
        JSONArray gs = new JSONArray();
        for (String g : groupOrder) gs.put(g);
        JSONObject root = new JSONObject();
        try {
            root.put("app", "cangye");
            root.put("version", 2);
            root.put("exportedAt", System.currentTimeMillis());
            root.put("links", arr);
            root.put("groups", gs);
        } catch (Exception ignored) {
        }
        return root.toString();
    }

    /** 导入备份，按 URL 去重，分组一并合并，返回新增网页条数。 */
    public synchronized int importJson(String text) {
        if (text == null) return 0;
        JSONArray arr;
        JSONArray gs = null;
        try {
            String t = text.trim();
            if (t.startsWith("[")) {
                arr = new JSONArray(t);
            } else {
                JSONObject root = new JSONObject(t);
                arr = root.optJSONArray("links");
                gs = root.optJSONArray("groups");
            }
        } catch (Exception e) {
            return 0;
        }
        if (arr == null) return 0;

        if (gs != null) {
            for (int i = 0; i < gs.length(); i++) {
                String g = trim(gs.optString(i, ""));
                if (!g.isEmpty() && !groupOrder.contains(g)) groupOrder.add(g);
            }
        }

        LinkedHashSet<String> known = new LinkedHashSet<>();
        for (Link l : links) {
            known.add(l.url == null ? "" : l.url);
        }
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
            l.group = trim(l.group);
            known.add(u);
            parsed.add(l);
        }
        for (Link l : parsed) ensureGroup(l.group);
        links.addAll(parsed);
        if (!parsed.isEmpty() || gs != null) save();
        return parsed.size();
    }

    // ---------------- 内部 ----------------

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    /** 网页所属分组如果还没登记，就补进分组列表末尾。 */
    private void ensureGroup(String group) {
        String g = trim(group);
        if (g.isEmpty()) return;
        if (!groupOrder.contains(g)) groupOrder.add(g);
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

            JSONArray arr;
            JSONArray gs = null;
            String t = text.trim();
            if (t.startsWith("[")) {
                // 旧版本只存了网页数组，分组顺序按出现先后补出来
                arr = new JSONArray(t);
            } else {
                JSONObject root = new JSONObject(t);
                arr = root.optJSONArray("links");
                gs = root.optJSONArray("groups");
            }
            if (gs != null) {
                for (int i = 0; i < gs.length(); i++) {
                    String g = trim(gs.optString(i, ""));
                    if (!g.isEmpty() && !groupOrder.contains(g)) groupOrder.add(g);
                }
            }
            if (arr == null) return;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Link l = Link.fromJson(o);
                if (l.url == null || l.url.isEmpty()) continue;
                l.group = trim(l.group);
                ensureGroup(l.group);
                links.add(l);
            }
        } catch (Exception ignored) {
        }
    }

    private void save() {
        try {
            JSONArray arr = new JSONArray();
            for (Link l : links) arr.put(l.toJson());
            JSONArray gs = new JSONArray();
            for (String g : groupOrder) gs.put(g);
            JSONObject root = new JSONObject();
            root.put("links", arr);
            root.put("groups", gs);

            File tmp = new File(file.getParentFile(), "webnest_links.tmp");
            FileOutputStream fos = new FileOutputStream(tmp);
            fos.write(root.toString().getBytes(StandardCharsets.UTF_8));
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
