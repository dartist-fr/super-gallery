package fr.dartist.supergallery;

import android.app.Activity;
import android.content.ContentValues;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.media.MediaMuxer;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.VideoView;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Éditeur vidéo réel, ouvert depuis la visionneuse (crayon) sur l'élément
 * vidéo courant de MediaHolder. Aperçu en boucle sur la zone choisie,
 * timeline de miniatures, curseurs début/fin (minimum 0,5 s), rotation
 * 0/90/180/270 écrite comme orientation, coupe du son, vitesse
 * 0,5/1/1,5/2× par échelle des timestamps, extraction de l'image
 * actuelle en photo.
 *
 * Enregistrement : copie dans le même album via MediaExtractor +
 * MediaMuxer, SANS réencodage. Conséquences dites dans l'écran : la
 * coupe démarre à l'image-clé précédente, et à vitesse différente de
 * 1× le son est retiré (il ne peut pas suivre sans réencodage).
 * L'original n'est jamais écrasé ; en cas d'échec ou d'annulation,
 * l'entrée MediaStore partielle est supprimée.
 *
 * Recadrage vidéo (0.5.0) : réencodage H.264 réel via
 * VideoTranscoder quand un format est choisi ; sans recadrage, le
 * chemin copie sans réencodage ci-dessus reste utilisé.
 */
public class VideoEditorActivity extends Activity {

    private static final int SEEK_STEPS = 10000;
    private static final int TIMELINE_FRAMES = 8;
    /** Marge de lecture au-delà de la fin avant d'arrêter (échantillons entrelacés). */
    private static final long END_GRACE_US = 2_000_000L;

    private Store store;
    private Theme theme;
    private MediaItem item;

    private long durationMs;
    private long startMs;
    private long endMs;
    private int sourceRotation;
    private volatile boolean metadataReady = false;
    private final AtomicBoolean extracting = new AtomicBoolean(false);
    private int addedRotation;
    private int cropIndex = 0;
    private LinearLayout cropRow;
    private String progressVerb = "copie sans réencodage";
    private double speed = 1.0d;
    private boolean mute;

    private VideoView videoView;
    private MediaPlayer player;
    private boolean prepared;
    private boolean destroyed;
    private boolean updatingUi;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ScrollKeeper scrollKeeper = new ScrollKeeper();

    private TextView positionLabel;
    private TextView zoneLabel;
    private TextView startLabel;
    private TextView endLabel;
    private TextView soundNote;
    private SeekBar startSeek;
    private SeekBar endSeek;
    private ProgressBar playhead;
    private IconView playIcon;
    private final List<ImageView> thumbViews = new ArrayList<>();
    private final List<Bitmap> thumbBitmaps = new ArrayList<>();
    private long[] thumbTimes = new long[0];
    private LinearLayout rotationRow;
    private LinearLayout speedRow;
    private TextView muteChip;

    private final AtomicBoolean saving = new AtomicBoolean(false);
    private final AtomicBoolean cancelRequested = new AtomicBoolean(false);
    private NiceDialog progressDialog;
    private ProgressBar progressBar;
    private TextView progressLabel;

    private static final class CancelledException extends Exception {
    }

