package fr.dartist.supergallery;

import java.util.ArrayList;
import java.util.List;

/**
 * Logique pure du masque pinceau (vague 4, préparation 0.5.0) :
 * traits composés de tampons (stamps) interpolés le long du doigt,
 * plume (feather), accumulation peindre/effacer, grille de poids
 * échantillonnée et facteur d'exposition locale par pixel.
 *
 * C'est le troisième type de masque local de la retouche, après le
 * radial et le linéaire de LightCraftLogic : même convention
 * d'exposition (multiplication par 2^(stops x poids), stops borné
 * -3..3, poids 0..1, identité exacte à poids 0), même plume en
 * fraction du rayon avec fondu smoothstep. La fonction d'exposition
 * est réécrite ici plutôt qu'appelée dans LightCraftLogic pour que
 * ce fichier compile et se teste seul sur JVM ; à l'intégration,
 * l'appelant peut déléguer à LightCraftLogic.applyLocalExposurePixel,
 * les résultats sont identiques.
 *
 * Aucune dépendance Android, Java 8. Fonctions bornées et sûres face
 * aux NaN/infinis : entrée inexploitable = poids 0 / identité,
 * jamais d'exception.
 *
 * Conventions de coordonnées (crucial pour un pinceau rond) :
 * - positions x, y normalisées 0..1 sur l'image affichée/recadrée,
 *   y vers le bas, comme les masques existants et les annotations ;
 * - rayon du pinceau en fraction du PETIT côté de l'image : un
 *   rayon de 0,05 vaut 5 % du petit côté, en x comme en y, donc le
 *   tampon est un cercle à l'écran quelle que soit l'orientation.
 *   La distance est calculée en espace corrigé :
 *   dx = (x - cx) * largeur / petitCôté, dy = (y - cy) * hauteur /
 *   petitCôté ;
 * - plume 0..1 : fraction du rayon consacrée au fondu. Poids plein
 *   jusqu'à rayon x (1 - plume), nul au rayon et au-delà, smoothstep
 *   entre les deux. Plume 0 = bord franc, plume 1 = fondu dès le
 *   centre (poids 1 uniquement au centre exact).
 *
 * Performance : weightAt() coûte O(tampons) par point, à réserver
 * aux tests et aux points isolés. Le rendu doit passer par une
 * grille échantillonnée (sampledWeights, grand côté plafonné) puis
 * sampleWeight() en bilinéaire par pixel : le coût devient
 * O(pixels de grille x tampons + pixels image), et la grille se
 * met en cache tant que les traits ne changent pas (voir PLAN.md).
 */
public final class BrushMaskLogic {

    /** Rayon minimal du pinceau (fraction du petit côté). */
    public static final float MIN_RADIUS = 0.005f;
    /** Rayon maximal du pinceau (fraction du petit côté). */
    public static final float MAX_RADIUS = 0.35f;
    /** Rayon par défaut du curseur Taille. */
    public static final float DEFAULT_RADIUS = 0.06f;
    /** Plume par défaut du curseur Plume. */
    public static final float DEFAULT_FEATHER = 0.5f;
    /** Opacité par défaut d'un trait. */
    public static final float DEFAULT_OPACITY = 1f;
    /** Opacité minimale d'un trait (en dessous, trait invisible). */
    public static final float MIN_OPACITY = 0.05f;

    /**
     * Espacement entre tampons le long d'un trait, en fraction du
     * rayon : 0,35 donne un trait continu sans festons, même avec
     * une plume faible, pour ~3 tampons par rayon parcouru.
     */
    public static final float STAMP_SPACING = 0.35f;
    /** Plafond de tampons générés pour un seul segment de doigt. */
    public static final int MAX_STAMPS_PER_SEGMENT = 512;
    /** Plafond de traits conservés (au-delà, refuser ou fusionner). */
    public static final int MAX_STROKES = 200;
    /** Plafond de tampons total, tous traits (mémoire et rendu). */
    public static final int MAX_STAMPS_TOTAL = 20_000;

    /** Grand côté maximal de la grille de poids échantillonnée. */
    public static final int MAX_GRID_LONG_EDGE = 1024;
    /** Plafond dur de cellules de grille (4 M de float = 16 Mo). */
    public static final int MAX_GRID_CELLS = 4_000_000;

