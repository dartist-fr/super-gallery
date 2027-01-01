package fr.dartist.supergallery;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Nettoyage intelligent 0.5.0, vague 1 : logique pure, aucune
 * dépendance Android ni externe, testable sur une JVM ordinaire
 * (même convention que CleanLogic / MediaLogic).
 *
 * Ce que cette classe sait faire, à partir d'un tableau de niveaux
 * de gris (0-255, ligne par ligne, orientation EXIF déjà appliquée
 * par l'appelant) :
 *
 *  - empreintes visuelles 64 bits : dHash (gradients horizontaux,
 *    9x8) et pHash (DCT 32x32, basses fréquences 8x8) ;
 *  - distance de Hamming et décision « visuellement similaires »
 *    à double seuil (dHash ET pHash, plus garde de format) ;
 *  - regroupement des similaires à l'échelle d'une galerie
 *    (~11 000 photos) sans comparaison quadratique systématique :
 *    index par bandes sur les deux empreintes (principe des tiroirs : si deux
 *    empreintes diffèrent d'au plus k bits et qu'on les coupe en
 *    k+1 bandes, au moins une bande est identique) ;
 *  - choix de la « meilleure » copie d'un groupe (résolution,
 *    netteté, taille de fichier ; un favori gagne toujours) ;
 *  - netteté par variance du laplacien sur une version normalisée
 *    (plus grand côté 256 px), avec verdict flou PRUDENT : une
 *    image uniforme, très sombre ou trop petite est « indéterminée »,
 *    jamais « floue » ;
 *  - espace récupérable, dédupliqué par uri, sans jamais compter
 *    la copie gardée d'un groupe ;
 *  - format de ligne de cache incrémental (uri + taille + date),
 *    encodage/décodage purs, pour que le scan Android ne réanalyse
 *    que les médias nouveaux ou modifiés.
 *
 * Ce que cette classe ne fait pas : décoder des images, lire
 * MediaStore, supprimer quoi que ce soit. Elle ne propose que des
 * candidats ; la vérification visuelle par l'utilisateur avant
 * suppression reste obligatoire (voir PLAN.md).
 *
 * Limites honnêtes des empreintes : insensibles aux recompressions,
 * redimensionnements et petites variations de luminosité, mais
 * sensibles aux recadrages importants, rotations non corrigées,
 * retournements miroir et gros changements de cadrage. Deux photos
 * différentes d'une même scène très simple (ciel, mur, capture
 * d'écran de la même interface) peuvent se ressembler assez pour
 * être regroupées : d'où les seuils prudents et la vérification.
 */
public final class SmartCleanLogic {

    private SmartCleanLogic() {
    }

    // ---- Constantes d'analyse -------------------------------------------

    /** Plus grand côté de la version normalisée pour la netteté. */
    public static final int ANALYSIS_LONG_SIDE = 256;

    /**
     * Seuils de similarité par défaut, volontairement prudents :
     * sur 64 bits, une distance dHash de 0-5 = quasi identique,
     * 6-10 = même scène probable. On exige dHash <= 8 ET
     * pHash <= 10 : les deux empreintes doivent être d'accord,
     * ce qui élimine la plupart des faux positifs d'une seule.
     * À calibrer sur la vraie galerie avant de les élargir.
     */
    public static final int DEFAULT_DHASH_MAX_DISTANCE = 8;
    public static final int DEFAULT_PHASH_MAX_DISTANCE = 10;

    /** Seuils stricts : copies visuellement quasi identiques. */
    public static final int STRICT_DHASH_MAX_DISTANCE = 4;
    public static final int STRICT_PHASH_MAX_DISTANCE = 6;

    /**
     * Écart relatif maximal de format (rapport grand côté / petit
     * côté, insensible à l'orientation) pour déclarer deux photos
     * similaires : 3 % tolère les arrondis de redimensionnement,
     * refuse les recadrages francs (16:9 contre 4:3, etc.).
     */
    public static final double MAX_ASPECT_RELATIVE_DIFF = 0.03;

    // ---- Seuils de flou (calibrés pour ANALYSIS_LONG_SIDE = 256) --------
    // Variance du laplacien sur gris 0-255 : une photo nette texturée
    // dépasse typiquement plusieurs centaines ; une photo franchement
    // floue tombe sous quelques dizaines. Entre les deux, on dit
    // « peut-être floue », on ne tranche pas. Ces seuils DOIVENT être
    // revalidés sur un échantillon réel (voir PLAN.md) : le bruit
    // numérique (hauts ISO) gonfle la variance et peut masquer un
    // flou, le bokeh volontaire la baisse sans que la photo soit ratée.
    public static final double BLUR_LIKELY_MAX_LAPLACIAN_VARIANCE = 35.0;
    public static final double BLUR_POSSIBLE_MAX_LAPLACIAN_VARIANCE = 110.0;
    /** En dessous : pas assez de texture pour juger (ciel, mur, fond uni). */
    public static final double LOW_TEXTURE_MAX_LUMINANCE_STDDEV = 10.0;
    /**
     * Garde « dégradé doux » : un ciel, du brouillard ou un fond
     * bokeh ont une luminance qui varie (écart-type élevé) mais
     * quasiment aucun contour local. Sans cette garde, ils seraient
     * classés flous à tort. Une vraie photo floue garde en général
     * des transitions locales mesurables ; si elle n'en garde pas,
     * on préfère « indéterminée » à une fausse accusation.
     */
    public static final double LOW_TEXTURE_MAX_EDGE_RATIO = 0.002;
    public static final double LOW_TEXTURE_MAX_GRADIENT_ENERGY = 10.0;
    /** Trop sombre / cramé : indéterminé, jamais « flou ». */
    public static final double TOO_DARK_MAX_MEAN_LUMINANCE = 18.0;
    public static final double TOO_BRIGHT_MIN_MEAN_LUMINANCE = 245.0;
    /** Plus petit côté minimal de la version normalisée pour juger. */
    public static final int MIN_JUDGEABLE_SHORT_SIDE = 32;

    /** Version du format de ligne de cache (voir encodeCacheLine). */
    public static final int CACHE_VERSION = 1;

    // ---- Types -----------------------------------------------------------

