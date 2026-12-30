package fr.dartist.supergallery;

import java.util.Locale;

/**
 * Logique pure de l'éditeur vidéo : bornage de la zone de coupe
 * (minimum 0,5 s), échelle des timestamps selon la vitesse, rotation,
 * noms des copies et validation. Aucune dépendance Android : testable
 * sur une JVM ordinaire (voir tests/).
 *
 * L'enregistrement se fait sans réencodage (MediaExtractor/MediaMuxer) :
 * la coupe démarre donc à l'image-clé précédente et la vitesse modifie
 * les timestamps vidéo. Le son n'est conservé qu'à vitesse 1×, sans
 * coupe du son demandée.
 */
public final class VideoEditLogic {

    /** Durée minimale d'une zone de coupe : 0,5 seconde. */
    public static final long MIN_CLIP_MS = 500L;

    /** Vitesses proposées, dans l'ordre des pastilles de l'écran. */
    public static final double[] SPEEDS = {0.5d, 1.0d, 1.5d, 2.0d};

    /** Rotations ajoutées proposées (degrés horaires). */
    public static final int[] ROTATIONS = {0, 90, 180, 270};

    private VideoEditLogic() {
    }

    // ---- Zone de coupe -----------------------------------------------------

    /**
     * Borne une zone [startMs, endMs] dans [0, durationMs] en gardant au
     * moins MIN_CLIP_MS quand la vidéo est assez longue. Vidéo plus
     * courte que le minimum : toute la vidéo. Durée inconnue ou nulle :
     * {0, 0} (l'appelant doit refuser d'enregistrer, voir validate).
     * Retourne {début, fin}.
     */
    public static long[] clampTrim(long durationMs, long startMs, long endMs) {
        if (durationMs <= 0) return new long[]{0L, 0L};
        if (durationMs <= MIN_CLIP_MS) return new long[]{0L, durationMs};
        long start = clamp(startMs, 0L, durationMs - MIN_CLIP_MS);
        long end = clamp(endMs, start + MIN_CLIP_MS, durationMs);
        return new long[]{start, end};
    }

    /**
     * Borne le curseur de début sans déplacer la fin : le début reste
     * entre 0 et (fin - 0,5 s). Suppose une fin déjà bornée ; si la fin
     * est trop proche de 0, retourne 0.
     */
    public static long clampStart(long durationMs, long startMs, long endMs) {
        if (durationMs <= 0) return 0L;
        long maxStart = Math.min(endMs - MIN_CLIP_MS, durationMs - MIN_CLIP_MS);
        if (maxStart < 0) return 0L;
        return clamp(startMs, 0L, maxStart);
    }

    /**
     * Borne le curseur de fin sans déplacer le début : la fin reste
     * entre (début + 0,5 s) et la durée totale.
     */
    public static long clampEnd(long durationMs, long startMs, long endMs) {
        if (durationMs <= 0) return 0L;
        long minEnd = Math.min(startMs + MIN_CLIP_MS, durationMs);
        return clamp(endMs, minEnd, durationMs);
    }

    private static long clamp(long value, long min, long max) {
        if (max < min) return min;
        return Math.max(min, Math.min(max, value));
    }

    // ---- Vitesse et timestamps ----------------------------------------------

    /** Vrai si la vitesse fait partie des vitesses proposées. */
    public static boolean isValidSpeed(double speed) {
        for (double candidate : SPEEDS) {
            if (Math.abs(candidate - speed) < 0.0001d) return true;
        }
        return false;
    }

    /** Index de la vitesse proposée la plus proche (défaut 1×). */
    public static int nearestSpeedIndex(double speed) {
        int best = 1;
        double bestGap = Double.MAX_VALUE;
        for (int i = 0; i < SPEEDS.length; i++) {
            double gap = Math.abs(SPEEDS[i] - speed);
            if (gap < bestGap) {
                bestGap = gap;
                best = i;
            }
        }
        return best;
    }

    /** Libellé français d'une vitesse : « 0,5× », « 1× », « 1,5× », « 2× ». */
    public static String speedLabel(double speed) {
        double value = SPEEDS[nearestSpeedIndex(speed)];
        if (value == Math.floor(value)) {
            return String.format(Locale.FRENCH, "%d×", (long) value);
        }
        return String.format(Locale.FRENCH, "%.1f×", value);
    }

    /**
     * Timestamp de sortie (µs) d'un échantillon vidéo : origine ramenée
     * au début réel de la coupe (image-clé), puis divisée par la vitesse
     * (2× = timestamps deux fois plus rapprochés, 0,5× = deux fois plus
     * espacés). Jamais négatif ; vitesse invalide traitée comme 1×.
     */
    public static long scaleTimestampUs(long sampleTimeUs, long trimStartUs,
                                        double speed) {
        double factor = isValidSpeed(speed) ? speed : 1.0d;
        long relative = sampleTimeUs - trimStartUs;
        if (relative <= 0) return 0L;
        return Math.round(relative / factor);
    }

    /** Durée de la copie (ms) pour une zone coupée lue à cette vitesse. */
    public static long outputDurationMs(long startMs, long endMs, double speed) {
        long clip = Math.max(0L, endMs - startMs);
        double factor = isValidSpeed(speed) ? speed : 1.0d;
        return Math.round(clip / factor);
    }

    /**
     * Le son n'est conservé que si l'utilisateur ne l'a pas coupé ET que
     * la vitesse vaut 1× : sans réencodage, on ne peut pas étirer le son
     * en suivant les timestamps vidéo modifiés.
     */
    public static boolean audioKept(boolean mute, double speed) {
        return !mute && Math.abs(speed - 1.0d) < 0.0001d;
    }