    /** Stops d'exposition locale maximal, comme LightCraftLogic. */
    public static final float MAX_STOPS = 3f;

    private BrushMaskLogic() {
    }

    // ---- Tampons et traits -----------------------------------------------------

    /** Un tampon de pinceau : centre normalisé + rayon + plume. Immuable. */
    public static final class Stamp {
        public final float x;
        public final float y;
        /** Rayon en fraction du petit côté de l'image, borné. */
        public final float radius;
        /** Plume 0..1, fraction du rayon en fondu. */
        public final float feather;

        public Stamp(float x, float y, float radius, float feather) {
            this.x = clamp01(x, 0.5f);
            this.y = clamp01(y, 0.5f);
            this.radius = clampRadius(radius);
            this.feather = clamp01(feather, DEFAULT_FEATHER);
        }
    }

    /**
     * Un trait de doigt : suite ordonnée de tampons, mode peindre ou
     * effacer, opacité propre. Immuable (liste copiée à l'entrée,
     * tableau copié à la sortie) pour pouvoir vivre dans l'état
     * annuler/refaire de l'éditeur sans copie profonde à chaque
     * pushUndo : partager les Stroke entre états est sûr.
     */
    public static final class Stroke {
        public final boolean erase;
        public final float opacity;
        private final Stamp[] stamps;

        public Stroke(List<Stamp> stamps, boolean erase, float opacity) {
            this.erase = erase;
            this.opacity = clampOpacity(opacity);
            if (stamps == null || stamps.isEmpty()) {
                this.stamps = new Stamp[0];
            } else {
                List<Stamp> clean = new ArrayList<>();
                for (Stamp stamp : stamps) {
                    if (stamp != null) clean.add(stamp);
                }
                this.stamps = clean.toArray(new Stamp[0]);
            }
        }

        public int stampCount() {
            return stamps.length;
        }

        /** Copie du tableau de tampons, dans l'ordre du trait. */
        public Stamp[] stamps() {
            return stamps.clone();
        }

        public boolean isEmpty() {
            return stamps.length == 0;
        }
    }

    /** Rayon borné MIN_RADIUS..MAX_RADIUS ; NaN = rayon par défaut. */
    public static float clampRadius(float radius) {
        if (Float.isNaN(radius) || Float.isInfinite(radius)) {
            return DEFAULT_RADIUS;
        }
        return Math.max(MIN_RADIUS, Math.min(MAX_RADIUS, radius));
    }

    /** Opacité bornée MIN_OPACITY..1 ; NaN = 1. */
    public static float clampOpacity(float opacity) {
        if (Float.isNaN(opacity) || Float.isInfinite(opacity)) return 1f;
        return Math.max(MIN_OPACITY, Math.min(1f, opacity));
    }

    /**
     * Tampons à poser entre deux positions du doigt (segment
     * précédent -> courant), bornes incluses, espacés d'au plus
     * STAMP_SPACING x rayon en espace corrigé. Le premier tampon
     * du segment suivant recouvre le dernier du précédent : sans
     * conséquence, l'accumulation en union probabiliste sature
     * proprement. Segment nul (appui sans bouger) : un seul tampon.
     *
     * imageW/imageH servent à corriger l'aspect ; dimensions
     * invalides = image carrée supposée.
     */
    public static List<Stamp> stampsAlongSegment(
            float x0, float y0, float x1, float y1,
            float radius, float feather, int imageW, int imageH) {
        float r = clampRadius(radius);
        float ax = clamp01(x0, 0.5f);
        float ay = clamp01(y0, 0.5f);
        float bx = clamp01(x1, 0.5f);
        float by = clamp01(y1, 0.5f);
        float scaleX = axisScale(imageW, imageH, true);
        float scaleY = axisScale(imageW, imageH, false);
        float dx = (bx - ax) * scaleX;
        float dy = (by - ay) * scaleY;
        float distance = (float) Math.sqrt(dx * dx + dy * dy);
        float step = Math.max(1e-6f, r * STAMP_SPACING);
        int intervals = (int) Math.ceil(distance / step);
        intervals = Math.max(0, Math.min(MAX_STAMPS_PER_SEGMENT - 1, intervals));
        List<Stamp> out = new ArrayList<>(intervals + 1);
        for (int i = 0; i <= intervals; i++) {
            float t = intervals == 0 ? 0f : i / (float) intervals;
            out.add(new Stamp(ax + (bx - ax) * t, ay + (by - ay) * t,
                    r, feather));
        }
        return out;
    }

