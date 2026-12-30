package fr.dartist.supergallery;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Logique pure de l'éditeur et des infos média : ratios de recadrage,
 * matrices de couleur (ajustements + filtres), formatage EXIF.
 * Aucune dépendance Android : testée sur JVM dans tests/.
 * Les matrices sont des float[20] au format ColorMatrix Android
 * (4 lignes RGBA x 5 colonnes), composables par multiplication.
 */
public final class EditLogic {

    private EditLogic() {
    }

    // ---- Résolution des cartes / visionneuse ------------------------------

    /**
     * Facteur d'échantillonnage (puissance de 2) pour décoder une image
     * d'au moins targetW x targetH quand c'est possible : on ne divise
     * que si les deux dimensions restent >= la cible après division.
     * C'est ce qui garde les cartes swipe nettes (pas de miniature étirée).
     */
    public static int sampleSizeFor(int srcW, int srcH, int targetW, int targetH) {
        if (srcW <= 0 || srcH <= 0 || targetW <= 0 || targetH <= 0) return 1;
        int sample = 1;
        while (srcW / (sample * 2) >= targetW && srcH / (sample * 2) >= targetH) {
            sample *= 2;
        }
        return sample;
    }

    /** Échantillonnage pour tenir dans une boîte maxPx (aperçus, éditeur). */
    public static int sampleSizeToFit(int srcW, int srcH, int maxPx) {
        if (srcW <= 0 || srcH <= 0 || maxPx <= 0) return 1;
        int sample = 1;
        while (srcW / (sample * 2) >= maxPx || srcH / (sample * 2) >= maxPx) {
            sample *= 2;
        }
        return sample;
    }

    // ---- Recadrage ----------------------------------------------------------

    /** Ratio largeur/hauteur ; 0 = libre. */
    public static final float[] CROP_RATIOS = {
            0f,        // Personnalisé (libre, poignées)
            0f,        // Libre
            -1f,       // Original (ratio de la photo)
            -2f,       // Écran (ratio de l'écran, fourni par l'appelant)
            1f,        // 1:1
            4f / 5f,   // 4:5
            5f / 4f,   // 5:4
            3f / 4f,   // 3:4
            4f / 3f,   // 4:3
            2f / 3f,   // 2:3
            3f / 2f,   // 3:2
            9f / 16f,  // 9:16
            16f / 9f,  // 16:9
            9f / 21f,  // 9:21
            21f / 9f   // 21:9
    };

    public static final String[] CROP_LABELS = {
            "Personnalisé", "Libre", "Original", "Écran", "1:1",
            "4:5", "5:4", "3:4", "4:3", "2:3", "3:2",
            "9:16", "16:9", "9:21", "21:9"
    };

    /** Résout un ratio d'onglet en ratio concret (>0) ou 0 si libre. */
    public static float resolveRatio(int index, float photoRatio, float screenRatio) {
        if (index < 0 || index >= CROP_RATIOS.length) return 0f;
        float r = CROP_RATIOS[index];
        if (r == -1f) return photoRatio > 0 ? photoRatio : 0f;
        if (r == -2f) return screenRatio > 0 ? screenRatio : 0f;
        return r;
    }

    /**
     * Plus grand rectangle centré de ratio donné dans (w,h).
     * Retourne {left, top, right, bottom} en fractions 0..1.
     */
    public static float[] centeredCrop(float ratio, float w, float h) {
        if (ratio <= 0 || w <= 0 || h <= 0) return new float[]{0f, 0f, 1f, 1f};
        float current = w / h;
        float cw = 1f, ch = 1f;
        if (current > ratio) {
            cw = ratio / current;
        } else {
            ch = current / ratio;
        }
        float left = (1f - cw) / 2f;
        float top = (1f - ch) / 2f;
        return new float[]{left, top, left + cw, top + ch};
    }

    /** Borne un rectangle de recadrage (fractions) dans l'image, taille min. */
    public static float[] clampCrop(float[] r, float minSize) {
        float left = clamp(r[0], 0f, 1f - minSize);
        float top = clamp(r[1], 0f, 1f - minSize);
        float right = clamp(r[2], left + minSize, 1f);
        float bottom = clamp(r[3], top + minSize, 1f);
        return new float[]{left, top, right, bottom};
    }

    // ---- Matrices de couleur ------------------------------------------------

    public static float[] identity() {
        return new float[]{
                1, 0, 0, 0, 0,
                0, 1, 0, 0, 0,
                0, 0, 1, 0, 0,
                0, 0, 0, 1, 0};
    }

