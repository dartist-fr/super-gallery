package fr.dartist.supergallery;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.ExifInterface;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.VideoView;

import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Visionneuse comme les captures : en-tête date, ⓘ infos en feuille
 * montante, plein écran immersif, menu ⋮ (Google Lens, Pivoter,
 * Renommer, Fond d'écran ou contact, Ouvrir avec), bande de miniatures,
 * barre d'actions en pilule (cœur, crayon éditeur, œil coffre, partage,
 * corbeille). Taper la photo masque/affiche toute l'interface.
 * Balayage suivi au doigt (0.4.1) : la photo suit le doigt, la voisine
 * entre en glissant à côté (espace noir entre les deux), accrochage
 * doux ou retour élastique selon distance/vélocité (PagerLogic).
 * Seules la courante et la voisine existent comme vues ; les voisines
 * ±1 sont préchargées échantillonnées écran, jamais redécodées pendant
 * le geste. Glisser vers le bas (0.4.6) : la photo ou la vidéo suit
 * le doigt, le fond noir s'éclaircit sur la galerie derrière (fenêtre
 * translucide), relâcher au-delà du seuil ou lancer vers le bas ferme
 * vers la galerie à la position conservée, sinon retour élastique.
 */
public class ViewerActivity extends Activity {

    private static final int REQ_TRASH = 10;
    private static final int REQ_DELETE = 11;
    private static final int REQ_VAULT_TRASH = 12;

    private Store store;
    private boolean resumedOnce = false;
    private boolean openingEditor = false;
    private Theme theme;
    private VaultStore vault;
    private FrameLayout root;
    private FrameLayout content;
    private LinearLayout header;
    private TextView titleView;
    private TextView subtitleView;
    private HorizontalScrollView filmstripScroll;
    private LinearLayout filmstrip;
    private int filmstripStart = 0;
    private int filmstripEnd = 0;
    private int filmstripSelected = -1;
    private int filmstripCenteredIndex = -1;
    private boolean returningFromEditor = false;
    private LinearLayout actionBar;
    private IconView heartIcon;
    private View scrim;
    private LinearLayout menuCard;
    private LinearLayout infoSheet;
    private VideoView videoView;
    private FrameLayout videoLayout;
    private ImageView videoPoster;
    private SeekBar seekBar;
    private TextView timeView;
    private IconView playIcon;
    // Lecteur vidéo 0.7.12 : vitesse et muet, appliqués au
    // MediaPlayer préparé, mémorisés dans Store.
    private MediaPlayer videoPlayer = null;
    private TextView speedView = null;
    private IconView muteIcon = null;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean videoPlaying = false;
    private boolean pendingMoveOriginal = false;
    // Média visé par l'opération système en cours (corbeille/déplacement) :
    // le callback retire CELUI-CI, pas le média affiché entre-temps.
    private String pendingTrashUri = null;
    // Média du lecteur vidéo : la position se sauvegarde sous SON uri,
    // même si l'index a déjà basculé vers la voisine.
    private MediaItem videoItem = null;
    private boolean uiVisible = true;
    private boolean immersive = false;
    // Pager suivi au doigt (0.4.1).
    private Page currentPage;
    private Page neighborPage;
    private int neighborDirection = 0;
    private float pageOffset = 0f;
    private boolean pageDragging = false;
    private boolean pageAnimating = false;
    private ValueAnimator pageAnimator;
    private boolean wasVideoPlayingBeforeDrag = false;
    private float videoDownX;
    private float videoDownY;
    private float videoPageDx;
    private boolean videoPageDragging = false;
    private float videoDismissDy;
    private boolean videoDismissDragging = false;
    // Glisser vers le bas pour fermer (0.4.6).
    private float dismissOffset = 0f;
    private boolean dismissDragging = false;
    private boolean dismissAnimating = false;
    private ValueAnimator dismissAnimator;
    private boolean wasVideoPlayingBeforeDismiss = false;
    private boolean dismissFinishing = false;
    private boolean transitionClosing = false;
    private boolean transitionAllowFinish = false;
    // Transition miniature fluide (0.7.8) : overlay plein écran dessiné
    // en une passe, aucun relayout par image, chrome et photo masqués
    // pendant l'animation (plus de double image ni d'en-tête superposé).
    private boolean openTransitionPending = false;
    private boolean transitionRunning = false;
    private View transitionBackdrop;
    private TransitionOverlayView transitionOverlay;
    private ValueAnimator transitionAnimator;
    private boolean filmstripBuilt = false;
    private long videoDownAt;
    private VelocityTracker videoVelocityTracker;

    private static final class Page {
        int index; // réaligné si un média avant lui est retiré
        final MediaItem item;
        final boolean videoPreview;
        View root;
        ZoomImageView image;

        Page(int index, MediaItem item, boolean videoPreview) {
            this.index = index;
            this.item = item;
            this.videoPreview = videoPreview;
        }
    }

    private final ZoomImageView.PageDragListener pageDragListener =
            new ZoomImageView.PageDragListener() {
                @Override public void onPageDrag(float dx) {
                    handlePageDrag(dx);
                }

                @Override public void onPageRelease(float velocityX) {
                    handlePageRelease(velocityX);
                }

                @Override public void onPageCancel() {
                    handlePageCancel();
                }

                @Override public void onDismissDrag(float dy) {
                    handleDismissDrag(dy);
                }

                @Override public void onDismissRelease(float velocityY) {
                    handleDismissRelease(velocityY);
                }

                @Override public void onDismissCancel() {
                    handleDismissCancel();
                }
            };

    private MediaItem pendingVaultCopy = null;
    private MediaItem pendingVaultOriginal = null;
    private int topInset = 0;
    private int bottomInset = 0;

