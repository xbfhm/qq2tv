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

    public static long lastSeq(Context c) {
        return sp(c).getLong("lastSeq", 0L);
    }

    public static void setLastSeq(Context c, long v) {
        sp(c).edit().putLong("lastSeq", v).apply();
    }
}
