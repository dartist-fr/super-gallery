package fr.dartist.supergallery;

/**
 * Logique pure de la vidéo dans la carte swipe-and-clean (0.5.2) :
 * instant du poster, reconnaissance du tap pause/lecture et
 * cadrage de la TextureView (0.7.4).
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

    /**
     * Force du voile coloré de la carte pendant le glissement
     * (0.7.4, vidéo de référence) : 0 au repos, 1 (voile plein)
     * dès le seuil de décision atteint, proportionnelle entre les
     * deux. thresholdPx = seuil de décision en pixels.
     */
    public static float veilStrength(float displacementPx,
                                     float thresholdPx) {
        if (thresholdPx <= 0f) return 0f;
        float s = Math.abs(displacementPx) / thresholdPx;
        return Math.max(0f, Math.min(1f, s));
    }

    /** Opacité du voile : proportionnelle, pleine (0,88) à force 1. */
    public static float veilAlpha(float strength) {
        float s = Math.max(0f, Math.min(1f, strength));
        return 0.88f * s;
    }

    /**
     * Clé d'icône du rond central du swipe (0.7.5) : décision +
     * session. Elle est stockée sur l'icône enfant, jamais dans
     * l'étiquette du rond — l'écraser cassait la recherche du
     * rond et figeait voile et rond dès le premier mouvement
     * (bug 0.7.4, « il n'y a pas le rouge et le vert »).
     */
    public static String badgeKey(String decisionName,
                                  boolean ephemeralSession) {
        return decisionName + (ephemeralSession ? "-ephemeral" : "");
    }

    /** Fraction bornée [0,1] d'une position dans la barre (0.7.7). */
    public static float seekFraction(float x, float width, float padding) {
        float usable = width - 2f * padding;
        if (usable <= 0f) return 0f;
        float f = (x - padding) / usable;
        return Math.max(0f, Math.min(1f, f));
    }

    /** Position (ms) pour une fraction de la durée, bornée. */
    public static long seekPositionMs(float fraction, long durationMs) {
        if (durationMs <= 0) return 0L;
        float f = Math.max(0f, Math.min(1f, fraction));
        return Math.round(f * durationMs);
    }

    /** Fraction écoulée pour une position, bornée (boucle comprise). */
    public static float playedFraction(long positionMs, long durationMs) {
        if (durationMs <= 0) return 0f;
        float f = (float) positionMs / (float) durationMs;
        return Math.max(0f, Math.min(1f, f));
    }

    /** Vitesses du lecteur vidéo (0.7.12), cycle au toucher. */
    public static final float[] PLAYBACK_SPEEDS = {0.5f, 1f, 1.5f, 2f};

    /** Index suivant dans le cycle des vitesses, borné. */
    public static int nextSpeedIndex(int index) {
        int i = ((index % PLAYBACK_SPEEDS.length)
                + PLAYBACK_SPEEDS.length) % PLAYBACK_SPEEDS.length;
        return (i + 1) % PLAYBACK_SPEEDS.length;
    }

    /** Vitesse pour un index quelconque, bornée au cycle. */
    public static float speedAt(int index) {
        int i = ((index % PLAYBACK_SPEEDS.length)
                + PLAYBACK_SPEEDS.length) % PLAYBACK_SPEEDS.length;
        return PLAYBACK_SPEEDS[i];
    }

    /** Libellé français d'une vitesse : « 0,5× », « 1× », « 1,5× », « 2× ». */
    public static String speedLabel(float speed) {
        if (speed == Math.round(speed)) return Math.round(speed) + "×";
        return String.valueOf(speed).replace('.', ',') + "×";
    }

    /** Rotation normalisée en degrés, dans [0, 360). */
    public static int normalizeRotation(int rotation) {
        return ((rotation % 360) + 360) % 360;
    }

    /**
     * Cadrage de la vidéo dans la carte : {échelle X, échelle Y,
     * rotation à appliquer à la TextureView en degrés}.
     *
     * Cause du bug signalé le 2027-01-01 (« les vidéos se lancent
     * sur le côté ») : MediaPlayer applique DÉJÀ la rotation
     * métadonnée quand il rend vers une Surface (rotation du
     * décodeur appliquée à la surface depuis Android 6, minSdk 26
     * ici), et il rapporte les dimensions déjà pivotées
     * (getVideoWidth/Height = dimensions d'affichage). L'ancien
     * code re-pivotait la TextureView de la rotation métadonnée :
     * double rotation, vidéo portrait affichée sur le côté dès la
     * première image, alors que le poster (déjà droit) était bon.
     *
     * Règle : ne jamais re-pivoter ce que le lecteur a pivoté.
     * On compare les dimensions rapportées par le lecteur aux
     * dimensions codées et d'affichage (codées échangées si
     * rotation 90/270) :
     * - lecteur = affichage (cas normal) : aucune rotation, on
     *   cadre seulement le rapport d'affichage dans la carte ;
     * - lecteur = codées, différentes de l'affichage (décodeur
     *   qui n'aurait pas appliqué la rotation) : on pivote
     *   nous-mêmes, empreinte échangée bornée dans la carte ;
     * - dimensions codées inconnues : confiance au lecteur,
     *   aucune rotation, cadrage sur ses dimensions.
     * Rotation 180 : dimensions codées = affichage, le lecteur
     * l'applique, aucune rotation de notre côté.
     */
    public static float[] textureFit(int viewW, int viewH,
                                     int playerW, int playerH,
                                     int codedW, int codedH,
                                     int rotation) {
        if (viewW <= 0 || viewH <= 0) return new float[]{1f, 1f, 0f};
        int rot = normalizeRotation(rotation);
        boolean swapped = rot == 90 || rot == 270;
        boolean codedKnown = codedW > 0 && codedH > 0;
        int displayW = codedKnown ? (swapped ? codedH : codedW) : playerW;
        int displayH = codedKnown ? (swapped ? codedW : codedH) : playerH;
        if (displayW <= 0 || displayH <= 0) return new float[]{1f, 1f, 0f};
        boolean playerIsCoded = codedKnown && playerW == codedW
                && playerH == codedH;
        boolean playerIsDisplay = playerW == displayW && playerH == displayH;
        if (swapped && playerIsCoded && !playerIsDisplay) {
            // Le lecteur n'a pas pivoté : à nous de le faire.
            float scale = Math.min((float) viewW / codedH,
                    (float) viewH / codedW);
            return new float[]{codedW * scale / viewW,
                    codedH * scale / viewH, rot};
        }
        float scale = Math.min((float) viewW / displayW,
                (float) viewH / displayH);
        return new float[]{displayW * scale / viewW,
                displayH * scale / viewH, 0f};
    }
}