    private final Runnable seekUpdater = new Runnable() {
        @Override
        public void run() {
            if (videoView != null && seekBar != null) {
                try {
                    int pos = videoView.getCurrentPosition();
                    int dur = videoView.getDuration();
                    if (dur > 0) {
                        seekBar.setMax(dur);
                        seekBar.setProgress(PerfLogic.clampSeek(pos, dur));
                        if (timeView != null) {
                            timeView.setText(MediaLogic.formatDuration(pos)
                                    + " / " + MediaLogic.formatDuration(dur));
                        }
                    }
                } catch (Exception ignored) {
                    // Lecteur en cours de libération : ne pas boucler.
                    return;
                }
                handler.postDelayed(this, 500);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        CrashLog.install(this);
        store = new Store(this);
        theme = Theme.from(this, store);
        vault = new VaultStore(this);
        if (store.hideInRecents()) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        }
        applyBrightness();
        CrashLog.setScreen("visionneuse (ouverture)");
        ThumbLoader.get(this).trimForViewer();
        // Décidé avant le premier dessin : si la photo grandit depuis
        // sa cellule, l'écran démarre déjà dans l'état de transition
        // (galerie visible, miniature en place), sans la photo pleine
        // ni l'interface affichées une image puis recouvertes.
        MediaItem opening = current();
        openTransitionPending = opening != null && animationsEnabled()
                && MediaHolder.sourceRect != null
                && opening.uri.equals(MediaHolder.sourceUri);
        buildUi();
        showCurrent();
        if (openTransitionPending) {
            playOpenTransition();
        } else {
            scheduleFilmstripAndPreload(120);
        }
    }

    private void applyBrightness() {
        WindowManager.LayoutParams attrs = getWindow().getAttributes();
        attrs.screenBrightness = store.maxBrightness() ? 1.0f : -1.0f;
        getWindow().setAttributes(attrs);
    }

    // ---- Interface -----------------------------------------------------------

    private void buildUi() {
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            topInset = insets.getSystemWindowInsetTop();
            bottomInset = insets.getSystemWindowInsetBottom();
            layoutChrome();
            return insets;
        });
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
        }

        content = new FrameLayout(this);
        root.addView(content, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        // Fond noir de transition, entre la photo et l'interface :
        // il fond depuis/vers la galerie translucide derrière, sans
        // flash blanc ni fond gris (0.7.8).
        transitionBackdrop = new View(this);
        transitionBackdrop.setBackgroundColor(Color.BLACK);
        transitionBackdrop.setAlpha(openTransitionPending ? 0f : 1f);
        transitionBackdrop.setVisibility(
                openTransitionPending ? View.VISIBLE : View.GONE);
        root.addView(transitionBackdrop, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        // En-tête : ‹ date / jour · heure, ⓘ, plein écran, ⋮.
        header = row();
        header.setPadding(dp(6), dp(6), dp(6), dp(6));
        header.addView(iconButton(IconView.BACK, Color.WHITE, "Retour",
                v -> finish()));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setLayoutParams(weight(1f));
        titleView = text("", 20, Color.WHITE, true);
        subtitleView = text("", 13, 0xFFB9B9C4, false);
        titles.addView(titleView);
        titles.addView(subtitleView);
        header.addView(titles);
        header.addView(iconButton(IconView.INFO, Color.WHITE, "Informations",
                v -> showInfoSheet()));
        header.addView(iconButton(IconView.FULLSCREEN, Color.WHITE, "Plein écran",
                v -> toggleImmersive()));
        header.addView(iconButton(IconView.MORE, Color.WHITE, "Plus d'options",
                v -> showMenu()));
        root.addView(header);

        // Bande de miniatures.
        filmstripScroll = new HorizontalScrollView(this);
        filmstripScroll.setHorizontalScrollBarEnabled(false);
        filmstrip = row();
        filmstrip.setPadding(dp(10), dp(4), dp(10), dp(4));
        filmstripScroll.addView(filmstrip);
        root.addView(filmstripScroll);

        // Barre d'actions en pilule.
        actionBar = row();
        actionBar.setBackground(rounded(0xE61C1C22, 30));
        actionBar.setPadding(dp(14), dp(6), dp(14), dp(6));
        actionBar.setGravity(Gravity.CENTER);
        FrameLayout heartBox = new FrameLayout(this);
        heartIcon = new IconView(this, IconView.HEART, Color.WHITE);
        FrameLayout.LayoutParams heartParams =
                new FrameLayout.LayoutParams(dp(27), dp(27));
        heartParams.gravity = Gravity.CENTER;
        heartBox.addView(heartIcon, heartParams);
        heartBox.setContentDescription("Favori");
        heartBox.setLayoutParams(new LinearLayout.LayoutParams(dp(52), dp(48)));
        heartBox.setOnClickListener(v -> toggleFavorite(heartBox));
        actionBar.addView(heartBox);
        actionBar.addView(actionIcon(IconView.PENCIL, "Modifier", v -> openEditor()));
        actionBar.addView(actionIcon(IconView.EYE_OFF, "Coffre", v -> vaultAction()));
        actionBar.addView(actionIcon(IconView.SHARE, "Partager", v -> {
            MediaItem item = current();
            if (item != null) {
            if (vault.isVaultItem(item)) {
                toast("Partage désactivé dans le coffre : restaurez d'abord");
            } else {
                MediaOps.share(this, Collections.singletonList(item));
            }
        }
        }));
        actionBar.addView(actionIcon(IconView.TRASH, "Corbeille", v -> trashAction()));
        root.addView(actionBar);

        // Voile pour menu / infos (tap dehors = fermer).
        scrim = new View(this);
        scrim.setBackgroundColor(0x66000000);
        scrim.setVisibility(View.GONE);
        scrim.setOnClickListener(v -> closeOverlays());
        root.addView(scrim, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        layoutChrome();
        if (openTransitionPending) {
            content.setAlpha(0f);
            header.setAlpha(0f);
            filmstripScroll.setAlpha(0f);
            actionBar.setAlpha(0f);
        }
        setContentView(root);
    }

    /** Bande de miniatures + voisins après la transition (0.7.8). */
    private void scheduleFilmstripAndPreload(long delayMs) {
        handler.postDelayed(() -> {
            if (isFinishing() || isDestroyed()) return;
            if (!filmstripBuilt) buildFilmstrip();
            MediaItem item = current();
            if (item != null && !item.isVideo) {
                preloadNeighbors(displayWidth(), displayHeight());
            }
        }, delayMs);
    }

    /** Interface qui entre en fondu une fois la photo en place. */
    private void revealChrome() {
        if (!uiVisible || immersive) {
            content.setAlpha(1f);
            return;
        }
        header.setTranslationY(-dp(10));
        filmstripScroll.setTranslationY(dp(10));
        actionBar.setTranslationY(dp(10));
        View[] chrome = {header, filmstripScroll, actionBar};
        for (View view : chrome) {
            view.setVisibility(View.VISIBLE);
            view.animate().alpha(1f).translationY(0f)
                    .setDuration(220)
                    .setInterpolator(new DecelerateInterpolator(1.5f))
                    .start();
        }
    }

    private void layoutChrome() {
        if (header == null) return;
        FrameLayout.LayoutParams headerParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT);
        headerParams.gravity = Gravity.TOP;
        headerParams.setMargins(0, immersive ? 0 : topInset, 0, 0);
        header.setLayoutParams(headerParams);

        FrameLayout.LayoutParams actionParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT);
        actionParams.gravity = Gravity.BOTTOM;
        actionParams.setMargins(dp(18), 0, dp(18),
                dp(14) + (immersive ? 0 : bottomInset));
        actionBar.setLayoutParams(actionParams);

        FrameLayout.LayoutParams stripParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, dp(66));
        stripParams.gravity = Gravity.BOTTOM;
        stripParams.setMargins(0, 0, 0,
                dp(78) + (immersive ? 0 : bottomInset));
        filmstripScroll.setLayoutParams(stripParams);
    }

    private FrameLayout iconButton(int icon, int color, String description,
                                   View.OnClickListener listener) {
        FrameLayout box = new FrameLayout(this);
        IconView iconView = new IconView(this, icon, color);
        FrameLayout.LayoutParams params =
                new FrameLayout.LayoutParams(dp(26), dp(26));
        params.gravity = Gravity.CENTER;
        box.addView(iconView, params);
        box.setContentDescription(description);
        box.setOnClickListener(listener);
        box.setLayoutParams(new LinearLayout.LayoutParams(dp(46), dp(46)));
        return box;
    }

    private FrameLayout actionIcon(int icon, String description,
                                   View.OnClickListener listener) {
        FrameLayout box = new FrameLayout(this);
        IconView iconView = new IconView(this, icon, Color.WHITE);
        FrameLayout.LayoutParams params =
                new FrameLayout.LayoutParams(dp(25), dp(25));
        params.gravity = Gravity.CENTER;
        box.addView(iconView, params);
        box.setContentDescription(description);
        box.setLayoutParams(weight(1f));
        box.getLayoutParams().height = dp(48);
        box.setOnClickListener(listener);
        return box;
    }

    private void setUiVisible(boolean visible) {
        uiVisible = visible;
        View[] chrome = {header, filmstripScroll, actionBar};
        for (View view : chrome) view.animate().cancel();
        if (!animationsEnabled()) {
            int visibility = visible ? View.VISIBLE : View.GONE;
            for (View view : chrome) {
                view.setAlpha(1f);
                view.setTranslationY(0f);
                view.setVisibility(visibility);
            }
            return;
        }
        if (visible) {
            for (View view : chrome) {
                view.setVisibility(View.VISIBLE);
                view.setAlpha(0f);
            }
            header.setTranslationY(-dp(12));
            filmstripScroll.setTranslationY(dp(12));
            actionBar.setTranslationY(dp(12));
            for (View view : chrome) {
                view.animate().alpha(1f).translationY(0f)
                        .setDuration(200)
                        .setInterpolator(new DecelerateInterpolator(1.5f))
                        .start();
            }
        } else {
            header.animate().alpha(0f).translationY(-dp(12)).setDuration(180).start();
            filmstripScroll.animate().alpha(0f).translationY(dp(12))
                    .setDuration(180).start();
            actionBar.animate().alpha(0f).translationY(dp(12))
                    .setDuration(180)
                    .withEndAction(() -> {
                        if (uiVisible) return;
                        for (View view : chrome) {
                            view.setVisibility(View.GONE);
                            view.setAlpha(1f);
                            view.setTranslationY(0f);
                        }
                    }).start();
        }
    }

    private void toggleImmersive() {
        immersive = !immersive;
        View decor = getWindow().getDecorView();
        if (immersive) {
            decor.setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                            | View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
            setUiVisible(false);
        } else {
            decor.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
            setUiVisible(true);
        }
        layoutChrome();
    }

    // ---- Média courant -----------------------------------------------------------

    private MediaItem current() {
        int index = PerfLogic.clampIndex(MediaHolder.index,
                MediaHolder.items.size());
        if (index < 0) return null;
        MediaHolder.index = index;
        return MediaHolder.items.get(index);
    }

    private void showCurrent() {
        // Toute reconstruction repart propre : pas d'animation orpheline,
        // pas de voisine fantôme, contenu recentré.
        if (pageAnimator != null) {
            pageAnimator.removeAllListeners();
            pageAnimator.removeAllUpdateListeners();
            pageAnimator.cancel();
            pageAnimator = null;
        }
        pageAnimating = false;
        pageDragging = false;
        if (dismissAnimator != null) {
            dismissAnimator.removeAllListeners();
            dismissAnimator.removeAllUpdateListeners();
            dismissAnimator.cancel();
            dismissAnimator = null;
        }
        dismissAnimating = false;
        dismissDragging = false;
        dismissOffset = 0f;
        wasVideoPlayingBeforeDismiss = false;
        resetDismissVisuals();
        neighborPage = null;
        neighborDirection = 0;
        pageOffset = 0f;
        wasVideoPlayingBeforeDrag = false;
        if (content != null) {
            content.animate().cancel();
            content.setAlpha(1f);
            content.setTranslationX(0f);
        }
        saveVideoPosition();
        stopVideo();
        // Même média reconstruit (retour éditeur, rotation…) :
        // conserver zoom et déplacement.
        float[] savedZoom = null;
        String savedZoomUri = null;
        if (currentPage != null && currentPage.image != null) {
            savedZoom = currentPage.image.zoomState();
            savedZoomUri = currentPage.item.uri;
        }
        content.removeAllViews();
        MediaItem item = current();
        if (item == null) {
            // Jamais de fermeture silencieuse (0.6.3) : journal +
            // encadré, puis retour à la galerie/coffre.
            currentPage = null;
            CrashLog.record(this, "visionneuse", "élément introuvable",
                    "index " + MediaHolder.index + " / "
                            + MediaHolder.items.size());
            toast("Impossible d'ouvrir ce média");
            finish();
            return;
        }
        CrashLog.setContext("visionneuse", item);
        updateChrome(item);
        currentPage = createPage(MediaHolder.index, false);
        if (savedZoom != null && currentPage.image != null
                && item.uri.equals(savedZoomUri)) {
            currentPage.image.restoreZoom(savedZoom);
        }
        content.addView(currentPage.root, matchParent());
        if (!item.isVideo && !openTransitionPending
                && !transitionRunning) {
            preloadNeighbors(displayWidth(), displayHeight());
        }
    }

    private FrameLayout.LayoutParams matchParent() {
        return new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT);
    }

    private int displayWidth() {
        return getResources().getDisplayMetrics().widthPixels;
    }

    private int displayHeight() {
        return getResources().getDisplayMetrics().heightPixels;
    }

    private int pageWidth() {
        int width = content != null ? content.getWidth() : 0;
        return width > 0 ? width : displayWidth();
    }

    /** En-tête, cœur et bande de miniatures pour le média affiché. */
    private void updateChrome(MediaItem item) {
        titleView.setText(new SimpleDateFormat(store.datePattern(), Locale.FRENCH)
                .format(new Date(item.dateMillis)));
        String timePattern = DateFormat.is24HourFormat(this) ? "HH:mm" : "h:mm a";
        subtitleView.setText(new SimpleDateFormat("EEEE", Locale.FRENCH)
                .format(new Date(item.dateMillis))
                + " · " + new SimpleDateFormat(timePattern, Locale.FRENCH)
                .format(new Date(item.dateMillis)));
        updateHeart(false);
        updateFilmstripSelection();
    }

    /**
     * Crée la vue d'une page. En aperçu (voisine pendant le balayage),
     * une vidéo est un poster net + bouton lecture : aucun VideoView
     * n'est créé ni démarré tant que la page n'est pas accrochée.
     */
    private Page createPage(int index, boolean preview) {
        int safe = PerfLogic.clampIndex(index, MediaHolder.items.size());
        if (safe < 0) safe = 0;
        index = safe;
        MediaItem item = MediaHolder.items.get(index);
        CrashLog.setContext(preview ? "visionneuse (voisine)" : "visionneuse",
                item);
        Page page = new Page(index, item, preview && item.isVideo);
        if (item.isVideo && preview) {
            FrameLayout layout = new FrameLayout(this);
            layout.setBackgroundColor(Color.BLACK);
            ImageView poster = new ImageView(this);
            poster.setScaleType(ImageView.ScaleType.FIT_CENTER);
            layout.addView(poster, matchParent());
            ThumbLoader.get(this).loadSharpNeighbor(item, poster,
                    displayWidth(), displayHeight());
            FrameLayout playBox = new FrameLayout(this);
            playBox.setBackground(rounded(0xAA1C1C22, 36));
            IconView play = new IconView(this, IconView.PLAY, Color.WHITE);
            play.setFilled(true);
            FrameLayout.LayoutParams playParams =
                    new FrameLayout.LayoutParams(dp(34), dp(34));
            playParams.gravity = Gravity.CENTER;
            playBox.addView(play, playParams);
            FrameLayout.LayoutParams boxParams =
                    new FrameLayout.LayoutParams(dp(72), dp(72));
            boxParams.gravity = Gravity.CENTER;
            layout.addView(playBox, boxParams);
            page.root = layout;
        } else if (item.isVideo) {
            page.root = buildVideoLayout(item);
        } else {
            ZoomImageView image = new ZoomImageView(this);
            image.setBackgroundColor(Color.BLACK);
            image.setPageDragListener(pageDragListener);
            image.setTapListener(() -> setUiVisible(!uiVisible));
            // Appui long = sticker (0.6.0). Posé sur TOUTES les pages
            // photo, voisines comprises (0.6.6) : une voisine promue
            // page courante par le pager gardait sinon aucun écouteur
            // et l'appui long ne relançait plus le détourage après un
            // premier sticker. openSticker vérifie la page courante.
            image.setLongPressListener(() -> openSticker(item));
            page.image = image;
            page.root = image;
            // Voisine plafonnée (~4 Mo), courante nette (~12 Mo) :
            // jamais deux pleins écrans + poster cumulés (0.4.2).
            if (preview) {
                ThumbLoader.get(this).loadSharpNeighbor(item, image,
                        displayWidth(), displayHeight());
            } else {
                ThumbLoader.get(this).loadSharp(item, image,
                        displayWidth(), displayHeight());
            }
        }
        return page;
    }

    /**
     * Appui long sur la photo : détourage du sujet en sticker (0.6.0).
     * Coffre : refusé proprement, un sticker enregistré ou partagé
     * sortirait du coffre en clair.
     */
    private void openSticker(MediaItem item) {
        if (item == null) return;
        boolean isCurrent = currentPage != null
                && currentPage.item == item
                || item == current();
        if (!StickerLogic.canOpenSticker(isCurrent, item.isVideo,
                vault.isVaultItem(item), MediaHolder.trashed)) {
            if (isCurrent && !item.isVideo && vault.isVaultItem(item)) {
                toast("Sticker désactivé dans le coffre : restaurez d'abord");
            } else if (isCurrent && !item.isVideo && MediaHolder.trashed) {
                toast("Restaurez d'abord cette photo pour en faire un sticker");
            }
            return;
        }
        Intent intent = new Intent(this, StickerActivity.class);
        intent.putExtra(StickerActivity.EXTRA_URI, item.uri);
        startActivity(intent);
        if (animationsEnabled()) {
            overridePendingTransition(android.R.anim.fade_in,
                    android.R.anim.fade_out);
        }
    }

    // ---- Pager suivi au doigt (0.4.1) ------------------------------------

    private boolean animationsEnabled() {
        try {
            return Settings.Global.getFloat(getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f;
        } catch (Exception e) {
            return true;
        }
    }

    /**
     * Fige la vidéo sur son poster pendant le balayage : la surface
     * vidéo ne glisse pas proprement et deviendrait noire à l'arrêt,
     * le poster net glisse comme une photo.
     */
    private void freezeVideoPoster() {
        if (videoLayout == null || videoPoster == null
                || current() == null || !current().isVideo) return;
        if (videoPoster.getParent() == null) {
            videoPoster.setAlpha(1f);
            // Au-dessus du lecteur, sous les contrôles (dernier enfant).
            videoLayout.addView(videoPoster, 1, matchParent());
            ThumbLoader.get(this).loadSharpNeighbor(current(), videoPoster,
                    displayWidth(), displayHeight());
        }
    }

    private void unfreezeVideoPoster() {
        if (videoPoster == null || videoPoster.getParent() == null) return;
        // Captures locales : l'animation ne doit pas retirer le poster
        // d'une autre vidéo affichée entre-temps.
        final FrameLayout layout = videoLayout;
        final ImageView poster = videoPoster;
        if (animationsEnabled()) {
            poster.animate().alpha(0f).setDuration(160)
                    .withEndAction(() -> {
                        if (layout != null) layout.removeView(poster);
                    }).start();
        } else if (layout != null) {
            layout.removeView(poster);
        }
    }

    private void handlePageDrag(float dx) {
        if (pageAnimating || currentPage == null) return;
        if (!pageDragging) {
            pageDragging = true;
            wasVideoPlayingBeforeDrag = videoPlaying;
            freezeVideoPoster();
            if (videoPlaying && videoView != null) {
                saveVideoPosition();
                safePause();
                updatePlayIcon();
            }
        }
        int direction = PagerLogic.directionForOffset(dx);
        if (direction != 0 && direction != neighborDirection) {
            removeNeighborPage();
            neighborDirection = direction;
            int neighborIndex = MediaHolder.index + direction;
            if (PagerLogic.hasNeighbor(MediaHolder.index,
                    MediaHolder.items.size(), direction)) {
                neighborPage = createPage(neighborIndex, true);
                content.addView(neighborPage.root, matchParent());
            }
        }
        pageOffset = PagerLogic.resistedOffset(dx, pageWidth(),
                neighborPage != null);
        applyPageOffset();
    }

    private void applyPageOffset() {
        if (currentPage != null) {
            currentPage.root.setTranslationX(pageOffset);
        }
        if (neighborPage != null) {
            neighborPage.root.setTranslationX(PagerLogic.neighborOffset(
                    pageOffset, pageWidth(), dp(16), neighborDirection));
        }
    }

    private void removeNeighborPage() {
        if (neighborPage != null && content != null) {
            content.removeView(neighborPage.root);
        }
        neighborPage = null;
        neighborDirection = 0;
    }

    private void handlePageRelease(float velocityX) {
        if (!pageDragging || pageAnimating) return;
        pageDragging = false;
        boolean settle = PagerLogic.shouldSettle(pageOffset, velocityX,
                pageWidth(), neighborPage != null);
        startSettle(settle);
    }

    private void handlePageCancel() {
        if (!pageDragging || pageAnimating) return;
        pageDragging = false;
        startSettle(false);
    }

    // ---- Glisser vers le bas pour fermer (0.4.6) -------------------------

    private int pageHeight() {
        int height = content != null ? content.getHeight() : 0;
        return height > 0 ? height : displayHeight();
    }

    private void handleDismissDrag(float dy) {
        if (pageAnimating || dismissAnimating || pageDragging
                || currentPage == null) return;
        if (!dismissDragging) {
            dismissDragging = true;
            wasVideoPlayingBeforeDismiss = videoPlaying;
            freezeVideoPoster();
            if (videoPlaying && videoView != null) {
                saveVideoPosition();
                safePause();
                updatePlayIcon();
            }
        }
        dismissOffset = DismissLogic.visualOffset(dy);
        applyDismissOffset();
    }

    /** Photo descend, fond noir s'éclaircit, léger rétrécissement. */
    private void applyDismissOffset() {
        int height = pageHeight();
        float alpha = DismissLogic.backgroundAlpha(dismissOffset, height);
        float scale = DismissLogic.scaleFor(dismissOffset, height);
        if (content != null) {
            content.setTranslationY(dismissOffset);
            content.setScaleX(scale);
            content.setScaleY(scale);
        }
        if (root != null) {
            root.setBackgroundColor(
                    Color.argb(Math.round(alpha * 255f), 0, 0, 0));
        }
        // L'interface s'efface avec le fond, sans changer sa
        // visibilité : un retour élastique la retrouve telle quelle.
        if (header != null) header.setAlpha(alpha);
        if (filmstripScroll != null) filmstripScroll.setAlpha(alpha);
        if (actionBar != null) actionBar.setAlpha(alpha);
    }

    private void resetDismissVisuals() {
        if (content != null) {
            content.setTranslationY(0f);
            content.setScaleX(1f);
            content.setScaleY(1f);
        }
        if (root != null) root.setBackgroundColor(Color.BLACK);
        if (header != null) header.setAlpha(1f);
        if (filmstripScroll != null) filmstripScroll.setAlpha(1f);
        if (actionBar != null) actionBar.setAlpha(1f);
    }

    private void handleDismissRelease(float velocityY) {
        if (!dismissDragging || dismissAnimating) return;
        dismissDragging = false;
        float threshold = DismissLogic.thresholdPx(pageHeight(), dp(120));
        boolean dismiss = DismissLogic.shouldDismiss(dismissOffset,
                velocityY, threshold);
        startDismissSettle(dismiss);
    }

    private void handleDismissCancel() {
        if (!dismissDragging || dismissAnimating) return;
        dismissDragging = false;
        startDismissSettle(false);
    }

    private void startDismissSettle(boolean dismiss) {
        int height = pageHeight();
        float target = dismiss ? height : 0f;
        long duration = DismissLogic.settleDuration(dismissOffset, target,
                height, animationsEnabled());
        if (duration == 0) {
            dismissOffset = target;
            applyDismissOffset();
            finishDismissSettle(dismiss);
            return;
        }
        dismissAnimating = true;
        final ValueAnimator animator =
                ValueAnimator.ofFloat(dismissOffset, target);
        dismissAnimator = animator;
        animator.setDuration(duration);
        animator.setInterpolator(new DecelerateInterpolator(1.5f));
        animator.addUpdateListener(animation -> {
            dismissOffset = (float) animation.getAnimatedValue();
            applyDismissOffset();
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (dismissAnimator != animator || !dismissAnimating) return;
                dismissAnimator = null;
                dismissAnimating = false;
                finishDismissSettle(dismiss);
            }
        });
        animator.start();
    }

    private void finishDismissSettle(boolean dismiss) {
        if (dismiss) {
            // Comme Retour : position vidéo sauvée, lecture en pause,
            // galerie retrouvée à l'endroit conservé (0.4.5). Aucune
            // transition système par-dessus l'animation du geste.
            saveVideoPosition();
            safePause();
            dismissFinishing = true;
            finish();
            return;
        }
        dismissOffset = 0f;
        resetDismissVisuals();
        unfreezeVideoPoster();
        if (wasVideoPlayingBeforeDismiss && videoView != null
                && current() != null && current().isVideo) {
            try {
                videoView.start();
                videoPlaying = true;
            } catch (Exception e) {
                videoPlaying = false;
            }
            updatePlayIcon();
        }
        wasVideoPlayingBeforeDismiss = false;
    }

    private void startSettle(boolean settle) {
        int width = pageWidth();
        float target = PagerLogic.settleTarget(pageOffset, width, dp(16),
                settle && neighborPage != null);
        boolean willSettle = settle && neighborPage != null;
        if (willSettle) {
            // L'index et l'interface basculent dès le départ de
            // l'accrochage : cœur/coffre/partage/corbeille agissent
            // sur la nouvelle photo, jamais sur l'ancienne.
            saveVideoPosition();
            stopVideo();
            MediaHolder.index = neighborPage.index;
            updateChrome(current());
        }
        long duration = PagerLogic.settleDuration(pageOffset, target,
                width, animationsEnabled());
        if (duration == 0) {
            pageOffset = target;
            applyPageOffset();
            finishSettle(willSettle);
            return;
        }
        pageAnimating = true;
        final ValueAnimator animator = ValueAnimator.ofFloat(pageOffset, target);
        pageAnimator = animator;
        animator.setDuration(duration);
        animator.setInterpolator(new DecelerateInterpolator(1.5f));
        animator.addUpdateListener(animation -> {
            pageOffset = (float) animation.getAnimatedValue();
            applyPageOffset();
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (pageAnimator != animator || !pageAnimating) return;
                pageAnimator = null;
                pageAnimating = false;
                finishSettle(willSettle);
            }
        });
        animator.start();
    }

    private void finishSettle(boolean settle) {
        if (settle && neighborPage != null) {
            Page old = currentPage;
            Page promoted = neighborPage;
            neighborPage = null;
            neighborDirection = 0;
            pageOffset = 0f;
            wasVideoPlayingBeforeDrag = false;
            if (old != null && content != null) {
                content.removeView(old.root);
            }
            promoted.root.setTranslationX(0f);
            currentPage = promoted;
            if (promoted.videoPreview) {
                // Le poster laisse place au vrai lecteur (reprise incluse).
                showCurrent();
            } else {
                // Promue : passer de la qualité voisine à la nette,
                // sans clignotement (placeholder = voisine affichée).
                if (promoted.image != null) {
                    ThumbLoader.get(this).loadSharp(promoted.item,
                            promoted.image, displayWidth(), displayHeight());
                }
                CrashLog.setContext("visionneuse", promoted.item);
                preloadNeighbors(displayWidth(), displayHeight());
            }
            return;
        }
        removeNeighborPage();
        pageOffset = 0f;
        if (currentPage != null) currentPage.root.setTranslationX(0f);
        unfreezeVideoPoster();
        if (wasVideoPlayingBeforeDrag && videoView != null
                && current() != null && current().isVideo) {
            try {
                videoView.start();
                videoPlaying = true;
            } catch (Exception e) {
                videoPlaying = false;
            }
            updatePlayIcon();
        }
        wasVideoPlayingBeforeDrag = false;
    }

    /** Aller à un index : pager animé si voisin, fondu-glissement sinon. */
    private void goToIndex(int index) {
        if (pageAnimating || pageDragging
                || dismissAnimating || dismissDragging) return;
        if (index < 0 || index >= MediaHolder.items.size()
                || index == MediaHolder.index) return;
        int direction = index > MediaHolder.index ? 1 : -1;
        if (Math.abs(index - MediaHolder.index) == 1) {
            neighborDirection = direction;
            neighborPage = createPage(index, true);
            content.addView(neighborPage.root, matchParent());
            pageOffset = 0f;
            applyPageOffset();
            wasVideoPlayingBeforeDrag = videoPlaying;
            freezeVideoPoster();
            if (videoPlaying && videoView != null) {
                saveVideoPosition();
                safePause();
                updatePlayIcon();
            }
            startSettle(true);
            return;
        }
        MediaHolder.index = index;
        showCurrent();
        if (animationsEnabled()) {
            content.setAlpha(0.35f);
            content.setTranslationX(direction * dp(36));
            content.animate().alpha(1f).translationX(0f)
                    .setDuration(220)
                    .setInterpolator(new DecelerateInterpolator(1.5f))
                    .start();
        }
    }

    private void preloadNeighbors(int targetW, int targetH) {
        for (int offset : new int[]{1, -1}) {
            int index = MediaHolder.index + offset;
            if (index >= 0 && index < MediaHolder.items.size()) {
                ThumbLoader.get(this).preloadSharp(
                        MediaHolder.items.get(index), targetW, targetH);
            }
        }
    }

    /**
     * Bande de miniatures FENÊTRÉE (0.3.1) : au plus 81 vues autour du
     * média courant, jamais une par média de la bibliothèque (c'était
     * 11 056 vues + 11 056 chargements à l'ouverture d'une photo :
     * lenteur et crash). La fenêtre se recentre quand on s'approche
     * de son bord.
     */
    private void buildFilmstrip() {
        filmstripBuilt = true;
        int[] window = PerfLogic.filmstripWindow(
                MediaHolder.index, MediaHolder.items.size());
        filmstripStart = window[0];
        filmstripEnd = window[1];
        filmstripSelected = -1;
        filmstripCenteredIndex = -1;
        filmstrip.removeAllViews();
        for (int i = filmstripStart; i < filmstripEnd; i++) {
            final int index = i;
            MediaItem item = MediaHolder.items.get(i);
            FrameLayout box = new FrameLayout(this);
            ImageView thumb = new ImageView(this);
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumb.setBackgroundColor(0xFF1C1C22);
            clipRounded(thumb, 8);
            box.addView(thumb, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT));
            LinearLayout.LayoutParams params =
                    new LinearLayout.LayoutParams(dp(46), dp(56));
            params.setMargins(dp(2), dp(2), dp(2), dp(2));
            box.setLayoutParams(params);
            box.setTag(index);
            box.setOnClickListener(v -> goToIndex(index));
            filmstrip.addView(box);
            ThumbLoader.get(this).load(item.uri, thumb, 160);
        }
        updateFilmstripSelection();
    }

    private void styleFilmstripChild(int index, boolean selected) {
        int childIndex = index - filmstripStart;
        if (childIndex < 0 || childIndex >= filmstrip.getChildCount()) return;
        View child = filmstrip.getChildAt(childIndex);
        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(
                        dp(selected ? 56 : 46), dp(selected ? 60 : 56));
        params.setMargins(dp(2), dp(2), dp(2), dp(2));
        child.setLayoutParams(params);
        child.setAlpha(selected ? 1f : 0.75f);
        GradientDrawable border = new GradientDrawable();
        border.setCornerRadius(dp(9));
        if (selected) border.setStroke(dp(2), Color.WHITE);
        child.setBackground(border);
        child.setPadding(selected ? dp(2) : 0, selected ? dp(2) : 0,
                selected ? dp(2) : 0, selected ? dp(2) : 0);
    }

    private void updateFilmstripSelection() {
        // Bande différée pendant la transition d'ouverture (0.7.8) :
        // construire 81 vues + 81 miniatures dans onCreate retardait
        // la première image et concurrençait le décodage net.
        if (!filmstripBuilt) return;
        if (filmstrip == null || MediaHolder.items.isEmpty()) return;
        if (!PerfLogic.filmstripCovers(filmstripStart, filmstripEnd,
                MediaHolder.index, MediaHolder.items.size())) {
            buildFilmstrip();
            return;
        }
        if (filmstripSelected >= 0 && filmstripSelected != MediaHolder.index) {
            styleFilmstripChild(filmstripSelected, false);
        }
        styleFilmstripChild(MediaHolder.index, true);
        filmstripSelected = MediaHolder.index;
        // Ne recentrer que si le média a changé : un défilement
        // manuel de la bande survit aux autres actions (0.4.5).
        if (filmstripCenteredIndex == MediaHolder.index) return;
        filmstripCenteredIndex = MediaHolder.index;
        filmstripScroll.post(() -> {
            int target = (MediaHolder.index - filmstripStart) * dp(52)
                    - filmstripScroll.getWidth() / 2 + dp(30);
            filmstripScroll.smoothScrollTo(Math.max(0, target), 0);
        });
    }

    private void move(int direction) {
        goToIndex(MediaHolder.index + direction);
    }

    private void updateHeart(boolean animate) {
        MediaItem item = current();
        boolean fav = item != null && store.isFavorite(item.uri);
        heartIcon.setFilled(fav);
        heartIcon.setIconColor(fav ? 0xFFFF4D8D : Color.WHITE);
    }

    private void toggleFavorite(View heartBox) {
        MediaItem item = current();
        if (item == null) return;
        boolean fav = store.toggleFavorite(item.uri);
        updateHeart(true);
        heartBox.animate().scaleX(1.35f).scaleY(1.35f).setDuration(110)
                .withEndAction(() -> heartBox.animate()
                        .scaleX(1f).scaleY(1f).setDuration(140).start())
                .start();
        toast(fav ? "Ajouté aux favoris" : "Retiré des favoris");
    }

    private void openEditor() {
        if (openingEditor) return;
        MediaItem item = current();
        if (item == null) return;
        openingEditor = true;
        if (MediaHolder.trashed) {
            openingEditor = false;
            toast("Restaurez d'abord ce média pour le modifier");
            return;
        }
        if (vault.isVaultItem(item)) {
            // Sinon l'export vidéo réapparaîtrait dans la galerie,
            // contournant le coffre.
            openingEditor = false;
            toast("Restaurez d'abord ce média hors du coffre pour le modifier");
            return;
        }
        returningFromEditor = true;
        if (item.isVideo) {
            CrashLog.setContext("éditeur vidéo (ouverture)", item);
            try {
                startActivity(new Intent(this, VideoEditorActivity.class));
                if (animationsEnabled()) {
                    overridePendingTransition(android.R.anim.fade_in,
                            android.R.anim.fade_out);
                }
            } catch (Exception e) {
                openingEditor = false;
                toast("Impossible d'ouvrir l'éditeur vidéo");
            }
            return;
        }
        CrashLog.setContext("éditeur (ouverture)", item);
        try {
            startActivity(new Intent(this, EditorActivity.class));
        } catch (Exception e) {
            openingEditor = false;
            toast("Impossible d'ouvrir l'éditeur");
            return;
        }
        if (animationsEnabled()) {
            overridePendingTransition(android.R.anim.fade_in,
                    android.R.anim.fade_out);
        }
    }

    // ---- Vidéo -----------------------------------------------------------------

    private View buildVideoLayout(MediaItem item) {
        FrameLayout layout = new FrameLayout(this);
        layout.setBackgroundColor(Color.BLACK);
        final VideoView player = new VideoView(this);
        videoView = player;
        videoItem = item;
        FrameLayout.LayoutParams videoParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT);
        videoParams.gravity = Gravity.CENTER;
        layout.addView(videoView, videoParams);
        // Poster net au-dessus du lecteur jusqu'à préparation : pas
        // d'écran noir à l'ouverture ni après un balayage accrochage.
        ImageView poster = new ImageView(this);
        poster.setScaleType(ImageView.ScaleType.FIT_CENTER);
        poster.setBackgroundColor(Color.BLACK);
        layout.addView(poster, matchParent());
        videoLayout = layout;
        videoPoster = poster;
        ThumbLoader.get(this).loadSharpNeighbor(item, poster,
                displayWidth(), displayHeight());
        layout.setOnTouchListener(this::onVideoTouch);
        videoView.setOnTouchListener(this::onVideoTouch);

        LinearLayout controls = row();
        controls.setBackground(rounded(0xCC1C1C22, 24));
        controls.setPadding(dp(10), dp(4), dp(14), dp(4));
        FrameLayout playBox = new FrameLayout(this);
        playIcon = new IconView(this, IconView.PLAY, Color.WHITE);
        FrameLayout.LayoutParams playParams =
                new FrameLayout.LayoutParams(dp(24), dp(24));
        playParams.gravity = Gravity.CENTER;
        playBox.addView(playIcon, playParams);
        playBox.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
        playBox.setContentDescription("Lecture / pause");
        playBox.setOnClickListener(v -> togglePlay());
        controls.addView(playBox);
        seekBar = new SeekBar(this);
        seekBar.setProgressTintList(
                android.content.res.ColorStateList.valueOf(theme.accent));
        seekBar.setThumbTintList(
                android.content.res.ColorStateList.valueOf(theme.accent));
        seekBar.setLayoutParams(weight(1f));
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser && videoView != null) safeSeek(videoView, progress);
            }

            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });
        controls.addView(seekBar);
        timeView = text("", 12, Color.WHITE, false);
        controls.addView(timeView);
        // Vitesse (cycle 0,5× → 1× → 1,5× → 2×) et muet (0.7.12).
        speedView = text(SwipeVideoLogic.speedLabel(
                SwipeVideoLogic.speedAt(store.videoSpeedIndex())),
                13, Color.WHITE, true);
        speedView.setGravity(Gravity.CENTER);
        speedView.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
        speedView.setContentDescription("Vitesse de lecture");
        speedView.setOnClickListener(v -> {
            store.setVideoSpeedIndex(SwipeVideoLogic.nextSpeedIndex(
                    store.videoSpeedIndex()));
            applyVideoSpeedMute();
            toast("Vitesse " + SwipeVideoLogic.speedLabel(
                    SwipeVideoLogic.speedAt(store.videoSpeedIndex())));
        });
        controls.addView(speedView);
        FrameLayout muteBox = new FrameLayout(this);
        muteIcon = new IconView(this, store.muteVideo()
                ? IconView.VOLUME_OFF : IconView.VOLUME, Color.WHITE);
        FrameLayout.LayoutParams muteParams =
                new FrameLayout.LayoutParams(dp(24), dp(24));
        muteParams.gravity = Gravity.CENTER;
        muteBox.addView(muteIcon, muteParams);
        muteBox.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
        muteBox.setContentDescription("Couper ou rétablir le son");
        muteBox.setOnClickListener(v -> {
            store.setMuteVideo(!store.muteVideo());
            applyVideoSpeedMute();
            toast(store.muteVideo() ? "Son coupé" : "Son rétabli");
        });
        controls.addView(muteBox);
        FrameLayout.LayoutParams controlsParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT);
        controlsParams.gravity = Gravity.BOTTOM;
        controlsParams.setMargins(dp(16), 0, dp(16), dp(156));
        layout.addView(controls, controlsParams);

        final long resume = store.resumeVideo() ? store.videoPosition(item.uri) : 0;
        // Écouteurs AVANT setVideoURI (0.4.2) : une erreur de codec ou
        // de permission immédiate ne doit pas arriver sans gestionnaire,
        // et chaque rappel vérifie qu'il concerne encore LE lecteur
        // affiché (changement rapide photo<->vidéo, retour arrière
        // pendant la préparation).
        player.setOnPreparedListener(mp -> {
            if (videoView != player || isFinishing() || isDestroyed()) return;
            videoPlayer = mp;
            applyVideoSpeedMute();
            if (poster.getParent() != null) {
                if (animationsEnabled()) {
                    poster.animate().alpha(0f).setDuration(180)
                            .withEndAction(() -> layout.removeView(poster))
                            .start();
                } else {
                    layout.removeView(poster);
                }
            }
            try {
                int duration = mp.getDuration();
                if (resume > 0 && duration > 0 && resume < duration - 2000) {
                    safeSeek(player, PerfLogic.clampSeek(resume, duration));
                    toast("Reprise à " + MediaLogic.formatDuration(resume));
                }
                if (store.autoplayVideo()) {
                    player.start();
                    videoPlaying = true;
                } else {
                    videoPlaying = false;
                }
            } catch (Exception e) {
                videoPlaying = false;
            }
            updatePlayIcon();
            handler.removeCallbacks(seekUpdater);
            handler.post(seekUpdater);
        });
        player.setOnCompletionListener(mp -> {
            if (videoView != player) return;
            store.setVideoPosition(item.uri, 0);
            try {
                if (store.repeatVideo()) {
                    safeSeek(player, 0);
                    player.start();
                    videoPlaying = true;
                } else {
                    videoPlaying = false;
                }
            } catch (Exception e) {
                videoPlaying = false;
            }
            updatePlayIcon();
        });
        player.setOnErrorListener((mp, what, extra) -> {
            // Codec non supporté, fichier corrompu/disparu : poster
            // conservé + encadré, jamais de crash ni d'écran noir.
            if (videoView == player) {
                handler.removeCallbacks(seekUpdater);
                videoPlaying = false;
                updatePlayIcon();
                if (poster.getParent() == null) {
                    poster.setAlpha(1f);
                    layout.addView(poster, 1, matchParent());
                    ThumbLoader.get(this).loadSharpNeighbor(item, poster,
                            displayWidth(), displayHeight());
                }
                if (!isFinishing() && !isDestroyed()) {
                    toast("Impossible de lire cette vidéo");
                }
            }
            return true;
        });
        try {
            player.setVideoURI(Uri.parse(item.uri));
        } catch (Exception e) {
            videoPlaying = false;
            if (!isFinishing() && !isDestroyed()) {
                toast("Impossible de lire cette vidéo");
            }
        }
        return layout;
    }

    /**
     * Toucher sur la vidéo : tap = interface, glissement horizontal =
     * pager, glisser vers le bas = fermer, comme pour une photo. Les
     * contrôles (lecture, curseur) consomment leurs propres touchers
     * et ne déclenchent ni page ni fermeture.
     */
    private boolean onVideoTouch(View view, MotionEvent event) {
        if (videoVelocityTracker == null) {
            videoVelocityTracker = VelocityTracker.obtain();
        }
        // Coordonnées brutes écran : la vue descend sous le doigt
        // pendant la fermeture, le local fausserait le suivi.
        MotionEvent raw = MotionEvent.obtain(event);
        raw.setLocation(event.getRawX(), event.getRawY());
        videoVelocityTracker.addMovement(raw);
        raw.recycle();
        int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                videoDownX = event.getRawX();
                videoDownY = event.getRawY();
                videoDownAt = event.getEventTime();
                videoPageDx = 0f;
                videoPageDragging = false;
                videoDismissDy = 0f;
                videoDismissDragging = false;
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                // Deuxième doigt : geste en cours annulé proprement.
                if (videoPageDragging) {
                    handlePageCancel();
                    videoPageDragging = false;
                }
                if (videoDismissDragging) {
                    handleDismissCancel();
                    videoDismissDragging = false;
                }
                return true;
            case MotionEvent.ACTION_MOVE: {
                float totalX = event.getRawX() - videoDownX;
                float totalY = event.getRawY() - videoDownY;
                if (videoPageDragging) {
                    videoPageDx = totalX - Math.signum(totalX) * slop;
                    handlePageDrag(videoPageDx);
                } else if (videoDismissDragging) {
                    videoDismissDy = totalY - slop;
                    handleDismissDrag(videoDismissDy);
                } else {
                    // Axe dominant verrouillé, comme pour une photo.
                    // Les contrôles (lecture, curseur) consomment
                    // leurs touchers et n'arrivent jamais ici.
                    int axis = DismissLogic.axisFor(totalX, totalY, slop);
                    if (axis == DismissLogic.AXIS_HORIZONTAL) {
                        videoPageDragging = true;
                        videoPageDx = totalX - Math.signum(totalX) * slop;
                        handlePageDrag(videoPageDx);
                    } else if (axis == DismissLogic.AXIS_VERTICAL) {
                        videoDismissDragging = true;
                        videoDismissDy = totalY - slop;
                        handleDismissDrag(videoDismissDy);
                    }
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
                if (videoPageDragging) {
                    videoVelocityTracker.computeCurrentVelocity(1000);
                    handlePageRelease(videoVelocityTracker.getXVelocity());
                    videoPageDragging = false;
                } else if (videoDismissDragging) {
                    videoVelocityTracker.computeCurrentVelocity(1000);
                    handleDismissRelease(videoVelocityTracker.getYVelocity());
                    videoDismissDragging = false;
                } else if (event.getEventTime() - videoDownAt < 300
                        && Math.abs(event.getRawX() - videoDownX) <= slop
                        && Math.abs(event.getRawY() - videoDownY) <= slop) {
                    setUiVisible(!uiVisible);
                }
                recycleVideoVelocityTracker();
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (videoPageDragging) {
                    handlePageCancel();
                    videoPageDragging = false;
                }
                if (videoDismissDragging) {
                    handleDismissCancel();
                    videoDismissDragging = false;
                }
                recycleVideoVelocityTracker();
                return true;
            default:
                return true;
        }
    }

    private void recycleVideoVelocityTracker() {
        if (videoVelocityTracker != null) {
            videoVelocityTracker.recycle();
            videoVelocityTracker = null;
        }
    }

    private void updatePlayIcon() {
        if (playIcon != null) {
            playIcon.setType(videoPlaying ? IconView.PAUSE : IconView.PLAY);
            playIcon.setFilled(true);
            playIcon.setIconColor(Color.WHITE);
        }
    }

    private void safeSeek(VideoView player, int positionMs) {
        try {
            int duration = player.getDuration();
            player.seekTo(PerfLogic.clampSeek(positionMs,
                    duration > 0 ? duration : positionMs));
        } catch (Exception ignored) {
        }
    }

    private void safePause() {
        try {
            if (videoView != null && videoView.isPlaying()) videoView.pause();
        } catch (Exception ignored) {
        }
        videoPlaying = false;
    }

    private void togglePlay() {
        if (videoView == null) return;
        try {
            if (videoPlaying) {
                videoView.pause();
                videoPlaying = false;
                saveVideoPosition();
            } else {
                videoView.start();
                videoPlaying = true;
            }
        } catch (Exception e) {
            videoPlaying = false;
            toast("Impossible de lire cette vidéo");
        }
        updatePlayIcon();
    }

    private void saveVideoPosition() {
        MediaItem item = videoItem != null ? videoItem : current();
        if (item != null && item.isVideo && videoView != null) {
            try {
                int pos = videoView.getCurrentPosition();
                int dur = videoView.getDuration();
                if (dur > 0 && pos > 0 && pos < dur - 2000) {
                    store.setVideoPosition(item.uri, pos);
                } else if (dur > 0) {
                    store.setVideoPosition(item.uri, 0);
                }
            } catch (Exception ignored) {
            }
        }
    }

    /** Applique vitesse et muet mémorisés au lecteur préparé (0.7.12). */
    private void applyVideoSpeedMute() {
        if (speedView != null) {
            speedView.setText(SwipeVideoLogic.speedLabel(
                    SwipeVideoLogic.speedAt(store.videoSpeedIndex())));
        }
        if (muteIcon != null) {
            muteIcon.setType(store.muteVideo()
                    ? IconView.VOLUME_OFF : IconView.VOLUME);
        }
        MediaPlayer mp = videoPlayer;
        if (mp == null) return;
        try {
            float volume = store.muteVideo() ? 0f : 1f;
            mp.setVolume(volume, volume);
        } catch (Exception ignored) {
        }
        try {
            // PlaybackParams : API 23+, minSdk 26. Vitesse ≠ 1 peut
            // être refusée par certains codecs : repli silencieux 1×.
            mp.setPlaybackParams(new PlaybackParams().setSpeed(
                    SwipeVideoLogic.speedAt(store.videoSpeedIndex())));
        } catch (Exception ignored) {
        }
    }

    /** Écran partagé (0.7.12) : pause propre, position sauvée. */
    @Override
    public void onMultiWindowModeChanged(boolean isInMultiWindowMode) {
        super.onMultiWindowModeChanged(isInMultiWindowMode);
        if (isInMultiWindowMode && videoView != null && videoPlaying) {
            saveVideoPosition();
            try {
                videoView.pause();
            } catch (Exception ignored) {
            }
            videoPlaying = false;
            updatePlayIcon();
        }
    }

    private void stopVideo() {
        handler.removeCallbacks(seekUpdater);
        videoLayout = null;
        videoPoster = null;
        VideoView player = videoView;
        videoView = null; // les rappels tardifs se reconnaissent périmés
        videoItem = null;
        videoPlayer = null;
        speedView = null;
        muteIcon = null;
        videoPlaying = false;
        if (player != null) {
            try {
                player.setOnPreparedListener(null);
                player.setOnCompletionListener(null);
                player.setOnErrorListener(null);
                player.stopPlayback();
            } catch (Exception ignored) {
            }
        }
    }

    // ---- Menu ⋮ -------------------------------------------------------------------

    private void closeOverlays() {
        View menu = menuCard;
        View sheet = infoSheet;
        menuCard = null;
        infoSheet = null;
        if (!animationsEnabled() || (menu == null && sheet == null)) {
            scrim.animate().cancel();
            scrim.setAlpha(1f);
            scrim.setVisibility(View.GONE);
            if (menu != null) root.removeView(menu);
            if (sheet != null) root.removeView(sheet);
            return;
        }
        scrim.animate().cancel();
        scrim.animate().alpha(0f).setDuration(180)
                .withEndAction(() -> {
                    // Un nouvel overlay a pu rouvrir le voile entre-temps.
                    if (menuCard == null && infoSheet == null) {
                        scrim.setVisibility(View.GONE);
                    }
                    scrim.setAlpha(1f);
                }).start();
        if (menu != null) {
            menu.animate().alpha(0f).translationY(-dp(10)).setDuration(160)
                    .withEndAction(() -> root.removeView(menu)).start();
        }
        if (sheet != null) {
            sheet.animate().translationY(sheet.getHeight()).setDuration(200)
                    .setInterpolator(new DecelerateInterpolator(1.5f))
                    .withEndAction(() -> root.removeView(sheet)).start();
        }
    }

    private void showMenu() {
        closeOverlays();
        MediaItem item = current();
        if (item == null) return;
        scrim.animate().cancel();
        scrim.setAlpha(1f);
        scrim.setVisibility(View.VISIBLE);
        menuCard = new LinearLayout(this);
        menuCard.setOrientation(LinearLayout.VERTICAL);
        menuCard.setBackground(rounded(0xFF1D1D24, 24));
        menuCard.setPadding(dp(10), dp(10), dp(10), dp(10));

        addMenuItem(IconView.LENS, "Google Lens", v -> openLens(item));
        addMenuItem(IconView.ROTATE, "Pivoter", v -> rotateAction(item));
        addMenuItem(IconView.PENCIL, "Renommer", v -> renameAction(item));
        addMenuItem(IconView.WALLPAPER, "Fond d'écran ou contact",
                v -> wallpaperAction(item));
        addMenuItem(IconView.OPEN_WITH, "Ouvrir avec", v -> openWithAction(item));
        if (!MediaHolder.trashed && !vault.isVaultItem(item)) {
            addMenuItem(IconView.COPY, "Copier vers un album…",
                    v -> chooseAlbum(item, false));
            addMenuItem(IconView.ALBUMS, "Déplacer vers un album…",
                    v -> chooseAlbum(item, true));
        }
        addMenuItem(IconView.SUN, store.maxBrightness()
                        ? "Luminosité normale" : "Luminosité maximale",
                v -> {
                    closeOverlays();
                    store.setMaxBrightness(!store.maxBrightness());
                    applyBrightness();
                });
        if (MediaHolder.trashed) {
            addMenuItem(IconView.UNDO, "Restaurer", v -> {
                closeOverlays();
                if (!MediaOps.requestTrash(this,
                        Collections.singletonList(item), false, REQ_TRASH)) {
                    toast("Restauration non disponible sur cette version d'Android");
                }
            });
        }

        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                dp(300), FrameLayout.LayoutParams.WRAP_CONTENT);
        params.gravity = Gravity.TOP | Gravity.END;
        params.setMargins(0, topInset + dp(58), dp(10), 0);
        root.addView(menuCard, params);
        if (animationsEnabled()) {
            menuCard.setAlpha(0f);
            menuCard.setTranslationY(-dp(10));
            menuCard.animate().alpha(1f).translationY(0f)
                    .setDuration(180)
                    .setInterpolator(new DecelerateInterpolator(1.5f))
                    .start();
        }
    }

    private void addMenuItem(int icon, String label, View.OnClickListener listener) {
        LinearLayout rowLayout = row();
        rowLayout.setPadding(dp(8), dp(7), dp(8), dp(7));
        FrameLayout iconBox = new FrameLayout(this);
        iconBox.setBackground(rounded(0xFF2C2C3A, 13));
        IconView iconView = new IconView(this, icon, 0xFFB39DDB);
        FrameLayout.LayoutParams iconParams =
                new FrameLayout.LayoutParams(dp(24), dp(24));
        iconParams.gravity = Gravity.CENTER;
        iconBox.addView(iconView, iconParams);
        rowLayout.addView(iconBox, new LinearLayout.LayoutParams(dp(44), dp(44)));
        TextView labelView = text(label, 15, Color.WHITE, false);
        labelView.setPadding(dp(14), 0, 0, 0);
        rowLayout.addView(labelView);
        rowLayout.setOnClickListener(listener);
        menuCard.addView(rowLayout);
    }

    private void openLens(MediaItem item) {
        closeOverlays();
        if (vault.isVaultItem(item)) {
            toast("Google Lens désactivé dans le coffre : restaurez d'abord");
            return;
        }
        String[] packages = {
                "com.google.android.googlequicksearchbox",
                "com.google.android.apps.lens"
        };
        for (String pkg : packages) {
            try {
                Intent intent = new Intent(Intent.ACTION_SEND);
                intent.setPackage(pkg);
                intent.setType(item.mimeType);
                intent.putExtra(Intent.EXTRA_STREAM, Uri.parse(item.uri));
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(intent);
                return;
            } catch (Exception ignored) {
            }
        }
        toast("Google Lens n'est pas installé sur cet appareil");
    }

    private void rotateAction(MediaItem item) {
        closeOverlays();
        if (item.isVideo) {
            toast("La rotation concerne les photos");
            return;
        }
        if (vault.isVaultItem(item)) {
            toast("Rotation désactivée dans le coffre : restaurez d'abord");
            return;
        }
        new NiceDialog.Builder(this)
                .setTitle("Pivoter de 90°")
                .setItems(new String[]{
                        "Enregistrer une copie pivotée",
                        "Remplacer l'original"}, (dialog, which) -> {
                    boolean replace = which == 1;
                    new Thread(() -> {
                        // Plafonds décroissants (0.4.2) : avant, une
                        // photo 12 MP décodée pleine taille + sa copie
                        // pivotée = ~96 Mo, OOM non rattrapé = crash.
                        String message = "Impossible de relire cette photo";
                        boolean ok = false;
                        long[] caps = {32_000_000L, 16_000_000L, 8_000_000L};
                        for (long cap : caps) {
                            android.graphics.Bitmap full = null;
                            android.graphics.Bitmap rotated = null;
                            try {
                                full = ThumbLoader.decodeSampled(
                                        this, item.uri, 8000, 8000, false, cap);
                                if (full == null) break;
                                android.graphics.Matrix matrix =
                                        new android.graphics.Matrix();
                                matrix.postRotate(90);
                                rotated = android.graphics.Bitmap.createBitmap(
                                        full, 0, 0, full.getWidth(),
                                        full.getHeight(), matrix, true);
                                if (replace && !vault.isVaultItem(item)) {
                                    ok = MediaOps.replaceOriginal(this, item, rotated);
                                    message = ok ? "Photo pivotée"
                                            : "Android a refusé d'écraser l'original";
                                } else {
                                    Uri created = MediaOps.saveEditedCopy(this, item,
                                            rotated, EditLogic.rotatedName(item.name));
                                    ok = created != null;
                                    message = ok ? "Copie pivotée enregistrée"
                                            : "Échec de l'enregistrement";
                                }
                                break;
                            } catch (OutOfMemoryError oom) {
                                message = "Photo trop grande pour pivoter ici";
                                // Réessayer au plafond inférieur.
                            } catch (Exception e) {
                                message = "Échec de l'enregistrement";
                                break;
                            } finally {
                                if (rotated != null && rotated != full) {
                                    rotated.recycle();
                                }
                                if (full != null) full.recycle();
                            }
                        }
                        final String result = message;
                        final boolean success = ok;
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) return;
                            toast(result);
                            if (success) {
                                ThumbLoader.get(this).invalidate(item.uri);
                                if (replace) showCurrent();
                            }
                        });
                    }).start();
                })
                .show();
    }

    private void renameAction(MediaItem item) {
        closeOverlays();
        EditText input = new EditText(this);
        input.setText(item.name);
        input.setSelection(item.name.length());
        input.setSingleLine(true);
        new NiceDialog.Builder(this)
                .setTitle("Renommer")
                .setView(input)
                .setNegativeButton("Annuler", null)
                .setPositiveButton("Renommer", (dialog, which) -> {
                    String newName = input.getText().toString().trim();
                    if (newName.isEmpty() || newName.equals(item.name)) return;
                    new Thread(() -> {
                        String error;
                        if (vault.isVaultItem(item)) {
                            error = vault.rename(item, newName)
                                    ? null : "Renommage du coffre impossible";
                        } else {
                            error = MediaOps.rename(this, item, newName);
                        }
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) return;
                            if (error == null) item.name = newName;
                            new NiceDialog.Builder(this)
                                    .setTitle(error == null ? "Renommé" : "Échec")
                                    .setMessage(error == null
                                            ? "Nouveau nom : « " + newName + " »"
                                            : error)
                                    .setPositiveButton("OK", null).show();
                        });
                    }).start();
                })
                .show();
    }

    private void wallpaperAction(MediaItem item) {
        closeOverlays();
        if (vault.isVaultItem(item)) {
            toast("Action désactivée dans le coffre : restaurez d'abord");
            return;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_ATTACH_DATA);
            intent.setDataAndType(Uri.parse(item.uri), item.mimeType);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(intent, "Fond d'écran ou contact"));
        } catch (Exception e) {
            toast("Aucune application pour définir un fond d'écran");
        }
    }

    private void openWithAction(MediaItem item) {
        closeOverlays();
        if (vault.isVaultItem(item)) {
            toast("Action désactivée dans le coffre : restaurez d'abord");
            return;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(Uri.parse(item.uri), item.mimeType);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(intent, "Ouvrir avec"));
        } catch (Exception e) {
            toast("Aucune application pour ouvrir ce média");
        }
    }

    // ---- Feuille d'informations ------------------------------------------------------

    private void showInfoSheet() {
        closeOverlays();
        MediaItem item = current();
        if (item == null) return;
        scrim.animate().cancel();
        scrim.setAlpha(1f);
        scrim.setVisibility(View.VISIBLE);
        infoSheet = new LinearLayout(this);
        infoSheet.setOrientation(LinearLayout.VERTICAL);
        infoSheet.setBackground(roundedTop(0xFF17171C, 28));
        infoSheet.setPadding(dp(20), dp(10), dp(20), dp(20) + bottomInset);

        View handle = new View(this);
        handle.setBackground(rounded(0xFF55555F, 3));
        LinearLayout.LayoutParams handleParams =
                new LinearLayout.LayoutParams(dp(44), dp(5));
        handleParams.gravity = Gravity.CENTER_HORIZONTAL;
        handleParams.setMargins(0, 0, 0, dp(16));
        handle.setLayoutParams(handleParams);
        infoSheet.addView(handle);

        infoSheet.addView(text(new SimpleDateFormat(store.datePattern(), Locale.FRENCH)
                .format(new Date(item.dateMillis)), 21, Color.WHITE, true));
        String timePattern = DateFormat.is24HourFormat(this) ? "HH:mm" : "h:mm a";
        TextView when = text(new SimpleDateFormat("EEEE", Locale.FRENCH)
                .format(new Date(item.dateMillis)) + ", "
                + new SimpleDateFormat(timePattern, Locale.FRENCH)
                .format(new Date(item.dateMillis)), 13, 0xFF9A9AA6, false);
        when.setPadding(0, dp(3), 0, dp(16));
        infoSheet.addView(when);

        // Carte Nom + Dossier.
        LinearLayout nameCard = infoCard();
        LinearLayout nameRow = row();
        LinearLayout nameTexts = new LinearLayout(this);
        nameTexts.setOrientation(LinearLayout.VERTICAL);
        nameTexts.setLayoutParams(weight(1f));
        nameTexts.addView(infoLabel("Nom"));
        nameTexts.addView(infoValue(item.name));
        nameRow.addView(nameTexts);
        nameRow.addView(iconButton(IconView.PENCIL, Color.WHITE, "Renommer",
                v -> renameAction(item)));
        nameCard.addView(nameRow);
        TextView folderLabel = infoLabel("Dossier");
        folderLabel.setPadding(0, dp(14), 0, 0);
        nameCard.addView(folderLabel);
        String folder = item.relativePath != null && !item.relativePath.isEmpty()
                ? item.relativePath.replaceAll("/$", "") : item.bucketName;
        nameCard.addView(infoValue(folder));
        infoSheet.addView(nameCard);

        // Carte Taille / Pixels / MP.
        LinearLayout sizeCard = infoCard();
        LinearLayout sizeRow = row();
        sizeRow.addView(infoColumn("Taille",
                MediaLogic.formatSize(item.sizeBytes)));
        if (item.width > 0 && item.height > 0) {
            sizeRow.addView(infoColumn("Pixels",
                    item.width + " × " + item.height));
            String mp = EditLogic.megapixels(item.width, item.height);
            if (mp != null) sizeRow.addView(infoColumn("MP", mp));
        }
        if (item.isVideo) {
            sizeRow.addView(infoColumn("Durée",
                    MediaLogic.formatDuration(item.durationMs)));
        }
        sizeCard.addView(sizeRow);
        addCardSpaced(sizeCard);

        // Carte Appareil + EXIF (remplie en arrière-plan).
        LinearLayout cameraCard = infoCard();
        cameraCard.setVisibility(View.GONE);
        addCardSpaced(cameraCard);
        new Thread(() -> {
            String[] exif = readExif(item);
            runOnUiThread(() -> {
                if (infoSheet == null || exif == null) return;
                cameraCard.removeAllViews();
                if (exif[0] != null) {
                    cameraCard.addView(infoLabel("Appareil"));
                    cameraCard.addView(infoValue(exif[0]));
                }
                LinearLayout pills = row();
                pills.setPadding(0, dp(12), 0, 0);
                boolean any = false;
                for (int i = 1; i < exif.length; i++) {
                    if (exif[i] == null) continue;
                    any = true;
                    TextView pill = text(exif[i], 13, Color.WHITE, false);
                    pill.setBackground(rounded(0xFF2C2C34, 12));
                    pill.setPadding(dp(12), dp(7), dp(12), dp(7));
                    LinearLayout.LayoutParams pillParams =
                            new LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.WRAP_CONTENT,
                                    LinearLayout.LayoutParams.WRAP_CONTENT);
                    pillParams.setMargins(0, 0, dp(8), 0);
                    pill.setLayoutParams(pillParams);
                    pills.addView(pill);
                }
                if (any) cameraCard.addView(pills);
                if (exif.length > 4 && exif[4] != null) {
                    TextView placeLabel = infoLabel("Lieu");
                    placeLabel.setPadding(0, dp(14), 0, 0);
                    cameraCard.addView(placeLabel);
                    cameraCard.addView(infoValue(exif[4]));
                }
                if (exif[0] != null || any
                        || (exif.length > 4 && exif[4] != null)) {
                    cameraCard.setVisibility(View.VISIBLE);
                }
            });
        }).start();

        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT);
        params.gravity = Gravity.BOTTOM;
        root.addView(infoSheet, params);
        infoSheet.setTranslationY(dp(420));
        infoSheet.animate().translationY(0f).setDuration(240).start();
        installSheetDrag(infoSheet);
    }

    private void addCardSpaced(LinearLayout card) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, dp(12), 0, 0);
        card.setLayoutParams(params);
        infoSheet.addView(card);
    }

    private LinearLayout infoCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(rounded(0xFF1D1D24, 20));
        card.setPadding(dp(18), dp(16), dp(18), dp(16));
        return card;
    }

    private TextView infoLabel(String label) {
        return text(label, 12, 0xFF9A9AA6, false);
    }

    private TextView infoValue(String value) {
        TextView view = text(value, 15, Color.WHITE, false);
        view.setPadding(0, dp(3), 0, 0);
        return view;
    }

    private LinearLayout infoColumn(String label, String value) {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutParams(weight(1f));
        column.addView(infoLabel(label));
        column.addView(infoValue(value));
        return column;
    }

    /** Glisser la feuille vers le bas pour la fermer. */
    private void installSheetDrag(View sheet) {
        final float[] startY = {0f};
        sheet.setOnTouchListener((view, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    startY[0] = event.getRawY();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dy = Math.max(0f, event.getRawY() - startY[0]);
                    sheet.setTranslationY(dy);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (sheet.getTranslationY() > dp(110)) {
                        sheet.animate().translationY(sheet.getHeight())
                                .setDuration(180)
                                .withEndAction(() -> {
                                    if (infoSheet == sheet) infoSheet = null;
                                    root.removeView(sheet);
                                    scrim.animate().cancel();
                                    scrim.setAlpha(1f);
                                    scrim.setVisibility(View.GONE);
                                }).start();
                    } else {
                        sheet.animate().translationY(0f).setDuration(160).start();
                    }
                    return true;
                default:
                    return false;
            }
        });
    }

    /** {appareil, ouverture, vitesse, ISO, lieu} — null si absent. */
    private String[] readExif(MediaItem item) {
        if (item.isVideo) return null;
        try (InputStream in = MediaStreams.open(this, item.uri)) {
            if (in == null) return null;
            ExifInterface exif = new ExifInterface(in);
            String make = exif.getAttribute(ExifInterface.TAG_MAKE);
            String model = exif.getAttribute(ExifInterface.TAG_MODEL);
            String device = null;
            if (model != null && !model.trim().isEmpty()) {
                device = model.trim();
                if (make != null && !make.trim().isEmpty()
                        && !device.toLowerCase(Locale.FRENCH)
                        .startsWith(make.trim().toLowerCase(Locale.FRENCH))) {
                    device = make.trim() + " " + device;
                }
            } else if (make != null && !make.trim().isEmpty()) {
                device = make.trim();
            }
            double fNumber = exif.getAttributeDouble(
                    ExifInterface.TAG_F_NUMBER, 0);
            double exposure = exif.getAttributeDouble(
                    ExifInterface.TAG_EXPOSURE_TIME, 0);
            int iso = exif.getAttributeInt(ExifInterface.TAG_ISO_SPEED_RATINGS, 0);
            String place = null;
            if (store.placesEnabled()) {
                float[] latLong = new float[2];
                if (exif.getLatLong(latLong)
                        && MemoriesLogic.isValidCoordinate(
                                latLong[0], latLong[1])) {
                    place = CityNames.label(this, null,
                            latLong[0], latLong[1])
                            + " · " + MemoriesLogic.coordinateLabel(
                                    latLong[0], latLong[1]);
                }
            }
            return new String[]{
                    device,
                    EditLogic.formatAperture(fNumber),
                    EditLogic.formatExposure(exposure),
                    iso > 0 ? "ISO " + iso : null,
                    place
            };
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }

    // ---- Coffre ---------------------------------------------------------------------

    private void vaultAction() {
        MediaItem item = current();
        if (item == null) return;
        if (vault.isVaultItem(item)) {
            new NiceDialog.Builder(this)
                    .setTitle("Restaurer hors du coffre ?")
                    .setMessage("« " + item.name + " » retournera dans "
                            + "l'album " + item.bucketName + " de la galerie.")
                    .setNegativeButton("Annuler", null)
                    .setPositiveButton("Restaurer", (dialog, which) ->
                            new Thread(() -> {
                                boolean ok = vault.restore(item);
                                runOnUiThread(() -> {
                                    toast(ok ? "Restauré dans la galerie"
                                            : "Restauration impossible, "
                                            + "l'élément reste au coffre");
                                    if (ok) removeUriAndContinue(item.uri);
                                });
                            }).start())
                    .show();
            return;
        }
        new NiceDialog.Builder(this)
                .setTitle("Mettre au " + store.vaultName().toLowerCase(Locale.FRENCH)
                        + " ?")
                .setMessage("« " + item.name + " » sera copié dans l'espace "
                        + "privé de Pixelle (copie vérifiée), puis "
                        + "l'original partira à la corbeille système. "
                        + "Restauration possible depuis le coffre.")
                .setNegativeButton("Annuler", null)
                .setPositiveButton("Mettre au coffre", (dialog, which) ->
                        moveToVault(item))
                .show();
    }

    private void moveToVault(MediaItem item) {
        toast("Copie vers le coffre…");
        new Thread(() -> {
            MediaItem copy = vault.copyIn(item);
            runOnUiThread(() -> {
                if (copy == null) {
                    toast("Échec de la copie : l'original est intact");
                    return;
                }
                pendingVaultCopy = copy;
                pendingVaultOriginal = item;
                pendingTrashUri = item.uri;
                boolean requested = Build.VERSION.SDK_INT >= 30
                        && MediaOps.requestTrash(this,
                        Collections.singletonList(item), true, REQ_VAULT_TRASH);
                if (!requested) {
                    int deleted = Build.VERSION.SDK_INT >= 30 ? 0
                            : MediaOps.deleteDirect(this,
                            Collections.singletonList(item));
                    if (deleted > 0) {
                        pendingVaultCopy = null;
                        pendingVaultOriginal = null;
                        toast("Mis au coffre");
                        removeUriAndContinue(item.uri);
                    } else {
                        vault.remove(copy);
                        pendingVaultCopy = null;
                        pendingVaultOriginal = null;
                        toast("Android refuse de retirer l'original : "
                                + "copie du coffre annulée, rien n'a bougé");
                    }
                }
            });
        }).start();
    }

    // ---- Corbeille / copie / déplacement ------------------------------------------------

    private void trashAction() {
        MediaItem item = current();
        if (item == null) return;
        if (vault.isVaultItem(item)) {
            new NiceDialog.Builder(this)
                    .setTitle("Supprimer du coffre ?")
                    .setMessage("« " + item.name + " » sera définitivement "
                            + "supprimé du coffre. Il n'existe plus ailleurs.")
                    .setNegativeButton("Annuler", null)
                    .setPositiveButton("Supprimer", (dialog, which) ->
                            new Thread(() -> {
                                boolean ok = false;
                                try {
                                    ok = vault.remove(item);
                                } catch (Throwable e) {
                                    CrashLog.record(this, "coffre",
                                            "suppression impossible",
                                            e.getClass().getSimpleName());
                                }
                                boolean done = ok;
                                runOnUiThread(() -> {
                                    toast(done ? "Supprimé du coffre"
                                            : "Suppression impossible, "
                                            + "élément conservé");
                                    if (done) removeUriAndContinue(item.uri);
                                });
                            }).start())
                    .show();
            return;
        }
        if (MediaHolder.trashed) {
            confirmPermanentDelete(item);
            return;
        }
        if (Build.VERSION.SDK_INT >= 30) {
            // Dialogue système « Autoriser … à placer cette photo dans
            // la corbeille ? » Refuser/Autoriser, comme la vidéo.
            pendingTrashUri = item.uri;
            if (!MediaOps.requestTrash(this,
                    Collections.singletonList(item), true, REQ_TRASH)) {
                toast("Corbeille indisponible");
            }
        } else {
            confirmDirectDelete(item);
        }
    }

    private void chooseAlbum(MediaItem item, boolean move) {
        closeOverlays();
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
                new NiceDialog.Builder(this)
                        .setTitle(move ? "Déplacer vers…" : "Copier vers…")
                        .setItems(names, (dialog, which) -> {
                            MediaStoreHelper.Album target = albums.get(which);
                            if (move && target.bucketId.equals(item.bucketId)) {
                                toast("Déjà dans cet album");
                                return;
                            }
                            toast("Copie en cours…");
                            MediaOps.copyToAlbum(this, Collections.singletonList(item),
                                    target, (verified, error) -> {
                                        if (verified.isEmpty()) {
                                            toast("Échec de la copie"
                                                    + (error != null ? " : " + error : ""));
                                            return;
                                        }
                                        if (!move) {
                                            toast("Copié dans " + target.name);
                                            return;
                                        }
                                        pendingMoveOriginal = true;
                                        pendingTrashUri = item.uri;
                                        boolean requested = Build.VERSION.SDK_INT >= 30
                                                && MediaOps.requestTrash(this,
                                                Collections.singletonList(item),
                                                true, REQ_TRASH);
                                        if (!requested) {
                                            int deleted = Build.VERSION.SDK_INT >= 30 ? 0
                                                    : MediaOps.deleteDirect(this,
                                                    Collections.singletonList(item));
                                            pendingMoveOriginal = false;
                                            toast(deleted > 0
                                                    ? "Déplacé dans " + target.name
                                                    : "Copié, mais l'original n'a pas "
                                                    + "pu être retiré");
                                            if (deleted > 0) removeUriAndContinue(item.uri);
                                        }
                                    });
                        })
                        .show();
            });
        }).start();
    }

    private void confirmPermanentDelete(MediaItem item) {
        // Suppression demandée une seule fois (0.7.12) : sur
        // Android 11+, la demande système suffit, pas de second
        // encadré avant elle.
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            pendingTrashUri = item.uri;
            if (!MediaOps.requestDelete(this,
                    Collections.singletonList(item), REQ_DELETE)) {
                toast("Suppression impossible");
            }
            return;
        }
        new NiceDialog.Builder(this)
                .setTitle("Supprimer définitivement ?")
                .setMessage("« " + item.name + " » sera effacé pour de bon.")
                .setNegativeButton("Annuler", null)
                .setPositiveButton("Supprimer", (dialog, which) -> {
                    pendingTrashUri = item.uri;
                    if (!MediaOps.requestDelete(this,
                            Collections.singletonList(item), REQ_DELETE)) {
                        int deleted = MediaOps.deleteDirect(this,
                                Collections.singletonList(item));
                        toast(deleted > 0 ? "Supprimé" : "Suppression impossible");
                        if (deleted > 0) removeUriAndContinue(item.uri);
                    }
                })
                .show();
    }

    private void confirmDirectDelete(MediaItem item) {
        new NiceDialog.Builder(this)
                .setTitle("Supprimer ?")
                .setMessage("« " + item.name + " » sera supprimé. "
                        + "Cette version d'Android n'a pas de corbeille MediaStore.")
                .setNegativeButton("Annuler", null)
                .setPositiveButton("Supprimer", (dialog, which) -> {
                    int deleted = MediaOps.deleteDirect(this,
                            Collections.singletonList(item));
                    toast(deleted > 0 ? "Supprimé"
                            : "Suppression impossible (média protégé)");
                    if (deleted > 0) removeUriAndContinue(item.uri);
                })
                .show();
    }

    private void removeUriAndContinue(String uri) {
        boolean removedDisplayed = currentPage != null
                && currentPage.item.uri.equals(uri);
        for (int i = 0; i < MediaHolder.items.size(); i++) {
            if (MediaHolder.items.get(i).uri.equals(uri)) {
                MediaHolder.items.remove(i);
                if (i < MediaHolder.index) MediaHolder.index--;
                break;
            }
        }
        if (MediaHolder.index >= MediaHolder.items.size()) {
            MediaHolder.index = Math.max(0, MediaHolder.items.size() - 1);
        }
        if (MediaHolder.items.isEmpty()) {
            // Dernier élément retiré : retour liste (coffre/galerie),
            // pas de bande miniatures à reconstruire sur du vide
            // (récursion StackOverflow en 0.6.3, retour accueil).
            finish();
            return;
        }
        buildFilmstrip();
        if (removedDisplayed || currentPage == null
                || currentPage.index != MediaHolder.index) {
            showCurrent();
        } else {
            // Média retiré ailleurs dans la liste : l'écran affiché
            // (et une éventuelle vidéo en lecture) ne bouge pas.
            currentPage.index = MediaHolder.index;
            updateChrome(current());
        }
    }

    private void removeCurrentAndContinue() {
        MediaItem cur = current();
        if (cur != null) {
            removeUriAndContinue(cur.uri);
            return;
        }
        if (!MediaHolder.items.isEmpty()) {
            MediaHolder.items.remove(MediaHolder.index);
            if (MediaHolder.index >= MediaHolder.items.size()) {
                MediaHolder.index = Math.max(0, MediaHolder.items.size() - 1);
            }
        }
        if (MediaHolder.items.isEmpty()) finish();
        else {
            buildFilmstrip();
            showCurrent();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_VAULT_TRASH) {
            if (resultCode == RESULT_OK) {
                toast("Mis au coffre");
                String uri = pendingVaultOriginal != null
                        ? pendingVaultOriginal.uri : pendingTrashUri;
                pendingVaultCopy = null;
                pendingVaultOriginal = null;
                pendingTrashUri = null;
                if (uri != null) removeUriAndContinue(uri);
                else removeCurrentAndContinue();
            } else {
                // Refus : on annule la copie, l'original n'a pas bougé.
                if (pendingVaultCopy != null) {
                    MediaItem copy = pendingVaultCopy;
                    new Thread(() -> vault.remove(copy)).start();
                }
                pendingVaultCopy = null;
                pendingVaultOriginal = null;
                toast("Annulé : la photo reste dans la galerie");
            }
            return;
        }
        if (requestCode == REQ_TRASH || requestCode == REQ_DELETE) {
            if (resultCode == RESULT_OK) {
                toast(pendingMoveOriginal ? "Déplacé" : "Fait");
                pendingMoveOriginal = false;
                String uri = pendingTrashUri;
                pendingTrashUri = null;
                if (uri != null) removeUriAndContinue(uri);
                else removeCurrentAndContinue();
            } else {
                pendingMoveOriginal = false;
                pendingTrashUri = null;
                toast("Opération annulée");
            }
        }
    }

    @Override
    public void onBackPressed() {
        if (menuCard != null || infoSheet != null) {
            closeOverlays();
        } else if (immersive) {
            toggleImmersive();
        } else if (!uiVisible) {
            setUiVisible(true);
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        openingEditor = false;
        if (resumedOnce && AppLockLogic.expired(store.appLock(),
                store.hasPin(), store.backgroundAt(),
                System.currentTimeMillis())) {
            finish();
            return;
        }
        // Retour de l'éditeur : recharger l'image (copie ou remplacement).
        // Pas au premier affichage, jamais pour une vidéo (position gardée).
        if (!resumedOnce) {
            resumedOnce = true;
            return;
        }
        MediaItem cur = current();
        boolean fromEditor = returningFromEditor;
        returningFromEditor = false;
        if (content != null && cur != null
                && (fromEditor || currentPage == null
                || currentPage.index != MediaHolder.index
                || (cur.isVideo && videoView == null))) {
            // Recharger seulement au retour de l'éditeur (copie ou
            // remplacement) ou si l'écran ne correspond plus à
            // l'index. Partage, Lens, arrière-plan… : zoom, bande de
            // miniatures et position restent exactement en place.
            showCurrent();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        // Ne pas end() l'animation : cela déclenchait finishSettle,
        // donc reconstruction d'écran et redémarrage vidéo en pleine
        // pause (0.4.2). Annuler proprement et recentrer.
        if (pageAnimator != null) {
            pageAnimator.removeAllListeners();
            pageAnimator.removeAllUpdateListeners();
            pageAnimator.cancel();
            pageAnimator = null;
        }
        pageAnimating = false;
        pageDragging = false;
        if (dismissAnimator != null) {
            dismissAnimator.removeAllListeners();
            dismissAnimator.removeAllUpdateListeners();
            dismissAnimator.cancel();
            dismissAnimator = null;
        }
        dismissAnimating = false;
        dismissDragging = false;
        dismissOffset = 0f;
        wasVideoPlayingBeforeDismiss = false;
        resetDismissVisuals();
        unfreezeVideoPoster();
        removeNeighborPage();
        pageOffset = 0f;
        if (currentPage != null) currentPage.root.setTranslationX(0f);
        // backgroundAt : voir PixelleApplication (0.7.1, lot 1).
        saveVideoPosition();
        if (videoView != null && videoPlaying) {
            safePause();
            updatePlayIcon();
        }
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        ThumbLoader.get(this).trimMemory(level);
    }

    @Override
    protected void onDestroy() {
        if (transitionAnimator != null) {
            transitionAnimator.removeAllListeners();
            transitionAnimator.removeAllUpdateListeners();
            transitionAnimator.cancel();
            transitionAnimator = null;
        }
        if (dismissAnimator != null) {
            dismissAnimator.removeAllListeners();
            dismissAnimator.removeAllUpdateListeners();
            dismissAnimator.cancel();
            dismissAnimator = null;
        }
        if (pageAnimator != null) {
            pageAnimator.removeAllListeners();
            pageAnimator.removeAllUpdateListeners();
            pageAnimator.cancel();
            pageAnimator = null;
        }
        recycleVideoVelocityTracker();
        stopVideo();
        super.onDestroy();
    }

    /**
     * La photo grandit depuis sa cellule (0.5.0), refaite fluide en
     * 0.7.8. Avant : LayoutParams modifiés à chaque image, donc
     * relayout complet de la racine (chrome + bande 81 miniatures)
     * 60 fois par seconde, overlay posé après le premier dessin
     * par-dessus la photo déjà pleine et l'interface visible :
     * saccades, double image, en-tête superposé, miniature déformée.
     * Maintenant : overlay plein écran en place dès onCreate avec la
     * miniature déjà en cache, une seule vue redessinée par image
     * (rectangles source/destination interpolés, recadrage sans
     * déformation), fond noir en fondu, photo et interface révélées
     * seulement à l'arrivée.
     */
    private void playOpenTransition() {
        MediaItem item = current();
        float[] rect = MediaHolder.sourceRect;
        int width = displayWidth();
        int height = displayHeight();
        float[] from = rect == null ? null : rect.clone();
        float[] to = item == null ? null
                : TransitionLogic.fitRect(item.width, item.height,
                        width, height);
        if (item == null || from == null || to == null
                || !TransitionLogic.isUsableRect(from, width, height)) {
            cancelOpenTransition();
            return;
        }
        transitionOverlay = new TransitionOverlayView(this);
        transitionOverlay.setFromTo(from, to, dp(14), 0f);
        transitionOverlay.setProgress(0f);
        transitionOverlay.setClickable(true);
        loadTransitionBitmap(item, transitionOverlay);
        root.addView(transitionOverlay, matchParent());
        transitionRunning = true;
        // Démarrer à la première image dessinée, overlay déjà en
        // place : aucun saut entre galerie et visionneuse.
        root.post(() -> {
            if (isFinishing() || transitionOverlay == null) return;
            animateTransition(true, 280, () -> {
                openTransitionPending = false;
                transitionRunning = false;
                removeTransitionViews();
                content.setAlpha(1f);
                revealChrome();
                scheduleFilmstripAndPreload(60);
            });
        });
    }

    private void cancelOpenTransition() {
        openTransitionPending = false;
        transitionRunning = false;
        removeTransitionViews();
        if (content != null) content.setAlpha(1f);
        if (header != null) header.setAlpha(1f);
        if (filmstripScroll != null) filmstripScroll.setAlpha(1f);
        if (actionBar != null) actionBar.setAlpha(1f);
        scheduleFilmstripAndPreload(60);
    }

    private void removeTransitionViews() {
        if (transitionOverlay != null && root != null) {
            root.removeView(transitionOverlay);
        }
        transitionOverlay = null;
        if (transitionBackdrop != null) {
            transitionBackdrop.setVisibility(View.GONE);
            transitionBackdrop.setAlpha(1f);
        }
    }

    /** Miniature du cache d'abord, sinon chargement asynchrone. */
    private void loadTransitionBitmap(MediaItem item,
                                      TransitionOverlayView overlay) {
        Bitmap cached = ThumbLoader.get(this).cachedPlaceholder(item.uri);
        if (cached != null) {
            overlay.setImageBitmap(cached);
        } else {
            ThumbLoader.get(this).load(item.uri, overlay, 720);
        }
    }

    /**
     * Une seule animation : progression de l'overlay + fondu du fond
     * noir. Aucun changement de LayoutParams, donc aucun relayout.
     */
    private void animateTransition(boolean opening, long duration,
                                   Runnable end) {
        if (transitionAnimator != null) transitionAnimator.cancel();
        final TransitionOverlayView overlay = transitionOverlay;
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        transitionAnimator = animator;
        animator.setDuration(duration);
        animator.setInterpolator(new DecelerateInterpolator(1.6f));
        animator.addUpdateListener(animation -> {
            float t = (Float) animation.getAnimatedValue();
            if (overlay != null) overlay.setProgress(t);
            if (transitionBackdrop != null) {
                transitionBackdrop.setVisibility(View.VISIBLE);
                transitionBackdrop.setAlpha(opening ? t : 1f - t);
            }
        });
        animator.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled = false;

            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (transitionAnimator == animator) {
                    transitionAnimator = null;
                }
                if (!cancelled) end.run();
            }
        });
        animator.start();
    }

    /** Retour : la photo retourne dans sa cellule si c'est la même. */
    private boolean playCloseTransition() {
        MediaItem item = current();
        float[] rect = MediaHolder.sourceRect;
        if (item == null || rect == null || !animationsEnabled()
                || dismissFinishing || transitionClosing
                || transitionRunning
                || !item.uri.equals(MediaHolder.sourceUri)
                || root == null || root.getWidth() <= 0) return false;
        int[] location = new int[2];
        root.getLocationOnScreen(location);
        float[] to = new float[]{rect[0] - location[0],
                rect[1] - location[1], rect[2], rect[3]};
        if (!TransitionLogic.isUsableRect(to, root.getWidth(),
                root.getHeight())) return false;
        float[] from = TransitionLogic.fitRect(item.width, item.height,
                root.getWidth(), root.getHeight());
        if (from == null) return false;
        transitionClosing = true;
        transitionRunning = true;
        saveVideoPosition();
        safePause();
        // Photo et interface masquées dès le départ : seule la
        // miniature animée reste, le fond noir fond vers la galerie.
        content.setAlpha(0f);
        header.setAlpha(0f);
        filmstripScroll.setAlpha(0f);
        actionBar.setAlpha(0f);
        transitionBackdrop.setVisibility(View.VISIBLE);
        transitionBackdrop.setAlpha(1f);
        transitionOverlay = new TransitionOverlayView(this);
        transitionOverlay.setFromTo(from, to, 0f, dp(14));
        transitionOverlay.setProgress(0f);
        transitionOverlay.setClickable(true);
        loadTransitionBitmap(item, transitionOverlay);
        root.addView(transitionOverlay, matchParent());
        animateTransition(false, 240, () -> {
            transitionAllowFinish = true;
            dismissFinishing = true;
            finish();
        });
        return true;
    }

    @Override
    public void finish() {
        if (!transitionAllowFinish && playCloseTransition()) return;
        super.finish();
        if (dismissFinishing) {
            // Le geste ou la transition a déjà animé la sortie :
            // pas de fondu système par-dessus.
            overridePendingTransition(0, 0);
        } else if (animationsEnabled()) {
            overridePendingTransition(android.R.anim.fade_in,
                    android.R.anim.fade_out);
        }
    }

    /**
     * Overlay de transition : dessine la miniature dans le rectangle
     * interpolé, recadrée au ratio du rectangle (cellule carrée ->
     * photo entière) sans jamais déformer l'image. Plein écran,
     * taille fixe : chaque image ne redessine que cette vue.
     */
    private static final class TransitionOverlayView extends ImageView {
        private final Paint paint = new Paint(
                Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Path clipPath = new Path();
        private final RectF dst = new RectF();
        private final android.graphics.Rect src =
                new android.graphics.Rect();
        private float[] from;
        private float[] to;
        private float radiusFrom;
        private float radiusTo;
        private float progress;

        TransitionOverlayView(android.content.Context context) {
            super(context);
            setScaleType(ScaleType.FIT_XY);
            setLayerType(LAYER_TYPE_HARDWARE, null);
        }

        void setFromTo(float[] from, float[] to,
                       float radiusFrom, float radiusTo) {
            this.from = from;
            this.to = to;
            this.radiusFrom = radiusFrom;
            this.radiusTo = radiusTo;
        }

        void setProgress(float progress) {
            this.progress = TransitionLogic.clamp01(progress);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            Bitmap bitmap = null;
            if (getDrawable() instanceof BitmapDrawable) {
                bitmap = ((BitmapDrawable) getDrawable()).getBitmap();
            }
            if (bitmap == null || bitmap.isRecycled()
                    || from == null || to == null) return;
            float t = TransitionLogic.easeOut(progress);
            float[] rect = TransitionLogic.lerpRect(from, to, t);
            if (rect == null) return;
            dst.set(rect[0], rect[1], rect[0] + rect[2],
                    rect[1] + rect[3]);
            float[] crop = TransitionLogic.cropRect(
                    bitmap.getWidth(), bitmap.getHeight(),
                    TransitionLogic.aspectOf(rect));
            if (crop == null) return;
            src.set(Math.round(crop[0]), Math.round(crop[1]),
                    Math.round(crop[0] + crop[2]),
                    Math.round(crop[1] + crop[3]));
            float radius = TransitionLogic.lerp(radiusFrom, radiusTo, t);
            canvas.save();
            if (radius > 0.5f) {
                clipPath.reset();
                clipPath.addRoundRect(dst, radius, radius,
                        Path.Direction.CW);
                canvas.clipPath(clipPath);
            }
            canvas.drawBitmap(bitmap, src, dst, paint);
            canvas.restore();
        }
    }

    // ---- Petits utilitaires -----------------------------------------------------------

    private LinearLayout row() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    private LinearLayout.LayoutParams weight(float weight) {
        return new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, weight);
    }

    private TextView text(String value, int sizeSp, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sizeSp);
        view.setTextColor(color);
        if (bold) view.setTypeface(null, android.graphics.Typeface.BOLD);
        return view;
    }

    private GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp));
        return drawable;
    }

    private GradientDrawable roundedTop(int color, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        float r = dp(radiusDp);
        drawable.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        return drawable;
    }

    private void clipRounded(View view, int radiusDp) {
        view.setClipToOutline(true);
        view.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(),
                        dp(radiusDp));
            }
        });
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /** Plus d'encart flottant : succès visibles dans l'écran, erreurs en encadré. */
    private void toast(String message) {
        NiceDialog.feedback(this, message);
    }
}
