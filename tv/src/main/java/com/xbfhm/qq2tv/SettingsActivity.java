package com.xbfhm.qq2tv;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;

/**
 * 服务器模式设置：填桥接服务地址和 token（留空则回到本机/局域网模式）。
 */
public class SettingsActivity extends Activity {

    private EditText serverEdit;
    private EditText tokenEdit;
    private TextView status;
    private Button saveBtn;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_settings);

        serverEdit = (EditText) findViewById(R.id.serverEdit);
        tokenEdit = (EditText) findViewById(R.id.tokenEdit);
        status = (TextView) findViewById(R.id.settingsStatus);
        saveBtn = (Button) findViewById(R.id.saveBtn);

        serverEdit.setText(Prefs.server(this));
        tokenEdit.setText(Prefs.token(this));

        saveBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Prefs.setServer(SettingsActivity.this, str(serverEdit));
                Prefs.setToken(SettingsActivity.this, str(tokenEdit));
                status.setText("已保存");
                finish();
            }
        });

        findViewById(R.id.testBtn).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                test();
            }
        });

        findViewById(R.id.backBtn).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
    }

    private String str(EditText e) {
        return e.getText() == null ? "" : e.getText().toString().trim();
    }

    private void test() {
        final String srv = str(serverEdit);
        final String tok = str(tokenEdit);
        if (srv.isEmpty()) {
            status.setText("服务器地址为空（留空保存 = 回到本机模式）");
            return;
        }
        status.setText("正在连接…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                String msg;
                try {
                    String base = srv.endsWith("/") ? srv.substring(0, srv.length() - 1) : srv;
                    String url = base + "/tv/ping?token=" + URLEncoder.encode(tok, "UTF-8");
                    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                    c.setConnectTimeout(4000);
                    c.setReadTimeout(4000);
                    c.setRequestMethod("GET");
                    int code = c.getResponseCode();
                    String body = "";
                    if (code == 200) {
                        InputStream in = c.getInputStream();
                        byte[] buf = new byte[512];
                        int n = in.read(buf);
                        if (n > 0) body = new String(buf, 0, n, "UTF-8");
                    }
                    c.disconnect();
                    msg = code == 200 ? "连接成功：" + body : ("失败 HTTP " + code);
                } catch (Throwable t) {
                    msg = "失败：" + t;
                }
                final String fmsg = msg;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        status.setText(fmsg);
                    }
                });
            }
        }, "qq2tv-test").start();
    }
}
