package pl.nieoficjalny.vidertv;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Prosty loader miniatur z pamięcią podręczną. */
final class ImageLoader {
    private static ImageLoader instance;

    static synchronized ImageLoader get() {
        if (instance == null) instance = new ImageLoader();
        return instance;
    }

    private final ExecutorService pool = Executors.newFixedThreadPool(4);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final LruCache<String, Bitmap> cache;

    private ImageLoader() {
        int max = (int) Math.min(Runtime.getRuntime().maxMemory() / 8, 24L * 1024 * 1024);
        cache = new LruCache<String, Bitmap>(max) {
            @Override
            protected int sizeOf(String key, Bitmap value) {
                return value.getByteCount();
            }
        };
    }

    void load(final ImageView view, final String url) {
        view.setTag(url);
        view.setImageBitmap(null);
        if (url == null || url.length() == 0) return;
        Bitmap hit = cache.get(url);
        if (hit != null) {
            view.setImageBitmap(hit);
            return;
        }
        pool.execute(new Runnable() {
            @Override
            public void run() {
                if (!url.equals(view.getTag())) return; // widok dostał już inny film
                final Bitmap bmp = fetch(url);
                if (bmp == null) return;
                cache.put(url, bmp);
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (url.equals(view.getTag())) view.setImageBitmap(bmp);
                    }
                });
            }
        });
    }

    private static Bitmap fetch(String url) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            c.setRequestProperty("User-Agent", Api.UA);
            c.setRequestProperty("Referer", Api.REFERER);
            if (c.getResponseCode() != 200) return null;
            InputStream in = c.getInputStream();
            byte[] data;
            try {
                data = Api.readAll(in);
            } finally {
                in.close();
            }
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, o);
            int sample = 1;
            while (o.outWidth / (sample * 2) >= 400) sample *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeByteArray(data, 0, data.length, o);
        } catch (Exception e) {
            return null;
        } catch (OutOfMemoryError e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
