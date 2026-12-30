package fr.dartist.supergallery;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.FaceDetector;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Analyse locale des photos, 100 % sur l'appareil, aucun envoi réseau.
 * Méthodes réelles et libellées honnêtement :
 * - Personnes et visages : détection de visages Android (FaceDetector) ;
 * - Portraits et selfies : visage occupant une grande part de l'image ;
 * - Captures d'écran : album/dossier/nom de capture ;
 * - Documents : heuristique (fond clair, faible saturation, beaucoup
 *   de contours — typique d'une page photographiée) ;
 * - Vidéos : type de média.
 * Nature/animaux/nourriture ne sont PAS affichés : sans modèle externe,
 * aucune méthode locale fiable ne les distingue, on n'invente rien.
 * Index incrémental persistant : seuls les nouveaux médias sont analysés.
 */
public final class AiIndex {

    public static final int CAT_FACES = 1;
    public static final int CAT_PORTRAITS = 2;
    public static final int CAT_SCREENSHOTS = 4;
    public static final int CAT_DOCUMENTS = 8;
    public static final int CAT_VIDEOS = 16;

    public static final int[] CATEGORIES = {
            CAT_FACES, CAT_PORTRAITS, CAT_SCREENSHOTS, CAT_DOCUMENTS, CAT_VIDEOS
    };

    public static String categoryLabel(int category) {
        switch (category) {
            case CAT_FACES: return "Personnes et visages";
            case CAT_PORTRAITS: return "Portraits et selfies";
            case CAT_SCREENSHOTS: return "Captures d'écran";
            case CAT_DOCUMENTS: return "Documents";
            case CAT_VIDEOS: return "Vidéos";
            default: return "";
        }
    }

    /** Mots-clés de recherche associés à chaque catégorie. */
    public static boolean matchesKeyword(int categories, String normalizedQuery) {
        if (normalizedQuery.isEmpty()) return false;
        if ((categories & CAT_FACES) != 0
                && (normalizedQuery.contains("personne")
                || normalizedQuery.contains("visage")
                || normalizedQuery.contains("people"))) return true;
        if ((categories & CAT_PORTRAITS) != 0
                && (normalizedQuery.contains("selfie")
                || normalizedQuery.contains("portrait"))) return true;
        if ((categories & CAT_SCREENSHOTS) != 0
                && (normalizedQuery.contains("capture")
                || normalizedQuery.contains("screenshot"))) return true;
        if ((categories & CAT_DOCUMENTS) != 0
                && normalizedQuery.contains("document")) return true;
        if ((categories & CAT_VIDEOS) != 0
                && normalizedQuery.contains("video")) return true;
        return false;
    }

    private final File indexFile;
    private final Map<String, Integer> categoriesByUri = new HashMap<>();
    private final Map<String, String> signatureByUri = new HashMap<>();
    private boolean loaded = false;

    public AiIndex(Context context) {
        indexFile = new File(context.getFilesDir(), "ai-index.tsv");
    }

    public synchronized void load() {
        if (loaded) return;
        if (!indexFile.exists()) {
            loaded = true;
            return;
        }
        try (BufferedReader reader = new BufferedReader(new FileReader(indexFile))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String[] parts = line.split("\t", -1);
                if (parts.length < 3) continue;
                try {
                    categoriesByUri.put(parts[0], Integer.parseInt(parts[2]));
                    signatureByUri.put(parts[0], parts[1]);
                } catch (NumberFormatException ignored) {
                }
            }
            loaded = true;
        } catch (Exception ignored) {
            // Lecture ratée : ne pas marquer chargé, sinon le save()
            // suivant écraserait l'index avec une map partielle.
            categoriesByUri.clear();
            signatureByUri.clear();
        }
    }

    private static String signature(MediaItem item) {
        return item.sizeBytes + "|" + item.dateMillis + "|" + item.name
                + "|" + item.bucketId;
    }

    public synchronized boolean isIndexed(MediaItem item) {
        load();
        return signature(item).equals(signatureByUri.get(item.uri));
    }

    public synchronized int categoriesOf(MediaItem item) {
        load();
        if (!signature(item).equals(signatureByUri.get(item.uri))) return 0;
        Integer value = categoriesByUri.get(item.uri);
        return value == null ? 0 : value;
    }

    public synchronized int indexedCount() {
        load();
        return categoriesByUri.size();
    }

    public synchronized void put(MediaItem item, int categories) {
        load();
        categoriesByUri.put(item.uri, categories);
        signatureByUri.put(item.uri, signature(item));
    }

    /** Retire les médias disparus de l'index. */
    public synchronized void purge(java.util.Set<String> aliveUris) {
        load();
        categoriesByUri.keySet().retainAll(aliveUris);
        signatureByUri.keySet().retainAll(aliveUris);
    }

    public synchronized void save() {
        load();
        if (!loaded) return;
        File tmp = new File(indexFile.getParentFile(), indexFile.getName() + ".tmp");
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(tmp))) {
            for (Map.Entry<String, Integer> entry : categoriesByUri.entrySet()) {
                writer.write(entry.getKey());
                writer.write('\t');
                writer.write(signatureByUri.getOrDefault(entry.getKey(), ""));
                writer.write('\t');
                writer.write(String.valueOf(entry.getValue()));
                writer.newLine();
            }
            writer.flush();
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

    public synchronized void clear() {
        loaded = true;
        categoriesByUri.clear();
        signatureByUri.clear();
        //noinspection ResultOfMethodCallIgnored
        indexFile.delete();
    }

    public List<MediaItem> itemsOfCategory(List<MediaItem> items, int category) {
        List<MediaItem> out = new ArrayList<>();
        for (MediaItem item : items) {
            if ((categoriesOf(item) & category) != 0) out.add(item);
        }
        return out;
    }

    /**
     * Analyse un média. Pour les photos, décode une petite version
     * (320 px) : détection de visages + statistiques document.
     * À appeler en arrière-plan uniquement.
     */
    public int analyze(Context context, MediaItem item) {
        int categories = 0;
        if (item.isVideo) categories |= CAT_VIDEOS;
        if (isScreenshot(item)) categories |= CAT_SCREENSHOTS;
        if (!item.isVideo) {
            Bitmap small = ThumbLoader.decodeSampled(context, item.uri, 320, 320, false,
                    PerfLogic.NEIGHBOR_MAX_BYTES);
            if (small != null) {
                float faceRatio = largestFaceRatio(small);
                if (faceRatio > 0f) {
                    categories |= CAT_FACES;
                    if (faceRatio > 0.16f) categories |= CAT_PORTRAITS;
                }
                if ((categories & CAT_SCREENSHOTS) == 0 && looksLikeDocument(small)) {
                    categories |= CAT_DOCUMENTS;
                }
                small.recycle();
            }
        }
        return categories;
    }

    static boolean isScreenshot(MediaItem item) {
        String haystack = MediaLogic.normalize(
                item.bucketName + " " + item.name + " "
                        + (item.relativePath == null ? "" : item.relativePath));
        return haystack.contains("screenshot")
                || haystack.contains("captures")
                || haystack.contains("capture d")
                || item.name.startsWith("Screenshot");
    }

    /** Part de la largeur occupée par le plus grand visage, 0 si aucun. */
    private float largestFaceRatio(Bitmap bitmap) {
        try {
            int width = bitmap.getWidth() % 2 == 0
                    ? bitmap.getWidth() : bitmap.getWidth() - 1;
            if (width < 40 || bitmap.getHeight() < 40) return 0f;
            Bitmap cropped = Bitmap.createBitmap(bitmap, 0, 0, width,
                    bitmap.getHeight());
            Bitmap rgb565 = cropped.copy(Bitmap.Config.RGB_565, false);
            if (cropped != bitmap) cropped.recycle();
            FaceDetector detector = new FaceDetector(width, rgb565.getHeight(), 8);
            FaceDetector.Face[] faces = new FaceDetector.Face[8];
            int found = detector.findFaces(rgb565, faces);
            float best = 0f;
            for (int i = 0; i < found; i++) {
                if (faces[i] != null && faces[i].confidence() > 0.35f) {
                    best = Math.max(best, faces[i].eyesDistance() * 2.2f / width);
                }
            }
            rgb565.recycle();
            return best;
        } catch (Exception | OutOfMemoryError e) {
            return 0f;
        }
    }

    /**
     * Heuristique document : beaucoup de pixels clairs peu saturés et
     * beaucoup de transitions (texte). Volontairement prudente.
     */
    static boolean looksLikeDocument(Bitmap bitmap) {
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        if (w < 40 || h < 40) return false;
        int stepX = Math.max(1, w / 80);
        int stepY = Math.max(1, h / 80);
        int total = 0;
        int lightLowSat = 0;
        int edges = 0;
        int previousLum = -1;
        for (int y = 0; y < h; y += stepY) {
            previousLum = -1;
            for (int x = 0; x < w; x += stepX) {
                int pixel = bitmap.getPixel(x, y);
                int r = Color.red(pixel);
                int g = Color.green(pixel);
                int b = Color.blue(pixel);
                int max = Math.max(r, Math.max(g, b));
                int min = Math.min(r, Math.min(g, b));
                int lum = (r + g + b) / 3;
                total++;
                if (lum > 175 && max - min < 42) lightLowSat++;
                if (previousLum >= 0 && Math.abs(lum - previousLum) > 60) edges++;
                previousLum = lum;
            }
        }
        if (total == 0) return false;
        float lightRatio = lightLowSat / (float) total;
        float edgeRatio = edges / (float) total;
        return lightRatio > 0.42f && edgeRatio > 0.05f;
    }
}
