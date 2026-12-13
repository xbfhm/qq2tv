package com.xbfhm.qq2tv.phone;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

public class ReplyActivity extends Activity {

    private EditText input;
    private TextView status;
    private Button sendBtn;

    private String id = "";
    private String pkg = "com.tencent.mobileqq";
    private String title = "";
    private String text = "";

    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_reply);

        TextView head = (TextView) findViewById(R.id.replyTitle);
        TextView original = (TextView) findViewById(R.id.replyOriginal);
        input = (EditText) findViewById(R.id.replyInput);
        status = (TextView) findViewById(R.id.replyStatus);
        sendBtn = (Button) findViewById(R.id.sendBtn);

        id = getIntent().getStringExtra("id");
        pkg = getIntent().getStringExtra("pkg");
        title = getIntent().getStringExtra("title");
        text = getIntent().getStringExtra("text");
        if (id == null) id = "";
        if (pkg == null || pkg.isEmpty()) pkg = "com.tencent.mobileqq";
        if (title == null) title = "";
        if (text == null) text = "";

        head.setText("回复：" + title);
        original.setText(text.isEmpty() ? "（对方发来的是一条没有文字的消息）" : text);
        input.requestFocus();

        sendBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String msg = input.getText() == null ? "" : input.getText().toString().trim();
                if (msg.isEmpty()) {
                    status.setText("内容不能为空");
                    return;
                }
                doSend(msg);
            }
        });

        findViewById(R.id.cancelBtn).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
    }

    private void doSend(final String msg) {
        sendBtn.setEnabled(false);
        status.setText("发送中…");
        Replier.reply(this, pkg, title, msg, new Replier.Cb() {
            @Override
            public void done(final boolean ok, final String info) {
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        status.setText(info);
                        Toast.makeText(ReplyActivity.this, info, Toast.LENGTH_LONG).show();
                        Sender.postReplyDone(ReplyActivity.this, id);
                        if (ok) {
                            ui.postDelayed(new Runnable() {
                                @Override
                                public void run() {
                                    finish();
                                }
                            }, 900);
                        } else {
                            sendBtn.setEnabled(true);
                        }
                    }
                });
            }
        });
    }
}
