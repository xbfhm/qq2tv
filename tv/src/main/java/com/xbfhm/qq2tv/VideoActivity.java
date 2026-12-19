package com.xbfhm.qq2tv;

import android.app.Activity;
import android.net.Uri;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.os.Handler;
import android.os.Looper;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.VideoView;

/** 播放聊天里的视频（经服务器代理）。 */
public class VideoActivity extends Activity {

    private VideoView vv;
    private TextView st;
    private SeekBar seek;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private boolean dragging = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_video);
        vv = (VideoView) findViewById(R.id.videoView);
        st = (TextView) findViewById(R.id.videoStatus);
        seek = (SeekBar) findViewById(R.id.videoSeek);
        seek.setMax(1000);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
            }

            @Override
            public void onStartTrackingTouch(SeekBar sb) {
                dragging = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar sb) {
                dragging = false;
                try {
                    int dur = vv.getDuration();
                    if (dur > 0) vv.seekTo((int) (dur * (sb.getProgress() / 1000.0)));
                } catch (Throwable t) {
                    // ignore
                }
            }
        });
        ui.post(tick);
        String raw = getIntent().getStringExtra("url");
        if (raw == null || raw.isEmpty()) {
            finish();
            return;
        }
        String play = Net.url(this, "/tv/video?u=" + Uri.encode(raw));
        st.setText("加载视频…");
        vv.setOnPreparedListener(new android.media.MediaPlayer.OnPreparedListener() {
            @Override
            public void onPrepared(android.media.MediaPlayer mp) {
                st.setText("正在播放");
                try {
                    vv.start();
                } catch (Throwable t) {
                    // ignore
                }
            }
        });
        vv.setOnErrorListener(new android.media.MediaPlayer.OnErrorListener() {
            @Override
            public boolean onError(android.media.MediaPlayer mp, int what, int extra) {
                st.setText("播放失败（what=" + what + " extra=" + extra + "）· 按返回退出");
                return true;
            }
        });
        vv.setVideoURI(Uri.parse(play));
        vv.requestFocus();
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            try {
                int dur = vv.getDuration();
                int pos = vv.getCurrentPosition();
                if (dur > 0) {
                    if (!dragging) seek.setProgress((int) (pos * 1000L / dur));
                    st.setText(fmt(pos) + " / " + fmt(dur) + "   OK 暂停/继续 · 左右快进快退 · 返回退出");
                }
            } catch (Throwable t) {
                // ignore
            }
            ui.postDelayed(this, 500);
        }
    };

    private String fmt(int ms) {
        if (ms < 0) ms = 0;
        int s = ms / 1000;
        return String.format("%02d:%02d", s / 60, s % 60);
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(e);
        int k = e.getKeyCode();
        if (k == KeyEvent.KEYCODE_BACK) {
            finish();
            return true;
        }
        if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER) {
            try {
                if (vv.isPlaying()) {
                    vv.pause();
                    st.setText("已暂停 · OK 继续");
                } else {
                    vv.start();
                    st.setText("OK 暂停/继续 · 左右键快进快退 · 返回键退出");
                }
            } catch (Throwable t) {
                // ignore
            }
            return true;
        }
        if (k == KeyEvent.KEYCODE_DPAD_LEFT) {
            try {
                vv.seekTo(Math.max(0, vv.getCurrentPosition() - 5000));
            } catch (Throwable t) {
                // ignore
            }
            return true;
        }
        if (k == KeyEvent.KEYCODE_DPAD_RIGHT) {
            try {
                vv.seekTo(vv.getCurrentPosition() + 5000);
            } catch (Throwable t) {
                // ignore
            }
            return true;
        }
        return true;
    }
}
