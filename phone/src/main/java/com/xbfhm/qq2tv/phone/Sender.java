package com.xbfhm.qq2tv.phone;

import android.content.Context;
import android.util.Log;

import org.json.JSONObject;

import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Enumeration;

public final class Sender {

    public interface Cb {
        void done(boolean ok, String info);
    }

    static final class Result {
        boolean ok;
        String info;

        Result(boolean ok, String info) {
            this.ok = ok;
            this.info = info;
        }
    }

    private Sender() {
    }

    /**
     * 发送一条消息到电视。失败会自动重新发现电视再试一次（应对电视 IP 变化）。
     */
    public static void send(final Context ctx, final String pkg, final String app,
                            final String title, final String text, final String key, final Cb cb) {
        final Context appCtx = ctx.getApplicationContext() == null ? ctx : ctx.getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                String lastErr = "未知错误";
                JSONObject o = build(pkg, app, title, text, key);
                for (int attempt = 0; attempt < 2; attempt++) {
                    String ip = Prefs.ip(appCtx);
                    if (ip.isEmpty()) ip = discover(appCtx, 1600);
                    if (ip == null || ip.isEmpty()) {
                        lastErr = "没找到电视（消息已存队列，电视开机会补发）";
                        sleep(600);
                        continue;
                    }
                    Result r = post(ip, o);
                    if (r.ok) {
                        cb2(cb, true, r.info);
                        return;
                    }
                    lastErr = r.info;
                    Prefs.setIp(appCtx, "");
                    sleep(700);
                }
                Outbox.add(appCtx, o);
                lastErr = lastErr + "（已存入待发送队列，电视恢复后自动补发）";
                cb2(cb, false, lastErr);
            }
        }, "qq2tv-send").start();
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (Exception ignore) {
            // ignore
        }
    }

    public static JSONObject build(String pkg, String app, String title, String text, String key) {
        JSONObject o = new JSONObject();
        try {
            o.put("pkg", pkg == null ? "" : pkg);
            o.put("app", app == null ? "" : app);
            o.put("title", title == null ? "" : title);
            o.put("text", text == null ? "" : text);
            o.put("time", System.currentTimeMillis());
            o.put("key", key == null ? "" : key);
        } catch (Throwable t) {
            // ignore
        }
        return o;
    }

    static Result post(String ip, JSONObject o) {
        try {
            byte[] body = o.toString().getBytes(StandardCharsets.UTF_8);

            HttpURLConnection c = (HttpURLConnection) new URL("http://" + ip + ":8787/msg").openConnection();
            c.setConnectTimeout(4000);
            c.setReadTimeout(4000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setFixedLengthStreamingMode(body.length);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            OutputStream os = c.getOutputStream();
            os.write(body);
            os.flush();
            os.close();
            int code = c.getResponseCode();
            c.disconnect();
            if (code == 200) return new Result(true, "已发送 → " + ip);
            return new Result(false, "电视返回 HTTP " + code + "（" + ip + "）");
        } catch (Throwable t) {
            Log.w("QQ2TV", "send: " + t);
            return new Result(false, "发送失败：" + t);
        }
    }

    private static void cb2(Cb cb, boolean ok, String info) {
        if (cb != null) {
            try {
                cb.done(ok, info);
            } catch (Throwable t) {
                // ignore
            }
        }
    }

    /** 通知电视：电视上写的那条回复已经送出去了 */
    public static void postReplyAck(final Context ctx, final String id) {
        if (id == null || id.isEmpty()) return;
        final Context appCtx = ctx.getApplicationContext() == null ? ctx : ctx.getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                String ip = Prefs.ip(appCtx);
                if (ip.isEmpty()) ip = discover(appCtx, 1200);
                if (ip == null || ip.isEmpty()) return;
                HttpURLConnection c = null;
                try {
                    JSONObject o = new JSONObject();
                    o.put("id", id);
                    byte[] body = o.toString().getBytes(StandardCharsets.UTF_8);
                    c = (HttpURLConnection) new URL("http://" + ip + ":8787/reply_ack").openConnection();
                    c.setConnectTimeout(3000);
                    c.setReadTimeout(3000);
                    c.setRequestMethod("POST");
                    c.setDoOutput(true);
                    c.setFixedLengthStreamingMode(body.length);
                    c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                    OutputStream os = c.getOutputStream();
                    os.write(body);
                    os.flush();
                    os.close();
                    c.getResponseCode();
                } catch (Throwable t) {
                    Log.w("QQ2TV", "reply_ack: " + t);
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
        }, "qq2tv-replyack").start();
    }

    /** 通知电视：这条回复请求已经处理完 */
    public static void postReplyDone(final Context ctx, final String id) {
        if (id == null || id.isEmpty()) return;
        final Context appCtx = ctx.getApplicationContext() == null ? ctx : ctx.getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                String ip = Prefs.ip(appCtx);
                if (ip.isEmpty()) ip = discover(appCtx, 1200);
                if (ip == null || ip.isEmpty()) return;
                HttpURLConnection c = null;
                try {
                    JSONObject o = new JSONObject();
                    o.put("id", id);
                    byte[] body = o.toString().getBytes(StandardCharsets.UTF_8);
                    c = (HttpURLConnection) new URL("http://" + ip + ":8787/reply_done").openConnection();
                    c.setConnectTimeout(3000);
                    c.setReadTimeout(3000);
                    c.setRequestMethod("POST");
                    c.setDoOutput(true);
                    c.setFixedLengthStreamingMode(body.length);
                    c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                    OutputStream os = c.getOutputStream();
                    os.write(body);
                    os.flush();
                    os.close();
                    c.getResponseCode();
                } catch (Throwable t) {
                    Log.w("QQ2TV", "reply_done: " + t);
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
        }, "qq2tv-replydone").start();
    }

    public static String discover(Context ctx, int timeoutMs) {
        Context appCtx = ctx.getApplicationContext() == null ? ctx : ctx.getApplicationContext();
        DatagramSocket s = null;
        try {
            s = new DatagramSocket();
            s.setBroadcast(true);
            s.setSoTimeout(400);
            byte[] q = "QQ2TV_DISCOVER".getBytes(StandardCharsets.UTF_8);
            sendToAll(s, q);
            long end = System.currentTimeMillis() + timeoutMs;
            byte[] buf = new byte[256];
            while (System.currentTimeMillis() < end) {
                try {
                    DatagramPacket p = new DatagramPacket(buf, buf.length);
                    s.receive(p);
                    String r = new String(p.getData(), 0, p.getLength(), StandardCharsets.UTF_8);
                    if (r.startsWith("QQ2TV|")) {
                        String ip = p.getAddress().getHostAddress();
                        Prefs.setIp(appCtx, ip);
                        return ip;
                    }
                } catch (Exception ignore) {
                    // timeout slice, keep waiting
                }
            }
        } catch (Throwable t) {
            Log.w("QQ2TV", "discover: " + t);
        } finally {
            if (s != null) {
                try {
                    s.close();
                } catch (Exception ignore) {
                    // ignore
                }
            }
        }
        return null;
    }

    private static void sendToAll(DatagramSocket s, byte[] q) {
        try {
            s.send(new DatagramPacket(q, q.length, InetAddress.getByName("255.255.255.255"), 8789));
        } catch (Exception ignore) {
            // ignore
        }
        try {
            Enumeration<NetworkInterface> ifs = NetworkInterface.getNetworkInterfaces();
            while (ifs != null && ifs.hasMoreElements()) {
                NetworkInterface ni = ifs.nextElement();
                if (ni == null || !ni.isUp() || ni.isLoopback()) continue;
                for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
                    InetAddress b = ia.getBroadcast();
                    if (b == null) continue;
                    try {
                        s.send(new DatagramPacket(q, q.length, b, 8789));
                    } catch (Exception ignore) {
                        // ignore
                    }
                }
            }
        } catch (Throwable ignore) {
            // ignore
        }
    }
}
