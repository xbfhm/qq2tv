package com.xbfhm.qq2tv;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;

/**
 * 电视上直接编辑并发送回复。点「发送」后文字交给手机端送进 QQ。
 */
public class TVComposeActivity extends Activity {

    private EditText input;
    private TextView status;
    private Button sendBtn;
    private String title = "";
    private String text = "";
    private String peerType = "";
    private String peerId = "";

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

        head.setText("回复：" + title);
        original.setText(text.isEmpty() ? "（对方发来的是一条没有文字的消息）" : text);
        if (!peerType.isEmpty() && !peerId.isEmpty()) {
            View ph = findViewById(R.id.composePhone);
            if (ph != null) ph.setVisibility(View.GONE);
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
                send();
            }
        });

        findViewById(R.id.composePhone).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                usePhone();
            }
        });

        findViewById(R.id.composeCancel).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
    }

    private void send() {
        String msg = input.getText() == null ? "" : input.getText().toString().trim();
        if (msg.isEmpty()) {
            status.setText("先输入内容再发送");
            return;
        }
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
        sendBtn.setEnabled(false);
        status.setText("发送中…");
        final String srv = Prefs.server(this);
        final String tok = Prefs.token(this);
        new Thread(new Runnable() {
            @Override
            public void run() {
                boolean ok = false;
                String err = null;
                try {
                    String base = srv.endsWith("/") ? srv.substring(0, srv.length() - 1) : srv;
                    String url = base + "/tv/send?token=" + URLEncoder.encode(tok, "UTF-8");
                    JSONObject o = new JSONObject();
                    o.put("type", peerType);
                    o.put("id", peerId);
                    o.put("text", msg);
                    byte[] body = o.toString().getBytes("UTF-8");
                    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                    c.setConnectTimeout(5000);
                    c.setReadTimeout(8000);
                    c.setRequestMethod("POST");
                    c.setDoOutput(true);
                    c.setFixedLengthStreamingMode(body.length);
                    c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                    OutputStream os = c.getOutputStream();
                    os.write(body);
                    os.flush();
                    os.close();
                    int code = c.getResponseCode();
                    String resp = "";
                    if (code == 200) {
                        InputStream in = c.getInputStream();
                        ByteArrayOutputStream bos = new ByteArrayOutputStream();
                        byte[] buf = new byte[2048];
                        int n;
                        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
                        resp = new String(bos.toByteArray(), "UTF-8");
                        JSONObject r = new JSONObject(resp);
                        ok = r.optBoolean("ok", false);
                        if (!ok) err = r.optString("err", "发送失败");
                    } else {
                        err = "HTTP " + code;
                    }
                    c.disconnect();
                } catch (Throwable t) {
                    err = t.toString();
                }
                final boolean fok = ok;
                final String ferr = err;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (fok) {
                            status.setText("已发送");
                            Toast.makeText(TVComposeActivity.this, "已发送", Toast.LENGTH_SHORT).show();
                            input.postDelayed(new Runnable() {
                                @Override
                                public void run() {
                                    finish();
                                }
                            }, 500);
                        } else {
                            status.setText("发送失败：" + ferr);
                            sendBtn.setEnabled(true);
                        }
                    }
                });
            }
        }, "qq2tv-send-server").start();
    }

    private void usePhone() {
        MsgServer s = MsgService.server();
        if (s == null) {
            status.setText("接收服务还没起来，稍等一下再试");
            return;
        }
        s.setPending("r" + System.currentTimeMillis(), title, text, System.currentTimeMillis());
        Toast.makeText(this, "已请求手机弹出输入框", Toast.LENGTH_SHORT).show();
        finish();
    }
}
