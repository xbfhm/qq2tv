package com.xbfhm.qq2tv;

import android.app.Activity;
import android.net.Uri;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.widget.MediaController;
import android.widget.TextView;
import android.widget.VideoView;

/** 播放聊天里的视频（经服务器代理）。 */
public class VideoActivity extends Activity {

    private VideoView vv;
    private TextView st;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_video);
        vv = (VideoView) findViewById(R.id.videoView);
        st = (TextView) findViewById(R.id.videoStatus);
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
                st.setText("OK 暂停/继续 · 左右键快进快退 · 返回键退出");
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
