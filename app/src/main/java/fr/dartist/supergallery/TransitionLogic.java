package fr.dartist.supergallery;

/** Transition miniature -> visionneuse (0.5.0), géométrie pure. */
public final class TransitionLogic {
    private TransitionLogic() {
    }

    public static float clamp01(float value) {
        if (Float.isNaN(value)) return 0f;
        return Math.max(0f, Math.min(1f, value));
    }

    /** Adoucissement cubique sortie, 0..1. */
    public static float easeOut(float t) {
        float x = clamp01(t);
        float inv = 1f - x;
        return 1f - inv * inv * inv;
    }

    public static float lerp(float from, float to, float t) {
        return from + (to - from) * clamp01(t);
    }

    /** Rectangle {gauche, haut, largeur, hauteur} interpolé. */
    public static float[] lerpRect(float[] from, float[] to, float t) {
        if (from == null || to == null || from.length < 4 || to.length < 4) {
            return null;
        }
        return new float[]{
                lerp(from[0], to[0], t), lerp(from[1], to[1], t),
                Math.max(1f, lerp(from[2], to[2], t)),
                Math.max(1f, lerp(from[3], to[3], t))};
    }

    /**
     * Rectangle d'une image entière contenue dans un écran
     * {gauche, haut, largeur, hauteur}. Dimensions image inconnues :
     * plein écran.
     */
    public static float[] fitRect(int imageW, int imageH,
                                  float screenW, float screenH) {
        if (screenW <= 0 || screenH <= 0) return null;
        if (imageW <= 0 || imageH <= 0) {
            return new float[]{0f, 0f, screenW, screenH};
        }
        float scale = Math.min(screenW / imageW, screenH / imageH);
        float w = imageW * scale;
        float h = imageH * scale;
        return new float[]{(screenW - w) / 2f, (screenH - h) / 2f, w, h};
    }

    /**
     * Rectangle source centré {gauche, haut, largeur, hauteur} dans
     * un bitmap pour remplir un cadre de ratio donné (CENTER_CROP),
     * sans déformer l'image. Ratio cible <= 0 : bitmap entier.
     */
    public static float[] cropRect(int bitmapW, int bitmapH, float aspect) {
        if (bitmapW <= 0 || bitmapH <= 0) return null;
        if (aspect <= 0f || Float.isNaN(aspect)) {
            return new float[]{0f, 0f, bitmapW, bitmapH};
        }
        float bitmapAspect = (float) bitmapW / bitmapH;
        if (bitmapAspect > aspect) {
            float w = bitmapH * aspect;
            return new float[]{(bitmapW - w) / 2f, 0f, w, bitmapH};
        }
        float h = bitmapW / aspect;
        return new float[]{0f, (bitmapH - h) / 2f, bitmapW, h};
    }

    /** Ratio largeur/hauteur d'un rectangle, 0 si inutilisable. */
    public static float aspectOf(float[] rect) {
        if (rect == null || rect.length < 4 || rect[2] <= 0 || rect[3] <= 0) {
            return 0f;
        }
        return rect[2] / rect[3];
    }

    public static boolean isUsableRect(float[] rect, float screenW,
                                       float screenH) {
        if (rect == null || rect.length < 4) return false;
        if (rect[2] < 24f || rect[3] < 24f) return false;
        return rect[0] + rect[2] > 0 && rect[1] + rect[3] > 0
                && rect[0] < screenW && rect[1] < screenH;
    }
}