    // ---- Cycle de vie --------------------------------------------------------

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            CrashLog.install(this);
            store = new Store(this);
            if (store.hideInRecents()) {
                getWindow().addFlags(
                        android.view.WindowManager.LayoutParams.FLAG_SECURE);
            }
            theme = Theme.from(this, store);
            int safeIndex = clampIndex(MediaHolder.index,
                    MediaHolder.items == null ? 0 : MediaHolder.items.size());
            item = safeIndex < 0 ? null : MediaHolder.items.get(safeIndex);
            CrashLog.setContext("éditeur vidéo", item);
            if (item == null || !item.isVideo) {
                showFatal("L'éditeur vidéo concerne les vidéos");
                return;
            }
            durationMs = Math.max(0L, item.durationMs);
            startMs = 0L;
            endMs = durationMs;
            scrollKeeper.restoreFrom(savedInstanceState, "scrollPositions");
            buildUi();
            setupPlayer();
            loadMetadataAndThumbs();
            handler.post(tick);
        } catch (Exception e) {
            showFatal("Impossible d'ouvrir l'éditeur vidéo");
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        scrollKeeper.saveTo(outState, "scrollPositions");
    }

    @Override
    public void onConfigurationChanged(
            android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        scrollKeeper.captureAll();
        scrollKeeper.restoreAll();
    }

    private static int clampIndex(int index, int size) {
        if (size <= 0) return -1;
        return Math.max(0, Math.min(size - 1, index));
    }

    /** Erreur bloquante en joli encadré, puis fermeture à la validation. */
    private void showFatal(String message) {
        try {
            new NiceDialog.Builder(this)
                    .setTitle("Information")
                    .setMessage(message)
                    .setCancelable(false)
                    .setPositiveButton("OK", (d, w) -> finish())
                    .show();
        } catch (Exception ignored) {
            finish();
        }
    }

    private void showInfo(String title, String message) {
        if (destroyed || isFinishing() || isDestroyed()) return;
        try {
            new NiceDialog.Builder(this)
                    .setTitle(title)
                    .setMessage(message)
                    .setPositiveButton("OK", null)
                    .show();
        } catch (Exception ignored) {
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(tick);
        pausePreview();
    }

    @Override
    protected void onResume() {
        super.onResume();
        Store lockStore = new Store(this);
        if (AppLockLogic.secondaryMustClose(lockStore.appLock(),
                lockStore.hasPin(),
                PixelleApplication.sessionUnlocked,
                lockStore.backgroundAt(), System.currentTimeMillis())) {
            finish();
            return;
        }
        handler.removeCallbacks(tick);
        handler.post(tick);
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        handler.removeCallbacksAndMessages(null);
        cancelRequested.set(true);
        try {
            if (videoView != null) videoView.stopPlayback();
        } catch (Exception ignored) {
        }
        player = null;
        for (Bitmap bitmap : thumbBitmaps) {
            try {
                if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
            } catch (Exception ignored) {
            }
        }
        thumbBitmaps.clear();
        dismissProgress();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (saving.get()) {
            // Retour pendant l'enregistrement = demande d'annulation.
            cancelRequested.set(true);
            dismissProgress();
            return;
        }
        if (isDirty()) {
            try {
                new NiceDialog.Builder(this)
                        .setTitle("Quitter sans enregistrer ?")
                        .setMessage("Vos réglages seront perdus. "
                                + "La vidéo d'origine n'a pas été modifiée.")
                        .setNegativeButton("Rester", null)
                        .setPositiveButton("Quitter", (d, w) -> finish())
                        .show();
                return;
            } catch (Exception ignored) {
            }
        }
        finish();
    }

    private boolean isDirty() {
        return startMs > 0 || (durationMs > 0 && endMs < durationMs)
                || addedRotation != 0 || mute || cropIndex != 0
                || Math.abs(speed - 1.0d) > 0.0001d;
    }

    // ---- Interface -------------------------------------------------------------

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(0, insets.getSystemWindowInsetTop(), 0,
                    insets.getSystemWindowInsetBottom());
            return insets;
        });
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
        }

        // En-tête : fermer, titre, Enregistrer.
        LinearLayout header = row();
        header.setPadding(dp(10), dp(8), dp(12), dp(4));
        header.addView(iconButton(IconView.CLOSE, "Fermer",
                v -> onBackPressed()));
        TextView title = text("Modifier la vidéo", 17, Color.WHITE, true);
        title.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        titleParams.setMargins(dp(6), 0, 0, 0);
        header.addView(title, titleParams);
        TextView save = text("Enregistrer", 15, Color.WHITE, true);
        save.setGravity(Gravity.CENTER);
        save.setBackground(rounded(theme.accent, 999));
        save.setPadding(dp(18), dp(9), dp(18), dp(9));
        save.setOnClickListener(v -> confirmSave());
        header.addView(save);
        root.addView(header);

        TextView name = text(item.name, 12, 0xFF9A9AA6, false);
        name.setGravity(Gravity.CENTER);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        name.setPadding(dp(16), 0, dp(16), dp(6));
        root.addView(name);

        // Aperçu vidéo + bouton lecture/pause superposé.
        FrameLayout stage = new FrameLayout(this);
        stage.setBackgroundColor(Color.BLACK);
        videoView = new VideoView(this);
        FrameLayout.LayoutParams videoParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT);
        videoParams.gravity = Gravity.CENTER;
        stage.addView(videoView, videoParams);
        FrameLayout playButton = new FrameLayout(this);
        playButton.setBackground(rounded(0x99000000, 999));
        playButton.setContentDescription("Lecture ou pause");
        playIcon = new IconView(this, IconView.PAUSE, Color.WHITE);
        FrameLayout.LayoutParams iconParams = new FrameLayout.LayoutParams(
                dp(26), dp(26));
        iconParams.gravity = Gravity.CENTER;
        playButton.addView(playIcon, iconParams);
        FrameLayout.LayoutParams playParams = new FrameLayout.LayoutParams(
                dp(54), dp(54));
        playParams.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        playParams.setMargins(0, 0, 0, dp(12));
        stage.addView(playButton, playParams);
        playButton.setOnClickListener(v -> togglePlay());
        stage.setOnClickListener(v -> togglePlay());
        root.addView(stage, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // Panneau de réglages défilant.
        ScrollView scroll = new ScrollView(this);
        scrollKeeper.register(scroll, "video-editor");
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setBackgroundColor(0xFF101014);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(16), dp(12), dp(16), dp(18));
        scroll.addView(panel);
        int screenHeight = getResources().getDisplayMetrics().heightPixels;
        int panelHeight = Math.min(dp(400), Math.round(screenHeight * 0.55f));
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, panelHeight));

        buildTrimSection(panel);
        buildCropSection(panel);
        buildRotationSection(panel);
        buildSpeedSection(panel);
        buildSoundSection(panel);
        buildExtractSection(panel);
        buildHonestNotes(panel);

        setContentView(root);
        refreshAll();
    }

    private void buildTrimSection(LinearLayout panel) {
        panel.addView(sectionLabel("Couper"));
        positionLabel = text("", 13, 0xFFC9C9D1, false);
        panel.addView(positionLabel);
        playhead = new ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        playhead.setMax(SEEK_STEPS);
        playhead.setProgressTintList(
                android.content.res.ColorStateList.valueOf(theme.accent));
        playhead.setProgressBackgroundTintList(
                android.content.res.ColorStateList.valueOf(0xFF2A2A33));
        LinearLayout.LayoutParams headParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(4));
        headParams.setMargins(0, dp(6), 0, dp(8));
        panel.addView(playhead, headParams);

        // Timeline : miniatures réparties sur toute la vidéo.
        LinearLayout timeline = row();
        for (int i = 0; i < TIMELINE_FRAMES; i++) {
            ImageView thumb = new ImageView(this);
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumb.setBackgroundColor(0xFF1D1D24);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    0, dp(52), 1f);
            if (i > 0) params.setMargins(dp(2), 0, 0, 0);
            timeline.addView(thumb, params);
            thumbViews.add(thumb);
        }
        panel.addView(timeline);

        startLabel = text("", 13, Color.WHITE, false);
        panel.addView(withTopMargin(startLabel, 10));
        startSeek = trimSeekBar(true);
        panel.addView(startSeek);
        endLabel = text("", 13, Color.WHITE, false);
        panel.addView(endLabel);
        endSeek = trimSeekBar(false);
        panel.addView(endSeek);
        zoneLabel = text("", 13, 0xFF9A9AA6, false);
        panel.addView(zoneLabel);
    }

    private SeekBar trimSeekBar(boolean isStart) {
        SeekBar seek = new SeekBar(this);
        seek.setMax(SEEK_STEPS);
        seek.setProgressTintList(
                android.content.res.ColorStateList.valueOf(theme.accent));
        seek.setThumbTintList(
                android.content.res.ColorStateList.valueOf(theme.accent));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress,
                                          boolean fromUser) {
                if (!fromUser || updatingUi || durationMs <= 0) return;
                long ms = Math.round(durationMs * progress / (double) SEEK_STEPS);
                if (isStart) {
                    startMs = VideoEditLogic.clampStart(durationMs, ms, endMs);
                    seekPreview(startMs);
                } else {
                    endMs = VideoEditLogic.clampEnd(durationMs, startMs, ms);
                    if (currentPosition() > endMs) seekPreview(startMs);
                }
                refreshAll();
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                // Aperçu immédiat de la zone choisie, en boucle.
                seekPreview(startMs);
                playPreview();
            }
        });
        return seek;
    }

    private void buildCropSection(LinearLayout panel) {
        panel.addView(withTopMargin(sectionLabel("Recadrer"), 16));
        cropRow = row();
        panel.addView(cropRow);
        panel.addView(note("Recadrage centré au format choisi, par réencodage "
                + "H.264 (grand côté 1920 px max) : plus lent que la copie "
                + "simple, coupe à l'image près, rotation intégrée à "
                + "l'image. Les vidéos HDR peuvent perdre en éclat. "
                + "« Original » = copie sans réencodage, comme avant."));
    }

    private void buildRotationSection(LinearLayout panel) {
        panel.addView(withTopMargin(sectionLabel("Pivoter"), 16));
        rotationRow = row();
        panel.addView(rotationRow);
        panel.addView(note("Rotation écrite comme orientation de la copie : "
                + "la plupart des lecteurs l'appliquent, certains l'ignorent."));
    }

    private void buildSpeedSection(LinearLayout panel) {
        panel.addView(withTopMargin(sectionLabel("Vitesse"), 16));
        speedRow = row();
        panel.addView(speedRow);
    }

    private void buildSoundSection(LinearLayout panel) {
        panel.addView(withTopMargin(sectionLabel("Son"), 16));
        LinearLayout row = row();
        muteChip = chip("Couper le son", false, v -> {
            mute = !mute;
            applyPlayerSettings();
            refreshAll();
        });
        row.addView(muteChip);
        LinearLayout spacer = new LinearLayout(this);
        row.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        panel.addView(row);
        soundNote = note("");
        panel.addView(soundNote);
    }

    private void buildExtractSection(LinearLayout panel) {
        panel.addView(withTopMargin(sectionLabel("Image"), 16));
        TextView extract = text("Extraire l'image actuelle en photo",
                15, Color.WHITE, true);
        extract.setGravity(Gravity.CENTER);
        extract.setBackground(rounded(0xFF1D1D24, 18));
        extract.setPadding(dp(16), dp(14), dp(16), dp(14));
        extract.setOnClickListener(v -> extractFrame());
        panel.addView(extract, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
    }

    private void buildHonestNotes(LinearLayout panel) {
        panel.addView(withTopMargin(note(
                "Coupe sans réencodage : le début réel peut reculer jusqu'à "
                        + "l'image-clé précédente (souvent moins d'une seconde, "
                        + "parfois plus)."), 16));
        panel.addView(note(
                "Avec un recadrage, la copie est réencodée : qualité très "
                        + "proche de l'originale, fichier parfois plus léger."));
        panel.addView(note(
                "L'original n'est jamais modifié : l'enregistrement crée "
                        + "une copie dans le même album."));
    }

    // ---- Rafraîchissement de l'écran -------------------------------------------

    private void refreshAll() {
        updatingUi = true;
        try {
            if (durationMs > 0) {
                long[] zone = VideoEditLogic.clampTrim(durationMs, startMs, endMs);
                startMs = zone[0];
                endMs = zone[1];
                startSeek.setEnabled(true);
                endSeek.setEnabled(true);
                startSeek.setProgress(progressOf(startMs));
                endSeek.setProgress(progressOf(endMs));
            } else {
                startSeek.setEnabled(false);
                endSeek.setEnabled(false);
            }
            startLabel.setText("Début : " + VideoEditLogic.formatTime(startMs));
            endLabel.setText("Fin : " + VideoEditLogic.formatTime(endMs));
            long output = VideoEditLogic.outputDurationMs(startMs, endMs, speed);
            zoneLabel.setText("Zone gardée : "
                    + VideoEditLogic.formatTime(endMs - startMs)
                    + "  •  copie : " + VideoEditLogic.formatTime(output)
                    + " à " + VideoEditLogic.speedLabel(speed));
            refreshChips();
            refreshThumbDimming();
            updatePositionLabel();
        } catch (Exception ignored) {
        } finally {
            updatingUi = false;
        }
    }

    private int progressOf(long ms) {
        if (durationMs <= 0) return 0;
        return (int) Math.max(0, Math.min(SEEK_STEPS,
                Math.round(SEEK_STEPS * ms / (double) durationMs)));
    }

    private void refreshChips() {
        if (cropRow != null) {
            cropRow.removeAllViews();
            for (int i = 0; i < VideoCropLogic.LABELS.length; i++) {
                final int index = i;
                TextView chip = chip(VideoCropLogic.LABELS[i], i == cropIndex,
                        v -> {
                            cropIndex = index;
                            refreshAll();
                        });
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
                if (i > 0) params.setMargins(dp(8), 0, 0, 0);
                cropRow.addView(chip, params);
            }
        }
        rotationRow.removeAllViews();
        for (int rotation : VideoEditLogic.ROTATIONS) {
            final int value = rotation;
            TextView chip = chip(rotation + "°", rotation == addedRotation, v -> {
                addedRotation = value;
                try {
                    videoView.setRotation(addedRotation);
                } catch (Exception ignored) {
                }
                refreshAll();
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (rotation > 0) params.setMargins(dp(8), 0, 0, 0);
            rotationRow.addView(chip, params);
        }
        speedRow.removeAllViews();
        for (double candidate : VideoEditLogic.SPEEDS) {
            final double value = candidate;
            TextView chip = chip(VideoEditLogic.speedLabel(candidate),
                    Math.abs(candidate - speed) < 0.0001d, v -> {
                        speed = value;
                        applyPlayerSettings();
                        refreshAll();
                    });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (candidate > VideoEditLogic.SPEEDS[0]) {
                params.setMargins(dp(8), 0, 0, 0);
            }
            speedRow.addView(chip, params);
        }
        muteChip.setText(mute ? "Son coupé" : "Couper le son");
        muteChip.setBackground(rounded(mute ? theme.accent : 0xFF1D1D24, 999));
        if (Math.abs(speed - 1.0d) > 0.0001d) {
            soundNote.setText("Vitesse différente de 1× : le son est retiré "
                    + "de la copie (sans réencodage, il ne peut pas suivre "
                    + "les images). L'aperçu est donc muet.");
        } else if (mute) {
            soundNote.setText("Son coupé dans la copie.");
        } else {
            soundNote.setText("Son conservé (vitesse 1×, son non coupé).");
        }
    }

    private void refreshThumbDimming() {
        for (int i = 0; i < thumbViews.size(); i++) {
            float alpha = 1f;
            if (i < thumbTimes.length && durationMs > 0) {
                long time = thumbTimes[i];
                alpha = (time >= startMs && time <= endMs) ? 1f : 0.3f;
            }
            thumbViews.get(i).setAlpha(alpha);
        }
    }

    private void updatePositionLabel() {
        if (positionLabel == null) return;
        long position = currentPosition();
        positionLabel.setText("Lecture : " + VideoEditLogic.formatTime(position)
                + " / " + VideoEditLogic.formatTime(durationMs)
                + "  •  zone " + VideoEditLogic.formatTime(startMs)
                + " – " + VideoEditLogic.formatTime(endMs) + " en boucle");
        if (playhead != null) playhead.setProgress(progressOf(position));
        if (playIcon != null) {
            playIcon.setType(isPlaying() ? IconView.PAUSE : IconView.PLAY);
        }
    }

    // ---- Aperçu vidéo -------------------------------------------------------------

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (destroyed) return;
            try {
                if (isPlaying() && endMs > startMs
                        && currentPosition() >= endMs) {
                    seekPreview(startMs);
                }
                updatePositionLabel();
            } catch (Exception ignored) {
            }
            handler.postDelayed(this, 120L);
        }
    };

    private void setupPlayer() {
        try {
            videoView.setOnPreparedListener(mp -> {
                player = mp;
                prepared = true;
                try {
                    long realDuration = mp.getDuration();
                    if (realDuration > 0 && durationMs <= 0) {
                        durationMs = realDuration;
                        if (endMs <= 0) endMs = durationMs;
                    }
                } catch (Exception ignored) {
                }
                applyPlayerSettings();
                seekPreview(startMs);
                playPreview();
                refreshAll();
            });
            videoView.setOnCompletionListener(mp -> {
                // Fin de fichier atteinte (zone jusqu'au bout) : boucler.
                seekPreview(startMs);
                playPreview();
            });
            videoView.setOnErrorListener((mp, what, extra) -> {
                prepared = false;
                player = null;
                showInfo("Information",
                        "Lecture de l'aperçu impossible pour cette vidéo. "
                                + "Les réglages restent possibles, mais "
                                + "l'enregistrement peut échouer si le format "
                                + "n'est pas pris en charge.");
                updatePositionLabel();
                return true; // pas de dialogue système
            });
            videoView.setVideoURI(Uri.parse(item.uri));
        } catch (Exception e) {
            showInfo("Information", "Aperçu vidéo indisponible pour ce fichier.");
        }
    }

    /** Vitesse et son de l'aperçu = ceux de la future copie. */
    private void applyPlayerSettings() {
        if (player == null) return;
        try {
            player.setPlaybackParams(new PlaybackParams()
                    .setSpeed((float) speed));
        } catch (Exception ignored) {
        }
        try {
            float volume = VideoEditLogic.audioKept(mute, speed) ? 1f : 0f;
            player.setVolume(volume, volume);
        } catch (Exception ignored) {
        }
    }

    private boolean isPlaying() {
        try {
            return videoView != null && prepared && videoView.isPlaying();
        } catch (Exception e) {
            return false;
        }
    }

    private long currentPosition() {
        try {
            return videoView == null ? startMs
                    : Math.max(0L, videoView.getCurrentPosition());
        } catch (Exception e) {
            return startMs;
        }
    }

    private void seekPreview(long ms) {
        try {
            if (videoView != null) {
                videoView.seekTo((int) Math.max(0L,
                        Math.min(Integer.MAX_VALUE, ms)));
            }
        } catch (Exception ignored) {
        }
    }

    private void playPreview() {
        try {
            if (videoView != null) videoView.start();
        } catch (Exception ignored) {
        }
        updatePositionLabel();
    }

    private void pausePreview() {
        try {
            if (videoView != null && videoView.isPlaying()) videoView.pause();
        } catch (Exception ignored) {
        }
        updatePositionLabel();
    }

    private void togglePlay() {
        if (isPlaying()) {
            pausePreview();
        } else {
            long position = currentPosition();
            if (position < startMs || position >= endMs) seekPreview(startMs);
            playPreview();
        }
    }

    // ---- Métadonnées et miniatures (arrière-plan borné) --------------------------

    private void loadMetadataAndThumbs() {
        final String uri = item.uri;
        final long knownDuration = durationMs;
        new Thread(() -> {
            MediaMetadataRetriever retriever = null;
            try {
                retriever = new MediaMetadataRetriever();
                retriever.setDataSource(VideoEditorActivity.this,
                        Uri.parse(uri));
                long duration = knownDuration;
                try {
                    String value = retriever.extractMetadata(
                            MediaMetadataRetriever.METADATA_KEY_DURATION);
                    if (value != null) {
                        long parsed = Long.parseLong(value);
                        if (parsed > 0) duration = parsed;
                    }
                } catch (Exception ignored) {
                }
                int rotation = 0;
                try {
                    String value = retriever.extractMetadata(
                            MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
                    if (value != null) rotation = Integer.parseInt(value);
                } catch (Exception ignored) {
                }
                final long finalDuration = duration;
                final int finalRotation = rotation;
                // Orientation publiée AVANT les miniatures : enregistrer
                // vite ne doit pas composer avec une rotation par défaut.
                runOnUiThread(() -> {
                    sourceRotation = VideoEditLogic.normalizeRotation(
                            finalRotation);
                    if (finalDuration > 0) {
                        durationMs = finalDuration;
                        if (endMs <= 0 || endMs > durationMs) {
                            endMs = durationMs;
                        }
                        if (startMs >= endMs) startMs = 0L;
                    }
                    metadataReady = true;
                    refreshAll();
                });
                final long[] times = VideoEditLogic.frameTimes(
                        finalDuration, TIMELINE_FRAMES);
                final List<Bitmap> frames = new ArrayList<>();
                for (long timeMs : times) {
                    if (destroyed) break;
                    Bitmap frame = null;
                    try {
                        frame = retriever.getFrameAtTime(timeMs * 1000L,
                                MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                    } catch (Exception ignored) {
                    }
                    frames.add(scaleThumb(frame));
                }
                runOnUiThread(() -> {
                    if (destroyed || isFinishing() || isDestroyed()) {
                        recycleAll(frames);
                        return;
                    }
                    sourceRotation = VideoEditLogic.normalizeRotation(finalRotation);
                    metadataReady = true;
                    thumbTimes = times;
                    for (int i = 0; i < thumbViews.size()
                            && i < frames.size(); i++) {
                        Bitmap bitmap = frames.get(i);
                        if (bitmap != null) {
                            thumbViews.get(i).setImageBitmap(bitmap);
                            thumbBitmaps.add(bitmap);
                        }
                    }
                    refreshAll();
                });
            } catch (Exception ignored) {
                metadataReady = true;
                // Miniatures indisponibles : l'éditeur reste utilisable.
            } finally {
                releaseRetriever(retriever);
            }
        }).start();
    }

    /** Miniature bornée (192 px max) ; l'image source est recyclée. */
    private Bitmap scaleThumb(Bitmap frame) {
        if (frame == null) return null;
        try {
            int width = frame.getWidth();
            int height = frame.getHeight();
            int max = Math.max(width, height);
            if (max <= 192) return frame;
            float ratio = 192f / max;
            Bitmap scaled = Bitmap.createScaledBitmap(frame,
                    Math.max(1, Math.round(width * ratio)),
                    Math.max(1, Math.round(height * ratio)), true);
            if (scaled != frame) frame.recycle();
            return scaled;
        } catch (Exception e) {
            return frame;
        }
    }

    private static void recycleAll(List<Bitmap> bitmaps) {
        for (Bitmap bitmap : bitmaps) {
            try {
                if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
            } catch (Exception ignored) {
            }
        }
    }

    private static void releaseRetriever(MediaMetadataRetriever retriever) {
        if (retriever == null) return;
        try {
            retriever.release();
        } catch (Exception ignored) {
        }
    }

    // ---- Extraction de l'image actuelle -------------------------------------------

    private void extractFrame() {
        if (saving.get() || !extracting.compareAndSet(false, true)) return;
        pausePreview();
        final long positionMs = currentPosition();
        final int rotation = addedRotation;
        final NiceDialog progress = NiceDialog.showProgress(this,
                "Extraire l'image", "Extraction de l'image actuelle…");
        new Thread(() -> {
            Bitmap frame = null;
            Bitmap rotated = null;
            Uri created = null;
            String error = null;
            MediaMetadataRetriever retriever = null;
            try {
                retriever = new MediaMetadataRetriever();
                retriever.setDataSource(VideoEditorActivity.this,
                        Uri.parse(item.uri));
                try {
                    frame = retriever.getFrameAtTime(positionMs * 1000L,
                            MediaMetadataRetriever.OPTION_CLOSEST);
                } catch (Exception ignored) {
                }
                if (frame == null) {
                    frame = retriever.getFrameAtTime(positionMs * 1000L,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                }
                if (frame == null) {
                    error = "Aucune image lisible à cette position.";
                } else {
                    Bitmap toSave = frame;
                    if (rotation != 0) {
                        Matrix matrix = new Matrix();
                        matrix.postRotate(rotation);
                        rotated = Bitmap.createBitmap(frame, 0, 0,
                                frame.getWidth(), frame.getHeight(),
                                matrix, true);
                        toSave = rotated;
                    }
                    // Même album que la vidéo, JPEG, original intact.
                    created = MediaOps.saveEditedCopy(VideoEditorActivity.this,
                            item, toSave,
                            VideoEditLogic.framePhotoName(item.name, positionMs));
                    if (created == null) {
                        error = "Android a refusé l'enregistrement de la photo.";
                    }
                }
            } catch (Exception e) {
                error = "Extraction impossible pour cette vidéo.";
            } finally {
                releaseRetriever(retriever);
                recycleAll(java.util.Arrays.asList(frame, rotated));
            }
            final Uri finalCreated = created;
            final String finalError = error;
            runOnUiThread(() -> {
                extracting.set(false);
                try {
                    progress.dismiss();
                } catch (Exception ignored) {
                }
                if (finalCreated != null) {
                    showInfo("Photo enregistrée",
                            "« " + VideoEditLogic.framePhotoName(item.name,
                                    positionMs) + " » a été ajoutée dans "
                                    + "l'album « " + item.bucketName + " ».");
                } else {
                    showInfo("Information", finalError == null
                            ? "Extraction impossible." : finalError);
                }
            });
        }).start();
    }

    // ---- Enregistrement de la copie ------------------------------------------------

    private void confirmSave() {
        if (saving.get()) return;
        if (!metadataReady) {
            showInfo("Un instant",
                    "Les informations de la vidéo se chargent encore. "
                            + "Réessayez dans une seconde pour que "
                            + "l'orientation de la copie soit juste.");
            return;
        }
        String error = VideoEditLogic.validate(durationMs, startMs, endMs,
                speed, addedRotation);
        if (error != null) {
            showInfo("Information", error);
            return;
        }
        boolean keepAudio = VideoEditLogic.audioKept(mute, speed);
        StringBuilder summary = new StringBuilder();
        summary.append("Nouvelle vidéo « ")
                .append(VideoEditLogic.editedVideoName(item.name))
                .append(" » dans l'album « ").append(item.bucketName)
                .append(" ».\n\n");
        summary.append("• Zone : ").append(VideoEditLogic.formatTime(startMs))
                .append(" – ").append(VideoEditLogic.formatTime(endMs))
                .append(" (début réel à l'image-clé précédente)\n");
        summary.append("• Vitesse : ").append(VideoEditLogic.speedLabel(speed))
                .append("  •  durée de la copie : ")
                .append(VideoEditLogic.formatTime(
                        VideoEditLogic.outputDurationMs(startMs, endMs, speed)))
                .append("\n");
        summary.append("• Recadrage : ")
                .append(cropIndex == 0 ? "original (sans réencodage)"
                        : VideoCropLogic.LABELS[cropIndex]
                        + " centré, réencodé H.264")
                .append("\n");
        summary.append("• Rotation ajoutée : ").append(addedRotation)
                .append("° (orientation de la copie)\n");
        summary.append("• Son : ").append(keepAudio
                ? "conservé"
                : (mute && Math.abs(speed - 1.0d) < 0.0001d
                        ? "coupé"
                        : "retiré, car la vitesse n'est pas 1×"))
                .append("\n\nL'original n'est pas modifié.");
        try {
            new NiceDialog.Builder(this)
                    .setTitle("Enregistrer la copie")
                    .setMessage(summary.toString())
                    .setNegativeButton("Annuler", null)
                    .setPositiveButton("Enregistrer", (d, w) -> startSave())
                    .show();
        } catch (Exception ignored) {
        }
    }

    private void startSave() {
        if (!saving.compareAndSet(false, true)) return;
        cancelRequested.set(false);
        pausePreview();
        showSaveProgress();
        // Réglages figés pour le fil d'enregistrement.
        final long saveStart = startMs;
        final long saveEnd = endMs;
        final double saveSpeed = speed;
        final boolean keepAudio = VideoEditLogic.audioKept(mute, speed);
        final int orientation = VideoEditLogic.combineRotation(
                sourceRotation, addedRotation);
        final int saveCropIndex = cropIndex;
        progressVerb = saveCropIndex == 0
                ? "copie sans réencodage" : "recadrage et réencodage";
        new Thread(() -> {
            String error = null;
            boolean cancelled = false;
            try {
                if (saveCropIndex == 0) {
                    saveCopy(saveStart, saveEnd, saveSpeed, keepAudio, orientation);
                } else {
                    saveCropped(saveStart, saveEnd, saveSpeed, keepAudio,
                            orientation, VideoCropLogic.RATIOS[saveCropIndex]);
                }
            } catch (CancelledException e) {
                cancelled = true;
            } catch (SaveException e) {
                error = e.getMessage();
            } catch (Exception e) {
                error = "Enregistrement impossible : "
                        + (e.getMessage() == null
                                ? e.getClass().getSimpleName() : e.getMessage());
            }
            final boolean finalCancelled = cancelled;
            final String finalError = error;
            runOnUiThread(() -> {
                saving.set(false);
                dismissProgress();
                if (finalCancelled) {
                    showInfo("Enregistrement annulé",
                            "Aucun fichier n'a été conservé et l'original "
                                    + "n'a pas été modifié.");
                } else if (finalError != null) {
                    showInfo("Enregistrement impossible", finalError
                            + "\n\nAucune copie partielle n'a été conservée "
                            + "et l'original n'a pas été modifié.");
                } else {
                    showInfo("Copie enregistrée",
                            "« " + VideoEditLogic.editedVideoName(item.name)
                                    + " » a été ajoutée dans l'album « "
                                    + item.bucketName + " ».");
                }
            });
        }).start();
    }

    private static final class SaveException extends Exception {
        SaveException(String message) {
            super(message);
        }
    }

    private void showSaveProgress() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        progressBar = new ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setProgress(0);
        progressBar.setProgressTintList(
                android.content.res.ColorStateList.valueOf(theme.accent));
        layout.addView(progressBar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(6)));
        progressLabel = text("Préparation…", 14, 0xFF9A9AA6, false);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        labelParams.setMargins(0, dp(12), 0, 0);
        layout.addView(progressLabel, labelParams);
        try {
            progressDialog = new NiceDialog.Builder(this)
                    .setTitle("Enregistrer la copie")
                    .setView(layout)
                    .setCancelable(false)
                    .setNegativeButton("Annuler", (d, w) ->
                            cancelRequested.set(true))
                    .show();
        } catch (Exception ignored) {
            progressDialog = null;
        }
    }

    private void dismissProgress() {
        try {
            if (progressDialog != null && progressDialog.isShowing()) {
                progressDialog.dismiss();
            }
        } catch (Exception ignored) {
        }
        progressDialog = null;
    }

    private void reportProgress(int percent) {
        runOnUiThread(() -> {
            if (destroyed) return;
            try {
                if (progressBar != null) progressBar.setProgress(percent);
                if (progressLabel != null) {
                    progressLabel.setText(String.format(Locale.FRENCH,
                            "%d %% — " + progressVerb + "…", percent));
                }
            } catch (Exception ignored) {
            }
        });
    }

    /**
     * Copie sans réencodage vers une nouvelle entrée MediaStore du même
     * album. Toute sortie en erreur ou annulation supprime l'entrée
     * partielle ; l'original n'est jamais ouvert en écriture.
     */
    private void saveCopy(long saveStartMs, long saveEndMs, double saveSpeed,
                          boolean keepAudio, int orientation)
            throws CancelledException, SaveException {
        Uri newUri = insertPendingVideo();
        if (newUri == null) {
            throw new SaveException(
                    "Android a refusé la création de la copie dans l'album.");
        }
        boolean published = false;
        MediaExtractor extractor = null;
        MediaMuxer muxer = null;
        ParcelFileDescriptor fd = null;
        try {
            extractor = new MediaExtractor();
            try {
                extractor.setDataSource(this, Uri.parse(item.uri), null);
            } catch (IOException | RuntimeException e) {
                throw new SaveException("Lecture de la vidéo d'origine "
                        + "impossible (fichier déplacé ou format illisible).");
            }
            int videoTrack = -1;
            int audioTrack = -1;
            MediaFormat videoFormat = null;
            MediaFormat audioFormat = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat format;
                try {
                    format = extractor.getTrackFormat(i);
                } catch (RuntimeException ignored) {
                    continue;
                }
                String mime = format.getString(MediaFormat.KEY_MIME);
                if (mime == null) continue;
                if (videoTrack < 0 && mime.startsWith("video/")) {
                    videoTrack = i;
                    videoFormat = format;
                } else if (audioTrack < 0 && mime.startsWith("audio/")) {
                    audioTrack = i;
                    audioFormat = format;
                }
            }
            if (videoTrack < 0 || videoFormat == null) {
                throw new SaveException("Aucune piste vidéo lisible dans "
                        + "ce fichier : copie sans réencodage impossible.");
            }
            boolean useAudio = keepAudio && audioTrack >= 0;
            extractor.selectTrack(videoTrack);
            if (useAudio) extractor.selectTrack(audioTrack);

            try {
                fd = getContentResolver().openFileDescriptor(newUri, "rw");
            } catch (java.io.FileNotFoundException | RuntimeException e) {
                fd = null;
            }
            if (fd == null) {
                throw new SaveException(
                        "Android a refusé l'écriture de la copie.");
            }
            try {
                muxer = new MediaMuxer(fd.getFileDescriptor(),
                        MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            } catch (IOException | RuntimeException e) {
                throw new SaveException("Création du fichier MP4 impossible.");
            }
            int muxVideo;
            int muxAudio = -1;
            try {
                muxVideo = muxer.addTrack(videoFormat);
                if (useAudio) muxAudio = muxer.addTrack(audioFormat);
                muxer.setOrientationHint(orientation);
            } catch (RuntimeException e) {
                throw new SaveException("Format de cette vidéo non compatible "
                        + "avec une copie MP4 sans réencodage (les vidéos "
                        + "H.264/MP4 passent le mieux).");
            }

            long startUs = saveStartMs * 1000L;
            long endUs = saveEndMs * 1000L;
            long actualStartUs = findKeyframeStart(extractor, videoTrack,
                    startUs, endUs);
            muxer.start();
            long videoSamples = copySamples(extractor, muxer, videoTrack,
                    audioTrack, muxVideo, muxAudio, useAudio, actualStartUs,
                    endUs, saveSpeed);
            if (videoSamples == 0) {
                throw new SaveException("Aucune image copiable dans la zone "
                        + "choisie : essayez une zone plus longue.");
            }
            try {
                muxer.stop();
            } catch (RuntimeException e) {
                throw new SaveException("Finalisation du fichier MP4 "
                        + "impossible (format source incompatible ?).");
            }
            // Libération avant relecture de vérification.
            releaseMuxer(muxer);
            muxer = null;
            closeQuietly(fd);
            fd = null;
            if (!verifyVideo(newUri)) {
                throw new SaveException("La copie produite est illisible : "
                        + "elle a été supprimée.");
            }
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues done = new ContentValues();
                done.put(MediaStore.MediaColumns.IS_PENDING, 0);
                int updated;
                try {
                    updated = getContentResolver().update(newUri, done,
                            null, null);
                } catch (RuntimeException e) {
                    updated = 0;
                }
                if (updated <= 0) {
                    throw new SaveException("Publication de la copie "
                            + "refusée par Android.");
                }
            }
            published = true;
        } catch (CancelledException | SaveException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new SaveException("Copie interrompue : "
                    + (e.getMessage() == null
                            ? e.getClass().getSimpleName() : e.getMessage()));
        } finally {
            releaseMuxer(muxer);
            if (extractor != null) {
                try {
                    extractor.release();
                } catch (Exception ignored) {
                }
            }
            closeQuietly(fd);
            if (!published) deleteQuietly(newUri);
        }
    }

    /**
     * Instant réel de début : première image vidéo après un saut à
     * l'image-clé précédente, puis retour à cette image-clé pour copier
     * aussi le son aligné dessus.
     */
    private long findKeyframeStart(MediaExtractor extractor, int videoTrack,
                                   long startUs, long endUs)
            throws CancelledException, SaveException {
        try {
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
        } catch (RuntimeException e) {
            throw new SaveException("Positionnement dans la vidéo impossible.");
        }
        long actualStartUs = -1L;
        for (int guard = 0; guard < 20000; guard++) {
            if (cancelRequested.get()) throw new CancelledException();
            int track = extractor.getSampleTrackIndex();
            if (track < 0) break;
            long timeUs = extractor.getSampleTime();
            if (track == videoTrack) {
                actualStartUs = Math.max(0L, timeUs);
                break;
            }
            if (timeUs > endUs) break;
            if (!extractor.advance()) break;
        }
        if (actualStartUs < 0) {
            throw new SaveException("Aucune image-clé trouvée dans la zone "
                    + "choisie : déplacez le début ou allongez la zone.");
        }
        try {
            extractor.seekTo(actualStartUs,
                    MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
        } catch (RuntimeException e) {
            throw new SaveException("Positionnement dans la vidéo impossible.");
        }
        return actualStartUs;
    }

    /** Boucle de copie des échantillons ; retourne le nombre d'images écrites. */
    private long copySamples(MediaExtractor extractor, MediaMuxer muxer,
                             int videoTrack, int audioTrack, int muxVideo,
                             int muxAudio, boolean useAudio,
                             long actualStartUs, long endUs, double saveSpeed)
            throws CancelledException, SaveException {
        ByteBuffer buffer = ByteBuffer.allocate(1024 * 1024);
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        long lastVideoPts = -1L;
        long lastAudioPts = -1L;
        long videoSamples = 0L;
        long totalUs = Math.max(1L, endUs - actualStartUs);
        int lastPercent = -1;
        long lastReportAt = 0L;
        while (true) {
            if (cancelRequested.get()) throw new CancelledException();
            int track;
            long timeUs;
            try {
                track = extractor.getSampleTrackIndex();
                if (track < 0) break;
                timeUs = extractor.getSampleTime();
            } catch (RuntimeException e) {
                throw new SaveException("Lecture interrompue pendant la copie.");
            }
            if (timeUs > endUs + END_GRACE_US) break;
            boolean isVideo = track == videoTrack;
            boolean isAudio = useAudio && track == audioTrack;
            if ((isVideo || isAudio) && timeUs <= endUs
                    && timeUs >= actualStartUs) {
                long sampleSize;
                try {
                    sampleSize = extractor.getSampleSize();
                } catch (RuntimeException e) {
                    sampleSize = -1L;
                }
                if (sampleSize > buffer.capacity()) {
                    if (sampleSize > 32L * 1024L * 1024L) {
                        throw new SaveException("Image vidéo trop volumineuse "
                                + "pour une copie sans réencodage.");
                    }
                    buffer = ByteBuffer.allocate((int) sampleSize);
                }
                int read;
                try {
                    read = extractor.readSampleData(buffer, 0);
                } catch (RuntimeException e) {
                    throw new SaveException(
                            "Lecture interrompue pendant la copie.");
                }
                if (read > 0) {
                    long pts = isVideo
                            ? VideoEditLogic.scaleTimestampUs(timeUs,
                                    actualStartUs, saveSpeed)
                            : timeUs - actualStartUs;
                    // Timestamps strictement croissants exigés par le muxer.
                    if (isVideo) {
                        pts = Math.max(pts, lastVideoPts + 1L);
                        lastVideoPts = pts;
                    } else {
                        pts = Math.max(pts, lastAudioPts + 1L);
                        lastAudioPts = pts;
                    }
                    info.offset = 0;
                    info.size = read;
                    info.presentationTimeUs = pts;
                    info.flags = extractor.getSampleFlags()
                            & MediaCodec.BUFFER_FLAG_KEY_FRAME;
                    try {
                        muxer.writeSampleData(isVideo ? muxVideo : muxAudio,
                                buffer, info);
                    } catch (RuntimeException e) {
                        throw new SaveException("Écriture de la copie "
                                + "impossible (format source incompatible "
                                + "avec le MP4 sans réencodage ?).");
                    }
                    if (isVideo) videoSamples++;
                }
            }
            int percent = VideoEditLogic.progressPercent(
                    timeUs - actualStartUs, totalUs);
            long now = System.currentTimeMillis();
            if (percent != lastPercent && now - lastReportAt >= 200L) {
                lastPercent = percent;
                lastReportAt = now;
                reportProgress(percent);
            }
            try {
                if (!extractor.advance()) break;
            } catch (RuntimeException e) {
                throw new SaveException("Lecture interrompue pendant la copie.");
            }
        }
        reportProgress(100);
        return videoSamples;
    }

    /** Recadrage par réencodage vers la même entrée en attente. */
    private void saveCropped(long saveStartMs, long saveEndMs, double saveSpeed,
                             boolean keepAudio, int orientation, float ratio)
            throws CancelledException, SaveException {
        Uri newUri = insertPendingVideo();
        if (newUri == null) {
            throw new SaveException(
                    "Android a refusé la création de la copie dans l'album.");
        }
        boolean published = false;
        ParcelFileDescriptor fd = null;
        try {
            try {
                fd = getContentResolver().openFileDescriptor(newUri, "rw");
            } catch (java.io.FileNotFoundException | RuntimeException e) {
                fd = null;
            }
            if (fd == null) {
                throw new SaveException("Android a refusé l'écriture de la copie.");
            }
            VideoTranscoder.Result result;
            try {
                result = VideoTranscoder.transcode(this, Uri.parse(item.uri),
                        fd.getFileDescriptor(), saveStartMs, saveEndMs,
                        saveSpeed, keepAudio, orientation, ratio,
                        cancelRequested, this::reportProgress);
            } catch (VideoTranscoder.CancelledException e) {
                throw new CancelledException();
            } catch (Exception e) {
                throw new SaveException("Recadrage impossible : "
                        + (e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage()));
            }
            closeQuietly(fd);
            fd = null;
            if (!verifyVideo(newUri)) {
                throw new SaveException("La copie recadrée est illisible : "
                        + "elle a été supprimée.");
            }
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues done = new ContentValues();
                done.put(MediaStore.MediaColumns.IS_PENDING, 0);
                int updated;
                try {
                    updated = getContentResolver().update(newUri, done, null, null);
                } catch (RuntimeException e) {
                    updated = 0;
                }
                if (updated <= 0) {
                    throw new SaveException(
                            "Publication de la copie refusée par Android.");
                }
            }
            published = true;
        } finally {
            closeQuietly(fd);
            if (!published) deleteQuietly(newUri);
        }
    }

    /** Nouvelle entrée vidéo en attente, dans le même album que l'original. */
    private Uri insertPendingVideo() {
        try {
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME,
                    VideoEditLogic.editedVideoName(item.name));
            values.put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4");
            values.put(MediaStore.MediaColumns.DATE_TAKEN, item.dateMillis);
            if (Build.VERSION.SDK_INT >= 29) {
                String path = item.relativePath;
                if (path == null || path.isEmpty()) {
                    path = "Movies/" + MediaOps.safeSegment(item.bucketName)
                            + "/";
                }
                values.put(MediaStore.MediaColumns.RELATIVE_PATH, path);
                values.put(MediaStore.MediaColumns.IS_PENDING, 1);
            }
            return getContentResolver().insert(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Relecture de la copie avant publication : durée lisible exigée. */
    private boolean verifyVideo(Uri uri) {
        MediaMetadataRetriever retriever = null;
        try {
            retriever = new MediaMetadataRetriever();
            retriever.setDataSource(this, uri);
            String value = retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_DURATION);
            return value != null && Long.parseLong(value) > 0;
        } catch (Exception e) {
            return false;
        } finally {
            releaseRetriever(retriever);
        }
    }

    private static void releaseMuxer(MediaMuxer muxer) {
        if (muxer == null) return;
        try {
            muxer.release();
        } catch (Exception ignored) {
        }
    }

    private static void closeQuietly(ParcelFileDescriptor fd) {
        if (fd == null) return;
        try {
            fd.close();
        } catch (Exception ignored) {
        }
    }

    private void deleteQuietly(Uri uri) {
        if (uri == null) return;
        try {
            getContentResolver().delete(uri, null, null);
        } catch (Exception ignored) {
        }
    }

    // ---- Petits éléments d'interface -----------------------------------------------

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private FrameLayout iconButton(int icon, String description,
                                   View.OnClickListener listener) {
        FrameLayout button = new FrameLayout(this);
        button.setContentDescription(description);
        IconView view = new IconView(this, icon, Color.WHITE);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                dp(24), dp(24));
        params.gravity = Gravity.CENTER;
        button.addView(view, params);
        if (listener != null) button.setOnClickListener(listener);
        button.setLayoutParams(new LinearLayout.LayoutParams(dp(42), dp(42)));
        return button;
    }

    private TextView chip(String label, boolean selected,
                          View.OnClickListener listener) {
        TextView chip = text(label, 14, Color.WHITE, selected);
        chip.setGravity(Gravity.CENTER);
        chip.setBackground(rounded(selected ? theme.accent : 0xFF1D1D24, 999));
        chip.setPadding(dp(14), dp(9), dp(14), dp(9));
        chip.setOnClickListener(listener);
        return chip;
    }

    private TextView sectionLabel(String label) {
        return text(label, 15, Color.WHITE, true);
    }

    private TextView note(String label) {
        TextView note = text(label, 12, 0xFF9A9AA6, false);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, dp(8), 0, 0);
        note.setLayoutParams(params);
        return note;
    }

    private View withTopMargin(View view, int marginDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, dp(marginDp), 0, 0);
        view.setLayoutParams(params);
        return view;
    }

    private TextView text(String value, int sizeSp, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sizeSp);
        view.setTextColor(color);
        if (bold) view.setTypeface(Fonts.bold(this));
        return view;
    }

    private GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp));
        return drawable;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
