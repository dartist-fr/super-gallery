package fr.dartist.supergallery;

import java.util.ArrayList;
import java.util.List;

/**
 * Logique pure « LightCraft » : courbe des tons, mixeur de couleurs
 * 8 bandes, étalonnage 3 zones, préréglages et masques locaux.
 * Réimplémentation originale inspirée des concepts des éditeurs photo
 * professionnels (courbe, HSL, color grading, masques) : aucun code repris.
 *
 * Aucune dépendance Android : testable sur JVM, compilable seule.
 * Toutes les fonctions sont bornées et sûres face aux NaN/infinis
 * (remplacés par la valeur neutre), et le réglage neutre est l'identité
 * exacte (aucun aller-retour HSV, aucun arrondi parasite).
 *
 * Conventions :
 * - pixels : composantes entières 0..255, ou ARGB packé (alpha conservé) ;
 * - curseurs de mixeur : -1..1 (0 = neutre) ;
 * - teintes : degrés 0..360 ; saturation/valeur HSV : 0..1 ;
 * - positions de masque : coordonnées normalisées 0..1, y vers le bas.
 */
public final class LightCraftLogic {

    private LightCraftLogic() {
    }

    // ---- Utilitaires bornés ---------------------------------------------------

    /** Borne v dans [min, max] ; NaN devient min. */
    public static float clamp(float v, float min, float max) {
        if (Float.isNaN(v)) return min;
        if (v < min) return min;
        if (v > max) return max;
        return v;
    }

    /** Borne v dans 0..1 ; NaN devient 0. */
    public static float clamp01(float v) {
        return clamp(v, 0f, 1f);
    }

    /** Borne un curseur -1..1 ; NaN devient 0 (neutre). */
    public static float clampSigned(float v) {
        if (Float.isNaN(v)) return 0f;
        return clamp(v, -1f, 1f);
    }

    /** Borne une composante 0..255. */
    public static int clamp255(int v) {
        return v < 0 ? 0 : (v > 255 ? 255 : v);
    }

    private static int round255(float v) {
        if (Float.isNaN(v)) return 0;
        return clamp255(Math.round(v));
    }

    /** Interpolation douce 0..1 entre edge0 et edge1 (bornée, monotone). */
    public static float smoothstep(float edge0, float edge1, float x) {
        if (Float.isNaN(x)) return 0f;
        if (edge1 <= edge0) return x < edge0 ? 0f : 1f;
        float t = clamp01((x - edge0) / (edge1 - edge0));
        return t * t * (3f - 2f * t);
    }

    private static float wrapHue(float hueDeg) {
        if (Float.isNaN(hueDeg) || Float.isInfinite(hueDeg)) return 0f;
        float h = hueDeg % 360f;
        return h < 0f ? h + 360f : h;
    }

    // ---- Conversions HSV -------------------------------------------------------

    /**
     * RGB (0..255) -> HSV : [teinte degrés 0..360, saturation 0..1,
     * valeur 0..1]. Un gris donne teinte 0, saturation 0.
     */
    public static float[] rgbToHsv(int r, int g, int b) {
        float rf = clamp255(r) / 255f;
        float gf = clamp255(g) / 255f;
        float bf = clamp255(b) / 255f;
        float max = Math.max(rf, Math.max(gf, bf));
        float min = Math.min(rf, Math.min(gf, bf));
        float delta = max - min;
        float hue = 0f;
        if (delta > 1e-6f) {
            if (max == rf) {
                hue = 60f * (((gf - bf) / delta) % 6f);
            } else if (max == gf) {
                hue = 60f * ((bf - rf) / delta + 2f);
            } else {
                hue = 60f * ((rf - gf) / delta + 4f);
            }
        }
        float sat = max <= 1e-6f ? 0f : delta / max;
        return new float[]{wrapHue(hue), clamp01(sat), clamp01(max)};
    }

