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

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Chargement paresseux des images (0.3.1, inspiré des principes de
 * ReFra : miniatures plateforme, caches mémoire+disque, décodage à la
 * taille d'affichage, préchargement borné — réimplémentation originale).
 *
 * - Seules les cellules visibles demandent un décodage ; une tâche dont
 *   la cellule a été recyclée (tag différent) est abandonnée AVANT de
 *   décoder, et la file est bornée : un défilement rapide n'empile pas
 *   des milliers de décodages hors écran.
 * - Cache mémoire LRU borné + cache disque persistant des miniatures :
 *   rouvrir l'application ne redécode pas la grille.
 * - Plein écran échantillonné pour tenir dans l'écran (jamais la pleine
 *   résolution 12 MP en mémoire), OOM rattrapé avec repli plus petit.
 */
public final class ThumbLoader {
    private static ThumbLoader instance;

    private final Context appContext;
    private final ThreadPoolExecutor executor;
    /** File prioritaire images nettes : jamais derrière 81 miniatures. */
    private final ThreadPoolExecutor sharpExecutor;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final LruCache<String, Bitmap> cache;
    private final Set<String> inFlight =
            Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());

    private ThumbLoader(Context context) {
        appContext = context.getApplicationContext();
        executor = new ThreadPoolExecutor(4, 4, 30, TimeUnit.SECONDS,
                new ArrayBlockingQueue<Runnable>(96),
                (task, pool) -> {
                    // File pleine : jeter la plus ancienne ET libérer sa
                    // clé, sinon inFlight grandit sans borne.
                    Runnable oldest = pool.getQueue().poll();
                    if (oldest instanceof KeyedTask) {
                        inFlight.remove(((KeyedTask) oldest).key);
                    }
                    if (!pool.isShutdown()) pool.execute(task);
                });
        sharpExecutor = new ThreadPoolExecutor(2, 2, 30, TimeUnit.SECONDS,
                new ArrayBlockingQueue<Runnable>(32),
                new ThreadPoolExecutor.DiscardOldestPolicy());
        // Purge du cache disque en arrière-plan, une fois par processus.
        sharpExecutor.execute(this::pruneDiskCache);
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

    private static final class KeyedTask implements Runnable {
        final String key;
        final Runnable body;

        KeyedTask(String key, Runnable body) {
            this.key = key;
            this.body = body;
        }

        @Override
        public void run() {
            body.run();
        }
    }

    private void submit(String key, Runnable task) {
        try {
            executor.execute(new KeyedTask(key, task));
        } catch (Exception ignored) {
            inFlight.remove(key);
        }
    }

    private void submitSharp(String key, Runnable task) {
        try {
            sharpExecutor.execute(new KeyedTask(key, task));
        } catch (Exception ignored) {
            inFlight.remove(key);
        }
    }

    /** Miniature mémoire seule (coffre : jamais de cache disque en clair). */
    public void loadMemory(String uriString, ImageView imageView, int sizePx) {
        loadInternal(uriString, imageView, sizePx, false);
    }

    /** Miniature de cellule : mémoire -> disque -> plateforme/décodage. */
    public void load(String uriString, ImageView imageView, int sizePx) {
        // Les fichiers du coffre (file:// privé) ne vont jamais sur disque.
        loadInternal(uriString, imageView, sizePx,
                uriString == null || !uriString.startsWith("file:"));
    }

    private void loadInternal(String uriString, ImageView imageView,
                              int sizePx, boolean useDisk) {
        final String key = uriString + "@" + sizePx;
        if (key.equals(imageView.getTag()) && inFlight.contains(key)) {
            return; // déjà en cours pour cette cellule : pas de clignotement
        }
        imageView.setTag(key);
        Bitmap cached = cache.get(key);
        if (cached != null) {
            setBitmap(imageView, cached);
            return;
        }
        imageView.setImageBitmap(null);
        inFlight.add(key);
        submit(key, () -> {
            try {
                // Cellule recyclée entre-temps : ne rien décoder hors écran.
                if (!key.equals(imageView.getTag())) return;
                Bitmap bitmap = useDisk ? readDiskCache(key) : null;
                if (bitmap == null) {
                    bitmap = decodeThumbnail(Uri.parse(uriString), sizePx);
                    if (bitmap != null && useDisk) writeDiskCache(key, bitmap);
                }
                if (bitmap != null) cache.put(key, bitmap);
                final Bitmap result = bitmap;
                mainHandler.post(() -> {
                    if (key.equals(imageView.getTag())) {
                        setBitmap(imageView, result);
                    }
                });
            } finally {
                inFlight.remove(key);
            }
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
        } catch (Exception | OutOfMemoryError ignored) {
            // Repli sur le décodage manuel échantillonné ci-dessous.
        }
        return decodeSampled(appContext, uri.toString(), sizePx, sizePx, false);
    }

    // ---- Cache disque des miniatures -------------------------------------

    private File diskFile(String key) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(key.getBytes("UTF-8"));
            StringBuilder name = new StringBuilder();
            for (int i = 0; i < 16; i++) name.append(String.format("%02x", hash[i]));
            File dir = new File(appContext.getCacheDir(), "miniatures");
            if (!dir.exists()) {
                //noinspection ResultOfMethodCallIgnored
                dir.mkdirs();
            }
            return new File(dir, name + ".jpg");
        } catch (Exception e) {
            return null;
        }
    }

    private Bitmap readDiskCache(String key) {
        try {
            File file = diskFile(key);
            if (file == null || !file.exists()) return null;
            Bitmap bitmap;
            try (InputStream in = new FileInputStream(file)) {
                bitmap = BitmapFactory.decodeStream(in);
            }
            if (bitmap == null) {
                // Fichier corrompu : le retirer, il sera régénéré.
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            } else {
                //noinspection ResultOfMethodCallIgnored
                file.setLastModified(System.currentTimeMillis());
            }
            return bitmap;
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }

    private void writeDiskCache(String key, Bitmap bitmap) {
        File tmp = null;
        try {
            File file = diskFile(key);
            if (file == null || file.exists()) return;
            // Écriture atomique : temporaire unique puis renommage, deux
            // décodages simultanés ne corrompent jamais le fichier final.
            tmp = new File(file.getParentFile(),
                    file.getName() + "." + Thread.currentThread().getId() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)) {
                    //noinspection ResultOfMethodCallIgnored
                    tmp.delete();
                    return;
                }
            }
            if (!tmp.renameTo(file)) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            }
        } catch (Exception ignored) {
            if (tmp != null) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            }
        }
    }

    /** Cache disque borné (~150 Mo) : purge des plus anciennes. */
    private void pruneDiskCache() {
        try {
            File dir = new File(appContext.getCacheDir(), "miniatures");
            File[] files = dir.listFiles();
            if (files == null) return;
            long total = 0;
            java.util.List<File> sorted = new java.util.ArrayList<>();
            for (File file : files) {
                if (file.getName().endsWith(".tmp")) {
                    //noinspection ResultOfMethodCallIgnored
                    file.delete();
                } else {
                    total += file.length();
                    sorted.add(file);
                }
            }
            long cap = 150L * 1024 * 1024;
            if (total <= cap) return;
            sorted.sort((a, b) -> Long.compare(a.lastModified(), b.lastModified()));
            for (File file : sorted) {
                if (total <= cap * 4 / 5) break;
                long len = file.length();
                if (file.delete()) total -= len;
            }
        } catch (Exception ignored) {
        }
    }

    /** Invalide toutes les tailles d'un média (édition/remplacement). */
    public void invalidate(String uriString) {
        for (String key : cache.snapshot().keySet()) {
            if (key.startsWith(uriString + "@")
                    || key.startsWith(uriString + "#")) {
                cache.remove(key);
            }
        }
        submitSharp(uriString, () -> {
            for (int size : new int[]{120, 140, 160, 180, 240, 360, 420, 720}) {
                File file = diskFile(uriString + "@" + size);
                if (file != null) {
                    //noinspection ResultOfMethodCallIgnored
                    file.delete();
                }
            }
        });
    }

    /** Réduit le cache mémoire sous pression (onTrimMemory). */
    public void trimMemory(int level) {
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_MODERATE) {
            cache.evictAll();
        } else if (level >= android.content.ComponentCallbacks2
                .TRIM_MEMORY_BACKGROUND) {
            cache.trimToSize(cache.maxSize() / 2);
        }
    }

    /**
     * Image nette plein écran (visionneuse, cartes swipe) : échantillonnée
     * pour l'écran, placeholder miniature si déjà en cache, jamais la
     * pleine résolution. Vidéos : poster à la taille demandée.
     */
    public void loadSharp(MediaItem item, ImageView imageView, int targetW, int targetH) {
        final String key = item.uri + "#sharp@" + targetW + "x" + targetH;
        imageView.setTag(key);
        Bitmap cached = cache.get(key);
        if (cached != null) {
            setBitmap(imageView, cached);
            return;
        }
        Bitmap placeholder = null;
        for (int size : new int[]{720, 420, 360, 180}) {
            placeholder = cache.get(item.uri + "@" + size);
            if (placeholder != null) break;
        }
        if (placeholder != null) setBitmap(imageView, placeholder);
        if (!inFlight.add(key)) return; // déjà en cours
        submitSharp(key, () -> {
            try {
                if (!key.equals(imageView.getTag())) return;
                Bitmap bitmap = decodeSharp(item, targetW, targetH);
                if (bitmap != null) cache.put(key, bitmap);
                final Bitmap result = bitmap;
                mainHandler.post(() -> {
                    if (key.equals(imageView.getTag()) && result != null) {
                        setBitmap(imageView, result);
                    }
                });
            } finally {
                inFlight.remove(key);
            }
        });
    }

    /** Précharge borné : voisins immédiats seulement (appelant responsable). */
    public void preloadSharp(MediaItem item, int targetW, int targetH) {
        final String key = item.uri + "#sharp@" + targetW + "x" + targetH;
        if (cache.get(key) != null) return;
        if (!inFlight.add(key)) return;
        submitSharp(key, () -> {
            try {
                Bitmap bitmap = decodeSharp(item, targetW, targetH);
                if (bitmap != null) cache.put(key, bitmap);
            } finally {
                inFlight.remove(key);
            }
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
            } catch (Exception | OutOfMemoryError ignored) {
            }
            MediaMetadataRetriever retriever = new MediaMetadataRetriever();
            try {
                retriever.setDataSource(appContext, uri);
                Bitmap frame = retriever.getFrameAtTime(0,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                if (frame != null && (frame.getWidth() > targetW
                        || frame.getHeight() > targetH)) {
                    float ratio = Math.min(
                            (float) targetW / frame.getWidth(),
                            (float) targetH / frame.getHeight());
                    Bitmap scaled = Bitmap.createScaledBitmap(frame,
                            Math.max(1, Math.round(frame.getWidth() * ratio)),
                            Math.max(1, Math.round(frame.getHeight() * ratio)),
                            true);
                    if (scaled != frame) frame.recycle();
                    return scaled;
                }
                return frame;
            } catch (Exception | OutOfMemoryError e) {
                return null;
            } finally {
                try { retriever.release(); } catch (Exception ignored) { }
            }
        }
        return decodeSampled(appContext, item.uri, targetW, targetH, true);
    }

    /**
     * Décode échantillonné : cover=true = plein écran (tenir dans l'écran,
     * plafond mémoire dur), cover=false = tenir dans la boîte cible.
     * OOM : nouvel essai à résolution moitié, jamais de crash.
     */
    public static Bitmap decodeSampled(Context context, String uriString,
                                       int targetW, int targetH, boolean cover) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = context.getContentResolver()
                    .openInputStream(Uri.parse(uriString))) {
                if (in == null) return null;
                BitmapFactory.decodeStream(in, null, bounds);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
            int sample = cover
                    ? PerfLogic.sharpSampleSize(bounds.outWidth, bounds.outHeight,
                            targetW, targetH)
                    : EditLogic.sampleSizeToFit(bounds.outWidth, bounds.outHeight,
                            Math.max(targetW, targetH));
            for (int attempt = 0; attempt < 3; attempt++) {
                try {
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inSampleSize = sample;
                    Bitmap bitmap;
                    try (InputStream in = context.getContentResolver()
                            .openInputStream(Uri.parse(uriString))) {
                        if (in == null) return null;
                        bitmap = BitmapFactory.decodeStream(in, null, opts);
                    }
                    if (bitmap == null) return null;
                    return applyExifOrientation(context, uriString, bitmap);
                } catch (OutOfMemoryError oom) {
                    sample *= 2; // repli résolution inférieure
                }
            }
            return null;
        } catch (Exception | OutOfMemoryError e) {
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
        } catch (Exception | OutOfMemoryError e) {
            return bitmap;
        }
    }

    public long cacheBytes() {
        return cache.size() * 1024L;
    }

    public void clearCache() {
        cache.evictAll();
    }

    /** Décode borné par maxPx (éditeur, pivoter) avec repli OOM. */
    public static Bitmap decodeFull(Context context, String uriString, int maxPx) {
        return decodeSampled(context, uriString, maxPx, maxPx, false);
    }
}
