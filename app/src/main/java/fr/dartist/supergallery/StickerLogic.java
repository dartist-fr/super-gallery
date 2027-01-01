package fr.dartist.supergallery;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Logique pure du sticker (0.6.0) : masque de confiance ML Kit ->
 * alpha du sujet, contour blanc par dilatation du masque, bornes de
 * recadrage, nom de fichier. Aucune dépendance Android : testée en JVM.
 */
public final class StickerLogic {

    /**
     * Grand côté maximal de l'image détourée (mémoire bornée).
     * 1600 depuis la 0.6.1 (2048 en 0.6.0) : moins de pression
     * mémoire/native pendant le détourage ML Kit, qualité sticker
     * inchangée à l'écran et en partage.
     */
    public static final int MAX_DIMENSION = 1600;
    /**
     * Grand côté maximal de l'image envoyée à ML Kit (0.6.5).
     * 1024, comme un usage « photo » raisonnable : le modèle beta
     * a crashé en natif à 1600 avec masque premier plan + masques
     * multi-sujets combinés (retour terrain 0.6.4, photo d'objet).
     * Le masque obtenu est ré-agrandi à la taille d'affichage.
     */
    public static final int MLKIT_MAX_DIMENSION = 1024;
    /** Moteur principal : ML Kit Subject (personnes, animaux, objets). */
    public static final int ENGINE_MLKIT = 0;
    /**
     * Moteur de secours embarqué (0.6.5) : U²-Netp généraliste
     * (objet saillant : personnes, animaux, objets), hors ligne,
     * aucun Play services. Déclenché automatiquement si ML Kit
     * échoue, ne trouve rien ou meurt en natif.
     */
    public static final int ENGINE_U2NET = 1;
    /** Entrée carrée du modèle U²-Netp. */
    public static final int U2NET_INPUT = 320;
    /** En dessous, ML Kit ne détecte rien de fiable (doc : 512 mini). */
    public static final int MIN_DIMENSION = 64;
    /** Part minimale de pixels « sujet » pour accepter un détourage. */
    public static final float MIN_SUBJECT_FRACTION = 0.002f;
    /** Au-delà, le « sujet » est toute l'image : pas un sticker. */
    public static final float MAX_SUBJECT_FRACTION = 0.985f;

    private StickerLogic() {
    }

    /**
     * Appui long sticker autorisé (0.6.6) : photo courante seulement.
     * Retour terrain 0.6.5 : après un premier sticker, l'appui long
     * sur une autre image (page voisine promue par le pager) ne
     * relançait rien, car l'écouteur n'était posé que sur la page
     * créée comme courante. L'écouteur est maintenant posé sur
     * toutes les pages photo et ce garde-fou décide au moment du
     * geste, selon la page réellement courante.
     */
    public static boolean canOpenSticker(boolean isCurrent, boolean isVideo,
                                         boolean inVault, boolean trashed) {
        return isCurrent && !isVideo && !inVault && !trashed;
    }

    /**
     * Détail d'erreur lisible et journalisable (0.6.2) : classe,
     * code numérique quand l'API en fournit un (ApiException
     * statusCode, MlKitException errorCode), message tronqué.
     * Jamais de nom de photo ni d'URI : l'appelant ne passe que
     * l'erreur de l'API.
     */
    public static String errorDetail(String className, Integer code,
                                     String message) {
        StringBuilder out = new StringBuilder();
        out.append(className == null || className.isEmpty()
                ? "Erreur inconnue" : className);
        if (code != null) out.append(" (code ").append(code).append(')');
        if (message != null && !message.trim().isEmpty()) {
            String clean = message.trim();
            if (clean.length() > 160) clean = clean.substring(0, 160) + "…";
            out.append(" : ").append(clean);
        }
        return out.toString();
    }

    /**
     * L'erreur d'initialisation ML Kit est-elle le cas bénin
     * « déjà initialisé » (0.6.4) ? Bytecode common-18.10.0 :
     * MlKit.initialize() délègue à MlKitContext.zza(), qui lève
     * IllegalStateException « MlKitContext is already initialized »
     * dès le 2e appel dans le même processus — l'API publique n'est
     * PAS idempotente (contrairement à initializeIfNeeded, interne).
     * Ce cas précis vaut succès : le contexte existe, le flux
     * continue. Toute autre IllegalStateException reste une erreur.
     */
    public static boolean isAlreadyInitialized(String className,
                                               String message) {
        return "IllegalStateException".equals(className)
                && message != null
                && message.contains("already initialized");
    }

    /** Faut-il encore appeler MlKit.initialize() dans ce processus ? */
    public static boolean shouldInitialize(boolean alreadyDone) {
        return !alreadyDone;
    }

