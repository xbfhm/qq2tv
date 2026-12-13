package com.xbfhm.qq2tv;

import android.util.Log;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 接收手机端推送：TCP 8787 (HTTP POST /msg)，UDP 8789 用于局域网自动发现。
 */
public class MsgServer {

    public interface Listener {
        void onMessage(Message m);

        void onPing(String from);

        void onReplyAck(String id);
    }

    private static final String TAG = "QQ2TV";
    public static final int TCP_PORT = 8787;
    public static final int UDP_PORT = 8789;

    private final Listener listener;
    private volatile String pendingId = null;
    private volatile String pendingTitle = "";
    private volatile String pendingText = "";
    private volatile long pendingTime = 0L;

    private volatile String outId = null;
    private volatile String outTitle = "";
    private volatile String outText = "";
    private volatile long outTime = 0L;
    private final Map<String, Long> seen = new LinkedHashMap<String, Long>();
    private volatile boolean running = false;
    private ServerSocket serverSocket;
    private DatagramSocket udpSocket;

    public MsgServer(Listener l) {
        this.listener = l;
    }

    /** 电视端请求手机回复某条消息 */
    public void setPending(String id, String title, String text, long time) {
        pendingId = id;
        pendingTitle = title == null ? "" : title;
        pendingText = text == null ? "" : text;
        pendingTime = time;
    }

    public void clearPending(String id) {
        if (id == null || id.isEmpty() || id.equals(pendingId)) {
            pendingId = null;
            pendingTitle = "";
            pendingText = "";
            pendingTime = 0L;
        }
    }

    /** 电视上编辑好、等手机取走发送的回复 */
    public void setOutReply(String id, String title, String text, long time) {
        outId = id;
        outTitle = title == null ? "" : title;
        outText = text == null ? "" : text;
        outTime = time;
    }

    public void clearOutReply(String id) {
        if (id == null || id.isEmpty() || id.equals(outId)) {
            outId = null;
            outTitle = "";
            outText = "";
            outTime = 0L;
        }
    }

    public void start() {
        if (running) return;
        running = true;
        Thread t1 = new Thread(new Runnable() {
            @Override
            public void run() {
                acceptLoop();
            }
        }, "qq2tv-tcp");
        Thread t2 = new Thread(new Runnable() {
            @Override
            public void run() {
                udpLoop();
            }
        }, "qq2tv-udp");
        t1.setDaemon(true);
        t2.setDaemon(true);
        t1.start();
        t2.start();
    }

    public void stop() {
        running = false;
        try {
            if (serverSocket != null) serverSocket.close();
        } catch (Exception e) {
            // ignore
        }
        try {
            if (udpSocket != null) udpSocket.close();
        } catch (Exception e) {
            // ignore
        }
    }