    /** HSV (degrés, 0..1, 0..1) -> RGB entier 0..255. */
    public static int[] hsvToRgb(float hueDeg, float saturation, float value) {
        float h = wrapHue(hueDeg);
        float s = clamp01(saturation);
        float v = clamp01(value);
        float c = v * s;
        float x = c * (1f - Math.abs((h / 60f) % 2f - 1f));
        float m = v - c;
        float rf, gf, bf;
        if (h < 60f)       { rf = c; gf = x; bf = 0f; }
        else if (h < 120f) { rf = x; gf = c; bf = 0f; }
        else if (h < 180f) { rf = 0f; gf = c; bf = x; }
        else if (h < 240f) { rf = 0f; gf = x; bf = c; }
        else if (h < 300f) { rf = x; gf = 0f; bf = c; }
        else               { rf = c; gf = 0f; bf = x; }
        return new int[]{round255((rf + m) * 255f),
                round255((gf + m) * 255f), round255((bf + m) * 255f)};
    }

    // ---- 1) Courbe des tons ------------------------------------------------------

    /**
     * Points de contrôle par défaut (identité) : 5 points {x, y}
     * normalisés 0..1, prêts à afficher/éditer dans l'UI.
     */
    public static float[][] identityCurvePoints() {
        return new float[][]{
                {0f, 0f}, {0.25f, 0.25f}, {0.5f, 0.5f},
                {0.75f, 0.75f}, {1f, 1f}};
    }

    /** Vrai si tous les points sont sur la diagonale (à 1e-4 près). */
    public static boolean isIdentityCurve(float[][] points) {
        if (points == null || points.length == 0) return true;
        for (float[] p : points) {
            if (p == null || p.length < 2) continue;
            if (Math.abs(clamp01(p[0]) - clamp01(p[1])) > 1e-4f) return false;
        }
        return true;
    }

    /**
     * Construit la LUT 256 (valeurs 0..255) d'une courbe de tons.
     *
     * points : tableau de {x, y} normalisés 0..1, dans n'importe quel
     * ordre. Les x sont triés et dédoublonnés, les y rendus non
     * décroissants (LUT monotone garantie), les extrémités manquantes
     * prolongées à plat. Interpolation cubique monotone de
     * Fritsch-Carlson : douce, sans dépassement ni inversion locale.
     * null, vide ou un seul point exploitable -> LUT identité.
     */
    public static int[] curveLut(float[][] points) {
        int[] lut = new int[256];
        for (int i = 0; i < 256; i++) lut[i] = i;
        if (points == null || points.length < 2) return lut;

        List<float[]> clean = new ArrayList<>();
        for (float[] p : points) {
            if (p == null || p.length < 2) continue;
            if (Float.isNaN(p[0]) || Float.isNaN(p[1])) continue;
            clean.add(new float[]{clamp01(p[0]), clamp01(p[1])});
        }
        if (clean.size() < 2) return lut;
        clean.sort((a, b) -> {
            int c = Float.compare(a[0], b[0]);
            return c != 0 ? c : Float.compare(a[1], b[1]);
        });

        // Dédoublonnage des x proches (on garde le y le plus haut)
        // + y non décroissants pour une LUT monotone.
        List<float[]> pts = new ArrayList<>();
        for (float[] p : clean) {
            if (!pts.isEmpty() && p[0] - pts.get(pts.size() - 1)[0] < 1e-6f) {
                float[] last = pts.get(pts.size() - 1);
                last[1] = Math.max(last[1], p[1]);
            } else {
                pts.add(new float[]{p[0], p[1]});
            }
        }
        for (int i = 1; i < pts.size(); i++) {
            pts.get(i)[1] = Math.max(pts.get(i)[1], pts.get(i - 1)[1]);
        }
        if (pts.get(0)[0] > 0f) pts.add(0, new float[]{0f, pts.get(0)[1]});
        if (pts.get(pts.size() - 1)[0] < 1f) {
            pts.add(new float[]{1f, pts.get(pts.size() - 1)[1]});
        }
        int n = pts.size();
        if (n < 2) return lut;

        // Pentes des segments et tangentes (Fritsch-Carlson).
        float[] d = new float[n - 1];
        for (int i = 0; i < n - 1; i++) {
            float dx = pts.get(i + 1)[0] - pts.get(i)[0];
            d[i] = dx <= 0f ? 0f : (pts.get(i + 1)[1] - pts.get(i)[1]) / dx;
        }
        float[] m = new float[n];
        m[0] = d[0];
        m[n - 1] = d[n - 2];
        for (int i = 1; i < n - 1; i++) m[i] = (d[i - 1] + d[i]) / 2f;
        for (int i = 0; i < n - 1; i++) {
            if (d[i] <= 0f) {
                m[i] = 0f;
                m[i + 1] = 0f;
            } else {
                float alpha = m[i] / d[i];
                float beta = m[i + 1] / d[i];
                float s = alpha * alpha + beta * beta;
                if (s > 9f) {
                    float tau = 3f / (float) Math.sqrt(s);
                    m[i] = tau * alpha * d[i];
                    m[i + 1] = tau * beta * d[i];
                }
            }
        }

        int seg = 0;
        int previous = 0;
        for (int i = 0; i < 256; i++) {
            float x = i / 255f;
            while (seg < n - 2 && x > pts.get(seg + 1)[0]) seg++;
            float x0 = pts.get(seg)[0], x1 = pts.get(seg + 1)[0];
            float y0 = pts.get(seg)[1], y1 = pts.get(seg + 1)[1];
            float dx = x1 - x0;
            float y;
            if (dx <= 0f) {
                y = y1;
            } else {
                float t = clamp01((x - x0) / dx);
                float t2 = t * t, t3 = t2 * t;
                float h00 = 2f * t3 - 3f * t2 + 1f;
                float h10 = t3 - 2f * t2 + t;
                float h01 = -2f * t3 + 3f * t2;
                float h11 = t3 - t2;
                y = h00 * y0 + h10 * dx * m[seg]
                        + h01 * y1 + h11 * dx * m[seg + 1];
            }
            int v = Math.max(previous, round255(clamp01(y) * 255f));
            lut[i] = v;
            previous = v;
        }
        return lut;
    }

