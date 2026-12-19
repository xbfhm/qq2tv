package com.xbfhm.qq2tv;

import android.app.Activity;
import android.content.Intent;
import android.graphics.drawable.ColorDrawable;
import android.media.AudioManager;
import android.media.ToneGenerator;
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
import android.widget.ListView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity implements MsgService.Ui {

    private static final String TAG = "QQ2TV";
    private static final int MAX_ITEMS = 300;

    private final List<Message> data = new ArrayList<Message>();
    private final Set<String> expanded = new HashSet<String>();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat hhmm = new SimpleDateFormat("HH:mm", Locale.getDefault());

    private ListView list;
    private TextView statusText;
    private TextView ipText;
    private TextView countText;
    private TextView emptyText;
    private MsgAdapter adapter;
    private ToneGenerator tone;

    private int selected = 0;
    private volatile boolean polling = false;
    private volatile boolean serverOk = false;
    private Thread poller;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_main);

        list = (ListView) findViewById(R.id.list);
        statusText = (TextView) findViewById(R.id.statusText);
        ipText = (TextView) findViewById(R.id.ipText);
        countText = (TextView) findViewById(R.id.countText);
        emptyText = (TextView) findViewById(R.id.emptyText);

        adapter = new MsgAdapter();
        list.setAdapter(adapter);
        list.setItemsCanFocus(false);

        ipText.setText("本机 " + localIp() + " : " + MsgServer.TCP_PORT);

        MsgStore.get().init(getApplicationContext());
        reloadFromStore();
        setupHeader();

        try {
            tone = new ToneGenerator(AudioManager.STREAM_NOTIFICATION, 70);
        } catch (Throwable t) {
            Log.w(TAG, "tone init failed: " + t);
        }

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
        try {
            if (tone != null) tone.release();
        } catch (Throwable t) {
            // ignore
        }
        ui.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        MsgService.setUi(this);
        reloadFromStore();
        setupHeader();
        startPollingIfServer();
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
        reloadFromStore();
    }

    private void setupHeader() {
        String srv = Prefs.server(this);
        if (srv != null && !srv.isEmpty()) {
            ipText.setText("服务器 " + srv.replace("http://", "").replace("https://", ""));
        } else {
            ipText.setText("本机 " + localIp() + " : " + MsgServer.TCP_PORT);
        }
    }

    private void openSettings() {
        try {
            startActivity(new Intent(this, SettingsActivity.class));
        } catch (Throwable t) {
            flashFooter("打不开设置：" + t);
        }
    }

    private void stopPolling() {
        polling = false;
        poller = null;
    }

    private void startPollingIfServer() {
        stopPolling();
        final String srv = Prefs.server(this);
        if (srv == null || srv.isEmpty()) return;
        final String base = srv.endsWith("/") ? srv.substring(0, srv.length() - 1) : srv;
        final String tok = Prefs.token(this);
        polling = true;
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                while (polling) {
                    try {
                        long since = Prefs.lastSeq(MainActivity.this);
                        String url = base + "/tv/poll?since=" + since + "&token=" + URLEncoder.encode(tok, "UTF-8");
                        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                        c.setConnectTimeout(4000);
                        c.setReadTimeout(4000);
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
                            serverOk = false;
                        }
                        c.disconnect();
                    } catch (Throwable t) {
                        serverOk = false;
                    }
                    try {
                        Thread.sleep(2000);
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

    private boolean hasKey(String key) {
        for (int i = 0; i < data.size(); i++) {
            if (key.equals(data.get(i).key)) return true;
        }
        return false;
    }

    private void addServerMessages(JSONArray arr) {
        int before = data.size();
        boolean added = false;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject x = arr.optJSONObject(i);
            if (x == null) continue;
            Message m = new Message();
            m.pkg = "server";
            m.peerType = x.optString("type", "");
            m.peerId = x.optString("peer", "");
            String pn = x.optString("peer_name", "");
            String sn = x.optString("sender_name", "");
            boolean grp = "group".equals(m.peerType);
            m.app = grp ? "群" : "QQ";
            m.title = grp ? (pn + " · " + sn) : sn;
            m.text = x.optString("text", "");
            m.time = x.optLong("time", System.currentTimeMillis() / 1000L) * 1000L;
            m.key = "s" + x.optLong("seq", 0);
            if (hasKey(m.key)) continue;
            data.add(0, m);
            MsgStore.get().add(m);
            added = true;
        }
        while (data.size() > MAX_ITEMS) data.remove(data.size() - 1);
        if (!added) return;
        selected = 0;
        adapter.notifyDataSetChanged();
        emptyText.setVisibility(data.isEmpty() ? View.VISIBLE : View.GONE);
        countText.setText(data.isEmpty() ? "" : ("共 " + data.size() + " 条"));
        list.setSelection(0);
        if (before > 0) beep();
    }

    private void reloadFromStore() {
        if (adapter == null) return;
        java.util.List<Message> snap = MsgStore.get().snapshot();
        data.clear();
        data.addAll(snap);
        selected = 0;
        adapter.notifyDataSetChanged();
        emptyText.setVisibility(data.isEmpty() ? View.VISIBLE : View.GONE);
        countText.setText(data.isEmpty() ? "" : ("共 " + data.size() + " 条"));
        if (!data.isEmpty()) list.setSelection(0);
    }

    private final Runnable statusTick = new Runnable() {
        @Override
        public void run() {
            updateStatus();
            ui.postDelayed(this, 2000);
        }
    };

    private void updateStatus() {
        String srv = Prefs.server(this);
        if (srv != null && !srv.isEmpty()) {
            if (serverOk) {
                statusText.setText("● 服务器已连接");
                statusText.setTextColor(0xFF35D07F);
            } else {
                statusText.setText("○ 服务器连接中…");
                statusText.setTextColor(0xFFFFB020);
            }
            return;
        }
        long seen = MsgService.lastSeen;
        boolean on = seen > 0 && System.currentTimeMillis() - seen < 90000L;
        if (on) {
            statusText.setText("● " + getString(R.string.connected));
            statusText.setTextColor(0xFF35D07F);
        } else {
            statusText.setText("○ " + getString(R.string.waiting));
            statusText.setTextColor(0xFFFFB020);
        }
    }

    @Override
    public void onMessage(final Message m) {
        ui.post(new Runnable() {
            @Override
            public void run() {
                addMessage(m);
            }
        });
    }

    private void addMessage(Message m) {
        data.add(0, m);
        if (data.size() > MAX_ITEMS) data.remove(data.size() - 1);
        selected = 0;
        emptyText.setVisibility(View.GONE);
        countText.setText("共 " + data.size() + " 条");
        adapter.notifyDataSetChanged();
        list.setSelection(0);
        updateStatus();
        beep();
    }

    private void beep() {
        try {
            if (tone != null) tone.startTone(ToneGenerator.TONE_PROP_BEEP, 120);
        } catch (Throwable t) {
            // ignore
        }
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
            openSettings();
            return true;
        }
        if (data.isEmpty()) return true;

        if (k == KeyEvent.KEYCODE_DPAD_DOWN) {
            move(1);
        } else if (k == KeyEvent.KEYCODE_DPAD_UP) {
            move(-1);
        } else if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_PAGE_UP) {
            move(-5);
        } else if (k == KeyEvent.KEYCODE_DPAD_RIGHT || k == KeyEvent.KEYCODE_PAGE_DOWN) {
            move(5);
        } else if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER
                || k == KeyEvent.KEYCODE_NUMPAD_ENTER) {
            if (e.getRepeatCount() > 0) {
                openSettings();
                return true;
            }
            Message m = data.get(selected);
            if (!expanded.remove(m.key)) expanded.add(m.key);
            adapter.notifyDataSetChanged();
            if (selected >= 0 && selected < data.size()) list.setSelection(selected);
        } else if (k == KeyEvent.KEYCODE_MENU) {
            if (e.getRepeatCount() == 0) {
                openCompose();
            } else {
                clearAll();
            }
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
        int n = data.size();
        if (n == 0) return;
        selected += delta;
        if (selected < 0) selected = 0;
        if (selected > n - 1) selected = n - 1;
        adapter.notifyDataSetChanged();
        list.setSelection(selected);
    }

    private void openCompose() {
        if (data.isEmpty()) return;
        Message m = data.get(selected);
        Intent i = new Intent(this, TVComposeActivity.class);
        i.putExtra("title", m.displayTitle());
        i.putExtra("text", m.text == null ? "" : m.text);
        i.putExtra("peerType", m.peerType == null ? "" : m.peerType);
        i.putExtra("peerId", m.peerId == null ? "" : m.peerId);
        try {
            startActivity(i);
        } catch (Throwable t) {
            flashFooter("打不开输入界面：" + t);
        }
    }

    @Override
    public void onAck(String id) {
        ui.post(new Runnable() {
            @Override
            public void run() {
                flashFooter("已发送 ✓");
            }
        });
    }

    private void flashFooter(String text) {
        final TextView footer = (TextView) findViewById(R.id.footerText);
        if (footer == null) return;
        final CharSequence old = footer.getText();
        footer.setText(text);
        footer.setTextColor(0xFF35D07F);
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                footer.setText(old);
                footer.setTextColor(0xFF7A8496);
            }
        }, 4000);
    }

    private void clearAll() {
        MsgStore.get().clear();
        data.clear();
        expanded.clear();
        selected = 0;
        adapter.notifyDataSetChanged();
        countText.setText("");
        emptyText.setVisibility(View.VISIBLE);
    }

    private String localIp() {
        try {
            Enumeration<NetworkInterface> ifs = NetworkInterface.getNetworkInterfaces();
            String fallback = null;
            while (ifs != null && ifs.hasMoreElements()) {
                NetworkInterface ni = ifs.nextElement();
                if (ni == null) continue;
                String name = ni.getName() == null ? "" : ni.getName();
                if (name.startsWith("lo")) continue;
                Enumeration<InetAddress> addrs = ni.getInetAddresses();
                while (addrs != null && addrs.hasMoreElements()) {
                    InetAddress a = addrs.nextElement();
                    if (!(a instanceof Inet4Address)) continue;
                    if (a.isLoopbackAddress()) continue;
                    String ip = a.getHostAddress();
                    if (ip == null) continue;
                    if (name.startsWith("wlan") || name.startsWith("eth")) return ip;
                    if (fallback == null) fallback = ip;
                }
            }
            if (fallback != null) return fallback;
        } catch (Throwable t) {
            Log.w(TAG, "ip: " + t);
        }
        return "0.0.0.0";
    }

    private class MsgAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return data.size();
        }

        @Override
        public Object getItem(int p) {
            return data.get(p);
        }

        @Override
        public long getItemId(int p) {
            return p;
        }

        @Override
        public View getView(int pos, View convert, ViewGroup parent) {
            View v = convert;
            if (v == null) {
                v = LayoutInflater.from(MainActivity.this).inflate(R.layout.item_msg, parent, false);
            }
            Message m = data.get(pos);
            TextView tag = (TextView) v.findViewById(R.id.appTag);
            TextView title = (TextView) v.findViewById(R.id.titleText);
            TextView time = (TextView) v.findViewById(R.id.timeText);
            TextView body = (TextView) v.findViewById(R.id.bodyText);

            String app = m.app == null ? "" : m.app.trim();
            if (app.isEmpty()) app = "消息";
            tag.setText(app);
            title.setText(m.displayTitle());
            time.setText(hhmm.format(new Date(m.time)));
            body.setText(m.text == null ? "" : m.text);

            if (expanded.contains(m.key)) {
                body.setMaxLines(80);
                body.setEllipsize(null);
            } else {
                body.setMaxLines(2);
                body.setEllipsize(TextUtils.TruncateAt.END);
            }
            v.setBackground(new ColorDrawable(pos == selected ? 0xFF17202E : 0x00000000));
            return v;
        }
    }
}
