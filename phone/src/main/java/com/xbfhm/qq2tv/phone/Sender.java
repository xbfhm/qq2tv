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

    private Sender() {
    }

    public static void send(final Context ctx, final String pkg, final String app,
                            final String title, final String text, final String key, final Cb cb) {
        final Context appCtx = ctx.getApplicationContext() == null ? ctx : ctx.getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                String ip = Prefs.ip(appCtx);
                if (ip.isEmpty()) ip = discover(appCtx, 1600);
                if (ip == null || ip.isEmpty()) {
                    cb2(cb, false, "没找到电视：请确认电视端 App 正在运行、手机和电视连同一个 WiFi");
                    return;
                }
                try {
                    JSONObject o = new JSONObject();
                    o.put("pkg", pkg == null ? "" : pkg);
                    o.put("app", app == null ? "" : app);
                    o.put("title", title == null ? "" : title);
                    o.put("text", text == null ? "" : text);
                    o.put("time", System.currentTimeMillis());
                    o.put("key", key == null ? "" : key);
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
                    cb2(cb, code == 200, "已发送 → " + ip + " (HTTP " + code + ")");
                } catch (Throwable t) {
                    Log.w("QQ2TV", "send: " + t);
                    cb2(cb, false, "发送失败：" + t);
                }
            }
        }, "qq2tv-send").start();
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