    /** Applique une LUT de courbe à un pixel ; LUT invalide = identité. */
    public static int[] applyCurvePixel(int r, int g, int b, int[] lut) {
        r = clamp255(r); g = clamp255(g); b = clamp255(b);
        if (lut == null || lut.length < 256) return new int[]{r, g, b};
        return new int[]{clamp255(lut[r]), clamp255(lut[g]), clamp255(lut[b])};
    }

    /** Applique une LUT de courbe à un pixel ARGB (alpha conservé). */
    public static int applyCurveArgb(int argb, int[] lut) {
        if (lut == null || lut.length < 256) return argb;
        int[] p = applyCurvePixel((argb >> 16) & 0xFF,
                (argb >> 8) & 0xFF, argb & 0xFF, lut);
        return (argb & 0xFF000000) | (p[0] << 16) | (p[1] << 8) | p[2];
    }

    // ---- 2) Mixeur de couleurs 8 bandes ------------------------------------------

    public static final int BAND_RED = 0;
    public static final int BAND_ORANGE = 1;
    public static final int BAND_YELLOW = 2;
    public static final int BAND_GREEN = 3;
    public static final int BAND_AQUA = 4;
    public static final int BAND_BLUE = 5;
    public static final int BAND_VIOLET = 6;
    public static final int BAND_MAGENTA = 7;
    public static final int BAND_COUNT = 8;

    public static final String[] BAND_NAMES = {
            "Rouge", "Orange", "Jaune", "Vert",
            "Aqua", "Bleu", "Violet", "Magenta"};

    /** Teintes centrales (degrés) des 8 bandes. */
    public static final float[] BAND_CENTERS = {
            0f, 30f, 60f, 120f, 180f, 240f, 270f, 300f};

    /** Indices dans mixer[bande] : teinte, saturation, luminance. */
    public static final int MIX_HUE = 0;
    public static final int MIX_SATURATION = 1;
    public static final int MIX_LUMINANCE = 2;

    /** Décalage de teinte maximal d'une bande, en degrés (curseur ±1). */
    public static final float MAX_HUE_SHIFT_DEG = 30f;

    /** Mixeur neutre : float[8][3] de zéros. */
    public static float[][] neutralMixer() {
        return new float[BAND_COUNT][3];
    }

    /** Vrai si le mixeur est neutre (ou null/incomplet). */
    public static boolean isMixerNeutral(float[][] mixer) {
        if (mixer == null) return true;
        for (float[] band : mixer) {
            if (band == null) continue;
            for (float v : band) if (Math.abs(clampSigned(v)) > 1e-6f) return false;
        }
        return true;
    }