    /**
     * Réduit une liste de tampons en retirant ceux trop proches du
     * précédent conservé (moins de STAMP_SPACING x rayon), premier
     * et dernier toujours gardés. Utile si l'UI a accumulé un tampon
     * par événement tactile sans interpolation. Liste null/vide :
     * liste vide. Ne modifie pas l'entrée.
     */
    public static List<Stamp> compactStamps(List<Stamp> stamps,
                                            int imageW, int imageH) {
        List<Stamp> out = new ArrayList<>();
        if (stamps == null) return out;
        float scaleX = axisScale(imageW, imageH, true);
        float scaleY = axisScale(imageW, imageH, false);
        Stamp lastKept = null;
        Stamp lastSeen = null;
        for (Stamp stamp : stamps) {
            if (stamp == null) continue;
            lastSeen = stamp;
            if (lastKept == null) {
                out.add(stamp);
                lastKept = stamp;
                continue;
            }
            float dx = (stamp.x - lastKept.x) * scaleX;
            float dy = (stamp.y - lastKept.y) * scaleY;
            float minStep = Math.min(lastKept.radius, stamp.radius)
                    * STAMP_SPACING;
            if (dx * dx + dy * dy >= minStep * minStep) {
                out.add(stamp);
                lastKept = stamp;
            }
        }
        if (lastSeen != null && lastSeen != lastKept) out.add(lastSeen);
        return out;
    }

    // ---- Poids -------------------------------------------------------------------

    /**
     * Poids 0..1 d'un tampon isolé au point normalisé (x, y).
     * Hors image ou coordonnées NaN : 0 (un tampon centré près du
     * bord peut en revanche peindre jusqu'au bord).
     */
    public static float stampWeight(float x, float y, Stamp stamp,
                                    int imageW, int imageH) {
        if (stamp == null || Float.isNaN(x) || Float.isNaN(y)) return 0f;
        float scaleX = axisScale(imageW, imageH, true);
        float scaleY = axisScale(imageW, imageH, false);
        float dx = (x - stamp.x) * scaleX;
        float dy = (y - stamp.y) * scaleY;
        float dist = (float) Math.sqrt(dx * dx + dy * dy);
        float r = stamp.radius;
        if (dist >= r) return 0f;
        float f = stamp.feather;
        if (f <= 0f) return 1f;
        float inner = r * (1f - f);
        if (dist <= inner) return 1f;
        return 1f - smoothstep(inner, r, dist);
    }

    /**
     * Poids du masque au point (x, y) après application des traits
     * dans l'ordre : peindre fait monter le poids en union
     * probabiliste (1 - (1-w)(1-a), jamais au-dessus de 1, pas de
     * bandes aux recouvrements), effacer le fait descendre en
     * proportion (w x (1-a)), a = poids du tampon x opacité du trait.
     * Liste null/vide : 0. Coût O(tampons) : pour un rendu, passer
     * par sampledWeights + sampleWeight.
     */
    public static float weightAt(float x, float y, List<Stroke> strokes,
                                 int imageW, int imageH) {
        if (strokes == null || strokes.isEmpty()
                || Float.isNaN(x) || Float.isNaN(y)) {
            return 0f;
        }
        float weight = 0f;
        for (Stroke stroke : strokes) {
            if (stroke == null || stroke.isEmpty()) continue;
            // Poids du trait seul : union de ses tampons, pour qu'un
            // trait semi-transparent reste homogène là où ses tampons
            // se recouvrent au lieu de foncer par endroits.
            float strokeWeight = 0f;
            for (Stamp stamp : stroke.stamps) {
                float a = stampWeight(x, y, stamp, imageW, imageH);
                if (a > 0f) {
                    strokeWeight = 1f - (1f - strokeWeight) * (1f - a);
                    if (strokeWeight >= 0.9999f) break;
                }
            }
            if (strokeWeight <= 0f) continue;
            float a = strokeWeight * stroke.opacity;
            if (stroke.erase) {
                weight *= (1f - a);
            } else {
                weight = 1f - (1f - weight) * (1f - a);
            }
        }
        return clamp01(weight, 0f);
    }

