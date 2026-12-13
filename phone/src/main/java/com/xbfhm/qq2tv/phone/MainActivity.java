package com.xbfhm.qq2tv.phone;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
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
    private TextView diagText;
    private EditText ipEdit;
    private EditText pkgEdit;
    private Switch enableSwitch;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat hhmmss = new SimpleDateFormat("HH:mm:ss", Locale.getDefault());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_phone);

        permText = (TextView) findViewById(R.id.permText);
        statusText = (TextView) findViewById(R.id.statusText);
        logText = (TextView) findViewById(R.id.logText);
        diagText = (TextView) findViewById(R.id.diagText);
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

        findViewById(R.id.diagBtn).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showDiag();
            }
        });

        findViewById(R.id.accBtn).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                } catch (Throwable t) {
                    log("打不开无障碍设置，请手动到：设置 → 无障碍");
                }
                log("在无障碍列表里找到「QQ 消息屏 · 手机端」并打开");
            }
        });

        startForwardService();
        refresh();
        ui.post(tick);
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            refresh();
            ui.postDelayed(this, 3000);
        }
    };

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void startForwardService() {
        try {
            Intent i = new Intent(this, ForwardService.class);
            if (Build.VERSION.SDK_INT >= 26) {
                startForegroundService(i);
            } else {
                startService(i);
            }
        } catch (Throwable t) {
            log("启动常驻服务失败：" + t);
        }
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

    private void showDiag() {
        String d = NotifListener.lastDiag;
        if (d == null || d.trim().isEmpty()) {
            d = getSharedPreferences("qq2tv", MODE_PRIVATE).getString("lastDiag", "");
        }
        if (d == null || d.trim().isEmpty()) {
            diagText.setText("还没捕获到 QQ 通知。\n请让好友给你发一条消息（保证 QQ 有通知弹出），然后再点这个按钮。");
            return;
        }
        diagText.setText(d);
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("qq2tv-diag", d));
            log("诊断信息已复制到剪贴板，可以直接发给开发者");
        } catch (Throwable t) {
            log("复制失败：" + t);
        }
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
        StringBuilder sb = new StringBuilder();
        if (ip.isEmpty()) {
            sb.append("电视：未连接（可点「搜索电视」）");
        } else {
            sb.append("电视：").append(ip);
        }
        sb.append("\n常驻服务：").append(ForwardService.status);
        sb.append("\n待补发：").append(Outbox.size(this)).append(" 条")
                .append("   锁屏待发：").append(ReplyQueue.size(this)).append(" 条");
        sb.append("\n自动发送：").append(AutoSendService.isReady() ? "可用" : "未开启（点下面的无障碍按钮）");
        sb.append("\n监听服务：").append(NotifListener.bound ? "运行中" : (ok ? "已授权但未连上（切一下开关或重启手机）" : "未授权"));
        statusText.setText(sb.toString());
    }

    private void log(String s) {
        String line = hhmmss.format(new Date()) + "  " + s + "\n";
        logText.append(line);
    }
}