    /**
     * Poids 0..1 d'une bande pour une teinte donnée : chapeaux linéaires
     * entre centres voisins (bouclage magenta -> rouge), somme des poids
     * des 8 bandes = 1, poids 1 au centre exact de la bande.
     */
    public static float bandWeight(float hueDeg, int band) {
        if (band < 0 || band >= BAND_COUNT) return 0f;
        float[] w = bandWeights(hueDeg);
        return w[band];
    }

    private static float[] bandWeights(float hueDeg) {
        float[] w = new float[BAND_COUNT];
        float h = wrapHue(hueDeg);
        for (int i = 0; i < BAND_COUNT; i++) {
            float c0 = BAND_CENTERS[i];
            float c1 = (i + 1 < BAND_COUNT) ? BAND_CENTERS[i + 1] : 360f;
            if (h >= c0 && h < c1) {
                float t = (h - c0) / (c1 - c0);
                w[i] = 1f - t;
                w[(i + 1) % BAND_COUNT] = t;
                return w;
            }
        }
        w[BAND_RED] = 1f;
        return w;
    }

    /**
     * Applique le mixeur 8 bandes à un pixel, en HSV.
     * mixer[bande] = {teinte, saturation, luminance}, chaque curseur
     * -1..1 : teinte ±30° max, saturation x(1+curseur) bornée 0..1,
     * luminance (valeur HSV) x(1+0,6 curseur) bornée 0..1.
     * Les deux bandes voisines de la teinte du pixel sont mélangées
     * selon bandWeight ; l'effet est atténué sur les pixels peu saturés
     * (plein dès saturation >= 0,25, nul sur un gris exact).
     * Mixeur neutre ou pixel gris : identité exacte.
     */
    public static int[] applyMixerPixel(int r, int g, int b, float[][] mixer) {
        r = clamp255(r); g = clamp255(g); b = clamp255(b);
        if (isMixerNeutral(mixer)) return new int[]{r, g, b};
        float[] hsv = rgbToHsv(r, g, b);
        if (hsv[1] <= 1e-6f) return new int[]{r, g, b};

        float[] w = bandWeights(hsv[0]);
        float dHue = 0f, dSat = 0f, dLum = 0f;
        for (int i = 0; i < BAND_COUNT; i++) {
            if (w[i] <= 0f || i >= mixer.length || mixer[i] == null) continue;
            float[] band = mixer[i];
            dHue += w[i] * clampSigned(band.length > MIX_HUE ? band[MIX_HUE] : 0f);
            dSat += w[i] * clampSigned(
                    band.length > MIX_SATURATION ? band[MIX_SATURATION] : 0f);
            dLum += w[i] * clampSigned(
                    band.length > MIX_LUMINANCE ? band[MIX_LUMINANCE] : 0f);
        }
        float strength = clamp01(hsv[1] / 0.25f);
        float hue = hsv[0] + dHue * MAX_HUE_SHIFT_DEG * strength;
        float sat = clamp01(hsv[1] * (1f + dSat * strength));
        float val = clamp01(hsv[2] * (1f + 0.6f * dLum * strength));
        return hsvToRgb(hue, sat, val);
    }

    /** Applique le mixeur à un pixel ARGB (alpha conservé). */
    public static int applyMixerArgb(int argb, float[][] mixer) {
        if (isMixerNeutral(mixer)) return argb;
        int[] p = applyMixerPixel((argb >> 16) & 0xFF,
                (argb >> 8) & 0xFF, argb & 0xFF, mixer);
        return (argb & 0xFF000000) | (p[0] << 16) | (p[1] << 8) | p[2];
    }

    // ---- 3) Étalonnage 3 zones -----------------------------------------------------

    public static final int ZONE_SHADOWS = 0;
    public static final int ZONE_MIDTONES = 1;
    public static final int ZONE_HIGHLIGHTS = 2;
    public static final int ZONE_COUNT = 3;

    public static final String[] ZONE_NAMES = {
            "Ombres", "Tons moyens", "Hautes lumières"};

    /** Indices dans zones[zone] : teinte (degrés), force (0..1). */
    public static final int GRADE_HUE = 0;
    public static final int GRADE_STRENGTH = 1;

    /** Décalage maximal par canal (unités 0..255) à force 1, poids 1. */
    public static final float GRADE_MAX_SHIFT = 56f;

    /** Étalonnage neutre : float[3][2] de zéros (forces nulles). */
    public static float[][] neutralGrading() {
        return new float[ZONE_COUNT][2];
    }

