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
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.atomic.AtomicLong;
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
    /** Vues en attente d'une clé déjà en cours (préchargement voisine
     *  puis ouverture : sans elles, la vue restait sur le placeholder). */
    private final Map<String, List<WeakReference<ImageView>>> waiters =
            new ConcurrentHashMap<>();
    private final AtomicLong taskSequence = new AtomicLong();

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
        // UN seul fil pour les images nettes (0.4.2) : deux décodages
        // plein écran en parallèle, chacun avec sa copie de rotation
        // EXIF, doublaient le pic mémoire à l'ouverture. File à
        // priorité : la photo affichée passe avant les voisines, et
        // une tâche jetée libère sa clé (DiscardOldestPolicy la
        // laissait bloquée dans inFlight pour toujours).
        sharpExecutor = new ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS,
                new PriorityBlockingQueue<Runnable>(32),
                (task, pool) -> {
                    if (task instanceof KeyedTask) {
                        ((KeyedTask) task).discarded();
                    }
                });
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

    private final class KeyedTask implements Runnable, Comparable<KeyedTask> {
        final String key;
        final Runnable body;
        final int priority; // 0 = affiché, 1 = voisine/préchargement
        final long sequence = taskSequence.incrementAndGet();

        KeyedTask(String key, Runnable body) {
            this(key, body, 1);
        }

        KeyedTask(String key, Runnable body, int priority) {
            this.key = key;
            this.body = body;
            this.priority = priority;
        }

        @Override
        public void run() {
            try {
                body.run();
            } catch (Throwable ignored) {
                // Un décodage raté (OOM, format) ne tue jamais le processus :
                // la cellule garde son placeholder, la clé est libérée.
                inFlight.remove(key);
                waiters.remove(key);
            }
        }

        @Override
        public int compareTo(KeyedTask other) {
            int byPriority = Integer.compare(priority, other.priority);
            return byPriority != 0 ? byPriority
                    : Long.compare(sequence, other.sequence);
        }

        /** Tâche jamais exécutée : libérer clé et vues en attente. */
        void discarded() {
            inFlight.remove(key);
            waiters.remove(key);
        }
    }

    private void submit(String key, Runnable task) {
        try {
            executor.execute(new KeyedTask(key, task));
        } catch (Exception ignored) {
            inFlight.remove(key);
        }
    }

    private void submitSharp(String key, Runnable task, int priority) {
        try {
            // File bornée : au-delà de 32, jeter la plus ancienne des
            // moins prioritaires plutôt que d'empiler sans fin.
            if (sharpExecutor.getQueue().size() >= 32) {
                Runnable[] queued = sharpExecutor.getQueue()
                        .toArray(new Runnable[0]);
                KeyedTask victim = null;
                for (Runnable runnable : queued) {
                    if (runnable instanceof KeyedTask) {
                        KeyedTask candidate = (KeyedTask) runnable;
                        if (victim == null
                                || candidate.compareTo(victim) > 0) {
                            victim = candidate;
                        }
                    }
                }
                if (victim != null && sharpExecutor.getQueue().remove(victim)) {
                    victim.discarded();
                }
            }
            sharpExecutor.execute(new KeyedTask(key, task, priority));
        } catch (Exception ignored) {
            inFlight.remove(key);
            waiters.remove(key);
        }
    }

    /** Réveille toutes les vues qui attendaient cette clé. */
    private void deliverToWaiters(String key, Bitmap bitmap) {
        List<WeakReference<ImageView>> views = waiters.remove(key);
        if (views == null || bitmap == null) return;
        for (WeakReference<ImageView> ref : views) {
            ImageView view = ref.get();
            if (view != null && key.equals(view.getTag())) {
                setBitmap(view, bitmap);
            }
        }
    }

    /**
     * Meilleure miniature déjà en mémoire, sans décodage ni attente :
     * la transition miniature -> visionneuse démarre dès la première
     * image avec ce que la grille affichait déjà (0.7.8).
     */
    public Bitmap cachedPlaceholder(String uriString) {
        if (uriString == null) return null;
        for (int size : new int[]{720, 420, 360, 240, 180, 140}) {
            Bitmap cached = cache.get(uriString + "@" + size);
            if (cached != null) return cached;
        }
        return null;
    }

    /** Miniature mémoire seule (coffre : jamais de cache disque en clair). */
    public void loadMemory(String uriString, ImageView imageView, int sizePx) {
        loadInternal(uriString, imageView, sizePx, false);
    }

    /** Miniature de cellule : mémoire -> disque -> plateforme/décodage. */
    public void load(String uriString, ImageView imageView, int sizePx) {
        // Les fichiers du coffre (file:// privé) ne vont jamais sur disque.
        loadInternal(uriString, imageView, sizePx,
                uriString == null || (!uriString.startsWith("file:")
                    && !MediaStreams.isVaultUri(uriString)));
    }

    private void loadInternal(String uriString, ImageView imageView,
                              int sizePx, boolean useDisk) {
        if (uriString == null || imageView == null) return;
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
        if (!inFlight.add(key)) {
            // Déjà en cours pour une autre cellule : s'inscrire en
            // attente au lieu de rester vide.
            waiters.computeIfAbsent(key,
                    k -> Collections.synchronizedList(new ArrayList<>()))
                    .add(new WeakReference<>(imageView));
            return;
        }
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
                    deliverToWaiters(key, result);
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
        if (MediaStreams.isVaultUri(uri.toString())) {
            Bitmap sampled = decodeSampled(appContext, uri.toString(),
                    sizePx, sizePx, false);
            // Vidéo du coffre : BitmapFactory ne décode pas une vidéo,
            // le poster vient du retriever via le provider déchiffré
            // (avant 0.5.2, cellule noire).
            return sampled != null ? sampled
                    : videoFrame(uri, sizePx, sizePx,
                            PerfLogic.NEIGHBOR_MAX_BYTES);
        }
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                Bitmap thumb = appContext.getContentResolver()
                        .loadThumbnail(uri, new Size(sizePx, sizePx), null);
                if (thumb != null) {
                    return capBitmap(thumb, Math.max(sizePx * 2, 64),
                            PerfLogic.NEIGHBOR_MAX_BYTES);
                }
            }
        } catch (Exception | OutOfMemoryError ignored) {
            // Repli ci-dessous.
        }
        Bitmap sampled = decodeSampled(appContext, uri.toString(),
                sizePx, sizePx, false);
        // Vidéo dont la miniature plateforme a échoué : poster
        // retriever au lieu d'une cellule noire (0.5.2).
        return sampled != null ? sampled
                : videoFrame(uri, sizePx, sizePx,
                        PerfLogic.NEIGHBOR_MAX_BYTES);
    }

    /**
     * Poster vidéo par MediaMetadataRetriever, à ~1 s (jamais la
     * première image souvent noire), borné en taille et en octets.
     * Sert de repli quand la miniature plateforme échoue et pour
     * les vidéos du coffre (provider déchiffré, rien en clair).
     */
    private Bitmap videoFrame(Uri uri, int targetW, int targetH,
                              long maxBytes) {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(appContext, uri);
            long durationMs = 0;
            try {
                String raw = retriever.extractMetadata(
                        MediaMetadataRetriever.METADATA_KEY_DURATION);
                if (raw != null) durationMs = Long.parseLong(raw);
            } catch (Exception ignored) {
            }
            long atUs = SwipeVideoLogic.posterTimeUs(durationMs);
            Bitmap frame = null;
            try {
                if (Build.VERSION.SDK_INT >= 27 && targetW > 0
                        && targetH > 0) {
                    frame = retriever.getScaledFrameAtTime(atUs,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                            targetW, targetH);
                }
            } catch (Exception | OutOfMemoryError ignored) {
                frame = null;
            }
            if (frame == null) {
                try {
                    frame = retriever.getFrameAtTime(atUs,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                } catch (Exception | OutOfMemoryError ignored) {
                    frame = null;
                }
            }
            if (frame == null && atUs > 0) {
                try {
                    frame = retriever.getFrameAtTime(0,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                } catch (Exception | OutOfMemoryError ignored) {
                    frame = null;
                }
            }
            return capBitmap(frame, PerfLogic.MAX_BITMAP_DIMENSION,
                    maxBytes);
        } catch (Exception | OutOfMemoryError e) {
            return null;
        } finally {
            try { retriever.release(); } catch (Exception ignored) { }
        }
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
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = new FileInputStream(file)) {
                BitmapFactory.decodeStream(in, null, bounds);
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = PerfLogic.sampleSizeForCap(
                    bounds.outWidth, bounds.outHeight, 1,
                    PerfLogic.NEIGHBOR_MAX_BYTES, 1440);
            try (InputStream in = new FileInputStream(file)) {
                bitmap = BitmapFactory.decodeStream(in, null, opts);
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
        }, 1);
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
     * Deux qualités (0.4.2) : affichée (plafond 12 Mo) et voisine
     * (~4 Mo, loadSharpNeighbor/preloadSharp) pour que courante +
     * voisine + poster ne cumulent plus trois pleins écrans.
     */
    public void loadSharp(MediaItem item, ImageView imageView, int targetW, int targetH) {
        loadSharp(item, imageView, targetW, targetH, true);
    }

    /** Voisine de pager : nette mais plafonnée, promue ensuite. */
    public void loadSharpNeighbor(MediaItem item, ImageView imageView,
                                  int targetW, int targetH) {
        loadSharp(item, imageView, targetW, targetH, false);
    }

    private void loadSharp(MediaItem item, ImageView imageView,
                           int targetW, int targetH, boolean fullQuality) {
        if (item == null || item.uri == null || imageView == null) return;
        final String key = sharpKey(item.uri, targetW, targetH, fullQuality);
        imageView.setTag(key);
        Bitmap cached = cache.get(key);
        if (cached != null) {
            setBitmap(imageView, cached);
            return;
        }
        Bitmap placeholder = null;
        if (fullQuality) {
            placeholder = cache.get(sharpKey(item.uri, targetW, targetH, false));
        }
        for (int size : new int[]{720, 420, 360, 180}) {
            if (placeholder != null) break;
            placeholder = cache.get(item.uri + "@" + size);
        }
        if (placeholder != null) setBitmap(imageView, placeholder);
        if (!inFlight.add(key)) {
            // Préchargement déjà en cours : attendre son résultat au
            // lieu de rester sur le placeholder (bug 0.4.1).
            waiters.computeIfAbsent(key,
                    k -> Collections.synchronizedList(new ArrayList<>()))
                    .add(new WeakReference<>(imageView));
            return;
        }
        submitSharp(key, () -> {
            try {
                Bitmap bitmap = decodeSharp(item, targetW, targetH, fullQuality);
                if (bitmap != null) cache.put(key, bitmap);
                final Bitmap result = bitmap;
                mainHandler.post(() -> {
                    if (key.equals(imageView.getTag()) && result != null) {
                        setBitmap(imageView, result);
                    }
                    deliverToWaiters(key, result);
                });
            } catch (Throwable ignored) {
                // Un décodage ne doit jamais tuer le processus.
                waiters.remove(key);
            } finally {
                inFlight.remove(key);
            }
        }, fullQuality ? 0 : 1);
    }

    private static String sharpKey(String uri, int targetW, int targetH,
                                   boolean fullQuality) {
        return uri + (fullQuality ? "#sharp@" : "#neighbor@")
                + targetW + "x" + targetH;
    }

    /** Précharge borné, qualité voisine : voisins immédiats seulement. */
    public void preloadSharp(MediaItem item, int targetW, int targetH) {
        if (item == null || item.uri == null) return;
        final String key = sharpKey(item.uri, targetW, targetH, false);
        if (cache.get(key) != null) return;
        if (!inFlight.add(key)) return;
        submitSharp(key, () -> {
            try {
                Bitmap bitmap = decodeSharp(item, targetW, targetH, false);
                if (bitmap != null) cache.put(key, bitmap);
                final Bitmap result = bitmap;
                mainHandler.post(() -> deliverToWaiters(key, result));
            } catch (Throwable ignored) {
                waiters.remove(key);
            } finally {
                inFlight.remove(key);
            }
        }, 1);
    }

    private Bitmap decodeSharp(MediaItem item, int targetW, int targetH,
                               boolean fullQuality) {
        long maxBytes = fullQuality
                ? PerfLogic.SHARP_MAX_BYTES : PerfLogic.NEIGHBOR_MAX_BYTES;
        Uri uri = Uri.parse(item.uri);
        if (item.isVideo) {
            // Poster borné (0.5.2) : demander la miniature plateforme
            // à la pleine taille d'écran était lent et échouait sur
            // certaines vidéos, carte noire à la clé. 1080 px de
            // grand côté suffit pour une carte/visionneuse nette,
            // le lecteur prend le relais dans la carte courante.
            int posterW = fullQuality ? targetW : Math.max(1, targetW / 2);
            int posterH = fullQuality ? targetH : Math.max(1, targetH / 2);
            int longest = Math.max(posterW, posterH);
            if (longest > 1080) {
                posterW = Math.max(1, posterW * 1080 / longest);
                posterH = Math.max(1, posterH * 1080 / longest);
            }
            try {
                if (Build.VERSION.SDK_INT >= 29
                        && !MediaStreams.isVaultUri(item.uri)) {
                    Bitmap poster = appContext.getContentResolver().loadThumbnail(
                            uri, new Size(posterW, posterH), null);
                    if (poster != null) {
                        return capBitmap(poster,
                                PerfLogic.MAX_BITMAP_DIMENSION, maxBytes);
                    }
                }
            } catch (Exception | OutOfMemoryError ignored) {
            }
            return videoFrame(uri, posterW, posterH, maxBytes);
        }
        return decodeSampled(appContext, item.uri, targetW, targetH, true,
                maxBytes);
    }

    /**
     * Ramène un bitmap déjà décodé (poster vidéo, miniature plateforme)
     * sous les plafonds dimension/octets, repli moitié sur OOM.
     */
    static Bitmap capBitmap(Bitmap bitmap, int maxDimension, long maxBytes) {
        if (bitmap == null) return null;
        Bitmap current = bitmap;
        for (int attempt = 0; attempt < 4; attempt++) {
            long bytes = (long) current.getWidth() * current.getHeight() * 4L;
            boolean tooBig = Math.max(current.getWidth(), current.getHeight())
                    > maxDimension || (maxBytes > 0 && bytes > maxBytes);
            if (!tooBig) return current;
            double ratio = Math.min(
                    (double) maxDimension
                            / Math.max(current.getWidth(), current.getHeight()),
                    maxBytes > 0 ? Math.sqrt((double) maxBytes / bytes) : 1.0);
            if (attempt > 0) ratio = Math.min(ratio, 0.5);
            int newW = Math.max(1, (int) Math.floor(current.getWidth() * ratio));
            int newH = Math.max(1, (int) Math.floor(current.getHeight() * ratio));
            try {
                Bitmap scaled = Bitmap.createScaledBitmap(current, newW, newH, true);
                if (scaled != current) current.recycle();
                current = scaled;
            } catch (OutOfMemoryError oom) {
                // Réessayer plus petit au tour suivant.
                try {
                    Bitmap scaled = Bitmap.createScaledBitmap(current,
                            Math.max(1, current.getWidth() / 2),
                            Math.max(1, current.getHeight() / 2), true);
                    if (scaled != current) current.recycle();
                    current = scaled;
                } catch (OutOfMemoryError oom2) {
                    return current;
                }
            }
        }
        return current;
    }

    /**
     * Décode échantillonné : cover=true = plein écran (tenir dans l'écran,
     * plafond mémoire dur), cover=false = tenir dans la boîte cible.
     * OOM : nouvel essai à résolution moitié, jamais de crash.
     */
    public static Bitmap decodeSampled(Context context, String uriString,
                                       int targetW, int targetH, boolean cover) {
        return decodeSampled(context, uriString, targetW, targetH, cover,
                cover ? PerfLogic.SHARP_MAX_BYTES : 0);
    }

    /** Décodage échantillonné avec plafond d'octets explicite (0 = aucun,
     *  réservé au rendu final éditeur qui a son propre repli). */
    public static Bitmap decodeSampled(Context context, String uriString,
                                       int targetW, int targetH, boolean cover,
                                       long maxBytes) {
        if (context == null || uriString == null) return null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = MediaStreams.open(context, uriString)) {
                if (in == null) return null;
                BitmapFactory.decodeStream(in, null, bounds);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
            int sample = cover
                    ? PerfLogic.sharpSampleSize(bounds.outWidth, bounds.outHeight,
                            targetW, targetH,
                            maxBytes > 0 ? maxBytes : PerfLogic.SHARP_MAX_BYTES)
                    : PerfLogic.sampleSizeForCap(bounds.outWidth,
                            bounds.outHeight,
                            EditLogic.sampleSizeToFit(bounds.outWidth,
                                    bounds.outHeight, Math.max(targetW, targetH)),
                            maxBytes, cover ? PerfLogic.MAX_BITMAP_DIMENSION : 8192);
            for (int attempt = 0; attempt < 4; attempt++) {
                try {
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inSampleSize = sample;
                    Bitmap bitmap;
                    try (InputStream in = MediaStreams.open(context, uriString)) {
                        if (in == null) return null;
                        bitmap = BitmapFactory.decodeStream(in, null, opts);
                    }
                    if (bitmap == null) {
                        // Format non décodable (HEIC/RAW/corrompu selon
                        // l'appareil) : miniature plateforme en repli,
                        // jamais un écran noir ni un crash.
                        return platformThumbnail(context, uriString,
                                targetW, targetH, maxBytes);
                    }
                    return applyExifOrientation(context, uriString, bitmap);
                } catch (OutOfMemoryError oom) {
                    sample = PerfLogic.retrySampleSize(sample, 1);
                }
            }
            return null;
        } catch (Exception | OutOfMemoryError e) {
            return platformThumbnail(context, uriString, targetW, targetH,
                    maxBytes);
        }
    }

    /** Miniature plateforme bornée, repli des formats non décodables. */
    private static Bitmap platformThumbnail(Context context, String uriString,
                                            int targetW, int targetH,
                                            long maxBytes) {
        try {
            if (Build.VERSION.SDK_INT < 29
                    || MediaStreams.isVaultUri(uriString)) return null;
            Bitmap thumb = context.getContentResolver().loadThumbnail(
                    Uri.parse(uriString),
                    new Size(Math.max(1, targetW), Math.max(1, targetH)), null);
            return capBitmap(thumb, PerfLogic.MAX_BITMAP_DIMENSION,
                    maxBytes > 0 ? maxBytes : PerfLogic.SHARP_MAX_BYTES);
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }

    /** Applique la rotation/retournement EXIF au bitmap décodé. */
    public static Bitmap applyExifOrientation(Context context, String uriString,
                                              Bitmap bitmap) {
        try (InputStream in = MediaStreams.open(context, uriString)) {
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

    /** Avant la visionneuse : rendre de la mémoire à la photo affichée
     *  sans jeter tout le cache de grille (disque conservé). */
    public void trimForViewer() {
        try {
            cache.trimToSize(cache.maxSize() / 2);
        } catch (Exception ignored) {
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
