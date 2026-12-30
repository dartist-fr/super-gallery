package fr.dartist.supergallery;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.media.MediaMetadataRetriever;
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
            ((ZoomImageView) imageView).setBitmapKeepTransform(bitmap);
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


    /**
     * Charge une image NETTE à la résolution de l'écran (cartes swipe,
     * visionneuse) : décodage échantillonné du fichier original, jamais
     * la miniature de grille étirée. Placeholder = miniature en cache si
     * elle existe, remplacée dès que l'image nette est prête.
     * Pour les vidéos : poster à la taille demandée.
     */
    public void loadSharp(MediaItem item, ImageView imageView, int targetW, int targetH) {
        String key = item.uri + "#sharp@" + targetW + "x" + targetH;
        imageView.setTag(key);
        Bitmap cached = cache.get(key);
        if (cached != null) {
            setBitmap(imageView, cached);
            return;
        }
        // Placeholder immédiat : miniature déjà en cache, sinon rien.
        Bitmap placeholder = null;
        for (int size : new int[]{1080, 720, 420, 360}) {
            placeholder = cache.get(item.uri + "@" + size);
            if (placeholder != null) break;
        }
        if (placeholder != null) setBitmap(imageView, placeholder);
        executor.execute(() -> {
            Bitmap bitmap = decodeSharp(item, targetW, targetH);
            if (bitmap != null) cache.put(key, bitmap);
            mainHandler.post(() -> {
                if (key.equals(imageView.getTag()) && bitmap != null) {
                    setBitmap(imageView, bitmap);
                }
            });
        });
    }

    /** Précharge en arrière-plan l'image nette (cartes suivantes du swipe). */
    public void preloadSharp(MediaItem item, int targetW, int targetH) {
        String key = item.uri + "#sharp@" + targetW + "x" + targetH;
        if (cache.get(key) != null) return;
        executor.execute(() -> {
            Bitmap bitmap = decodeSharp(item, targetW, targetH);
            if (bitmap != null) cache.put(key, bitmap);
        });
    }

    private Bitmap decodeSharp(MediaItem item, int targetW, int targetH) {
        Uri uri = Uri.parse(item.uri);
        if (item.isVideo) {
            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    return appContext.getContentResolver().loadThumbnail(
                            uri, new Size(targetW, targetH), null);
                }
            } catch (Exception ignored) {
            }
            MediaMetadataRetriever retriever = new MediaMetadataRetriever();
            try {
                retriever.setDataSource(appContext, uri);
                return retriever.getFrameAtTime(0,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            } catch (Exception e) {
                return null;
            } finally {
                try { retriever.release(); } catch (Exception ignored) { }
            }
        }
        return decodeSampled(appContext, item.uri, targetW, targetH, true);
    }

    /**
     * Décode une photo échantillonnée pour couvrir targetW x targetH
     * (cover=true : au moins la cible, net) ou tenir dedans (cover=false),
     * en appliquant l'orientation EXIF.
     */
    public static Bitmap decodeSampled(Context context, String uriString,
                                       int targetW, int targetH, boolean cover) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = context.getContentResolver()
                    .openInputStream(Uri.parse(uriString))) {
                BitmapFactory.decodeStream(in, null, bounds);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
            int sample = cover
                    ? EditLogic.sampleSizeFor(bounds.outWidth, bounds.outHeight,
                            targetW, targetH)
                    : EditLogic.sampleSizeToFit(bounds.outWidth, bounds.outHeight,
                            Math.max(targetW, targetH));
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            Bitmap bitmap;
            try (InputStream in = context.getContentResolver()
                    .openInputStream(Uri.parse(uriString))) {
                bitmap = BitmapFactory.decodeStream(in, null, opts);
            }
            if (bitmap == null) return null;
            return applyExifOrientation(context, uriString, bitmap);
        } catch (Exception e) {
            return null;
        }
    }

    /** Applique la rotation/retournement EXIF au bitmap décodé. */
    public static Bitmap applyExifOrientation(Context context, String uriString,
                                              Bitmap bitmap) {
        try (InputStream in = context.getContentResolver()
                .openInputStream(Uri.parse(uriString))) {
            if (in == null) return bitmap;
            ExifInterface exif = new ExifInterface(in);
            int orientation = exif.getAttributeInt(
                    ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            Matrix matrix = new Matrix();
            switch (orientation) {
                case ExifInterface.ORIENTATION_ROTATE_90:
                    matrix.postRotate(90);
                    break;
                case ExifInterface.ORIENTATION_ROTATE_180:
                    matrix.postRotate(180);
                    break;
                case ExifInterface.ORIENTATION_ROTATE_270:
                    matrix.postRotate(270);
                    break;
                case ExifInterface.ORIENTATION_FLIP_HORIZONTAL:
                    matrix.postScale(-1, 1);
                    break;
                case ExifInterface.ORIENTATION_FLIP_VERTICAL:
                    matrix.postScale(1, -1);
                    break;
                case ExifInterface.ORIENTATION_TRANSPOSE:
                    matrix.postRotate(90);
                    matrix.postScale(-1, 1);
                    break;
                case ExifInterface.ORIENTATION_TRANSVERSE:
                    matrix.postRotate(270);
                    matrix.postScale(-1, 1);
                    break;
                default:
                    return bitmap;
            }
            Bitmap rotated = Bitmap.createBitmap(bitmap, 0, 0,
                    bitmap.getWidth(), bitmap.getHeight(), matrix, true);
            if (rotated != bitmap) bitmap.recycle();
            return rotated;
        } catch (Exception e) {
            return bitmap;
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
            int sample = EditLogic.sampleSizeToFit(
                    bounds.outWidth, bounds.outHeight, maxPx);
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            Bitmap bitmap;
            try (InputStream in = context.getContentResolver()
                    .openInputStream(Uri.parse(uriString))) {
                bitmap = BitmapFactory.decodeStream(in, null, opts);
            }
            if (bitmap == null) return null;
            return applyExifOrientation(context, uriString, bitmap);
        } catch (Exception e) {
            return null;
        }
    }
}