    /** Composition : applique b d'abord, puis a. */
    public static float[] multiply(float[] a, float[] b) {
        float[] out = new float[20];
        for (int row = 0; row < 4; row++) {
            for (int col = 0; col < 5; col++) {
                float sum = (col == 4) ? a[row * 5 + 4] : 0f;
                for (int k = 0; k < 4; k++) {
                    sum += a[row * 5 + k] * b[k * 5 + col];
                }
                out[row * 5 + col] = sum;
            }
        }
        return out;
    }

    /** Mélange une matrice avec l'identité (intensité 0..1). */
    public static float[] blendWithIdentity(float[] m, float intensity) {
        float t = clamp(intensity, 0f, 1f);
        float[] id = identity();
        float[] out = new float[20];
        for (int i = 0; i < 20; i++) out[i] = id[i] + (m[i] - id[i]) * t;
        return out;
    }

    public static float[] brightness(float v) { // v : -1..1
        float offset = v * 255f;
        float[] m = identity();
        m[4] = offset;
        m[9] = offset;
        m[14] = offset;
        return m;
    }

    public static float[] contrast(float v) { // v : -1..1
        float scale = 1f + v;
        float offset = (1f - scale) * 127.5f;
        float[] m = identity();
        m[0] = scale; m[4] = offset;
        m[6] = scale; m[9] = offset;
        m[12] = scale; m[14] = offset;
        return m;
    }

    public static float[] saturation(float v) { // v : -1..1 (0 = inchangé)
        float s = 1f + v;
        float inv = 1f - s;
        float r = 0.213f * inv, g = 0.715f * inv, b = 0.072f * inv;
        return new float[]{
                r + s, g, b, 0, 0,
                r, g + s, b, 0, 0,
                r, g, b + s, 0, 0,
                0, 0, 0, 1, 0};
    }

    /** Température : v>0 plus chaud (rouge +, bleu -), v<0 plus froid. */
    public static float[] temperature(float v) {
        float[] m = identity();
        m[0] = 1f + v * 0.25f;
        m[6] = 1f + v * 0.08f;
        m[12] = 1f - v * 0.25f;
        return m;
    }

    /** Teinte : rotation de teinte approximée (matrice YIQ), degrés. */
    public static float[] hue(float degrees) {
        double rad = Math.toRadians(degrees);
        float cos = (float) Math.cos(rad);
        float sin = (float) Math.sin(rad);
        float[] m = identity();
        m[0] = 0.213f + cos * 0.787f - sin * 0.213f;
        m[1] = 0.715f - cos * 0.715f - sin * 0.715f;
        m[2] = 0.072f - cos * 0.072f + sin * 0.928f;
        m[5] = 0.213f - cos * 0.213f + sin * 0.143f;
        m[6] = 0.715f + cos * 0.285f + sin * 0.140f;
        m[7] = 0.072f - cos * 0.072f - sin * 0.283f;
        m[10] = 0.213f - cos * 0.213f - sin * 0.787f;
        m[11] = 0.715f - cos * 0.715f + sin * 0.715f;
        m[12] = 0.072f + cos * 0.928f + sin * 0.072f;
        return m;
    }

    /** Exposition : v -1..1, gain multiplicatif 2^v. */
    public static float[] exposure(float v) {
        float gain = (float) Math.pow(2.0, v);
        float[] m = identity();
        m[0] = gain;
        m[6] = gain;
        m[12] = gain;
        return m;
    }

    /** Gamma approximé par gain + décalage (v -1..1). */
    public static float[] gammaApprox(float v) {
        float scale = 1f + v * 0.6f;
        float offset = -v * 40f;
        float[] m = identity();
        m[0] = scale; m[4] = offset;
        m[6] = scale; m[9] = offset;
        m[12] = scale; m[14] = offset;
        return m;
    }

    /** Balance des blancs : v>0 corrige le jaune, v<0 corrige le bleu. */
    public static float[] whiteBalance(float v) {
        float[] m = identity();
        m[0] = 1f - v * 0.15f;
        m[12] = 1f + v * 0.15f;
        return m;
    }

    /** Teinte des peaux / virage magenta-vert (tint). */
    public static float[] tint(float v) {
        float[] m = identity();
        m[6] = 1f - v * 0.18f;
        m[0] = 1f + v * 0.06f;
        m[12] = 1f + v * 0.06f;
        return m;
    }

    /** Noir et blanc pur. */
    public static float[] grayscale() {
        return saturation(-1f);
    }

    /** Sépia classique. */
    public static float[] sepia() {
        return new float[]{
                0.393f, 0.769f, 0.189f, 0, 0,
                0.349f, 0.686f, 0.168f, 0, 0,
                0.272f, 0.534f, 0.131f, 0, 0,
                0, 0, 0, 1, 0};
    }

    /** Inverser les couleurs. */
    public static float[] invert() {
        float[] m = identity();
        m[0] = -1; m[4] = 255;
        m[6] = -1; m[9] = 255;
        m[12] = -1; m[14] = 255;
        return m;
    }

