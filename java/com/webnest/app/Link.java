package com.webnest.app;

import org.json.JSONObject;

import java.util.UUID;

public class Link {

    public String id;
    public String title;
    public String url;
    public String group;
    public long created;

    public Link() {
    }

    public Link(String url, String title, String group) {
        this.id = UUID.randomUUID().toString();
        this.url = url;
        this.title = title == null ? "" : title;
        this.group = group == null ? "" : group;
        this.created = System.currentTimeMillis();
    }

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("id", id);
            o.put("title", title == null ? "" : title);
            o.put("url", url == null ? "" : url);
            o.put("group", group == null ? "" : group);
            o.put("created", created);
        } catch (Exception ignored) {
        }
        return o;
    }

    public static Link fromJson(JSONObject o) {
        Link l = new Link();
        String id = o.optString("id", "");
        l.id = id.isEmpty() ? UUID.randomUUID().toString() : id;
        l.title = o.optString("title", "");
        l.url = o.optString("url", "");
        l.group = o.optString("group", "");
        l.created = o.optLong("created", System.currentTimeMillis());
        return l;
    }
}
