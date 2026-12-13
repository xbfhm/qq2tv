package com.xbfhm.qq2tv.phone;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

import android.content.Intent;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * 常驻前台服务：每 20 秒给电视发心跳（GET /ping），
 * 顺便把进程钉住，避免省电模式/系统清理把通知监听杀掉。
 */
public class ForwardService extends Service {

    private static final String CH = "qq2tv_fg";
    private static final int NID = 1001;
    private static final String TAG = "QQ2TV";

    /** 最近一次心跳结果，供主界面显示 */
    public static volatile boolean online = false;
    public static volatile String status = "未启动";

    private volatile boolean running = true;
    private volatile String lastPendingId = "";
    private volatile String lastOutId = "";
    private BroadcastReceiver unlockReceiver;
    private Thread worker;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
        try {
            startForeground(NID, buildNote("正在连接电视…"));
        } catch (Throwable t) {
            Log.w(TAG, "startForeground failed: " + t);
        }
        try {
            unlockReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent i) {
                    new Thread(new Runnable() {
                        @Override
                        public void run() {
                            retryQueuedReplies();
                        }
                    }, "qq2tv-unlock").start();
                }
            };
            registerReceiver(unlockReceiver, new IntentFilter(Intent.ACTION_USER_PRESENT));
        } catch (Throwable t) {
            Log.w(TAG, "register unlock: " + t);
        }

        worker = new Thread(new Runnable() {
            @Override
            public void run() {
                loop();
            }
        }, "qq2tv-heartbeat");
        worker.setDaemon(true);
        worker.start();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        try {
            if (unlockReceiver != null) unregisterReceiver(unlockReceiver);
        } catch (Throwable t) {
            // ignore
        }
        super.onDestroy();
    }

    private void loop() {
        while (running) {
            boolean ok = false;
            String text;
            try {
                String ip = Prefs.ip(this);
                if (ip.isEmpty()) ip = Sender.discover(this, 1500);
                if (ip != null && !ip.isEmpty()) {
                    ok = ping(ip);
                    if (ok) {
                        text = "已连接 " + ip;
                    } else {
                        text = "连不上 " + ip + "，重试中";
                        Prefs.setIp(this, "");
                    }
                } else {
                    text = "没找到电视，正在搜索";
                }
            } catch (Throwable t) {
                text = "心跳异常：" + t;
            }
            online = ok;
            status = text;
            note(text);
            if (!ok) {
                sleep(5000);
                continue;
            }
            try {
                flushOutbox(Prefs.ip(this));
            } catch (Throwable t) {
                Log.w(TAG, "flush: " + t);
            }
            // 在线时每 3 秒拉一次「待回复」请求，21 秒后再 ping 一次
            for (int i = 0; i < 7 && running; i++) {
                try {
                    pollPending(Prefs.ip(this));
                    pollOutbox(Prefs.ip(this));
                    retryQueuedReplies();
                } catch (Throwable t) {
                    Log.w(TAG, "poll: " + t);
                }
                sleep(3000);
            }
        }
    }

    private void note(String text) {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NID, buildNote(text));
        } catch (Throwable ignore) {
            // ignore
        }
    }

    private void flushOutbox(String ip) {
        if (ip == null || ip.isEmpty()) return;
        java.util.List<JSONObject> items = Outbox.all(this);
        for (JSONObject o : items) {
            if (!running) return;
            Sender.Result r = Sender.post(ip, o);
            if (!r.ok) return;
            Outbox.remove(this, o.optString("key", ""));
        }
    }

    private void retryQueuedReplies() {
        if (Replier.isLocked(this)) return;
        java.util.List<JSONObject> items = ReplyQueue.all(this);
        if (items.isEmpty()) return;
        JSONObject first = items.get(0);
        final String id = first.optString("id", "");
        try {
            final String ackId = first.optString("ack", "");
            boolean started = Replier.retryOne(this, first, new Runnable() {
                @Override
                public void run() {
                    ReplyQueue.remove(ForwardService.this, id);
                    status = "锁屏时排队的回复已发送";
                    note(status);
                    if (!ackId.isEmpty()) Sender.postReplyAck(ForwardService.this, ackId);
                }
            });
            if (!started && !Replier.isLocked(this) && !AutoSendService.isReady()) {
                // 直连和无障碍都用不了：复制到剪贴板后清掉，避免无限重试
                Replier.copy(this, first.optString("text", ""));
                ReplyQueue.remove(this, id);
                status = "排队的回复已复制到剪贴板，去 QQ 粘贴发送";
                note(status);
            }
        } catch (Throwable t) {
            Log.w(TAG, "retry queue: " + t);
        }
    }

    private void pollOutbox(String ip) {
        if (ip == null || ip.isEmpty()) return;
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL("http://" + ip + ":8787/outbox").openConnection();
            c.setConnectTimeout(2500);
            c.setReadTimeout(2500);
            c.setRequestMethod("GET");
            if (c.getResponseCode() != 200) return;
            String body = readAll(c);
            JSONObject o = new JSONObject(body);
            JSONObject r = o.optJSONObject("reply");
            if (r == null) {
                lastOutId = "";
                return;
            }
            final String id = r.optString("id", "");
            if (id.isEmpty() || id.equals(lastOutId)) return;
            lastOutId = id;
            final String title = r.optString("title", "");
            final String text = r.optString("text", "");
            status = "电视发来回复，正在送进 QQ…";
            note(status);
            Replier.reply(getApplicationContext(), "com.tencent.mobileqq", title, text, id, new Replier.Cb() {
                @Override
                public void done(boolean ok, String info) {
                    Log.i(TAG, "tv reply: " + ok + " " + info);
                    status = "电视回复：" + info;
                    note(status);
                    if (ok) Sender.postReplyAck(ForwardService.this, id);
                }
            });
        } catch (Throwable t) {
            Log.w(TAG, "outbox: " + t);
        } finally {
            if (c != null) {
                try {
                    c.disconnect();
                } catch (Throwable ignore) {
                    // ignore
                }
            }
        }
    }

    private String readAll(HttpURLConnection c) throws Exception {
        java.io.InputStream in = c.getInputStream();
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[1024];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }

    private void pollPending(String ip) {
        if (ip == null || ip.isEmpty()) return;
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL("http://" + ip + ":8787/pending").openConnection();
            c.setConnectTimeout(2500);
            c.setReadTimeout(2500);
            c.setRequestMethod("GET");
            if (c.getResponseCode() != 200) return;
            InputStream in = c.getInputStream();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[1024];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            JSONObject o = new JSONObject(new String(bos.toByteArray(), StandardCharsets.UTF_8));
            JSONObject p = o.optJSONObject("pending");
            if (p == null) {
                lastPendingId = "";
                return;
            }
            String id = p.optString("id", "");
            if (id.isEmpty() || id.equals(lastPendingId)) return;
            lastPendingId = id;
            openReply(id, p.optString("title", ""), p.optString("text", ""));
        } catch (Throwable t) {
            Log.w(TAG, "pending: " + t);
        } finally {
            if (c != null) {
                try {
                    c.disconnect();
                } catch (Throwable ignore) {
                    // ignore
                }
            }
        }
    }

    private void openReply(String id, String title, String text) {
        try {
            Intent i = new Intent(this, ReplyActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            i.putExtra("id", id);
            i.putExtra("title", title);
            i.putExtra("text", text);
            startActivity(i);
        } catch (Throwable t) {
            Log.w(TAG, "openReply: " + t);
        }
    }

    private boolean ping(String ip) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL("http://" + ip + ":8787/ping").openConnection();
            c.setConnectTimeout(2500);
            c.setReadTimeout(2500);
            c.setRequestMethod("GET");
            int code = c.getResponseCode();
            return code == 200;
        } catch (Throwable t) {
            return false;
        } finally {
            if (c != null) {
                try {
                    c.disconnect();
                } catch (Throwable ignore) {
                    // ignore
                }
            }
        }
    }

    private void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (Exception ignore) {
            // ignore
        }
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                if (nm != null && nm.getNotificationChannel(CH) == null) {
                    NotificationChannel c = new NotificationChannel(CH, "转发服务", NotificationManager.IMPORTANCE_MIN);
                    c.setShowBadge(false);
                    nm.createNotificationChannel(c);
                }
            } catch (Throwable t) {
                Log.w(TAG, "channel: " + t);
            }
        }
    }

    private Notification buildNote(String text) {
        Intent i = new Intent(this, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getActivity(this, 0, i, flags);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            b = new Notification.Builder(this, CH);
        } else {
            b = new Notification.Builder(this);
        }
        b.setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("QQ 消息屏")
                .setContentText(text)
                .setOngoing(true)
                .setContentIntent(pi);
        return b.build();
    }
}