    // ---- Ajustements ----------------------------------------------------------

    /** Les 19 curseurs de l'onglet Ajuster (ordre d'affichage). */
    public static final String[] ADJUST_LABELS = {
            "Luminosité", "Contraste", "Saturation", "Température", "Teinte",
            "Exposition", "Ombres", "Hautes lumières", "Netteté", "Vignettage",
            "Gamma", "Balance des blancs", "Virage", "Clarté", "Vibrance",
            "Noirs", "Blancs", "Grain", "Flou"
    };

    public static final int ADJ_BRIGHTNESS = 0;
    public static final int ADJ_CONTRAST = 1;
    public static final int ADJ_SATURATION = 2;
    public static final int ADJ_TEMPERATURE = 3;
    public static final int ADJ_HUE = 4;
    public static final int ADJ_EXPOSURE = 5;
    public static final int ADJ_SHADOWS = 6;
    public static final int ADJ_HIGHLIGHTS = 7;
    public static final int ADJ_SHARPNESS = 8;
    public static final int ADJ_VIGNETTE = 9;
    public static final int ADJ_GAMMA = 10;
    public static final int ADJ_WHITE_BALANCE = 11;
    public static final int ADJ_TINT = 12;
    public static final int ADJ_CLARITY = 13;
    public static final int ADJ_VIBRANCE = 14;
    public static final int ADJ_BLACKS = 15;
    public static final int ADJ_WHITES = 16;
    public static final int ADJ_GRAIN = 17;
    public static final int ADJ_BLUR = 18;

    /**
     * Matrice combinée des ajustements « couleur » (hors netteté,
     * vignettage, grain, flou, clarté : effets spatiaux rendus à part).
     * values : 19 valeurs -1..1 (0 = neutre).
     */
    public static float[] adjustMatrix(float[] values) {
        float[] m = identity();
        // Ombres / hautes lumières / noirs / blancs : approximations par
        // gain + décalage pondérés (une matrice ne peut pas être sélective
        // en luminance ; l'effet reste doux et prévisible).
        float shadows = values[ADJ_SHADOWS];
        float highlights = values[ADJ_HIGHLIGHTS];
        float blacks = values[ADJ_BLACKS];
        float whites = values[ADJ_WHITES];
        float toneScale = 1f + highlights * 0.25f + whites * 0.2f - blacks * 0.15f;
        float toneOffset = shadows * 45f + blacks * 25f - whites * 10f;
        float[] tone = identity();
        tone[0] = toneScale; tone[4] = toneOffset;
        tone[6] = toneScale; tone[9] = toneOffset;
        tone[12] = toneScale; tone[14] = toneOffset;

        m = multiply(brightness(values[ADJ_BRIGHTNESS] * 0.6f), m);
        m = multiply(contrast(values[ADJ_CONTRAST] * 0.8f), m);
        m = multiply(exposure(values[ADJ_EXPOSURE] * 0.8f), m);
        m = multiply(tone, m);
        m = multiply(gammaApprox(values[ADJ_GAMMA]), m);
        m = multiply(saturation(values[ADJ_SATURATION]
                + values[ADJ_VIBRANCE] * 0.6f), m);
        m = multiply(temperature(values[ADJ_TEMPERATURE]), m);
        m = multiply(whiteBalance(values[ADJ_WHITE_BALANCE]), m);
        m = multiply(tint(values[ADJ_TINT]), m);
        m = multiply(hue(values[ADJ_HUE] * 60f), m);
        return m;
    }

    public static boolean isNeutral(float[] values) {
        for (float v : values) if (Math.abs(v) > 0.001f) return false;
        return true;
    }

    // ---- Filtres --------------------------------------------------------------

    /** 30 filtres originaux + « Aucun » en premier. */
    public static final String[] FILTER_NAMES = {
            "Aucun", "Éclatant", "Rétro", "Noir", "Sépia", "Cinéma",
            "Pola", "Aube", "Crépuscule", "Océan", "Forêt", "Désert",
            "Neige", "Miel", "Fraise", "Menthe", "Lavande", "Graphite",
            "Argent", "Cuivre", "Vintage", "Doux", "Punch", "Pastel",
            "Nuit", "Soleil", "Brume", "Froid", "Chaud", "Inversé", "Mono"
    };

