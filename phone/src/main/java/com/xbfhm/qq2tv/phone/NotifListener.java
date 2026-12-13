package com.xbfhm.qq2tv.phone;

import android.app.Notification;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.util.Log;

import java.util.Locale;

public class NotifListener extends NotificationListenerService {

    private static final String TAG = "QQ2TV";
    private static String lastKey = "";
    private static long lastTime = 0L;

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        try {
            if (sbn == null) return;
            if (!Prefs.enabled(this)) return;

            String pkg = sbn.getPackageName();
            if (pkg == null || !allowed(pkg)) return;

            Notification n = sbn.getNotification();
            if (n == null) return;
            if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;

            Bundle ext = n.extras;
            if (ext == null) return;

            String title = cs(ext.getCharSequence(Notification.EXTRA_TITLE));
            String text = cs(ext.getCharSequence(Notification.EXTRA_TEXT));
            if (text.isEmpty()) text = cs(ext.getCharSequence(Notification.EXTRA_BIG_TEXT));
            if (text.isEmpty()) {
                CharSequence[] lines = ext.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
                if (lines != null && lines.length > 0) text = cs(lines[lines.length - 1]);
            }
            if (title.isEmpty() && text.isEmpty()) return;

            String app = label(pkg);
            String key = pkg + "|" + title + "|" + text;
            long now = System.currentTimeMillis();
            if (key.equals(lastKey) && now - lastTime < 60000L) return;
            lastKey = key;
            lastTime = now;

            Sender.send(getApplicationContext(), pkg, app, title, text, key + "|" + now, null);
        } catch (Throwable t) {
            Log.w(TAG, "notif: " + t);
        }
    }

    private boolean allowed(String pkg) {
        String list = Prefs.pkgs(this);
        if (list.trim().isEmpty()) return true;
        String p = pkg.toLowerCase(Locale.ROOT);
        for (String s : list.split(",")) {
            String x = s.trim().toLowerCase(Locale.ROOT);
            if (!x.isEmpty() && p.equals(x)) return true;
        }
        return false;
    }

    private String label(String pkg) {
        try {
            PackageManager pm = getPackageManager();
            return String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
        } catch (Throwable t) {
            return "QQ";
        }
    }

    private String cs(CharSequence c) {
        return c == null ? "" : c.toString().trim();
    }
}
