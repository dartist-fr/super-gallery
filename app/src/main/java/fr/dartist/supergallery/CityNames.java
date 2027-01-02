package fr.dartist.supergallery;

import android.content.Context;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * Noms de villes hors ligne (0.7.6) : base GeoNames cities5000
 * embarquée en asset compact gzip (nom, latitude, longitude, pays,
 * triée par latitude), chargée paresseusement une seule fois.
 * Aucun réseau, aucun Geocoder : le plus proche voisin haversine
 * est calculé sur l'appareil. Données GeoNames, licence CC BY 4.0
 * (attribution dans Réglages > À propos et libs/README.md).
 */
public final class CityNames {
    private static final String ASSET = "cities5000.tsv.gz";
    private static volatile List<MemoriesLogic.City> cities;
    private static volatile boolean loading;
    private static final Map<String, MemoriesLogic.City> CACHE =
            new HashMap<>();

    private CityNames() {
    }

    /**
     * Base déjà chargée en mémoire : les appelants qui ne doivent
     * jamais attendre (pilule de salutation 0.7.9) vérifient avant
     * nearest(), qui chargerait l'asset en synchrone sinon.
     */
    public static boolean isReady() {
        List<MemoriesLogic.City> ready = cities;
        return ready != null && !ready.isEmpty();
    }

    /** Préchargement en arrière-plan (lieux activés, infos photo). */
    public static void preload(final Context context) {
        if (cities != null || loading || context == null) return;
        loading = true;
        final Context app = context.getApplicationContext();
        new Thread(() -> {
            load(app);
            loading = false;
        }, "pixelle-cities").start();
    }

    private static List<MemoriesLogic.City> load(Context context) {
        List<MemoriesLogic.City> ready = cities;
        if (ready != null) return ready;
        synchronized (CityNames.class) {
            if (cities != null) return cities;
            List<MemoriesLogic.City> out = new ArrayList<>(71000);
            try (InputStream raw = context.getAssets().open(ASSET);
                 BufferedReader reader = new BufferedReader(
                         new InputStreamReader(new GZIPInputStream(raw),
                                 StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    MemoriesLogic.City city =
                            MemoriesLogic.parseCityLine(line);
                    if (city != null) out.add(city);
                }
            } catch (Exception ignored) {
                // Asset illisible : repli coordonnées, jamais de crash.
                out.clear();
            }
            cities = out;
            return out;
        }
    }

    /** Ville GeoNames la plus proche, ou null si base indisponible. */
    public static MemoriesLogic.City nearest(Context context,
                                             double latitude,
                                             double longitude) {
        if (context == null
                || !MemoriesLogic.isValidCoordinate(latitude, longitude)) {
            return null;
        }
        String key = MemoriesLogic.roundedKey(latitude, longitude, 3);
        synchronized (CACHE) {
            MemoriesLogic.City cached = CACHE.get(key);
            if (cached != null) return cached;
        }
        MemoriesLogic.City city = MemoriesLogic.nearestCity(
                load(context), latitude, longitude);
        if (city != null) {
            synchronized (CACHE) {
                if (CACHE.size() > 512) CACHE.clear();
                CACHE.put(key, city);
            }
        }
        return city;
    }

    /** Nom personnalisé prioritaire, sinon ville, sinon coordonnées. */
    public static String label(Context context, String customName,
                               double latitude, double longitude) {
        if (customName != null && !customName.trim().isEmpty()) {
            return customName.trim();
        }
        return MemoriesLogic.placeLabel(null,
                nearest(context, latitude, longitude),
                latitude, longitude);
    }
}