    /** Matrice du filtre i (0 = aucun = identité), avant intensité. */
    public static float[] filterMatrix(int index) {
        switch (index) {
            case 1: // Éclatant
                return multiply(saturation(0.45f),
                        multiply(contrast(0.18f), brightness(0.03f)));
            case 2: // Rétro
                return multiply(sepia(),
                        multiply(saturation(-0.25f), contrast(-0.08f)));
            case 3: // Noir
                return multiply(contrast(0.35f), grayscale());
            case 4: // Sépia
                return sepia();
            case 5: // Cinéma (teal & orange doux)
                return multiply(temperature(0.35f),
                        multiply(tint(-0.3f), contrast(0.22f)));
            case 6: // Pola
                return multiply(brightness(0.06f),
                        multiply(saturation(-0.15f), gammaApprox(0.25f)));
            case 7: // Aube
                return multiply(temperature(0.55f), brightness(0.05f));
            case 8: // Crépuscule
                return multiply(temperature(0.4f),
                        multiply(saturation(0.3f), contrast(0.12f)));
            case 9: // Océan
                return multiply(temperature(-0.6f), saturation(0.25f));
            case 10: // Forêt
                return multiply(tint(0.45f), saturation(0.3f));
            case 11: // Désert
                return multiply(temperature(0.7f), saturation(-0.1f));
            case 12: // Neige
                return multiply(brightness(0.12f),
                        multiply(saturation(-0.35f), temperature(-0.3f)));
            case 13: // Miel
                return multiply(temperature(0.5f),
                        multiply(saturation(0.2f), gammaApprox(0.15f)));
            case 14: // Fraise
                return multiply(tint(-0.55f), saturation(0.35f));
            case 15: // Menthe
                return multiply(tint(0.3f),
                        multiply(temperature(-0.35f), brightness(0.04f)));
            case 16: // Lavande
                return multiply(hue(18f),
                        multiply(saturation(-0.1f), brightness(0.05f)));
            case 17: // Graphite
                return multiply(contrast(0.15f),
                        multiply(saturation(-0.85f), brightness(-0.03f)));
            case 18: // Argent
                return multiply(brightness(0.07f),
                        multiply(saturation(-0.7f), contrast(0.08f)));
            case 19: // Cuivre
                return multiply(sepia(), saturation(0.15f));
            case 20: // Vintage
                return multiply(gammaApprox(0.35f),
                        multiply(saturation(-0.3f), temperature(0.3f)));
            case 21: // Doux
                return multiply(brightness(0.05f), contrast(-0.18f));
            case 22: // Punch
                return multiply(saturation(0.6f), contrast(0.3f));
            case 23: // Pastel
                return multiply(brightness(0.1f),
                        multiply(saturation(-0.35f), contrast(-0.15f)));
            case 24: // Nuit
                return multiply(brightness(-0.18f),
                        multiply(temperature(-0.4f), contrast(0.2f)));
            case 25: // Soleil
                return multiply(brightness(0.08f),
                        multiply(temperature(0.45f), saturation(0.3f)));
            case 26: // Brume
                return multiply(contrast(-0.3f), brightness(0.09f));
            case 27: // Froid
                return temperature(-0.8f);
            case 28: // Chaud
                return temperature(0.8f);
            case 29: // Inversé
                return invert();
            case 30: // Mono
                return grayscale();
            default:
                return identity();
        }
    }

    // ---- Infos / EXIF -----------------------------------------------------------

    /** « 12,0 » mégapixels à partir des dimensions, ou null si inconnues. */
    public static String megapixels(int width, int height) {
        if (width <= 0 || height <= 0) return null;
        double mp = (double) width * height / 1_000_000.0;
        return String.format(Locale.FRENCH, "%.1f", mp);
    }

    /** Ouverture EXIF « f/1.7 » (point décimal comme les appareils). */
    public static String formatAperture(double fNumber) {
        if (fNumber <= 0) return null;
        if (Math.abs(fNumber - Math.round(fNumber)) < 0.05) {
            return "f/" + Math.round(fNumber);
        }
        return String.format(Locale.US, "f/%.1f", fNumber);
    }

    /** Vitesse EXIF : « 1/60 s », « 2 s », « 0,5 s ». */
    public static String formatExposure(double seconds) {
        if (seconds <= 0) return null;
        if (seconds >= 1.0) {
            if (Math.abs(seconds - Math.round(seconds)) < 0.05) {
                return Math.round(seconds) + " s";
            }
            return String.format(Locale.FRENCH, "%.1f s", seconds);
        }
        long denom = Math.round(1.0 / seconds);
        if (denom <= 1) return "1 s";
        return "1/" + denom + " s";
    }

    /** Nom de copie éditée : « photo.jpg » -> « photo (modifié).jpg ». */
    public static String editedName(String name) {
        if (name == null || name.isEmpty()) return "photo (modifié).jpg";
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        return base + " (modifié).jpg";
    }

    /** Nom pivoté : « photo.jpg » -> « photo (pivoté).jpg ». */
    public static String rotatedName(String name) {
        if (name == null || name.isEmpty()) return "photo (pivoté).jpg";
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        return base + " (pivoté).jpg";
    }

    public static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }
}
