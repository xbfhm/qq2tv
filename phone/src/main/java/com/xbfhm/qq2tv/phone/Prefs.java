package com.xbfhm.qq2tv.phone;

import android.content.Context;
import android.content.SharedPreferences;

public final class Prefs {

    private static final String NAME = "qq2tv";

    private Prefs() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    public static boolean enabled(Context c) {
        return sp(c).getBoolean("enabled", true);
    }

    public static void setEnabled(Context c, boolean v) {
        sp(c).edit().putBoolean("enabled", v).apply();
    }

    public static String ip(Context c) {
        return sp(c).getString("ip", "");
    }

    public static void setIp(Context c, String v) {
        sp(c).edit().putString("ip", v == null ? "" : v.trim()).apply();
    }

    public static String pkgs(Context c) {
        return sp(c).getString("pkgs", "com.tencent.mobileqq,com.tencent.tim");
    }

    public static void setPkgs(Context c, String v) {
        sp(c).edit().putString("pkgs", v == null ? "" : v.trim()).apply();
    }
}
