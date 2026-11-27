package com.webnest.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Point;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.DragEvent;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity implements LinkAdapter.Listener {

    private static final int REQ_EXPORT = 1001;
    private static final int REQ_IMPORT = 1002;
    private static final int REQ_STORAGE = 1003;

    private static final int MI_OPEN = 11;
    private static final int MI_EDIT = 12;
    private static final int MI_COPY = 13;
    private static final int MI_EXTERNAL = 14;
    private static final int MI_DELETE = 15;
    private static final int MI_UP = 16;
    private static final int MI_DOWN = 17;
    private static final int MI_MOVE = 18;

    private static final int MM_EXPORT = 21;
    private static final int MM_IMPORT = 22;
    private static final int MM_ABOUT = 23;
    private static final int MM_THEME = 24;
    private static final int MM_NEW_GROUP = 25;
    private static final int MM_EXPAND_ALL = 26;
    private static final int MM_COLLAPSE_ALL = 27;
    private static final int MM_UPDATE = 28;

    private static final int GM_RENAME = 41;
    private static final int GM_ADD_LINK = 42;
    private static final int GM_TOGGLE = 43;
    private static final int GM_DELETE = 44;
    private static final int GM_UP = 45;
    private static final int GM_DOWN = 46;

    private static final String KEY_COLLAPSED = "collapsed_groups";

    private LinkStore store;
    private LinkAdapter adapter;
    private ListView list;
    private EditText search;
    private View emptyState;
    private TextView emptyHint;
    private View btnEmptyAdd;
    private TextView subtitle;

    /** 收起状态按分组名存，默认全部展开。 */
    private final Set<String> collapsed = new HashSet<>();

    private View dragSourceView;
    private View hoverView;
    /** 正在拖的是分组还是网页：分组只能落在文件夹标题上，高亮也跟着走。 */
    private boolean dragIsGroup;
    /** 当前落点：行下标 + 插到该行前/后，未命中行时 dropValid 为 false。 */
    private int dropPos = -1;
    private boolean dropAfter;
    private boolean dropValid;
    private int lastNightMode;
    private String pendingScrollId;
    private String pendingScrollGroup;

    /** 更新：检查中标记、等权限的 release、当前下载 id、下载完待安装的 id。 */
    private boolean checkingUpdate;
    private Updater.Release pendingRelease;
    private long pendingDownloadId = -1;
    private long lastDownloadId = -1;
    private BroadcastReceiver downloadReceiver;

    @Override
    protected void attachBaseContext(Context newBase) {
        // 强制浅色/深色时覆写 uiMode，values-night 限定符才会按用户选择生效
        super.attachBaseContext(ThemeHelper.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // 系统在 attachBaseContext 之后才应用清单主题，此时资源已带覆写后的 uiMode；
        // 这里再显式设一次作为兜底（与清单同 id，通常是空操作）
        setTheme(R.style.AppTheme);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        ThemeHelper.applySystemBars(this);
        lastNightMode = getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
        store = LinkStore.get(this);
        loadCollapsed();

        list = (ListView) findViewById(R.id.list);
        search = (EditText) findViewById(R.id.search);
        emptyState = findViewById(R.id.emptyState);
        emptyHint = (TextView) findViewById(R.id.emptyHint);
        btnEmptyAdd = findViewById(R.id.btnEmptyAdd);
        subtitle = (TextView) findViewById(R.id.subtitle);
        showVersion();

        adapter = new LinkAdapter(this, this);
        list.setAdapter(adapter);
        setupDragAndDrop();

        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                refresh();
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
            }
        });

        findViewById(R.id.btnMore).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showMainMenu(v);
            }
        });
        findViewById(R.id.fab).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showEditor(null, null);
            }
        });
        btnEmptyAdd.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showEditor(null, null);
            }
        });

        if (savedInstanceState != null) {
            CharSequence q = savedInstanceState.getCharSequence("q");
            if (q != null && q.length() > 0) {
                search.setText(q);
                search.setSelection(search.getText().length());
            }
        }

        refresh();
        firstRunTip();
        registerDownloadReceiver();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putCharSequence("q", search == null ? "" : search.getText().toString());
    }

    /** 跟随系统模式下，系统切换深浅色时重建界面；强制模式下忽略。 */
    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (!ThemeHelper.SYSTEM.equals(ThemeHelper.mode(this))) return;
        int night = newConfig.uiMode & Configuration.UI_MODE_NIGHT_MASK;
        if (night != lastNightMode) {
            lastNightMode = night;
            recreate();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
        // 从「允许安装未知应用」设置页回来时，接着装刚才下载好的包
        if (lastDownloadId >= 0 && Updater.canInstall(this)) {
            final long id = lastDownloadId;
            lastDownloadId = -1;
            promptInstall(id);
        }
    }

    @Override
    protected void onDestroy() {
        if (downloadReceiver != null) {
            try {
                unregisterReceiver(downloadReceiver);
            } catch (Exception ignored) {
            }
            downloadReceiver = null;
        }
        super.onDestroy();
    }

    private void showVersion() {
        TextView versionView = (TextView) findViewById(R.id.version);
        if (versionView == null) return;
        String vn = localVersionName();
        if (!vn.isEmpty()) versionView.setText("v" + vn);
    }

    private String localVersionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    private void firstRunTip() {
        SharedPreferences sp = getSharedPreferences("webnest", MODE_PRIVATE);
        if (!sp.getBoolean("tip_drag_v3", false)) {
            sp.edit().putBoolean("tip_drag_v3", true).apply();
            Toast.makeText(this, "长按文件夹标题可拖动整个分组，拖动时蓝线会标出松手后的落点",
                    Toast.LENGTH_LONG).show();
        }
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    // ---------------- 展开状态 ----------------

    private void loadCollapsed() {
        collapsed.clear();
        String raw = getSharedPreferences("webnest", MODE_PRIVATE).getString(KEY_COLLAPSED, "");
        if (raw == null || raw.isEmpty()) return;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                String g = trim(arr.optString(i, ""));
                if (!g.isEmpty()) collapsed.add(g);
            }
        } catch (Exception ignored) {
        }
    }

    private void saveCollapsed() {
        JSONArray arr = new JSONArray();
        for (String g : collapsed) arr.put(g);
        getSharedPreferences("webnest", MODE_PRIVATE)
                .edit().putString(KEY_COLLAPSED, arr.toString()).apply();
    }

    private void setCollapsed(String group, boolean value) {
        if (value) collapsed.add(group);
        else collapsed.remove(group);
        saveCollapsed();
    }

    // ---------------- 列表渲染 ----------------

    private boolean matches(Link l, String q) {
        if (q.isEmpty()) return true;
        String title = l.title == null ? "" : l.title.toLowerCase(Locale.getDefault());
        String url = l.url == null ? "" : l.url.toLowerCase(Locale.getDefault());
        String group = trim(l.group).toLowerCase(Locale.getDefault());
        return title.contains(q) || url.contains(q) || group.contains(q);
    }

    /** 按「分组 → 组内网页」构造成扁平行列表，未分组放最后。 */
    private void refresh() {
        String q = search.getText().toString().trim().toLowerCase(Locale.getDefault());
        boolean searching = !q.isEmpty();
        List<Link> all = store.all();

        List<String> sections = new ArrayList<>(store.groups());
        for (Link l : all) {
            String g = trim(l.group);
            if (!g.isEmpty() && !sections.contains(g)) sections.add(g);
        }

        List<LinkAdapter.Row> rows = new ArrayList<>();
        for (String g : sections) {
            appendSection(rows, g, all, q, searching, false);
        }
        appendSection(rows, "", all, q, searching, true);

        adapter.setRows(rows);

        boolean empty = rows.isEmpty();
        emptyState.setVisibility(empty ? View.VISIBLE : View.GONE);
        list.setVisibility(empty ? View.GONE : View.VISIBLE);
        if (empty) {
            boolean nothingAtAll = all.isEmpty();
            emptyHint.setText(nothingAtAll ? "还没有保存任何网页" : "没有匹配的网页");
            btnEmptyAdd.setVisibility(nothingAtAll ? View.VISIBLE : View.GONE);
        }
        subtitle.setText(all.size() + " 个网页 · " + store.groups().size() + " 个分组");

        if (pendingScrollId != null) {
            final String id = pendingScrollId;
            pendingScrollId = null;
            scrollToId(id);
        } else if (pendingScrollGroup != null) {
            final String g = pendingScrollGroup;
            pendingScrollGroup = null;
            scrollToGroup(g);
        }
    }

    private void appendSection(List<LinkAdapter.Row> rows, String group,
                               List<Link> all, String q,
                               boolean searching, boolean ungrouped) {
        List<Link> items = new ArrayList<>();
        for (Link l : all) {
            if (!trim(l.group).equals(group)) continue;
            if (!matches(l, q)) continue;
            items.add(l);
        }
        // 空分组：平时显示（可以往里拖），搜索时隐藏
        if (ungrouped && items.isEmpty()) return;
        if (searching && items.isEmpty()) return;
        boolean expanded = searching || !collapsed.contains(group);
        rows.add(LinkAdapter.Row.header(group, items.size(), expanded));
        if (expanded) {
            for (Link l : items) rows.add(LinkAdapter.Row.item(l));
        }
    }

    private void scrollToId(final String id) {
        for (int i = 0; i < adapter.getCount(); i++) {
            LinkAdapter.Row r = adapter.rowAt(i);
            if (r != null && r.link != null && r.link.id.equals(id)) {
                final int pos = i;
                list.post(new Runnable() {
                    @Override
                    public void run() {
                        list.smoothScrollToPosition(pos);
                    }
                });
                return;
            }
        }
    }

    private void scrollToGroup(final String group) {
        for (int i = 0; i < adapter.getCount(); i++) {
            LinkAdapter.Row r = adapter.rowAt(i);
            if (r != null && r.type == LinkAdapter.Row.TYPE_GROUP && group.equals(r.group)) {
                final int pos = i;
                list.post(new Runnable() {
                    @Override
                    public void run() {
                        list.smoothScrollToPosition(pos);
                    }
                });
                return;
            }
        }
    }


    // ---------------- 拖拽排序 ----------------

    /** 拖拽载荷：区分拖的是单个网页还是一整个分组。 */
    private static class DragPayload {
        final boolean group;
        final String key;

        DragPayload(boolean group, String key) {
            this.group = group;
            this.key = key;
        }
    }

    private void setupDragAndDrop() {
        list.setOnDragListener(new View.OnDragListener() {
            @Override
            public boolean onDrag(View v, DragEvent event) {
                switch (event.getAction()) {
                    case DragEvent.ACTION_DRAG_LOCATION:
                        autoScroll(event.getY());
                        updateDropTarget((int) event.getX(), (int) event.getY());
                        return true;
                    case DragEvent.ACTION_DROP:
                        // 必须先落盘再清视觉：落点用的是 updateDropTarget 缓存下来的结果
                        handleDrop(event);
                        clearHover();
                        return true;
                    case DragEvent.ACTION_DRAG_EXITED:
                        clearHover();
                        return true;
                    case DragEvent.ACTION_DRAG_ENDED:
                        clearHover();
                        if (dragSourceView != null) {
                            dragSourceView.setAlpha(1f);
                            dragSourceView = null;
                        }
                        return true;
                    default:
                        return true;
                }
            }
        });
    }

    private void handleDrop(DragEvent event) {
        Object local = event.getLocalState();
        if (!(local instanceof DragPayload)) return;
        DragPayload payload = (DragPayload) local;

        // 优先用拖拽过程中算好的落点，保证「看到哪条线就落到哪里」
        int pos = dropValid ? dropPos : list.pointToPosition((int) event.getX(), (int) event.getY());
        if (pos == AdapterView.INVALID_POSITION) return;
        LinkAdapter.Row row = adapter.rowAt(pos);
        if (row == null) return;
        boolean after = dropValid ? dropAfter : (row.link == null);

        if (payload.group) {
            dropGroup(payload.key, row, after);
        } else {
            dropLink(payload.key, row);
        }
    }

    /** 网页落点：落在网页行＝插到它前面并跟随它的分组；落在文件夹标题＝移入该组末尾。 */
    private void dropLink(String movedId, LinkAdapter.Row row) {
        if (row.link != null) {
            if (movedId.equals(row.link.id)) return;
            store.moveTo(movedId, row.link.id);
            setCollapsed(row.group, false);
        } else {
            store.moveIntoGroup(movedId, row.group);
            setCollapsed(row.group, false);
        }
        pendingScrollId = movedId;
        afterDrop();
    }

    /** 分组落点：只能落在文件夹标题上；after 表示插到该组之后。 */
    private void dropGroup(String movedGroup, LinkAdapter.Row row, boolean after) {
        if (row.type != LinkAdapter.Row.TYPE_GROUP) return;
        if (movedGroup.equals(row.group)) return;
        // 「未分组」永远渲染在最后，落到它身上一律视为移到所有分组末尾
        if (row.group.isEmpty()) after = true;
        store.moveGroupTo(movedGroup, row.group, after);
        pendingScrollGroup = movedGroup;
        afterDrop();
    }

    private void afterDrop() {
        list.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        refresh();
    }

    /** 拖到上下边缘时自动滚动列表。 */
    private void autoScroll(float y) {
        int height = list.getHeight();
        if (height <= 0) return;
        int edge = dp(72);
        if (y < edge) {
            list.scrollListBy(-dp(18));
        } else if (y > height - edge) {
            list.scrollListBy(dp(18));
        }
    }

    /**
     * 解析当前落点并刷新提示：目标行整行高亮，同时在该行上边缘或下边缘显示一条指示线，
     * 明确告诉用户「松手会插到这里」。
     *
     * <p>上下半的判定带迟滞（见 {@link DropHint}），在中线附近来回小幅移动不会改变结果。
     */
    private void updateDropTarget(int x, int y) {
        int pos = list.pointToPosition(x, y);
        if (pos == AdapterView.INVALID_POSITION) {
            clearHover();
            return;
        }
        LinkAdapter.Row row = adapter.rowAt(pos);
        View child = list.getChildAt(pos - list.getFirstVisiblePosition());
        if (row == null || child == null) {
            clearHover();
            return;
        }

        boolean after;
        if (dragIsGroup) {
            // 拖分组时网页行不是合法落点，别误导用户
            if (row.type != LinkAdapter.Row.TYPE_GROUP) {
                clearHover();
                return;
            }
            if (row.group.isEmpty()) {
                after = true;
            } else {
                float ratio = DropHint.ratioInRow(y, child.getTop(), child.getHeight());
                after = DropHint.isAfter(ratio, dropValid && pos == dropPos, dropAfter);
            }
        } else {
            // 拖网页：落到网页行＝插到它前面；落到标题行＝移入该组末尾
            after = row.link == null;
        }

        if (dropValid && pos == dropPos && after == dropAfter) return;
        clearHover();
        applyHover(pos, child, row, after);
    }

    private void applyHover(int pos, View row, LinkAdapter.Row r, boolean after) {
        View background = (r.link != null)
                ? row.findViewById(R.id.card)
                : row.findViewById(R.id.groupRow);
        if (background != null) background.setBackgroundResource(R.drawable.bg_row_hover);

        View top = row.findViewById(R.id.lineTop);
        if (top != null) top.setVisibility(after ? View.INVISIBLE : View.VISIBLE);
        View bottom = row.findViewById(R.id.lineBottom);
        if (bottom != null) bottom.setVisibility(after ? View.VISIBLE : View.INVISIBLE);

        hoverView = row;
        dropPos = pos;
        dropAfter = after;
        dropValid = true;
    }

    private void clearHover() {
        dropValid = false;
        dropPos = -1;
        if (hoverView == null) return;
        View card = hoverView.findViewById(R.id.card);
        if (card != null) card.setBackgroundColor(Color.TRANSPARENT);
        View groupRow = hoverView.findViewById(R.id.groupRow);
        if (groupRow != null) groupRow.setBackgroundColor(Color.TRANSPARENT);
        View top = hoverView.findViewById(R.id.lineTop);
        if (top != null) top.setVisibility(View.INVISIBLE);
        View bottom = hoverView.findViewById(R.id.lineBottom);
        if (bottom != null) bottom.setVisibility(View.INVISIBLE);
        hoverView = null;
    }

    /** 拖拽阴影：热点对齐真实按下位置，避免阴影与手指错位导致「看着落在 A、实际判到 B」。 */
    private static class HotspotShadow extends View.DragShadowBuilder {
        private final float hotX;
        private final float hotY;

        HotspotShadow(View view, float hotX, float hotY) {
            super(view);
            this.hotX = hotX;
            this.hotY = hotY;
        }

        @Override
        public void onProvideShadowMetrics(Point size, Point touch) {
            View v = getView();
            int w = Math.max(1, v.getWidth());
            int h = Math.max(1, v.getHeight());
            size.set(w, h);
            touch.set(clamp(Math.round(hotX), 0, w), clamp(Math.round(hotY), 0, h));
        }

        @Override
        public void onDrawShadow(Canvas canvas) {
            // 半透明：让下方目标行的指示线透出来，不然阴影正好压在落点上
            canvas.saveLayerAlpha(null, 150);
            super.onDrawShadow(canvas);
            canvas.restore();
        }

        private static int clamp(int value, int min, int max) {
            if (value < min) return min;
            if (value > max) return max;
            return value;
        }
    }

    @Override
    public void onLinkLongPress(Link link, View anchor, float touchX, float touchY) {
        startDrag(anchor, new DragPayload(false, link.id), touchX, touchY);
    }

    @Override
    public void onGroupLongPress(String group, View anchor, float touchX, float touchY) {
        if (group == null || group.isEmpty()) return;
        if (!search.getText().toString().trim().isEmpty()) {
            Toast.makeText(this, "搜索状态下不能拖动分组", Toast.LENGTH_SHORT).show();
            return;
        }
        if (store.groups().size() < 2) {
            Toast.makeText(this, "至少要有两个分组才能调整顺序", Toast.LENGTH_SHORT).show();
            return;
        }
        startDrag(anchor, new DragPayload(true, group), touchX, touchY);
    }

    private void startDrag(View anchor, DragPayload payload, float touchX, float touchY) {
        dragIsGroup = payload.group;
        dragSourceView = anchor;
        anchor.setAlpha(0.45f);
        anchor.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        ClipData data = ClipData.newPlainText("", "");
        View.DragShadowBuilder shadow = new HotspotShadow(anchor, touchX, touchY);
        if (!anchor.startDragAndDrop(data, shadow, payload, 0)) {
            anchor.setAlpha(1f);
            dragSourceView = null;
        }
    }

    // ---------------- 分组交互 ----------------

    @Override
    public void onToggleGroup(String group) {
        setCollapsed(group, !collapsed.contains(group));
        refresh();
    }

    @Override
    public void onGroupRename(String group) {
        if (group == null || group.isEmpty()) return;
        showGroupNameDialog(group);
    }

    @Override
    public void onGroupMenu(final String group, View anchor) {
        final boolean ungrouped = group == null || group.isEmpty();
        PopupMenu pm = new PopupMenu(this, anchor);
        if (!ungrouped) pm.getMenu().add(0, GM_RENAME, 0, "重命名分组");
        pm.getMenu().add(0, GM_ADD_LINK, 1, "新建网页到此分组");
        pm.getMenu().add(0, GM_TOGGLE, 2,
                collapsed.contains(group == null ? "" : group) ? "展开" : "收起");
        MenuItem upItem = null;
        MenuItem downItem = null;
        if (!ungrouped) {
            upItem = pm.getMenu().add(0, GM_UP, 3, "上移一位");
            downItem = pm.getMenu().add(0, GM_DOWN, 4, "下移一位");
            pm.getMenu().add(0, GM_DELETE, 5, "删除分组（网页保留）");
            List<String> order = store.groups();
            int at = order.indexOf(group);
            upItem.setEnabled(at > 0);
            downItem.setEnabled(at >= 0 && at < order.size() - 1);
        }
        pm.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            @Override
            public boolean onMenuItemClick(MenuItem item) {
                switch (item.getItemId()) {
                    case GM_RENAME:
                        showGroupNameDialog(group);
                        return true;
                    case GM_ADD_LINK:
                        showEditor(null, group);
                        return true;
                    case GM_TOGGLE:
                        onToggleGroup(group);
                        return true;
                    case GM_UP:
                        store.moveGroupBy(group, -1);
                        pendingScrollGroup = group;
                        refresh();
                        return true;
                    case GM_DOWN:
                        store.moveGroupBy(group, 1);
                        pendingScrollGroup = group;
                        refresh();
                        return true;
                    case GM_DELETE:
                        confirmRemoveGroup(group);
                        return true;
                    default:
                        return false;
                }
            }
        });
        pm.show();
    }

    private void confirmRemoveGroup(final String group) {
        int count = store.countInGroup(group);
        new AlertDialog.Builder(this)
                .setTitle("删除分组")
                .setMessage("「" + group + "」里的 " + count + " 个网页会移到「未分组」，不会被删除。")
                .setNegativeButton("取消", null)
                .setPositiveButton("删除分组", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        store.removeGroup(group);
                        collapsed.remove(group);
                        saveCollapsed();
                        refresh();
                    }
                })
                .show();
    }

    /** 新建（oldName 为 null）或重命名分组。 */
    private void showGroupNameDialog(final String oldName) {
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint("例如：阅读、工具、工作");
        input.setTextColor(getColor(R.color.text));
        input.setHintTextColor(getColor(R.color.textDim));
        if (oldName != null) {
            input.setText(oldName);
            input.setSelection(input.getText().length());
        }
        FrameLayout box = new FrameLayout(this);
        box.setPadding(dp(22), dp(10), dp(22), 0);
        box.addView(input, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(oldName == null ? "新建分组" : "重命名分组")
                .setView(box)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存", null)
                .create();
        dialog.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override
            public void onShow(DialogInterface d) {
                View save = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
                if (save == null) return;
                save.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        String name = input.getText().toString().trim();
                        if (name.isEmpty()) {
                            Toast.makeText(MainActivity.this, "分组名不能为空", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        if (oldName == null) {
                            if (!store.addGroup(name)) {
                                Toast.makeText(MainActivity.this, "这个分组已存在", Toast.LENGTH_SHORT).show();
                                return;
                            }
                            setCollapsed(name, false);
                        } else {
                            if (name.equals(oldName)) {
                                dialog.dismiss();
                                return;
                            }
                            if (!store.renameGroup(oldName, name)) {
                                Toast.makeText(MainActivity.this, "重命名失败", Toast.LENGTH_SHORT).show();
                                return;
                            }
                            if (collapsed.remove(oldName)) collapsed.add(name);
                            saveCollapsed();
                        }
                        dialog.dismiss();
                        refresh();
                    }
                });
            }
        });
        dialog.show();
    }

    // ---------------- 网页交互 ----------------

    @Override
    public void onOpen(Link link) {
        Intent i = new Intent(this, WebActivity.class);
        i.putExtra("url", link.url);
        i.putExtra("title", link.title);
        startActivity(i);
    }

    @Override
    public void onLinkMenu(final Link link, View anchor) {
        PopupMenu pm = new PopupMenu(this, anchor);
        pm.getMenu().add(0, MI_OPEN, 0, "打开");
        pm.getMenu().add(0, MI_EDIT, 1, "编辑");
        MenuItem upItem = pm.getMenu().add(0, MI_UP, 2, "上移一位");
        MenuItem downItem = pm.getMenu().add(0, MI_DOWN, 3, "下移一位");
        pm.getMenu().add(0, MI_MOVE, 4, "移到其他分组");
        pm.getMenu().add(0, MI_COPY, 5, "复制链接");
        pm.getMenu().add(0, MI_EXTERNAL, 6, "用系统浏览器打开");
        pm.getMenu().add(0, MI_DELETE, 7, "删除");

        int index = -1;
        int total = 0;
        String g = trim(link.group);
        for (Link l : store.all()) {
            if (!g.equals(trim(l.group))) continue;
            if (l.id.equals(link.id)) index = total;
            total++;
        }
        upItem.setEnabled(index > 0);
        downItem.setEnabled(index >= 0 && index < total - 1);

        pm.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            @Override
            public boolean onMenuItemClick(MenuItem item) {
                switch (item.getItemId()) {
                    case MI_OPEN:
                        onOpen(link);
                        return true;
                    case MI_EDIT:
                        showEditor(link, null);
                        return true;
                    case MI_UP:
                        store.moveBy(link.id, -1);
                        pendingScrollId = link.id;
                        refresh();
                        return true;
                    case MI_DOWN:
                        store.moveBy(link.id, 1);
                        pendingScrollId = link.id;
                        refresh();
                        return true;
                    case MI_MOVE:
                        showMoveDialog(link);
                        return true;
                    case MI_COPY:
                        Util.copyText(MainActivity.this, link.url);
                        return true;
                    case MI_EXTERNAL:
                        Util.openExternal(MainActivity.this, link.url);
                        return true;
                    case MI_DELETE:
                        confirmDelete(link);
                        return true;
                    default:
                        return false;
                }
            }
        });
        pm.show();
    }

    private void showMoveDialog(final Link link) {
        if (store.groups().isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle("移到其他分组")
                    .setMessage("还没有其他分组，先新建一个吧。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("新建分组", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            showGroupNameDialog(null);
                        }
                    })
                    .show();
            return;
        }
        final List<String> targets = new ArrayList<>();
        targets.add("");
        targets.addAll(store.groups());
        String[] labels = new String[targets.size()];
        int checked = 0;
        String current = trim(link.group);
        for (int i = 0; i < targets.size(); i++) {
            labels[i] = targets.get(i).isEmpty() ? "未分组" : targets.get(i);
            if (targets.get(i).equals(current)) checked = i;
        }
        new AlertDialog.Builder(this)
                .setTitle("移到分组")
                .setSingleChoiceItems(labels, checked, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String target = targets.get(which);
                        dialog.dismiss();
                        if (target.equals(trim(link.group))) return;
                        store.moveIntoGroup(link.id, target);
                        setCollapsed(target, false);
                        pendingScrollId = link.id;
                        refresh();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void confirmDelete(final Link link) {
        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle("删除");
        b.setMessage("确定删除「" + (link.title == null || link.title.isEmpty()
                ? Util.domain(link.url) : link.title) + "」吗？");
        b.setNegativeButton("取消", null);
        b.setPositiveButton("删除", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                store.remove(link.id);
                refresh();
                Toast.makeText(MainActivity.this, "已删除", Toast.LENGTH_SHORT).show();
            }
        });
        b.show();
    }

    // ---------------- 顶部菜单 ----------------

    private void showMainMenu(View anchor) {
        PopupMenu pm = new PopupMenu(this, anchor);
        pm.getMenu().add(0, MM_NEW_GROUP, 0, "新建分组");
        pm.getMenu().add(0, MM_EXPAND_ALL, 1, "全部展开");
        pm.getMenu().add(0, MM_COLLAPSE_ALL, 2, "全部收起");
        pm.getMenu().add(0, MM_EXPORT, 3, "导出备份（JSON）");
        pm.getMenu().add(0, MM_IMPORT, 4, "导入备份（JSON）");
        pm.getMenu().add(0, MM_THEME, 5, "外观主题");
        pm.getMenu().add(0, MM_UPDATE, 6, "检查更新");
        pm.getMenu().add(0, MM_ABOUT, 7, "使用说明");
        pm.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            @Override
            public boolean onMenuItemClick(MenuItem item) {
                switch (item.getItemId()) {
                    case MM_NEW_GROUP:
                        showGroupNameDialog(null);
                        return true;
                    case MM_EXPAND_ALL:
                        collapsed.clear();
                        saveCollapsed();
                        refresh();
                        return true;
                    case MM_COLLAPSE_ALL:
                        collapsed.clear();
                        collapsed.addAll(store.groups());
                        saveCollapsed();
                        refresh();
                        return true;
                    case MM_EXPORT:
                        doExport();
                        return true;
                    case MM_IMPORT:
                        doImport();
                        return true;
                    case MM_THEME:
                        showThemeDialog();
                        return true;
                    case MM_UPDATE:
                        checkUpdate();
                        return true;
                    case MM_ABOUT:
                        showAbout();
                        return true;
                    default:
                        return false;
                }
            }
        });
        pm.show();
    }

    private void showThemeDialog() {
        new AlertDialog.Builder(this)
                .setTitle("外观主题")
                .setSingleChoiceItems(ThemeHelper.LABELS,
                        ThemeHelper.indexOf(ThemeHelper.mode(this)),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                String mode = ThemeHelper.valueAt(which);
                                dialog.dismiss();
                                if (mode.equals(ThemeHelper.mode(MainActivity.this))) return;
                                ThemeHelper.setMode(MainActivity.this, mode);
                                recreate();
                            }
                        })
                .setNegativeButton("取消", null)
                .show();
    }

    // ---------------- 检查更新 ----------------

    private void registerDownloadReceiver() {
        downloadReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent == null
                        || !DownloadManager.ACTION_DOWNLOAD_COMPLETE.equals(intent.getAction())) {
                    return;
                }
                long id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1);
                if (id < 0 || id != pendingDownloadId) return;
                pendingDownloadId = -1;
                onDownloadFinished(id);
            }
        };
        IntentFilter filter = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(downloadReceiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                registerReceiver(downloadReceiver, filter);
            }
        } catch (Exception e) {
            downloadReceiver = null;
        }
    }

    private void checkUpdate() {
        if (checkingUpdate) return;
        checkingUpdate = true;
        Toast.makeText(this, "正在检查更新…", Toast.LENGTH_SHORT).show();
        Updater.check(new Updater.Callback() {
            @Override
            public void onResult(Updater.Release release, String error) {
                checkingUpdate = false;
                if (isFinishing() || isDestroyed()) return;
                if (error != null) {
                    showUpdateError(error);
                    return;
                }
                String local = localVersionName();
                boolean newer = Updater.isNewer(release.version, Updater.parseVersion(local));
                showUpdateDialog(release, local, newer);
            }
        });
    }

    private void showUpdateDialog(final Updater.Release rel, String localName, boolean newer) {
        StringBuilder msg = new StringBuilder();
        msg.append("当前版本 v").append(localName)
                .append("　→　最新版本 v").append(rel.versionText);
        if (rel.apkSize > 0) msg.append("（").append(Updater.sizeText(rel.apkSize)).append("）");
        msg.append("\n\n");
        String notes = Updater.plainNotes(rel.notes);
        msg.append(notes.isEmpty() ? "这次发布没有写更新说明。" : notes);

        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle(newer ? "发现新版本 v" + rel.versionText : "已是最新版本");
        b.setMessage(msg.toString());
        b.setNegativeButton("关闭", null);
        if (rel.apkUrl != null) {
            b.setPositiveButton(newer ? "下载并安装" : "重新下载此版本",
                    new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            startDownload(rel);
                        }
                    });
        }
        b.show();
    }

    private void showUpdateError(String error) {
        new AlertDialog.Builder(this)
                .setTitle("检查更新失败")
                .setMessage(error + "\n\n可以在浏览器里打开 Release 页面手动下载 APK。")
                .setNegativeButton("关闭", null)
                .setPositiveButton("用浏览器打开", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        Util.openExternal(MainActivity.this, Updater.releasesPage());
                    }
                })
                .show();
    }

    private void startDownload(Updater.Release rel) {
        if (rel == null || rel.apkUrl == null) return;
        // Android 10 起 DownloadManager 写公共「下载」目录不需要权限，9 及以下要
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
                && checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            pendingRelease = rel;
            requestPermissions(
                    new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_STORAGE);
            return;
        }
        enqueueDownload(rel);
    }

    private void enqueueDownload(Updater.Release rel) {
        long id = Updater.download(this, rel);
        if (id < 0) {
            Toast.makeText(this, "无法启动下载，请稍后再试", Toast.LENGTH_SHORT).show();
            return;
        }
        pendingDownloadId = id;
        Toast.makeText(this, "已开始下载，完成后会提示安装", Toast.LENGTH_LONG).show();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_STORAGE) return;
        Updater.Release rel = pendingRelease;
        pendingRelease = null;
        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            if (rel != null) enqueueDownload(rel);
        } else {
            Toast.makeText(this, "没有存储权限，安装包无法保存", Toast.LENGTH_LONG).show();
        }
    }

    private void onDownloadFinished(final long id) {
        if (!Updater.canInstall(this)) {
            lastDownloadId = id;
            new AlertDialog.Builder(this)
                    .setTitle("下载完成")
                    .setMessage("还要允许「藏页」安装应用，才能完成这次更新。")
                    .setNegativeButton("稍后", null)
                    .setPositiveButton("去设置", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            Updater.openInstallSettings(MainActivity.this);
                        }
                    })
                    .show();
            return;
        }
        promptInstall(id);
    }

    private void promptInstall(final long id) {
        new AlertDialog.Builder(this)
                .setTitle("下载完成")
                .setMessage("安装包已保存到「下载」目录，现在安装新版本吗？")
                .setNegativeButton("稍后", null)
                .setPositiveButton("立即安装", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (!Updater.install(MainActivity.this, id)) {
                            Toast.makeText(MainActivity.this,
                                    "无法调起安装器，请到「下载」目录手动安装",
                                    Toast.LENGTH_LONG).show();
                        }
                    }
                })
                .show();
    }

    private void showAbout() {
        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle("藏页 · 使用说明");
        b.setMessage("1. 点右下角 + 添加网页，支持自动抓取标题和站点图标\n"
                + "2. 点文件夹标题可展开 / 收起；长按标题拖动可调整分组顺序（也可用 ⋮ 菜单上移 / 下移）\n"
                + "3. 拖动时目标行会出现一条蓝线：线在上边＝插到它前面，线在下边＝插到它后面，松手即生效\n"
                + "4. 长按网页拖动可调整顺序；拖到文件夹标题上，直接移入该分组\n"
                + "5. 文件夹右侧 ⋮ 可重命名 / 删除分组 / 新建网页；铅笔图标直接重命名\n"
                + "6. 右上角菜单可新建分组、全部展开收起、切换外观、导出 JSON 备份\n"
                + "7. 菜单里的「检查更新」会去 GitHub 拉最新版本，可直接下载并安装，装完收藏和分组都还在\n"
                + "8. 所有数据只保存在本机，不联网上传");
        b.setPositiveButton("知道了", null);
        b.show();
    }

    // ---------------- 添加 / 编辑 ----------------

    private void showEditor(final Link existing, String presetGroup) {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_link, null);
        TextView dialogTitle = (TextView) view.findViewById(R.id.dialogTitle);
        final EditText inUrl = (EditText) view.findViewById(R.id.inputUrl);
        final EditText inTitle = (EditText) view.findViewById(R.id.inputTitle);
        final EditText inGroup = (EditText) view.findViewById(R.id.inputGroup);

        dialogTitle.setText(existing == null ? "添加网页" : "编辑网页");
        if (existing != null) {
            inUrl.setText(existing.url);
            inTitle.setText(existing.title);
            inGroup.setText(existing.group);
            inUrl.setSelection(inUrl.getText().length());
        } else {
            if (presetGroup != null) inGroup.setText(presetGroup);
            String clip = Util.readClipboardUrl(this);
            if (clip != null) {
                inUrl.setText(clip);
                inUrl.setSelection(inUrl.getText().length());
            }
        }
        bindGroupSuggestions(view, inGroup);

        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setView(view);
        b.setNegativeButton("取消", null);
        b.setPositiveButton("保存", null);
        final AlertDialog dialog = b.create();
        dialog.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override
            public void onShow(DialogInterface d) {
                if (dialog.getWindow() != null) {
                    dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                }
                View save = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
                if (save != null) {
                    save.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            saveFromDialog(dialog, existing, inUrl, inTitle, inGroup);
                        }
                    });
                }
            }
        });
        dialog.show();
    }

    /** 把已有分组做成可点的小标签，省得手打。 */
    private void bindGroupSuggestions(View root, final EditText inGroup) {
        LinearLayout box = (LinearLayout) root.findViewById(R.id.groupSuggest);
        if (box == null) return;
        box.removeAllViews();
        List<String> names = new ArrayList<>();
        names.add("");
        names.addAll(store.groups());
        for (int i = 0; i < names.size(); i++) {
            final String name = names.get(i);
            TextView chip = new TextView(this);
            chip.setText(name.isEmpty() ? "未分组" : name);
            chip.setTextSize(12);
            chip.setPadding(dp(11), dp(5), dp(11), dp(5));
            chip.setBackgroundResource(R.drawable.bg_chip_off);
            chip.setTextColor(getColor(R.color.textDim));
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    inGroup.setText(name);
                    inGroup.setSelection(inGroup.getText().length());
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = dp(6);
            box.addView(chip, lp);
        }
        box.setVisibility(names.size() > 1 ? View.VISIBLE : View.GONE);
    }

    private void saveFromDialog(AlertDialog dialog, Link existing,
                                EditText inUrl, EditText inTitle, EditText inGroup) {
        String url = Util.normalizeUrl(inUrl.getText().toString());
        if (url == null) {
            Toast.makeText(this, "请输入有效的网址", Toast.LENGTH_SHORT).show();
            return;
        }
        String title = inTitle.getText().toString().trim();
        String group = inGroup.getText().toString().trim();
        boolean needFetch = title.isEmpty();

        if (existing == null) {
            Link l = new Link(url, needFetch ? Util.domain(url) : title, group);
            store.add(l);
            dialog.dismiss();
            setCollapsed(group, false);
            pendingScrollId = l.id;
            refresh();
            if (needFetch) fetchTitleAsync(l.id, url);
        } else {
            existing.url = url;
            existing.title = needFetch ? Util.domain(url) : title;
            existing.group = group;
            store.update(existing);
            dialog.dismiss();
            setCollapsed(group, false);
            pendingScrollId = existing.id;
            refresh();
            if (needFetch) fetchTitleAsync(existing.id, url);
        }
    }

    private void fetchTitleAsync(final String id, final String url) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                final String t = Util.fetchTitle(url);
                if (t == null) return;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        Link l = store.find(id);
                        if (l == null) return;
                        l.title = t;
                        store.update(l);
                        refresh();
                    }
                });
            }
        }).start();
    }

    // ---------------- 导入导出 ----------------

    private void doExport() {
        if (store.size() == 0) {
            Toast.makeText(this, "还没有可导出的网页", Toast.LENGTH_SHORT).show();
            return;
        }
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmm", Locale.getDefault()).format(new Date());
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/json");
        i.putExtra(Intent.EXTRA_TITLE, "cangye-" + stamp + ".json");
        try {
            startActivityForResult(i, REQ_EXPORT);
        } catch (Exception e) {
            Toast.makeText(this, "无法打开文件选择器", Toast.LENGTH_SHORT).show();
        }
    }

    private void doImport() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try {
            startActivityForResult(i, REQ_IMPORT);
        } catch (Exception e) {
            Toast.makeText(this, "无法打开文件选择器", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (requestCode == REQ_EXPORT) {
            try {
                OutputStream os = getContentResolver().openOutputStream(uri);
                if (os == null) throw new IllegalStateException("no stream");
                os.write(store.exportJson().getBytes(StandardCharsets.UTF_8));
                os.flush();
                os.close();
                Toast.makeText(this, "备份已导出", Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(this, "导出失败：" + e.getClass().getSimpleName(), Toast.LENGTH_LONG).show();
            }
        } else if (requestCode == REQ_IMPORT) {
            try {
                InputStream is = getContentResolver().openInputStream(uri);
                if (is == null) throw new IllegalStateException("no stream");
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
                is.close();
                int added = store.importJson(new String(bos.toByteArray(), StandardCharsets.UTF_8));
                refresh();
                Toast.makeText(this, added > 0 ? ("导入成功，新增 " + added + " 条") : "没有新的网页可导入",
                        Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(this, "导入失败：" + e.getClass().getSimpleName(), Toast.LENGTH_LONG).show();
            }
        }
    }
}
