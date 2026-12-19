package com.xbfhm.qq2tv;

import android.content.Context;
import android.content.SharedPreferences;

public final class Prefs {

    private static final String NAME = "qq2tv";

    private Prefs() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    public static String server(Context c) {
        return sp(c).getString("server", "");
    }

    public static void setServer(Context c, String v) {
        sp(c).edit().putString("server", v == null ? "" : v.trim()).apply();
    }

    public static String token(Context c) {
        return sp(c).getString("token", "");
    }

    public static void setToken(Context c, String v) {
        sp(c).edit().putString("token", v == null ? "" : v.trim()).apply();
    }

    public static java.util.Set<String> pinned(Context c) {
        java.util.Set<String> set = new java.util.HashSet<String>();
        String v = sp(c).getString("pinned", "");
        for (String x : v.split(",")) {
            String t = x.trim();
            if (!t.isEmpty()) set.add(t);
        }
        return set;
    }

    public static void setPinned(Context c, java.util.Set<String> set) {
        StringBuilder sb = new StringBuilder();
        for (String x : set) {
            if (sb.length() > 0) sb.append(",");
            sb.append(x);
        }
        sp(c).edit().putString("pinned", sb.toString()).apply();
    }

    public static long lastSeq(Context c) {
        return sp(c).getLong("lastSeq", 0L);
    }

    public static void setLastSeq(Context c, long v) {
        sp(c).edit().putLong("lastSeq", v).apply();
    }
}
