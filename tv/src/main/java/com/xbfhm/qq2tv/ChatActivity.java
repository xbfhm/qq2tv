package com.xbfhm.qq2tv;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 单个会话的聊天页。 */
public class ChatActivity extends Activity {

    private String type = "", peer = "", name = "";
    private ListView list;
    private ChatAdapter adapter;

    private final List<Message> items = new ArrayList<Message>();
    private final List<Message> history = new ArrayList<Message>();
    private final Handler ui = new Handler(Looper.getMainLooper());

    private int selected = -1;
    private int lastCount = -1;
    private boolean inited = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_chat);

        type = getIntent().getStringExtra("type");
        peer = getIntent().getStringExtra("peer");
        name = getIntent().getStringExtra("name");
        if (type == null) type = "";
        if (peer == null) peer = "";
        if (name == null) name = "";
        ((TextView) findViewById(R.id.chatTitle)).setText(name);

        list = (ListView) findViewById(R.id.chatList);
        adapter = new ChatAdapter();
        list.setAdapter(adapter);
        list.setItemsCanFocus(false);

        rebuild();
        loadHistory();
        ui.post(tick);
    }

    @Override
    protected void onResume() {
        super.onResume();
        MainActivity.setOpenChat(type + ":" + peer);
        rebuild();
    }

    @Override
    protected void onPause() {
        MainActivity.setOpenChat("");
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            rebuild();
            ui.postDelayed(this, 1200);
        }
    };

    private void loadHistory() {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String resp = Net.get(ChatActivity.this, "/tv/history?type=" + type + "&id=" + peer + "&count=40");
                    JSONObject o = new JSONObject(resp);
                    JSONArray arr = o.optJSONArray("messages");
                    List<Message> hs = new ArrayList<Message>();
                    if (arr != null) {
                        for (int i = 0; i < arr.length(); i++) {
                            JSONObject x = arr.optJSONObject(i);
                            if (x == null) continue;
                            Message m = new Message();
                            m.pkg = "hist";
                            m.peerType = type;
                            m.peerId = peer;
                            m.peerName = name;
                            m.senderName = x.optString("sender_name", "");
                            m.senderId = x.optString("sender", "");
                            m.text = x.optString("text", "");
                            m.time = x.optLong("time", 0) * 1000L;
                            m.self = x.optBoolean("self", false);
                            m.images = joinArr(x.optJSONArray("images"));
                            m.imgFiles = joinArr(x.optJSONArray("imgfiles"));
                            m.videos = joinArr(x.optJSONArray("videos"));
                            m.key = "h" + m.time + "_" + m.text.hashCode();
                            hs.add(m);
                        }
                    }
                    synchronized (ChatActivity.this) {
                        history.clear();
                        history.addAll(hs);
                    }
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            rebuild();
                        }
                    });
                } catch (Throwable t) {
                    // 历史加载失败不影响聊天
                }
            }
        }, "qq2tv-hist").start();
    }

    private static String joinArr(JSONArray a) {
        if (a == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < a.length(); i++) {
            String s = a.optString(i, "");
            if (s.isEmpty()) continue;
            if (sb.length() > 0) sb.append(",");
            sb.append(s);
        }
        return sb.toString();
    }

    private static String dedupeKey(Message m) {
        return (m.self ? "1" : "0") + "|" + m.senderName + "|" + m.time + "|" + m.text;
    }

    private void rebuild() {
        List<Message> snap = MsgStore.get().snapshot();
        Map<String, Message> uniq = new LinkedHashMap<String, Message>();
        synchronized (this) {
            for (Message m : history) uniq.put(dedupeKey(m), m);
        }
        for (int i = snap.size() - 1; i >= 0; i--) {
            Message m = snap.get(i);
            if (!type.equals(m.peerType) || !peer.equals(m.peerId)) continue;
            uniq.put(dedupeKey(m), m);
        }
        List<Message> all = new ArrayList<Message>(uniq.values());
        Collections.sort(all, new Comparator<Message>() {
            @Override
            public int compare(Message a, Message b) {
                return Long.compare(a.time, b.time);
            }
        });
        if (selected < 0) selected = all.size() - 1;
        if (all.size() != items.size()) {
            boolean grow = all.size() > items.size();
            if (items.isEmpty() || grow) selected = all.size() - 1;
        }
        items.clear();
        items.addAll(all);
        if (selected >= items.size()) selected = items.size() - 1;
        adapter.notifyDataSetChanged();
        if (!items.isEmpty()) list.setSelection(Math.max(0, selected));
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        if (!handled(k)) return super.dispatchKeyEvent(e);
        if (e.getAction() != KeyEvent.ACTION_DOWN) return true;
        if (k == KeyEvent.KEYCODE_BACK) {
            finish();
            return true;
        }
        if (k == KeyEvent.KEYCODE_MENU) {
            openCompose();
            return true;
        }
        if (items.isEmpty()) return true;
        if (k == KeyEvent.KEYCODE_DPAD_UP) {
            move(-1);
        } else if (k == KeyEvent.KEYCODE_DPAD_DOWN) {
            move(1);
        } else if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER) {
            Message m = items.get(Math.max(0, Math.min(selected, items.size() - 1)));
            if (m.images != null && !m.images.isEmpty()) {
                Intent i = new Intent(this, ImageViewActivity.class);
                i.putExtra("images", m.images);
                i.putExtra("files", m.imgFiles == null ? "" : m.imgFiles);
                i.putExtra("index", 0);
                startActivity(i);
            } else if (m.videos != null && !m.videos.isEmpty()) {
                Intent i = new Intent(this, VideoActivity.class);
                i.putExtra("url", m.videos.split(",")[0]);
                startActivity(i);
            }
        }
        return true;
    }

    private boolean handled(int k) {
        return k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN
                || k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER
                || k == KeyEvent.KEYCODE_NUMPAD_ENTER || k == KeyEvent.KEYCODE_MENU
                || k == KeyEvent.KEYCODE_BACK;
    }

    private void move(int delta) {
        if (items.isEmpty()) return;
        selected += delta;
        if (selected < 0) selected = 0;
        if (selected > items.size() - 1) selected = items.size() - 1;
        adapter.notifyDataSetChanged();
        list.setSelection(selected);
    }

    private void openCompose() {
        Intent i = new Intent(this, TVComposeActivity.class);
        i.putExtra("title", name);
        i.putExtra("peerType", type);
        i.putExtra("peerId", peer);
        startActivity(i);
    }

    private class ChatAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return items.size();
        }

        @Override
        public Object getItem(int p) {
            return items.get(p);
        }

        @Override
        public long getItemId(int p) {
            return p;
        }

        @Override
        public View getView(int pos, View convert, ViewGroup parent) {
            View v = convert;
            if (v == null) {
                v = LayoutInflater.from(ChatActivity.this).inflate(R.layout.item_chat, parent, false);
            }
            final Message m = items.get(pos);
            LinearLayout row = (LinearLayout) v;
            ImageView av = (ImageView) v.findViewById(R.id.chatAvatar);
            TextView sender = (TextView) v.findViewById(R.id.senderText);
            TextView msg = (TextView) v.findViewById(R.id.msgText);
            ImageView img = (ImageView) v.findViewById(R.id.msgImage);
            LinearLayout box = (LinearLayout) v.findViewById(R.id.bubbleBox);

            boolean self = m.self;
            row.setGravity(self ? Gravity.RIGHT : Gravity.LEFT);

            sender.setVisibility(self ? View.GONE : (("group".equals(type) && m.senderName != null && !m.senderName.isEmpty()) ? View.VISIBLE : View.GONE));
            if (!self) sender.setText(m.senderName == null ? "" : m.senderName);

            if (m.text == null || m.text.isEmpty()) {
                msg.setVisibility(View.GONE);
            } else {
                msg.setVisibility(View.VISIBLE);
                msg.setText(m.text);
                msg.setBackgroundResource(self ? R.drawable.bubble_out : R.drawable.bubble_in);
                msg.setTextColor(self ? Color.parseColor("#111111") : Color.parseColor("#E8EDF5"));
            }

            if (m.images != null && !m.images.isEmpty()) {
                final String first = m.images.split(",")[0];
                final String firstFile = (m.imgFiles == null || m.imgFiles.isEmpty()) ? "" : m.imgFiles.split(",")[0];
                img.setVisibility(View.VISIBLE);
                img.setImageBitmap(null);
                final String tag = "chat:" + m.key;
                img.setTag(tag);
                ImgLoader.loadImageEx(ChatActivity.this, first, firstFile, 360, new ImgLoader.Cb() {
                    @Override
                    public void onBitmap(android.graphics.Bitmap b) {
                        if (tag.equals(img.getTag()) && b != null) img.setImageBitmap(b);
                    }
                });
            } else {
                img.setVisibility(View.GONE);
            }

            if (self) {
                av.setVisibility(View.GONE);
            } else {
                av.setVisibility(View.VISIBLE);
                final String uin = m.senderId == null || m.senderId.isEmpty() ? peer : m.senderId;
                final String tg = "cav:" + uin;
                av.setTag(tg);
                ImgLoader.loadAvatar(ChatActivity.this, uin, new ImgLoader.Cb() {
                    @Override
                    public void onBitmap(android.graphics.Bitmap b) {
                        if (tg.equals(av.getTag()) && b != null) av.setImageBitmap(b);
                    }
                });
            }

            v.setBackground(new ColorDrawable(pos == selected ? 0x221E6FFF : 0x00000000));
            return v;
        }
    }
}
