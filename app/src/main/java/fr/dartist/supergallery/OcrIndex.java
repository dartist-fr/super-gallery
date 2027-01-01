package fr.dartist.supergallery;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.common.MlKit;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.io.InputStream;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Recherche de texte dans les captures (0.7.0) : OCR ML Kit Latin
 * non embarqué (modèle téléchargé une fois par Google Play
 * services, comme le sticker ; ~260 Ko d'APK par architecture
 * contre ~4 Mo embarqué). Reconnaissance entièrement sur
 * l'appareil : les captures et le texte reconnu ne sont jamais
 * envoyés. Index incrémental, annulable, stocké localement.
 *
 * Étiquettes auto type Vehicle/Sport/Chats de la référence : pas
 * de méthode locale fiable sans modèle d'étiquetage supplémentaire,
 * donc absentes et dites — pas de fausses étiquettes.
 */
public final class OcrIndex {

    private static volatile boolean mlKitReady = false;

    private OcrIndex() {
    }

    /** Initialisation ML Kit exactement une fois (leçon 0.6.2/0.6.4). */
    private static void ensureMlKit(Context context) {
        if (mlKitReady) return;
        synchronized (OcrIndex.class) {
            if (mlKitReady) return;
            try {
                MlKit.initialize(context.getApplicationContext());
            } catch (IllegalStateException already) {
                // Déjà initialisé (provider ou sticker) : succès.
                if (!StickerLogic.isAlreadyInitialized(
                        already.getClass().getSimpleName(),
                        already.getMessage())) throw already;
            }
            mlKitReady = true;
        }
    }

    public interface Progress {
        void onProgress(int done, int total, boolean finished, String error);
    }

    /**
     * Indexe les captures pas encore lues, en arrière-plan.
     * cancelled[0] à vrai arrête proprement entre deux captures.
     */
    public static void indexScreenshots(Context context,
                                        List<MediaItem> screenshots,
                                        boolean[] cancelled,
                                        Progress progress) {
        EphemeralStore store = new EphemeralStore(context);
        new Thread(() -> {
            int total = 0;
            for (MediaItem item : screenshots) {
                if (!store.hasOcr(item.uri)) total++;
            }
            int done = 0;
            String error = null;
            TextRecognizer recognizer = null;
            try {
                ensureMlKit(context);
                recognizer = TextRecognition.getClient(
                        new TextRecognizerOptions.Builder().build());
                for (MediaItem item : screenshots) {
                    if (cancelled != null && cancelled[0]) break;
                    if (store.hasOcr(item.uri)) continue;
                    String text = recognize(context, recognizer, item);
                    store.putOcrText(item.uri, text == null ? "" : text);
                    done++;
                    if (progress != null) {
                        progress.onProgress(done, total, false, null);
                    }
                }
            } catch (Throwable e) {
                // Modèle pas encore téléchargé, Play services absent…
                error = e.getClass().getSimpleName();
                CrashLog.record(context, "captures éphémères (OCR)",
                        "reconnaissance de texte indisponible", error);
            } finally {
                if (recognizer != null) {
                    try {
                        recognizer.close();
                    } catch (Exception ignored) {
                    }
                }
                if (progress != null) {
                    progress.onProgress(done, total, true, error);
                }
            }
        }, "pixelle-ocr").start();
    }

    private static String recognize(Context context,
                                    TextRecognizer recognizer,
                                    MediaItem item) {
        Bitmap bitmap = decodeBounded(context, item.uri, 1600);
        if (bitmap == null) return "";
        try {
            return Tasks.await(recognizer.process(
                            InputImage.fromBitmap(bitmap, 0)),
                    30, TimeUnit.SECONDS).getText();
        } catch (Exception e) {
            return "";
        } finally {
            bitmap.recycle();
        }
    }

    private static Bitmap decodeBounded(Context context, String uri,
                                        int maxDimension) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream in = context.getContentResolver()
                .openInputStream(Uri.parse(uri))) {
            if (in == null) return null;
            BitmapFactory.decodeStream(in, null, bounds);
        } catch (Exception e) {
            return null;
        }
        int sample = 1;
        while (Math.max(bounds.outWidth, bounds.outHeight) / (sample * 2)
                >= maxDimension) {
            sample *= 2;
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        try (InputStream in = context.getContentResolver()
                .openInputStream(Uri.parse(uri))) {
            if (in == null) return null;
            return BitmapFactory.decodeStream(in, null, options);
        } catch (Exception e) {
            return null;
        }
    }
}
