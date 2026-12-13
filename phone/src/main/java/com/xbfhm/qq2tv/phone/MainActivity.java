package com.xbfhm.qq2tv.phone;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Switch;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends Activity {

    private TextView permText;
    private TextView statusText;
    private TextView logText;
    private EditText ipEdit;
    private EditText pkgEdit;
    private Switch enableSwitch;

    private final SimpleDateFormat hhmmss = new SimpleDateFormat("HH:mm:ss", Locale.getDefault());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_phone);

        permText = (TextView) findViewById(R.id.permText);
        statusText = (TextView) findViewById(R.id.statusText);
        logText = (TextView) findViewById(R.id.logText);
        ipEdit = (EditText) findViewById(R.id.ipEdit);
        pkgEdit = (EditText) findViewById(R.id.pkgEdit);
        enableSwitch = (Switch) findViewById(R.id.enableSwitch);

        ipEdit.setText(Prefs.ip(this));
        pkgEdit.setText(Prefs.pkgs(this));
        enableSwitch.setChecked(Prefs.enabled(this));
        enableSwitch.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton buttonView, boolean isChecked) {
                Prefs.setEnabled(MainActivity.this, isChecked);
                log(isChecked ? "已开启转发" : "已暂停转发");
            }
        });

        findViewById(R.id.grantBtn).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openListenerSettings();
            }
        });

        findViewById(R.id.searchBtn).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                searchTv();
            }
        });

        findViewById(R.id.testBtn).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveInputs();
                String ip = Prefs.ip(MainActivity.this);
                log("发送测试消息 → " + (ip.isEmpty() ? "自动搜索" : ip));
                Sender.send(MainActivity.this, "com.tencent.mobileqq", "QQ", "测试消息",
                        "这条消息来自手机端，说明链路已经通了。", "test|" + System.currentTimeMillis(),
                        new Sender.Cb() {
                            @Override
                            public void done(final boolean ok, final String info) {
                                runOnUiThread(new Runnable() {
                                    @Override
                                    public void run() {
                                        log((ok ? "成功：" : "失败：") + info);
                                        refresh();
                                    }
                                });
                            }
                        });
            }
        });

        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void saveInputs() {
        String ip = ipEdit.getText() == null ? "" : ipEdit.getText().toString().trim();
        Prefs.setIp(this, ip);
        String pkgs = pkgEdit.getText() == null ? "" : pkgEdit.getText().toString().trim();
        Prefs.setPkgs(this, pkgs);
    }

    private void searchTv() {
        log("正在局域网里搜索电视…");
        final String old = ipEdit.getText() == null ? "" : ipEdit.getText().toString().trim();
        new Thread(new Runnable() {
            @Override
            public void run() {
                String ip = Sender.discover(MainActivity.this, 2800);
                final String found = ip == null ? "" : ip;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (!found.isEmpty()) {
                            ipEdit.setText(found);
                            log("找到电视：" + found);
                        } else if (!old.isEmpty()) {
                            log("没搜到（可能是电视端没开或路由器拦了广播），先用你填的 " + old);
                        } else {
                            log("没搜到电视。请在电视上打开「QQ 消息屏」，并确认手机和电视同一个 WiFi。");
                        }
                        refresh();
                    }
                });
            }
        }, "qq2tv-discover").start();
    }

    private void openListenerSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        } catch (Throwable t) {
            try {
                startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"));
            } catch (Throwable t2) {
                log("打不开设置页，请手动到：设置 → 通知与状态栏 → 通知使用权");
            }
        }
        log("在列表里找到「QQ 消息屏 · 手机端」并打开开关");
    }

    private boolean hasAccess() {
        try {
            String flat = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
            return flat != null && flat.contains(getPackageName());
        } catch (Throwable t) {
            return false;
        }
    }

    private void refresh() {
        boolean ok = hasAccess();
        permText.setText(ok ? "通知使用权：已授权 ✓" : "通知使用权：未授权 ✗");
        permText.setTextColor(ok ? 0xFF1E9E5A : 0xFFC0392B);

        String ip = Prefs.ip(this);
        statusText.setText(ip.isEmpty() ? "电视：未连接（可点「搜索电视」）" : "电视：已记住 " + ip);
    }

    private void log(String s) {
        String line = hhmmss.format(new Date()) + "  " + s + "\n";
        logText.append(line);
    }
}