    /** Vrai si toutes les forces sont nulles (ou zones null/incomplet). */
    public static boolean isGradingNeutral(float[][] zones) {
        if (zones == null) return true;
        for (float[] zone : zones) {
            if (zone == null || zone.length <= GRADE_STRENGTH) continue;
            if (clamp01(zone[GRADE_STRENGTH]) > 1e-6f) return false;
        }
        return true;
    }

    /**
     * Poids {ombres, moyens, hautes} pour une luminance 0..1 :
     * polynômes de Bernstein (1-l)², 2l(1-l), l² — somme toujours 1,
     * ombres pleines au noir, hautes pleines au blanc, moyens au pic
     * (0,5) à mi-luminance.
     */
    public static float[] zoneWeights(float luminance01) {
        float l = clamp01(luminance01);
        float inv = 1f - l;
        return new float[]{inv * inv, 2f * l * inv, l * l};
    }

    /** Luminance perceptuelle Rec. 709, normalisée 0..1. */
    public static float luminance01(int r, int g, int b) {
        return (0.2126f * clamp255(r) + 0.7152f * clamp255(g)
                + 0.0722f * clamp255(b)) / 255f;
    }

    /**
     * Applique l'étalonnage 3 zones à un pixel.
     * zones[zone] = {teinte degrés, force 0..1}. Chaque zone pousse la
     * couleur vers sa teinte (décalage centré sur la moyenne des canaux,
     * donc luminance à peu près préservée), pondérée par zoneWeights.
     * Forces toutes nulles : identité exacte.
     */
    public static int[] applyGradingPixel(int r, int g, int b, float[][] zones) {
        r = clamp255(r); g = clamp255(g); b = clamp255(b);
        if (isGradingNeutral(zones)) return new int[]{r, g, b};
        float[] w = zoneWeights(luminance01(r, g, b));
        float dr = 0f, dg = 0f, db = 0f;
        for (int z = 0; z < ZONE_COUNT && z < zones.length; z++) {
            if (zones[z] == null || zones[z].length <= GRADE_STRENGTH) continue;
            float strength = clamp01(zones[z][GRADE_STRENGTH]);
            if (strength <= 0f || w[z] <= 0f) continue;
            int[] tint = hsvToRgb(zones[z][GRADE_HUE], 1f, 1f);
            float mean = (tint[0] + tint[1] + tint[2]) / 3f;
            float k = strength * w[z] * GRADE_MAX_SHIFT / 255f;
            dr += k * (tint[0] - mean);
            dg += k * (tint[1] - mean);
            db += k * (tint[2] - mean);
        }
        return new int[]{round255(r + dr), round255(g + dg), round255(b + db)};
    }

    /** Applique l'étalonnage à un pixel ARGB (alpha conservé). */
    public static int applyGradingArgb(int argb, float[][] zones) {
        if (isGradingNeutral(zones)) return argb;
        int[] p = applyGradingPixel((argb >> 16) & 0xFF,
                (argb >> 8) & 0xFF, argb & 0xFF, zones);
        return (argb & 0xFF000000) | (p[0] << 16) | (p[1] << 8) | p[2];
    }

    /**
     * Chaîne complète courbe -> mixeur -> étalonnage sur un pixel.
     * Chaque étape null/neutre est sautée ; tout neutre = identité exacte.
     */
    public static int[] applyAllPixel(int r, int g, int b,
                                      int[] curveLut, float[][] mixer,
                                      float[][] zones) {
        int[] p = applyCurvePixel(r, g, b, curveLut);
        p = applyMixerPixel(p[0], p[1], p[2], mixer);
        p = applyGradingPixel(p[0], p[1], p[2], zones);
        return p;
    }

    /** Chaîne complète sur un pixel ARGB (alpha conservé). */
    public static int applyAllArgb(int argb, int[] curveLut,
                                   float[][] mixer, float[][] zones) {
        int[] p = applyAllPixel((argb >> 16) & 0xFF, (argb >> 8) & 0xFF,
                argb & 0xFF, curveLut, mixer, zones);
        return (argb & 0xFF000000) | (p[0] << 16) | (p[1] << 8) | p[2];
    }

    // ---- 4) Préréglages ------------------------------------------------------------

