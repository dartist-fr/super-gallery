package fr.dartist.supergallery;

/**
 * Logique pure de la vidéo dans la carte swipe-and-clean (0.5.2) :
 * instant du poster et reconnaissance du tap pause/lecture.
 * Testée sur JVM (voir tests/).
 */
public final class SwipeVideoLogic {

    private SwipeVideoLogic() {
    }

    /**
     * Instant (microsecondes) où prendre le poster d'une vidéo :
     * jamais la première image (souvent noire), environ 1 s ou 10 %
     * de la durée, borné pour les très courtes vidéos.
     */
    public static long posterTimeUs(long durationMs) {
        if (durationMs <= 0) return 1_000_000L;
        long tenth = durationMs * 100L; // 10 % en microsecondes
        long at = Math.min(1_000_000L, Math.max(100_000L, tenth));
        long max = Math.max(0L, durationMs * 1000L - 100_000L);
        return Math.min(at, max);
    }

    /**
     * Vrai si le geste est un tap (pause/lecture) plutôt qu'un swipe :
     * déplacement sous le seuil dans les deux axes et geste bref.
     * Les seuils de décision swipe (100 dp / lancer) restent très
     * au-dessus, donc aucun conflit avec garder/supprimer/favori.
     */
    public static boolean isTap(float dx, float dy, long durationMs,
                                float slopPx) {
        return Math.abs(dx) <= slopPx && Math.abs(dy) <= slopPx
                && durationMs >= 0 && durationMs <= 400L;
    }
}
