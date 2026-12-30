package fr.dartist.supergallery;

/**
 * Règles du balayage animé de la visionneuse (0.4.1), logique pure
 * testable sur JVM : seuils de distance et de vélocité, résistance aux
 * extrémités, cible et durée d'accrochage.
 *
 * Conventions : {@code dx} est le déplacement du doigt en pixels,
 * négatif vers la gauche (média suivant, direction +1), positif vers
 * la droite (média précédent, direction -1). La vélocité est en
 * pixels par seconde, même convention de signe.
 */
public final class PagerLogic {

    /** Fraction de la largeur à dépasser pour changer de média. */
    public static final float DISTANCE_FRACTION = 0.25f;
    /** Vélocité (px/s) d'un lancer rapide qui change de média. */
    public static final float FLING_VELOCITY = 900f;
    /** Déplacement minimal (px) pour qu'un lancer compte. */
    public static final float FLING_MIN_OFFSET = 24f;
    /** Résistance aux extrémités : le doigt avance, la photo moins. */
    public static final float EDGE_RESISTANCE = 0.35f;
    /** Plafond du déplacement résisté, en fraction de la largeur. */
    public static final float EDGE_MAX_FRACTION = 0.25f;

    private PagerLogic() {
    }

    /** Direction visée par un déplacement : +1 suivant, -1 précédent, 0 aucun. */
    public static int directionForOffset(float dx) {
        if (dx < 0) return 1;
        if (dx > 0) return -1;
        return 0;
    }

    /** Existe-t-il un média voisin dans cette direction ? */
    public static boolean hasNeighbor(int index, int total, int direction) {
        if (total <= 0 || direction == 0) return false;
        int neighbor = index + direction;
        return neighbor >= 0 && neighbor < total;
    }

    /**
     * Déplacement réellement appliqué à la photo : 1:1 avec le doigt
     * quand un voisin existe, résisté et plafonné aux extrémités
     * (première/dernière photo : élastique, pas de voisine fantôme).
     */
    public static float resistedOffset(float dx, int width, boolean hasNeighbor) {
        if (width <= 0) return 0f;
        float clamped = clamp(dx, -width, width);
        if (hasNeighbor) return clamped;
        float resisted = clamped * EDGE_RESISTANCE;
        float max = width * EDGE_MAX_FRACTION;
        return clamp(resisted, -max, max);
    }

    /**
     * Au relâchement, faut-il accrochage vers le voisin (true) ou
     * retour élastique à la photo courante (false) ? Distance
     * suffisante, ou lancer rapide dans le sens du déplacement. Un
     * lancer en sens inverse annule toujours, même après une longue
     * traîne : l'utilisateur « rejette » la page.
     */
    public static boolean shouldSettle(float dx, float velocityX,
                                       int width, boolean hasNeighbor) {
        if (!hasNeighbor || width <= 0 || dx == 0) return false;
        boolean sameSign = (velocityX < 0) == (dx < 0);
        if (!sameSign && Math.abs(velocityX) >= FLING_VELOCITY) return false;
        if (Math.abs(dx) >= width * DISTANCE_FRACTION) return true;
        return sameSign
                && Math.abs(velocityX) >= FLING_VELOCITY
                && Math.abs(dx) >= FLING_MIN_OFFSET;
    }

    /** Position finale de la photo courante après accrochage ou retour. */
    public static float settleTarget(float dx, int width, int gapPx,
                                     boolean settle) {
        if (!settle || width <= 0 || dx == 0) return 0f;
        return Math.signum(dx) * (width + Math.max(0, gapPx));
    }

    /** Position de la voisine pendant le geste (espace noir entre les deux). */
    public static float neighborOffset(float dx, int width, int gapPx,
                                       int direction) {
        if (direction == 0) return dx;
        return dx + direction * (width + Math.max(0, gapPx));
    }

    /**
     * Durée d'accrochage : proportionnelle à la distance restante,
     * bornée pour rester naturelle (~160 à 320 ms). Zéro si les
     * animations Android sont désactivées ou s'il n'y a rien à bouger.
     */
    public static long settleDuration(float from, float target, int width,
                                      boolean animationsEnabled) {
        if (!animationsEnabled || width <= 0) return 0L;
        float remaining = Math.abs(target - from);
        if (remaining < 1f) return 0L;
        long duration = Math.round(320f * remaining / width);
        return Math.max(160L, Math.min(320L, duration));
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