    /**
     * Nombre d'ajustements : même ordre que EditLogic.ADJ_* :
     * 0 luminosité, 1 contraste, 2 saturation, 3 température, 4 teinte,
     * 5 exposition, 6 ombres, 7 hautes lumières, 8 netteté,
     * 9 vignettage, 10 gamma, 11 balance des blancs, 12 virage,
     * 13 clarté, 14 vibrance, 15 noirs, 16 blancs, 17 grain, 18 flou.
     * Valeurs -1..1, 0 = neutre (comme EditLogic.adjustMatrix).
     */
    public static final int ADJUST_COUNT = 19;

    // Indices locaux (miroir de EditLogic.ADJ_*, sans dépendance de compilation).
    private static final int A_BRIGHTNESS = 0, A_CONTRAST = 1, A_SATURATION = 2,
            A_TEMPERATURE = 3, A_HUE = 4, A_EXPOSURE = 5, A_SHADOWS = 6,
            A_HIGHLIGHTS = 7, A_SHARPNESS = 8, A_VIGNETTE = 9, A_GAMMA = 10,
            A_WHITE_BALANCE = 11, A_TINT = 12, A_CLARITY = 13, A_VIBRANCE = 14,
            A_BLACKS = 15, A_WHITES = 16, A_GRAIN = 17, A_BLUR = 18;

    public static final String[] PRESET_NAMES = {
            "Naturel", "Paysage vif", "Portrait doux", "Cinéma",
            "Noir profond", "Pastel", "Aube chaude", "Brume froide"};

    private static float[] buildPreset(int index) {
        float[] v = new float[ADJUST_COUNT];
        switch (index) {
            case 0: // Naturel : retouche légère, fidèle
                v[A_EXPOSURE] = 0.05f; v[A_SHADOWS] = 0.08f;
                v[A_HIGHLIGHTS] = -0.05f; v[A_SHARPNESS] = 0.15f;
                v[A_CLARITY] = 0.08f; v[A_VIBRANCE] = 0.12f;
                v[A_WHITES] = 0.05f;
                break;
            case 1: // Paysage vif
                v[A_CONTRAST] = 0.25f; v[A_SATURATION] = 0.35f;
                v[A_EXPOSURE] = 0.08f; v[A_SHADOWS] = 0.15f;
                v[A_HIGHLIGHTS] = -0.20f; v[A_SHARPNESS] = 0.35f;
                v[A_VIGNETTE] = 0.15f; v[A_CLARITY] = 0.30f;
                v[A_VIBRANCE] = 0.40f; v[A_BLACKS] = -0.15f;
                v[A_WHITES] = 0.15f;
                break;
            case 2: // Portrait doux
                v[A_BRIGHTNESS] = 0.08f; v[A_CONTRAST] = -0.12f;
                v[A_SATURATION] = -0.05f; v[A_TEMPERATURE] = 0.12f;
                v[A_EXPOSURE] = 0.10f; v[A_SHADOWS] = 0.25f;
                v[A_HIGHLIGHTS] = -0.15f; v[A_SHARPNESS] = -0.10f;
                v[A_VIGNETTE] = 0.10f; v[A_CLARITY] = -0.20f;
                v[A_VIBRANCE] = 0.08f; v[A_BLACKS] = 0.10f;
                break;
            case 3: // Cinéma
                v[A_CONTRAST] = 0.30f; v[A_SATURATION] = -0.18f;
                v[A_TEMPERATURE] = -0.08f; v[A_TINT] = 0.05f;
                v[A_SHADOWS] = -0.10f; v[A_HIGHLIGHTS] = -0.25f;
                v[A_VIGNETTE] = 0.35f; v[A_GAMMA] = 0.10f;
                v[A_CLARITY] = 0.15f; v[A_VIBRANCE] = -0.05f;
                v[A_BLACKS] = -0.25f; v[A_WHITES] = -0.10f;
                v[A_GRAIN] = 0.18f;
                break;
            case 4: // Noir profond
                v[A_CONTRAST] = 0.45f; v[A_SATURATION] = -1f;
                v[A_SHADOWS] = -0.20f; v[A_HIGHLIGHTS] = 0.10f;
                v[A_SHARPNESS] = 0.25f; v[A_VIGNETTE] = 0.30f;
                v[A_CLARITY] = 0.35f; v[A_BLACKS] = -0.40f;
                v[A_WHITES] = 0.25f; v[A_GRAIN] = 0.12f;
                break;
            case 5: // Pastel
                v[A_BRIGHTNESS] = 0.18f; v[A_CONTRAST] = -0.30f;
                v[A_SATURATION] = -0.25f; v[A_TEMPERATURE] = 0.08f;
                v[A_EXPOSURE] = 0.12f; v[A_SHADOWS] = 0.35f;
                v[A_HIGHLIGHTS] = -0.10f; v[A_VIGNETTE] = -0.05f;
                v[A_GAMMA] = -0.10f; v[A_CLARITY] = -0.25f;
                v[A_VIBRANCE] = -0.10f; v[A_BLACKS] = 0.30f;
                v[A_WHITES] = -0.05f;
                break;
            case 6: // Aube chaude
                v[A_SATURATION] = 0.15f; v[A_TEMPERATURE] = 0.45f;
                v[A_TINT] = 0.10f; v[A_EXPOSURE] = 0.05f;
                v[A_SHADOWS] = 0.10f; v[A_HIGHLIGHTS] = -0.15f;
                v[A_VIBRANCE] = 0.25f; v[A_WHITES] = 0.10f;
                break;
            case 7: // Brume froide
                v[A_BRIGHTNESS] = 0.10f; v[A_CONTRAST] = -0.20f;
                v[A_SATURATION] = -0.30f; v[A_TEMPERATURE] = -0.40f;
                v[A_SHADOWS] = 0.30f; v[A_HIGHLIGHTS] = -0.05f;
                v[A_VIGNETTE] = 0.10f; v[A_CLARITY] = -0.30f;
                v[A_BLACKS] = 0.20f;
                break;
            default:
                break;
        }
        for (int i = 0; i < ADJUST_COUNT; i++) v[i] = clampSigned(v[i]);
        return v;
    }

