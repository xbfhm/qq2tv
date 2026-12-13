package com.xbfhm.qq2tv.phone;

import android.app.Notification;
import android.app.RemoteInput;
import android.content.ComponentName;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.util.Log;

import java.util.Locale;

public class NotifListener extends NotificationListenerService {

    private static final String TAG = "QQ2TV";

    /** 诊断信息：最近一条 QQ 通知的 actions / RemoteInput 情况，供主界面显示 */
    public static volatile String lastDiag = "";
    /** 监听服务是否还被系统绑着 */
    public static volatile boolean bound = false;

    /** 最近收到的通知原文，供回复时取用（key = 包名|标题） */
    private static final java.util.LinkedHashMap<String, StatusBarNotification> recent =
            new java.util.LinkedHashMap<String, StatusBarNotification>();
    private static final int RECENT_MAX = 30;

    private static String lastKey = "";
    private static long lastTime = 0L;

    @Override
    public void onListenerConnected() {
        bound = true;
        Log.i(TAG, "listener connected");
    }

    @Override
    public void onListenerDisconnected() {
        bound = false;
        Log.w(TAG, "listener disconnected, try rebind");
        if (Build.VERSION.SDK_INT >= 24) {
            try {
                requestRebind(new ComponentName(this, NotifListener.class));
            } catch (Throwable t) {
                Log.w(TAG, "rebind failed: " + t);
            }
        }
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        try {
            if (sbn == null) return;
            String pkg = sbn.getPackageName();
            if (pkg == null || !allowed(pkg)) return;

            Notification n = sbn.getNotification();
            if (n == null) return;

            saveDiag(pkg, n);

            if (!Prefs.enabled(this)) return;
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

            remember(pkg, title, sbn);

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

    private static void remember(String pkg, String title, StatusBarNotification sbn) {
        synchronized (recent) {
            String k = pkg + "|" + (title == null ? "" : title);
            recent.remove(k);
            recent.put(k, sbn);
            java.util.Iterator<String> it = recent.keySet().iterator();
            while (recent.size() > RECENT_MAX && it.hasNext()) {
                it.next();
                it.remove();
            }
        }
    }

    public static StatusBarNotification findRecent(String pkg, String title) {
        String p = pkg == null ? "" : pkg;
        String t = title == null ? "" : title.trim();
        synchronized (recent) {
            StatusBarNotification s = recent.get(p + "|" + t);
            if (s != null) return s;
            for (java.util.Map.Entry<String, StatusBarNotification> en : recent.entrySet()) {
                String k = en.getKey();
                if (k.startsWith(p + "|") && !t.isEmpty() && k.contains(t)) return en.getValue();
            }
        }
        return null;
    }

    private void saveDiag(String pkg, Notification n) {
        StringBuilder sb = new StringBuilder();
        sb.append("时间：").append(new java.text.SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault())
                .format(new java.util.Date()));
        sb.append("\n包名：").append(pkg);
        sb.append("\n标题：").append(cs(n.extras == null ? null : n.extras.getCharSequence(Notification.EXTRA_TITLE)));
        sb.append("\n内容：").append(cs(n.extras == null ? null : n.extras.getCharSequence(Notification.EXTRA_TEXT)));
        Notification.Action[] as = n.actions;
        sb.append("\nactions：").append(as == null ? 0 : as.length);
        if (as != null) {
            for (int i = 0; i < as.length; i++) {
                Notification.Action a = as[i];
                sb.append("\n  [").append(i).append("] ");
                sb.append(a.title == null ? "(无标题)" : a.title.toString());
                RemoteInput[] ris = a.getRemoteInputs();
                if (ris == null || ris.length == 0) {
                    sb.append("  直连输入=无");
                } else {
                    sb.append("  直连输入=有 key=");
                    for (RemoteInput ri : ris) sb.append(ri.getResultKey()).append(" ");
                }
            }
        }
        sb.append("\n可直连回复：").append(findReplyAction(n) == null ? "否" : "是");
        lastDiag = sb.toString();
        try {
            SharedPreferences sp = getSharedPreferences("qq2tv", MODE_PRIVATE);
            sp.edit().putString("lastDiag", lastDiag).apply();
        } catch (Throwable ignore) {
            // ignore
        }
    }

    public static Notification.Action findReplyAction(Notification n) {
        if (n == null || n.actions == null) return null;
        for (Notification.Action a : n.actions) {
            RemoteInput[] ris = a.getRemoteInputs();
            if (ris != null && ris.length > 0) return a;
        }
        return null;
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
