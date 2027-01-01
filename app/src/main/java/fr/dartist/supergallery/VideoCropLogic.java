package fr.dartist.supergallery;

/**
 * Recadrage vidéo (0.5.0) : géométrie pure, testable en JVM.
 * Le recadrage est centré, calculé dans l'espace d'affichage
 * (rotation source + ajoutée appliquée), dimensions paires exigées
 * par l'encodeur H.264, grand côté plafonné pour rester fluide.
 */
public final class VideoCropLogic {
    public static final int MAX_LONG_EDGE = 1920;
    public static final String[] LABELS = {
            "Original", "1:1", "4:5", "3:4", "9:16", "16:9", "3:2", "2:3"};
    /** Ratios largeur/hauteur ; index 0 = original (0). */
    public static final float[] RATIOS = {
            0f, 1f, 4f / 5f, 3f / 4f, 9f / 16f, 16f / 9f, 3f / 2f, 2f / 3f};

    private VideoCropLogic() {
    }

    public static boolean isCropIndex(int index) {
        return index > 0 && index < RATIOS.length;
    }

    public static int normalizeRotation(int rotation) {
        int r = rotation % 360;
        if (r < 0) r += 360;
        if (r == 90 || r == 180 || r == 270) return r;
        return 0;
    }

    /** Dimensions d'affichage {w,h} après rotation. */
    public static int[] displaySize(int codedW, int codedH, int rotation) {
        int r = normalizeRotation(rotation);
        if (r == 90 || r == 270) return new int[]{codedH, codedW};
        return new int[]{codedW, codedH};
    }

    /**
     * Rectangle de recadrage centré dans l'espace d'affichage
     * {x, y, largeur, hauteur}, dimensions paires >= 16.
     * Retourne null si entrée invalide ou ratio original.
     */
    public static int[] cropRect(int displayW, int displayH, float ratio) {
        if (displayW < 16 || displayH < 16 || ratio <= 0f
                || Float.isNaN(ratio) || Float.isInfinite(ratio)) {
            return null;
        }
        int w;
        int h;
        if (displayW / (float) displayH > ratio) {
            h = displayH;
            w = Math.round(displayH * ratio);
        } else {
            w = displayW;
            h = Math.round(displayW / ratio);
        }
        w = Math.min(displayW, even(w));
        h = Math.min(displayH, even(h));
        if (w < 16 || h < 16) return null;
        int x = Math.max(0, (displayW - w) / 2);
        int y = Math.max(0, (displayH - h) / 2);
        return new int[]{x, y, w, h};
    }

    /** Taille de sortie {w,h} : recadrage plafonné, pair, ratio gardé. */
    public static int[] outputSize(int cropW, int cropH, int maxLongEdge) {
        if (cropW < 16 || cropH < 16) return null;
        int cap = maxLongEdge > 0 ? maxLongEdge : MAX_LONG_EDGE;
        int w = cropW;
        int h = cropH;
        int longEdge = Math.max(w, h);
        if (longEdge > cap) {
            float scale = cap / (float) longEdge;
            w = Math.round(w * scale);
            h = Math.round(h * scale);
        }
        w = Math.max(16, even(w));
        h = Math.max(16, even(h));
        return new int[]{w, h};
    }

    public static int even(int value) {
        return value - (value & 1);
    }

    /**
     * Point d'affichage (dx,dy dans displayW x displayH) -> point
     * codé {cx,cy} dans codedW x codedH, rotation horaire appliquée
     * à l'affichage. Convention : l'image codée pivotée de
     * `rotation` degrés dans le sens horaire donne l'affichage.
     */
    public static int[] displayToCoded(int dx, int dy, int displayW,
                                       int displayH, int codedW, int codedH,
                                       int rotation) {
        int r = normalizeRotation(rotation);
        int cx;
        int cy;
        switch (r) {
            case 90:
                // Affichage = codé pivoté 90° horaire :
                // dx = codedH-1-cy, dy = cx
                cx = dy;
                cy = codedH - 1 - dx;
                break;
            case 180:
                cx = codedW - 1 - dx;
                cy = codedH - 1 - dy;
                break;
            case 270:
                cx = codedW - 1 - dy;
                cy = dx;
                break;
            default:
                cx = dx;
                cy = dy;
                break;
        }
        cx = Math.max(0, Math.min(codedW - 1, cx));
        cy = Math.max(0, Math.min(codedH - 1, cy));
        return new int[]{cx, cy};
    }

    /** Débit cible borné, proratisé aux pixels de sortie. */
    public static int targetBitrate(int outW, int outH, int fps,
                                    int sourceBitrate) {
        int frames = fps > 0 ? Math.min(fps, 60) : 30;
        long estimate = (long) outW * outH * frames * 15 / 100;
        long bitrate = estimate;
        if (sourceBitrate > 0) {
            bitrate = Math.min(bitrate, (long) sourceBitrate * 3 / 2);
        }
        bitrate = Math.max(1_000_000L, Math.min(24_000_000L, bitrate));
        return (int) bitrate;
    }

    /** PTS de sortie (µs) pour une vitesse donnée, jamais négatif. */
    public static long outputPtsUs(long ptsUs, long startUs, double speed) {
        double s = speed > 0 ? speed : 1.0d;
        long relative = Math.max(0L, ptsUs - startUs);
        return Math.round(relative / s);
    }
}
