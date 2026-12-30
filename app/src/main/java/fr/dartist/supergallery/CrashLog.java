package fr.dartist.supergallery;

import android.content.Context;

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
 * Journal du dernier crash, 100 % local : écrit dans l'espace privé de
 * l'application, consultable/copiable depuis Réglages > À propos pour
 * pouvoir l'envoyer manuellement. Aucun envoi réseau automatique.
 */
public final class CrashLog {

    private static boolean installed = false;

    private CrashLog() {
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
                try (FileWriter writer = new FileWriter(file(app), false)) {
                    writer.write("Super Gallery — crash du " + stamp + "\n");
                    writer.write("Thread : " + thread.getName() + "\n\n");
                    writer.write(trace.toString());
                }
            } catch (Exception ignored) {
                // Le journal ne doit jamais masquer le crash d'origine.
            }
            if (previous != null) previous.uncaughtException(thread, error);
        });
    }

    public static File file(Context context) {
        return new File(context.getFilesDir(), "dernier-crash.txt");
    }

    /** Contenu du journal, ou null s'il n'y a aucun crash enregistré. */
    public static String read(Context context) {
        try {
            File file = file(context);
            if (!file.exists() || file.length() == 0) return null;
            byte[] bytes = Files.readAllBytes(file.toPath());
            return new String(bytes, StandardCharsets.UTF_8);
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