    /** Verdict de netteté, du plus sûr au moins sûr. */
    public enum BlurVerdict {
        /** Netteté franchement suffisante. */
        SHARP,
        /** Zone grise : à montrer à l'utilisateur, sans pré-cocher. */
        POSSIBLY_BLURRY,
        /** Très probablement floue, mais toujours à vérifier visuellement. */
        LIKELY_BLURRY,
        /** Uniforme, très sombre ou cramée : impossible de juger. */
        INDETERMINATE_LOW_TEXTURE,
        /** Trop petite pour juger. */
        TOO_SMALL
    }

    /** Stratégie de regroupement des similaires. */
    public enum GroupingMode {
        /**
         * Chaque photo rejoint un groupe si elle ressemble à la photo
         * graine du groupe (la plus ancienne). Empêche la dérive en
         * chaîne : A~B et B~C ne fusionnent pas A et C s'ils ne se
         * ressemblent pas. C'est le mode par défaut, le plus prudent.
         */
        REPRESENTATIVE,
        /**
         * Fermeture transitive (union-find) : A~B et B~C fusionnent
         * tout. Utile pour les rafales qui dérivent lentement, mais
         * peut chaîner des scènes différentes. À n'utiliser que si
         * l'interface montre le groupe entier avant suppression.
         */
        TRANSITIVE
    }

    /**
     * Une photo analysée : métadonnées MediaStore + empreintes +
     * netteté. Immuable. {@code sharpness} est la variance du
     * laplacien sur la version normalisée (NaN si inconnue).
     * {@code verdict} peut être null si inconnu ; l'appelant Android
     * doit le renseigner, car il sert de garde anti-faux-positifs
     * (deux images uniformes ont des empreintes quasi nulles et
     * « se ressemblent » toutes).
     */
    public static final class Candidate {
        public final String uri;
        public final long sizeBytes;
        public final int width;
        public final int height;
        public final long dateMillis;
        public final long dHash;
        public final long pHash;
        public final double sharpness;
        public final BlurVerdict verdict;
        public final boolean favorite;

        public Candidate(String uri, long sizeBytes, int width, int height,
                         long dateMillis, long dHash, long pHash,
                         double sharpness, BlurVerdict verdict, boolean favorite) {
            this.uri = uri == null ? "" : uri;
            this.sizeBytes = Math.max(0L, sizeBytes);
            this.width = Math.max(0, width);
            this.height = Math.max(0, height);
            this.dateMillis = dateMillis;
            this.dHash = dHash;
            this.pHash = pHash;
            this.sharpness = sharpness;
            this.verdict = verdict;
            this.favorite = favorite;
        }

        /** Constructeur court : netteté et verdict inconnus, pas favori. */
        public Candidate(String uri, long sizeBytes, int width, int height,
                         long dateMillis, long dHash, long pHash) {
            this(uri, sizeBytes, width, height, dateMillis, dHash, pHash,
                    Double.NaN, null, false);
        }

        public long pixels() {
            return (long) width * (long) height;
        }

        /**
         * Rapport grand côté / petit côté (>= 1), insensible à
         * l'orientation : MediaStore peut donner des dimensions non
         * pivotées alors que le bitmap analysé est pivoté EXIF, le
         * produit et ce rapport restent justes dans les deux cas.
         * 0 si dimensions inconnues.
         */
        public double aspectRatio() {
            int min = Math.min(width, height);
            int max = Math.max(width, height);
            return min <= 0 ? 0.0 : (double) max / (double) min;
        }

        public boolean isBlurCandidate(boolean includePossible) {
            return verdict == BlurVerdict.LIKELY_BLURRY
                    || (includePossible && verdict == BlurVerdict.POSSIBLY_BLURRY);
        }
    }

    /** Statistiques d'image sur la version normalisée 256 px. */
    public static final class ImageStats {
        public final int width;
        public final int height;
        /** Variance du laplacien : la mesure de netteté principale. */
        public final double laplacianVariance;
        /** Énergie de gradient moyenne (Sobel simplifié), contrôle croisé. */
        public final double gradientEnergy;
        public final double meanLuminance;
        public final double luminanceStdDev;
        /** Part des pixels intérieurs avec |laplacien| > 30 (contours). */
        public final double edgeRatio;
        /** Part de pixels quasi noirs (< 16) / quasi blancs (> 239). */
        public final double darkRatio;
        public final double brightRatio;

        ImageStats(int width, int height, double laplacianVariance,
                   double gradientEnergy, double meanLuminance,
                   double luminanceStdDev, double edgeRatio,
                   double darkRatio, double brightRatio) {
            this.width = width;
            this.height = height;
            this.laplacianVariance = laplacianVariance;
            this.gradientEnergy = gradientEnergy;
            this.meanLuminance = meanLuminance;
            this.luminanceStdDev = luminanceStdDev;
            this.edgeRatio = edgeRatio;
            this.darkRatio = darkRatio;
            this.brightRatio = brightRatio;
        }

        public BlurVerdict verdict() {
            return blurVerdict(this);
        }
    }

    /**
     * Un groupe de photos visuellement similaires. Les membres sont
     * triés meilleure copie d'abord : {@code members.get(0)} est la
     * copie à garder (compatible avec le badge « Gardé » actuel de
     * l'écran des groupes), le reste est proposé à la vérification.
     */
    public static final class SimilarGroup {
        public final List<Candidate> members;

        SimilarGroup(List<Candidate> rankedMembers) {
            this.members = Collections.unmodifiableList(
                    new ArrayList<>(rankedMembers));
        }

        public Candidate best() {
            return members.get(0);
        }

        /** Copies en trop proposées (tout sauf la meilleure). */
        public List<Candidate> extras() {
            return members.subList(1, members.size());
        }

        /** Octets récupérables si on ne garde que la meilleure. */
        public long reclaimableBytes() {
            long total = 0L;
            for (int i = 1; i < members.size(); i++) {
                total += members.get(i).sizeBytes;
            }
            return total;
        }

        /**
         * Plus grande distance dHash d'un membre à la copie gardée.
         * Sert à l'honnêteté de l'interface : en mode REPRESENTATIVE
         * la graine n'est pas forcément la meilleure copie, un membre
         * peut donc être un peu plus loin de la gardée que du seuil.
         */
        public int maxDHashDistanceToBest() {
            int max = 0;
            for (int i = 1; i < members.size(); i++) {
                max = Math.max(max,
                        hammingDistance(best().dHash, members.get(i).dHash));
            }
            return max;
        }
    }

