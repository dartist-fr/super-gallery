package fr.dartist.supergallery;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.util.Size;
import android.widget.ImageView;

import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Chargement asynchrone des miniatures, avec cache mémoire. */
public final class ThumbLoader {
    private static ThumbLoader instance;

    private final Context appContext;
    private final ExecutorService executor = Executors.newFixedThreadPool(4);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final LruCache<String, Bitmap> cache;

    private ThumbLoader(Context context) {
        appContext = context.getApplicationContext();
        int maxKb = (int) (Runtime.getRuntime().maxMemory() / 1024 / 8);
        cache = new LruCache<String, Bitmap>(Math.max(4096, maxKb)) {
            @Override
            protected int sizeOf(String key, Bitmap bitmap) {
                return bitmap.getByteCount() / 1024;
            }
        };
    }

    public static synchronized ThumbLoader get(Context context) {
        if (instance == null) instance = new ThumbLoader(context);
        return instance;
    }

    /** Affiche la miniature de uri dans imageView (placeholder gris en attendant). */
    public void load(String uriString, ImageView imageView, int sizePx) {
        imageView.setTag(uriString);
        Bitmap cached = cache.get(uriString + "@" + sizePx);
        if (cached != null) {
            setBitmap(imageView, cached);
            return;
        }
        imageView.setImageBitmap(null);
        executor.execute(() -> {
            Bitmap bitmap = decodeThumbnail(Uri.parse(uriString), sizePx);
            if (bitmap != null) cache.put(uriString + "@" + sizePx, bitmap);
            mainHandler.post(() -> {
                if (uriString.equals(imageView.getTag())) {
                    setBitmap(imageView, bitmap);
                }
            });
        });
    }

    private static void setBitmap(ImageView imageView, Bitmap bitmap) {
        if (imageView instanceof ZoomImageView && bitmap != null) {
            ((ZoomImageView) imageView).setBitmap(bitmap);
        } else {
            imageView.setImageBitmap(bitmap);
        }
    }

    private Bitmap decodeThumbnail(Uri uri, int sizePx) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                return appContext.getContentResolver()
                        .loadThumbnail(uri, new Size(sizePx, sizePx), null);
            }
        } catch (Exception ignored) {
            // Repli sur le décodage manuel ci-dessous.
        }
        try (InputStream in = appContext.getContentResolver().openInputStream(uri)) {
            if (in == null) return null;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = 4;
            return BitmapFactory.decodeStream(in, null, opts);
        } catch (Exception e) {
            return null;
        }
    }

    /** Taille du cache mémoire des miniatures, en octets. */
    public long cacheBytes() {
        return cache.size() * 1024L;
    }

    public void clearCache() {
        cache.evictAll();
    }

    /** Décode une photo en pleine taille raisonnable pour la visionneuse. */
    public static Bitmap decodeFull(Context context, String uriString, int maxPx) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = context.getContentResolver()
                    .openInputStream(Uri.parse(uriString))) {
                BitmapFactory.decodeStream(in, null, bounds);
            }
            int sample = 1;
            while (bounds.outWidth / (sample * 2) >= maxPx
                    || bounds.outHeight / (sample * 2) >= maxPx) {
                sample *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            try (InputStream in = context.getContentResolver()
                    .openInputStream(Uri.parse(uriString))) {
                return BitmapFactory.decodeStream(in, null, opts);
            }
        } catch (Exception e) {
            return null;
        }
    }
}
