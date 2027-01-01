package fr.dartist.supergallery;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Logique pure des collages photo (vague 4, préparation 0.5.0) :
 * grilles de 2 à 9 photos, rectangles des cellules avec bordure
 * extérieure et espacement, recadrage « cover » centré (ou sur un
 * point focal), taille du canevas d'export, palette de bordures,
 * permutation des photos et validation.
 *
 * Aucune dépendance Android : testable sur une JVM ordinaire, comme
 * VideoEditLogic et LightCraftLogic. Java 8 (build.sh compile en
 * -source 8). Toutes les fonctions sont bornées et sûres face aux
 * NaN/infinis et aux dimensions absurdes : en cas d'entrée
 * inexploitable, elles retournent une valeur neutre documentée
 * (tableau vide, layout par défaut, message d'erreur), jamais
 * d'exception.
 *
 * Conventions :
 * - un layout est une liste de cellules en coordonnées normalisées
 *   {x, y, largeur, hauteur} dans le canevas, y vers le bas,
 *   qui pavent exactement le carré unité (ni trou, ni recouvrement) ;
 * - les rectangles pixels sont {x, y, largeur, hauteur}, bord droit
 *   et bord bas exclusifs, toujours dans le canevas ;
 * - la bordure extérieure (outerBorderPx) entoure le collage,
 *   l'espacement (gutterPx) sépare les cellules voisines : chaque
 *   cellule est rentrée de gutterPx/2 sur ses seuls côtés
 *   intérieurs, donc deux voisines sont séparées de gutterPx et le
 *   pourtour vaut exactement outerBorderPx ;
 * - les couleurs sont des ARGB packés (alpha toujours FF).
 */
public final class CollageLogic {

    /** Nombre minimal de photos d'un collage. */
    public static final int MIN_PHOTOS = 2;
    /** Nombre maximal de photos d'un collage. */
    public static final int MAX_PHOTOS = 9;

    /** Bordure par défaut, en fraction du petit côté du canevas. */
    public static final float DEFAULT_BORDER_FRACTION = 0.012f;
    /** Bordure maximale proposée par le curseur (fraction du petit côté). */
    public static final float MAX_BORDER_FRACTION = 0.08f;

    /** Grand côté d'export par défaut (px) : ~23 Mo en ARGB pour un carré. */
    public static final int DEFAULT_EXPORT_LONG_EDGE = 2400;
    /** Plafond dur du grand côté d'export, quelle que soit la demande. */
    public static final int MAX_EXPORT_LONG_EDGE = 4096;
    /** Plafond dur de pixels d'export (16 Mpx = 64 Mo en ARGB). */
    public static final long MAX_EXPORT_PIXELS = 16_000_000L;

    /** Zoom maximal d'une photo dans sa case (0.7.3, pincement). */
    public static final float MAX_CELL_ZOOM = 5f;
    /** Zoom du double tap (0.7.3). */
    public static final float DOUBLE_TAP_ZOOM = 2.5f;

    /** Ratios de canevas proposés, dans l'ordre des pastilles de l'écran. */
    public static final String[] RATIO_LABELS = {
            "1:1", "4:5", "3:4", "9:16", "16:9", "3:2", "2:3"};
    /** Ratios largeur/hauteur correspondants, même ordre. */
    public static final float[] RATIO_VALUES = {
            1f, 4f / 5f, 3f / 4f, 9f / 16f, 16f / 9f, 3f / 2f, 2f / 3f};

    /** Couleurs de bordure proposées (ARGB), dans l'ordre des pastilles. */
    public static final int[] BORDER_COLORS = {
            0xFFFFFFFF, // blanc
            0xFF000000, // noir
            0xFF101014, // fond sombre de l'appli
            0xFFF2EDE4, // crème
            0xFF7C4DFF, // violet (accent historique)
            0xFF64D2FF, // cyan
            0xFFFF4D8D, // rose
            0xFF30D158, // vert
    };
    /** Noms français des couleurs de bordure, même ordre. */
    public static final String[] BORDER_COLOR_NAMES = {
            "Blanc", "Noir", "Sombre", "Crème",
            "Violet", "Cyan", "Rose", "Vert"};

    private CollageLogic() {
    }

    // ---- Layouts -------------------------------------------------------------

    /**
     * Une grille de collage : cellules normalisées qui pavent le
     * carré unité. Immuable (copies défensives à l'entrée et à la
     * sortie). {@code rows}/{@code cols} valent -1 quand la grille
     * n'est pas un quadrillage régulier (ex. 1 grande + 2 petites).
     */
    public static final class Layout {
        public final String id;
        public final String label;
        public final int rows;
        public final int cols;
        private final float[][] cells;

        private Layout(String id, String label, int rows, int cols,
                       float[][] cells) {
            this.id = id;
            this.label = label;
            this.rows = rows;
            this.cols = cols;
            this.cells = deepCopy(cells);
        }

        /** Nombre de cellules (= nombre de photos). */
        public int count() {
            return cells.length;
        }

        /** Copie des cellules normalisées {x, y, largeur, hauteur}. */
        public float[][] normalizedCells() {
            return deepCopy(cells);
        }
    }

    private static float[][] deepCopy(float[][] cells) {
        if (cells == null) return new float[0][];
        float[][] copy = new float[cells.length][];
        for (int i = 0; i < cells.length; i++) {
            copy[i] = cells[i] == null ? new float[4] : cells[i].clone();
        }
        return copy;
    }

    /** Vrai si le nombre de photos permet un collage (2..9). */
    public static boolean isValidCount(int count) {
        return count >= MIN_PHOTOS && count <= MAX_PHOTOS;
    }

    /** Borne un nombre de photos dans 2..9. */
    public static int clampCount(int count) {
        return Math.max(MIN_PHOTOS, Math.min(MAX_PHOTOS, count));
    }

    /**
     * Grilles proposées pour ce nombre de photos, la première étant
     * celle par défaut (la plus équilibrée). Nombre hors 2..9 :
     * liste vide. La liste retournée est une copie modifiable,
     * les Layout eux-mêmes sont immuables et partagés.
     */
    public static List<Layout> layoutsFor(int count) {
        List<Layout> out = new ArrayList<>();
        if (!isValidCount(count)) return out;
        for (Layout layout : ALL_LAYOUTS) {
            if (layout.count() == count) out.add(layout);
        }
        return out;
    }

    /** Grille par défaut pour ce nombre (borné dans 2..9). */
    public static Layout defaultLayout(int count) {
        List<Layout> layouts = layoutsFor(clampCount(count));
        return layouts.get(0);
    }

    /**
     * Grille par identifiant pour ce nombre de photos ; identifiant
     * inconnu, null ou d'un autre nombre : grille par défaut.
     */
    public static Layout layoutById(int count, String id) {
        if (id != null) {
            for (Layout layout : layoutsFor(count)) {
                if (layout.id.equals(id)) return layout;
            }
        }
        return defaultLayout(count);
    }

    /** Cellules d'un quadrillage régulier lignes x colonnes. */
    private static float[][] gridCells(int rows, int cols) {
        float[][] cells = new float[rows * cols][4];
        int i = 0;
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                cells[i++] = new float[]{
                        c / (float) cols, r / (float) rows,
                        1f / cols, 1f / rows};
            }
        }
        return cells;
    }

    /**
     * Cellules par rangées : perRow[r] cellules de même largeur dans
     * la rangée r, rangées de même hauteur. Ex. {1, 2} = une grande
     * en haut, deux en bas. Ordre de lecture (haut-gauche d'abord).
     */
    private static float[][] rowCells(int... perRow) {
        int total = 0;
        for (int n : perRow) total += n;
        float[][] cells = new float[total][4];
        int i = 0;
        for (int r = 0; r < perRow.length; r++) {
            int n = perRow[r];
            for (int c = 0; c < n; c++) {
                cells[i++] = new float[]{
                        c / (float) n, r / (float) perRow.length,
                        1f / n, 1f / perRow.length};
            }
        }
        return cells;
    }

    /**
     * Cellules par colonnes : perCol[c] cellules de même hauteur
     * dans la colonne c, colonnes de même largeur. Ex. {1, 2} = une
     * grande à gauche, deux empilées à droite. Ordre par colonne
     * (toute la colonne de gauche, puis la suivante) : c'est l'ordre
     * dans lequel les photos choisies se placent.
     */
    private static float[][] colCells(int... perCol) {
        int total = 0;
        for (int n : perCol) total += n;
        float[][] cells = new float[total][4];
        int i = 0;
        for (int c = 0; c < perCol.length; c++) {
            int n = perCol[c];
            for (int r = 0; r < n; r++) {
                cells[i++] = new float[]{
                        c / (float) perCol.length, r / (float) n,
                        1f / perCol.length, 1f / n};
            }
        }
        return cells;
    }

    private static Layout grid(String id, String label, int rows, int cols) {
        return new Layout(id, label, rows, cols, gridCells(rows, cols));
    }

    private static Layout rows(String id, String label, int... perRow) {
        return new Layout(id, label, perRow.length, -1, rowCells(perRow));
    }

    private static Layout cols(String id, String label, int... perCol) {
        return new Layout(id, label, -1, perCol.length, colCells(perCol));
    }

    /**
     * Catalogue des grilles 2..9. Première de chaque nombre = défaut,
     * choisie équilibrée pour un canevas carré ou portrait (usage
     * principal : partage). Les variantes « bande » (1×N / N×1) ne
     * sont proposées que jusqu'à 4 : au-delà les cellules deviennent
     * des lanières illisibles.
     */
    private static final Layout[] ALL_LAYOUTS = {
            // 2 photos
            grid("2-cote", "Côte à côte", 1, 2),
            grid("2-empile", "Empilées", 2, 1),
            // 3 photos
            rows("3-haut", "1 + 2", 1, 2),
            rows("3-bas", "2 + 1", 2, 1),
            cols("3-gauche", "Grande à gauche", 1, 2),
            cols("3-droite", "Grande à droite", 2, 1),
            grid("3-bande-h", "Bande horizontale", 1, 3),
            grid("3-bande-v", "Bande verticale", 3, 1),
            // 4 photos
            grid("4-carre", "2 × 2", 2, 2),
            rows("4-haut", "1 + 3", 1, 3),
            rows("4-bas", "3 + 1", 3, 1),
            cols("4-gauche", "Grande à gauche", 1, 3),
            cols("4-droite", "Grande à droite", 3, 1),
            grid("4-bande-h", "Bande horizontale", 1, 4),
            grid("4-bande-v", "Bande verticale", 4, 1),
            // 5 photos
            rows("5-2-3", "2 + 3", 2, 3),
            rows("5-3-2", "3 + 2", 3, 2),
            cols("5-gauche", "Grande à gauche", 1, 4),
            rows("5-haut", "1 + 2 + 2", 1, 2, 2),
            rows("5-bas", "2 + 2 + 1", 2, 2, 1),
            // 6 photos
            grid("6-3x2", "3 × 2", 3, 2),
            grid("6-2x3", "2 × 3", 2, 3),
            rows("6-1-2-3", "1 + 2 + 3", 1, 2, 3),
            rows("6-3-2-1", "3 + 2 + 1", 3, 2, 1),
            cols("6-gauche", "Grande à gauche", 1, 5),
            // 7 photos
            rows("7-2-2-3", "2 + 2 + 3", 2, 2, 3),
            rows("7-3-2-2", "3 + 2 + 2", 3, 2, 2),
            rows("7-1-3-3", "1 + 3 + 3", 1, 3, 3),
            rows("7-3-3-1", "3 + 3 + 1", 3, 3, 1),
            cols("7-3-4", "3 + 4 en colonnes", 3, 4),
            // 8 photos
            grid("8-4x2", "4 × 2", 4, 2),
            grid("8-2x4", "2 × 4", 2, 4),
            rows("8-3-2-3", "3 + 2 + 3", 3, 2, 3),
            rows("8-2-3-3", "2 + 3 + 3", 2, 3, 3),
            rows("8-3-3-2", "3 + 3 + 2", 3, 3, 2),
            // 9 photos
            grid("9-carre", "3 × 3", 3, 3),
            rows("9-2-3-4", "2 + 3 + 4", 2, 3, 4),
            rows("9-4-3-2", "4 + 3 + 2", 4, 3, 2),
            cols("9-4-5", "4 + 5 en colonnes", 4, 5),
    };

    // ---- Rectangles des cellules ----------------------------------------------

    /**
     * Rectangles pixels {x, y, largeur, hauteur} des cellules dans un
     * canevas canvasW x canvasH, avec la même valeur pour la bordure
     * extérieure et l'espacement entre cellules.
     * Voir {@link #cellRects(Layout, int, int, int, int)}.
     */
    public static int[][] cellRects(Layout layout, int canvasW, int canvasH,
                                    int borderPx) {
        return cellRects(layout, canvasW, canvasH, borderPx, borderPx);
    }

    /**
     * Rectangles pixels des cellules, bordure extérieure et
     * espacement séparés.
     *
     * Garanties (canevas exploitable) : chaque rectangle est dans le
     * canevas, largeur et hauteur >= 1, aucun recouvrement entre
     * cellules, pourtour = outerBorderPx, écart entre voisines =
     * gutterPx (à 1 px d'arrondi près). Les bords sont arrondis
     * indépendamment (gauche/droite, haut/bas) pour que les cellules
     * voisines se touchent exactement quand gutterPx = 0, sans trou
     * ni double trait.
     *
     * Bordures négatives traitées comme 0 ; bordures démesurées
     * bornées pour laisser au moins 1 px par cellule sur chaque axe
     * concerné. Layout null ou canevas trop petit pour loger les
     * cellules (>= 1 px chacune) : tableau vide, l'appelant doit
     * refuser de dessiner (voir validate).
     */
    public static int[][] cellRects(Layout layout, int canvasW, int canvasH,
                                    int outerBorderPx, int gutterPx) {
        if (layout == null || canvasW <= 0 || canvasH <= 0) {
            return new int[0][];
        }
        float[][] cells = layout.cells;
        // Nombre maximal de cellules sur chaque axe, pour borner les
        // bordures : il faut innerW >= colonnes max, idem en hauteur.
        int maxCols = 1;
        int maxRows = 1;
        for (float[] cell : cells) {
            if (cell[2] > 0f) maxCols = Math.max(maxCols, Math.round(1f / cell[2]));
            if (cell[3] > 0f) maxRows = Math.max(maxRows, Math.round(1f / cell[3]));
        }
        if (canvasW < maxCols || canvasH < maxRows) return new int[0][];

        int outer = Math.max(0, outerBorderPx);
        int gutter = Math.max(0, gutterPx);
        // La bordure extérieure ne doit pas manger les cellules.
        outer = Math.min(outer, (canvasW - maxCols) / 2);
        outer = Math.min(outer, (canvasH - maxRows) / 2);
        outer = Math.max(0, outer);
        int innerW = canvasW - 2 * outer;
        int innerH = canvasH - 2 * outer;
        // L'espacement non plus : au pire, il retombe à ce qui laisse
        // 1 px à la cellule la plus étroite de chaque axe.
        gutter = Math.min(gutter, maxGutter(cells, innerW, true));
        gutter = Math.min(gutter, maxGutter(cells, innerH, false));
        gutter = Math.max(0, gutter);

        int[][] rects = new int[cells.length][4];
        for (int i = 0; i < cells.length; i++) {
            float[] cell = cells[i];
            // Bords bruts dans la zone intérieure, arrondis par bord.
            int left = outer + Math.round(cell[0] * innerW);
            int right = outer + Math.round((cell[0] + cell[2]) * innerW);
            int top = outer + Math.round(cell[1] * innerH);
            int bottom = outer + Math.round((cell[1] + cell[3]) * innerH);
            // Rentrer de gutter/2 sur les seuls côtés intérieurs.
            // gutter impair : le côté gauche/haut prend le pixel en
            // trop, l'écart total entre voisines vaut gutter.
            int insetLeft = cell[0] <= 0f ? 0 : (gutter + 1) / 2;
            int insetRight = cell[0] + cell[2] >= 1f ? 0 : gutter / 2;
            int insetTop = cell[1] <= 0f ? 0 : (gutter + 1) / 2;
            int insetBottom = cell[1] + cell[3] >= 1f ? 0 : gutter / 2;
            left += insetLeft;
            right -= insetRight;
            top += insetTop;
            bottom -= insetBottom;
            // Filet de sécurité : jamais de rectangle vide ou hors cadre.
            left = clampInt(left, 0, canvasW - 1);
            top = clampInt(top, 0, canvasH - 1);
            right = clampInt(right, left + 1, canvasW);
            bottom = clampInt(bottom, top + 1, canvasH);
            rects[i] = new int[]{left, top, right - left, bottom - top};
        }
        return rects;
    }

    /** Plus grand espacement laissant >= 1 px à chaque cellule sur un axe. */
    private static int maxGutter(float[][] cells, int innerSize, boolean xAxis) {
        int max = Integer.MAX_VALUE;
        for (float[] cell : cells) {
            float start = xAxis ? cell[0] : cell[1];
            float size = xAxis ? cell[2] : cell[3];
            int rawPx = Math.round(size * innerSize);
            boolean touchesStart = start <= 0f;
            boolean touchesEnd = start + size >= 1f;
            // Une cellule intérieure perd gutter px (gutter/2 des deux
            // côtés), une cellule de bord en perd gutter/2.
            int allowed;
            if (touchesStart && touchesEnd) {
                allowed = Integer.MAX_VALUE;
            } else if (touchesStart || touchesEnd) {
                allowed = 2 * Math.max(0, rawPx - 1);
            } else {
                allowed = Math.max(0, rawPx - 1);
            }
            max = Math.min(max, allowed);
        }
        return max == Integer.MAX_VALUE ? innerSize : max;
    }

    /**
     * Index de la cellule contenant le point (x, y) en pixels du
     * canevas, ou -1 si le point tombe sur une bordure, un
     * espacement ou hors canevas. Sert au toucher : sélectionner une
     * cellule, puis une autre pour les échanger.
     */
    public static int cellAt(Layout layout, int canvasW, int canvasH,
                             int outerBorderPx, int gutterPx, int x, int y) {
        int[][] rects = cellRects(layout, canvasW, canvasH,
                outerBorderPx, gutterPx);
        for (int i = 0; i < rects.length; i++) {
            int[] r = rects[i];
            if (x >= r[0] && x < r[0] + r[2]
                    && y >= r[1] && y < r[1] + r[3]) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Bordure en pixels pour une fraction du petit côté du canevas
     * (curseur de l'écran) : fraction bornée 0..MAX_BORDER_FRACTION,
     * NaN traitée comme la valeur par défaut.
     */
    public static int borderPx(float fraction, int canvasW, int canvasH) {
        float f = Float.isNaN(fraction) ? DEFAULT_BORDER_FRACTION : fraction;
        f = Math.max(0f, Math.min(MAX_BORDER_FRACTION, f));
        int smallSide = Math.max(0, Math.min(canvasW, canvasH));
        return Math.round(f * smallSide);
    }

    /** Index de couleur de bordure borné ; hors plage = blanc (0). */
    public static int clampBorderColorIndex(int index) {
        return index < 0 || index >= BORDER_COLORS.length ? 0 : index;
    }

    // ---- Taille du canevas ------------------------------------------------------

    /**
     * Taille d'export {largeur, hauteur} pour un ratio largeur/hauteur
     * et un grand côté demandé, bornée par MAX_EXPORT_LONG_EDGE et
     * MAX_EXPORT_PIXELS. Ratio NaN/infini ou hors 0,25..4 : ramené
     * dans la plage (NaN = carré). Grand côté demandé borné
     * 256..MAX_EXPORT_LONG_EDGE.
     */
    public static int[] exportSize(float ratio, int longEdge) {
        float r = ratio;
        if (Float.isNaN(r) || Float.isInfinite(r) || r <= 0f) r = 1f;
        r = Math.max(0.25f, Math.min(4f, r));
        int edge = Math.max(256, Math.min(MAX_EXPORT_LONG_EDGE, longEdge));
        int w;
        int h;
        if (r >= 1f) {
            w = edge;
            h = Math.max(1, Math.round(edge / r));
        } else {
            h = edge;
            w = Math.max(1, Math.round(edge * r));
        }
        long pixels = (long) w * h;
        if (pixels > MAX_EXPORT_PIXELS) {
            double scale = Math.sqrt((double) MAX_EXPORT_PIXELS / pixels);
            w = Math.max(1, (int) Math.floor(w * scale));
            h = Math.max(1, (int) Math.floor(h * scale));
        }
        return new int[]{w, h};
    }

    /** Ratio d'un index de RATIO_VALUES ; index invalide = carré (1). */
    public static float ratioAt(int index) {
        return index < 0 || index >= RATIO_VALUES.length
                ? 1f : RATIO_VALUES[index];
    }

    /** Octets d'un bitmap ARGB de cette taille (estimation mémoire). */
    public static long argbBytes(int width, int height) {
        if (width <= 0 || height <= 0) return 0L;
        return (long) width * height * 4L;
    }

    // ---- Remplissage des cellules ----------------------------------------------

    /**
     * Rectangle source {x, y, largeur, hauteur} à découper dans une
     * photo pour remplir une cellule sans déformation (cover),
     * centré. Dimensions source ou cellule invalides : {0, 0, 0, 0}.
     */
    public static int[] coverSourceRect(int srcW, int srcH,
                                        int cellW, int cellH) {
        return coverSourceRect(srcW, srcH, cellW, cellH, 0.5f, 0.5f);
    }

    /**
     * Cover avec point focal normalisé (0..1, borné, NaN = centre) :
     * le rectangle découpé garde le ratio de la cellule et reste
     * dans la photo, aussi près du point focal que possible. Permet
     * plus tard de glisser la photo dans sa cellule sans changer la
     * logique.
     */
    public static int[] coverSourceRect(int srcW, int srcH,
                                        int cellW, int cellH,
                                        float focusX, float focusY) {
        if (srcW <= 0 || srcH <= 0 || cellW <= 0 || cellH <= 0) {
            return new int[]{0, 0, 0, 0};
        }
        float cellRatio = cellW / (float) cellH;
        int cropW;
        int cropH;
        if (srcW / (float) srcH > cellRatio) {
            // Photo plus large que la cellule : on coupe les côtés.
            cropH = srcH;
            cropW = Math.max(1, Math.round(srcH * cellRatio));
        } else {
            cropW = srcW;
            cropH = Math.max(1, Math.round(srcW / cellRatio));
        }
        cropW = Math.min(cropW, srcW);
        cropH = Math.min(cropH, srcH);
        float fx = clamp01(focusX, 0.5f);
        float fy = clamp01(focusY, 0.5f);
        int x = Math.round(fx * srcW - cropW / 2f);
        int y = Math.round(fy * srcH - cropH / 2f);
        x = clampInt(x, 0, srcW - cropW);
        y = clampInt(y, 0, srcH - cropH);
        return new int[]{x, y, cropW, cropH};
    }

    /**
     * Rectangle de destination {x, y, largeur, hauteur} pour poser
     * une photo entière dans une cellule sans la couper (contain),
     * centré dans la cellule {cellX, cellY, cellW, cellH}. Non
     * utilisé par le collage v1 (cover partout), fourni pour un
     * éventuel mode « photo entière » sur fond de bordure.
     */
    public static int[] containDestRect(int srcW, int srcH,
                                        int cellX, int cellY,
                                        int cellW, int cellH) {
        if (srcW <= 0 || srcH <= 0 || cellW <= 0 || cellH <= 0) {
            return new int[]{cellX, cellY, 0, 0};
        }
        float scale = Math.min(cellW / (float) srcW, cellH / (float) srcH);
        int w = Math.max(1, Math.round(srcW * scale));
        int h = Math.max(1, Math.round(srcH * scale));
        w = Math.min(w, cellW);
        h = Math.min(h, cellH);
        return new int[]{cellX + (cellW - w) / 2, cellY + (cellH - h) / 2, w, h};
    }

    // ---- Zoom et déplacement dans une case (0.7.3) -------------------------------
    //
    // État par photo : zoom >= 1 (1 = cover plein cadre) et centre du
    // recadrage en coordonnées normalisées de la photo (0..1). Le
    // rectangle source fait cover/zoom, toujours entièrement dans la
    // photo : aucun vide dans la case, à l'aperçu comme à l'export
    // (même fonction, seules les dimensions source/cellule changent).

    /** Zoom borné 1..MAX_CELL_ZOOM ; NaN/infini = 1. */
    public static float clampZoom(float zoom) {
        if (Float.isNaN(zoom) || Float.isInfinite(zoom)) return 1f;
        return Math.max(1f, Math.min(MAX_CELL_ZOOM, zoom));
    }

    /**
     * Centre borné pour que le recadrage zoomé reste dans la photo.
     * Retourne {centreX, centreY} normalisés ; entrées invalides :
     * centre {0.5, 0.5}.
     */
    public static float[] clampCenter(int srcW, int srcH, int cellW, int cellH,
                                      float zoom, float centerX, float centerY) {
        if (srcW <= 0 || srcH <= 0 || cellW <= 0 || cellH <= 0) {
            return new float[]{0.5f, 0.5f};
        }
        int[] base = coverSourceRect(srcW, srcH, cellW, cellH);
        float z = clampZoom(zoom);
        float halfW = base[2] / z / 2f / srcW;
        float halfH = base[3] / z / 2f / srcH;
        float cx = clamp01(centerX, 0.5f);
        float cy = clamp01(centerY, 0.5f);
        cx = Math.max(halfW, Math.min(1f - halfW, cx));
        cy = Math.max(halfH, Math.min(1f - halfH, cy));
        return new float[]{cx, cy};
    }

    /**
     * Rectangle source {x, y, largeur, hauteur} d'une photo zoomée
     * (zoom, centre normalisé) dans sa cellule : cover divisé par le
     * zoom, borné dans la photo. Zoom 1 centre 0.5/0.5 = cover centré.
     */
    public static int[] transformedSourceRect(int srcW, int srcH,
                                              int cellW, int cellH,
                                              float zoom,
                                              float centerX, float centerY) {
        if (srcW <= 0 || srcH <= 0 || cellW <= 0 || cellH <= 0) {
            return new int[]{0, 0, 0, 0};
        }
        int[] base = coverSourceRect(srcW, srcH, cellW, cellH);
        float z = clampZoom(zoom);
        int cropW = Math.max(1, Math.round(base[2] / z));
        int cropH = Math.max(1, Math.round(base[3] / z));
        cropW = Math.min(cropW, srcW);
        cropH = Math.min(cropH, srcH);
        float[] center = clampCenter(srcW, srcH, cellW, cellH, z,
                centerX, centerY);
        int x = clampInt(Math.round(center[0] * srcW - cropW / 2f),
                0, srcW - cropW);
        int y = clampInt(Math.round(center[1] * srcH - cropH / 2f),
                0, srcH - cropH);
        return new int[]{x, y, cropW, cropH};
    }

    /**
     * Déplacement au doigt : glisser de (dxPx, dyPx) pixels d'écran
     * dans la case déplace la photo dans le même sens (le centre du
     * recadrage part en sens inverse), borné sans vide. Retourne le
     * nouveau centre {x, y} normalisé.
     */
    public static float[] pannedCenter(int srcW, int srcH, int cellW, int cellH,
                                       float zoom, float centerX, float centerY,
                                       float dxPx, float dyPx) {
        if (srcW <= 0 || srcH <= 0 || cellW <= 0 || cellH <= 0
                || Float.isNaN(dxPx) || Float.isNaN(dyPx)) {
            return clampCenter(srcW, srcH, cellW, cellH, zoom,
                    centerX, centerY);
        }
        int[] crop = transformedSourceRect(srcW, srcH, cellW, cellH, zoom,
                centerX, centerY);
        // Pixels d'écran par pixel source, sur chaque axe.
        float scaleX = cellW / (float) Math.max(1, crop[2]);
        float scaleY = cellH / (float) Math.max(1, crop[3]);
        float cx = clamp01(centerX, 0.5f) - dxPx / scaleX / srcW;
        float cy = clamp01(centerY, 0.5f) - dyPx / scaleY / srcH;
        return clampCenter(srcW, srcH, cellW, cellH, zoom, cx, cy);
    }

    /**
     * Pincement : nouveau zoom = zoom de départ x facteur (distance
     * entre doigts / distance de départ), centré sur le point focal
     * (focalXPx, focalYPx dans la case) : le point de la photo sous
     * les doigts y reste, borné sans vide. Retourne
     * {zoom, centreX, centreY}.
     */
    public static float[] pinchedTransform(int srcW, int srcH,
                                           int cellW, int cellH,
                                           float startZoom,
                                           float startCenterX,
                                           float startCenterY,
                                           float factor,
                                           float focalXPx, float focalYPx) {
        float z0 = clampZoom(startZoom);
        if (srcW <= 0 || srcH <= 0 || cellW <= 0 || cellH <= 0
                || Float.isNaN(factor) || factor <= 0f) {
            float[] c = clampCenter(srcW, srcH, cellW, cellH, z0,
                    startCenterX, startCenterY);
            return new float[]{z0, c[0], c[1]};
        }
        float z = clampZoom(z0 * factor);
        int[] crop0 = transformedSourceRect(srcW, srcH, cellW, cellH, z0,
                startCenterX, startCenterY);
        float fx = Math.max(0f, Math.min(cellW, focalXPx)) / cellW;
        float fy = Math.max(0f, Math.min(cellH, focalYPx)) / cellH;
        // Point source sous le focal avant pincement (normalisé).
        float px = (crop0[0] + fx * crop0[2]) / (float) srcW;
        float py = (crop0[1] + fy * crop0[3]) / (float) srcH;
        int[] base = coverSourceRect(srcW, srcH, cellW, cellH);
        float cropWn = base[2] / z / srcW;
        float cropHn = base[3] / z / srcH;
        float cx = px - (fx - 0.5f) * cropWn;
        float cy = py - (fy - 0.5f) * cropHn;
        float[] center = clampCenter(srcW, srcH, cellW, cellH, z, cx, cy);
        return new float[]{z, center[0], center[1]};
    }

    /**
     * Double tap : zoomé -> retour plein cadre centré ; plein cadre
     * -> DOUBLE_TAP_ZOOM centré sur le point touché (tapXPx/tapYPx
     * dans la case). Retourne {zoom, centreX, centreY}.
     */
    public static float[] doubleTapTransform(int srcW, int srcH,
                                             int cellW, int cellH,
                                             float zoom,
                                             float tapXPx, float tapYPx) {
        if (clampZoom(zoom) > 1.05f) {
            return new float[]{1f, 0.5f, 0.5f};
        }
        return pinchedTransform(srcW, srcH, cellW, cellH, 1f, 0.5f, 0.5f,
                DOUBLE_TAP_ZOOM, tapXPx, tapYPx);
    }

    /**
     * Hauteur bornée de la zone d'aperçu (0.7.3) : le collage ne doit
     * plus écraser les contrôles. Portrait : 40 % de la hauteur
     * d'écran ; paysage : 62 % (les contrôles défilent à côté du
     * reste). Bornes absolues pour les très petits/grands écrans.
     */
    public static int previewBoxHeightPx(int screenW, int screenH) {
        if (screenW <= 0 || screenH <= 0) return 0;
        float fraction = screenH >= screenW ? 0.40f : 0.62f;
        int h = Math.round(screenH * fraction);
        return Math.max(160, Math.min(h, screenH));
    }

    // ---- Ordre des photos --------------------------------------------------------

    /**
     * Permutation identité de count photos : order[cellule] = index
     * de la photo affichée dans la cellule.
     */
    public static int[] identityOrder(int count) {
        int n = Math.max(0, count);
        int[] order = new int[n];
        for (int i = 0; i < n; i++) order[i] = i;
        return order;
    }

    /** Vrai si order est une permutation complète de 0..count-1. */
    public static boolean isValidOrder(int[] order, int count) {
        if (order == null || order.length != count || count < 0) return false;
        boolean[] seen = new boolean[count];
        for (int value : order) {
            if (value < 0 || value >= count || seen[value]) return false;
            seen[value] = true;
        }
        return true;
    }

    /**
     * Nouvel ordre après échange des photos de deux cellules
     * (toucher une cellule, puis une autre). Ordre invalide ou
     * indices hors plage : copie de l'ordre d'entrée (ou identité
     * si l'entrée est null), jamais d'exception.
     */
    public static int[] swappedOrder(int[] order, int cellA, int cellB) {
        if (order == null) return new int[0];
        int[] out = order.clone();
        if (cellA < 0 || cellB < 0
                || cellA >= out.length || cellB >= out.length) {
            return out;
        }
        int tmp = out[cellA];
        out[cellA] = out[cellB];
        out[cellB] = tmp;
        return out;
    }

    /**
     * Nouvel ordre après déplacement d'une photo d'une cellule vers
     * une autre, les intermédiaires glissant d'un cran (glisser-
     * déposer futur). Mêmes garanties que swappedOrder.
     */
    public static int[] movedOrder(int[] order, int fromCell, int toCell) {
        if (order == null) return new int[0];
        int[] out = order.clone();
        if (fromCell < 0 || toCell < 0
                || fromCell >= out.length || toCell >= out.length
                || fromCell == toCell) {
            return out;
        }
        int moved = out[fromCell];
        if (fromCell < toCell) {
            System.arraycopy(out, fromCell + 1, out, fromCell, toCell - fromCell);
        } else {
            System.arraycopy(out, toCell, out, toCell + 1, fromCell - toCell);
        }
        out[toCell] = moved;
        return out;
    }

    // ---- Nom et validation ---------------------------------------------------------

    /**
     * Nom du fichier collage : « Collage (4 photos).jpg ».
     * MediaStore dédoublonne les noms identiques dans un album ;
     * l'appelant peut suffixer une date s'il veut des noms uniques
     * avant insertion.
     */
    public static String displayName(int count) {
        return String.format(Locale.FRENCH, "Collage (%d photos).jpg",
                clampCount(count));
    }

    /**
     * Valide un collage avant rendu. Retourne null si tout est bon,
     * sinon un message d'erreur clair en français, affichable tel
     * quel (même convention que VideoEditLogic.validate).
     *
     * photoCount : photos réellement utilisables (vidéos exclues par
     * l'appelant) ; layout : grille choisie ; canvasW/H : taille
     * d'export visée ; borderPx : bordure + espacement demandés.
     */
    public static String validate(int photoCount, Layout layout,
                                  int canvasW, int canvasH, int borderPx) {
        if (photoCount < MIN_PHOTOS) {
            return "Choisissez au moins 2 photos pour faire un collage.";
        }
        if (photoCount > MAX_PHOTOS) {
            return "Un collage contient au maximum 9 photos : "
                    + "désélectionnez-en " + (photoCount - MAX_PHOTOS) + ".";
        }
        if (layout == null || layout.count() != photoCount) {
            return "Grille incompatible avec le nombre de photos choisies.";
        }
        if (canvasW <= 0 || canvasH <= 0) {
            return "Taille du collage invalide.";
        }
        if (borderPx < 0) {
            return "Bordure invalide.";
        }
        if (cellRects(layout, canvasW, canvasH, borderPx).length == 0) {
            return "Collage trop petit pour cette grille : "
                    + "augmentez la taille ou réduisez la bordure.";
        }
        return null;
    }

    // ---- Petits utilitaires ---------------------------------------------------------

    private static int clampInt(int value, int min, int max) {
        if (max < min) return min;
        return Math.max(min, Math.min(max, value));
    }

    private static float clamp01(float value, float nanValue) {
        if (Float.isNaN(value)) return nanValue;
        return Math.max(0f, Math.min(1f, value));
    }

    /** Liste immuable des identifiants de grilles d'un nombre (tests/UI). */
    public static List<String> layoutIds(int count) {
        List<String> ids = new ArrayList<>();
        for (Layout layout : layoutsFor(count)) ids.add(layout.id);
        return Collections.unmodifiableList(ids);
    }
}