    /**
     * Dimensions de grille recommandées {largeur, hauteur} pour une
     * image : grand côté plafonné à MAX_GRID_LONG_EDGE, ratio
     * conservé, jamais plus grand que l'image, au moins 1x1.
     * À 1024, la plume la plus fine reste lisse à l'export pleine
     * résolution (le bilinéaire de sampleWeight fait le reste).
     */
    public static int[] gridSizeFor(int imageW, int imageH) {
        if (imageW <= 0 || imageH <= 0) return new int[]{1, 1};
        int longEdge = Math.max(imageW, imageH);
        if (longEdge <= MAX_GRID_LONG_EDGE) return new int[]{imageW, imageH};
        float scale = MAX_GRID_LONG_EDGE / (float) longEdge;
        int gw = Math.max(1, Math.round(imageW * scale));
        int gh = Math.max(1, Math.round(imageH * scale));
        while ((long) gw * gh > MAX_GRID_CELLS) {
            gw = Math.max(1, gw / 2);
            gh = Math.max(1, gh / 2);
        }
        return new int[]{gw, gh};
    }

    /**
     * Grille de poids échantillonnée, ligne par ligne (row-major),
     * évaluée au centre de chaque cellule. Dimensions de grille
     * bornées par MAX_GRID_CELLS (réduites par moitié si besoin :
     * relire la taille réelle via grid.length / gridW côté appelant,
     * ou passer par gridSizeFor qui respecte déjà les plafonds).
     * Traits vides : grille de zéros.
     */
    public static float[] sampledWeights(int gridW, int gridH,
                                         List<Stroke> strokes,
                                         int imageW, int imageH) {
        int gw = Math.max(1, gridW);
        int gh = Math.max(1, gridH);
        while ((long) gw * gh > MAX_GRID_CELLS) {
            gw = Math.max(1, gw / 2);
            gh = Math.max(1, gh / 2);
        }
        float[] grid = new float[gw * gh];
        if (strokes == null || strokes.isEmpty()) return grid;
        for (int gy = 0; gy < gh; gy++) {
            float ny = (gy + 0.5f) / gh;
            for (int gx = 0; gx < gw; gx++) {
                float nx = (gx + 0.5f) / gw;
                grid[gy * gw + gx] = weightAt(nx, ny, strokes, imageW, imageH);
            }
        }
        return grid;
    }

    /**
     * Poids interpolé en bilinéaire dans une grille échantillonnée,
     * au point normalisé (x, y) borné dans l'image. Grille null,
     * trop courte ou dimensions invalides : 0.
     */
    public static float sampleWeight(float[] grid, int gridW, int gridH,
                                     float x, float y) {
        if (grid == null || gridW <= 0 || gridH <= 0
                || grid.length < (long) gridW * gridH
                || Float.isNaN(x) || Float.isNaN(y)) {
            return 0f;
        }
        float gx = clamp01(x, 0f) * gridW - 0.5f;
        float gy = clamp01(y, 0f) * gridH - 0.5f;
        int x0 = (int) Math.floor(gx);
        int y0 = (int) Math.floor(gy);
        float tx = gx - x0;
        float ty = gy - y0;
        int xa = clampInt(x0, 0, gridW - 1);
        int xb = clampInt(x0 + 1, 0, gridW - 1);
        int ya = clampInt(y0, 0, gridH - 1);
        int yb = clampInt(y0 + 1, 0, gridH - 1);
        float top = grid[ya * gridW + xa] * (1f - tx)
                + grid[ya * gridW + xb] * tx;
        float bottom = grid[yb * gridW + xa] * (1f - tx)
                + grid[yb * gridW + xb] * tx;
        return clamp01(top * (1f - ty) + bottom * ty, 0f);
    }

    // ---- Exposition locale ---------------------------------------------------------

    /**
     * Facteur multiplicatif d'exposition pour un poids de masque :
     * 2^(stops x poids), stops borné -3..3, poids borné 0..1.
     * Poids 0, stops 0 ou NaN : exactement 1 (identité).
     */
    public static float exposureFactor(float weight, float stops) {
        float w = clamp01(weight, 0f);
        if (w <= 0f || Float.isNaN(stops) || stops == 0f) return 1f;
        float s = Math.max(-MAX_STOPS, Math.min(MAX_STOPS, stops));
        return (float) Math.pow(2.0, s * w);
    }

