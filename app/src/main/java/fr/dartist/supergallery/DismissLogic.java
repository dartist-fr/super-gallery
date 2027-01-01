package fr.dartist.supergallery;

/**
 * Règles du glisser vers le bas pour fermer la visionneuse (0.4.6),
 * logique pure testable sur JVM : axe dominant (verrouillage du
 * geste : horizontal = pager, vertical descendant = fermeture),
 * seuil et vélocité de fermeture, fond qui s'éclaircit, léger
 * rétrécissement, durée d'animation.
 *
 * Conventions : {@code dy} est le déplacement du doigt en pixels,
 * positif vers le bas ; la vélocité est en pixels par seconde, même
 * convention. Glisser vers le haut ne ferme jamais.
 */
public final class DismissLogic {

    public static final int AXIS_NONE = 0;
    public static final int AXIS_HORIZONTAL = 1;
    public static final int AXIS_VERTICAL = 2;

    /** Un axe doit dominer l'autre de ce facteur pour verrouiller. */
    public static final float AXIS_DOMINANCE = 1.2f;
    /** Vélocité (px/s) d'un lancer rapide vers le bas qui ferme. */
    public static final float FLING_VELOCITY = 900f;
    /** Déplacement minimal (px) pour qu'un lancer compte. */
    public static final float FLING_MIN_OFFSET = 24f;
    /** Rétrécissement maximal de la photo pendant le glisser. */
    public static final float MAX_SHRINK = 0.08f;
    /** Le fond noir garde au moins cette opacité pendant le geste. */
    public static final float MIN_BACKGROUND_ALPHA = 0.15f;

    private DismissLogic() {
    }

    /**
     * Axe dominant d'un déplacement total, une fois le seuil tactile
     * franchi. Vertical uniquement vers le bas : un glisser vers le
     * haut dominant ne verrouille aucun geste de fermeture (il peut
     * encore redevenir horizontal ou descendant). Diagonale franche :
     * aucun axe tant qu'un des deux ne domine pas.
     */
    public static int axisFor(float dx, float dy, float touchSlop) {
        float absX = Math.abs(dx);
        if (dy > touchSlop && dy > absX * AXIS_DOMINANCE) {
            return AXIS_VERTICAL;
        }
        if (absX > touchSlop && absX > Math.abs(dy) * AXIS_DOMINANCE) {
            return AXIS_HORIZONTAL;
        }
        return AXIS_NONE;
    }

    /**
     * Seuil de fermeture : ~120 dp, plafonné au quart de la hauteur
     * (paysage : 120 dp serait disproportionné). Jamais nul.
     */
    public static float thresholdPx(int height, float thresholdDpPx) {
        if (height <= 0) return Math.max(1f, thresholdDpPx);
        return Math.max(1f, Math.min(thresholdDpPx, height / 4f));
    }

    /**
     * Au relâchement, fermer (true) ou retour élastique (false) ?
     * Distance suffisante, ou lancer rapide vers le bas. Un lancer
     * vers le haut annule toujours, même après une longue traîne :
     * l'utilisateur « rejette » la fermeture.
     */
    public static boolean shouldDismiss(float dy, float velocityY,
                                        float thresholdPx) {
        if (dy <= 0f) return false;
        if (velocityY <= -FLING_VELOCITY) return false;
        if (dy >= thresholdPx) return true;
        return velocityY >= FLING_VELOCITY && dy >= FLING_MIN_OFFSET;
    }

    /** Déplacement visuel : jamais au-dessus de la position de repos. */
    public static float visualOffset(float dy) {
        return Math.max(0f, dy);
    }

    /** Progression du geste, 0 au repos, 1 bien engagé. */
    public static float progress(float dy, int height) {
        if (height <= 0 || dy <= 0f) return 0f;
        return clamp(dy / (height * 0.55f), 0f, 1f);
    }

    /** Opacité du fond noir : 1 au repos, s'éclaircit en glissant. */
    public static float backgroundAlpha(float dy, int height) {
        float p = progress(dy, height);
        if (p >= 1f) return MIN_BACKGROUND_ALPHA;
        return 1f - (1f - MIN_BACKGROUND_ALPHA) * p;
    }

    /** Échelle de la photo : 1 au repos, léger rétrécissement. */
    public static float scaleFor(float dy, int height) {
        float p = progress(dy, height);
        if (p >= 1f) return 1f - MAX_SHRINK;
        return 1f - MAX_SHRINK * p;
    }

    /**
     * Zoomée : la fermeture ne peut prendre le relais que si le haut
     * de l'image est atteint (panoramique épuisé vers le bas) ou si
     * l'image zoomée tient entièrement en hauteur.
     */
    public static boolean canDismissFromZoom(float drawnHeight, int height,
                                             float translateY) {
        if (height <= 0) return false;
        return drawnHeight <= height || translateY >= -0.5f;
    }

    /**
     * Le dépassement au bord (overscroll) a-t-il assez poussé pour
     * démarrer son geste, sans être dominé par l'autre axe ?
     */
    public static boolean overscrollReady(float overscroll,
                                          float otherOverscroll,
                                          float touchSlop) {
        return overscroll > touchSlop
                && overscroll > Math.abs(otherOverscroll) * AXIS_DOMINANCE;
    }

    /**
     * Durée de fermeture ou de retour : proportionnelle à la distance
     * restante, bornée (~160 à 320 ms). Zéro si les animations
     * Android sont désactivées ou s'il n'y a rien à bouger.
     */
    public static long settleDuration(float from, float target, int height,
                                      boolean animationsEnabled) {
        if (!animationsEnabled || height <= 0) return 0L;
        float remaining = Math.abs(target - from);
        if (remaining < 1f) return 0L;
        long duration = Math.round(320f * remaining / height);
        return Math.max(160L, Math.min(320L, duration));
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