    private void acceptLoop() {
        while (running) {
            if (serverSocket == null || serverSocket.isClosed()) {
                try {
                    serverSocket = new ServerSocket(TCP_PORT);
                    serverSocket.setReuseAddress(true);
                    Log.i(TAG, "tcp listening on " + TCP_PORT);
                } catch (Exception e) {
                    Log.e(TAG, "tcp bind failed: " + e);
                    sleep(3000);
                    continue;
                }
            }
            Socket s = null;
            try {
                s = serverSocket.accept();
                s.setSoTimeout(6000);
                handle(s);
            } catch (Exception e) {
                if (running) {
                    Log.w(TAG, "tcp: " + e);
                    sleep(500);
                }
            } finally {
                try {
                    if (s != null) s.close();
                } catch (Exception e) {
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

    private void handle(Socket s) throws Exception {
        InputStream in = s.getInputStream();
        String head = readHead(in);
        if (head == null || head.isEmpty()) {
            respond(s, 400, "{\"ok\":false}");
            return;
        }
        String[] lines = head.split("\r?\n");
        String first = lines.length > 0 ? lines[0].trim() : "";
        String[] parts = first.split(" ");
        String method = parts.length > 0 ? parts[0] : "";
        String path = parts.length > 1 ? parts[1] : "/";

        int len = 0;
        for (int i = 1; i < lines.length; i++) {
            String line = lines[i];
            int idx = line.indexOf(':');
            if (idx <= 0) continue;
            String k = line.substring(0, idx).trim().toLowerCase();
            String v = line.substring(idx + 1).trim();
            if (k.equals("content-length")) {
                try {
                    len = Integer.parseInt(v);
                } catch (Exception e) {
                    len = 0;
                }
            }
        }
        if (len < 0) len = 0;
        if (len > 65536) len = 65536;

        byte[] body = new byte[len];
        int off = 0;
        while (off < len) {
            int n = in.read(body, off, len - off);
            if (n <= 0) break;
            off += n;
        }

        String pathOnly = path;
        int q = pathOnly.indexOf('?');
        if (q >= 0) pathOnly = pathOnly.substring(0, q);
        if (pathOnly.isEmpty()) pathOnly = "/";

        if ("GET".equalsIgnoreCase(method) && pathOnly.equals("/ping")) {
            listener.onPing(s.getInetAddress() == null ? "" : s.getInetAddress().getHostAddress());
            respond(s, 200, "{\"ok\":true,\"name\":\"QQ2TV\"}");
            return;
        }

        if ("GET".equalsIgnoreCase(method) && pathOnly.equals("/pending")) {
            String id = pendingId;
            if (id == null) {
                respond(s, 200, "{\"ok\":true,\"pending\":null}");
            } else {
                JSONObject o = new JSONObject();
                o.put("id", id);
                o.put("title", pendingTitle);
                o.put("text", pendingText);
                o.put("time", pendingTime);
                respond(s, 200, "{\"ok\":true,\"pending\":" + o.toString() + "}");
            }
            return;
        }

        if ("GET".equalsIgnoreCase(method) && pathOnly.equals("/outbox")) {
            String id = outId;
            if (id == null) {
                respond(s, 200, "{\"ok\":true,\"reply\":null}");
            } else {
                JSONObject o = new JSONObject();
                o.put("id", id);
                o.put("title", outTitle);
                o.put("text", outText);
                o.put("time", outTime);
                respond(s, 200, "{\"ok\":true,\"reply\":" + o.toString() + "}");
            }
            return;
        }

        if ("POST".equalsIgnoreCase(method) && pathOnly.equals("/reply_ack")) {
            String ackId = "";
            try {
                JSONObject o = new JSONObject(new String(body, 0, off, StandardCharsets.UTF_8));
                ackId = o.optString("id", "");
            } catch (Throwable t) {
                Log.w(TAG, "reply_ack: " + t);
            }
            clearOutReply(ackId);
            try {
                listener.onReplyAck(ackId);
            } catch (Throwable t) {
                Log.w(TAG, "ack cb: " + t);
            }
            respond(s, 200, "{\"ok\":true}");
            return;
        }

        if ("POST".equalsIgnoreCase(method) && pathOnly.equals("/reply_done")) {
            try {
                JSONObject o = new JSONObject(new String(body, 0, off, StandardCharsets.UTF_8));
                clearPending(o.optString("id", ""));
            } catch (Throwable t) {
                Log.w(TAG, "reply_done: " + t);
            }
            respond(s, 200, "{\"ok\":true}");
            return;
        }

        if ("POST".equalsIgnoreCase(method) && (pathOnly.equals("/msg") || pathOnly.equals("/"))) {
            String raw = new String(body, 0, off, StandardCharsets.UTF_8);
            JSONObject o;
            try {
                o = new JSONObject(raw);
            } catch (Throwable t) {
                Log.w(TAG, "bad json: " + t);
                respond(s, 400, "{\"ok\":false,\"err\":\"bad json\"}");
                return;
            }
            Message m = new Message();
            m.pkg = o.optString("pkg", "");
            m.app = o.optString("app", "QQ");
            m.title = o.optString("title", "");
            m.text = o.optString("text", "");
            m.time = o.optLong("time", System.currentTimeMillis());
            m.key = o.optString("key", "");
            long now = System.currentTimeMillis();
            if (m.time <= 0 || m.time > now + 60000L) m.time = now;
            if (m.key.isEmpty()) m.key = m.pkg + "|" + m.title + "|" + m.text + "|" + m.time;
            if (m.app.isEmpty()) m.app = "QQ";

            if (isDuplicate(m.key)) {
                respond(s, 200, "{\"ok\":true,\"dup\":true}");
            } else {
                listener.onMessage(m);
                respond(s, 200, "{\"ok\":true}");
            }
            return;
        }

        respond(s, 404, "{\"ok\":false}");
    }

    private String readHead(InputStream in) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        int b;
        while ((b = in.read()) != -1) {
            bos.write(b);
            if (bos.size() > 16384) break;
            int n = bos.size();
            if (n >= 4) {
                byte[] a = bos.toByteArray();
                if (a[n - 4] == '\r' && a[n - 3] == '\n' && a[n - 2] == '\r' && a[n - 1] == '\n') break;
                if (a[n - 2] == '\n' && a[n - 1] == '\n') break;
            }
        }
        return bos.toString("UTF-8");
    }

    private void respond(Socket s, int code, String json) throws Exception {
        byte[] b = json.getBytes(StandardCharsets.UTF_8);
        String reason = code == 200 ? "OK" : (code == 400 ? "Bad Request" : "Not Found");
        String head = "HTTP/1.1 " + code + " " + reason + "\r\n"
                + "Content-Type: application/json; charset=utf-8\r\n"
                + "Content-Length: " + b.length + "\r\n"
                + "Connection: close\r\n\r\n";
        OutputStream out = s.getOutputStream();
        out.write(head.getBytes(StandardCharsets.UTF_8));
        out.write(b);
        out.flush();
    }

    private boolean isDuplicate(String key) {
        long now = System.currentTimeMillis();
        synchronized (seen) {
            Long t = seen.get(key);
            if (t != null && now - t < 180000L) return true;
            seen.put(key, now);
            Iterator<Map.Entry<String, Long>> it = seen.entrySet().iterator();
            while (seen.size() > 400 && it.hasNext()) {
                it.next();
                it.remove();
            }
            return false;
        }
    }

    private void udpLoop() {
        byte[] buf = new byte[256];
        while (running) {
            if (udpSocket == null || udpSocket.isClosed()) {
                try {
                    udpSocket = new DatagramSocket(UDP_PORT);
                    udpSocket.setBroadcast(true);
                    Log.i(TAG, "udp listening on " + UDP_PORT);
                } catch (Exception e) {
                    Log.e(TAG, "udp bind failed: " + e);
                    sleep(3000);
                    continue;
                }
            }
            try {
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                udpSocket.receive(p);
                String msg = new String(p.getData(), 0, p.getLength(), StandardCharsets.UTF_8).trim();
                if (msg.startsWith("QQ2TV_DISCOVER")) {
                    String model = android.os.Build.MODEL == null ? "TV" : android.os.Build.MODEL;
                    String reply = "QQ2TV|" + TCP_PORT + "|" + model.replace('|', ' ');
                    byte[] out = reply.getBytes(StandardCharsets.UTF_8);
                    udpSocket.send(new DatagramPacket(out, out.length, p.getAddress(), p.getPort()));
                }
            } catch (Exception e) {
                if (running) {
                    Log.w(TAG, "udp: " + e);
                    sleep(500);
                }
            }
        }
    }
}
