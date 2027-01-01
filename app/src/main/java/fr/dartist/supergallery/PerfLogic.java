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

    /** Plafond dur d'une image nette affichée (courante) : 12 Mo.
     *  Une photo 12 MP échantillonnée x2 = 1500x2000 = 12 Mo ; au-delà
     *  on ne gagne rien de visible sur l'écran et on empile les
     *  risques OOM (rotation EXIF = copie transitoire). */
    public static final long SHARP_MAX_BYTES = 12_000_000L;

    /** Plafond d'une voisine de pager / d'un préchargement : ~4 Mo.
     *  La voisine glisse, elle n'a pas besoin de la pleine netteté ;
     *  une fois accrochée, elle est rechargée au plafond courante. */
    public static final long NEIGHBOR_MAX_BYTES = 4_000_000L;

    /** Dimension maximale d'un bitmap affiché (limite texture GPU) :
     *  panoramas et captures longues échantillonnés sous ce seuil. */
    public static final int MAX_BITMAP_DIMENSION = 4096;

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
        // Liste vide (dernier élément supprimé/restauré) : la fenêtre
        // [0,0) couvre le vide. Sans ce cas, updateFilmstripSelection
        // rappelait buildFilmstrip en boucle -> StackOverflowError,
        // retour écran d'accueil (retour terrain coffre 0.6.3).
        if (total <= 0) return true;
        if (index < start || index >= end) return false;
        boolean leftOk = start == 0 || index - start >= 8;
        boolean rightOk = end >= total || end - 1 - index >= 8;
        return leftOk && rightOk;
    }

    /**
     * Échantillonnage d'une image plein écran : tenir dans l'écran sans
     * jamais décoder la pleine résolution, plafond mémoire dur en
     * octets et dimension maximale (texture GPU) — panoramas et
     * captures longues compris.
     */
    public static int sharpSampleSize(int srcW, int srcH, int targetW, int targetH) {
        return sharpSampleSize(srcW, srcH, targetW, targetH, SHARP_MAX_BYTES);
    }

    /** Même règle avec plafond explicite (voisine, poster, aperçu). */
    public static int sharpSampleSize(int srcW, int srcH, int targetW,
                                      int targetH, long maxBytes) {
        if (srcW <= 0 || srcH <= 0 || targetW <= 0 || targetH <= 0) return 1;
        int maxPx = Math.max(targetW, targetH);
        int sample = 1;
        while (srcW / (sample * 2) >= maxPx / 2
                && srcH / (sample * 2) >= maxPx / 2
                && (srcW / (sample * 2) > targetW || srcH / (sample * 2) > targetH)) {
            sample *= 2;
        }
        return sampleSizeForCap(srcW, srcH, sample, maxBytes,
                MAX_BITMAP_DIMENSION);
    }

    /**
     * Augmente l'échantillonnage (puissances de 2) jusqu'à tenir dans
     * le plafond d'octets ET la dimension maximale. Borné : au pire
     * l'image devient minuscule, jamais une boucle infinie ni un
     * dépassement d'entier.
     */
    public static int sampleSizeForCap(int srcW, int srcH, int sample,
                                       long maxBytes, int maxDimension) {
        if (srcW <= 0 || srcH <= 0) return 1;
        int result = Math.max(1, sample);
        while (result < 65536
                && ((maxBytes > 0 && decodedBytes(srcW, srcH, result) > maxBytes)
                || (maxDimension > 0
                && Math.max(srcW / result, srcH / result) > maxDimension))) {
            result *= 2;
        }
        return result;
    }

    /** Échantillonnage du repli après OOM : moitié de résolution par essai. */
    public static int retrySampleSize(int sample, int attempt) {
        long result = Math.max(1, sample);
        for (int i = 0; i < Math.max(0, attempt); i++) result *= 2;
        return (int) Math.min(result, 65536);
    }

    /** Index borné dans [0, total), ou -1 si la liste est vide. */
    public static int clampIndex(int index, int total) {
        if (total <= 0) return -1;
        return Math.max(0, Math.min(index, total - 1));
    }

    /** Position vidéo bornée [0, durée] ; durée inconnue = 0. */
    public static int clampSeek(long positionMs, long durationMs) {
        if (durationMs <= 0 || positionMs <= 0) return 0;
        return (int) Math.min(Math.min(positionMs, durationMs),
                Integer.MAX_VALUE);
    }

    /** Octets d'un bitmap ARGB_8888 décodé avec cet échantillonnage. */
    public static long decodedBytes(int srcW, int srcH, int sample) {
        if (srcW <= 0 || srcH <= 0 || sample <= 0) return 0;
        return (long) ((srcW + sample - 1) / sample)
                * ((srcH + sample - 1) / sample) * 4L;
    }
}
