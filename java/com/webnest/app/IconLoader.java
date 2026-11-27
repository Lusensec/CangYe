package com.webnest.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 站点图标异步加载：内存 LRU + 磁盘缓存 + 首字母兜底。 */
public class IconLoader {

    public interface Callback {
        void onLoaded(String key, Bitmap bitmap);
    }

    private static final LruCache<String, Bitmap> MEMORY = new LruCache<>(150);
    private static final ExecutorService POOL = Executors.newFixedThreadPool(4);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    public static void load(final Context ctx, final String url, final Callback cb) {
        Bitmap cached = MEMORY.get(url);
        if (cached != null) {
            cb.onLoaded(url, cached);
            return;
        }
        final Context app = ctx.getApplicationContext();
        POOL.execute(new Runnable() {
            @Override
            public void run() {
                Bitmap b = null;
                try {
                    b = Util.loadFavicon(app, url);
                } catch (Exception ignored) {
                }
                if (b == null) b = Util.letterBitmap(url);
                final Bitmap result = b;
                MEMORY.put(url, result);
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        cb.onLoaded(url, result);
                    }
                });
            }
        });
    }
}
