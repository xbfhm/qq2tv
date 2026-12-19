package com.xbfhm.qq2tv;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Random;

/** 电视上编辑并发送回复；也支持开本地端口让手机扫码输入。 */
public class TVComposeActivity extends Activity {

    private EditText input;
    private TextView status;
    private Button sendBtn;
    private View phonePanel;
    private ImageView phoneQr;
    private TextView phoneHint;

    private String title = "";
    private String text = "";
    private String peerType = "";
    private String peerId = "";

    private volatile boolean phoneRunning = false;
    private ServerSocket phoneServer;
    private String phoneToken = "";
    private boolean sending = false;
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_compose);

        title = getIntent().getStringExtra("title");
        text = getIntent().getStringExtra("text");
        peerType = getIntent().getStringExtra("peerType");
        peerId = getIntent().getStringExtra("peerId");
        if (title == null) title = "";
        if (text == null) text = "";
        if (peerType == null) peerType = "";
        if (peerId == null) peerId = "";

        TextView head = (TextView) findViewById(R.id.composeTitle);
        TextView original = (TextView) findViewById(R.id.composeOriginal);
        input = (EditText) findViewById(R.id.composeInput);
        status = (TextView) findViewById(R.id.composeStatus);
        sendBtn = (Button) findViewById(R.id.composeSend);
        phonePanel = findViewById(R.id.phonePanel);
        phoneQr = (ImageView) findViewById(R.id.phoneQr);
        phoneHint = (TextView) findViewById(R.id.phoneHint);

        head.setText("回复：" + title);
        original.setText(text.isEmpty() ? "（对方发来的是一条没有文字的消息）" : text);

        if (!peerType.isEmpty() && !peerId.isEmpty()) {
            View ph = findViewById(R.id.composePhone);
            if (ph != null) ph.setVisibility(View.VISIBLE);
        }

        input.requestFocus();
        input.postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    input.requestFocus();
                    InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                    if (imm != null) imm.showSoftInput(input, InputMethodManager.SHOW_FORCED);
                } catch (Throwable t) {
                    // ignore
                }
            }
        }, 350);

        sendBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String msg = input.getText() == null ? "" : input.getText().toString().trim();
                if (msg.isEmpty()) {
                    status.setText("先输入内容再发送");
                    return;
                }
                send(msg);
            }
        });

        findViewById(R.id.composePhone).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startPhoneInput();
            }
        });

        findViewById(R.id.composeCancel).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stopPhoneInput();
                finish();
            }
        });

        findViewById(R.id.phoneCancel).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stopPhoneInput();
            }
        });
    }

    @Override
    protected void onDestroy() {
        stopPhoneInput();
        ui.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (phonePanel != null && phonePanel.getVisibility() == View.VISIBLE) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                stopPhoneInput();
                return true;
            }
        }
        return super.dispatchKeyEvent(e);
    }

    // ---------------- 发送 ----------------

    private void send(String msg) {
        if (sending) return;
        if (!peerType.isEmpty() && !peerId.isEmpty()) {
            sendViaServer(msg);
            return;
        }
        MsgServer s = MsgService.server();
        if (s == null) {
            status.setText("接收服务还没起来，稍等一下再试");
            return;
        }
        s.setOutReply("o" + System.currentTimeMillis(), title, msg, System.currentTimeMillis());
        sendBtn.setEnabled(false);
        status.setText("已交给手机发送…");
        Toast.makeText(this, "已交给手机发送", Toast.LENGTH_SHORT).show();
        input.postDelayed(new Runnable() {
            @Override
            public void run() {
                finish();
            }
        }, 600);
    }

    private void sendViaServer(final String msg) {
        sending = true;
        sendBtn.setEnabled(false);
        status.setText("发送中…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                boolean ok = false;
                String err = null;
                try {
                    JSONObject o = new JSONObject();
                    o.put("type", peerType);
                    o.put("id", peerId);
                    o.put("text", msg);
                    String resp = Net.postJson(TVComposeActivity.this, "/tv/send", o);
                    JSONObject r = new JSONObject(resp);
                    ok = r.optBoolean("ok", false);
                    if (!ok) err = r.optString("err", "发送失败");
                } catch (Throwable t) {
                    err = t.toString();
                }
                final boolean fok = ok;
                final String ferr = err;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (fok) {
                            status.setText("已发送");
                            Toast.makeText(TVComposeActivity.this, "已发送", Toast.LENGTH_SHORT).show();
                            ui.postDelayed(new Runnable() {
                                @Override
                                public void run() {
                                    finish();
                                }
                            }, 500);
                        } else {
                            sending = false;
                            sendBtn.setEnabled(true);
                            status.setText("发送失败：" + ferr);
                        }
                    }
                });
            }
        }, "qq2tv-send-server").start();
    }

    // ---------------- 手机扫码输入（本地端口） ----------------

    private void startPhoneInput() {
        stopPhoneInput();
        phoneToken = String.valueOf(100000 + new Random().nextInt(899999));
        final String ip = Net.localIp();
        final String url = "http://" + ip + ":8899/?k=" + phoneToken;
        try {
            Bitmap qr = makeQr(url, 440);
            phoneQr.setImageBitmap(qr);
        } catch (Throwable t) {
            phoneHint.setText("二维码生成失败：" + t);
        }
        phoneHint.setText("用手机相机/浏览器扫上面的二维码（需和电视同一 WiFi）\n在手机上打字点发送即可");
        phonePanel.setVisibility(View.VISIBLE);
        phoneRunning = true;
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                ServerSocket ss = null;
                try {
                    ss = new ServerSocket(8899);
                    phoneServer = ss;
                    while (phoneRunning) {
                        Socket s = null;
                        try {
                            s = ss.accept();
                            s.setSoTimeout(5000);
                            handlePhone(s);
                        } catch (Throwable e) {
                            if (!phoneRunning) break;
                        } finally {
                            if (s != null) {
                                try {
                                    s.close();
                                } catch (Exception ignore) {
                                }
                            }
                        }
                    }
                } catch (Throwable e) {
                    final String err = e.toString();
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            phoneHint.setText("本地端口 8899 开启失败：" + err);
                        }
                    });
                } finally {
                    try {
                        if (ss != null) ss.close();
                    } catch (Exception ignore) {
                    }
                }
            }
        }, "qq2tv-phoneinput");
        t.setDaemon(true);
        t.start();
    }

    private void stopPhoneInput() {
        phoneRunning = false;
        try {
            if (phoneServer != null) phoneServer.close();
        } catch (Throwable ignore) {
        }
        phoneServer = null;
        if (phonePanel != null) phonePanel.setVisibility(View.GONE);
    }

    private Bitmap makeQr(String content, int size) throws Exception {
        BitMatrix m = new QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size);
        int w = m.getWidth(), h = m.getHeight();
        int[] px = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                px[y * w + x] = m.get(x, y) ? Color.BLACK : Color.WHITE;
            }
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
    }

    private void handlePhone(Socket s) throws Exception {
        InputStream in = s.getInputStream();
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        int b;
        while ((b = in.read()) != -1) {
            bos.write(b);
            if (bos.size() > 65536) break;
            byte[] a = bos.toByteArray();
            int n = a.length;
            if (n >= 4 && a[n - 4] == '\r' && a[n - 3] == '\n' && a[n - 2] == '\r' && a[n - 1] == '\n') break;
        }
        String head = new String(bos.toByteArray(), "UTF-8");
        String[] lines = head.split("\r?\n");
        String first = lines.length > 0 ? lines[0] : "";
        String[] parts = first.split(" ");
        String method = parts.length > 0 ? parts[0] : "";
        String path = parts.length > 1 ? parts[1] : "/";
        int clen = 0;
        for (int i = 1; i < lines.length; i++) {
            int idx = lines[i].indexOf(':');
            if (idx > 0 && lines[i].substring(0, idx).trim().equalsIgnoreCase("content-length")) {
                try {
                    clen = Integer.parseInt(lines[i].substring(idx + 1).trim());
                } catch (Exception ignore) {
                }
            }
        }
        byte[] body = new byte[Math.max(0, Math.min(clen, 65536))];
        int off = 0;
        while (off < body.length) {
            int n = in.read(body, off, body.length - off);
            if (n <= 0) break;
            off += n;
        }
        String pathOnly = path;
        int qi = pathOnly.indexOf('?');
        String query = qi >= 0 ? pathOnly.substring(qi + 1) : "";
        if (qi >= 0) pathOnly = pathOnly.substring(0, qi);
        String okToken = "k=" + phoneToken;
        boolean authed = query.contains(okToken);

        OutputStream out = s.getOutputStream();
        if ("GET".equals(method) && pathOnly.equals("/")) {
            if (!authed) {
                sendHtml(out, 403, "<h3>invalid token</h3>");
                return;
            }
            sendHtml(out, 200, phonePageHtml());
            return;
        }
        if ("POST".equals(method) && pathOnly.equals("/send")) {
            if (!authed) {
                sendHtml(out, 403, "invalid token");
                return;
            }
            try {
                JSONObject o = new JSONObject(new String(body, 0, off, "UTF-8"));
                final String msg = o.optString("text", "").trim();
                if (msg.isEmpty()) {
                    sendHtml(out, 200, "内容为空");
                    return;
                }
                sendHtml(out, 200, "已发送");
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        stopPhoneInput();
                        send(msg);
                    }
                });
            } catch (Throwable t) {
                sendHtml(out, 200, "发送失败：" + t);
            }
            return;
        }
        sendHtml(out, 404, "not found");
    }

    private void sendHtml(OutputStream out, int code, String html) throws Exception {
        byte[] b = html.getBytes("UTF-8");
        String head = "HTTP/1.1 " + code + " OK\r\n"
                + "Content-Type: text/html; charset=utf-8\r\n"
                + "Content-Length: " + b.length + "\r\n"
                + "Connection: close\r\n\r\n";
        out.write(head.getBytes("UTF-8"));
        out.write(b);
        out.flush();
    }

    private String phonePageHtml() {
        return "<!doctype html><html><head><meta charset='utf-8'>"
                + "<meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<title>TV 输入</title><style>body{font-family:sans-serif;padding:16px;background:#111;color:#eee}"
                + "textarea{width:100%;box-sizing:border-box;height:120px;font-size:18px;padding:10px;background:#222;color:#fff;border:1px solid #444;border-radius:8px}"
                + "button{margin-top:12px;width:100%;font-size:20px;padding:14px;border-radius:8px;border:0;background:#1e6fff;color:#fff}"
                + "#s{margin-top:10px;font-size:15px;color:#7f7}</style></head><body>"
                + "<h3>在手机上输入，发给电视</h3>"
                + "<textarea id='t' placeholder='输入要发送的内容…'></textarea>"
                + "<button onclick='send()'>发送</button><div id='s'></div>"
                + "<script>function send(){var v=document.getElementById('t').value.trim();if(!v)return;"
                + "document.getElementById('s').textContent='发送中…';"
                + "fetch('/send?k=" + phoneToken + "',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({text:v})})"
                + ".then(function(r){return r.text()}).then(function(t){document.getElementById('s').textContent=t;document.getElementById('t').value='';})"
                + ".catch(function(e){document.getElementById('s').textContent='失败:'+e});}</script></body></html>";
    }
}
