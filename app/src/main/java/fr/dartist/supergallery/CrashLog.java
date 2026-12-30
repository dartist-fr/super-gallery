package fr.dartist.supergallery;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;

import java.io.File;
import java.io.FileWriter;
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
                entry.append("Super Gallery — crash du ").append(stamp).append("\n");
                entry.append("Version : ").append(versionLabel(app)).append("\n");
                entry.append("Android : ").append(Build.VERSION.RELEASE)
                        .append(" (API ").append(Build.VERSION.SDK_INT).append(")\n");
                entry.append("Mémoire max appli : ")
                        .append(Runtime.getRuntime().maxMemory() / (1024 * 1024))
                        .append(" Mo\n");
                if (contextLine != null) entry.append(contextLine).append("\n");
                entry.append("Thread : ").append(thread.getName()).append("\n\n");
                entry.append(sanitize(trace.toString()));
                synchronized (CrashLog.class) {
                    String stored = read(app);
                    File tmp = new File(app.getFilesDir(),
                            "dernier-crash.txt.tmp");
                    try (FileWriter writer = new FileWriter(tmp, false)) {
                        writer.write(CrashLogic.appendEntry(stored,
                                entry.toString()));
                    }
                    if (!tmp.renameTo(file(app))) {
                        try (FileWriter writer =
                                     new FileWriter(file(app), false)) {
                            writer.write(CrashLogic.appendEntry(stored,
                                    entry.toString()));
                        }
                        //noinspection ResultOfMethodCallIgnored
                        tmp.delete();
                    }
                }
            } catch (Throwable ignored) {
                // Le journal ne doit jamais masquer le crash d'origine.
            }
            if (previous != null) previous.uncaughtException(thread, error);
        });
    }

    /** Retire URI et chemins des messages d'exception de la pile. */
    private static String sanitize(String trace) {
        return trace
                .replaceAll("content://[^\\s\")]+", "content://…")
                .replaceAll("file://[^\\s\")]+", "file://…")
                .replaceAll("/storage/[^\\s\")]+", "/storage/…")
                .replaceAll("/data/[^\\s\")]+", "/data/…");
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
