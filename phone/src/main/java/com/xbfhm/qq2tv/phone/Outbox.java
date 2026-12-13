package com.xbfhm.qq2tv.phone;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 待发送队列：电视没开/断网时先存着，电视恢复后按顺序补发。
 */
public final class Outbox {

    private static final String SP = "qq2tv";
    private static final String KEY = "outbox";
    private static final int MAX = 100;

    private Outbox() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(SP, Context.MODE_PRIVATE);
    }

    public static synchronized void add(Context c, JSONObject o) {
        try {
            JSONArray arr = read(c);
            String k = o.optString("key", "");
            for (int i = 0; i < arr.length(); i++) {
                JSONObject x = arr.optJSONObject(i);
                if (x != null && x.optString("key", "").equals(k)) return;
            }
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

    public static synchronized void remove(Context c, String key) {
        try {
            JSONArray arr = read(c);
            JSONArray next = new JSONArray();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject x = arr.optJSONObject(i);
                if (x == null) continue;
                if (!x.optString("key", "").equals(key)) next.put(x);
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
