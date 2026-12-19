package com.xbfhm.qq2tv;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;

import org.json.JSONObject;

/** 我的 QQ：看登录状态 / 扫码登录。 */
public class AccountActivity extends Activity {

    private ImageView avatar, qr;
    private TextView nick, sub, hint;
    private Button refreshBtn, backBtn;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private volatile boolean running = true;
    private volatile boolean loggedIn = false;
    private volatile boolean loadingQr = false;
    private volatile long nextQrTry = 0;
    private volatile long lastRefreshReq = 0;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_account);
        avatar = (ImageView) findViewById(R.id.accAvatar);
        qr = (ImageView) findViewById(R.id.accQr);
        nick = (TextView) findViewById(R.id.accNick);
        sub = (TextView) findViewById(R.id.accSub);
        hint = (TextView) findViewById(R.id.accHint);
        refreshBtn = (Button) findViewById(R.id.accRefresh);
        backBtn = (Button) findViewById(R.id.accBack);

        refreshBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                refreshQrServer();
            }
        });
        backBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        refreshBtn.requestFocus();
        ui.post(tick);
    }

    @Override
    protected void onDestroy() {
        running = false;
        ui.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            checkStatus();
            ui.postDelayed(this, 3000);
        }
    };

    private void checkStatus() {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String resp = Net.get(AccountActivity.this, "/tv/login/status", 8000);
                    JSONObject o = new JSONObject(resp);
                    final boolean li = o.optBoolean("logged_in", false);
                    final String uin = o.optString("uin", "");
                    final String nk = o.optString("nick", "");
                    loggedIn = li;
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            if (li) {
                                showLoggedIn(uin, nk);
                            } else {
                                showLoggedOut();
                            }
                        }
                    });
                } catch (Throwable t) {
                    // ignore
                }
            }
        }, "qq2tv-login-status").start();
    }

    private void showLoggedIn(String uin, String nk) {
        nick.setText(nk == null || nk.isEmpty() ? "已登录" : nk);
        sub.setText("QQ " + uin + " · 已登录");
        avatar.setVisibility(View.VISIBLE);
        final String tg = "acc:" + uin;
        avatar.setTag(tg);
        ImgLoader.loadAvatar(this, uin, new ImgLoader.Cb() {
            @Override
            public void onBitmap(Bitmap b) {
                if (tg.equals(avatar.getTag()) && b != null) avatar.setImageBitmap(b);
            }
        });
        qr.setVisibility(View.GONE);
        hint.setText("已登录，手机 QQ 可以直接扫码切换账号：先点下面的「刷新二维码」");
    }

    private void showLoggedOut() {
        nick.setText("未登录 QQ");
        sub.setText("");
        avatar.setVisibility(View.GONE);
        qr.setVisibility(View.VISIBLE);
        hint.setText("用手机 QQ 扫上面的二维码登录（过期会自动刷新）");
        if (!loadingQr && System.currentTimeMillis() >= nextQrTry) {
            loadQr();
        }
    }

    private void refreshQrServer() {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Net.get(AccountActivity.this, "/tv/login/refresh", 8000);
                } catch (Throwable t) {
                    // ignore
                }
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        nextQrTry = System.currentTimeMillis() + 16000;
                        hint.setText("正在刷新二维码，请稍等…");
                    }
                });
            }
        }, "qq2tv-login-refresh").start();
    }

    private void loadQr() {
        loadingQr = true;
        nextQrTry = System.currentTimeMillis() + 12000;
        new Thread(new Runnable() {
            @Override
            public void run() {
                boolean ok = false;
                try {
                    byte[] data = Net.getBytesUrl(Net.url(AccountActivity.this, "/tv/login/qr"), 30000);
                    final Bitmap b = BitmapFactory.decodeByteArray(data, 0, data.length);
                    if (b != null) {
                        ok = true;
                        ui.post(new Runnable() {
                            @Override
                            public void run() {
                                qr.setImageBitmap(b);
                                hint.setText("用手机 QQ 扫上面的二维码登录（过期会自动刷新）");
                            }
                        });
                    }
                } catch (Throwable t) {
                    // 没找到二维码（过期或 QQ 刚重启）
                }
                if (!ok) {
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            hint.setText("二维码已过期，正在刷新…");
                        }
                    });
                    requestRefresh();
                    nextQrTry = System.currentTimeMillis() + 6000;
                }
                loadingQr = false;
            }
        }, "qq2tv-login-qr").start();
    }

    private void requestRefresh() {
        long now = System.currentTimeMillis();
        if (now - lastRefreshReq < 25000) return;
        lastRefreshReq = now;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Net.get(AccountActivity.this, "/tv/login/refresh", 8000);
                } catch (Throwable t) {
                    // ignore
                }
                nextQrTry = System.currentTimeMillis() + 18000;
            }
        }, "qq2tv-login-refresh2").start();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN && e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            finish();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }
}
