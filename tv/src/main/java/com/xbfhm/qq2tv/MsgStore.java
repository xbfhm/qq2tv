package com.xbfhm.qq2tv;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/** 消息缓存（最近 400 条），落盘，电视重启不丢。 */
public final class MsgStore {

    private static final String TAG = "QQ2TV";
    private static final int MAX = 400;
    private static final MsgStore I = new MsgStore();

    private final List<Message> list = new ArrayList<Message>();
    private Context ctx;
    private boolean loaded = false;

    private MsgStore() {
    }

    public static MsgStore get() {
        return I;
    }

    public synchronized void init(Context c) {
        if (loaded) return;
        ctx = c == null ? null : c.getApplicationContext();
        load();
        loaded = true;
    }

    public synchronized List<Message> snapshot() {
        return new ArrayList<Message>(list);
    }

    public synchronized void add(Message m) {
        if (m == null) return;
        list.add(0, m);
        while (list.size() > MAX) list.remove(list.size() - 1);
        save();
    }

    public synchronized void clear() {
        list.clear();
        save();
    }

    private File file() {
        return ctx == null ? null : new File(ctx.getFilesDir(), "messages.json");
    }

    private void load() {
        File f = file();
        if (f == null || !f.exists()) return;
        FileInputStream in = null;
        try {
            in = new FileInputStream(f);
            byte[] buf = new byte[(int) f.length()];
            int off = 0;
            while (off < buf.length) {
                int n = in.read(buf, off, buf.length - off);
                if (n <= 0) break;
                off += n;
            }
            JSONArray arr = new JSONArray(new String(buf, 0, off, "UTF-8"));
            list.clear();
            for (int i = 0; i < arr.length() && i < MAX; i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Message m = new Message();
                m.pkg = o.optString("pkg", "");
                m.app = o.optString("app", "QQ");
                m.title = o.optString("title", "");
                m.text = o.optString("text", "");
                m.time = o.optLong("time", 0L);
                m.key = o.optString("key", "");
                m.peerType = o.optString("peerType", "");
                m.peerId = o.optString("peerId", "");
                m.images = o.optString("images", "");
                m.imgFiles = o.optString("imgFiles", "");
                m.videos = o.optString("videos", "");
                m.senderId = o.optString("senderId", "");
                m.peerName = o.optString("peerName", "");
                m.senderName = o.optString("senderName", "");
                m.self = o.optBoolean("self", false);
                list.add(m);
            }
        } catch (Throwable t) {
            Log.w(TAG, "load store: " + t);
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Exception ignore) {
                }
            }
        }
    }

    private void save() {
        File f = file();
        if (f == null) return;
        FileOutputStream out = null;
        try {
            JSONArray arr = new JSONArray();
            for (Message m : list) {
                JSONObject o = new JSONObject();
                o.put("pkg", m.pkg);
                o.put("app", m.app);
                o.put("title", m.title);
                o.put("text", m.text);
                o.put("time", m.time);
                o.put("key", m.key);
                o.put("peerType", m.peerType);
                o.put("peerId", m.peerId);
                o.put("images", m.images);
                o.put("imgFiles", m.imgFiles);
                o.put("videos", m.videos);
                o.put("senderId", m.senderId);
                o.put("peerName", m.peerName);
                o.put("senderName", m.senderName);
                o.put("self", m.self);
                arr.put(o);
            }
            out = new FileOutputStream(f);
            out.write(arr.toString().getBytes("UTF-8"));
            out.flush();
        } catch (Throwable t) {
            Log.w(TAG, "save store: " + t);
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (Exception ignore) {
                }
            }
        }
    }
}
