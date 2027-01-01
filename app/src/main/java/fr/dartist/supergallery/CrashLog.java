package fr.dartist.supergallery;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Journal des 3 derniers crashs (0.4.2), 100 % local : écrit dans
 * l'espace privé de l'application, consultable/copiable/partageable
 * depuis Réglages > À propos. Aucun envoi réseau automatique, aucun
 * nom de fichier ni URI : date, version, écran, type/dimensions/
 * taille du média, fil et pile seulement — de quoi identifier la
 * cause au prochain crash sans exposer la galerie.
 */
public final class CrashLog {

    private static boolean installed = false;
    private static volatile String contextLine = null;

    private CrashLog() {
    }

    /** Contexte courant (écran + média), mis à jour à chaque affichage. */
    public static void setContext(String screen, MediaItem item) {
        if (item == null) {
            contextLine = "Écran : " + (screen == null ? "inconnu" : screen);
        } else {
            contextLine = CrashLogic.contextLine(screen, item.isVideo,
                    item.width, item.height, item.sizeBytes, item.mimeType);
        }
    }

    public static void setScreen(String screen) {
        contextLine = "Écran : " + (screen == null ? "inconnu" : screen);
    }

    public static synchronized void install(Context context) {
        if (installed) return;
        installed = true;
        final Context app = context.getApplicationContext();
        final Thread.UncaughtExceptionHandler previous =
                Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                StringWriter trace = new StringWriter();
                error.printStackTrace(new PrintWriter(trace));
                String stamp = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss",
                        Locale.FRENCH).format(new Date());
                StringBuilder entry = new StringBuilder();
                entry.append("Pixelle — crash du ").append(stamp).append("\n");
                entry.append("Version : ").append(versionLabel(app)).append("\n");
                entry.append("Android : ").append(Build.VERSION.RELEASE)
                        .append(" (API ").append(Build.VERSION.SDK_INT).append(")\n");
                entry.append("Mémoire max appli : ")
                        .append(Runtime.getRuntime().maxMemory() / (1024 * 1024))
                        .append(" Mo\n");
                if (contextLine != null) entry.append(contextLine).append("\n");
                entry.append("Thread : ").append(thread.getName()).append("\n\n");
                entry.append(CrashLogic.sanitize(trace.toString()));
                append(app, entry.toString());
            } catch (Throwable ignored) {
                // Le journal ne doit jamais masquer le crash d'origine.
            }
            if (previous != null) previous.uncaughtException(thread, error);
        });
    }

    /**
     * Écrit une interruption constatée sans exception Java (0.6.1) :
     * crash natif ML Kit dans le processus détourage, processus tué,
     * erreur inattendue rattrapée. Même fichier, mêmes règles :
     * date, version, écran, type, détail nettoyé, aucun nom ni URI.
     */
    public static void record(Context context, String screen, String type,
                              String detail) {
        try {
            Context app = context.getApplicationContext();
            String stamp = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss",
                    Locale.FRENCH).format(new Date());
            append(app, CrashLogic.interruptionEntry(stamp,
                    versionLabel(app), screen, type, detail));
        } catch (Throwable ignored) {
            // Le journal ne doit jamais créer un crash de plus.
        }
    }

    /** Ajoute une entrée au fichier, écriture forcée sur disque. */
    private static void append(Context app, String entry) {
        synchronized (CrashLog.class) {
            try {
                String stored = read(app);
                byte[] bytes = CrashLogic.appendEntry(stored, entry)
                        .getBytes(StandardCharsets.UTF_8);
                File tmp = new File(app.getFilesDir(),
                        "dernier-crash-" + android.os.Process.myPid() + ".tmp");
                writeSynced(tmp, bytes);
                if (!tmp.renameTo(file(app))) {
                    writeSynced(file(app), bytes);
                    //noinspection ResultOfMethodCallIgnored
                    tmp.delete();
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static void writeSynced(File target, byte[] bytes)
            throws java.io.IOException {
        try (FileOutputStream out = new FileOutputStream(target, false)) {
            out.write(bytes);
            out.flush();
            try {
                out.getFD().sync();
            } catch (Throwable ignored) {
            }
        }
    }

    // ---- Marqueur détourage en cours (0.6.1) ------------------------------
    // Écrit avant l'appel ML Kit, effacé à la fin propre. S'il survit
    // au processus principal, le détourage a été interrompu sans
    // exception Java (crash natif) : on l'inscrit au journal au
    // démarrage suivant, sinon le journal resterait vide — c'est
    // exactement ce qui s'est passé en 0.6.0.

    private static File markerFile(Context context) {
        return new File(context.getFilesDir(), "sticker-en-cours.txt");
    }

    public static void markStickerStart(Context context, int width,
                                        int height) {
        try {
            writeSynced(markerFile(context),
                    CrashLogic.stickerMarker(System.currentTimeMillis(),
                            width, height)
                            .getBytes(StandardCharsets.UTF_8));
        } catch (Throwable ignored) {
        }
    }

    public static void clearStickerMarker(Context context) {
        try {
            //noinspection ResultOfMethodCallIgnored
            markerFile(context).delete();
        } catch (Throwable ignored) {
        }
    }

    /**
     * Au démarrage du processus principal : si un marqueur détourage
     * traîne, le détourage précédent ne s'est pas terminé proprement.
     * On l'inscrit au journal et on efface le marqueur.
     */
    public static void checkStaleStickerMarker(Context context) {
        try {
            File marker = markerFile(context);
            if (!marker.exists()) return;
            String content = new String(Files.readAllBytes(marker.toPath()),
                    StandardCharsets.UTF_8);
            int[] dims = CrashLogic.parseStickerMarker(content);
            clearStickerMarker(context);
            String detail = "Le détourage précédent ne s'est pas terminé : "
                    + "crash natif du modèle ML Kit ou processus interrompu "
                    + "pendant le détourage (aucune exception Java, donc "
                    + "rien dans le journal avant la 0.6.1)."
                    + (dims != null && dims[0] > 0
                    ? " Photo " + dims[0] + "x" + dims[1] + "." : "");
            record(context, "sticker", "interruption pendant le détourage",
                    detail);
        } catch (Throwable ignored) {
        }
    }

    private static String versionLabel(Context context) {
        try {
            PackageInfo info = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0);
            long code = Build.VERSION.SDK_INT >= 28
                    ? info.getLongVersionCode() : info.versionCode;
            return info.versionName + " (" + code + ")";
        } catch (Exception e) {
            return "inconnue";
        }
    }

    public static File file(Context context) {
        return new File(context.getFilesDir(), "dernier-crash.txt");
    }

    /** Contenu du journal (3 derniers crashs), ou null si aucun. */
    public static String read(Context context) {
        try {
            File file = file(context);
            if (!file.exists() || file.length() == 0) return null;
            byte[] bytes = Files.readAllBytes(file.toPath());
            String text = new String(bytes, StandardCharsets.UTF_8);
            return text.trim().isEmpty() ? null : text;
        } catch (Exception e) {
            return null;
        }
    }

    public static void clear(Context context) {
        try {
            //noinspection ResultOfMethodCallIgnored
            file(context).delete();
        } catch (Exception ignored) {
        }
    }
}
