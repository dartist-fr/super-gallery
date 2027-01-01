package fr.dartist.supergallery;

import android.content.Context;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Albums par lieu 0.5.0 : coordonnées GPS déjà écrites dans les
 * photos (EXIF), lues localement après activation explicite et
 * permission ACCESS_MEDIA_LOCATION. Aucun envoi réseau, aucun
 * Geocoder (son backend peut passer par le réseau) : libellés en
 * coordonnées arrondies, renommables à la main.
 */
public final class GeoIndex {
    private final File indexFile;
    // uri -> "sig\tstatut\tlat\tlon" statut 1=gps 0=aucun
    private final Map<String, String> rows = new HashMap<>();
    private boolean loaded = false;

    public GeoIndex(Context context) {
        indexFile = new File(context.getFilesDir(), "geo-index.tsv");
    }

    public synchronized void load() {
        if (loaded) return;
        if (!indexFile.exists()) { loaded = true; return; }
        try (BufferedReader r = new BufferedReader(new FileReader(indexFile))) {
            String line;
            while ((line = r.readLine()) != null) {
                int tab = line.indexOf('\t');
                if (tab > 0) rows.put(line.substring(0, tab), line.substring(tab + 1));
            }
            loaded = true;
        } catch (Exception ignored) {
            rows.clear();
        }
    }

    private static String sig(MediaItem item) {
        return item.sizeBytes + "|" + item.dateMillis;
    }

    public synchronized boolean isKnown(MediaItem item) {
        load();
        String row = rows.get(item.uri);
        return row != null && row.startsWith(sig(item) + "\t");
    }

    public synchronized void put(MediaItem item, double lat, double lon, boolean has) {
        load();
        rows.put(item.uri, sig(item) + "\t" + (has ? "1" : "0") + "\t" + lat + "\t" + lon);
    }

    public synchronized void purge(Set<String> alive) {
        load();
        rows.keySet().retainAll(alive);
    }

    public synchronized void clear() {
        loaded = true;
        rows.clear();
        //noinspection ResultOfMethodCallIgnored
        indexFile.delete();
    }

    public synchronized void save() {
        load();
        if (!loaded) return;
        File tmp = new File(indexFile.getParentFile(), indexFile.getName() + ".tmp");
        try (BufferedWriter w = new BufferedWriter(new FileWriter(tmp))) {
            for (Map.Entry<String, String> e : rows.entrySet()) {
                w.write(e.getKey()); w.write('\t'); w.write(e.getValue()); w.newLine();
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

    public List<MemoriesLogic.LocatedMedia> located(List<MediaItem> items) {
        load();
        List<MemoriesLogic.LocatedMedia> out = new ArrayList<>();
        synchronized (this) {
            for (MediaItem item : items) {
                String row = rows.get(item.uri);
                if (row == null || !row.startsWith(sig(item) + "\t1\t")) continue;
                String[] p = row.split("\t", -1);
                if (p.length < 4) continue;
                try {
                    double lat = Double.parseDouble(p[2]);
                    double lon = Double.parseDouble(p[3]);
                    if (MemoriesLogic.isValidCoordinate(lat, lon)) {
                        out.add(new MemoriesLogic.LocatedMedia(item, lat, lon));
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return out;
    }

    /** Lit le GPS EXIF d'une photo (arrière-plan). Null si aucun. */
    public double[] readGps(Context context, MediaItem item) {
        try {
            Uri uri = Uri.parse(item.uri);
            if (Build.VERSION.SDK_INT >= 29) {
                try {
                    uri = MediaStore.setRequireOriginal(uri);
                } catch (Exception ignored) {
                }
            }
            try (InputStream in = context.getContentResolver().openInputStream(uri)) {
                if (in == null) return null;
                ExifInterface exif = new ExifInterface(in);
                float[] latLong = new float[2];
                if (!exif.getLatLong(latLong)) return null;
                if (!MemoriesLogic.isValidCoordinate(latLong[0], latLong[1])) return null;
                return new double[]{latLong[0], latLong[1]};
            }
        } catch (Exception e) {
            return null;
        }
    }
}
