package com.xbfhm.qq2tv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 简易图片加载器：经服务器代理下载 + 内存缓存。 */
public final class ImgLoader {

    public interface Cb {
        void onBitmap(Bitmap b);
    }

    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(64) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return 1;
        }
    };
    private static final ExecutorService POOL = Executors.newFixedThreadPool(4);
    private static final Handler UI = new Handler(Looper.getMainLooper());

    private ImgLoader() {
    }

    public static Bitmap cached(String key) {
        return CACHE.get(key);
    }

    public static void load(final Context ctx, final String key, final String httpUrl, final int maxSide, final Cb cb) {
        Bitmap b = CACHE.get(key);
        if (b != null) {
            cb.onBitmap(b);
            return;
        }
        final Context app = ctx.getApplicationContext() == null ? ctx : ctx.getApplicationContext();
        POOL.execute(new Runnable() {
            @Override
            public void run() {
                Bitmap bm = null;
                try {
                    byte[] data = Net.getBytesUrl(httpUrl, 15000);
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(data, 0, data.length, o);
                    int samp = 1;
                    int m = Math.max(o.outWidth, o.outHeight);
                    while (m / samp > maxSide) samp *= 2;
                    BitmapFactory.Options o2 = new BitmapFactory.Options();
                    o2.inSampleSize = samp;
                    bm = BitmapFactory.decodeByteArray(data, 0, data.length, o2);
                } catch (Throwable t) {
                    // ignore
                }
                final Bitmap fb = bm;
                if (fb != null) CACHE.put(key, fb);
                UI.post(new Runnable() {
                    @Override
                    public void run() {
                        cb.onBitmap(fb);
                    }
                });
            }
        });
    }

    public static void loadImage(final Context ctx, final String rawUrl, final int maxSide, final Cb cb) {
        loadImageEx(ctx, rawUrl, "", maxSide, cb);
    }

    public static void loadImageEx(final Context ctx, final String rawUrl, final String fileId, final int maxSide, final Cb cb) {
        String path = "/tv/img?u=" + android.net.Uri.encode(rawUrl == null ? "" : rawUrl);
        if (fileId != null && !fileId.isEmpty()) path += "&f=" + android.net.Uri.encode(fileId);
        String u = Net.url(ctx, path);
        load(ctx, "img:" + rawUrl + "|" + fileId + "#" + maxSide, u, maxSide, cb);
    }

    public static void loadAvatar(final Context ctx, final String uin, final Cb cb) {
        if (uin == null || uin.isEmpty()) {
            cb.onBitmap(null);
            return;
        }
        String u = Net.url(ctx, "/tv/avatar?uin=" + uin);
        load(ctx, "av:" + uin + "#" + 120, u, 120, cb);
    }
}
