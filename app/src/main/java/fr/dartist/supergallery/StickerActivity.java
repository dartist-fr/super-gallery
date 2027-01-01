package fr.dartist.supergallery;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;


import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Sticker en appui long (0.6.0) : détourage du sujet sur l'appareil,
 * personnes, animaux et objets. Deux moteurs en échelle (0.6.5) :
 * ML Kit Subject simplifié (modèle téléchargé une fois par Google
 * Play services), puis U²-Netp embarqué hors ligne en secours
 * automatique si ML Kit échoue, ne trouve rien ou meurt en natif
 * (crash terrain 0.6.4 sur photo d'objet). La photo n'est jamais
 * envoyée. Le sujet se soulève sur la photo assombrie/floutée,
 * contour blanc, Enregistrer (PNG transparent dans l'album
 * Stickers) et Partager.
 */
public class StickerActivity extends Activity {

    public static final String EXTRA_URI = "sticker_uri";

    private static final int MAX_SUBJECTS = 8;

    private Theme theme;
    private final Handler main = new Handler(Looper.getMainLooper());
    private String uri;
    private Bitmap source;
    private boolean destroyed = false;
    private boolean processing = false;
    private Messenger serviceMessenger;
    private boolean serviceBound = false;
    private boolean awaitingResult = false;
    /** Moteur en cours (0.6.5) : ML Kit, puis U²-Netp en secours. */
    private int engine = StickerLogic.ENGINE_MLKIT;

    private ImageView backgroundView;
    private ImageView shadowView;
    private ImageView stickerView;
    private TextView statusView;
    private LinearLayout progressCard;
    private TextView progressText;
    private HorizontalScrollView selectorScroll;
    private LinearLayout selectorRow;
    private LinearLayout buttonsRow;
    private LinearLayout header;
    private FrameLayout.LayoutParams headerParams;
    private FrameLayout.LayoutParams buttonsParams;
    private int topInset = 0;
    private int bottomInset = 0;
    private TextView saveButton;
    private TextView shareButton;

    /** Un sujet détourable : masque de confiance plein cadre. */
    private static final class SubjectData {
        final float[] confidence;
        final long area;
        Bitmap thumbnail;

        SubjectData(float[] confidence, long area) {
            this.confidence = confidence;
            this.area = area;
        }
    }

    private final List<SubjectData> subjects = new ArrayList<>();
    private int selected = -1;
    private Bitmap selectedSticker;
    private boolean savedCurrent = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        CrashLog.install(this);
        CrashLog.setScreen("sticker");
        Store store = new Store(this);
        theme = Theme.from(this, store);
        if (store.hideInRecents()) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        }
        uri = getIntent() != null
                ? getIntent().getStringExtra(EXTRA_URI) : null;
        buildUi();
        if (uri == null) {
            showError("Photo introuvable",
                    "Impossible de retrouver cette photo.", false);
            return;
        }
        loadAndSegment();
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        main.removeCallbacks(resultTimeout);
        // Fermeture volontaire de l'écran : le marqueur part avec.
        // Un vrai crash du processus n'appelle pas onDestroy, donc
        // le marqueur survit exactement quand il doit survivre.
        CrashLog.clearStickerMarker(this);
        unbindStickerService();
        super.onDestroy();
    }

    private void unbindStickerService() {
        if (serviceBound) {
            try {
                unbindService(serviceConnection);
            } catch (Throwable ignored) {
            }
            serviceBound = false;
        }
        serviceMessenger = null;
    }

    // ---- Interface ---------------------------------------------------------

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        // Insets système (0.6.2) : sans eux, le titre « Sticker » et
        // le bouton fermer passaient sous l'heure et les icônes de
        // la barre de statut (capture du 2027-01-01).
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            topInset = insets.getSystemWindowInsetTop();
            bottomInset = insets.getSystemWindowInsetBottom();
            layoutChrome();
            return insets;
        });
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
        }

        backgroundView = new ImageView(this);
        backgroundView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        backgroundView.setAlpha(0.55f);
        root.addView(backgroundView, matchParent());

        View scrim = new View(this);
        scrim.setBackgroundColor(0x59000000);
        root.addView(scrim, matchParent());

        shadowView = new ImageView(this);
        shadowView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        shadowView.setAlpha(0.45f);
        FrameLayout.LayoutParams shadowParams = matchParent();
        shadowParams.setMargins(dp(36), dp(84) + dp(10), dp(36), dp(196));
        root.addView(shadowView, shadowParams);

        stickerView = new ImageView(this);
        stickerView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams stickerParams = matchParent();
        stickerParams.setMargins(dp(36), dp(84), dp(36), dp(196));
        root.addView(stickerView, stickerParams);

        // En-tête : titre + fermer.
        header = row();
        header.setPadding(dp(18), dp(14), dp(10), dp(8));
        TextView title = text("Sticker", 21, Color.WHITE, true);
        title.setLayoutParams(weight(1f));
        header.addView(title);
        FrameLayout closeBox = new FrameLayout(this);
        closeBox.setBackground(rounded(0xCC1C1C22, 22));
        IconView close = new IconView(this, IconView.CLOSE, Color.WHITE);
        FrameLayout.LayoutParams closeIconParams =
                new FrameLayout.LayoutParams(dp(22), dp(22));
        closeIconParams.gravity = Gravity.CENTER;
        closeBox.addView(close, closeIconParams);
        closeBox.setContentDescription("Fermer");
        closeBox.setOnClickListener(v -> finish());
        header.addView(closeBox, new LinearLayout.LayoutParams(dp(44), dp(44)));
        headerParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT);
        headerParams.gravity = Gravity.TOP;
        root.addView(header, headerParams);

        // Sélecteur de sujets (si plusieurs).
        selectorScroll = new HorizontalScrollView(this);
        selectorScroll.setHorizontalScrollBarEnabled(false);
        selectorScroll.setVisibility(View.GONE);
        selectorRow = row();
        selectorRow.setPadding(dp(16), dp(4), dp(16), dp(4));
        selectorRow.setGravity(Gravity.CENTER);
        selectorScroll.addView(selectorRow);
        FrameLayout.LayoutParams selectorParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, dp(84));
        selectorParams.gravity = Gravity.BOTTOM;
        selectorParams.setMargins(0, 0, 0, dp(104));
        root.addView(selectorScroll, selectorParams);

        // État (succès d'enregistrement visible ici, jamais d'encart).
        statusView = text("", 14, Color.WHITE, true);
        statusView.setGravity(Gravity.CENTER);
        statusView.setBackground(rounded(0xCC1C1C22, 18));
        statusView.setPadding(dp(16), dp(8), dp(16), dp(8));
        statusView.setVisibility(View.GONE);
        FrameLayout.LayoutParams statusParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT);
        statusParams.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        statusParams.setMargins(dp(16), 0, dp(16), dp(104));
        root.addView(statusView, statusParams);

        // Boutons pilules.
        buttonsRow = row();
        buttonsRow.setPadding(dp(16), 0, dp(16), 0);
        buttonsRow.setVisibility(View.GONE);
        saveButton = pillButton("Enregistrer", theme.accent, Color.WHITE,
                v -> saveSticker());
        shareButton = pillButton("Partager", 0xE61C1C22, Color.WHITE,
                v -> shareSticker());
        TextView closeButton = pillButton("Fermer", 0xE61C1C22, Color.WHITE,
                v -> finish());
        buttonsRow.addView(saveButton, weight(1f));
        LinearLayout.LayoutParams shareParams = weight(1f);
        shareParams.setMargins(dp(10), 0, dp(10), 0);
        buttonsRow.addView(shareButton, shareParams);
        buttonsRow.addView(closeButton, weight(1f));
        buttonsParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT);
        buttonsParams.gravity = Gravity.BOTTOM;
        buttonsParams.setMargins(0, 0, 0, dp(28));
        root.addView(buttonsRow, buttonsParams);

        // Encadré d'attente (téléchargement du modèle / détourage).
        progressCard = new LinearLayout(this);
        progressCard.setOrientation(LinearLayout.VERTICAL);
        progressCard.setGravity(Gravity.CENTER);
        progressCard.setBackground(rounded(0xF21C1C22, 28));
        progressCard.setPadding(dp(28), dp(24), dp(28), dp(24));
        ProgressBar bar = new ProgressBar(this);
        bar.setIndeterminate(true);
        bar.getIndeterminateDrawable().setColorFilter(theme.accent,
                android.graphics.PorterDuff.Mode.SRC_IN);
        progressCard.addView(bar,
                new LinearLayout.LayoutParams(dp(44), dp(44)));
        progressText = text("Préparation du sticker…", 15, Color.WHITE, true);
        progressText.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams progressTextParams =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
        progressTextParams.setMargins(0, dp(16), 0, 0);
        progressCard.addView(progressText, progressTextParams);
        FrameLayout.LayoutParams progressParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT);
        progressParams.gravity = Gravity.CENTER;
        progressParams.setMargins(dp(32), 0, dp(32), 0);
        root.addView(progressCard, progressParams);

        setContentView(root);
        layoutChrome();
    }

    /** En-tête sous la barre de statut, boutons au-dessus de la
     *  barre de navigation (insets système, 0.6.2). */
    private void layoutChrome() {
        if (headerParams != null) {
            headerParams.setMargins(0, topInset, 0, 0);
        }
        if (buttonsParams != null) {
            buttonsParams.setMargins(0, 0, 0, dp(28) + bottomInset);
        }
        if (header != null) header.requestLayout();
        if (buttonsRow != null) buttonsRow.requestLayout();
    }

    private TextView pillButton(String label, int background, int color,
                                View.OnClickListener listener) {
        TextView button = text(label, 15, color, true);
        button.setGravity(Gravity.CENTER);
        button.setBackground(rounded(background, 26));
        button.setPadding(dp(10), dp(14), dp(10), dp(14));
        button.setOnClickListener(listener);
        return button;
    }

    private void setProgress(String message) {
        if (destroyed) return;
        progressText.setText(message);
        progressCard.setVisibility(View.VISIBLE);
    }

    private void hideProgress() {
        progressCard.setVisibility(View.GONE);
    }

    private void setStatus(String message) {
        if (message == null || message.isEmpty()) {
            statusView.setVisibility(View.GONE);
            return;
        }
        statusView.setText(message);
        statusView.setVisibility(View.VISIBLE);
        // Avec sélecteur, l'état se place au-dessus de lui.
        FrameLayout.LayoutParams params =
                (FrameLayout.LayoutParams) statusView.getLayoutParams();
        params.setMargins(dp(16), 0, dp(16),
                subjects.size() > 1 ? dp(188) : dp(104));
        statusView.setLayoutParams(params);
    }

    // ---- Chargement et détourage --------------------------------------------

    private void loadAndSegment() {
        if (processing) return;
        processing = true;
        setProgress("Préparation du sticker…");
        new Thread(() -> {
          try {
            Bitmap decoded = ThumbLoader.decodeSampled(this, uri,
                    StickerLogic.MAX_DIMENSION, StickerLogic.MAX_DIMENSION,
                    false, 20_000_000L);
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
            final Bitmap bitmap = decoded;
            main.post(() -> {
                if (destroyed) return;
                if (bitmap == null
                        || bitmap.getWidth() < StickerLogic.MIN_DIMENSION
                        || bitmap.getHeight() < StickerLogic.MIN_DIMENSION) {
                    processing = false;
                    showError("Photo illisible",
                            "Cette photo ne peut pas être détourée "
                                    + "(format ou taille inadaptés).", false);
                    return;
                }
                source = bitmap;
                showBackground(bitmap);
                requestSegmentation();
            });
          } catch (Throwable error) {
            main.post(() -> {
                if (destroyed) return;
                processing = false;
                CrashLog.record(this, "sticker",
                        "erreur de chargement rattrapée",
                        error.getClass().getSimpleName());
                showError("Photo illisible",
                        "Cette photo ne peut pas être détourée.", true);
            });
          }
        }).start();
    }

    private void showBackground(Bitmap bitmap) {
        try {
            int smallW = Math.max(1, bitmap.getWidth() / 8);
            int smallH = Math.max(1, bitmap.getHeight() / 8);
            Bitmap small = Bitmap.createScaledBitmap(bitmap, smallW, smallH,
                    true);
            backgroundView.setImageBitmap(small);
            if (Build.VERSION.SDK_INT >= 31) {
                backgroundView.setRenderEffect(RenderEffect.createBlurEffect(
                        28f, 28f, Shader.TileMode.CLAMP));
            }
        } catch (Throwable ignored) {
            backgroundView.setImageBitmap(bitmap);
        }
    }

    // ---- Détourage dans le processus isolé (:sticker, 0.6.1) -------------
    // ML Kit tourne dans StickerService, autre processus : un crash
    // natif du modèle ne tue plus l'application. Ici on constate la
    // mort du service, on l'inscrit au journal et on propose de
    // réessayer dans un encadré, au lieu de disparaître.

    private final Runnable resultTimeout = () -> {
        if (destroyed || !awaitingResult) return;
        awaitingResult = false;
        CrashLog.record(this, "sticker", "détourage sans réponse",
                "Le processus de détourage n'a pas répondu à temps "
                        + "(modèle bloqué ou processus figé).");
        unbindStickerService();
        if (fallbackToU2Net()) return;
        processing = false;
        CrashLog.clearStickerMarker(this);
        showError("Détourage sans réponse",
                "Le détourage n'a pas répondu. Réessayez : le modèle "
                        + "se relancera proprement.", true);
    };

    /**
     * Bascule automatique sur U²-Netp embarqué (0.6.5) après échec,
     * absence de sujet, timeout ou mort native de ML Kit. Vrai si
     * la bascule a eu lieu (pas d'encadré : le sticker continue).
     */
    private boolean fallbackToU2Net() {
        if (destroyed
                || !StickerLogic.shouldFallback(engine, true)) {
            return false;
        }
        engine = StickerLogic.ENGINE_U2NET;
        processing = true;
        setProgress("Détourage du sujet…\n"
                + "Moteur embarqué, hors ligne.");
        requestSegmentation();
        return true;
    }

    private final Messenger replyMessenger = new Messenger(
            new Handler(Looper.getMainLooper(), msg -> {
                if (destroyed) return true;
                Bundle data = msg.getData();
                try {
                    if (msg.what == StickerService.MSG_PROGRESS) {
                        if (data != null) {
                            setProgress(data.getString(
                                    StickerService.KEY_TEXT,
                                    "Détourage du sujet…"));
                        }
                        // Chaque signe de vie repousse le délai.
                        main.removeCallbacks(resultTimeout);
                        main.postDelayed(resultTimeout, 240_000L);
                    } else if (msg.what == StickerService.MSG_RESULT) {
                        awaitingResult = false;
                        main.removeCallbacks(resultTimeout);
                        CrashLog.clearStickerMarker(this);
                        onMasksFile(data != null ? data.getString(
                                StickerService.KEY_FILE) : null);
                    } else if (msg.what == StickerService.MSG_ERROR) {
                        awaitingResult = false;
                        main.removeCallbacks(resultTimeout);
                        if (data != null && data.getBoolean(
                                StickerService.KEY_FALLBACK, false)
                                && fallbackToU2Net()) {
                            return true;
                        }
                        processing = false;
                        CrashLog.clearStickerMarker(this);
                        showError(data != null ? data.getString(
                                        StickerService.KEY_TITLE,
                                        "Détourage impossible")
                                        : "Détourage impossible",
                                data != null ? data.getString(
                                        StickerService.KEY_TEXT,
                                        "Le détourage a échoué.")
                                        : "Le détourage a échoué.",
                                data != null && data.getBoolean(
                                        StickerService.KEY_RETRY, true),
                                data != null ? data.getString(
                                        StickerService.KEY_DETAIL)
                                        : null);
                    }
                } catch (Throwable error) {
                    awaitingResult = false;
                    processing = false;
                    CrashLog.clearStickerMarker(this);
                    CrashLog.record(this, "sticker",
                            "erreur de résultat rattrapée",
                            error.getClass().getSimpleName());
                    showError("Détourage impossible",
                            "Le détourage a échoué sur cette photo.",
                            true);
                }
                return true;
            }));

    private final ServiceConnection serviceConnection =
            new ServiceConnection() {
                @Override
                public void onServiceConnected(ComponentName name,
                                               IBinder binder) {
                    serviceMessenger = new Messenger(binder);
                    sendSegmentRequest();
                }

                @Override
                public void onServiceDisconnected(ComponentName name) {
                    // Le processus :sticker est mort pendant le
                    // détourage : crash natif ML Kit le plus probable.
                    // L'application, elle, est toujours là.
                    serviceMessenger = null;
                    // Délier pour de vrai : sinon un nouveau bind avec
                    // la même connexion ne redéclenche pas proprement
                    // onServiceConnected au Réessayer.
                    unbindStickerService();
                    if (destroyed || !awaitingResult) return;
                    awaitingResult = false;
                    main.removeCallbacks(resultTimeout);
                    CrashLog.record(StickerActivity.this, "sticker",
                            "processus de détourage interrompu",
                            "Le processus isolé de détourage s'est arrêté "
                                    + "pendant le détourage : crash natif "
                                    + "du modèle ML Kit probable. "
                                    + "L'application n'a pas crashé.");
                    // Secours automatique U²-Netp (0.6.5) : l'incident
                    // est journalisé, mais le sticker continue sans
                    // encadré. Le marqueur reste posé pour le secours.
                    if (fallbackToU2Net()) return;
                    processing = false;
                    CrashLog.clearStickerMarker(StickerActivity.this);
                    showError("Détourage interrompu",
                            "Le modèle de détourage s'est arrêté sur "
                                    + "cette photo, mais Pixelle est "
                                    + "toujours là. Réessayez, ou "
                                    + "choisissez une autre photo. "
                                    + "L'incident est inscrit dans "
                                    + "Réglages > À propos > Journal "
                                    + "des crashs.", true);
                }

                @Override
                public void onBindingDied(ComponentName name) {
                    onServiceDisconnected(name);
                }

                @Override
                public void onNullBinding(ComponentName name) {
                    if (destroyed || !awaitingResult) return;
                    awaitingResult = false;
                    processing = false;
                    CrashLog.clearStickerMarker(StickerActivity.this);
                    showError("Détourage indisponible",
                            "Le service de détourage ne répond pas.",
                            true);
                }
            };

    private void requestSegmentation() {
        if (source == null) return;
        setProgress("Détourage du sujet…");
        CrashLog.markStickerStart(this, source.getWidth(),
                source.getHeight());
        awaitingResult = true;
        main.removeCallbacks(resultTimeout);
        main.postDelayed(resultTimeout, 240_000L);
        if (serviceMessenger != null) {
            sendSegmentRequest();
            return;
        }
        try {
            Intent intent = new Intent(this, StickerService.class);
            serviceBound = bindService(intent, serviceConnection,
                    Context.BIND_AUTO_CREATE);
            if (!serviceBound) {
                awaitingResult = false;
                processing = false;
                main.removeCallbacks(resultTimeout);
                CrashLog.clearStickerMarker(this);
                showError("Détourage indisponible",
                        "Le service de détourage ne répond pas.", true);
            }
        } catch (Throwable error) {
            awaitingResult = false;
            processing = false;
            main.removeCallbacks(resultTimeout);
            CrashLog.clearStickerMarker(this);
            CrashLog.record(this, "sticker",
                    "erreur de liaison détourage",
                    error.getClass().getSimpleName());
            showError("Détourage indisponible",
                    "Le service de détourage ne répond pas.", true);
        }
    }

    private void sendSegmentRequest() {
        if (serviceMessenger == null || destroyed) return;
        try {
            Message message = Message.obtain(null,
                    StickerService.MSG_SEGMENT);
            Bundle data = new Bundle();
            data.putString(StickerService.KEY_URI, uri);
            data.putInt(StickerService.KEY_ENGINE, engine);
            message.setData(data);
            message.replyTo = replyMessenger;
            serviceMessenger.send(message);
        } catch (Throwable error) {
            // Processus mort entre la liaison et l'envoi.
            serviceConnection.onServiceDisconnected(null);
        }
    }

    /** Masques reçus du processus détourage, via fichier privé. */
    private void onMasksFile(String path) {
        new Thread(() -> {
            List<SubjectData> found = new ArrayList<>();
            try {
                if (path != null && source != null) {
                    File file = new File(path);
                    byte[] bytes = java.nio.file.Files.readAllBytes(
                            file.toPath());
                    //noinspection ResultOfMethodCallIgnored
                    file.delete();
                    StickerLogic.MaskSet set =
                            StickerLogic.decodeMasks(bytes);
                    if (set != null
                            && set.width == source.getWidth()
                            && set.height == source.getHeight()) {
                        for (float[] mask : set.masks) {
                            float fraction =
                                    StickerLogic.subjectFraction(mask);
                            found.add(new SubjectData(mask, Math.round(
                                    fraction * set.width * set.height)));
                        }
                    }
                }
            } catch (Throwable ignored) {
                found.clear();
            }
            main.post(() -> {
                if (destroyed) return;
                processing = false;
                if (found.isEmpty()) {
                    showError("Aucun sujet détecté",
                            "Aucun sujet net n'a été trouvé dans cette "
                                    + "photo. Essayez une photo avec une "
                                    + "personne, un animal ou un objet bien "
                                    + "détaché du fond.", false);
                    return;
                }
                subjects.clear();
                subjects.addAll(found);
                hideProgress();
                buttonsRow.setVisibility(View.VISIBLE);
                buildSelector();
                selectSubject(0, true);
            });
        }).start();
    }

    // ---- Composition du sticker ----------------------------------------------

    /** Sticker complet : sujet + contour blanc, fond transparent, recadré. */
    private Bitmap composeSticker(SubjectData subject) {
        int width = source.getWidth();
        int height = source.getHeight();
        int[] alpha = new int[width * height];
        for (int i = 0; i < alpha.length; i++) {
            alpha[i] = StickerLogic.alphaForConfidence(subject.confidence[i]);
        }
        int radius = StickerLogic.outlineRadius(width, height);
        int[] outline = StickerLogic.dilateOutline(alpha, width, height,
                radius);
        int[] bounds = StickerLogic.bounds(outline, width, height, 2);
        if (bounds == null) return null;
        int outW = bounds[2] - bounds[0];
        int outH = bounds[3] - bounds[1];
        int[] pixels = new int[outW * outH];
        int[] sourcePixels = new int[width * height];
        source.getPixels(sourcePixels, 0, width, 0, 0, width, height);
        for (int y = 0; y < outH; y++) {
            for (int x = 0; x < outW; x++) {
                int i = (bounds[1] + y) * width + (bounds[0] + x);
                int subjectAlpha = alpha[i];
                int outlineAlpha = outline[i];
                if (outlineAlpha == 0 && subjectAlpha == 0) continue;
                int resultAlpha = subjectAlpha
                        + outlineAlpha * (255 - subjectAlpha) / 255;
                if (resultAlpha == 0) continue;
                int original = sourcePixels[i];
                int whiteWeight = outlineAlpha * (255 - subjectAlpha) / 255;
                int r = (Color.red(original) * subjectAlpha
                        + 255 * whiteWeight) / resultAlpha;
                int g = (Color.green(original) * subjectAlpha
                        + 255 * whiteWeight) / resultAlpha;
                int b = (Color.blue(original) * subjectAlpha
                        + 255 * whiteWeight) / resultAlpha;
                pixels[y * outW + x] = Color.argb(resultAlpha,
                        Math.min(255, r), Math.min(255, g),
                        Math.min(255, b));
            }
        }
        return Bitmap.createBitmap(pixels, outW, outH,
                Bitmap.Config.ARGB_8888);
    }

    /** Silhouette noire floutée pour l'ombre portée à l'écran. */
    private Bitmap shadowBitmap(Bitmap sticker) {
        try {
            int w = sticker.getWidth();
            int h = sticker.getHeight();
            int[] pixels = new int[w * h];
            sticker.getPixels(pixels, 0, w, 0, 0, w, h);
            for (int i = 0; i < pixels.length; i++) {
                pixels[i] = Color.argb(Color.alpha(pixels[i]), 0, 0, 0);
            }
            Bitmap silhouette = Bitmap.createBitmap(pixels, w, h,
                    Bitmap.Config.ARGB_8888);
            Bitmap small = Bitmap.createScaledBitmap(silhouette,
                    Math.max(1, w / 10), Math.max(1, h / 10), true);
            Bitmap blurred = Bitmap.createScaledBitmap(small, w, h, true);
            if (small != silhouette) small.recycle();
            silhouette.recycle();
            return blurred;
        } catch (Throwable e) {
            return null;
        }
    }

    private void buildSelector() {
        selectorRow.removeAllViews();
        if (subjects.size() <= 1) {
            selectorScroll.setVisibility(View.GONE);
            return;
        }
        selectorScroll.setVisibility(View.VISIBLE);
        final List<ImageView> thumbs = new ArrayList<>();
        for (int i = 0; i < subjects.size(); i++) {
            final int index = i;
            FrameLayout box = new FrameLayout(this);
            box.setBackground(rounded(0xCC1C1C22, 16));
            box.setPadding(dp(4), dp(4), dp(4), dp(4));
            ImageView thumb = new ImageView(this);
            thumb.setScaleType(ImageView.ScaleType.FIT_CENTER);
            box.addView(thumb, matchParent());
            LinearLayout.LayoutParams params =
                    new LinearLayout.LayoutParams(dp(64), dp(72));
            params.setMargins(dp(4), 0, dp(4), 0);
            box.setLayoutParams(params);
            box.setContentDescription("Sujet " + (i + 1));
            box.setOnClickListener(v -> selectSubject(index, false));
            selectorRow.addView(box);
            thumbs.add(thumb);
        }
        // Miniatures composées en série : jamais plusieurs pleins
        // cadres en mémoire en même temps.
        new Thread(() -> {
            for (int i = 0; i < subjects.size(); i++) {
              try {
                SubjectData subject = subjects.get(i);
                Bitmap composed = composeSticker(subject);
                Bitmap small = null;
                if (composed != null) {
                    float scale = Math.min(1f, 160f
                            / Math.max(composed.getWidth(),
                            composed.getHeight()));
                    small = Bitmap.createScaledBitmap(composed,
                            Math.max(1, Math.round(
                                    composed.getWidth() * scale)),
                            Math.max(1, Math.round(
                                    composed.getHeight() * scale)),
                            true);
                    if (small != composed) composed.recycle();
                }
                final Bitmap thumbnail = small;
                final ImageView thumb = thumbs.get(i);
                main.post(() -> {
                    if (destroyed || thumbnail == null) return;
                    subject.thumbnail = thumbnail;
                    thumb.setImageBitmap(thumbnail);
                });
              } catch (Throwable ignored) {
                // Miniature manquante : le sujet reste sélectionnable.
              }
            }
        }).start();
        refreshSelectorSelection();
    }

    private void refreshSelectorSelection() {
        for (int i = 0; i < selectorRow.getChildCount(); i++) {
            View box = selectorRow.getChildAt(i);
            GradientDrawable background = rounded(0xCC1C1C22, 16);
            if (i == selected) {
                background.setStroke(dp(3), theme.accent);
            }
            box.setBackground(background);
        }
    }

    private void selectSubject(int index, boolean lift) {
        if (index < 0 || index >= subjects.size()) return;
        selected = index;
        savedCurrent = false;
        refreshSelectorSelection();
        setStatus(subjects.size() > 1
                ? "Sujet " + (index + 1) + " sur " + subjects.size()
                : "");
        SubjectData subject = subjects.get(index);
        new Thread(() -> {
            Bitmap composed;
            Bitmap shadow;
            try {
                composed = composeSticker(subject);
                shadow = composed != null ? shadowBitmap(composed) : null;
            } catch (Throwable error) {
                composed = null;
                shadow = null;
                CrashLog.record(this, "sticker",
                        "erreur de composition rattrapée",
                        error.getClass().getSimpleName());
            }
            final Bitmap composedFinal = composed;
            final Bitmap shadowFinal = shadow;
            main.post(() -> {
                if (destroyed || selected != index) return;
                if (composedFinal == null) {
                    showError("Détourage impossible",
                            "Ce sujet n'a pas pu être détouré.", false);
                    return;
                }
                selectedSticker = composedFinal;
                stickerView.setImageBitmap(composedFinal);
                shadowView.setImageBitmap(shadowFinal);
                if (lift) liftAnimation();
            });
        }).start();
    }

    /** Le sujet se soulève : montée + léger agrandissement, ombre décalée. */
    private void liftAnimation() {
        if (!animationsEnabled()) return;
        stickerView.setScaleX(0.94f);
        stickerView.setScaleY(0.94f);
        stickerView.setTranslationY(dp(26));
        stickerView.setAlpha(0f);
        stickerView.animate().alpha(1f).scaleX(1.03f).scaleY(1.03f)
                .translationY(0f).setDuration(380)
                .setInterpolator(new DecelerateInterpolator(1.6f))
                .withEndAction(() -> stickerView.animate()
                        .scaleX(1f).scaleY(1f).setDuration(160).start())
                .start();
        shadowView.setAlpha(0f);
        shadowView.animate().alpha(0.45f).setDuration(420).start();
    }

    private boolean animationsEnabled() {
        try {
            return Settings.Global.getFloat(getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f;
        } catch (Throwable e) {
            return true;
        }
    }

    // ---- Enregistrer / Partager ------------------------------------------------

    private void saveSticker() {
        if (selectedSticker == null || savedCurrent) return;
        saveButton.setEnabled(false);
        saveButton.setAlpha(0.55f);
        Bitmap sticker = selectedSticker;
        new Thread(() -> {
            Uri saved;
            try {
                saved = MediaOps.saveStickerPng(this, sticker,
                        StickerLogic.fileName(System.currentTimeMillis()));
            } catch (Throwable error) {
                saved = null;
            }
            final Uri savedFinal = saved;
            main.post(() -> {
                if (destroyed) return;
                saveButton.setEnabled(true);
                saveButton.setAlpha(1f);
                if (savedFinal != null) {
                    savedCurrent = true;
                    setStatus("Enregistré dans l'album Stickers ✓");
                } else {
                    NiceDialog.feedback(this,
                            "Enregistrement impossible");
                }
            });
        }).start();
    }

    private void shareSticker() {
        if (selectedSticker == null) return;
        shareButton.setEnabled(false);
        shareButton.setAlpha(0.55f);
        Bitmap sticker = selectedSticker;
        new Thread(() -> {
            File file = null;
            try {
                File dir = new File(getCacheDir(), "stickers");
                if (!dir.exists()) dir.mkdirs();
                file = new File(dir,
                        StickerLogic.fileName(System.currentTimeMillis()));
                try (FileOutputStream out = new FileOutputStream(file)) {
                    if (!sticker.compress(Bitmap.CompressFormat.PNG, 100,
                            out)) {
                        file = null;
                    }
                }
            } catch (Throwable ignored) {
                file = null;
            }
            final File png = file;
            main.post(() -> {
                if (destroyed) return;
                shareButton.setEnabled(true);
                shareButton.setAlpha(1f);
                if (png == null) {
                    NiceDialog.feedback(this, "Partage impossible");
                    return;
                }
                Uri shareUri = StickerProvider.uriFor(png);
                Intent intent = new Intent(Intent.ACTION_SEND);
                intent.setType("image/png");
                intent.putExtra(Intent.EXTRA_STREAM, shareUri);
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                intent.setClipData(android.content.ClipData.newUri(
                        getContentResolver(), "sticker", shareUri));
                try {
                    startActivity(Intent.createChooser(intent,
                            "Partager le sticker"));
                } catch (Throwable error) {
                    NiceDialog.feedback(this, "Partage impossible");
                }
            });
        }).start();
    }

    // ---- Erreurs -----------------------------------------------------------------

    private void showError(String title, String message, boolean retry) {
        showError(title, message, retry, null);
    }

    private void showError(String title, String message, boolean retry,
                           String detail) {
        hideProgress();
        if (detail != null && !detail.isEmpty()) {
            // Code exact en petit, lisible sur capture (0.6.2).
            message = message + "\n\nDétail technique : " + detail;
        }
        NiceDialog.Builder builder = new NiceDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setCancelable(false);
        if (retry) {
            builder.setPositiveButton("Réessayer", (dialog, which) -> {
                engine = StickerLogic.ENGINE_MLKIT;
                if (source == null) {
                    loadAndSegment();
                } else {
                    processing = true;
                    requestSegmentation();
                }
            });
            builder.setNegativeButton("Fermer",
                    (dialog, which) -> finish());
        } else {
            builder.setPositiveButton("OK", (dialog, which) -> finish());
        }
        builder.show();
    }

    // ---- Petits utilitaires -------------------------------------------------------

    private FrameLayout.LayoutParams matchParent() {
        return new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT);
    }

    private LinearLayout row() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    private LinearLayout.LayoutParams weight(float value) {
        return new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, value);
    }

    private TextView text(String value, int sizeSp, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sizeSp);
        view.setTextColor(color);
        view.setTypeface(bold ? Fonts.bold(this) : Fonts.regular(this));
        return view;
    }

    private GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp));
        return drawable;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Verrou d'application (0.7.1, lot 1) : retour d'arrière-plan
        // au-delà du délai de grâce, ou entrée directe sans session
        // déverrouillée -> on se ferme, Main redemande le PIN.
        Store lockStore = new Store(this);
        if (AppLockLogic.secondaryMustClose(lockStore.appLock(),
                lockStore.hasPin(),
                PixelleApplication.sessionUnlocked,
                lockStore.backgroundAt(), System.currentTimeMillis())) {
            finish();
        }
    }
}
