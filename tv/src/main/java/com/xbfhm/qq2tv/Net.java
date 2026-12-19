package com.xbfhm.qq2tv;

import android.content.Context;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;

/** 访问桥接服务的统一入口（带 token）。 */
public final class Net {

    private Net() {
    }

    /** 本机局域网 IPv4（电视机的 192.168.x.x） */
    public static String localIp() {
        try {
            java.util.Enumeration<java.net.NetworkInterface> ifs = java.net.NetworkInterface.getNetworkInterfaces();
            String fallback = null;
            while (ifs != null && ifs.hasMoreElements()) {
                java.net.NetworkInterface ni = ifs.nextElement();
                if (ni == null) continue;
                String name = ni.getName() == null ? "" : ni.getName();
                if (name.startsWith("lo")) continue;
                java.util.Enumeration<java.net.InetAddress> addrs = ni.getInetAddresses();
                while (addrs != null && addrs.hasMoreElements()) {
                    java.net.InetAddress a = addrs.nextElement();
                    if (!(a instanceof java.net.Inet4Address)) continue;
                    if (a.isLoopbackAddress()) continue;
                    String ip = a.getHostAddress();
                    if (ip == null) continue;
                    if (name.startsWith("wlan") || name.startsWith("eth")) return ip;
                    if (fallback == null) fallback = ip;
                }
            }
            if (fallback != null) return fallback;
        } catch (Throwable t) {
            // ignore
        }
        return "0.0.0.0";
    }

    public static String base(Context c) {
        String s = Prefs.server(c);
        if (s == null) return "";
        s = s.trim();
        if (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }

    public static boolean isServerMode(Context c) {
        return !base(c).isEmpty();
    }

    public static String url(Context c, String path) {
        String b = base(c);
        String tok = Prefs.token(c);
        String sep = path.contains("?") ? "&" : "?";
        String enc;
        try {
            enc = URLEncoder.encode(tok == null ? "" : tok, "UTF-8");
        } catch (Exception e) {
            enc = "";
        }
        return b + path + sep + "token=" + enc;
    }

    public static String get(Context c, String path) throws Exception {
        return getUrl(url(c, path), 15000);
    }

    public static String get(Context c, String path, int timeout) throws Exception {
        return getUrl(url(c, path), timeout);
    }

    public static String getUrl(String u, int timeout) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(u).openConnection();
        conn.setConnectTimeout(5000);
        conn.setReadTimeout(timeout);
        conn.setRequestMethod("GET");
        int code = conn.getResponseCode();
        InputStream in = code == 200 ? conn.getInputStream() : conn.getErrorStream();
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        if (in != null) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        }
        conn.disconnect();
        if (code != 200) throw new IllegalStateException("HTTP " + code);
        return new String(bos.toByteArray(), "UTF-8");
    }

    public static byte[] getBytesUrl(String u, int timeout) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(u).openConnection();
        conn.setConnectTimeout(5000);
        conn.setReadTimeout(timeout);
        conn.setRequestMethod("GET");
        int code = conn.getResponseCode();
        if (code != 200) {
            conn.disconnect();
            throw new IllegalStateException("HTTP " + code);
        }
        InputStream in = conn.getInputStream();
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        conn.disconnect();
        return bos.toByteArray();
    }

    public static String postJson(Context c, String path, JSONObject body) throws Exception {
        String u = url(c, path);
        byte[] data = body == null ? new byte[0] : body.toString().getBytes("UTF-8");
        HttpURLConnection conn = (HttpURLConnection) new URL(u).openConnection();
        conn.setConnectTimeout(5000);
        conn.setReadTimeout(10000);
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setFixedLengthStreamingMode(data.length);
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        OutputStream os = conn.getOutputStream();
        os.write(data);
        os.flush();
        os.close();
        int code = conn.getResponseCode();
        InputStream in = code == 200 ? conn.getInputStream() : conn.getErrorStream();
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        if (in != null) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        }
        conn.disconnect();
        return new String(bos.toByteArray(), "UTF-8");
    }
}
