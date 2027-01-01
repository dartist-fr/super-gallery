package fr.dartist.supergallery;

import android.content.Context;
import android.graphics.Bitmap;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Nettoyage intelligent 0.5.0 : empreintes perceptuelles et netteté
 * calculées sur miniatures, cache incrémental persistant. Tout reste
 * sur l'appareil. Scan explicite uniquement, en arrière-plan.
 */
public final class SmartCleanIndex {
    private final File indexFile;
    private final Map<String, SmartCleanLogic.CacheEntry> byUri = new HashMap<>();
    private boolean loaded = false;

    public SmartCleanIndex(Context context) {
        indexFile = new File(context.getFilesDir(), "smart-clean-index.tsv");
    }

    public synchronized void load() {
        if (loaded) return;
        if (!indexFile.exists()) { loaded = true; return; }
        try (BufferedReader r = new BufferedReader(new FileReader(indexFile))) {
            String line;
            while ((line = r.readLine()) != null) {
                SmartCleanLogic.CacheEntry e = SmartCleanLogic.parseCacheLine(line);
                if (e != null) byUri.put(e.uri, e);
            }
            loaded = true;
        } catch (Exception ignored) {
            byUri.clear();
        }
    }

    private boolean valid(SmartCleanLogic.CacheEntry e, MediaItem item) {
        return e != null && e.sizeBytes == item.sizeBytes
                && e.dateMillis == item.dateMillis;
    }

    public synchronized SmartCleanLogic.Candidate cached(MediaItem item, boolean favorite) {
        load();
        SmartCleanLogic.CacheEntry e = byUri.get(item.uri);
        if (!valid(e, item) || e.isFailure()) return null;
        SmartCleanLogic.Candidate c = e.candidate;
        return new SmartCleanLogic.Candidate(c.uri, c.sizeBytes, c.width,
                c.height, item.dateMillis, c.dHash, c.pHash, c.sharpness,
                c.verdict, favorite);
    }

    public synchronized boolean isKnown(MediaItem item) {
        load();
        return valid(byUri.get(item.uri), item);
    }

    public synchronized void put(SmartCleanLogic.Candidate c) {
        load();
        SmartCleanLogic.CacheEntry e = SmartCleanLogic.parseCacheLine(
                SmartCleanLogic.encodeCacheLine(c));
        if (e != null) byUri.put(c.uri, e);
    }

    public synchronized void putFailure(MediaItem item) {
        load();
        SmartCleanLogic.CacheEntry e = SmartCleanLogic.parseCacheLine(
                SmartCleanLogic.encodeCacheFailure(item.uri, item.sizeBytes,
                        item.dateMillis, 1));
        if (e != null) byUri.put(item.uri, e);
    }

    public synchronized void purge(Set<String> alive) {
        load();
        byUri.keySet().retainAll(alive);
    }

    public synchronized void save() {
        load();
        if (!loaded) return;
        File tmp = new File(indexFile.getParentFile(), indexFile.getName() + ".tmp");
        try (BufferedWriter w = new BufferedWriter(new FileWriter(tmp))) {
            for (SmartCleanLogic.CacheEntry e : byUri.values()) {
                w.write(e.isFailure()
                        ? SmartCleanLogic.encodeCacheFailure(e.uri,
                                e.sizeBytes, e.dateMillis, e.failureCode)
                        : SmartCleanLogic.encodeCacheLine(e.candidate,
                                e.dateMillis));
                w.newLine();
            }
            w.flush();
        } catch (Exception ignored) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return;
        }
        if (!tmp.renameTo(indexFile)) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        }
    }

    /** Analyse une photo (arrière-plan). Null si indécodable. */
    public SmartCleanLogic.Candidate analyze(Context context, MediaItem item,
                                             boolean favorite) {
        Bitmap small = ThumbLoader.decodeSampled(context, item.uri, 320, 320,
                false, PerfLogic.NEIGHBOR_MAX_BYTES);
        if (small == null) return null;
        try {
            int w = small.getWidth(), h = small.getHeight();
            int[] px = new int[w * h];
            small.getPixels(px, 0, w, 0, 0, w, h);
            int[] gray = SmartCleanLogic.grayFromArgb(px);
            SmartCleanLogic.ImageStats stats =
                    SmartCleanLogic.analyzeGray(gray, w, h);
            int width = item.width > 0 ? item.width : w;
            int height = item.height > 0 ? item.height : h;
            return new SmartCleanLogic.Candidate(item.uri, item.sizeBytes,
                    width, height, item.dateMillis,
                    SmartCleanLogic.dHash(gray, w, h),
                    SmartCleanLogic.pHash(gray, w, h),
                    stats.laplacianVariance, stats.verdict(), favorite);
        } catch (Exception | OutOfMemoryError e) {
            return null;
        } finally {
            small.recycle();
        }
    }

    public static List<MediaItem> mapUris(List<MediaItem> all,
                                          List<SmartCleanLogic.Candidate> cands) {
        Map<String, MediaItem> byUri = new HashMap<>();
        for (MediaItem m : all) byUri.put(m.uri, m);
        List<MediaItem> out = new ArrayList<>();
        for (SmartCleanLogic.Candidate c : cands) {
            MediaItem m = byUri.get(c.uri);
            if (m != null) out.add(m);
        }
        return out;
    }
}