    /** Nom lisible d'un état ModuleInstall (valeurs officielles). */
    public static String installStateName(int state) {
        switch (state) {
            case 1: return "STATE_PENDING";
            case 2: return "STATE_DOWNLOADING";
            case 3: return "STATE_DOWNLOAD_PAUSED";
            case 4: return "STATE_INSTALLING";
            case 5: return "STATE_COMPLETED";
            case 6: return "STATE_FAILED";
            case 7: return "STATE_CANCELED";
            default: return "STATE_" + state;
        }
    }

    /**
     * Alpha 0..255 depuis la confiance 0..1 : seuil doux entre 0,35 et
     * 0,65 pour un bord antialiasé plutôt qu'un escalier.
     */
    public static int alphaForConfidence(float confidence) {
        if (confidence <= 0.35f) return 0;
        if (confidence >= 0.65f) return 255;
        float t = (confidence - 0.35f) / 0.30f;
        // Adoucissement smoothstep.
        t = t * t * (3f - 2f * t);
        return Math.round(t * 255f);
    }

    /** Rayon du contour blanc, proportionnel à la taille de l'image. */
    public static int outlineRadius(int width, int height) {
        int max = Math.max(width, height);
        int radius = Math.round(max * 0.008f);
        return Math.max(3, Math.min(18, radius));
    }

