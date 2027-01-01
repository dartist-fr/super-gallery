package fr.dartist.supergallery;

import android.app.Service;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;

import com.google.android.gms.common.moduleinstall.InstallStatusListener;
import com.google.android.gms.common.moduleinstall.ModuleInstall;
import com.google.android.gms.common.moduleinstall.ModuleInstallClient;
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest;
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate;
import com.google.android.gms.common.api.ApiException;
import com.google.mlkit.common.MlKit;
import com.google.mlkit.common.MlKitException;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.segmentation.subject.Subject;
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation;
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentationResult;
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenter;
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Détourage ML Kit dans un processus séparé (:sticker, 0.6.1).
 *
 * En 0.6.0, le détourage tournait dans le processus principal : le
 * modèle ML Kit (beta, code natif MediaPipe chargé depuis Play
 * services) a crashé pendant « Détourage du sujet… » et a emporté
 * toute l'application, sans exception Java — donc sans entrée au
 * journal de crash. Ici, un crash natif ne tue que ce processus :
 * l'écran sticker reste vivant, affiche un encadré honnête et
 * inscrit l'interruption au journal.
 *
 * Protocole Messenger : l'activité envoie MSG_SEGMENT (URI photo),
 * le service répond MSG_PROGRESS (texte d'état), puis MSG_RESULT
 * (fichier de masques privé + dimensions) ou MSG_ERROR (titre,
 * message, réessayable). Les masques transitent par fichier, trop
 * gros pour Binder. Tout est protégé par catch Throwable : aucune
 * erreur ML Kit/Play services ne doit sortir d'ici en crash Java.
 */
public class StickerService extends Service {

    public static final int MSG_SEGMENT = 1;
    public static final int MSG_PROGRESS = 2;
    public static final int MSG_RESULT = 3;
    public static final int MSG_ERROR = 4;

    public static final String KEY_URI = "uri";
    public static final String KEY_TEXT = "text";
    public static final String KEY_TITLE = "title";
    public static final String KEY_RETRY = "retry";
    public static final String KEY_FILE = "file";
    public static final String KEY_WIDTH = "width";
    public static final String KEY_HEIGHT = "height";
    public static final String KEY_DETAIL = "detail";

    private static final int MAX_SUBJECTS = 8;

    private final Handler main = new Handler(Looper.getMainLooper());
    private Messenger replyTo;
    private Bitmap source;
    private SubjectSegmenter segmenter;
    private ModuleInstallClient moduleClient;
    private InstallStatusListener installListener;
    private boolean busy = false;
    private boolean modelReady = false;

    /**
     * Initialisation ML Kit exactement une fois par processus
     * (0.6.4). Statique : survit à la recréation du service dans le
     * même processus :sticker ; un processus redémarré repart à
     * false, comme le contexte ML Kit lui-même.
     */
    private static volatile boolean mlKitInitialized = false;
    private static final Object MLKIT_INIT_LOCK = new Object();

    /**
     * Initialise ML Kit si ce n'est pas déjà fait dans ce processus.
     * Retour terrain 0.6.2 : initialize() appelé dans onCreate puis
     * avant getClient() levait « MlKitContext is already
     * initialized » — bytecode vérifié, l'API publique n'est pas
     * idempotente. Ici : garde statique, et le cas « déjà
     * initialisé » (provider passé avant nous, ou appel concurrent)
     * vaut succès, jamais encadré d'erreur.
     */
    private void ensureMlKitInitialized() {
        if (!StickerLogic.shouldInitialize(mlKitInitialized)) return;
        synchronized (MLKIT_INIT_LOCK) {
            if (!StickerLogic.shouldInitialize(mlKitInitialized)) return;
            try {
                MlKit.initialize(this);
            } catch (IllegalStateException error) {
                if (!StickerLogic.isAlreadyInitialized(
                        error.getClass().getSimpleName(),
                        error.getMessage())) {
                    throw error;
                }
                // Déjà initialisé dans ce processus : c'est le but.
            }
            mlKitInitialized = true;
        }
    }

    private final Messenger messenger = new Messenger(new Handler(
            Looper.getMainLooper(), msg -> {
        if (msg.what == MSG_SEGMENT) {
            replyTo = msg.replyTo;
            String uri = msg.getData() != null
                    ? msg.getData().getString(KEY_URI) : null;
            startSegmentation(uri);
            return true;
        }
        return false;
    }));

    @Override
    public void onCreate() {
        super.onCreate();
        CrashLog.install(this);
        // 0.6.2 : MlKitInitProvider sans android:process ne tourne
        // que dans le processus principal ; dans :sticker il faut
        // initialiser à la main. 0.6.4 : exactement une fois, l'API
        // publique n'est pas idempotente (retour terrain 0.6.2,
        // « MlKitContext is already initialized » au 2e appel).
        try {
            ensureMlKitInitialized();
        } catch (Throwable error) {
            CrashLog.record(this, "sticker",
                    "initialisation ML Kit impossible",
                    detailOf(error));
        }
        CrashLog.setScreen("sticker (processus détourage)");
    }

    @Override
    public IBinder onBind(Intent intent) {
        return messenger.getBinder();
    }

    /** Désenregistre le listener d'installation courant, s'il existe. */
    private void unregisterInstallListener() {
        try {
            if (moduleClient != null && installListener != null) {
                moduleClient.unregisterListener(installListener);
            }
        } catch (Throwable ignored) {
        }
        installListener = null;
    }

    @Override
    public void onDestroy() {
        unregisterInstallListener();
        try {
            if (segmenter != null) segmenter.close();
        } catch (Throwable ignored) {
        }
        segmenter = null;
        super.onDestroy();
    }

    // ---- Réponses vers l'activité -------------------------------------------

    private void send(int what, Bundle data) {
        Messenger target = replyTo;
        if (target == null) return;
        try {
            Message message = Message.obtain(null, what);
            message.setData(data);
            target.send(message);
        } catch (RemoteException | RuntimeException ignored) {
            // Activité partie : rien à faire, le résultat est abandonné.
        }
    }

    private void progress(String text) {
        Bundle data = new Bundle();
        data.putString(KEY_TEXT, text);
        send(MSG_PROGRESS, data);
    }

    private void fail(String title, String message, boolean retry,
                      Throwable cause) {
        busy = false;
        String detail = cause != null ? detailOf(cause) : null;
        if (cause != null) {
            CrashLog.record(this, "sticker",
                    "erreur de détourage rattrapée", detail);
        }
        Bundle data = new Bundle();
        data.putString(KEY_TITLE, title);
        data.putString(KEY_TEXT, message);
        data.putBoolean(KEY_RETRY, retry);
        if (detail != null) data.putString(KEY_DETAIL, detail);
        send(MSG_ERROR, data);
    }

    // ---- Détourage -------------------------------------------------------------

    /** Code d'erreur exact de l'API, pour journal et encadré. */
    static String detailOf(Throwable error) {
        Integer code = null;
        if (error instanceof ApiException) {
            code = ((ApiException) error).getStatusCode();
        } else if (error instanceof MlKitException) {
            code = ((MlKitException) error).getErrorCode();
        }
        return StickerLogic.errorDetail(
                error.getClass().getSimpleName(), code,
                error.getMessage());
    }

    private void startSegmentation(String uri) {
        if (busy) return;
        if (uri == null) {
            fail("Photo introuvable",
                    "Impossible de retrouver cette photo.", false, null);
            return;
        }
        busy = true;
        progress("Préparation du sticker…");
        new Thread(() -> {
            Bitmap decoded = null;
            try {
                decoded = ThumbLoader.decodeSampled(this, uri,
                        StickerLogic.MAX_DIMENSION,
                        StickerLogic.MAX_DIMENSION, false, 20_000_000L);
                if (decoded != null) {
                    int[] fit = StickerLogic.fitDimensions(
                            decoded.getWidth(), decoded.getHeight());
                    if (fit[0] != decoded.getWidth()
                            || fit[1] != decoded.getHeight()) {
                        Bitmap scaled = Bitmap.createScaledBitmap(
                                decoded, fit[0], fit[1], true);
                        if (scaled != decoded) decoded.recycle();
                        decoded = scaled;
                    }
                }
            } catch (Throwable error) {
                decoded = null;
            }
            final Bitmap bitmap = decoded;
            main.post(() -> {
                try {
                    if (bitmap == null
                            || bitmap.getWidth() < StickerLogic.MIN_DIMENSION
                            || bitmap.getHeight()
                            < StickerLogic.MIN_DIMENSION) {
                        fail("Photo illisible",
                                "Cette photo ne peut pas être détourée "
                                        + "(format ou taille inadaptés).",
                                false, null);
                        return;
                    }
                    // Référence gardée jusqu'à la fin : la bibliothèque
                    // native peut relire les pixels après la résolution
                    // de la tâche, ne jamais recycler avant le résultat.
                    source = bitmap;
                    ensureModelThenSegment();
                } catch (Throwable error) {
                    fail("Détourage impossible",
                            "Le détourage a échoué sur cette photo.",
                            true, error);
                }
            });
        }).start();
    }

    private SubjectSegmenter segmenter() {
        if (segmenter == null) {
            ensureMlKitInitialized();
            SubjectSegmenterOptions.SubjectResultOptions subjectOptions =
                    new SubjectSegmenterOptions.SubjectResultOptions.Builder()
                            .enableConfidenceMask()
                            .build();
            SubjectSegmenterOptions options =
                    new SubjectSegmenterOptions.Builder()
                            .enableForegroundConfidenceMask()
                            .enableMultipleSubjects(subjectOptions)
                            .build();
            segmenter = SubjectSegmentation.getClient(options);
        }
        return segmenter;
    }

    private void ensureModelThenSegment() {
        if (modelReady) {
            runSegmentation();
            return;
        }
        progress("Vérification du modèle de détourage…");
        try {
            moduleClient = ModuleInstall.getClient(this);
            moduleClient.areModulesAvailable(segmenter())
                    .addOnSuccessListener(response -> {
                        try {
                            if (response.areModulesAvailable()) {
                                modelReady = true;
                                runSegmentation();
                            } else {
                                downloadModel();
                            }
                        } catch (Throwable error) {
                            fail("Détourage indisponible",
                                    "Les services Google nécessaires au "
                                            + "détourage ne répondent pas "
                                            + "sur cet appareil.",
                                    true, error);
                        }
                    })
                    .addOnFailureListener(error -> {
                        try {
                            downloadModel();
                        } catch (Throwable failure) {
                            fail("Modèle non téléchargé",
                                    "Le modèle de détourage n'a pas pu "
                                            + "être téléchargé. Vérifiez la "
                                            + "connexion, puis réessayez.",
                                    true, failure);
                        }
                    });
        } catch (Throwable error) {
            fail("Détourage indisponible",
                    "Les services Google nécessaires au détourage ne "
                            + "répondent pas sur cet appareil.",
                    true, error);
        }
    }

    private void downloadModel() {
        progress("Téléchargement du modèle de détourage…\n"
                + "Une seule fois, ensuite tout se fait sur l'appareil.");
        // Listener à usage unique (comme les applis de référence) :
        // celui d'une tentative précédente ne doit pas refirer.
        unregisterInstallListener();
        installListener = update -> {
            try {
                int state = update.getInstallState();
                if (state == ModuleInstallStatusUpdate.InstallState
                        .STATE_DOWNLOADING) {
                    ModuleInstallStatusUpdate.ProgressInfo info =
                            update.getProgressInfo();
                    if (info != null
                            && info.getTotalBytesToDownload() > 0) {
                        long percent = info.getBytesDownloaded() * 100
                                / info.getTotalBytesToDownload();
                        progress("Téléchargement du modèle de détourage… "
                                + percent + " %\nUne seule fois, ensuite "
                                + "tout se fait sur l'appareil.");
                    }
                } else if (state == ModuleInstallStatusUpdate.InstallState
                        .STATE_COMPLETED) {
                    unregisterInstallListener();
                    modelReady = true;
                    runSegmentation();
                } else if (state == ModuleInstallStatusUpdate.InstallState
                        .STATE_FAILED
                        || state == ModuleInstallStatusUpdate.InstallState
                        .STATE_CANCELED) {
                    unregisterInstallListener();
                    fail("Modèle non téléchargé",
                            "Le modèle de détourage n'a pas pu être "
                                    + "téléchargé. Vérifiez la connexion, "
                                    + "puis réessayez : il ne se télécharge "
                                    + "qu'une fois.", true,
                            new IllegalStateException(
                                    "ModuleInstall "
                                            + StickerLogic.installStateName(
                                                    state)));
                }
            } catch (Throwable error) {
                fail("Modèle non téléchargé",
                        "Le modèle de détourage n'a pas pu être "
                                + "téléchargé. Vérifiez la connexion, puis "
                                + "réessayez.", true, error);
            }
        };
        try {
            ModuleInstallRequest request = ModuleInstallRequest.newBuilder()
                    .addApi(segmenter())
                    .setListener(installListener)
                    .build();
            moduleClient.installModules(request)
                    .addOnSuccessListener(response -> {
                        try {
                            if (response.areModulesAlreadyInstalled()) {
                                modelReady = true;
                                runSegmentation();
                            }
                        } catch (Throwable error) {
                            fail("Détourage indisponible",
                                    "Les services Google nécessaires au "
                                            + "détourage ne répondent pas.",
                                    true, error);
                        }
                    })
                    .addOnFailureListener(error -> fail(
                            "Modèle non téléchargé",
                            "Le modèle de détourage n'a pas pu être "
                                    + "téléchargé. Vérifiez la connexion, "
                                    + "puis réessayez : il ne se télécharge "
                                    + "qu'une fois.", true, error));
        } catch (Throwable error) {
            fail("Détourage indisponible",
                    "Les services Google nécessaires au détourage ne "
                            + "répondent pas sur cet appareil.",
                    true, error);
        }
    }

    private void runSegmentation() {
        if (source == null) return;
        progress("Détourage du sujet…");
        try {
            InputImage image = InputImage.fromBitmap(source, 0);
            segmenter().process(image)
                    .addOnSuccessListener(this::onSegmentationResult)
                    .addOnFailureListener(error -> fail(
                            "Détourage impossible",
                            "Le détourage a échoué sur cette photo. "
                                    + "Réessayez, ou choisissez une photo "
                                    + "avec un sujet bien visible.",
                            true, error));
        } catch (Throwable error) {
            fail("Détourage impossible",
                    "Le détourage a échoué sur cette photo.", true, error);
        }
    }

    private void onSegmentationResult(SubjectSegmentationResult result) {
        if (source == null) return;
        final int width = source.getWidth();
        final int height = source.getHeight();
        new Thread(() -> {
            List<float[]> masks = new ArrayList<>();
            List<Long> areas = new ArrayList<>();
            Throwable failure = null;
            try {
                List<Subject> list = result.getSubjects();
                if (list != null) {
                    for (Subject subject : list) {
                        float[] full = fullMask(subject, width, height);
                        if (full == null) continue;
                        float fraction = StickerLogic.subjectFraction(full);
                        if (!StickerLogic.isUsableSubject(fraction)) continue;
                        masks.add(full);
                        areas.add((long) Math.round(fraction * width * height));
                    }
                }
                if (masks.isEmpty()) {
                    FloatBuffer foreground =
                            result.getForegroundConfidenceMask();
                    if (foreground != null
                            && foreground.remaining() >= width * height) {
                        float[] full = new float[width * height];
                        foreground.rewind();
                        foreground.get(full);
                        float fraction = StickerLogic.subjectFraction(full);
                        if (StickerLogic.isUsableSubject(fraction)) {
                            masks.add(full);
                            areas.add((long) Math.round(
                                    fraction * width * height));
                        }
                    }
                }
            } catch (Throwable error) {
                failure = error;
                masks.clear();
                areas.clear();
            }
            // Plus grand sujet en premier, 8 maximum.
            List<Integer> order = new ArrayList<>();
            for (int i = 0; i < masks.size(); i++) order.add(i);
            Collections.sort(order,
                    (a, b) -> Long.compare(areas.get(b), areas.get(a)));
            List<float[]> sorted = new ArrayList<>();
            for (int index : order) {
                if (sorted.size() >= MAX_SUBJECTS) break;
                sorted.add(masks.get(index));
            }
            if (sorted.isEmpty()) {
                final Throwable cause = failure;
                main.post(() -> fail("Aucun sujet détecté",
                        "Aucun sujet net n'a été trouvé dans cette photo. "
                                + "Essayez une photo avec une personne, un "
                                + "animal ou un objet bien détaché du fond.",
                        false, cause));
                return;
            }
            try {
                File dir = new File(getFilesDir(), "sticker");
                if (!dir.exists()) dir.mkdirs();
                File file = new File(dir, "masques-"
                        + System.currentTimeMillis() + ".bin");
                byte[] bytes = StickerLogic.encodeMasks(width, height,
                        sorted);
                try (FileOutputStream out = new FileOutputStream(file)) {
                    out.write(bytes);
                    out.flush();
                    try {
                        out.getFD().sync();
                    } catch (Throwable ignored) {
                    }
                }
                busy = false;
                Bundle data = new Bundle();
                data.putString(KEY_FILE, file.getAbsolutePath());
                data.putInt(KEY_WIDTH, width);
                data.putInt(KEY_HEIGHT, height);
                send(MSG_RESULT, data);
            } catch (Throwable error) {
                main.post(() -> fail("Détourage impossible",
                        "Le résultat du détourage n'a pas pu être "
                                + "transmis.", true, error));
            }
        }).start();
    }

    /** Masque d'un sujet replacé plein cadre (startX/startY, w/h). */
    private float[] fullMask(Subject subject, int width, int height) {
        FloatBuffer mask = subject.getConfidenceMask();
        int subjectW = subject.getWidth();
        int subjectH = subject.getHeight();
        if (mask == null || subjectW <= 0 || subjectH <= 0
                || mask.remaining() < subjectW * subjectH) {
            return null;
        }
        float[] full = new float[width * height];
        mask.rewind();
        int startX = Math.max(0, subject.getStartX());
        int startY = Math.max(0, subject.getStartY());
        for (int y = 0; y < subjectH; y++) {
            int targetY = startY + y;
            for (int x = 0; x < subjectW; x++) {
                float value = mask.get();
                int targetX = startX + x;
                if (targetX < width && targetY < height) {
                    full[targetY * width + targetX] = value;
                }
            }
        }
        return full;
    }
}
