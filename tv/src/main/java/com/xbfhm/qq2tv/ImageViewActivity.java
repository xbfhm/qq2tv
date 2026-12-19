package com.xbfhm.qq2tv;

import android.app.Activity;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

/** 全屏看大图，左右切换同一消息里的多张图。 */
public class ImageViewActivity extends Activity {

    private String[] urls = new String[0];
    private String[] files = new String[0];
    private int index = 0;
    private ImageView img;
    private TextView hint;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_image);
        img = (ImageView) findViewById(R.id.bigImage);
        hint = (TextView) findViewById(R.id.bigImageHint);
        String csv = getIntent().getStringExtra("images");
        index = getIntent().getIntExtra("index", 0);
        if (csv != null) urls = csv.split(",");
        String fc = getIntent().getStringExtra("files");
        if (fc != null && !fc.isEmpty()) files = fc.split(",");
        if (urls.length == 0) {
            finish();
            return;
        }
        if (index < 0 || index >= urls.length) index = 0;
        show();
    }

    private void show() {
        hint.setText((index + 1) + " / " + urls.length + "   左右键切换 · 返回键退出");
        final String u = urls[index];
        String fid = (index < files.length) ? files[index] : "";
        img.setImageBitmap(null);
        ImgLoader.loadImageEx(this, u, fid, 1600, new ImgLoader.Cb() {
            @Override
            public void onBitmap(Bitmap b) {
                if (b != null && u.equals(urls[index])) img.setImageBitmap(b);
            }
        });
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            int k = e.getKeyCode();
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) {
                if (index > 0) {
                    index--;
                    show();
                }
                return true;
            }
            if (k == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (index < urls.length - 1) {
                    index++;
                    show();
                }
                return true;
            }
            if (k == KeyEvent.KEYCODE_BACK || k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER) {
                finish();
                return true;
            }
        }
        return super.dispatchKeyEvent(e);
    }
}
