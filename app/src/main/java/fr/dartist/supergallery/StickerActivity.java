package fr.dartist.supergallery;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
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

import com.google.android.gms.common.moduleinstall.InstallStatusListener;
import com.google.android.gms.common.moduleinstall.ModuleInstall;
import com.google.android.gms.common.moduleinstall.ModuleInstallClient;
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest;
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate;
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
 * Sticker en appui long (0.6.0) : détourage du sujet sur l'appareil
 * avec ML Kit Subject Segmentation. Le modèle est téléchargé une fois
 * par Google Play services (état d'attente affiché, échec honnête et
 * réessayable), ensuite tout tourne hors ligne et la photo n'est
 * jamais envoyée. Le sujet se soulève sur la photo assombrie/floutée,
 * contour blanc, choix du sujet si plusieurs, Enregistrer (PNG
 * transparent dans l'album Stickers) et Partager.
 */
public class StickerActivity extends Activity {

    public static final String EXTRA_URI = "sticker_uri";

    private static final int MAX_SUBJECTS = 8;

    private Theme theme;
    private final Handler main = new Handler(Looper.getMainLooper());
    private String uri;
    private Bitmap source;
    private SubjectSegmenter segmenter;
    private ModuleInstallClient moduleClient;
    private InstallStatusListener installListener;
    private boolean destroyed = false;
    private boolean processing = false;
    private boolean modelReady = false;

    private ImageView backgroundView;
    private ImageView shadowView;
    private ImageView stickerView;
    private TextView statusView;
    private LinearLayout progressCard;
    private TextView progressText;
    private HorizontalScrollView selectorScroll;
    private LinearLayout selectorRow;
    private LinearLayout buttonsRow;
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
        if (moduleClient != null && installListener != null) {
            try {
                moduleClient.unregisterListener(installListener);
            } catch (Exception ignored) {
            }
        }
        if (segmenter != null) {
            try {
                segmenter.close();
            } catch (Exception ignored) {
            }
            segmenter = null;
        }
        super.onDestroy();
    }

    // ---- Interface ---------------------------------------------------------

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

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
        LinearLayout header = row();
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
        FrameLayout.LayoutParams headerParams = new FrameLayout.LayoutParams(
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
        FrameLayout.LayoutParams buttonsParams = new FrameLayout.LayoutParams(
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
                ensureModelThenSegment();
            });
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
        } catch (Exception | OutOfMemoryError ignored) {
            backgroundView.setImageBitmap(bitmap);
        }
    }

    private SubjectSegmenter segmenter() {
        if (segmenter == null) {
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
        setProgress("Vérification du modèle de détourage…");
        try {
            moduleClient = ModuleInstall.getClient(this);
            moduleClient.areModulesAvailable(segmenter())
                    .addOnSuccessListener(response -> {
                        if (destroyed) return;
                        if (response.areModulesAvailable()) {
                            modelReady = true;
                            runSegmentation();
                        } else {
                            downloadModel();
                        }
                    })
                    .addOnFailureListener(e -> {
                        if (destroyed) return;
                        // Repli : lancer quand même, ML Kit téléchargera
                        // le modèle au premier traitement ou échouera
                        // proprement, message honnête à l'appui.
                        downloadModel();
                    });
        } catch (Exception e) {
            processing = false;
            showError("Détourage indisponible",
                    "Les services Google nécessaires au détourage ne "
                            + "répondent pas sur cet appareil.", true);
        }
    }

    private void downloadModel() {
        setProgress("Téléchargement du modèle de détourage…\n"
                + "Une seule fois, ensuite tout se fait sur l'appareil.");
        installListener = update -> {
            if (destroyed) return;
            int state = update.getInstallState();
            if (state == ModuleInstallStatusUpdate.InstallState
                    .STATE_DOWNLOADING) {
                ModuleInstallStatusUpdate.ProgressInfo info =
                        update.getProgressInfo();
                if (info != null && info.getTotalBytesToDownload() > 0) {
                    long percent = info.getBytesDownloaded() * 100
                            / info.getTotalBytesToDownload();
                    setProgress("Téléchargement du modèle de détourage… "
                            + percent + " %\nUne seule fois, ensuite tout "
                            + "se fait sur l'appareil.");
                }
            } else if (state == ModuleInstallStatusUpdate.InstallState
                    .STATE_COMPLETED) {
                modelReady = true;
                runSegmentation();
            } else if (state == ModuleInstallStatusUpdate.InstallState
                    .STATE_FAILED
                    || state == ModuleInstallStatusUpdate.InstallState
                    .STATE_CANCELED) {
                processing = false;
                showError("Modèle non téléchargé",
                        "Le modèle de détourage n'a pas pu être téléchargé. "
                                + "Vérifiez la connexion, puis réessayez : "
                                + "il ne se télécharge qu'une fois.", true);
            }
        };
        try {
            ModuleInstallRequest request = ModuleInstallRequest.newBuilder()
                    .addApi(segmenter())
                    .setListener(installListener)
                    .build();
            moduleClient.installModules(request)
                    .addOnSuccessListener(response -> {
                        if (destroyed) return;
                        if (response.areModulesAlreadyInstalled()) {
                            modelReady = true;
                            runSegmentation();
                        }
                        // Sinon l'écouteur d'état prend le relais.
                    })
                    .addOnFailureListener(e -> {
                        if (destroyed) return;
                        processing = false;
                        showError("Modèle non téléchargé",
                                "Le modèle de détourage n'a pas pu être "
                                        + "téléchargé. Vérifiez la connexion, "
                                        + "puis réessayez : il ne se "
                                        + "télécharge qu'une fois.", true);
                    });
        } catch (Exception e) {
            processing = false;
            showError("Détourage indisponible",
                    "Les services Google nécessaires au détourage ne "
                            + "répondent pas sur cet appareil.", true);
        }
    }

    private void runSegmentation() {
        if (destroyed || source == null) return;
        setProgress("Détourage du sujet…");
        try {
            InputImage image = InputImage.fromBitmap(source, 0);
            segmenter().process(image)
                    .addOnSuccessListener(this::onSegmentationResult)
                    .addOnFailureListener(e -> {
                        if (destroyed) return;
                        processing = false;
                        showError("Détourage impossible",
                                "Le détourage a échoué sur cette photo. "
                                        + "Réessayez, ou choisissez une photo "
                                        + "avec un sujet bien visible.", true);
                    });
        } catch (Exception e) {
            processing = false;
            showError("Détourage impossible",
                    "Le détourage a échoué sur cette photo.", true);
        }
    }

    private void onSegmentationResult(SubjectSegmentationResult result) {
        if (destroyed || source == null) return;
        int width = source.getWidth();
        int height = source.getHeight();
        new Thread(() -> {
            List<SubjectData> found = new ArrayList<>();
            try {
                List<Subject> list = result.getSubjects();
                if (list != null) {
                    for (Subject subject : list) {
                        float[] full = fullMask(subject, width, height);
                        if (full == null) continue;
                        float fraction = StickerLogic.subjectFraction(full);
                        if (!StickerLogic.isUsableSubject(fraction)) continue;
                        found.add(new SubjectData(full,
                                Math.round(fraction * width * height)));
                    }
                }
                if (found.isEmpty()) {
                    FloatBuffer foreground =
                            result.getForegroundConfidenceMask();
                    if (foreground != null
                            && foreground.remaining() >= width * height) {
                        float[] full = new float[width * height];
                        foreground.rewind();
                        foreground.get(full);
                        float fraction = StickerLogic.subjectFraction(full);
                        if (StickerLogic.isUsableSubject(fraction)) {
                            found.add(new SubjectData(full,
                                    Math.round(fraction * width * height)));
                        }
                    }
                }
            } catch (Exception | OutOfMemoryError ignored) {
                found.clear();
            }
            Collections.sort(found, (a, b) -> Long.compare(b.area, a.area));
            while (found.size() > MAX_SUBJECTS) {
                found.remove(found.size() - 1);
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
        } catch (Exception | OutOfMemoryError e) {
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
            Bitmap composed = composeSticker(subject);
            Bitmap shadow = composed != null ? shadowBitmap(composed) : null;
            main.post(() -> {
                if (destroyed || selected != index) return;
                if (composed == null) {
                    showError("Détourage impossible",
                            "Ce sujet n'a pas pu être détouré.", false);
                    return;
                }
                selectedSticker = composed;
                stickerView.setImageBitmap(composed);
                shadowView.setImageBitmap(shadow);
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
        } catch (Exception e) {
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
            Uri saved = MediaOps.saveStickerPng(this, sticker,
                    StickerLogic.fileName(System.currentTimeMillis()));
            main.post(() -> {
                if (destroyed) return;
                saveButton.setEnabled(true);
                saveButton.setAlpha(1f);
                if (saved != null) {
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
            } catch (Exception ignored) {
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
                startActivity(Intent.createChooser(intent,
                        "Partager le sticker"));
            });
        }).start();
    }

    // ---- Erreurs -----------------------------------------------------------------

    private void showError(String title, String message, boolean retry) {
        hideProgress();
        NiceDialog.Builder builder = new NiceDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setCancelable(false);
        if (retry) {
            builder.setPositiveButton("Réessayer", (dialog, which) -> {
                if (source == null) {
                    loadAndSegment();
                } else {
                    processing = true;
                    ensureModelThenSegment();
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
}
