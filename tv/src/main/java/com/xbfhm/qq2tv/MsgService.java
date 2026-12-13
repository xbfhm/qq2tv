package com.xbfhm.qq2tv;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

/**
 * 常驻接收服务：App 界面关掉也继续监听 8787，来消息自动缓存，
 * 界面不在前台时把界面拉起来显示（20 秒内最多弹一次，避免刷屏）。
 */
public class MsgService extends Service implements MsgServer.Listener {

    public interface Ui {
        void onMessage(Message m);

        void onAck(String id);
    }

    private static final String TAG = "QQ2TV";
    private static final String CH = "qq2tv_recv";
    private static final int NID = 2001;
    private static final long POPUP_GAP = 20000L;

    public static volatile long lastSeen = 0L;
    public static volatile String lastAck = "";

    private static volatile Ui ui;
    private static volatile MsgService inst;

    private MsgServer server;
    private long lastPopup = 0L;

    public static void setUi(Ui u) {
        ui = u;
    }

    public static MsgServer server() {
        MsgService s = inst;
        return s == null ? null : s.server;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        inst = this;
        MsgStore.get().init(this);
        createChannel();
        try {
            startForeground(NID, note("正在接收消息"));
        } catch (Throwable t) {
            Log.w(TAG, "startForeground: " + t);
        }
        server = new MsgServer(this);
        server.start();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        try {
            if (server != null) server.stop();
        } catch (Throwable t) {
            // ignore
        }
        inst = null;
        super.onDestroy();
    }

    @Override
    public void onMessage(Message m) {
        lastSeen = System.currentTimeMillis();
        MsgStore.get().add(m);
        Ui u = ui;
        if (u != null) {
            try {
                u.onMessage(m);
                return;
            } catch (Throwable t) {
                Log.w(TAG, "ui cb: " + t);
            }
        }
        popup();
    }

    @Override
    public void onPing(String from) {
        lastSeen = System.currentTimeMillis();
    }

    @Override
    public void onReplyAck(String id) {
        lastAck = System.currentTimeMillis() + "|" + id;
        Ui u = ui;
        if (u != null) {
            try {
                u.onAck(id);
            } catch (Throwable t) {
                Log.w(TAG, "ack ui: " + t);
            }
        }
    }

    private void popup() {
        long now = System.currentTimeMillis();
        if (now - lastPopup < POPUP_GAP) return;
        lastPopup = now;
        try {
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            i.putExtra("fromService", true);
            startActivity(i);
        } catch (Throwable t) {
            Log.w(TAG, "popup: " + t);
        }
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                if (nm != null && nm.getNotificationChannel(CH) == null) {
                    NotificationChannel c = new NotificationChannel(CH, "消息接收", NotificationManager.IMPORTANCE_MIN);
                    c.setShowBadge(false);
                    nm.createNotificationChannel(c);
                }
            } catch (Throwable t) {
                Log.w(TAG, "channel: " + t);
            }
        }
    }

    private Notification note(String text) {
        Intent i = new Intent(this, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getActivity(this, 0, i, flags);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            b = new Notification.Builder(this, CH);
        } else {
            b = new Notification.Builder(this);
        }
        return b.setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("QQ 消息屏")
                .setContentText(text)
                .setOngoing(true)
                .setContentIntent(pi)
                .build();
    }
}
