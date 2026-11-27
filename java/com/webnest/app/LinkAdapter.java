package com.webnest.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * 首页列表：文件夹式分组标题 + 组内网页，两种行类型。
 */
public class LinkAdapter extends BaseAdapter {

    public interface Listener {
        void onOpen(Link link);

        void onLinkMenu(Link link, View anchor);

        void onLinkLongPress(Link link, View anchor, float touchX, float touchY);

        void onGroupLongPress(String group, View anchor, float touchX, float touchY);

        void onToggleGroup(String group);

        void onGroupMenu(String group, View anchor);

        void onGroupRename(String group);
    }

    /** 一行：要么是分组标题，要么是网页。 */
    public static class Row {
        public static final int TYPE_GROUP = 0;
        public static final int TYPE_LINK = 1;

        public final int type;
        public final String group;
        public final int count;
        public final boolean expanded;
        public final Link link;

        private Row(int type, String group, int count, boolean expanded, Link link) {
            this.type = type;
            this.group = group;
            this.count = count;
            this.expanded = expanded;
            this.link = link;
        }

        public static Row header(String group, int count, boolean expanded) {
            return new Row(TYPE_GROUP, group, count, expanded, null);
        }

        public static Row item(Link link) {
            return new Row(TYPE_LINK, link.group == null ? "" : link.group.trim(), 0, true, link);
        }
    }

    private static final int VIEW_GROUP = 0;
    private static final int VIEW_LINK = 1;

    private final Context ctx;
    private final Listener listener;
    private List<Row> rows = new ArrayList<>();

    /** 最近一次按下的位置（相对行），拖动时用来对齐阴影热点。 */
    private float touchX;
    private float touchY;

    /** 只记录按下坐标，返回 false 不影响点击与长按的原有分发。 */
    private final View.OnTouchListener touchTracker = new View.OnTouchListener() {
        @Override
        public boolean onTouch(View v, MotionEvent event) {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                touchX = event.getX();
                touchY = event.getY();
            }
            return false;
        }
    };

    public LinkAdapter(Context ctx, Listener listener) {
        this.ctx = ctx;
        this.listener = listener;
    }

    public void setRows(List<Row> list) {
        rows = (list == null) ? new ArrayList<Row>() : list;
        notifyDataSetChanged();
    }

    public Row rowAt(int position) {
        if (position < 0 || position >= rows.size()) return null;
        return rows.get(position);
    }

    @Override
    public int getCount() {
        return rows.size();
    }

    @Override
    public Object getItem(int position) {
        return rows.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public int getViewTypeCount() {
        return 2;
    }

    @Override
    public int getItemViewType(int position) {
        return rows.get(position).type == Row.TYPE_GROUP ? VIEW_GROUP : VIEW_LINK;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        Row row = rows.get(position);
        View v = (row.type == Row.TYPE_GROUP)
                ? groupView(row, convertView, parent)
                : linkView(row, convertView, parent);
        // 行会被复用，先清掉上一次拖拽留下的落点指示线
        hideHint(v, R.id.lineTop);
        hideHint(v, R.id.lineBottom);
        v.setOnTouchListener(touchTracker);
        return v;
    }

    private void hideHint(View row, int id) {
        View hint = row.findViewById(id);
        if (hint != null) hint.setVisibility(View.INVISIBLE);
    }

    // ---------------- 分组标题 ----------------

    private View groupView(final Row row, View convertView, ViewGroup parent) {
        GroupHolder h;
        if (convertView == null || !(convertView.getTag() instanceof GroupHolder)) {
            convertView = LayoutInflater.from(ctx).inflate(R.layout.item_group, parent, false);
            h = new GroupHolder();
            h.icon = (ImageView) convertView.findViewById(R.id.groupIcon);
            h.name = (TextView) convertView.findViewById(R.id.groupName);
            h.count = (TextView) convertView.findViewById(R.id.groupCount);
            h.more = (ImageButton) convertView.findViewById(R.id.groupMore);
            h.edit = (ImageButton) convertView.findViewById(R.id.groupEdit);
            convertView.setTag(h);
        } else {
            h = (GroupHolder) convertView.getTag();
        }

        final String group = row.group;
        boolean ungrouped = group.isEmpty();
        h.name.setText(ungrouped ? "未分组" : group);
        h.icon.setImageResource(ungrouped
                ? R.drawable.ic_inbox
                : (row.expanded ? R.drawable.ic_folder_open : R.drawable.ic_folder));
        h.icon.setImageTintList(ColorStateList.valueOf(
                ctx.getColor(row.expanded ? R.color.accent : R.color.textDim)));
        h.count.setText(String.valueOf(row.count));
        h.edit.setVisibility(ungrouped ? View.INVISIBLE : View.VISIBLE);

        convertView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                listener.onToggleGroup(group);
            }
        });
        // 长按文件夹标题＝拖动整个分组排序；「未分组」是虚拟分组，不参与排序
        convertView.setOnLongClickListener(ungrouped ? null : new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                listener.onGroupLongPress(group, v, touchX, touchY);
                return true;
            }
        });

        h.more.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                listener.onGroupMenu(group, v);
            }
        });
        h.edit.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                listener.onGroupRename(group);
            }
        });
        return convertView;
    }

    // ---------------- 网页 ----------------

    private View linkView(Row row, View convertView, ViewGroup parent) {
        LinkHolder h;
        if (convertView == null || !(convertView.getTag() instanceof LinkHolder)) {
            convertView = LayoutInflater.from(ctx).inflate(R.layout.item_link, parent, false);
            h = new LinkHolder();
            h.icon = (ImageView) convertView.findViewById(R.id.icon);
            h.title = (TextView) convertView.findViewById(R.id.title);
            h.domain = (TextView) convertView.findViewById(R.id.domain);
            h.more = (ImageButton) convertView.findViewById(R.id.more);
            convertView.setTag(h);
        } else {
            h = (LinkHolder) convertView.getTag();
        }

        final Link link = row.link;
        String t = link.title == null ? "" : link.title.trim();
        h.title.setText(t.isEmpty() ? Util.domain(link.url) : t);
        h.domain.setText(Util.domain(link.url));

        h.icon.setImageBitmap(null);
        h.icon.setTag(link.url);
        IconLoader.load(ctx, link.url, new IconLoader.Callback() {
            @Override
            public void onLoaded(String key, Bitmap bmp) {
                if (bmp != null && key.equals(h.icon.getTag())) {
                    h.icon.setImageBitmap(bmp);
                }
            }
        });

        convertView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                listener.onOpen(link);
            }
        });
        convertView.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                listener.onLinkLongPress(link, v, touchX, touchY);
                return true;
            }
        });
        h.more.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                listener.onLinkMenu(link, v);
            }
        });
        return convertView;
    }

    private static class GroupHolder {
        ImageView icon;
        TextView name;
        TextView count;
        ImageButton more;
        ImageButton edit;
    }

    private static class LinkHolder {
        ImageView icon;
        TextView title;
        TextView domain;
        ImageButton more;
    }
}
