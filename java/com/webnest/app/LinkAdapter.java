package com.webnest.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

public class LinkAdapter extends BaseAdapter {

    public interface Listener {
        void onOpen(Link link);
        void onMenu(Link link, View anchor);
        void onLongPress(Link link, View anchor);
    }

    private final Context ctx;
    private final Listener listener;
    private List<Link> data = new ArrayList<>();

    public LinkAdapter(Context ctx, Listener listener) {
        this.ctx = ctx;
        this.listener = listener;
    }

    public void setData(List<Link> list) {
        data = (list == null) ? new ArrayList<Link>() : list;
        notifyDataSetChanged();
    }

    @Override
    public int getCount() {
        return data.size();
    }

    @Override
    public Object getItem(int position) {
        return data.get(position);
    }

    @Override
    public long getItemId(int position) {
        return data.get(position).id.hashCode();
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        final Holder h;
        if (convertView == null) {
            convertView = LayoutInflater.from(ctx).inflate(R.layout.item_link, parent, false);
            h = new Holder();
            h.icon = (ImageView) convertView.findViewById(R.id.icon);
            h.title = (TextView) convertView.findViewById(R.id.title);
            h.domain = (TextView) convertView.findViewById(R.id.domain);
            h.more = (ImageButton) convertView.findViewById(R.id.more);
            convertView.setTag(h);
        } else {
            h = (Holder) convertView.getTag();
        }

        final Link link = data.get(position);
        String t = link.title == null ? "" : link.title.trim();
        h.title.setText(t.isEmpty() ? Util.domain(link.url) : t);
        String sub = Util.domain(link.url);
        String g = link.group == null ? "" : link.group.trim();
        if (!g.isEmpty()) sub = sub + "  ·  " + g;
        h.domain.setText(sub);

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
                listener.onLongPress(link, v);
                return true;
            }
        });
        h.more.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                listener.onMenu(link, v);
            }
        });
        return convertView;
    }

    private static class Holder {
        ImageView icon;
        TextView title;
        TextView domain;
        ImageButton more;
    }
}