    // ---- Conversion et redimensionnement du gris --------------------------

    /**
     * Pixels ARGB (Bitmap.getPixels côté Android) vers niveaux de
     * gris 0-255, luminance Rec. 601. L'alpha est ignoré.
     */
    public static int[] grayFromArgb(int[] argb) {
        if (argb == null) return new int[0];
        int[] gray = new int[argb.length];
        for (int i = 0; i < argb.length; i++) {
            int p = argb[i];
            int r = (p >> 16) & 0xFF;
            int g = (p >> 8) & 0xFF;
            int b = p & 0xFF;
            gray[i] = (299 * r + 587 * g + 114 * b + 500) / 1000;
        }
        return gray;
    }

    /**
     * Redimensionne un tableau de gris par moyenne de zone exacte
     * (chaque pixel de sortie moyenne le rectangle source qu'il
     * couvre, bords fractionnaires pondérés). C'est le filtre qui
     * rend dHash/pHash stables aux recompressions : un simple
     * échantillonnage au plus proche voisin ne l'est pas.
     * Coût : proportionnel au nombre de pixels source.
     */
    public static int[] resizeGray(int[] gray, int width, int height,
                                   int targetWidth, int targetHeight) {
        requireGray(gray, width, height);
        if (targetWidth <= 0 || targetHeight <= 0) {
            throw new IllegalArgumentException("cible invalide");
        }
        int[] out = new int[targetWidth * targetHeight];
        double scaleX = (double) width / targetWidth;
        double scaleY = (double) height / targetHeight;
        for (int ty = 0; ty < targetHeight; ty++) {
            double y0 = ty * scaleY;
            double y1 = y0 + scaleY;
            int syFrom = (int) Math.floor(y0);
            int syTo = Math.min(height - 1, (int) Math.ceil(y1) - 1);
            for (int tx = 0; tx < targetWidth; tx++) {
                double x0 = tx * scaleX;
                double x1 = x0 + scaleX;
                int sxFrom = (int) Math.floor(x0);
                int sxTo = Math.min(width - 1, (int) Math.ceil(x1) - 1);
                double sum = 0.0;
                double weight = 0.0;
                for (int sy = syFrom; sy <= syTo; sy++) {
                    double wy = Math.min(y1, sy + 1.0) - Math.max(y0, (double) sy);
                    if (wy <= 0) continue;
                    int row = sy * width;
                    for (int sx = sxFrom; sx <= sxTo; sx++) {
                        double wx = Math.min(x1, sx + 1.0)
                                - Math.max(x0, (double) sx);
                        if (wx <= 0) continue;
                        double w = wx * wy;
                        sum += clampGray(gray[row + sx]) * w;
                        weight += w;
                    }
                }
                out[ty * targetWidth + tx] = weight <= 0
                        ? 0 : (int) Math.round(sum / weight);
            }
        }
        return out;
    }

    /**
     * Version normalisée pour la netteté : plus grand côté ramené à
     * ANALYSIS_LONG_SIDE, format conservé, jamais d'agrandissement
     * (agrandir une petite image inventerait du flou). Retourne
     * {gris, largeur, hauteur} via un petit tableau d'objets pour
     * rester sans dépendance ; préférer analyzeGray() en pratique.
     */
    public static int[] normalizedSize(int width, int height) {
        if (width <= 0 || height <= 0) return new int[]{0, 0};
        int longSide = Math.max(width, height);
        if (longSide <= ANALYSIS_LONG_SIDE) return new int[]{width, height};
        double ratio = (double) ANALYSIS_LONG_SIDE / longSide;
        return new int[]{
                Math.max(1, (int) Math.round(width * ratio)),
                Math.max(1, (int) Math.round(height * ratio))};
    }

    private static void requireGray(int[] gray, int width, int height) {
        if (gray == null || width <= 0 || height <= 0
                || gray.length < (long) width * height) {
            throw new IllegalArgumentException("tableau de gris invalide");
        }
    }

    private static int clampGray(int value) {
        return value < 0 ? 0 : Math.min(value, 255);
    }

    // ---- Empreintes visuelles ----------------------------------------------