    /**
     * Dilatation d'un masque alpha par transformée de distance en
     * chanfrein (deux passes) : chaque pixel reçoit l'alpha du contour
     * selon sa distance au sujet, avec fondu sur les 2 derniers pixels
     * pour un bord lisse. Retourne un nouveau tableau w*h (0..255).
     */
    public static int[] dilateOutline(int[] alpha, int width, int height,
                                      int radius) {
        int n = width * height;
        int[] out = new int[n];
        if (radius <= 0) {
            System.arraycopy(alpha, 0, out, 0, Math.min(n, alpha.length));
            return out;
        }
        final float inf = 1e9f;
        float[] dist = new float[n];
        for (int i = 0; i < n; i++) {
            dist[i] = alpha[i] > 0 ? 0f : inf;
        }
        final float diag = 1.41421356f;
        // Passe avant (haut-gauche -> bas-droite).
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int i = y * width + x;
                float d = dist[i];
                if (x > 0) d = Math.min(d, dist[i - 1] + 1f);
                if (y > 0) {
                    d = Math.min(d, dist[i - width] + 1f);
                    if (x > 0) d = Math.min(d, dist[i - width - 1] + diag);
                    if (x < width - 1) {
                        d = Math.min(d, dist[i - width + 1] + diag);
                    }
                }
                dist[i] = d;
            }
        }
        // Passe arrière (bas-droite -> haut-gauche).
        for (int y = height - 1; y >= 0; y--) {
            for (int x = width - 1; x >= 0; x--) {
                int i = y * width + x;
                float d = dist[i];
                if (x < width - 1) d = Math.min(d, dist[i + 1] + 1f);
                if (y < height - 1) {
                    d = Math.min(d, dist[i + width] + 1f);
                    if (x < width - 1) {
                        d = Math.min(d, dist[i + width + 1] + diag);
                    }
                    if (x > 0) d = Math.min(d, dist[i + width - 1] + diag);
                }
                dist[i] = d;
            }
        }
        for (int i = 0; i < n; i++) {
            float d = dist[i];
            if (d <= radius - 1f) {
                out[i] = 255;
            } else if (d < radius + 1f) {
                float t = (radius + 1f - d) / 2f;
                out[i] = Math.round(t * t * (3f - 2f * t) * 255f);
            } else {
                out[i] = 0;
            }
            // Le sujet lui-même garde au moins son alpha propre.
            if (alpha[i] > out[i]) out[i] = alpha[i];
        }
        return out;
    }

    /**
     * Bornes [gauche, haut, droite, bas) des pixels alpha > 0, élargies
     * de la marge et bornées à l'image. Null si le masque est vide.
     */
    public static int[] bounds(int[] alpha, int width, int height,
                               int margin) {
        int left = width;
        int top = height;
        int right = -1;
        int bottom = -1;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (alpha[y * width + x] > 0) {
                    if (x < left) left = x;
                    if (x > right) right = x;
                    if (y < top) top = y;
                    if (y > bottom) bottom = y;
                }
            }
        }
        if (right < 0) return null;
        return new int[]{
                Math.max(0, left - margin),
                Math.max(0, top - margin),
                Math.min(width, right + 1 + margin),
                Math.min(height, bottom + 1 + margin)};
    }

    /** Part de pixels sujet (confiance > 0,5) dans le masque. */
    public static float subjectFraction(float[] confidence) {
        if (confidence == null || confidence.length == 0) return 0f;
        int count = 0;
        for (float c : confidence) {
            if (c > 0.5f) count++;
        }
        return (float) count / confidence.length;
    }

    /** Un détourage est-il présentable comme sticker ? */
    public static boolean isUsableSubject(float fraction) {
        return fraction >= MIN_SUBJECT_FRACTION
                && fraction <= MAX_SUBJECT_FRACTION;
    }

    /** Dimensions bornées à MAX_DIMENSION, proportions conservées. */
    public static int[] fitDimensions(int width, int height) {
        if (width <= 0 || height <= 0) return new int[]{0, 0};
        int max = Math.max(width, height);
        if (max <= MAX_DIMENSION) return new int[]{width, height};
        float scale = (float) MAX_DIMENSION / max;
        return new int[]{Math.max(1, Math.round(width * scale)),
                Math.max(1, Math.round(height * scale))};
    }

    /** Nom du PNG enregistré : Sticker_AAAAMMJJ_HHMMSS.png. */
    public static String fileName(long millis) {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.setTimeInMillis(millis);
        return String.format(Locale.US,
                "Sticker_%04d%02d%02d_%02d%02d%02d.png",
                cal.get(java.util.Calendar.YEAR),
                cal.get(java.util.Calendar.MONTH) + 1,
                cal.get(java.util.Calendar.DAY_OF_MONTH),
                cal.get(java.util.Calendar.HOUR_OF_DAY),
                cal.get(java.util.Calendar.MINUTE),
                cal.get(java.util.Calendar.SECOND));
    }

    // ---- Transfert des masques entre processus (0.6.1) --------------------
    // Le détourage tourne dans un processus séparé (:sticker) pour
    // qu'un crash natif ML Kit ne tue pas l'application. Les masques
    // sont trop gros pour Binder : ils transitent par un fichier
    // privé au format ci-dessous, encodé/décodé ici en logique pure.

    private static final int MASK_MAGIC = 0x50584D31; // "PXM1"
    /** Plafond anti-fichier corrompu : 16 sujets de 1600x1600 max. */
    private static final int MAX_MASK_PIXELS = 1600 * 1600;
    private static final int MAX_MASK_SUBJECTS = 16;

    /** Masques décodés : dimensions image + un masque plein cadre par sujet. */
    public static final class MaskSet {
        public final int width;
        public final int height;
        public final List<float[]> masks;

        MaskSet(int width, int height, List<float[]> masks) {
            this.width = width;
            this.height = height;
            this.masks = masks;
        }
    }

    /** Encode les masques plein cadre (float par pixel) en octets. */
    public static byte[] encodeMasks(int width, int height,
                                     List<float[]> masks)
            throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeInt(MASK_MAGIC);
        out.writeInt(width);
        out.writeInt(height);
        out.writeInt(masks == null ? 0 : masks.size());
        if (masks != null) {
            for (float[] mask : masks) {
                for (float value : mask) out.writeFloat(value);
            }
        }
        out.flush();
        return bytes.toByteArray();
    }

    /**
     * Décode un fichier de masques. Null si illisible, tronqué ou
     * hors bornes : jamais d'allocation géante sur données douteuses.
     */
    public static MaskSet decodeMasks(byte[] bytes) {
        if (bytes == null || bytes.length < 16) return null;
        try {
            DataInputStream in = new DataInputStream(
                    new ByteArrayInputStream(bytes));
            if (in.readInt() != MASK_MAGIC) return null;
            int width = in.readInt();
            int height = in.readInt();
            int count = in.readInt();
            if (width <= 0 || height <= 0 || count < 0
                    || count > MAX_MASK_SUBJECTS
                    || (long) width * height > MAX_MASK_PIXELS) {
                return null;
            }
            int pixels = width * height;
            if (bytes.length < 16L + (long) count * pixels * 4L) {
                return null;
            }
            List<float[]> masks = new ArrayList<>();
            for (int s = 0; s < count; s++) {
                float[] mask = new float[pixels];
                for (int i = 0; i < pixels; i++) mask[i] = in.readFloat();
                masks.add(mask);
            }
            return new MaskSet(width, height, masks);
        } catch (IOException | OutOfMemoryError e) {
            return null;
        }
    }

    /**
     * Index du sujet à montrer en premier : le plus grand (surface de
     * sa boîte), -1 si aucun.
     */
    public static int largestSubject(int[] widths, int[] heights) {
        if (widths == null || heights == null) return -1;
        int best = -1;
        long bestArea = -1;
        int n = Math.min(widths.length, heights.length);
        for (int i = 0; i < n; i++) {
            long area = (long) Math.max(0, widths[i])
                    * Math.max(0, heights[i]);
            if (area > bestArea) {
                bestArea = area;
                best = i;
            }
        }
        return best;
    }

    // ---- Échelle des moteurs (0.6.5) -------------------------------------
    // ML Kit Subject beta a crashé en natif sur le Pixel de test
    // (0.6.0 en processus principal, 0.6.4 en :sticker, photo
    // d'objet). Plutôt qu'un énième correctif au hasard, échelle :
    // 1) ML Kit simplifié façon Androidify (bitmap premier plan
    //    seul, 1024 px) — qualité maximale quand il répond ;
    // 2) U²-Netp embarqué, généraliste et hors ligne, en secours
    //    automatique. Un moteur personnes-uniquement (selfie) a
    //    été écarté : la photo de test est un objet.

    /** Moteur suivant après échec du moteur courant, -1 si épuisé. */
    public static int nextEngine(int engine) {
        return engine == ENGINE_MLKIT ? ENGINE_U2NET : -1;
    }

    /** Faut-il basculer automatiquement sur le moteur de secours ? */
    public static boolean shouldFallback(int engine,
                                         boolean fallbackEligible) {
        return fallbackEligible && nextEngine(engine) >= 0;
    }

    /** Dimensions bornées à un plafond donné, proportions conservées. */
    public static int[] fitDimensions(int width, int height, int cap) {
        if (width <= 0 || height <= 0 || cap <= 0) return new int[]{0, 0};
        int max = Math.max(width, height);
        if (max <= cap) return new int[]{width, height};
        float scale = (float) cap / max;
        return new int[]{Math.max(1, Math.round(width * scale)),
                Math.max(1, Math.round(height * scale))};
    }

    /**
     * Normalisation d'entrée U²-Netp (pré-traitement rembg/u2net :
     * moyennes et écarts ImageNet). Canal 0=R, 1=G, 2=B.
     */
    public static float u2netNormalize(int channel, int value255) {
        float[] mean = {0.485f, 0.456f, 0.406f};
        float[] std = {0.229f, 0.224f, 0.225f};
        int c = Math.max(0, Math.min(2, channel));
        return (value255 / 255f - mean[c]) / std[c];
    }

    /**
     * Normalisation min-max du masque U²-Netp (sortie sigmoïde d0,
     * comme rembg) : retourne une copie dans [0,1]. Masque plat =
     * copie inchangée bornée, jamais de division par zéro.
     */
    public static float[] normalizeMask(float[] mask) {
        if (mask == null) return new float[0];
        float min = Float.MAX_VALUE;
        float max = -Float.MAX_VALUE;
        for (float v : mask) {
            if (v < min) min = v;
            if (v > max) max = v;
        }
        float[] out = new float[mask.length];
        float range = max - min;
        for (int i = 0; i < mask.length; i++) {
            float v = range > 1e-6f ? (mask[i] - min) / range : mask[i];
            out[i] = Math.max(0f, Math.min(1f, v));
        }
        return out;
    }

    /**
     * Redimensionnement bilinéaire d'un masque float plein cadre
     * (320 U²-Netp ou 1024 ML Kit vers la taille d'affichage).
     * Alignement des coins, comme Bitmap.createScaledBitmap.
     */
    public static float[] resizeMask(float[] mask, int srcW, int srcH,
                                     int dstW, int dstH) {
        if (mask == null || srcW <= 0 || srcH <= 0
                || dstW <= 0 || dstH <= 0
                || mask.length < srcW * srcH) {
            return new float[0];
        }
        if (srcW == dstW && srcH == dstH) {
            float[] copy = new float[srcW * srcH];
            System.arraycopy(mask, 0, copy, 0, copy.length);
            return copy;
        }
        float[] out = new float[dstW * dstH];
        float scaleX = dstW > 1 ? (float) (srcW - 1) / (dstW - 1) : 0f;
        float scaleY = dstH > 1 ? (float) (srcH - 1) / (dstH - 1) : 0f;
        for (int y = 0; y < dstH; y++) {
            float fy = y * scaleY;
            int y0 = Math.min(srcH - 1, (int) fy);
            int y1 = Math.min(srcH - 1, y0 + 1);
            float ty = fy - y0;
            for (int x = 0; x < dstW; x++) {
                float fx = x * scaleX;
                int x0 = Math.min(srcW - 1, (int) fx);
                int x1 = Math.min(srcW - 1, x0 + 1);
                float tx = fx - x0;
                float top = mask[y0 * srcW + x0] * (1f - tx)
                        + mask[y0 * srcW + x1] * tx;
                float bottom = mask[y1 * srcW + x0] * (1f - tx)
                        + mask[y1 * srcW + x1] * tx;
                out[y * dstW + x] = top * (1f - ty) + bottom * ty;
            }
        }
        return out;
    }
}
