package com.xbfhm.qq2tv.phone;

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

public final class Replier {

    public interface Cb {
        void done(boolean ok, String info);
    }

    private static final String TAG = "QQ2TV";

    private Replier() {
    }

    /**
     * 回复一条消息：优先走 QQ 通知自带的直连回复（RemoteInput），
     * 其次无障碍自动填字发送，最后复制+打开会话让用户粘贴。
     */
    public static void reply(final Context ctx, final String pkg, final String title,
                             final String text, final Cb cb) {
        final StatusBarNotification sbn = NotifListener.findRecent(pkg, title);

        if (sbn != null) {
            try {
                Notification n = sbn.getNotification();
                Notification.Action action = NotifListener.findReplyAction(n);
                if (action != null) {
                    RemoteInput[] ris = action.getRemoteInputs();
                    if (ris != null && ris.length > 0) {
                        Bundle res = new Bundle();
                        for (RemoteInput ri : ris) res.putCharSequence(ri.getResultKey(), text);
                        Intent fill = new Intent();
                        RemoteInput.addResultsToIntent(ris, fill, res);
                        action.actionIntent.send(ctx, 0, fill);
                        cb.done(true, "已通过 QQ 通知通道发送");
                        return;
                    }
                }
            } catch (Throwable t) {
                Log.w(TAG, "RemoteInput reply failed: " + t);
            }
        }

        boolean opened = openChat(ctx, sbn);
        if (AutoSendService.isReady()) {
            AutoSendService.sendAsync(text, opened, cb);
            return;
        }

        copy(ctx, text);
        cb.done(false, "这条会话不能直接发：文字已复制到剪贴板，已打开 QQ，粘贴后点发送");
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
