package fr.dartist.supergallery;

/**
 * Règles de chargement paresseux (0.3.1), logique pure testable sur JVM.
 * Principe demandé : ne charger que ce qui est visible, au fur et à
 * mesure du défilement — jamais toute la bibliothèque d'un coup.
 */
public final class PerfLogic {

    /** Médias par page MediaStore : ~80 rangées de 3, affichage immédiat,
     *  une seule page d'avance préchargée à l'approche du bas. */
    public static final int PAGE_SIZE = 240;

    /** Demi-fenêtre de la bande de miniatures de la visionneuse :
     *  au plus 81 vues créées, quel que soit le total (11 000+). */
    public static final int FILMSTRIP_RADIUS = 40;

    private PerfLogic() {
    }

    /** Faut-il charger la page suivante ? (approche du bas, pas déjà en cours) */
    public static boolean shouldLoadNextPage(int lastVisibleRow, int totalRows,
                                             boolean loading, boolean hasMore) {
        return hasMore && !loading && totalRows > 0
                && lastVisibleRow >= totalRows - 12;
    }

    /** Bornes [début, fin) de la fenêtre de miniatures autour de l'index. */
    public static int[] filmstripWindow(int index, int total) {
        if (total <= 0) return new int[]{0, 0};
        int clamped = Math.max(0, Math.min(index, total - 1));
        int start = Math.max(0, clamped - FILMSTRIP_RADIUS);
        int end = Math.min(total, clamped + FILMSTRIP_RADIUS + 1);
        return new int[]{start, end};
    }

    /** La fenêtre actuelle couvre-t-elle encore l'index avec marge ? */
    public static boolean filmstripCovers(int start, int end, int index, int total) {
        if (index < start || index >= end) return false;
        boolean leftOk = start == 0 || index - start >= 8;
        boolean rightOk = end >= total || end - 1 - index >= 8;
        return leftOk && rightOk;
    }

    /**
     * Échantillonnage d'une image plein écran : tenir dans l'écran sans
     * jamais décoder la pleine résolution. 3000x4000 sur écran 1080x2400
     * -> échantillon 2 -> 1500x2000 (12 Mo) au lieu de 48 Mo.
     */
    public static int sharpSampleSize(int srcW, int srcH, int targetW, int targetH) {
        if (srcW <= 0 || srcH <= 0 || targetW <= 0 || targetH <= 0) return 1;
        int maxPx = Math.max(targetW, targetH);
        int sample = 1;
        while (srcW / (sample * 2) >= maxPx / 2
                && srcH / (sample * 2) >= maxPx / 2
                && (srcW / (sample * 2) > targetW || srcH / (sample * 2) > targetH)) {
            sample *= 2;
        }
        // Plafond mémoire dur en octets : panoramas et captures longues
        // compris, jamais plus de ~16 Mo décodés plein écran.
        while (decodedBytes(srcW, srcH, sample) > 16_000_000L) {
            sample *= 2;
        }
        return sample;
    }

    /** Octets d'un bitmap ARGB_8888 décodé avec cet échantillonnage. */
    public static long decodedBytes(int srcW, int srcH, int sample) {
        if (srcW <= 0 || srcH <= 0 || sample <= 0) return 0;
        return (long) (srcW / sample) * (srcH / sample) * 4L;
    }
}
