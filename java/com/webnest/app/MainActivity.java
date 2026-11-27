package com.webnest.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Context;
import android.content.res.Configuration;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.DragEvent;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity implements LinkAdapter.Listener {

    private static final int REQ_EXPORT = 1001;
    private static final int REQ_IMPORT = 1002;

    private static final int MI_OPEN = 11;
    private static final int MI_EDIT = 12;
    private static final int MI_COPY = 13;
    private static final int MI_EXTERNAL = 14;
    private static final int MI_DELETE = 15;
    private static final int MI_UP = 16;
    private static final int MI_DOWN = 17;

    private static final int MM_EXPORT = 21;
    private static final int MM_IMPORT = 22;
    private static final int MM_ABOUT = 23;
    private static final int MM_THEME = 24;

    private LinkStore store;
    private LinkAdapter adapter;
    private ListView list;
    private EditText search;
    private android.widget.LinearLayout chipRow;
    private View emptyState;
    private TextView emptyHint;
    private View btnEmptyAdd;
    private TextView subtitle;

    private String currentGroup = null;
    private View dragSourceView;
    private View hoverView;
    private int lastNightMode;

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

        list = (ListView) findViewById(R.id.list);
        search = (EditText) findViewById(R.id.search);
        chipRow = (android.widget.LinearLayout) findViewById(R.id.chipRow);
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
                showEditor(null);
            }
        });
        btnEmptyAdd.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showEditor(null);
            }
        });

        if (savedInstanceState != null) {
            currentGroup = savedInstanceState.getString("group");
            CharSequence q = savedInstanceState.getCharSequence("q");
            if (q != null && q.length() > 0) {
                search.setText(q);
                search.setSelection(search.getText().length());
            }
        }

        if (savedInstanceState != null) {
            currentGroup = savedInstanceState.getString("group");
            CharSequence q = savedInstanceState.getCharSequence("q");
            if (q != null && q.length() > 0) {
                search.setText(q);
                search.setSelection(search.getText().length());
            }
        }

        refreshChips();
        refresh();
        firstRunTip();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString("group", currentGroup);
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
        refreshChips();
        refresh();
    }

    private void showVersion() {
        TextView versionView = (TextView) findViewById(R.id.version);
        if (versionView == null) return;
        try {
            String vn = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            versionView.setText("v" + vn);
        } catch (Exception ignored) {
        }
    }

    private void firstRunTip() {
        SharedPreferences sp = getSharedPreferences("webnest", MODE_PRIVATE);
        if (!sp.getBoolean("tip_shown", false)) {
            sp.edit().putBoolean("tip_shown", true).apply();
            Toast.makeText(this, "长按卡片可拖动排序，点右侧 ⋮ 可编辑或删除", Toast.LENGTH_LONG).show();
        }
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }

    // ---------------- 列表渲染 ----------------

    private void refreshChips() {
        List<String> groups = store.groups();
        if (currentGroup != null && !groups.contains(currentGroup)) currentGroup = null;
        chipRow.removeAllViews();
        addChip("全部", null);
        for (String g : groups) addChip(g, g);
    }

    private void addChip(String name, final String group) {
        boolean selected = (group == null && currentGroup == null)
                || (group != null && group.equals(currentGroup));
        TextView chip = new TextView(this);
        chip.setText(name);
        chip.setTextSize(13);
        chip.setPadding(dp(14), dp(7), dp(14), dp(7));
        chip.setBackgroundResource(selected ? R.drawable.bg_chip_on : R.drawable.bg_chip_off);
        chip.setTextColor(selected ? getColor(R.color.accent) : getColor(R.color.textDim));
        chip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                currentGroup = group;
                refreshChips();
                refresh();
            }
        });
        android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(8);
        chipRow.addView(chip, lp);
    }

    private void refresh() {
        String q = search.getText().toString().trim().toLowerCase(Locale.getDefault());
        List<Link> all = store.all();
        List<Link> out = new ArrayList<>();
        for (Link l : all) {
            String g = l.group == null ? "" : l.group.trim();
            if (currentGroup != null && !currentGroup.equals(g)) continue;
            if (!q.isEmpty()) {
                String title = l.title == null ? "" : l.title.toLowerCase(Locale.getDefault());
                String url = l.url == null ? "" : l.url.toLowerCase(Locale.getDefault());
                if (!title.contains(q) && !url.contains(q)
                        && !g.toLowerCase(Locale.getDefault()).contains(q)) continue;
            }
            out.add(l);
        }
        adapter.setData(out);
        boolean empty = out.isEmpty();
        emptyState.setVisibility(empty ? View.VISIBLE : View.GONE);
        list.setVisibility(empty ? View.GONE : View.VISIBLE);
        if (empty) {
            boolean nothingAtAll = all.isEmpty();
            emptyHint.setText(nothingAtAll ? "还没有保存任何网页" : "没有匹配的网页");
            btnEmptyAdd.setVisibility(nothingAtAll ? View.VISIBLE : View.GONE);
        }
        subtitle.setText(all.size() + " 个网页 · " + store.groups().size() + " 个分组");
    }

    // ---------------- 拖拽排序 ----------------

    private void setupDragAndDrop() {
        list.setOnDragListener(new View.OnDragListener() {
            @Override
            public boolean onDrag(View v, DragEvent event) {
                switch (event.getAction()) {
                    case DragEvent.ACTION_DRAG_LOCATION:
                        autoScroll(event.getY());
                        highlightHover((int) event.getX(), (int) event.getY());
                        return true;
                    case DragEvent.ACTION_DROP:
                        clearHover();
                        Object local = event.getLocalState();
                        int pos = list.pointToPosition((int) event.getX(), (int) event.getY());
                        if (local instanceof String && pos != AdapterView.INVALID_POSITION) {
                            Object item = adapter.getItem(pos);
                            if (item instanceof Link) {
                                String movedId = (String) local;
                                String targetId = ((Link) item).id;
                                if (!movedId.equals(targetId)) {
                                    store.moveTo(movedId, targetId);
                                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                                    refreshChips();
                                    refresh();
                                    scrollToId(movedId);
                                }
                            }
                        }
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

    /** 高亮当前悬停的目标卡片，松手就会插到它下面。 */
    private void highlightHover(int x, int y) {
        int pos = list.pointToPosition(x, y);
        if (pos == AdapterView.INVALID_POSITION) {
            clearHover();
            return;
        }
        View row = list.getChildAt(pos - list.getFirstVisiblePosition());
        if (row == hoverView) return;
        clearHover();
        if (row != null) {
            View card = row.findViewById(R.id.card);
            if (card != null) {
                card.setBackgroundResource(R.drawable.bg_card_hover);
                hoverView = row;
            }
        }
    }

    private void clearHover() {
        if (hoverView == null) return;
        View card = hoverView.findViewById(R.id.card);
        if (card != null) card.setBackgroundResource(R.drawable.bg_card);
        hoverView = null;
    }

    private void scrollToId(String id) {
        for (int i = 0; i < adapter.getCount(); i++) {
            Object o = adapter.getItem(i);
            if (o instanceof Link && ((Link) o).id.equals(id)) {
                list.smoothScrollToPosition(i);
                return;
            }
        }
    }

    @Override
    public void onLongPress(Link link, View anchor) {
        dragSourceView = anchor;
        anchor.setAlpha(0.45f);
        anchor.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        ClipData data = ClipData.newPlainText("", "");
        View.DragShadowBuilder shadow = new View.DragShadowBuilder(anchor);
        if (!anchor.startDragAndDrop(data, shadow, link.id, 0)) {
            anchor.setAlpha(1f);
            dragSourceView = null;
        }
    }

    // ---------------- 列表交互 ----------------

    @Override
    public void onOpen(Link link) {
        Intent i = new Intent(this, WebActivity.class);
        i.putExtra("url", link.url);
        i.putExtra("title", link.title);
        startActivity(i);
    }

    @Override
    public void onMenu(final Link link, View anchor) {
        PopupMenu pm = new PopupMenu(this, anchor);
        pm.getMenu().add(0, MI_OPEN, 0, "打开");
        pm.getMenu().add(0, MI_EDIT, 1, "编辑");
        MenuItem upItem = pm.getMenu().add(0, MI_UP, 2, "上移一位");
        MenuItem downItem = pm.getMenu().add(0, MI_DOWN, 3, "下移一位");
        pm.getMenu().add(0, MI_COPY, 4, "复制链接");
        pm.getMenu().add(0, MI_EXTERNAL, 5, "用系统浏览器打开");
        pm.getMenu().add(0, MI_DELETE, 6, "删除");

        int index = indexOfLink(link.id);
        int total = store.size();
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
                        showEditor(link);
                        return true;
                    case MI_UP:
                        store.moveBy(link.id, -1);
                        refresh();
                        scrollToId(link.id);
                        return true;
                    case MI_DOWN:
                        store.moveBy(link.id, 1);
                        refresh();
                        scrollToId(link.id);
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

    private int indexOfLink(String id) {
        List<Link> all = store.all();
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id.equals(id)) return i;
        }
        return -1;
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
                refreshChips();
                refresh();
                Toast.makeText(MainActivity.this, "已删除", Toast.LENGTH_SHORT).show();
            }
        });
        b.show();
    }

    // ---------------- 顶部菜单 ----------------

    private void showMainMenu(View anchor) {
        PopupMenu pm = new PopupMenu(this, anchor);
        pm.getMenu().add(0, MM_EXPORT, 0, "导出备份（JSON）");
        pm.getMenu().add(0, MM_IMPORT, 1, "导入备份（JSON）");
        pm.getMenu().add(0, MM_THEME, 2, "外观主题");
        pm.getMenu().add(0, MM_ABOUT, 3, "使用说明");
        pm.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            @Override
            public boolean onMenuItemClick(MenuItem item) {
                switch (item.getItemId()) {
                    case MM_EXPORT:
                        doExport();
                        return true;
                    case MM_IMPORT:
                        doImport();
                        return true;
                    case MM_THEME:
                        showThemeDialog();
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

    private void showAbout() {
        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle("藏页 · 使用说明");
        b.setMessage("1. 点右下角 + 添加网页，支持自动抓取标题和站点图标\n"
                + "2. 点卡片直接进入网页，页面内返回键逐级后退\n"
                + "3. 长按卡片拖动可调整顺序，点右侧 ⋮ 可编辑 / 删除 / 复制链接\n"
                + "4. 用顶部搜索框按标题、网址或分组筛选\n"
                + "5. 所有数据只保存在本机，右上角菜单可导出 JSON 备份");
        b.setPositiveButton("知道了", null);
        b.show();
    }

    // ---------------- 添加 / 编辑 ----------------

    private void showEditor(final Link existing) {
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
            String clip = Util.readClipboardUrl(this);
            if (clip != null) {
                inUrl.setText(clip);
                inUrl.setSelection(inUrl.getText().length());
            }
        }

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
            refreshChips();
            refresh();
            if (needFetch) fetchTitleAsync(l.id, url);
        } else {
            existing.url = url;
            existing.title = needFetch ? Util.domain(url) : title;
            existing.group = group;
            store.update(existing);
            dialog.dismiss();
            refreshChips();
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
                        refreshChips();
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
                refreshChips();
                refresh();
                Toast.makeText(this, added > 0 ? ("导入成功，新增 " + added + " 条") : "没有新的网页可导入",
                        Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(this, "导入失败：" + e.getClass().getSimpleName(), Toast.LENGTH_LONG).show();
            }
        }
    }
}
