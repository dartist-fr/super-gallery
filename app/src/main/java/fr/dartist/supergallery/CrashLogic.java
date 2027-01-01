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
     * Entrée pour une interruption sans exception Java (0.6.1) : crash
     * natif ML Kit, processus tué, service détourage mort. Le handler
     * Java ne voit jamais ces morts-là (SIGSEGV natif = pas
     * d'exception), donc l'application les constate après coup et les
     * écrit elle-même : date, écran, type, détail borné et nettoyé.
     * Jamais de nom de photo ni d'URI.
     */
    public static String interruptionEntry(String stamp, String version,
                                           String screen, String type,
                                           String detail) {
        StringBuilder entry = new StringBuilder();
        entry.append("Pixelle — interruption du ")
                .append(stamp == null ? "date inconnue" : stamp).append("\n");
        entry.append("Version : ")
                .append(version == null ? "inconnue" : version).append("\n");
        entry.append("Écran : ")
                .append(screen == null ? "inconnu" : screen).append("\n");
        entry.append("Type : ")
                .append(type == null ? "interruption" : type).append("\n");
        if (detail != null && !detail.trim().isEmpty()) {
            entry.append(sanitize(detail.trim())).append("\n");
        }
        return entry.toString();
    }

    /** Retire URI et chemins d'un texte destiné au journal. */
    public static String sanitize(String text) {
        if (text == null) return "";
        return text
                .replaceAll("content://[^\\s\")]+", "content://…")
                .replaceAll("file://[^\\s\")]+", "file://…")
                .replaceAll("/storage/[^\\s\")]+", "/storage/…")
                .replaceAll("/data/[^\\s\")]+", "/data/…");
    }

    /**
     * Marqueur « détourage en cours » (0.6.1) : écrit avant l'appel
     * ML Kit, effacé à la fin propre. S'il est encore là au démarrage
     * suivant du processus principal, le détourage précédent a été
     * interrompu sans exception Java (crash natif ou processus tué).
     * Format : horodatage;largeur;hauteur, sans nom ni URI.
     */
    public static String stickerMarker(long startedAtMillis, int width,
                                       int height) {
        return startedAtMillis + ";" + Math.max(0, width)
                + ";" + Math.max(0, height);
    }

    /** Dimensions du marqueur, ou null si illisible. */
    public static int[] parseStickerMarker(String marker) {
        if (marker == null) return null;
        String[] parts = marker.trim().split(";");
        if (parts.length != 3) return null;
        try {
            long started = Long.parseLong(parts[0]);
            int width = Integer.parseInt(parts[1]);
            int height = Integer.parseInt(parts[2]);
            if (started <= 0 || width < 0 || height < 0) return null;
            return new int[]{width, height};
        } catch (NumberFormatException e) {
            return null;
        }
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
