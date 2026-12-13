package com.xbfhm.qq2tv.phone;

import android.app.KeyguardManager;
import android.app.Notification;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.service.notification.StatusBarNotification;
import android.util.Log;

import org.json.JSONObject;

public final class Replier {

    public interface Cb {
        void done(boolean ok, String info);
    }

    private static final String TAG = "QQ2TV";

    private Replier() {
    }

    public static boolean isLocked(Context ctx) {
        try {
            KeyguardManager km = (KeyguardManager) ctx.getSystemService(Context.KEYGUARD_SERVICE);
            return km != null && km.isKeyguardLocked();
        } catch (Throwable t) {
            return false;
        }
    }

    public static void reply(Context ctx, String pkg, String title, String text, Cb cb) {
        reply(ctx, pkg, title, text, "", cb);
    }

    /** 主入口：优先通知直连回复；锁屏时排队等解锁；解锁后走无障碍或剪贴板 */
    public static void reply(Context ctx, String pkg, String title, String text, String ackId, Cb cb) {
        StatusBarNotification sbn = NotifListener.findRecent(pkg, title);
        if (sendViaNotification(ctx, sbn, text)) {
            cb.done(true, "已通过 QQ 通知通道发送");
            return;
        }
        if (isLocked(ctx)) {
            ReplyQueue.add(ctx, pkg, title, text, ackId);
            cb.done(false, "手机锁屏中，已排队，解锁后自动发送");
            return;
        }
        if (AutoSendService.isReady()) {
            boolean opened = openChat(ctx, sbn);
            AutoSendService.sendAsync(text, opened, cb);
            return;
        }
        copy(ctx, text);
        openChat(ctx, sbn);
        cb.done(false, "这条会话不能直接发：文字已复制，已打开 QQ，粘贴后点发送");
    }

    /**
     * 队列补发：只在解锁状态尝试。
     * 返回 true 表示已经发起（直连已成功，或无障碍流程已启动）。
     */
    public static boolean retryOne(final Context ctx, JSONObject item, final Runnable onSuccess) {
        if (isLocked(ctx)) return false;
        final String pkg = item.optString("pkg", "com.tencent.mobileqq");
        final String title = item.optString("title", "");
        final String text = item.optString("text", "");
        if (text.isEmpty()) return false;

        StatusBarNotification sbn = NotifListener.findRecent(pkg, title);
        if (sendViaNotification(ctx, sbn, text)) {
            onSuccess.run();
            return true;
        }
        if (AutoSendService.isReady()) {
            boolean opened = openChat(ctx, sbn);
            AutoSendService.sendAsync(text, opened, new Cb() {
                @Override
                public void done(boolean ok, String info) {
                    if (ok) onSuccess.run();
                }
            });
            return true;
        }
        return false;
    }

    static boolean sendViaNotification(Context ctx, StatusBarNotification sbn, String text) {
        if (sbn == null) return false;
        try {
            Notification n = sbn.getNotification();
            Notification.Action action = NotifListener.findReplyAction(n);
            if (action == null) return false;
            RemoteInput[] ris = action.getRemoteInputs();
            if (ris == null || ris.length == 0) return false;
            Bundle res = new Bundle();
            for (RemoteInput ri : ris) res.putCharSequence(ri.getResultKey(), text);
            Intent fill = new Intent();
            RemoteInput.addResultsToIntent(ris, fill, res);
            action.actionIntent.send(ctx, 0, fill);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "RemoteInput reply failed: " + t);
            return false;
        }
    }

    static boolean openChat(Context ctx, StatusBarNotification sbn) {
        try {
            if (sbn != null && sbn.getNotification() != null) {
                PendingIntent pi = sbn.getNotification().contentIntent;
                if (pi != null) {
                    pi.send();
                    return true;
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "openChat: " + t);
        }
        try {
            Intent i = ctx.getPackageManager().getLaunchIntentForPackage("com.tencent.mobileqq");
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(i);
                return true;
            }
        } catch (Throwable t) {
            Log.w(TAG, "launch qq: " + t);
        }
        return false;
    }

    static void copy(Context ctx, String text) {
        try {
            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("qq2tv-reply", text));
        } catch (Throwable t) {
            Log.w(TAG, "copy: " + t);
        }
    }
}
