package com.xbfhm.qq2tv.phone;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 锁屏/暂时发不出去时先存着的回复（最多 20 条），解锁后自动补发。
 */
public final class ReplyQueue {

    private static final String SP = "qq2tv";
    private static final String KEY = "replyq";
    private static final int MAX = 20;

    private ReplyQueue() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(SP, Context.MODE_PRIVATE);
    }

    public static synchronized void add(Context c, String pkg, String title, String text, String ackId) {
        try {
            JSONArray arr = read(c);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject x = arr.optJSONObject(i);
                if (x != null && x.optString("title").equals(title) && x.optString("text").equals(text)) return;
            }
            JSONObject o = new JSONObject();
            o.put("id", System.currentTimeMillis() + "_" + arr.length());
            o.put("pkg", pkg == null ? "" : pkg);
            o.put("title", title == null ? "" : title);
            o.put("text", text == null ? "" : text);
            o.put("t", System.currentTimeMillis());
            o.put("ack", ackId == null ? "" : ackId);
            arr.put(o);
            while (arr.length() > MAX) arr.remove(0);
            sp(c).edit().putString(KEY, arr.toString()).apply();
        } catch (Throwable t) {
            // ignore
        }
    }

    public static synchronized List<JSONObject> all(Context c) {
        List<JSONObject> out = new ArrayList<JSONObject>();
        try {
            JSONArray arr = read(c);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject x = arr.optJSONObject(i);
                if (x != null) out.add(x);
            }
        } catch (Throwable t) {
            // ignore
        }
        return out;
    }

    public static synchronized void remove(Context c, String id) {
        try {
            JSONArray arr = read(c);
            JSONArray next = new JSONArray();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject x = arr.optJSONObject(i);
                if (x == null) continue;
                if (!x.optString("id").equals(id)) next.put(x);
            }
            sp(c).edit().putString(KEY, next.toString()).apply();
        } catch (Throwable t) {
            // ignore
        }
    }

    public static synchronized int size(Context c) {
        return read(c).length();
    }

    private static JSONArray read(Context c) {
        try {
            String s = sp(c).getString(KEY, "");
            if (s == null || s.trim().isEmpty()) return new JSONArray();
            return new JSONArray(s);
        } catch (Throwable t) {
            return new JSONArray();
        }
    }
}
