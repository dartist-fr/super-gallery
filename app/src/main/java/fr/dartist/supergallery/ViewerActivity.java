package fr.dartist.supergallery;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Visionneuse plein écran : balayage entre médias, zoom pincement sur les
 * photos, lecteur vidéo intégré avec reprise de position, favori, partage,
 * détails, copie/déplacement, corbeille/restauration.
 */
public class ViewerActivity extends Activity {

    private static final int REQ_TRASH = 10;
    private static final int REQ_DELETE = 11;

    private Store store;
    private Theme theme;
    private FrameLayout content;
    private TextView titleView;
    private TextView subtitleView;
    private Button favoriteButton;
    private VideoView videoView;
    private SeekBar seekBar;
    private TextView timeView;
    private Button playButton;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean videoPlaying = false;
    private boolean pendingMoveOriginal = false;

    private final Runnable seekUpdater = new Runnable() {
        @Override
        public void run() {
            if (videoView != null && seekBar != null) {
                int pos = videoView.getCurrentPosition();
                int dur = videoView.getDuration();
                if (dur > 0) {
                    seekBar.setMax(dur);
                    seekBar.setProgress(pos);
                    timeView.setText(MediaLogic.formatDuration(pos)
                            + " / " + MediaLogic.formatDuration(dur));
                }
                handler.postDelayed(this, 500);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = new Store(this);
        theme = Theme.from(this, store);
        applyBrightness();
        buildUi();
        showCurrent();
    }

    private void applyBrightness() {
        WindowManager.LayoutParams attrs = getWindow().getAttributes();
        attrs.screenBrightness = store.maxBrightness() ? 1.0f : -1.0f;
        getWindow().setAttributes(attrs);
    }

    private Button barButton(String label) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextColor(Color.WHITE);
        button.setBackgroundColor(Color.TRANSPARENT);
        button.setTextSize(18);
        return button;
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(4), dp(8), dp(4), dp(4));

        Button back = barButton("←");
        back.setOnClickListener(v -> finish());
        topBar.addView(back);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        titleView = new TextView(this);
        titleView.setTextColor(Color.WHITE);
        titleView.setTextSize(15);
        titleView.setSingleLine(true);
        subtitleView = new TextView(this);
        subtitleView.setTextColor(0xFFB0BEC5);
        subtitleView.setTextSize(12);
        subtitleView.setSingleLine(true);
        titles.addView(titleView);
        titles.addView(subtitleView);
        topBar.addView(titles);

        favoriteButton = barButton("☆");
        favoriteButton.setOnClickListener(v -> {
            MediaItem item = current();
            if (item == null) return;
            boolean fav = store.toggleFavorite(item.uri);
            updateFavoriteButton();
            toast(fav ? "Ajouté aux favoris" : "Retiré des favoris");
        });
        topBar.addView(favoriteButton);

        Button share = barButton("Partager");
        share.setTextSize(14);
        share.setOnClickListener(v -> {
            MediaItem item = current();
            if (item != null) MediaOps.share(this, Collections.singletonList(item));
        });
        topBar.addView(share);

        Button menu = barButton("⋮");
        menu.setOnClickListener(v -> showMenu());
        topBar.addView(menu);

        root.addView(topBar);

        // Insets système : la barre du haut ne passe jamais sous l'heure.
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            int top = insets.getSystemWindowInsetTop();
            int bottom = insets.getSystemWindowInsetBottom();
            view.setPadding(0, top, 0, bottom);
            return insets;
        });
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
        }

        content = new FrameLayout(this);
        content.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(content);

        setContentView(root);
    }

    private MediaItem current() {
        if (MediaHolder.items.isEmpty()) return null;
        int index = Math.max(0, Math.min(MediaHolder.index, MediaHolder.items.size() - 1));
        MediaHolder.index = index;
        return MediaHolder.items.get(index);
    }

    private void showCurrent() {
        saveVideoPosition();
        stopVideo();
        content.removeAllViews();
        MediaItem item = current();
        if (item == null) {
            finish();
            return;
        }
        titleView.setText(item.name);
        SimpleDateFormat format = new SimpleDateFormat(store.datePattern(), Locale.FRENCH);
        subtitleView.setText(format.format(new Date(item.dateMillis))
                + "  ·  " + item.bucketName
                + "  ·  " + (MediaHolder.index + 1) + "/" + MediaHolder.items.size());
        updateFavoriteButton();

        if (item.isVideo) {
            showVideo(item);
        } else {
            ZoomImageView image = new ZoomImageView(this);
            image.setBackgroundColor(Color.BLACK);
            image.setSwipeListener(direction -> move(direction));
            content.addView(image, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT));
            // Miniature immédiate, puis pleine taille en arrière-plan.
            ThumbLoader.get(this).load(item.uri, image, 720);
            new Thread(() -> {
                android.graphics.Bitmap full = ThumbLoader.decodeFull(this, item.uri, 2048);
                if (full != null) {
                    runOnUiThread(() -> {
                        if (item == current()) image.setBitmap(full);
                    });
                }
            }).start();
        }
    }

    private void showVideo(MediaItem item) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);

        videoView = new VideoView(this);
        videoView.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        videoView.setVideoURI(Uri.parse(item.uri));
        layout.addView(videoView);

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        controls.setPadding(dp(8), dp(4), dp(8), dp(12));

        playButton = barButton("▶");
        playButton.setOnClickListener(v -> togglePlay());
        controls.addView(playButton);

        seekBar = new SeekBar(this);
        seekBar.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser && videoView != null) videoView.seekTo(progress);
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
            }
        });
        controls.addView(seekBar);

        timeView = new TextView(this);
        timeView.setTextColor(Color.WHITE);
        timeView.setTextSize(12);
        controls.addView(timeView);

        layout.addView(controls);
        content.addView(layout, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        // Balayage pour changer de média : boutons précédent/suivant aussi,
        // car la surface vidéo capte les gestes.
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setGravity(Gravity.CENTER);
        Button prev = barButton("◀ Précédent");
        prev.setTextSize(13);
        prev.setOnClickListener(v -> move(-1));
        Button next = barButton("Suivant ▶");
        next.setTextSize(13);
        next.setOnClickListener(v -> move(1));
        nav.addView(prev);
        nav.addView(next);
        FrameLayout.LayoutParams navParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT);
        navParams.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        content.addView(nav, navParams);

        final long resume = store.resumeVideo() ? store.videoPosition(item.uri) : 0;
        videoView.setOnPreparedListener(mp -> {
            if (resume > 0 && resume < mp.getDuration() - 2000) {
                videoView.seekTo((int) resume);
                toast("Reprise à " + MediaLogic.formatDuration(resume));
            }
            if (store.autoplayVideo()) {
                videoView.start();
                videoPlaying = true;
                playButton.setText("⏸");
            } else {
                videoPlaying = false;
                playButton.setText("▶");
            }
            handler.removeCallbacks(seekUpdater);
            handler.post(seekUpdater);
        });
        videoView.setOnCompletionListener(mp -> {
            store.setVideoPosition(item.uri, 0);
            if (store.repeatVideo()) {
                videoView.seekTo(0);
                videoView.start();
                videoPlaying = true;
                playButton.setText("⏸");
            } else {
                videoPlaying = false;
                playButton.setText("▶");
            }
        });
        videoView.setOnErrorListener((mp, what, extra) -> {
            toast("Impossible de lire cette vidéo");
            return true;
        });
    }

    private void togglePlay() {
        if (videoView == null) return;
        if (videoPlaying) {
            videoView.pause();
            videoPlaying = false;
            playButton.setText("▶");
            saveVideoPosition();
        } else {
            if (store.autoplayVideo()) {
                videoView.start();
                videoPlaying = true;
                playButton.setText("⏸");
            } else {
                videoPlaying = false;
                playButton.setText("▶");
            }
        }
    }

    private void saveVideoPosition() {
        MediaItem item = current();
        if (item != null && item.isVideo && videoView != null) {
            int pos = videoView.getCurrentPosition();
            int dur = videoView.getDuration();
            if (dur > 0 && pos > 0 && pos < dur - 2000) {
                store.setVideoPosition(item.uri, pos);
            } else if (dur > 0) {
                store.setVideoPosition(item.uri, 0);
            }
        }
    }

    private void stopVideo() {
        handler.removeCallbacks(seekUpdater);
        if (videoView != null) {
            videoView.stopPlayback();
            videoView = null;
        }
        videoPlaying = false;
    }

    private void move(int direction) {
        int next = MediaHolder.index + direction;
        if (next < 0 || next >= MediaHolder.items.size()) {
            toast(direction > 0 ? "Dernier média" : "Premier média");
            return;
        }
        MediaHolder.index = next;
        showCurrent();
    }

    private void updateFavoriteButton() {
        MediaItem item = current();
        boolean fav = item != null && store.isFavorite(item.uri);
        favoriteButton.setText(fav ? "★" : "☆");
        favoriteButton.setTextColor(fav ? theme.accent : Color.WHITE);
    }

    private void showMenu() {
        MediaItem item = current();
        if (item == null) return;
        List<String> options = new ArrayList<>();
        options.add("Détails");
        if (!MediaHolder.trashed) {
            options.add("Copier vers un album…");
            options.add("Déplacer vers un album…");
        }
        options.add(store.maxBrightness()
                ? "Luminosité normale" : "Luminosité maximale");
        if (MediaHolder.trashed) {
            options.add("Restaurer");
            options.add("Supprimer définitivement");
        } else {
            options.add(Build.VERSION.SDK_INT >= 30
                    ? "Mettre à la corbeille" : "Supprimer");
        }
        new AlertDialog.Builder(this)
                .setTitle(item.name)
                .setItems(options.toArray(new String[0]), (dialog, which) -> {
                    String choice = options.get(which);
                    switch (choice) {
                        case "Détails":
                            showDetails(item);
                            break;
                        case "Copier vers un album…":
                            chooseAlbum(item, false);
                            break;
                        case "Déplacer vers un album…":
                            chooseAlbum(item, true);
                            break;
                        case "Luminosité maximale":
                        case "Luminosité normale":
                            store.setMaxBrightness(!store.maxBrightness());
                            applyBrightness();
                            break;
                        case "Restaurer":
                            if (!MediaOps.requestTrash(this,
                                    Collections.singletonList(item), false, REQ_TRASH)) {
                                toast("Restauration non disponible sur cette version d'Android");
                            }
                            break;
                        case "Supprimer définitivement":
                            confirmPermanentDelete(item);
                            break;
                        case "Mettre à la corbeille":
                            if (!MediaOps.requestTrash(this,
                                    Collections.singletonList(item), true, REQ_TRASH)) {
                                toast("Corbeille non disponible sur cette version d'Android");
                            }
                            break;
                        case "Supprimer":
                            confirmDirectDelete(item);
                            break;
                        default:
                            break;
                    }
                })
                .show();
    }

    private void showDetails(MediaItem item) {
        SimpleDateFormat format = new SimpleDateFormat(
                store.datePattern() + " HH:mm", Locale.FRENCH);
        StringBuilder sb = new StringBuilder();
        sb.append("Nom : ").append(item.name).append('\n');
        sb.append("Album : ").append(item.bucketName).append('\n');
        sb.append("Date : ").append(format.format(new Date(item.dateMillis))).append('\n');
        sb.append("Taille : ").append(MediaLogic.formatSize(item.sizeBytes)).append('\n');
        if (item.width > 0 && item.height > 0) {
            sb.append("Dimensions : ").append(item.width)
                    .append(" × ").append(item.height).append('\n');
        }
        if (item.isVideo) {
            sb.append("Durée : ").append(MediaLogic.formatDuration(item.durationMs)).append('\n');
        }
        sb.append("Type : ").append(item.mimeType);
        new AlertDialog.Builder(this)
                .setTitle("Détails")
                .setMessage(sb.toString())
                .setPositiveButton("Fermer", null)
                .show();
    }

    private void chooseAlbum(MediaItem item, boolean move) {
        new Thread(() -> {
            List<MediaItem> all = MediaStoreHelper.queryAll(this, false);
            List<MediaStoreHelper.Album> albums = MediaStoreHelper.albumsOf(all);
            runOnUiThread(() -> {
                if (albums.isEmpty()) {
                    toast("Aucun album de destination");
                    return;
                }
                String[] names = new String[albums.size()];
                for (int i = 0; i < albums.size(); i++) names[i] = albums.get(i).name;
                new AlertDialog.Builder(this)
                        .setTitle(move ? "Déplacer vers…" : "Copier vers…")
                        .setItems(names, (dialog, which) -> {
                            MediaStoreHelper.Album target = albums.get(which);
                            if (move && target.bucketId.equals(item.bucketId)) {
                                toast("Déjà dans cet album");
                                return;
                            }
                            toast("Copie en cours…");
                            MediaOps.copyToAlbum(this, Collections.singletonList(item), target,
                                    (copied, error) -> {
                                        if (copied == 0) {
                                            toast("Échec de la copie"
                                                    + (error != null ? " : " + error : ""));
                                            return;
                                        }
                                        if (!move) {
                                            toast("Copié dans " + target.name);
                                            return;
                                        }
                                        pendingMoveOriginal = true;
                                        boolean requested = MediaOps.requestTrash(this,
                                                Collections.singletonList(item), true, REQ_TRASH);
                                        if (!requested) {
                                            int deleted = MediaOps.deleteDirect(this,
                                                    Collections.singletonList(item));
                                            pendingMoveOriginal = false;
                                            toast(deleted > 0
                                                    ? "Déplacé dans " + target.name
                                                    : "Copié, mais l'original n'a pas pu être retiré");
                                            if (deleted > 0) removeCurrentAndContinue();
                                        }
                                    });
                        })
                        .show();
            });
        }).start();
    }

    private void confirmPermanentDelete(MediaItem item) {
        new AlertDialog.Builder(this)
                .setTitle("Supprimer définitivement ?")
                .setMessage("« " + item.name + " » sera effacé pour de bon.")
                .setNegativeButton("Annuler", null)
                .setPositiveButton("Supprimer", (dialog, which) -> {
                    if (!MediaOps.requestDelete(this,
                            Collections.singletonList(item), REQ_DELETE)) {
                        int deleted = MediaOps.deleteDirect(this,
                                Collections.singletonList(item));
                        toast(deleted > 0 ? "Supprimé" : "Suppression impossible");
                        if (deleted > 0) removeCurrentAndContinue();
                    }
                })
                .show();
    }

    private void confirmDirectDelete(MediaItem item) {
        new AlertDialog.Builder(this)
                .setTitle("Supprimer ?")
                .setMessage("« " + item.name + " » sera supprimé. "
                        + "Cette version d'Android n'a pas de corbeille MediaStore.")
                .setNegativeButton("Annuler", null)
                .setPositiveButton("Supprimer", (dialog, which) -> {
                    int deleted = MediaOps.deleteDirect(this,
                            Collections.singletonList(item));
                    toast(deleted > 0 ? "Supprimé"
                            : "Suppression impossible (média protégé par une autre application)");
                    if (deleted > 0) removeCurrentAndContinue();
                })
                .show();
    }

    private void removeCurrentAndContinue() {
        if (!MediaHolder.items.isEmpty()) {
            MediaHolder.items.remove(MediaHolder.index);
            if (MediaHolder.index >= MediaHolder.items.size()) {
                MediaHolder.index = Math.max(0, MediaHolder.items.size() - 1);
            }
        }
        if (MediaHolder.items.isEmpty()) finish();
        else showCurrent();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, android.content.Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_TRASH || requestCode == REQ_DELETE) {
            if (resultCode == RESULT_OK) {
                toast(pendingMoveOriginal ? "Déplacé" : "Fait");
                pendingMoveOriginal = false;
                removeCurrentAndContinue();
            } else {
                pendingMoveOriginal = false;
                toast("Opération annulée");
            }
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveVideoPosition();
        if (videoView != null && videoPlaying) {
            videoView.pause();
            videoPlaying = false;
            if (playButton != null) playButton.setText("▶");
        }
    }

    @Override
    protected void onDestroy() {
        stopVideo();
        super.onDestroy();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }
}