    public static int presetCount() {
        return PRESET_NAMES.length;
    }

    /** Indice d'un préréglage par nom exact, ou -1. */
    public static int presetIndex(String name) {
        if (name == null) return -1;
        for (int i = 0; i < PRESET_NAMES.length; i++) {
            if (PRESET_NAMES[i].equals(name)) return i;
        }
        return -1;
    }

    /**
     * Copie des 19 valeurs d'un préréglage (ordre EditLogic.ADJ_*,
     * -1..1). Indice invalide -> 19 zéros (neutre).
     */
    public static float[] presetValues(int index) {
        if (index < 0 || index >= PRESET_NAMES.length) {
            return new float[ADJUST_COUNT];
        }
        return buildPreset(index);
    }

    /**
     * Préréglage dosé par une intensité 0..1 depuis le neutre :
     * intensité 0 = 19 zéros exacts, 1 = préréglage complet.
     */
    public static float[] blendPreset(int index, float intensity) {
        float k = clamp01(intensity);
        float[] v = presetValues(index);
        if (k == 1f) return v;
        for (int i = 0; i < ADJUST_COUNT; i++) v[i] = clampSigned(v[i] * k);
        return v;
    }

    /**
     * Mélange deux jeux de 19 ajustements : base + (cible - base) x
     * intensité bornée 0..1. Tableaux courts/null : valeurs manquantes
     * lues comme 0. Intensité 0 rend la base exacte, 1 la cible exacte.
     */
    public static float[] blendAdjustmentValues(float[] base, float[] target,
                                                float intensity) {
        float k = clamp01(intensity);
        float[] out = new float[ADJUST_COUNT];
        for (int i = 0; i < ADJUST_COUNT; i++) {
            float b = (base != null && i < base.length)
                    ? clampSigned(base[i]) : 0f;
            float t = (target != null && i < target.length)
                    ? clampSigned(target[i]) : 0f;
            out[i] = clampSigned(b + (t - b) * k);
        }
        return out;
    }

    // ---- 5) Masques locaux -----------------------------------------------------------

