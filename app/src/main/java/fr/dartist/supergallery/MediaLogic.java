package fr.dartist.supergallery;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Tri et recherche dans la galerie. Logique pure, testée dans tests/. */
public final class MediaLogic {

    public static final int SORT_DATE = 0;
    public static final int SORT_NAME = 1;
    public static final int SORT_SIZE = 2;

    private static final String[] MONTHS_FR = {
            "janvier", "fevrier", "mars", "avril", "mai", "juin",
            "juillet", "aout", "septembre", "octobre", "novembre", "decembre"
    };

    private static final Pattern MARKS = Pattern.compile("\\p{M}");

    private MediaLogic() {
    }

    /** Minuscules sans accents, pour une recherche tolérante. */
    public static String normalize(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s.toLowerCase(Locale.FRENCH), Normalizer.Form.NFD);
        return MARKS.matcher(n).replaceAll("");
    }

    /**
     * Recherche par nom de fichier, nom d'album ou mois
     * (ex. "plage", "camera", "juin", "06/2026", "2026").
     */
    public static boolean matches(MediaItem item, String query) {
        String q = normalize(query == null ? "" : query.trim());
        if (q.isEmpty()) return true;
        if (normalize(item.name).contains(q)) return true;
        if (normalize(item.bucketName).contains(q)) return true;
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(item.dateMillis);
        int month = cal.get(Calendar.MONTH);
        int year = cal.get(Calendar.YEAR);
        if (MONTHS_FR[month].contains(q)) return true;
        String mmYyyy = String.format(Locale.FRENCH, "%02d/%d", month + 1, year);
        if (mmYyyy.contains(q)) return true;
        if (String.valueOf(year).equals(q)) return true;
        // "juin 2026"
        if ((MONTHS_FR[month] + " " + year).contains(q)) return true;
        return false;
    }

    public static List<MediaItem> filter(List<MediaItem> items, String query) {
        // Requête normalisée une seule fois, Calendar réutilisé : la
        // recherche sur 11 000 médias ne renormalise pas tout par item.
        String q = normalize(query == null ? "" : query.trim());
        List<MediaItem> out = new ArrayList<>();
        if (q.isEmpty()) {
            out.addAll(items);
            return out;
        }
        Calendar cal = Calendar.getInstance();
        for (MediaItem item : items) {
            if (normalize(item.name).contains(q)
                    || normalize(item.bucketName).contains(q)) {
                out.add(item);
                continue;
            }
            cal.setTimeInMillis(item.dateMillis);
            int month = cal.get(Calendar.MONTH);
            int year = cal.get(Calendar.YEAR);
            if (MONTHS_FR[month].contains(q)
                    || (MONTHS_FR[month] + " " + year).contains(q)
                    || String.valueOf(year).equals(q)
                    || String.format(Locale.FRENCH, "%02d/%d", month + 1, year)
                            .contains(q)) {
                out.add(item);
            }
        }
        return out;
    }

    public static void sort(List<MediaItem> items, int sortMode) {
        Comparator<MediaItem> cmp;
        switch (sortMode) {
            case SORT_NAME:
                // Clé normalisée précalculée une fois par item, pas à
                // chaque comparaison (tri par nom sur 11 000 médias).
                java.util.Map<MediaItem, String> keys =
                        new java.util.IdentityHashMap<>();
                for (MediaItem item : items) keys.put(item, normalize(item.name));
                cmp = (a, b) -> keys.get(a).compareTo(keys.get(b));
                break;
            case SORT_SIZE:
                cmp = (a, b) -> Long.compare(b.sizeBytes, a.sizeBytes);
                break;
            case SORT_DATE:
            default:
                cmp = (a, b) -> Long.compare(b.dateMillis, a.dateMillis);
                break;
        }
        Collections.sort(items, cmp);
    }

    /** Taille lisible en français : "1,4 Mo". */
    public static String formatSize(long bytes) {
        if (bytes <= 0) return "0 o";
        if (bytes < 1024) return bytes + " o";
        String[] units = {"ko", "Mo", "Go", "To"};
        double value = bytes;
        int unit = -1;
        while (value >= 1024 && unit < units.length - 1) {
            value /= 1024.0;
            unit++;
        }
        // Comme la référence : « 90 Go », « 209 ko », « 8,2 Mo ».
        if (Math.abs(value - Math.rint(value)) < 0.05) {
            return String.format(Locale.FRENCH, "%.0f %s", value, units[unit]);
        }
        return String.format(Locale.FRENCH, "%.1f %s", value, units[unit]);
    }

    /** Durée vidéo "1:23" ou "1:02:03". */
    public static String formatDuration(long ms) {
        long totalSec = Math.max(0, ms / 1000);
        long h = totalSec / 3600;
        long m = (totalSec % 3600) / 60;
        long s = totalSec % 60;
        if (h > 0) return String.format(Locale.FRENCH, "%d:%02d:%02d", h, m, s);
        return String.format(Locale.FRENCH, "%d:%02d", m, s);
    }

    /**
     * Nom d'album affichable (0.7.1) : bucket_display_name peut être
     * vide/null (dossier racine…) et donnait des albums sans nom.
     * Repli : dernier segment du chemin relatif, sinon « Sans nom ».
     */
    public static String albumDisplayName(String bucketName,
                                          String relativePath) {
        if (bucketName != null && !bucketName.trim().isEmpty()) {
            return bucketName.trim();
        }
        if (relativePath != null) {
            String path = relativePath.trim();
            while (path.endsWith("/")) {
                path = path.substring(0, path.length() - 1);
            }
            int slash = path.lastIndexOf('/');
            String last = slash >= 0 ? path.substring(slash + 1) : path;
            if (!last.trim().isEmpty()) return last.trim();
        }
        return "Sans nom";
    }
}