    // ---- Rotation ------------------------------------------------------------

    /** Ramène un angle quelconque à 0, 90, 180 ou 270 (degrés horaires). */
    public static int normalizeRotation(int degrees) {
        int normalized = ((degrees % 360) + 360) % 360;
        int snapped = Math.round(normalized / 90f) * 90;
        return snapped == 360 ? 0 : snapped;
    }

    /**
     * Orientation à écrire dans la copie : rotation déjà présente dans la
     * vidéo source + rotation ajoutée par l'utilisateur, bornée à
     * 0/90/180/270 (valeur acceptée par MediaMuxer.setOrientationHint).
     */
    public static int combineRotation(int sourceDegrees, int addedDegrees) {
        return normalizeRotation(normalizeRotation(sourceDegrees)
                + normalizeRotation(addedDegrees));
    }

    // ---- Noms des copies ------------------------------------------------------

    /** Nom sans extension, nettoyé ; « vidéo » si rien d'utilisable. */
    public static String baseName(String name) {
        if (name == null) return "vidéo";
        String clean = name.replaceAll("[/\\\\:*?\"<>|]", " ").trim();
        int dot = clean.lastIndexOf('.');
        if (dot > 0) clean = clean.substring(0, dot).trim();
        clean = clean.replaceAll("\\s+", " ");
        if (clean.isEmpty() || clean.equals(".") || clean.equals("..")) {
            return "vidéo";
        }
        return clean.length() > 80 ? clean.substring(0, 80).trim() : clean;
    }

    /**
     * Nom de la copie vidéo : toujours en .mp4, car l'enregistrement sans
     * réencodage produit un conteneur MP4 quelle que soit la source.
     * « VID_1234.mkv » -> « VID_1234 (modifiée).mp4 ».
     */
    public static String editedVideoName(String name) {
        return baseName(name) + " (modifiée).mp4";
    }

    /**
     * Nom de la photo extraite de la vidéo, avec la position d'extraction
     * pour distinguer plusieurs extractions : « VID_1234 (image 0m05s).jpg ».
     */
    public static String framePhotoName(String name, long positionMs) {
        long totalSeconds = Math.max(0L, positionMs) / 1000L;
        long hours = totalSeconds / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        long seconds = totalSeconds % 60L;
        String stamp;
        if (hours > 0) {
            stamp = String.format(Locale.FRENCH, "%dh%02dm%02ds",
                    hours, minutes, seconds);
        } else {
            stamp = String.format(Locale.FRENCH, "%dm%02ds", minutes, seconds);
        }
        return baseName(name) + " (image " + stamp + ").jpg";
    }

    // ---- Validation et affichages ----------------------------------------------

    /**
     * Valide un enregistrement. Retourne null si tout est bon, sinon un
     * message d'erreur clair en français, affichable tel quel.
     */
    public static String validate(long durationMs, long startMs, long endMs,
                                  double speed, int addedRotation) {
        if (durationMs <= 0) {
            return "Durée de la vidéo inconnue : impossible de l'enregistrer.";
        }
        if (startMs < 0 || endMs > durationMs || endMs <= startMs) {
            return "Zone de coupe invalide : vérifiez les curseurs de début et de fin.";
        }
        if (durationMs > MIN_CLIP_MS && endMs - startMs < MIN_CLIP_MS) {
            return "La zone choisie est trop courte : gardez au moins 0,5 seconde.";
        }
        if (!isValidSpeed(speed)) {
            return "Vitesse non prise en charge : choisissez 0,5×, 1×, 1,5× ou 2×.";
        }
        int rotation = normalizeRotation(addedRotation);
        if (rotation != addedRotation) {
            return "Rotation non prise en charge : choisissez 0°, 90°, 180° ou 270°.";
        }
        return null;
    }

    /** Temps lisible : « 0:05,3 », « 1:02:03,0 » (dixièmes de seconde). */
    public static String formatTime(long ms) {
        long safe = Math.max(0L, ms);
        long tenths = (safe % 1000L) / 100L;
        long totalSeconds = safe / 1000L;
        long seconds = totalSeconds % 60L;
        long minutes = (totalSeconds / 60L) % 60L;
        long hours = totalSeconds / 3600L;
        if (hours > 0) {
            return String.format(Locale.FRENCH, "%d:%02d:%02d,%d",
                    hours, minutes, seconds, tenths);
        }
        return String.format(Locale.FRENCH, "%d:%02d,%d",
                minutes, seconds, tenths);
    }

    /**
     * Instants (ms) des miniatures de la timeline : count images réparties
     * régulièrement sur toute la vidéo, borné entre 1 et 24 miniatures
     * pour ne jamais saturer la mémoire ni le décodeur.
     */
    public static long[] frameTimes(long durationMs, int count) {
        int bounded = Math.max(1, Math.min(24, count));
        long[] times = new long[bounded];
        if (durationMs <= 0) return times;
        for (int i = 0; i < bounded; i++) {
            // Centre de chaque tranche : évite la première/dernière image noire.
            times[i] = Math.round(durationMs * (i + 0.5d) / bounded);
        }
        return times;
    }

    /** Pourcentage d'avancement borné 0..100 (progression d'enregistrement). */
    public static int progressPercent(long doneUs, long totalUs) {
        if (totalUs <= 0) return 100;
        long percent = Math.round(100.0d * Math.max(0L, doneUs) / totalUs);
        return (int) Math.max(0L, Math.min(100L, percent));
    }
}