    /**
     * Poids 0..1 d'un masque radial (elliptique si rayons différents).
     * x, y, centerX, centerY normalisés 0..1 ; radiusX/radiusY en unités
     * normalisées ; feather 0..1 = fraction du rayon consacrée au fondu
     * (1 au centre et jusqu'à rayon x (1-feather), 0 au rayon et au-delà,
     * fondu smoothstep entre les deux ; feather 0 = bord franc).
     * Rayon nul/négatif ou coordonnées NaN : poids 0.
     */
    public static float radialMaskWeight(float x, float y,
                                         float centerX, float centerY,
                                         float radiusX, float radiusY,
                                         float feather) {
        if (Float.isNaN(x) || Float.isNaN(y)
                || Float.isNaN(centerX) || Float.isNaN(centerY)) return 0f;
        if (!(radiusX > 0f) || !(radiusY > 0f)) return 0f;
        float dx = (x - centerX) / radiusX;
        float dy = (y - centerY) / radiusY;
        float dist = (float) Math.sqrt(dx * dx + dy * dy);
        float f = clamp01(feather);
        if (f <= 0f) return dist <= 1f ? 1f : 0f;
        return 1f - smoothstep(1f - f, 1f, dist);
    }

    /** Masque radial circulaire (rayon unique, unités normalisées). */
    public static float radialMaskWeight(float x, float y,
                                         float centerX, float centerY,
                                         float radius, float feather) {
        return radialMaskWeight(x, y, centerX, centerY, radius, radius, feather);
    }

    /**
     * Poids 0..1 d'un masque linéaire (dégradé).
     * angleDeg : direction dans laquelle le poids décroît (0 = vers la
     * droite, donc plein à gauche ; 90 = vers le bas, plein en haut ;
     * y normalisé vers le bas). position 0..1 : centre du fondu le long
     * de cette direction (0,5 = milieu). feather 0..1 : largeur du fondu
     * en unités normalisées, centrée sur position ; 0 = bord franc
     * (plein avant position, nul après).
     */
    public static float linearMaskWeight(float x, float y, float angleDeg,
                                         float position, float feather) {
        if (Float.isNaN(x) || Float.isNaN(y) || Float.isNaN(angleDeg)) return 0f;
        double rad = Math.toRadians(wrapHue(angleDeg));
        float p = 0.5f + (float) ((x - 0.5f) * Math.cos(rad)
                + (y - 0.5f) * Math.sin(rad));
        float pos = clamp01(position);
        float f = clamp01(feather);
        if (f <= 0f) return p <= pos ? 1f : 0f;
        return 1f - smoothstep(pos - f / 2f, pos + f / 2f, p);
    }

    /**
     * Mélange un pixel d'origine et sa version ajustée selon un poids de
     * masque : poids 0 = origine exacte, 1 = ajusté exact.
     */
    public static int[] blendPixel(int[] original, int[] adjusted, float weight) {
        float w = clamp01(weight);
        int[] o = normalizePixel(original);
        if (w <= 0f) return o;
        int[] a = normalizePixel(adjusted);
        if (w >= 1f) return a;
        return new int[]{
                round255(o[0] + (a[0] - o[0]) * w),
                round255(o[1] + (a[1] - o[1]) * w),
                round255(o[2] + (a[2] - o[2]) * w)};
    }

    private static int[] normalizePixel(int[] p) {
        if (p == null || p.length < 3) return new int[]{0, 0, 0};
        return new int[]{clamp255(p[0]), clamp255(p[1]), clamp255(p[2])};
    }

    /**
     * Exposition locale : multiplie le pixel par 2^(stops x poids).
     * stops borné -3..3 (diaphragmes), poids borné 0..1.
     * Poids 0 ou stops 0 : identité exacte.
     */
    public static int[] applyLocalExposurePixel(int r, int g, int b,
                                                float weight, float stops) {
        r = clamp255(r); g = clamp255(g); b = clamp255(b);
        float w = clamp01(weight);
        float s = clamp(stops, -3f, 3f);
        if (w <= 0f || s == 0f || Float.isNaN(stops)) return new int[]{r, g, b};
        float factor = (float) Math.pow(2.0, s * w);
        return new int[]{round255(r * factor), round255(g * factor),
                round255(b * factor)};
    }

    /** Exposition locale sur un pixel ARGB (alpha conservé). */
    public static int applyLocalExposureArgb(int argb, float weight, float stops) {
        int[] p = applyLocalExposurePixel((argb >> 16) & 0xFF,
                (argb >> 8) & 0xFF, argb & 0xFF, weight, stops);
        return (argb & 0xFF000000) | (p[0] << 16) | (p[1] << 8) | p[2];
    }

}