    /**
     * Applique l'exposition locale à un pixel (composantes 0..255).
     * Poids 0 ou stops 0 : identité exacte.
     */
    public static int[] applyExposurePixel(int r, int g, int b,
                                           float weight, float stops) {
        r = clamp255(r);
        g = clamp255(g);
        b = clamp255(b);
        float factor = exposureFactor(weight, stops);
        if (factor == 1f) return new int[]{r, g, b};
        return new int[]{round255(r * factor), round255(g * factor),
                round255(b * factor)};
    }

    /** Exposition locale sur un pixel ARGB packé (alpha conservé). */
    public static int applyExposureArgb(int argb, float weight, float stops) {
        float factor = exposureFactor(weight, stops);
        if (factor == 1f) return argb;
        int r = round255(((argb >> 16) & 0xFF) * factor);
        int g = round255(((argb >> 8) & 0xFF) * factor);
        int b = round255((argb & 0xFF) * factor);
        return (argb & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    /**
     * Applique l'exposition locale en place à un tableau de pixels
     * ARGB (largeur x hauteur, row-major), poids lu en bilinéaire
     * dans la grille échantillonnée. Retourne le nombre de pixels
     * dont le poids est non nul (diagnostic/tests). Tableau ou
     * grille inexploitable, stops 0 : aucun pixel touché, retour 0.
     *
     * C'est la boucle à brancher dans EditorActivity.applyLightCraft
     * à la place du calcul radial/linéaire par pixel quand le masque
     * pinceau est actif (voir PLAN.md) ; elle peut aussi s'appliquer
     * après coup sur le tableau déjà extrait par getPixels.
     */
    public static int applyExposureToPixels(int[] argbPixels, int width,
                                            int height, float[] grid,
                                            int gridW, int gridH,
                                            float stops) {
        if (argbPixels == null || width <= 0 || height <= 0
                || argbPixels.length < (long) width * height
                || grid == null || gridW <= 0 || gridH <= 0
                || Float.isNaN(stops) || stops == 0f) {
            return 0;
        }
        int touched = 0;
        for (int y = 0; y < height; y++) {
            float ny = height <= 1 ? 0.5f : y / (float) (height - 1);
            int row = y * width;
            for (int x = 0; x < width; x++) {
                float nx = width <= 1 ? 0.5f : x / (float) (width - 1);
                float weight = sampleWeight(grid, gridW, gridH, nx, ny);
                if (weight <= 0f) continue;
                int i = row + x;
                argbPixels[i] = applyExposureArgb(argbPixels[i], weight, stops);
                touched++;
            }
        }
        return touched;
    }

    /**
     * Alpha 0..255 du voile de prévisualisation du masque (teinte
     * rouge semi-transparente pendant qu'on peint) : plein poids =
     * 140, assez visible sans cacher la photo.
     */
    public static int overlayAlpha(float weight) {
        return Math.round(clamp01(weight, 0f) * 140f);
    }

    // ---- Bornes, compteurs, validation ----------------------------------------------

    /**
     * Rectangle englobant normalisé {gauche, haut, droite, bas} des
     * traits, rayon des tampons inclus, borné dans l'image. Sert à
     * ne redessiner que la zone touchée et à savoir si le masque
     * couvre quelque chose. Aucun trait : {0, 0, 0, 0}.
     */
    public static float[] strokesBounds(List<Stroke> strokes,
                                        int imageW, int imageH) {
        float left = 1f, top = 1f, right = 0f, bottom = 0f;
        boolean any = false;
        if (strokes != null) {
            float scaleX = axisScale(imageW, imageH, true);
            float scaleY = axisScale(imageW, imageH, false);
            for (Stroke stroke : strokes) {
                if (stroke == null) continue;
                for (Stamp stamp : stroke.stamps) {
                    float rx = stamp.radius / scaleX;
                    float ry = stamp.radius / scaleY;
                    left = Math.min(left, stamp.x - rx);
                    right = Math.max(right, stamp.x + rx);
                    top = Math.min(top, stamp.y - ry);
                    bottom = Math.max(bottom, stamp.y + ry);
                    any = true;
                }
            }
        }
        if (!any) return new float[]{0f, 0f, 0f, 0f};
        return new float[]{clamp01(left, 0f), clamp01(top, 0f),
                clamp01(right, 0f), clamp01(bottom, 0f)};
    }

    /** Nombre total de tampons, tous traits confondus. */
    public static int totalStamps(List<Stroke> strokes) {
        int total = 0;
        if (strokes != null) {
            for (Stroke stroke : strokes) {
                if (stroke != null) total += stroke.stampCount();
            }
        }
        return total;
    }

    /** Vrai si aucun trait ne peint quoi que ce soit. */
    public static boolean isEmpty(List<Stroke> strokes) {
        return totalStamps(strokes) == 0;
    }

    /**
     * Copie de la liste des traits (les Stroke immuables sont
     * partagés) : c'est la copie à faire dans State.copy() de
     * l'éditeur pour l'annuler/refaire.
     */
    public static List<Stroke> copyStrokes(List<Stroke> strokes) {
        return strokes == null ? new ArrayList<>() : new ArrayList<>(strokes);
    }

    /**
     * Liste sans le dernier trait (bouton « Annuler le trait »),
     * sans modifier l'entrée. Liste vide/null : liste vide.
     */
    public static List<Stroke> withoutLastStroke(List<Stroke> strokes) {
        List<Stroke> out = copyStrokes(strokes);
        if (!out.isEmpty()) out.remove(out.size() - 1);
        return out;
    }

    /**
     * Estimation mémoire des traits en octets (tampons + traits,
     * ordres de grandeur JVM/Android 64 bits) : à afficher en
     * diagnostic si besoin, et à garder en tête pour l'historique
     * annuler/refaire (60 états partageant les mêmes Stroke ne
     * coûtent que les listes, pas les tampons).
     */
    public static long estimatedBytes(List<Stroke> strokes) {
        long bytes = 64L;
        if (strokes != null) {
            bytes += (long) strokes.size() * 96L;
            bytes += (long) totalStamps(strokes) * 40L;
        }
        return bytes;
    }

    /**
     * Valide un masque pinceau avant rendu. Retourne null si tout
     * est bon (y compris masque vide = aucun effet), sinon un
     * message en français affichable tel quel. Les plafonds
     * protègent le rendu pleine résolution : au-delà, l'UI doit
     * proposer d'effacer des traits plutôt que ralentir en silence.
     */
    public static String validate(List<Stroke> strokes) {
        if (strokes == null || strokes.isEmpty()) return null;
        if (strokes.size() > MAX_STROKES) {
            return "Masque trop complexe : effacez quelques traits "
                    + "(maximum " + MAX_STROKES + " traits).";
        }
        if (totalStamps(strokes) > MAX_STAMPS_TOTAL) {
            return "Masque trop complexe : effacez quelques traits "
                    + "pour pouvoir enregistrer.";
        }
        return null;
    }

    // ---- Petits utilitaires -----------------------------------------------------------

    /**
     * Facteur d'échelle d'un axe : dimension / petit côté, >= 1.
     * Dimensions invalides : 1 (image carrée supposée).
     */
    private static float axisScale(int imageW, int imageH, boolean xAxis) {
        if (imageW <= 0 || imageH <= 0) return 1f;
        int small = Math.min(imageW, imageH);
        return (xAxis ? imageW : imageH) / (float) small;
    }

    /** Interpolation douce 0..1, même formule que LightCraftLogic. */
    public static float smoothstep(float edge0, float edge1, float x) {
        if (Float.isNaN(x)) return 0f;
        if (edge1 <= edge0) return x < edge0 ? 0f : 1f;
        float t = clamp01((x - edge0) / (edge1 - edge0), 0f);
        return t * t * (3f - 2f * t);
    }

    private static float clamp01(float value, float nanValue) {
        if (Float.isNaN(value)) return nanValue;
        return Math.max(0f, Math.min(1f, value));
    }

    private static int clampInt(int value, int min, int max) {
        if (max < min) return min;
        return Math.max(min, Math.min(max, value));
    }

    private static int clamp255(int value) {
        return value < 0 ? 0 : Math.min(255, value);
    }

    private static int round255(float value) {
        if (Float.isNaN(value)) return 0;
        return clamp255(Math.round(value));
    }
}
