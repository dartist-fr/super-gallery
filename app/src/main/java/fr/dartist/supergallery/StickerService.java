package fr.dartist.supergallery;

import android.app.Service;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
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
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation;
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentationResult;
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenter;
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;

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
 * Deux moteurs en échelle (0.6.5) : ML Kit simplifié façon
 * Androidify (bitmap premier plan seul, image 1024 px — la
 * combinaison masque premier plan + masques multi-sujets à
 * 1600 px a crashé en natif sur photo d'objet en 0.6.4), puis,
 * si ML Kit échoue, ne trouve rien ou meurt, U²-Netp embarqué
 * (généraliste objet/animal/personne, hors ligne, ONNX Runtime
 * mobile, modèle dans les assets). L'activité pilote la bascule.
 *
 * Protocole Messenger : l'activité envoie MSG_SEGMENT (URI photo,
 * moteur demandé),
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
    public static final String KEY_ENGINE = "engine";
    public static final String KEY_FALLBACK = "fallback";

    private static final String U2NET_ASSET = "u2netp.ort";

    private final Handler main = new Handler(Looper.getMainLooper());
    private Messenger replyTo;
    private Bitmap source;
    private SubjectSegmenter segmenter;
    private ModuleInstallClient moduleClient;
    private InstallStatusListener installListener;
    private boolean busy = false;
    private boolean modelReady = false;
    private int engine = StickerLogic.ENGINE_MLKIT;
    private Bitmap mlkitInput;
    private OrtSession u2netSession;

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
            int requested = msg.getData() != null
                    ? msg.getData().getInt(KEY_ENGINE,
                            StickerLogic.ENGINE_MLKIT)
                    : StickerLogic.ENGINE_MLKIT;
            startSegmentation(uri, requested);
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
        try {
            if (u2netSession != null) u2netSession.close();
        } catch (Throwable ignored) {
        }
        u2netSession = null;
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
        // Par défaut, un échec ML Kit bascule sur U²-Netp embarqué.
        fail(title, message, retry, cause,
                engine == StickerLogic.ENGINE_MLKIT);
    }

    private void fail(String title, String message, boolean retry,
                      Throwable cause, boolean fallbackEligible) {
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
        data.putBoolean(KEY_FALLBACK, fallbackEligible);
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

    private void startSegmentation(String uri, int requestedEngine) {
        if (busy) {
            // Jamais de silence (0.6.6) : une demande pendant un
            // détourage en cours reçoit une erreur explicite et
            // journalisée, pas un abandon muet jusqu'au délai.
            fail("Détourage déjà en cours",
                    "Un détourage est déjà en cours. Fermez cet écran, "
                            + "puis réessayez.", true,
                    new IllegalStateException("service occupé"), false);
            return;
        }
        engine = requestedEngine == StickerLogic.ENGINE_U2NET
                ? StickerLogic.ENGINE_U2NET : StickerLogic.ENGINE_MLKIT;
        if (uri == null) {
            fail("Photo introuvable",
                    "Impossible de retrouver cette photo.", false, null,
                    false);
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
                                false, null, false);
                        return;
                    }
                    // Référence gardée jusqu'à la fin : la bibliothèque
                    // native peut relire les pixels après la résolution
                    // de la tâche, ne jamais recycler avant le résultat.
                    source = bitmap;
                    if (engine == StickerLogic.ENGINE_U2NET) {
                        runU2Net();
                    } else {
                        ensureModelThenSegment();
                    }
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
            // 0.6.5 : bitmap premier plan SEUL, exactement comme
            // Androidify (LocalSegmentationDataSource). Avant :
            // masque premier plan + masques multi-sujets combinés,
            // combinaison qu'aucun exemple officiel n'utilise
            // (googlesamples : multi seul ; Androidify : bitmap
            // seul) et qui a crashé en natif à 1600 px sur photo
            // d'objet. Le sélecteur multi-sujets est abandonné au
            // profit de la fiabilité : un seul sujet combiné.
            SubjectSegmenterOptions options =
                    new SubjectSegmenterOptions.Builder()
                            .enableForegroundBitmap()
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
            // Image ML Kit bornée à 1024 px et copiée en ARGB_8888
            // logiciel : jamais de bitmap matériel, jamais le
            // format d'origine (RGB_565, large gamut…) tel quel.
            int[] fit = StickerLogic.fitDimensions(source.getWidth(),
                    source.getHeight(), StickerLogic.MLKIT_MAX_DIMENSION);
            Bitmap scaled = Bitmap.createScaledBitmap(source, fit[0],
                    fit[1], true);
            mlkitInput = scaled.copy(Bitmap.Config.ARGB_8888, false);
            if (scaled != source && scaled != mlkitInput) {
                scaled.recycle();
            }
            if (mlkitInput == null) {
                throw new IllegalStateException("copie ARGB impossible");
            }
            InputImage image = InputImage.fromBitmap(mlkitInput, 0);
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
            try {
                Bitmap foreground = result != null
                        ? result.getForegroundBitmap() : null;
                if (foreground == null) {
                    failNoSubject(null);
                    return;
                }
                int fw = foreground.getWidth();
                int fh = foreground.getHeight();
                int[] pixels = new int[fw * fh];
                foreground.getPixels(pixels, 0, fw, 0, 0, fw, fh);
                float[] alpha = new float[fw * fh];
                for (int i = 0; i < pixels.length; i++) {
                    alpha[i] = Color.alpha(pixels[i]) / 255f;
                }
                float[] mask = StickerLogic.resizeMask(alpha, fw, fh,
                        width, height);
                if (!StickerLogic.isUsableSubject(
                        StickerLogic.subjectFraction(mask))) {
                    failNoSubject(null);
                    return;
                }
                sendMask(mask, width, height);
            } catch (Throwable error) {
                main.post(() -> fail("Détourage impossible",
                        "Le détourage a échoué sur cette photo.",
                        true, error));
            }
        }).start();
    }

    private void failNoSubject(Throwable cause) {
        main.post(() -> fail("Aucun sujet détecté",
                "Aucun sujet net n'a été trouvé dans cette photo. "
                        + "Essayez une photo avec une personne, un "
                        + "animal ou un objet bien détaché du fond.",
                false, cause));
    }

    /** Masque unique plein cadre -> fichier privé -> activité. */
    private void sendMask(float[] mask, int width, int height)
            throws Exception {
        File dir = new File(getFilesDir(), "sticker");
        if (!dir.exists()) dir.mkdirs();
        File file = new File(dir, "masques-"
                + System.currentTimeMillis() + ".bin");
        List<float[]> masks = new ArrayList<>();
        masks.add(mask);
        byte[] bytes = StickerLogic.encodeMasks(width, height, masks);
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
    }

    // ---- Moteur de secours U²-Netp embarqué (0.6.5) ---------------------
    // Généraliste (objet saillant : personnes, animaux, objets),
    // hors ligne, aucun Play services. Modèle U²-Netp (Apache 2.0,
    // Xuebin Qin et al.) converti du u2netp.onnx officiel rembg au
    // format ORT mobile, exécuté par ONNX Runtime mobile (MIT),
    // télémétrie désactivée. Voir libs/README.md pour la provenance
    // et les empreintes. Entrée 320x320, sortie sigmoïde d0,
    // pré-traitement ImageNet comme rembg.

    private void runU2Net() {
        if (source == null) return;
        progress("Détourage du sujet…\nMoteur embarqué, hors ligne.");
        final Bitmap bitmap = source;
        new Thread(() -> {
            try {
                float[] mask320 = u2netMask(bitmap);
                float[] mask = StickerLogic.resizeMask(
                        StickerLogic.normalizeMask(mask320),
                        StickerLogic.U2NET_INPUT, StickerLogic.U2NET_INPUT,
                        bitmap.getWidth(), bitmap.getHeight());
                if (!StickerLogic.isUsableSubject(
                        StickerLogic.subjectFraction(mask))) {
                    failNoSubject(null);
                    return;
                }
                sendMask(mask, bitmap.getWidth(), bitmap.getHeight());
            } catch (Throwable error) {
                main.post(() -> fail("Détourage impossible",
                        "Le détourage embarqué a échoué sur cette "
                                + "photo.", true, error, false));
            }
        }).start();
    }

    private OrtSession u2netSession() throws Exception {
        if (u2netSession == null) {
            byte[] model;
            try (InputStream in = getAssets().open(U2NET_ASSET);
                 ByteArrayOutputStream out =
                         new ByteArrayOutputStream()) {
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = in.read(buffer)) > 0) {
                    out.write(buffer, 0, read);
                }
                model = out.toByteArray();
            }
            OrtEnvironment environment = OrtEnvironment.getEnvironment();
            try {
                environment.setTelemetry(false);
            } catch (Throwable ignored) {
            }
            OrtSession.SessionOptions options =
                    new OrtSession.SessionOptions();
            options.setIntraOpNumThreads(4);
            u2netSession = environment.createSession(model, options);
        }
        return u2netSession;
    }

    /** Masque 320x320 brut (sigmoïde) du sujet saillant. */
    private float[] u2netMask(Bitmap bitmap) throws Exception {
        int size = StickerLogic.U2NET_INPUT;
        Bitmap scaled = Bitmap.createScaledBitmap(bitmap, size, size,
                true);
        int[] pixels = new int[size * size];
        scaled.getPixels(pixels, 0, size, 0, 0, size, size);
        if (scaled != bitmap) scaled.recycle();
        FloatBuffer input = FloatBuffer.allocate(3 * size * size);
        for (int channel = 0; channel < 3; channel++) {
            for (int i = 0; i < pixels.length; i++) {
                int value = channel == 0 ? Color.red(pixels[i])
                        : channel == 1 ? Color.green(pixels[i])
                        : Color.blue(pixels[i]);
                input.put(StickerLogic.u2netNormalize(channel, value));
            }
        }
        input.rewind();
        OrtSession session = u2netSession();
        String inputName = session.getInputNames().iterator().next();
        try (OnnxTensor tensor = OnnxTensor.createTensor(
                OrtEnvironment.getEnvironment(), input,
                new long[]{1, 3, size, size});
             OrtSession.Result result = session.run(
                     singletonMap(inputName, tensor))) {
            Object value = result.get(0).getValue();
            float[][][][] output = (float[][][][]) value;
            float[] mask = new float[size * size];
            for (int y = 0; y < size; y++) {
                System.arraycopy(output[0][0][y], 0, mask, y * size,
                        size);
            }
            return mask;
        }
    }

    private static Map<String, OnnxTensor> singletonMap(String key,
                                                        OnnxTensor v) {
        Map<String, OnnxTensor> map = new HashMap<>();
        map.put(key, v);
        return map;
    }
}
