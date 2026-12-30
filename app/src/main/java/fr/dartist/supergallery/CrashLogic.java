package fr.dartist.supergallery;

import java.util.ArrayList;
import java.util.List;

/**
 * Règles pures du journal de crash (0.4.2), testables sur JVM :
 * garder les 3 derniers crashs, borner la taille, ne jamais y mettre
 * de nom de fichier ni d'URI (type, dimensions et taille seulement).
 */
public final class CrashLogic {

    public static final int MAX_ENTRIES = 3;
    public static final int MAX_ENTRY_CHARS = 20_000;
    public static final String SEPARATOR = "\n===== CRASH SUIVANT =====\n";

    private CrashLogic() {
    }

    /** Tronque une entrée trop longue en le disant, jamais en silence. */
    public static String boundEntry(String entry) {
        if (entry == null) return "";
        if (entry.length() <= MAX_ENTRY_CHARS) return entry;
        return entry.substring(0, MAX_ENTRY_CHARS)
                + "\n[... journal tronqué ...]\n";
    }

    /** Découpe le journal stocké en entrées (anciennes -> récentes). */
    public static List<String> splitEntries(String stored) {
        List<String> entries = new ArrayList<>();
        if (stored == null || stored.trim().isEmpty()) return entries;
        for (String part : stored.split(java.util.regex.Pattern.quote(SEPARATOR))) {
            if (!part.trim().isEmpty()) entries.add(part);
        }
        return entries;
    }

    /** Ajoute une entrée et ne garde que les MAX_ENTRIES dernières. */
    public static String appendEntry(String stored, String newEntry) {
        List<String> entries = splitEntries(stored);
        entries.add(boundEntry(newEntry));
        while (entries.size() > MAX_ENTRIES) entries.remove(0);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < entries.size(); i++) {
            if (i > 0) out.append(SEPARATOR);
            out.append(entries.get(i));
        }
        return out.toString();
    }

    /**
     * Ligne de contexte sans donnée personnelle : écran, type de média,
     * dimensions et taille. Jamais de nom, d'URI ni de chemin.
     */
    public static String contextLine(String screen, boolean video,
                                     int width, int height, long sizeBytes,
                                     String mimeType) {
        StringBuilder line = new StringBuilder();
        line.append("Écran : ").append(screen == null ? "inconnu" : screen);
        line.append(" ; média : ").append(video ? "vidéo" : "photo");
        if (width > 0 && height > 0) {
            line.append(" ").append(width).append("x").append(height);
        }
        if (sizeBytes > 0) line.append(" ; ").append(sizeBytes).append(" octets");
        if (mimeType != null && !mimeType.isEmpty()) {
            line.append(" ; ").append(mimeType);
        }
        return line.toString();
    }
}
