package com.xbfhm.qq2tv;

import android.app.Activity;
import android.content.Intent;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** 会话列表（QQ 风格）。点会话进聊天页。 */
public class MainActivity extends Activity implements MsgService.Ui {

    private static final String TAG = "QQ2TV";
    private static final int MAX_ITEMS = 600;

    private static class Session {
        String key, type, peer, name, lastText, lastSender;
        long lastTime;
        int unread;
        boolean pinned;
    }

    private final Map<String, Session> map = new LinkedHashMap<String, Session>();
    private final Map<String, Session> serverSess = new HashMap<String, Session>();
    private final List<Session> sessions = new ArrayList<Session>();
    private final Map<String, Integer> unread = new HashMap<String, Integer>();
    private static final Set<String> READ_KEYS = new HashSet<String>();

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat hhmm = new SimpleDateFormat("HH:mm", Locale.getDefault());
    private final SimpleDateFormat md = new SimpleDateFormat("MM-dd", Locale.getDefault());

    private ListView list;
    private TextView statusText;
    private TextView countText;
    private TextView emptyText;
    private SessionAdapter adapter;
    private android.widget.ImageView myAvatar;
    private TextView myName;
    private boolean loginPrompted = false;

    private int selected = 0;
    private volatile boolean polling = false;
    private volatile int failCount = 0;
    private volatile boolean serverOk = false;
    private Thread poller;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_main);

        list = (ListView) findViewById(R.id.list);
        statusText = (TextView) findViewById(R.id.statusText);
        countText = (TextView) findViewById(R.id.countText);
        emptyText = (TextView) findViewById(R.id.emptyText);
        myAvatar = (android.widget.ImageView) findViewById(R.id.myAvatar);
        myName = (TextView) findViewById(R.id.myName);

        adapter = new SessionAdapter();
        list.setAdapter(adapter);
        list.setItemsCanFocus(false);

        MsgStore.get().init(getApplicationContext());
        rebuildSessions();

        try {
            startService(new Intent(this, MsgService.class));
        } catch (Throwable t) {
            Log.w(TAG, "start svc: " + t);
        }
        ui.post(statusTick);
    }

    @Override
    protected void onDestroy() {
        stopPolling();
        ui.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        MsgService.setUi(this);
        if (Net.isServerMode(this)) {
            startPolling();
        } else {
            stopPolling();
            statusText.setText("○ 本机模式");
            statusText.setTextColor(0xFFFFB020);
        }
        rebuildSessions();
        fetchServerSessions();
        refreshAccount();
        long lastChk = getSharedPreferences("qq2tv", MODE_PRIVATE).getLong("lastUpdateCheck", 0L);
        if (Net.isServerMode(this) && System.currentTimeMillis() - lastChk > 6L * 3600L * 1000L) {
            getSharedPreferences("qq2tv", MODE_PRIVATE).edit().putLong("lastUpdateCheck", System.currentTimeMillis()).apply();
            Updater.checkAndPrompt(this, false);
        }
    }

    @Override
    protected void onPause() {
        MsgService.setUi(null);
        super.onPause();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        rebuildSessions();
    }

    // ---------------- 轮询服务器 ----------------

    private void stopPolling() {
        polling = false;
        poller = null;
    }

    private void startPolling() {
        stopPolling();
        polling = true;
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                while (polling) {
                    try {
                        long since = Prefs.lastSeq(MainActivity.this);
                        String url = Net.url(MainActivity.this, "/tv/poll?since=" + since);
                        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                        c.setConnectTimeout(5000);
                        c.setReadTimeout(8000);
                        c.setRequestMethod("GET");
                        int code = c.getResponseCode();
                        if (code == 200) {
                            InputStream in = c.getInputStream();
                            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
                            byte[] buf = new byte[4096];
                            int n;
                            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
                            JSONObject o = new JSONObject(new String(bos.toByteArray(), "UTF-8"));
                            final JSONArray arr = o.optJSONArray("messages");
                            long now = o.optLong("now", since);
                            Prefs.setLastSeq(MainActivity.this, now);
                            failCount = 0;
                            serverOk = true;
                            if (arr != null && arr.length() > 0) {
                                ui.post(new Runnable() {
                                    @Override
                                    public void run() {
                                        addServerMessages(arr);
                                    }
                                });
                            }
                        } else {
                            fail();
                        }
                        c.disconnect();
                    } catch (Throwable t) {
                        fail();
                    }
                    try {
                        Thread.sleep(1500);
                    } catch (Exception e) {
                        // ignore
                    }
                }
            }
        }, "qq2tv-poll");
        t.setDaemon(true);
        poller = t;
        t.start();
    }

    private void fail() {
        failCount++;
        if (failCount >= 3) serverOk = false;
    }

    private void addServerMessages(JSONArray arr) {
        boolean added = false;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject x = arr.optJSONObject(i);
            if (x == null) continue;
            Message m = new Message();
            m.pkg = "server";
            m.peerType = x.optString("type", "");
            m.peerId = x.optString("peer", "");
            m.peerName = x.optString("peer_name", "");
            m.senderName = x.optString("sender_name", "");
            m.senderId = x.optString("sender", "");
            m.self = x.optBoolean("self", false);
            boolean grp = "group".equals(m.peerType);
            m.app = grp ? "群" : "QQ";
            m.title = m.peerName;
            m.text = x.optString("text", "");
            m.time = x.optLong("time", System.currentTimeMillis() / 1000L) * 1000L;
            m.key = "s" + x.optLong("seq", 0);
            m.images = joinArr(x.optJSONArray("images"));
            m.imgFiles = joinArr(x.optJSONArray("imgfiles"));
            m.videos = joinArr(x.optJSONArray("videos"));
            if (hasKey(m.key)) continue;
            MsgStore.get().add(m);
            added = true;
            String sk = m.peerType + ":" + m.peerId;
            if (!m.self) {
                if (!TextUtils.equals(sk, openChatKey)) {
                    Integer c = unread.get(sk);
                    unread.put(sk, c == null ? 1 : c + 1);
                }
            }
        }
        if (added) rebuildSessions();
    }

    private static volatile String openChatKey = "";

    public static void setOpenChat(String key) {
        openChatKey = key == null ? "" : key;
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

    private boolean hasKey(String key) {
        for (Session s : sessions) {
            // nothing
        }
        List<Message> snap = MsgStore.get().snapshot();
        for (Message m : snap) {
            if (key.equals(m.key)) return true;
        }
        return false;
    }

    private void fetchServerSessions() {
        if (!Net.isServerMode(this)) return;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String resp = Net.get(MainActivity.this, "/tv/sessions");
                    JSONObject o = new JSONObject(resp);
                    JSONArray arr = o.optJSONArray("sessions");
                    if (arr == null) return;
                    Map<String, Session> ns = new HashMap<String, Session>();
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject x = arr.optJSONObject(i);
                        if (x == null) continue;
                        String type = x.optString("type", "");
                        String peer = x.optString("peer", "");
                        if (type.isEmpty() || peer.isEmpty()) continue;
                        Session s = new Session();
                        s.key = type + ":" + peer;
                        s.type = type;
                        s.peer = peer;
                        s.name = x.optString("name", peer);
                        s.lastText = x.optString("last_text", "");
                        s.lastSender = x.optString("last_sender", "");
                        s.lastTime = x.optLong("last_time", 0) * 1000L;
                        ns.put(s.key, s);
                    }
                    synchronized (serverSess) {
                        serverSess.clear();
                        serverSess.putAll(ns);
                    }
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            rebuildSessions();
                        }
                    });
                } catch (Throwable t) {
                    // ignore
                }
            }
        }, "qq2tv-sessions").start();
    }

    private void rebuildSessions() {
        map.clear();
        synchronized (serverSess) {
            for (Map.Entry<String, Session> e : serverSess.entrySet()) {
                Session s = new Session();
                Session o = e.getValue();
                s.key = o.key;
                s.type = o.type;
                s.peer = o.peer;
                s.name = o.name;
                s.lastText = o.lastText;
                s.lastSender = o.lastSender;
                s.lastTime = o.lastTime;
                map.put(s.key, s);
            }
        }
        List<Message> snap = MsgStore.get().snapshot();
        for (Message m : snap) {
            if (m.peerType == null || m.peerType.isEmpty() || m.peerId == null || m.peerId.isEmpty()) continue;
            String key = m.peerType + ":" + m.peerId;
            Session s = map.get(key);
            if (s == null) {
                s = new Session();
                s.key = key;
                s.type = m.peerType;
                s.peer = m.peerId;
                s.name = m.peerName == null || m.peerName.isEmpty() ? m.title : m.peerName;
                s.lastText = m.text;
                s.lastSender = m.senderName;
                s.lastTime = m.time;
                map.put(key, s);
            } else if (m.time > s.lastTime) {
                s.lastText = m.text;
                s.lastSender = m.senderName;
                s.lastTime = m.time;
                if (m.peerName != null && !m.peerName.isEmpty()) s.name = m.peerName;
            }
        }
        java.util.Set<String> pins = Prefs.pinned(this);
        for (Session s : map.values()) {
            Integer u = unread.get(s.key);
            s.unread = u == null ? 0 : u;
            s.pinned = pins.contains(s.key);
        }
        sessions.clear();
        sessions.addAll(map.values());
        // 置顶优先，其次按最后时间倒序
        java.util.Collections.sort(sessions, new java.util.Comparator<Session>() {
            @Override
            public int compare(Session a, Session b) {
                if (a.pinned != b.pinned) return a.pinned ? -1 : 1;
                return Long.compare(b.lastTime, a.lastTime);
            }
        });
        if (selected >= sessions.size()) selected = Math.max(0, sessions.size() - 1);
        adapter.notifyDataSetChanged();
        emptyText.setVisibility(sessions.isEmpty() ? View.VISIBLE : View.GONE);
        countText.setText(sessions.isEmpty() ? "" : ("会话 " + sessions.size()));
        if (!sessions.isEmpty()) list.setSelection(selected);
    }

    private int sessTick = 0;

    private final Runnable statusTick = new Runnable() {
        @Override
        public void run() {
            updateStatus();
            if (++sessTick % 15 == 0) fetchServerSessions();
            ui.postDelayed(this, 2000);
        }
    };

    private void updateStatus() {
        if (Net.isServerMode(this)) {
            if (serverOk) {
                statusText.setText("● 已连接");
                statusText.setTextColor(0xFF35D07F);
            } else if (failCount > 0) {
                statusText.setText("○ 重连中…");
                statusText.setTextColor(0xFFFFB020);
            } else {
                statusText.setText("○ 连接中…");
                statusText.setTextColor(0xFFFFB020);
            }
            return;
        }
        long seen = MsgService.lastSeen;
        boolean on = seen > 0 && System.currentTimeMillis() - seen < 90000L;
        if (on) {
            statusText.setText("● 手机已连接");
            statusText.setTextColor(0xFF35D07F);
        } else {
            statusText.setText("○ 等待手机");
            statusText.setTextColor(0xFFFFB020);
        }
    }

    // ---------------- 遥控器 ----------------

    private void openChat(Session s) {
        unread.remove(s.key);
        READ_KEYS.add(s.key);
        s.unread = 0;
        Intent i = new Intent(this, ChatActivity.class);
        i.putExtra("type", s.type);
        i.putExtra("peer", s.peer);
        i.putExtra("name", s.name);
        startActivity(i);
    }

    private void openSettings() {
        try {
            startActivity(new Intent(this, SettingsActivity.class));
        } catch (Throwable t) {
            // ignore
        }
    }

    private void refreshAccount() {
        if (!Net.isServerMode(this)) return;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String resp = Net.get(MainActivity.this, "/tv/login/status", 8000);
                    JSONObject o = new JSONObject(resp);
                    final boolean li = o.optBoolean("logged_in", false);
                    final String uin = o.optString("uin", "");
                    final String nk = o.optString("nick", "");
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            if (li) {
                                myName.setText(nk);
                                if (myAvatar != null) {
                                    final String tg = "me:" + uin;
                                    myAvatar.setTag(tg);
                                    ImgLoader.loadAvatar(MainActivity.this, uin, new ImgLoader.Cb() {
                                        @Override
                                        public void onBitmap(android.graphics.Bitmap b) {
                                            if (tg.equals(myAvatar.getTag()) && b != null) myAvatar.setImageBitmap(b);
                                        }
                                    });
                                }
                            } else {
                                myName.setText("未登录");
                                if (myAvatar != null) myAvatar.setImageBitmap(null);
                                if (!loginPrompted) {
                                    loginPrompted = true;
                                    try {
                                        startActivity(new Intent(MainActivity.this, AccountActivity.class));
                                    } catch (Throwable t) {
                                        // ignore
                                    }
                                }
                            }
                        }
                    });
                } catch (Throwable t) {
                    // ignore
                }
            }
        }, "qq2tv-me").start();
    }

    private void togglePin() {
        if (sessions.isEmpty()) return;
        Session s = sessions.get(selected);
        java.util.Set<String> pins = Prefs.pinned(this);
        if (pins.contains(s.key)) pins.remove(s.key); else pins.add(s.key);
        Prefs.setPinned(this, pins);
        rebuildSessions();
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
        boolean okKey = (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER);
        if (okKey && e.getRepeatCount() > 0) {
            togglePin();
            return true;
        }
        if (k == KeyEvent.KEYCODE_MENU) {
            try {
                startActivity(new Intent(this, HubActivity.class));
            } catch (Throwable t) {
                // ignore
            }
            return true;
        }
        if (sessions.isEmpty()) return true;
        if (k == KeyEvent.KEYCODE_DPAD_DOWN) {
            move(1);
        } else if (k == KeyEvent.KEYCODE_DPAD_UP) {
            move(-1);
        } else if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_PAGE_UP) {
            move(-5);
        } else if (k == KeyEvent.KEYCODE_DPAD_RIGHT || k == KeyEvent.KEYCODE_PAGE_DOWN) {
            move(5);
        } else if (okKey) {
            openChat(sessions.get(selected));
        }
        return true;
    }

    private boolean handled(int k) {
        return k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_DPAD_UP
                || k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT
                || k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER
                || k == KeyEvent.KEYCODE_NUMPAD_ENTER || k == KeyEvent.KEYCODE_MENU
                || k == KeyEvent.KEYCODE_PAGE_UP || k == KeyEvent.KEYCODE_PAGE_DOWN
                || k == KeyEvent.KEYCODE_BACK;
    }

    private void move(int delta) {
        if (sessions.isEmpty()) return;
        selected += delta;
        if (selected < 0) selected = 0;
        if (selected > sessions.size() - 1) selected = sessions.size() - 1;
        adapter.notifyDataSetChanged();
        list.setSelection(selected);
    }

    @Override
    public void onMessage(final Message m) {
        ui.post(new Runnable() {
            @Override
            public void run() {
                rebuildSessions();
            }
        });
    }

    @Override
    public void onAck(String id) {
        // 服务器模式下不需要
    }

    private String timeText(long t) {
        if (t <= 0) return "";
        long now = System.currentTimeMillis();
        if (now - t < 24 * 3600 * 1000L) return hhmm.format(new Date(t));
        return md.format(new Date(t));
    }

    private class SessionAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return sessions.size();
        }

        @Override
        public Object getItem(int p) {
            return sessions.get(p);
        }

        @Override
        public long getItemId(int p) {
            return p;
        }

        @Override
        public View getView(int pos, View convert, ViewGroup parent) {
            View v = convert;
            if (v == null) {
                v = LayoutInflater.from(MainActivity.this).inflate(R.layout.item_session, parent, false);
            }
            final Session s = sessions.get(pos);
            ImageView av = (ImageView) v.findViewById(R.id.avatar);
            TextView name = (TextView) v.findViewById(R.id.nameText);
            TextView last = (TextView) v.findViewById(R.id.lastText);
            TextView time = (TextView) v.findViewById(R.id.timeText);
            TextView badge = (TextView) v.findViewById(R.id.badgeText);

            name.setText(s.pinned ? "📌 " + s.name : s.name);
            String lt = s.lastText == null ? "" : s.lastText.replace("\n", " ");
            if ("group".equals(s.type) && s.lastSender != null && !s.lastSender.isEmpty()) {
                lt = s.lastSender + "：" + lt;
            }
            last.setText(lt);
            time.setText(timeText(s.lastTime));

            if (s.unread > 0) {
                badge.setVisibility(View.VISIBLE);
                badge.setText(s.unread > 99 ? "99+" : String.valueOf(s.unread));
            } else {
                badge.setVisibility(View.GONE);
            }

            av.setImageBitmap(null);
            final String tagKey = s.type + ":" + s.peer;
            av.setTag(tagKey);
            if ("group".equals(s.type)) {
                final String gurl = Net.url(MainActivity.this, "/tv/avatar?gid=" + s.peer);
                ImgLoader.load(MainActivity.this, "gav:" + s.peer, gurl, 120, new ImgLoader.Cb() {
                    @Override
                    public void onBitmap(android.graphics.Bitmap b) {
                        if (tagKey.equals(av.getTag()) && b != null) av.setImageBitmap(b);
                    }
                });
            } else {
                ImgLoader.loadAvatar(MainActivity.this, s.peer, new ImgLoader.Cb() {
                    @Override
                    public void onBitmap(android.graphics.Bitmap b) {
                        if (tagKey.equals(av.getTag()) && b != null) av.setImageBitmap(b);
                    }
                });
            }

            v.setBackground(new ColorDrawable(pos == selected ? 0xFF17202E : 0x00000000));
            return v;
        }
    }
}