    /**
     * dHash 64 bits : image réduite à 9x8, un bit par comparaison
     * horizontale (pixel de gauche strictement plus clair que celui
     * de droite), ligne par ligne, premier bit en poids fort.
     * Insensible à la luminosité globale et au contraste monotone.
     */
    public static long dHash(int[] gray, int width, int height) {
        int[] small = resizeGray(gray, width, height, 9, 8);
        long hash = 0L;
        int bit = 63;
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                if (small[y * 9 + x] > small[y * 9 + x + 1]) {
                    hash |= 1L << bit;
                }
                bit--;
            }
        }
        return hash;
    }

    /**
     * pHash 64 bits : image réduite à 32x32, DCT-II 2D séparable,
     * bloc basses fréquences 8x8 comparé à la médiane des 63
     * coefficients AC. Le bit de poids fort (coefficient DC,
     * toujours énorme) encode à la place « image globalement claire »
     * (moyenne > 127) : plus informatif qu'un bit quasi constant.
     * Plus robuste que dHash aux petites translations, un peu moins
     * aux recadrages ; les deux ensemble se contrôlent mutuellement.
     */
    public static long pHash(int[] gray, int width, int height) {
        int[] small = resizeGray(gray, width, height, 32, 32);
        double[][] dct = dct32(small);
        double[] ac = new double[63];
        int n = 0;
        double mean = 0.0;
        for (int v : small) mean += v;
        mean /= small.length;
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                if (x == 0 && y == 0) continue;
                ac[n++] = dct[y][x];
            }
        }
        double median = median(ac);
        long hash = 0L;
        int bit = 63;
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                boolean set = (x == 0 && y == 0)
                        ? mean > 127.0
                        : dct[y][x] > median;
                if (set) hash |= 1L << bit;
                bit--;
            }
        }
        return hash;
    }

    private static final double[][] DCT_COS = buildDctCos();

    private static double[][] buildDctCos() {
        double[][] cos = new double[32][32];
        for (int u = 0; u < 32; u++) {
            for (int x = 0; x < 32; x++) {
                cos[u][x] = Math.cos((2.0 * x + 1.0) * u * Math.PI / 64.0);
            }
        }
        return cos;
    }

    /** DCT-II 2D séparable d'une image 32x32 (sans normalisation :
     *  seule la comparaison à la médiane compte). */
    private static double[][] dct32(int[] pixels) {
        double[][] rows = new double[32][32];
        for (int y = 0; y < 32; y++) {
            for (int u = 0; u < 32; u++) {
                double sum = 0.0;
                for (int x = 0; x < 32; x++) {
                    sum += pixels[y * 32 + x] * DCT_COS[u][x];
                }
                rows[y][u] = sum;
            }
        }
        double[][] out = new double[32][32];
        for (int v = 0; v < 32; v++) {
            for (int u = 0; u < 32; u++) {
                double sum = 0.0;
                for (int y = 0; y < 32; y++) {
                    sum += rows[y][u] * DCT_COS[v][y];
                }
                out[v][u] = sum;
            }
        }
        return out;
    }

    private static double median(double[] values) {
        double[] sorted = values.clone();
        java.util.Arrays.sort(sorted);
        int mid = sorted.length / 2;
        return sorted.length % 2 == 1
                ? sorted[mid]
                : (sorted[mid - 1] + sorted[mid]) / 2.0;
    }

    /** Nombre de bits différents entre deux empreintes (0-64). */
    public static int hammingDistance(long a, long b) {
        return Long.bitCount(a ^ b);
    }

    // ---- Similarité ---------------------------------------------------------

    /** Similarité aux seuils par défaut prudents. */
    public static boolean areSimilar(Candidate a, Candidate b) {
        return areSimilar(a, b,
                DEFAULT_DHASH_MAX_DISTANCE, DEFAULT_PHASH_MAX_DISTANCE);
    }

    /**
     * Deux photos sont « visuellement similaires » si les DEUX
     * empreintes sont proches ET les formats compatibles. Garde
     * supplémentaire : deux images indéterminées (uniformes) ne
     * sont jamais déclarées similaires par l'empreinte — leurs
     * hash quasi nuls se ressemblent tous ; les doublons exacts
     * relèvent du SHA-256 existant, pas d'ici.
     */
    public static boolean areSimilar(Candidate a, Candidate b,
                                     int dHashMaxDistance,
                                     int pHashMaxDistance) {
        if (a == null || b == null) return false;
        if (a.uri.equals(b.uri)) return false;
        if (isUnjudgeable(a) && isUnjudgeable(b)) return false;
        if (!aspectCompatible(a, b)) return false;
        return hammingDistance(a.dHash, b.dHash) <= dHashMaxDistance
                && hammingDistance(a.pHash, b.pHash) <= pHashMaxDistance;
    }

    private static boolean isUnjudgeable(Candidate c) {
        return c.verdict == BlurVerdict.INDETERMINATE_LOW_TEXTURE
                || c.verdict == BlurVerdict.TOO_SMALL;
    }

    /** Formats compatibles (écart relatif <= MAX_ASPECT_RELATIVE_DIFF).
     *  Dimensions inconnues d'un côté : on ne bloque pas. */
    public static boolean aspectCompatible(Candidate a, Candidate b) {
        double ra = a.aspectRatio();
        double rb = b.aspectRatio();
        if (ra <= 0 || rb <= 0) return true;
        return Math.abs(ra - rb) / Math.max(ra, rb)
                <= MAX_ASPECT_RELATIVE_DIFF;
    }

    // ---- Regroupement des similaires ----------------------------------------

    /** Regroupement aux seuils par défaut, mode REPRESENTATIVE. */
    public static List<SimilarGroup> groupSimilar(List<Candidate> candidates) {
        return groupSimilar(candidates,
                DEFAULT_DHASH_MAX_DISTANCE, DEFAULT_PHASH_MAX_DISTANCE,
                GroupingMode.REPRESENTATIVE);
    }

    /**
     * Regroupe les photos visuellement similaires (groupes de 2+),
     * triés par espace récupérable décroissant. Les uri en double
     * dans l'entrée sont dédupliquées (première occurrence gardée),
     * les null ignorés. L'entrée n'est pas modifiée.
     *
     * Échelle : l'index par bandes sur le dHash évite le O(n²) —
     * à 11 000 photos, le regroupement reste de l'ordre de la
     * milliseconde à quelques dizaines de millisecondes en JVM ;
     * le coût réel du scan est le décodage des miniatures, pas ceci.
     * (Repli quadratique seulement si le seuil dHash est >= 16,
     * ce qui n'a pas de sens pratique pour des similaires.)
     */
    public static List<SimilarGroup> groupSimilar(List<Candidate> candidates,
                                                  int dHashMaxDistance,
                                                  int pHashMaxDistance,
                                                  GroupingMode mode) {
        List<Candidate> unique = dedupeByUri(candidates);
        List<List<Candidate>> raw = mode == GroupingMode.TRANSITIVE
                ? groupTransitive(unique, dHashMaxDistance, pHashMaxDistance)
                : groupRepresentative(unique, dHashMaxDistance, pHashMaxDistance);
        List<SimilarGroup> groups = new ArrayList<>();
        for (List<Candidate> members : raw) {
            if (members.size() > 1) {
                groups.add(new SimilarGroup(rank(members)));
            }
        }
        Collections.sort(groups, (a, b) -> {
            int byBytes = Long.compare(b.reclaimableBytes(),
                    a.reclaimableBytes());
            if (byBytes != 0) return byBytes;
            int bySize = Integer.compare(b.members.size(), a.members.size());
            if (bySize != 0) return bySize;
            return Long.compare(b.best().dateMillis, a.best().dateMillis);
        });
        return groups;
    }

    private static List<Candidate> dedupeByUri(List<Candidate> candidates) {
        List<Candidate> out = new ArrayList<>();
        if (candidates == null) return out;
        Set<String> seen = new HashSet<>();
        for (Candidate c : candidates) {
            if (c == null || c.uri.isEmpty()) continue;
            if (seen.add(c.uri)) out.add(c);
        }
        return out;
    }

    /**
     * Mode graine : tri par date croissante (la plus ancienne ouvre
     * le groupe, souvent l'original), chaque photo rejoint le groupe
     * dont la graine est la plus proche au sens dHash+pHash, sinon
     * elle ouvre un nouveau groupe.
     */
    private static List<List<Candidate>> groupRepresentative(
            List<Candidate> candidates, int dMax, int pMax) {
        List<Candidate> sorted = new ArrayList<>(candidates);
        Collections.sort(sorted, (a, b) -> {
            int byDate = Long.compare(a.dateMillis, b.dateMillis);
            return byDate != 0 ? byDate : a.uri.compareTo(b.uri);
        });
        List<List<Candidate>> groups = new ArrayList<>();
        List<Candidate> seeds = new ArrayList<>();
        BandIndex index = new BandIndex(dMax, pMax);
        for (Candidate candidate : sorted) {
            int bestGroup = -1;
            int bestScore = Integer.MAX_VALUE;
            for (int groupId : index.candidateGroups(candidate.dHash, candidate.pHash)) {
                Candidate seed = seeds.get(groupId);
                if (!areSimilar(seed, candidate, dMax, pMax)) continue;
                int score = hammingDistance(seed.dHash, candidate.dHash)
                        + hammingDistance(seed.pHash, candidate.pHash);
                if (score < bestScore) {
                    bestScore = score;
                    bestGroup = groupId;
                }
            }
            if (bestGroup < 0) {
                bestGroup = groups.size();
                List<Candidate> group = new ArrayList<>();
                group.add(candidate);
                groups.add(group);
                seeds.add(candidate);
                index.add(candidate.dHash, candidate.pHash, bestGroup);
            } else {
                groups.get(bestGroup).add(candidate);
            }
        }
        return groups;
    }

    /** Mode transitif : union-find sur les paires candidates. */
    private static List<List<Candidate>> groupTransitive(
            List<Candidate> candidates, int dMax, int pMax) {
        int n = candidates.size();
        int[] parent = new int[n];
        for (int i = 0; i < n; i++) parent[i] = i;
        BandIndex index = new BandIndex(dMax, pMax);
        for (int i = 0; i < n; i++) {
            for (int j : index.candidateGroups(candidates.get(i).dHash, candidates.get(i).pHash)) {
                if (areSimilar(candidates.get(j), candidates.get(i),
                        dMax, pMax)) {
                    union(parent, i, j);
                }
            }
            index.add(candidates.get(i).dHash, candidates.get(i).pHash, i);
        }
        Map<Integer, List<Candidate>> byRoot = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) {
            int root = find(parent, i);
            List<Candidate> group = byRoot.get(root);
            if (group == null) {
                group = new ArrayList<>();
                byRoot.put(root, group);
            }
            group.add(candidates.get(i));
        }
        return new ArrayList<>(byRoot.values());
    }

    private static int find(int[] parent, int i) {
        int root = i;
        while (parent[root] != root) root = parent[root];
        while (parent[i] != root) {
            int next = parent[i];
            parent[i] = root;
            i = next;
        }
        return root;
    }

    private static void union(int[] parent, int a, int b) {
        int ra = find(parent, a);
        int rb = find(parent, b);
        if (ra != rb) parent[Math.max(ra, rb)] = Math.min(ra, rb);
    }

    /**
     * Index par bandes : le dHash 64 bits est coupé en (seuil+1)
     * bandes ; deux empreintes à distance <= seuil partagent
     * forcément au moins une bande identique (principe des tiroirs),
     * donc seuls les groupes/éléments partageant une bande sont
     * comparés en détail. Aucun faux négatif par construction ;
     * les faux positifs de bande sont éliminés par areSimilar().
     */
    private static final class BandIndex {
        private final int dBands;
        private final int pBands;
        private final Map<Long, List<Integer>> dBuckets = new HashMap<>();
        private final Map<Long, List<Integer>> pBuckets = new HashMap<>();
        private final List<Integer> all = new ArrayList<>();
        private final boolean naive;

        BandIndex(int dHashMaxDistance, int pHashMaxDistance) {
            // Au-delà de 15, les bandes deviennent trop courtes pour
            // filtrer quoi que ce soit : repli naïf assumé.
            this.naive = dHashMaxDistance < 0 || dHashMaxDistance >= 16
                    || pHashMaxDistance < 0 || pHashMaxDistance >= 16;
            this.dBands = naive ? 1 : dHashMaxDistance + 1;
            this.pBands = naive ? 1 : pHashMaxDistance + 1;
        }

        private long bandKey(long hash, int band, int bands) {
            int start = band * 64 / bands;
            int end = (band + 1) * 64 / bands;
            int width = end - start;
            long mask = width >= 64 ? -1L : (1L << width) - 1L;
            long value = (hash >>> start) & mask;
            return ((long) band << 56) | value;
        }

        private void addTo(Map<Long, List<Integer>> buckets, long hash,
                           int bands, int id) {
            for (int band = 0; band < bands; band++) {
                long key = bandKey(hash, band, bands);
                List<Integer> bucket = buckets.get(key);
                if (bucket == null) {
                    bucket = new ArrayList<>();
                    buckets.put(key, bucket);
                }
                bucket.add(id);
            }
        }

        void add(long dHash, long pHash, int id) {
            all.add(id);
            if (naive) return;
            addTo(dBuckets, dHash, dBands, id);
            addTo(pBuckets, pHash, pBands, id);
        }

        private Set<Integer> sharingBand(Map<Long, List<Integer>> buckets,
                                         long hash, int bands) {
            Set<Integer> found = new HashSet<>();
            for (int band = 0; band < bands; band++) {
                List<Integer> bucket = buckets.get(bandKey(hash, band, bands));
                if (bucket != null) found.addAll(bucket);
            }
            return found;
        }

        /**
         * Ids à comparer en détail : intersection des ids partageant
         * une bande dHash et de ceux partageant une bande pHash.
         * Une paire similaire partage forcément une bande de chaque
         * empreinte, donc aucun faux négatif ; l'intersection réduit
         * fortement les comparaisons à 11 000 photos.
         */
        List<Integer> candidateGroups(long dHash, long pHash) {
            if (naive) return new ArrayList<>(all);
            Set<Integer> found = sharingBand(dBuckets, dHash, dBands);
            found.retainAll(sharingBand(pBuckets, pHash, pBands));
            List<Integer> out = new ArrayList<>(found);
            Collections.sort(out);
            return out;
        }
    }

    // ---- Meilleure copie ------------------------------------------------------

    /**
     * Score qualité relatif à un groupe (0-1) : résolution 40 %,
     * netteté 40 %, taille de fichier 20 %, chacun en échelle
     * logarithmique rapportée au maximum du groupe (doubler les
     * pixels ne « vaut » pas deux fois plus). Une composante
     * inconnue (netteté NaN, dimensions ou taille nulles) est
     * retirée et les poids sont renormalisés, jamais comptée zéro.
     * La taille ne pèse que 20 % : à scène égale un fichier plus
     * gros est souvent moins compressé, mais un PNG ou un fichier
     * mal compressé ne doit pas battre une photo plus nette.
     */
    public static double qualityScore(Candidate candidate,
                                      List<Candidate> group) {
        long maxPixels = 0L;
        long maxSize = 0L;
        double maxSharpness = 0.0;
        for (Candidate c : group) {
            maxPixels = Math.max(maxPixels, c.pixels());
            maxSize = Math.max(maxSize, c.sizeBytes);
            if (!Double.isNaN(c.sharpness)) {
                maxSharpness = Math.max(maxSharpness, c.sharpness);
            }
        }
        double weighted = 0.0;
        double weights = 0.0;
        if (candidate.pixels() > 0 && maxPixels > 0) {
            weighted += 0.40 * Math.log1p(candidate.pixels())
                    / Math.log1p(maxPixels);
            weights += 0.40;
        }
        if (!Double.isNaN(candidate.sharpness) && maxSharpness > 0) {
            weighted += 0.40 * Math.log1p(Math.max(0.0, candidate.sharpness))
                    / Math.log1p(maxSharpness);
            weights += 0.40;
        }
        if (candidate.sizeBytes > 0 && maxSize > 0) {
            weighted += 0.20 * Math.log1p(candidate.sizeBytes)
                    / Math.log1p(maxSize);
            weights += 0.20;
        }
        return weights == 0.0 ? 0.0 : weighted / weights;
    }

    /**
     * Classe un groupe, meilleure copie d'abord. Un favori passe
     * toujours devant un non-favori (l'utilisateur a déjà tranché) ;
     * à statut égal, score qualité décroissant, puis départages
     * déterministes : pixels, netteté, taille, plus ancienne, uri.
     */
    public static List<Candidate> rank(List<Candidate> group) {
        List<Candidate> sorted = new ArrayList<>(group);
        Collections.sort(sorted, (a, b) -> {
            if (a.favorite != b.favorite) return a.favorite ? -1 : 1;
            int byScore = Double.compare(qualityScore(b, group),
                    qualityScore(a, group));
            if (byScore != 0) return byScore;
            int byPixels = Long.compare(b.pixels(), a.pixels());
            if (byPixels != 0) return byPixels;
            double sa = Double.isNaN(a.sharpness) ? -1 : a.sharpness;
            double sb = Double.isNaN(b.sharpness) ? -1 : b.sharpness;
            int bySharpness = Double.compare(sb, sa);
            if (bySharpness != 0) return bySharpness;
            int bySize = Long.compare(b.sizeBytes, a.sizeBytes);
            if (bySize != 0) return bySize;
            int byDate = Long.compare(a.dateMillis, b.dateMillis);
            if (byDate != 0) return byDate;
            return a.uri.compareTo(b.uri);
        });
        return sorted;
    }

    /** La copie à garder d'un groupe non vide. */
    public static Candidate bestOf(List<Candidate> group) {
        if (group == null || group.isEmpty()) return null;
        return rank(group).get(0);
    }

    // ---- Netteté et flou -------------------------------------------------------

    /**
     * Analyse complète d'un tableau de gris : normalisation à
     * 256 px de plus grand côté, puis statistiques. C'est le point
     * d'entrée à utiliser côté Android (une miniature ~320-512 px
     * suffit en entrée ; passer la pleine résolution ne sert à rien
     * et coûte de la mémoire).
     */
    public static ImageStats analyzeGray(int[] gray, int width, int height) {
        requireGray(gray, width, height);
        int[] size = normalizedSize(width, height);
        int[] normalized = (size[0] == width && size[1] == height)
                ? gray
                : resizeGray(gray, width, height, size[0], size[1]);
        return imageStats(normalized, size[0], size[1]);
    }

    /**
     * Statistiques sur un gris DÉJÀ normalisé (voir analyzeGray).
     * Variance du laplacien (noyau 0 1 0 / 1 -4 1 / 0 1 0) sur les
     * pixels intérieurs, énergie de gradient, luminance et ratios.
     */
    public static ImageStats imageStats(int[] gray, int width, int height) {
        requireGray(gray, width, height);
        int count = width * height;
        double sum = 0.0;
        int dark = 0;
        int bright = 0;
        for (int i = 0; i < count; i++) {
            int v = clampGray(gray[i]);
            sum += v;
            if (v < 16) dark++;
            if (v > 239) bright++;
        }
        double mean = sum / count;
        double variance = 0.0;
        for (int i = 0; i < count; i++) {
            double d = clampGray(gray[i]) - mean;
            variance += d * d;
        }
        double stdDev = Math.sqrt(variance / count);

        double lapSum = 0.0;
        double lapSquareSum = 0.0;
        double gradientSum = 0.0;
        int edges = 0;
        int interior = 0;
        for (int y = 1; y < height - 1; y++) {
            int row = y * width;
            for (int x = 1; x < width - 1; x++) {
                int center = clampGray(gray[row + x]);
                int lap = clampGray(gray[row - width + x])
                        + clampGray(gray[row + width + x])
                        + clampGray(gray[row + x - 1])
                        + clampGray(gray[row + x + 1])
                        - 4 * center;
                lapSum += lap;
                lapSquareSum += (double) lap * lap;
                if (Math.abs(lap) > 30) edges++;
                int gx = clampGray(gray[row + x + 1])
                        - clampGray(gray[row + x - 1]);
                int gy = clampGray(gray[row + width + x])
                        - clampGray(gray[row - width + x]);
                gradientSum += (double) gx * gx + (double) gy * gy;
                interior++;
            }
        }
        double lapVariance = 0.0;
        double gradientEnergy = 0.0;
        double edgeRatio = 0.0;
        if (interior > 0) {
            double lapMean = lapSum / interior;
            lapVariance = Math.max(0.0,
                    lapSquareSum / interior - lapMean * lapMean);
            gradientEnergy = gradientSum / interior;
            edgeRatio = (double) edges / interior;
        }
        return new ImageStats(width, height, lapVariance, gradientEnergy,
                mean, stdDev, edgeRatio,
                (double) dark / count, (double) bright / count);
    }

    /** Variance du laplacien seule, sur gris déjà normalisé. */
    public static double laplacianVariance(int[] gray, int width, int height) {
        return imageStats(gray, width, height).laplacianVariance;
    }

    /**
     * Verdict flou prudent. L'ordre des gardes compte : trop petite,
     * trop sombre/cramée ou trop uniforme => indéterminée, JAMAIS
     * « floue » (un ciel net, un mur, une photo de nuit ou un fond
     * de capture d'écran ne doivent pas finir dans la corbeille).
     * Ne rend LIKELY_BLURRY que si la texture existe mais que les
     * contours ont disparu.
     */
    public static BlurVerdict blurVerdict(ImageStats stats) {
        if (stats == null) return BlurVerdict.TOO_SMALL;
        if (Math.min(stats.width, stats.height) < MIN_JUDGEABLE_SHORT_SIDE) {
            return BlurVerdict.TOO_SMALL;
        }
        if (stats.meanLuminance < TOO_DARK_MAX_MEAN_LUMINANCE
                || stats.meanLuminance > TOO_BRIGHT_MIN_MEAN_LUMINANCE
                || stats.luminanceStdDev < LOW_TEXTURE_MAX_LUMINANCE_STDDEV
                || (stats.edgeRatio < LOW_TEXTURE_MAX_EDGE_RATIO
                        && stats.gradientEnergy
                                < LOW_TEXTURE_MAX_GRADIENT_ENERGY)) {
            return BlurVerdict.INDETERMINATE_LOW_TEXTURE;
        }
        if (stats.laplacianVariance < BLUR_LIKELY_MAX_LAPLACIAN_VARIANCE) {
            return BlurVerdict.LIKELY_BLURRY;
        }
        if (stats.laplacianVariance < BLUR_POSSIBLE_MAX_LAPLACIAN_VARIANCE) {
            return BlurVerdict.POSSIBLY_BLURRY;
        }
        return BlurVerdict.SHARP;
    }

    /**
     * Candidates « photos floues », plus floues d'abord (variance
     * croissante), dédupliquées par uri. includePossible=false ne
     * garde que LIKELY_BLURRY : c'est le réglage à montrer par
     * défaut ; POSSIBLY_BLURRY relève d'un second niveau explicite.
     */
    public static List<Candidate> blurCandidates(List<Candidate> candidates,
                                                 boolean includePossible) {
        List<Candidate> out = new ArrayList<>();
        for (Candidate c : dedupeByUri(candidates)) {
            if (c.isBlurCandidate(includePossible)) out.add(c);
        }
        Collections.sort(out, (a, b) -> {
            double sa = Double.isNaN(a.sharpness)
                    ? Double.MAX_VALUE : a.sharpness;
            double sb = Double.isNaN(b.sharpness)
                    ? Double.MAX_VALUE : b.sharpness;
            int bySharpness = Double.compare(sa, sb);
            return bySharpness != 0 ? bySharpness
                    : Long.compare(b.sizeBytes, a.sizeBytes);
        });
        return out;
    }

    // ---- Espace récupérable -----------------------------------------------------

    /** Total récupérable des groupes (groupes disjoints supposés,
     *  ce que groupSimilar garantit). */
    public static long reclaimableBytes(List<SimilarGroup> groups) {
        long total = 0L;
        if (groups == null) return 0L;
        for (SimilarGroup group : groups) total += group.reclaimableBytes();
        return total;
    }

    /**
     * Total récupérable toutes catégories confondues (similaires +
     * floues, par exemple), dédupliqué par uri : une photo à la fois
     * copie en trop et floue ne compte qu'une fois, et la copie
     * gardée d'un groupe n'est jamais comptée même si elle apparaît
     * aussi dans la liste des floues. C'est le chiffre à afficher.
     */
    public static long totalUniqueReclaimable(List<SimilarGroup> groups,
                                              List<Candidate> extraCandidates) {
        Map<String, Long> byUri = new LinkedHashMap<>();
        Set<String> kept = new HashSet<>();
        if (groups != null) {
            for (SimilarGroup group : groups) kept.add(group.best().uri);
            for (SimilarGroup group : groups) {
                for (Candidate extra : group.extras()) {
                    byUri.put(extra.uri, extra.sizeBytes);
                }
            }
        }
        if (extraCandidates != null) {
            for (Candidate c : extraCandidates) {
                if (c != null && !kept.contains(c.uri)) {
                    byUri.put(c.uri, c.sizeBytes);
                }
            }
        }
        long total = 0L;
        for (String uri : kept) byUri.remove(uri);
        for (long bytes : byUri.values()) total += bytes;
        return total;
    }

    // ---- Cache incrémental : format de ligne --------------------------------------
    //
    // Une ligne TSV par média analysé, dans getFilesDir() côté Android
    // (pas getCacheDir : le système peut purger le cache et forcer un
    // rescan complet de 11 000 miniatures). Clé de validité :
    // uri + taille + date. ATTENTION : MediaItem.dateMillis est la
    // date de PRISE DE VUE (datetaken) quand elle existe, pas la date
    // de modification ; une retouche qui conserverait datetaken et la
    // taille exacte passerait inaperçue. La taille attrape l'immense
    // majorité des retouches ; le PLAN.md recommande d'ajouter
    // DATE_MODIFIED à MediaItem en vague 2 pour fermer ce trou.
    //
    // Format v1 (tabulations, uri échappée %25/%09/%0A/%0D) :
    //   1 <uri> <taille> <date> <largeur> <hauteur> <dHash hex16>
    //     <pHash hex16> <netteté x1000> <verdict ordinal|-1>
    // Ligne d'échec (décodage impossible, format non supporté...) :
    //   1 <uri> <taille> <date> FAIL <code raison>
    // Le cache négatif évite de retenter les fichiers illisibles à
    // chaque scan ; il s'invalide dès que taille ou date change.
    // Le statut favori n'est PAS mis en cache : il vient du Store,
    // relu à chaque regroupement.

    /** Une ligne de cache décodée : candidat analysé ou échec connu. */
    public static final class CacheEntry {
        public final String uri;
        public final long sizeBytes;
        public final long dateMillis;
        /** Null si échec d'analyse. */
        public final Candidate candidate;
        /** Code raison d'échec libre (0 = pas d'échec). */
        public final int failureCode;

        CacheEntry(String uri, long sizeBytes, long dateMillis,
                   Candidate candidate, int failureCode) {
            this.uri = uri;
            this.sizeBytes = sizeBytes;
            this.dateMillis = dateMillis;
            this.candidate = candidate;
            this.failureCode = failureCode;
        }

        public boolean isFailure() {
            return candidate == null;
        }

        /** La ligne décrit-elle encore ce média (uri+taille+date) ? */
        public boolean matches(String otherUri, long otherSizeBytes,
                               long otherDateMillis) {
            return uri.equals(otherUri)
                    && sizeBytes == otherSizeBytes
                    && dateMillis == otherDateMillis;
        }
    }

    /** Signature de validité d'une entrée de cache. */
    public static String cacheSignature(String uri, long sizeBytes,
                                        long dateMillis) {
        return uri + "|" + sizeBytes + "|" + dateMillis;
    }

    public static String encodeCacheLine(Candidate candidate) {
        return encodeCacheLine(candidate, candidate.dateMillis);
    }

    /**
     * Variante avec date de signature explicite : la date qui sert
     * à invalider le cache devrait être la date de MODIFICATION du
     * fichier, pas la date de prise de vue portée par le candidat
     * (voir l'avertissement ci-dessus). Au décodage, le candidat
     * reconstruit porte cette date de signature dans dateMillis :
     * l'appelant doit de toute façon refusionner avec le MediaItem
     * vivant (nom, favori, dates à jour) avant tout affichage.
     */
    public static String encodeCacheLine(Candidate candidate,
                                         long signatureDateMillis) {
        StringBuilder sb = new StringBuilder();
        sb.append(CACHE_VERSION).append('\t');
        sb.append(escape(candidate.uri)).append('\t');
        sb.append(candidate.sizeBytes).append('\t');
        sb.append(signatureDateMillis).append('\t');
        sb.append(candidate.width).append('\t');
        sb.append(candidate.height).append('\t');
        sb.append(toHex16(candidate.dHash)).append('\t');
        sb.append(toHex16(candidate.pHash)).append('\t');
        sb.append(Double.isNaN(candidate.sharpness)
                ? -1L : Math.round(candidate.sharpness * 1000.0)).append('\t');
        sb.append(candidate.verdict == null
                ? -1 : candidate.verdict.ordinal());
        return sb.toString();
    }

    public static String encodeCacheFailure(String uri, long sizeBytes,
                                            long dateMillis, int failureCode) {
        return CACHE_VERSION + "\t" + escape(uri == null ? "" : uri) + "\t"
                + Math.max(0L, sizeBytes) + "\t" + dateMillis
                + "\tFAIL\t" + failureCode;
    }

    /**
     * Décode une ligne de cache ; null si ligne illisible, tronquée
     * ou d'une autre version (l'appelant réanalysera le média, ce
     * qui est toujours sûr). Ne lève jamais d'exception.
     */
    public static CacheEntry parseCacheLine(String line) {
        if (line == null) return null;
        try {
            String[] parts = line.split("\t", -1);
            if (parts.length < 4) return null;
            if (Integer.parseInt(parts[0]) != CACHE_VERSION) return null;
            String uri = unescape(parts[1]);
            long sizeBytes = Long.parseLong(parts[2]);
            long dateMillis = Long.parseLong(parts[3]);
            if (parts.length >= 6 && "FAIL".equals(parts[4])) {
                return new CacheEntry(uri, sizeBytes, dateMillis, null,
                        Integer.parseInt(parts[5]));
            }
            if (parts.length < 10) return null;
            int width = Integer.parseInt(parts[4]);
            int height = Integer.parseInt(parts[5]);
            long dHash = parseHex16(parts[6]);
            long pHash = parseHex16(parts[7]);
            long sharpnessMilli = Long.parseLong(parts[8]);
            double sharpness = sharpnessMilli < 0
                    ? Double.NaN : sharpnessMilli / 1000.0;
            int verdictOrdinal = Integer.parseInt(parts[9]);
            BlurVerdict verdict = verdictOrdinal >= 0
                    && verdictOrdinal < BlurVerdict.values().length
                    ? BlurVerdict.values()[verdictOrdinal] : null;
            Candidate candidate = new Candidate(uri, sizeBytes, width, height,
                    dateMillis, dHash, pHash, sharpness, verdict, false);
            return new CacheEntry(uri, sizeBytes, dateMillis, candidate, 0);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String toHex16(long value) {
        String hex = Long.toHexString(value);
        StringBuilder sb = new StringBuilder(16);
        for (int i = hex.length(); i < 16; i++) sb.append('0');
        return sb.append(hex).toString();
    }

    private static long parseHex16(String hex) {
        if (hex == null || hex.length() != 16) {
            throw new NumberFormatException("hex16 attendu");
        }
        return Long.parseUnsignedLong(hex, 16);
    }

    private static String escape(String value) {
        return value.replace("%", "%25")
                .replace("\t", "%09")
                .replace("\n", "%0A")
                .replace("\r", "%0D");
    }

    private static String unescape(String value) {
        return value.replace("%09", "\t")
                .replace("%0A", "\n")
                .replace("%0D", "\r")
                .replace("%25", "%");
    }

    // Comparateur exposé pour les tris d'interface (récupérable d'abord).
    public static final Comparator<SimilarGroup> GROUP_BY_RECLAIMABLE =
            (a, b) -> Long.compare(b.reclaimableBytes(), a.reclaimableBytes());
}
