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

/**
 * 电视上直接编辑并发送回复。点「发送」后文字交给手机端送进 QQ。
 */
public class TVComposeActivity extends Activity {

    private EditText input;
    private TextView status;
    private Button sendBtn;
    private String title = "";
    private String text = "";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_compose);

        title = getIntent().getStringExtra("title");
        text = getIntent().getStringExtra("text");
        if (title == null) title = "";
        if (text == null) text = "";

        TextView head = (TextView) findViewById(R.id.composeTitle);
        TextView original = (TextView) findViewById(R.id.composeOriginal);
        input = (EditText) findViewById(R.id.composeInput);
        status = (TextView) findViewById(R.id.composeStatus);
        sendBtn = (Button) findViewById(R.id.composeSend);

        head.setText("回复：" + title);
        original.setText(text.isEmpty() ? "（对方发来的是一条没有文字的消息）" : text);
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
