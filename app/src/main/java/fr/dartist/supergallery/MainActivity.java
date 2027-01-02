package fr.dartist.supergallery;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.CancellationSignal;
import android.text.InputType;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.TextureView;
import android.view.WindowManager;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.OvershootInterpolator;
import android.view.VelocityTracker;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.AbsListView;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.InputStream;
import java.nio.channels.FileChannel;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.Calendar;

/**
 * Écran principal 0.3.0 : Photos groupées par jour, Albums en cartes,
 * Recherche, Réglages en sections et Super Delete (swipe-and-clean),
 * navigation basse flottante. Interface sombre par défaut, accent violet,
 * tout débloqué, aucun bouton « Pro ».
 */
public class MainActivity extends Activity {

    private static final int REQ_PERMISSIONS = 1;
    private static final int REQ_TRASH = 2;
    private static final int REQ_DELETE = 3;
    private static final int REQ_CLEAN_TRASH = 4;
    private static final int REQ_VAULT_TRASH = 5;
    private static final int REQ_MEDIA_LOCATION = 8;
    private static final int REQ_VAULT_EXPORT = 9;
    private static final int REQ_VAULT_IMPORT = 10;
    private static final int REQ_EPHEMERAL_FOLDER = 11;
    private static final int REQ_EPHEMERAL_TRASH = 12;
    private static final int REQ_POST_NOTIFICATIONS = 13;

    private static final int SCR_PHOTOS = 0;
    private static final int SCR_ALBUMS = 1;
    private static final int SCR_SEARCH = 2;
    private static final int SCR_SETTINGS = 3;
    private static final int SCR_LIST = 4;
    private static final int SCR_CLEAN = 5;
    private static final int SCR_SESSION = 6;
    private static final int SCR_REVIEW = 7;
    private static final int SCR_GROUPS = 8;
    private static final int SCR_VAULT = 9;
    private static final int SCR_EPHEMERAL = 10;

    private static final int LIST_FAVORITES = 0;
    private static final int LIST_VIDEOS = 1;
    private static final int LIST_TRASH = 2;
    private static final int LIST_ALBUM = 3;
    private static final int LIST_AI = 4;
    private static final int LIST_CUSTOM = 5;

    private static final int RED = 0xFFFF4040;
    private static final int GREEN = 0xFF00A651;
    private static final int PINK = 0xFFFF4D8D;

    private Store store;
    private EphemeralStore ephemeral;
    private int ephemeralTab = 0; // 0 accueil, 1 programmées, 2 grille, 3 collections, 4 réglages
    private int ephemeralFilter = EphemeralLogic.FILTER_ALL;
    private String ephemeralQuery = "";
    private String ephemeralCollection = null;
    private final Set<String> ephemeralSelection = new LinkedHashSet<>();
    private List<MediaItem> pendingEphemeralTrash = new ArrayList<>();
    private boolean ephemeralSession = false;
    private boolean ocrRunning = false;
    private final boolean[] ocrCancelled = {false};
    private Theme theme;
    private VaultStore vault;
    private AiIndex aiIndex;
    private SmartCleanIndex smartIndex;
    private GeoIndex geoIndex;
    private List<MediaItem> customListItems = new ArrayList<>();
    private String customListTitle = "";
    private volatile boolean geoRunning = false;
    private volatile boolean geoCancelled = false;
    private int geoDone = 0;
    private int geoTotal = 0;
    private boolean vaultUnlocked = false;
    private char[] pendingExportPassword = null;
    private boolean vaultMigrationRunning = false;
    private boolean appUnlocked = false;
    private FrameLayout lockOverlay = null;
    private FrameLayout appRoot = null;
    private boolean expectingVaultReturn = false;
    private final Set<String> vaultSelection = new LinkedHashSet<>();
    private int scanGeneration = 0;
    // Position de défilement conservée après chaque action (0.4.5).
    private final ScrollKeeper scrollKeeper = new ScrollKeeper();
    private GridView searchGrid;
    private GridView vaultGrid;
    private GridView reviewGrid;
    private String vaultAnchorUri = null;
    private int[] vaultSavedPos = null;
    private List<MediaItem> pendingVaultCopies = new ArrayList<>();
    private List<MediaItem> pendingVaultOriginals = new ArrayList<>();
    private int aiCategory = 0;
    private volatile boolean aiRunning = false;
    private volatile boolean aiCancelled = false;
    private int aiDone = 0;
    private int aiTotal = 0;
    private boolean scanning = false;
    private int scanPercent = 0;
    private String scanThumbUri = null;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private List<MediaItem> allMedia = new ArrayList<>();
    private List<MediaItem> trashedMedia = new ArrayList<>();
    private List<MediaStoreHelper.Album> albums = new ArrayList<>();
    private boolean dataLoaded = false;
    // Pagination (0.3.1) : première page immédiate, suivantes au
    // défilement ; métadonnées complètes seulement à la demande
    // (albums, recherche, Super Delete, tris non-date).
    private volatile boolean fullLoaded = false;
    private boolean openingViewer = false;
    private final Runnable deferredReload = this::loadMedia;
    private boolean loadingPage = false;
    private boolean hasMorePages = true;

    private int screen = SCR_PHOTOS;
    private int listMode = LIST_FAVORITES;
    private String currentAlbumId = null;
    private String currentAlbumName = null;
    private String pickingCoverForAlbumId = null;
    private String pendingNewAlbum = null;
    private String albumQuery = "";
    private String searchQuery = "";
    private final Set<String> selection = new LinkedHashSet<>();
    private List<MediaItem> pendingMoveOriginals = null;
    private boolean permissionAsked = false;

    // Listes affichées (adaptateurs).
    private List<Object> photoRows = new ArrayList<>(); // DayGroup ou List<MediaItem>
    // Défilement rapide glissable Photos (0.7.2) : fraction du rail
    // en cours / en attente du chargement complet des métadonnées.
    private double photosFastFraction = -1;
    private long[] photosDatesCache;
    private List<MediaItem> photosDatesCacheSource;
    private List<int[]> photosYearTicksCache;
    private long[] photosYearTicksSource;
    private Map<String, String> placeNameByUri;
    private Map<String, String> placeSearchByUri;
    private int placeNameCacheSize = -1;
    private List<MediaItem> displayedPhotos = new ArrayList<>();
    private List<MediaStoreHelper.Album> displayedAlbums = new ArrayList<>();
    private List<MediaItem> displayedList = new ArrayList<>();
    private List<MediaItem> displayedSearch = new ArrayList<>();

    // Super Delete.
    private SwipeSession session = null;
    private String sessionTitle = "";
    private final Map<String, Boolean> sessionPrevFavorite = new HashMap<>();
    private final Map<String, Boolean> sessionPrevDone = new HashMap<>();
    private List<MediaItem> reviewItems = new ArrayList<>();
    private final Set<String> reviewKept = new HashSet<>();
    private boolean reviewFromSession = false;
    private List<List<MediaItem>> groups = new ArrayList<>();
    private String groupsTitle = "";
    private boolean groupsAreDuplicates = true;
    private boolean groupsBurst = false;
    private volatile boolean scanCancelled = false;

    // Mise à jour directe : une proposition par session.
    private static boolean updatePromptHandledThisSession = false;
    private File pendingInstallFile = null;

    // Vues.
    private FrameLayout screensBox;
    private final Map<Integer, View> screenViews = new HashMap<>();
    private LinearLayout navPill;
    private FrameLayout trashFab;
    private LinearLayout bottomGroup;
    private FrameLayout bottomBar;
    private View navVeil;
    private TextView greetingPill;
    private View navIndicator;
    private LinearLayout loadingPill;
    private boolean greetingShown = false;
    private boolean fullLoadRequested = false;
    private boolean reloadRequested = false;
    private boolean decisionInFlight = false;
    // Vidéo dans la carte swipe-and-clean (0.5.2) : un seul lecteur,
    // muet, en boucle, libéré à chaque décision/sortie.
    private MediaPlayer swipePlayer = null;
    private TextureView swipeTexture = null;
    private TextView swipePlayBadge = null;
    private String swipeVideoUri = null;
    private boolean swipeVideoUserPaused = false;
    private boolean swipeVideoPrepared = false;
    private int swipeVideoGen = 0;
    private int swipeVideoRotation = 0;
    private int swipeVideoCodedW = 0;
    private int swipeVideoCodedH = 0;
    // Son + lecteur de la carte vidéo (0.7.7).
    private IconView swipeSoundIcon = null;
    private View swipeSeekView = null;
    private TextView swipeTimeText = null;
    private long swipeDurationMs = 0;
    private float swipeSeekFraction = 0f;
    private boolean swipeScrubbing = false;
    private boolean swipeWasPlayingBeforeScrub = false;
    private AudioFocusRequest swipeAudioFocus = null;
    private final Runnable swipeProgressTick = new Runnable() {
        @Override public void run() {
            if (swipePlayer == null || !swipeVideoPrepared) return;
            updateSwipeVideoControls();
            handler.postDelayed(this, 250);
        }
    };
    private boolean activityResumed = false;
    private int lastScreenForAnim = SCR_PHOTOS;
    private final IconView[] navIcons = new IconView[4];
    private final FrameLayout[] navSlots = new FrameLayout[4];
    private LinearLayout selectionBar;
    private boolean selectionPanelWasVisible = false;
    // Panneau de sélection mis à jour sans reconstruction pendant le
    // glisser (0.7.10) : signature de structure + vues de compteur
    // modifiées en place. Avant, chaque cellule traversée
    // reconstruisait tout le panneau (icônes comprises) et
    // collageSelection() balayait toute la bibliothèque par élément
    // sélectionné : le geste saturait le fil principal.
    private String selectionBarSignature = null;
    private TextView selectionCountView = null;
    private Button selectionCollageButton = null;
    private List<MediaItem> mediaByUriSource = null;
    private int mediaByUriSize = -1;
    private final java.util.Map<String, MediaItem> mediaByUri =
            new java.util.HashMap<>();
    private BaseAdapter vaultAdapter;
    private TextView vaultSubtitle;
    private List<MediaItem> currentVaultItems = new ArrayList<>();
    // Glisser pour sélectionner une plage après appui long (0.4.3).
    private int dragAnchorIndex = -1;
    private int dragLastIndex = -1;
    private boolean dragSelect = true;
    private boolean dragVault = false;
    private List<MediaItem> dragContext = null;
    private Set<String> dragBaseSelection = null;
    // Défilement automatique pendant le glisser (0.7.9) : doigt près
    // du bord haut/bas de la grille = défilement continu, sélection
    // qui suit les cellules traversées, arrêt au centre/relâcher.
    private AbsListView dragScrollView = null;
    private View dragSourceView = null;
    private float dragFingerRawX = 0f;
    private float dragFingerRawY = 0f;
    private final Runnable dragAutoScroll = new Runnable() {
        @Override public void run() {
            if (dragAnchorIndex < 0 || dragScrollView == null) return;
            int velocity = dragVelocity();
            if (velocity == 0) return;
            // Pagination Photos : adopter la liste reconstruite
            // seulement si l'ancre y désigne toujours le même
            // élément (indices stables), sinon garder l'ancien
            // contexte plutôt que sélectionner au hasard.
            adoptPhotosContextIfSafe();
            if (dragScrollView == photosList && !dragVault
                    && velocity > 0 && hasMorePages && !fullLoaded
                    && photosList.getLastVisiblePosition()
                            >= photosList.getCount() - 16) {
                loadNextPage();
            }
            // scrollListBy : positif = vers les éléments suivants,
            // négatif = vers les précédents (signe vérifié dans le
            // code source Android). Aux extrémités, ne pas boucler
            // pour rien, sauf pagination en cours qui peut encore
            // apporter des pages.
            if (dragScrollView.canScrollList(velocity)) {
                dragScrollView.scrollListBy(velocity);
            } else if (!(velocity > 0 && hasMorePages && !fullLoaded)) {
                applyDragSelectionAt(dragScrollView,
                        dragFingerRawX, dragFingerRawY);
                return;
            }
            applyDragSelectionAt(dragScrollView,
                    dragFingerRawX, dragFingerRawY);
            handler.postDelayed(this, 16);
        }
    };

    /** État d'une cellule recyclée : animation de coche + cible du glisser. */
    private static final class CellTag {
        String uri;
        boolean selected;
        List<MediaItem> context;
        int index;
        boolean vault;
    }
    private LinearLayout emptyState;
    private TextView emptyTitle;
    private TextView emptyText;
    private Button emptyButton;
    private ListView photosList;
    private GridView albumsGrid;
    private GridView listGrid;
    private TextView listTitle;
    private TextView listSubtitle;
    private PhotosAdapter photosAdapter;
    private AlbumsAdapter albumsAdapter;
    private CellsAdapter listAdapter;
    private CellsAdapter searchAdapter;
    private int topInset = 0;
    private int bottomInset = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        CrashLog.install(this);
        store = new Store(this);
        ephemeral = new EphemeralStore(this);
        theme = Theme.from(this, store);
        vault = new VaultStore(this);
        aiIndex = new AiIndex(this);
        smartIndex = new SmartCleanIndex(this);
        geoIndex = new GeoIndex(this);
        if (store.placesEnabled()) CityNames.preload(this);
        if (store.hideInRecents()) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        }
        if (savedInstanceState != null) {
            screen = savedInstanceState.getInt("screen", SCR_PHOTOS);
            listMode = savedInstanceState.getInt("listMode", LIST_FAVORITES);
            currentAlbumId = savedInstanceState.getString("albumId");
            currentAlbumName = savedInstanceState.getString("albumName");
            if (screen == SCR_SESSION || screen == SCR_REVIEW || screen == SCR_GROUPS) {
                screen = SCR_CLEAN;
            }
            scrollKeeper.restoreFrom(savedInstanceState, "scrollPositions");
        }
        buildUi();
        handleEphemeralIntent(getIntent());
        if (ephemeral.enabled()) {
            ScreenshotWatcherService.start(this);
            EphemeralEngine.processDue(this);
        }
        if (store.appLock() && store.hasPin()) {
            showAppLock();
        } else {
            appUnlocked = true;
            PixelleApplication.sessionUnlocked = true;
            checkForUpdateOnOpen();
        }
        if (hasAnyMediaPermission()) {
            loadMedia();
        } else {
            requestMediaPermissions();
            refresh();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleEphemeralIntent(intent);
    }

    /** Notification Captures éphémères : ouvrir le bon onglet. */
    private void handleEphemeralIntent(Intent intent) {
        if (intent == null || !intent.hasExtra(EphemeralEngine.EXTRA_OPEN_TAB)) {
            return;
        }
        ephemeralTab = Math.max(0, Math.min(4,
                intent.getIntExtra(EphemeralEngine.EXTRA_OPEN_TAB, 0)));
        showScreen(SCR_EPHEMERAL, true);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("screen", screen);
        outState.putInt("listMode", listMode);
        outState.putString("albumId", currentAlbumId);
        outState.putString("albumName", currentAlbumName);
        scrollKeeper.saveTo(outState, "scrollPositions");
    }

    @Override
    protected void onResume() {
        super.onResume();
        activityResumed = true;
        openingViewer = false;
        if (appUnlocked && AppLockLogic.expired(store.appLock(),
                store.hasPin(), store.backgroundAt(),
                System.currentTimeMillis())) {
            appUnlocked = false;
            PixelleApplication.sessionUnlocked = false;
            vaultUnlocked = false;
            showAppLock();
        }
        if (expectingVaultReturn) {
            expectingVaultReturn = false;
            vaultUnlocked = true;
            if (screen == SCR_VAULT) showScreen(SCR_VAULT, false);
        } else if (screen == SCR_VAULT && !vaultUnlocked) {
            showScreen(SCR_SEARCH, true);
        }
        if (pendingInstallFile != null && canInstallPackages()) {
            File apk = pendingInstallFile;
            pendingInstallFile = null;
            launchInstaller(apk);
        }
        scrollKeeper.restoreAll();
        if (screen == SCR_SESSION && swipePlayer != null
                && swipeVideoPrepared && !swipeVideoUserPaused
                && !decisionInFlight) {
            try {
                swipePlayer.start();
                applySwipeSound();
                handler.removeCallbacks(swipeProgressTick);
                handler.post(swipeProgressTick);
            } catch (Exception ignored) { }
        }
        if (hasAnyMediaPermission() && !dataLoaded) {
            loadMedia();
        } else if (dataLoaded && screen != SCR_SESSION
                && screen != SCR_REVIEW && screen != SCR_GROUPS) {
            // Retour caméra/visionneuse/éditeur/arrière-plan : relire
            // MediaStore en arrière-plan, sinon nouvelle photo, copie
            // éditée, renommage ou suppression externe restent invisibles
            // jusqu'au redémarrage. Différé de 700 ms (0.7.8) : la
            // reconstruction de la grille ne saccade plus la fin de la
            // transition de retour, l'affichage reste en place.
            handler.removeCallbacks(deferredReload);
            handler.postDelayed(deferredReload, 700);
        }
    }

    /**
     * Glisser de sélection capté à l'activité (0.7.11). Retour
     * terrain sur la 0.7.10 : appui long sélectionne une photo,
     * puis glisser ne sélectionne rien d'autre, il faut toucher
     * chaque photo. Le chemin 0.7.10 dépendait de la cellule
     * d'origine restant la cible tactile du geste et de
     * l'AbsListView n'interceptant pas les MOVE : une
     * interception envoie un CANCEL à la cellule, qui terminait
     * le glisser, et plus aucun MOVE ne sélectionnait. Ici,
     * chaque événement du geste passe d'abord par l'activité,
     * avant toute vue : tant qu'un glisser est actif, MOVE est
     * traité et consommé ici, aucune interception ni aucun
     * CANCEL de parent ne peut le couper. Hors glisser, tout
     * passe inchangé (tap, appui long, défilement, pincement).
     */
    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (dragAnchorIndex >= 0) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN
                    || action == MotionEvent.ACTION_POINTER_DOWN
                    || event.getPointerCount() > 1) {
                // Nouveau geste ou pincement : le glisser se
                // termine, l'événement suit son chemin normal.
                endDragSelection();
            } else if (action == MotionEvent.ACTION_MOVE) {
                dragFingerRawX = event.getRawX();
                dragFingerRawY = event.getRawY();
                if (dragScrollView != null) {
                    applyDragSelectionAt(dragScrollView,
                            dragFingerRawX, dragFingerRawY);
                }
                updateDragAutoScroll();
                return true;
            } else if (action == MotionEvent.ACTION_UP
                    || action == MotionEvent.ACTION_CANCEL) {
                if (action == MotionEvent.ACTION_UP
                        && dragScrollView != null) {
                    dragFingerRawX = event.getRawX();
                    dragFingerRawY = event.getRawY();
                    applyDragSelectionAt(dragScrollView,
                            dragFingerRawX, dragFingerRawY);
                }
                endDragSelection();
                // CANCEL de politesse vers la cible d'origine :
                // états pressé/appui long et mode tactile de la
                // grille sont remis à zéro, aucun clic ne part.
                MotionEvent cancel = MotionEvent.obtain(event);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel);
                cancel.recycle();
                return true;
            }
        }
        return super.dispatchTouchEvent(event);
    }

    @Override
    protected void onPause() {
        super.onPause();
        activityResumed = false;
        if (swipePlayer != null) {
            try {
                if (swipePlayer.isPlaying()) swipePlayer.pause();
            } catch (Exception ignored) { }
        }
        handler.removeCallbacks(swipeProgressTick);
        abandonSwipeAudioFocus();
        scrollKeeper.captureAll();
        endDragSelection();
        // backgroundAt est écrit par PixelleApplication quand plus
        // aucune activité n'est visible (0.7.1, lot 1) : ouvrir la
        // visionneuse ou un éditeur ne compte plus comme arrière-plan.
        // Verrouillage auto du coffre à la sortie de l'application.
        // Retour interne (visionneuse du coffre) : expectingVaultReturn.
        if (!expectingVaultReturn) vaultUnlocked = false;
    }

    @Override
    public void onConfigurationChanged(
            android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // Rotation sans recréation : les vues restent, on ré-ancre
        // quand même après le nouveau layout.
        scrollKeeper.captureAll();
        scrollKeeper.restoreAll();
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        ThumbLoader.get(this).trimMemory(level);
    }

    private boolean animationsEnabled() {
        try {
            return Settings.Global.getFloat(getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f;
        } catch (Exception e) {
            return true;
        }
    }

    private boolean openViewer() {
        return openViewer(null);
    }

    /** Ouvre la visionneuse ; la photo grandit depuis sa cellule (0.5.0). */
    private boolean openViewer(View cell) {
        if (openingViewer) return false; // double tap : une seule visionneuse
        int index = PerfLogic.clampIndex(MediaHolder.index,
                MediaHolder.items.size());
        if (index < 0) return false;
        MediaHolder.index = index;
        CrashLog.setContext("visionneuse (ouverture)",
                MediaHolder.items.get(index));
        openingViewer = true;
        MediaHolder.sourceRect = null;
        MediaHolder.sourceUri = null;
        if (cell != null && animationsEnabled() && cell.getWidth() > 0) {
            int[] location = new int[2];
            cell.getLocationOnScreen(location);
            MediaHolder.sourceRect = new float[]{location[0], location[1],
                    cell.getWidth(), cell.getHeight()};
            MediaHolder.sourceUri = MediaHolder.items.get(index).uri;
        }
        try {
            startActivity(new Intent(this, ViewerActivity.class));
        } catch (Throwable e) {
            openingViewer = false;
            CrashLog.record(this, "visionneuse (ouverture)",
                    "ouverture impossible",
                    e.getClass().getSimpleName());
            toast("Impossible d'ouvrir ce média");
            return false;
        }
        if (MediaHolder.sourceRect != null) {
            overridePendingTransition(0, 0);
        } else if (animationsEnabled()) {
            overridePendingTransition(android.R.anim.fade_in,
                    android.R.anim.fade_out);
        }
        return true;
    }

    // ---- Permissions ------------------------------------------------------
    private String[] neededPermissions() {
        if (Build.VERSION.SDK_INT >= 34) {
            return new String[]{
                    Manifest.permission.READ_MEDIA_IMAGES,
                    Manifest.permission.READ_MEDIA_VIDEO,
                    Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED};
        } else if (Build.VERSION.SDK_INT >= 33) {
            return new String[]{
                    Manifest.permission.READ_MEDIA_IMAGES,
                    Manifest.permission.READ_MEDIA_VIDEO};
        }
        return new String[]{Manifest.permission.READ_EXTERNAL_STORAGE};
    }

    private boolean granted(String permission) {
        return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean hasFullPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            return granted(Manifest.permission.READ_MEDIA_IMAGES)
                    && granted(Manifest.permission.READ_MEDIA_VIDEO);
        }
        return granted(Manifest.permission.READ_EXTERNAL_STORAGE);
    }

    private boolean hasPartialPermission() {
        return Build.VERSION.SDK_INT >= 34
                && granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                && !hasFullPermission();
    }

    private boolean hasAnyMediaPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            return granted(Manifest.permission.READ_MEDIA_IMAGES)
                    || granted(Manifest.permission.READ_MEDIA_VIDEO)
                    || hasPartialPermission();
        }
        return hasFullPermission();
    }

    private void requestMediaPermissions() {
        permissionAsked = true;
        requestPermissions(neededPermissions(), REQ_PERMISSIONS);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_PERMISSIONS) {
            if (hasAnyMediaPermission()) loadMedia();
            refresh();
        } else if (requestCode == REQ_POST_NOTIFICATIONS) {
            if (screen == SCR_EPHEMERAL) showScreen(SCR_EPHEMERAL, false);
        } else if (requestCode == REQ_MEDIA_LOCATION) {
            if (grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startGeoScan();
            } else {
                store.setPlacesEnabled(false);
                toast("Autorisation refusée, lieux désactivés");
                if (screen == SCR_SEARCH) showScreen(SCR_SEARCH, false);
            }
        }
    }

    // ---- Petits helpers d'interface -----------------------------------------
    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(radiusDp));
        bg.setColor(color);
        return bg;
    }

    private TextView text(String value, int sizeSp, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sizeSp);
        view.setTextColor(color);
        if (bold) view.setTypeface(Fonts.bold(this));
        return view;
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout row() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout.LayoutParams weight(float w) {
        return new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, w);
    }

    /** Coins arrondis découpés (cartes albums, cartes de tri). */
    private void clipRounded(View view, int radiusDp) {
        final int radius = dp(radiusDp);
        view.setClipToOutline(true);
        view.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline outline) {
                outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius);
            }
        });
    }

    /** Bouton rond avec icône dessinée. */
    private FrameLayout circleButton(int icon, int iconColor, int bgColor, int sizeDp,
                                     View.OnClickListener listener) {
        FrameLayout button = new FrameLayout(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(bgColor);
        button.setBackground(bg);
        IconView iconView = new IconView(this, icon, iconColor);
        int iconSize = dp(Math.round(sizeDp * 0.52f));
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(iconSize, iconSize);
        params.gravity = Gravity.CENTER;
        button.addView(iconView, params);
        button.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        button.setOnClickListener(listener);
        return button;
    }

    private Button pillButton(String label, int bgColor, int textColor,
                              View.OnClickListener listener) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextSize(16);
        button.setAllCaps(false);
        button.setTypeface(Fonts.bold(this));
        button.setTextColor(textColor);
        button.setBackground(rounded(bgColor, 30));
        button.setPadding(dp(18), dp(12), dp(18), dp(12));
        button.setOnClickListener(listener);
        return button;
    }

    /** En-tête d'écran : grand titre à gauche, actions à droite. */
    private LinearLayout screenHeader(String title) {
        LinearLayout header = row();
        header.setPadding(dp(20), dp(14), dp(16), dp(10));
        TextView titleView = text(title, 30, theme.text, true);
        titleView.setLayoutParams(weight(1f));
        header.addView(titleView);
        return header;
    }

    /** Plus d'encart flottant : succès visibles dans l'écran, erreurs en encadré. */
    private void toast(String message) {
        NiceDialog.feedback(this, message);
    }

    // ---- Construction générale ---------------------------------------------
    private void buildUi() {
        // Barre de statut assortie au fond, icônes lisibles dans les 2 thèmes.
        getWindow().setStatusBarColor(theme.background);
        getWindow().setNavigationBarColor(theme.background);
        int flags = getWindow().getDecorView().getSystemUiVisibility();
        if (!theme.dark) {
            flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                    | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        getWindow().getDecorView().setSystemUiVisibility(flags);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
        }

        FrameLayout root = new FrameLayout(this);
        appRoot = root;
        root.setBackgroundColor(theme.background);

        screensBox = new FrameLayout(this);
        root.addView(screensBox, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        screenViews.put(SCR_PHOTOS, buildPhotosScreen());
        screenViews.put(SCR_ALBUMS, buildAlbumsScreen());
        screenViews.put(SCR_LIST, buildListScreen());
        for (View view : screenViews.values()) {
            view.setVisibility(View.GONE);
            screensBox.addView(view, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT));
        }

        // État vide / permissions, par-dessus le contenu.
        emptyState = column();
        emptyState.setGravity(Gravity.CENTER);
        emptyState.setPadding(dp(36), dp(36), dp(36), dp(110));
        emptyState.setBackgroundColor(theme.background);
        emptyState.setVisibility(View.GONE);
        emptyTitle = text("", 20, theme.text, true);
        emptyTitle.setGravity(Gravity.CENTER);
        emptyState.addView(emptyTitle);
        emptyText = text("", 14, theme.muted, false);
        emptyText.setGravity(Gravity.CENTER);
        emptyText.setPadding(0, dp(10), 0, dp(20));
        emptyState.addView(emptyText);
        emptyButton = pillButton("Autoriser l'accès", theme.accent, theme.onAccent, null);
        LinearLayout.LayoutParams emptyBtnParams = matchWrap();
        emptyState.addView(emptyButton, emptyBtnParams);
        root.addView(emptyState, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        // Voile dégradé opaque derrière la barre (0.7.1, lot 2) :
        // le contenu qui défile dessous ne reste plus lisible à
        // travers ni autour de la pilule.
        navVeil = new View(this);
        GradientDrawable veilBg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Color.TRANSPARENT,
                        (theme.background & 0x00FFFFFF) | 0xCC000000,
                        theme.background});
        navVeil.setBackground(veilBg);
        FrameLayout.LayoutParams veilParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, dp(132));
        veilParams.gravity = Gravity.BOTTOM;
        root.addView(navVeil, veilParams);
        buildBottomNav(root);
        buildSelectionBar(root);

        // Insets système : aucun texte sous l'heure ni sous la barre gestuelle.
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            topInset = insets.getSystemWindowInsetTop();
            bottomInset = insets.getSystemWindowInsetBottom();
            screensBox.setPadding(0, topInset, 0, 0);
            emptyState.setPadding(dp(36), topInset + dp(36), dp(36), dp(110));
            FrameLayout.LayoutParams barParams =
                    (FrameLayout.LayoutParams) bottomBar.getLayoutParams();
            barParams.bottomMargin = bottomInset + dp(14);
            bottomBar.setLayoutParams(barParams);
            FrameLayout.LayoutParams selParams =
                    (FrameLayout.LayoutParams) selectionBar.getLayoutParams();
            selParams.bottomMargin = bottomInset + dp(14);
            selectionBar.setLayoutParams(selParams);
            return insets;
        });

        setContentView(root);
        showScreen(screen, false);
    }

    private void buildBottomNav(FrameLayout root) {
        // Groupe unique centré : pilule + espace + corbeille, marges
        // gauche/droite égales par construction (CENTER_HORIZONTAL).
        bottomBar = new FrameLayout(this);
        // Halo supprimé (0.7.1, lot 2) : rectangle violacé décalé,
        // coupé net en bas par le clipping du parent.
        bottomGroup = row();
        bottomGroup.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout pillBox = new FrameLayout(this);
        // Pilule opaque nette, centrée en bas (retour 0.4.6).
        // Le verre dépoli 0.5.0 redessinait screensBox dans une
        // couche MATCH_PARENT d'un parent wrap_content : la barre
        // gonflait à tout l'écran, icônes au milieu, galerie
        // floutée par-dessus (capture Pixel du 2027-01-01).
        // Aucun redraw de contenu, aucun flou hors carte de tri.
        pillBox.setBackground(rounded(theme.nav, 36));
        navIndicator = new View(this);
        GradientDrawable indBg = new GradientDrawable();
        indBg.setShape(GradientDrawable.OVAL);
        indBg.setColor(theme.accent);
        navIndicator.setBackground(indBg);
        FrameLayout.LayoutParams indParams =
                new FrameLayout.LayoutParams(dp(58), dp(58));
        indParams.setMargins(dp(8), dp(8), 0, dp(8));
        pillBox.addView(navIndicator, indParams);
        navPill = row();
        navPill.setPadding(dp(8), dp(8), dp(8), dp(8));
        int[] icons = {IconView.PHOTO, IconView.ALBUMS, IconView.SEARCH, IconView.SETTINGS};
        String[] labels = {"Photos", "Albums", "Recherche", "Réglages"};
        for (int i = 0; i < 4; i++) {
            final int target = i;
            FrameLayout slot = new FrameLayout(this);
            slot.setLayoutParams(new LinearLayout.LayoutParams(dp(58), dp(58)));
            slot.setContentDescription(labels[i]);
            IconView icon = new IconView(this, icons[i], theme.muted);
            FrameLayout.LayoutParams iconParams =
                    new FrameLayout.LayoutParams(dp(27), dp(27));
            iconParams.gravity = Gravity.CENTER;
            slot.addView(icon, iconParams);
            slot.setOnClickListener(v -> {
                clearSelectionQuietly();
                pendingNewAlbum = null;
                pickingCoverForAlbumId = null;
                showScreen(target, true);
            });
            navIcons[i] = icon;
            navSlots[i] = slot;
            navPill.addView(slot);
        }
        pillBox.addView(navPill);
        bottomGroup.addView(pillBox);
        View spacer = new View(this);
        bottomGroup.addView(spacer, new LinearLayout.LayoutParams(dp(12), 1));
        trashFab = circleButton(IconView.SUPER_DELETE, 0xFFB388FF,
                theme.nav, 62,
                v -> {
                    clearSelectionQuietly();
                    pendingNewAlbum = null;
                    pickingCoverForAlbumId = null;
                    showScreen(SCR_CLEAN, true);
                });
        trashFab.setContentDescription("Super Delete");
        bottomGroup.addView(trashFab,
                new LinearLayout.LayoutParams(dp(62), dp(62)));
        FrameLayout.LayoutParams groupParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT);
        groupParams.gravity = Gravity.CENTER;
        bottomBar.addView(bottomGroup, groupParams);

        // Salutation qui se morphose en navigation (2e vidéo), sans
        // aucun message « Pro » : tout est déjà débloqué. Le texte
        // définitif alterne à chaque ouverture (0.7.9, voir
        // playGreeting) ; ici un salut simple en attendant les
        // données déjà en mémoire/cache.
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        greetingPill = text(GreetingLogic.salute(hour), 17,
                Color.WHITE, true);
        greetingPill.setGravity(Gravity.CENTER);
        greetingPill.setMaxLines(2);
        greetingPill.setPadding(dp(18), 0, dp(18), 0);
        greetingPill.setBackground(rounded(theme.accent, 36));
        greetingPill.setVisibility(View.GONE);
        FrameLayout.LayoutParams greetParams = new FrameLayout.LayoutParams(
                dp(322), dp(74));
        greetParams.gravity = Gravity.CENTER;
        bottomBar.addView(greetingPill, greetParams);

        FrameLayout.LayoutParams barParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT);
        barParams.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        barParams.bottomMargin = dp(14);
        root.addView(bottomBar, barParams);

        // Chargement : fleur violette qui tourne + « Chargement… »,
        // non bloquant, disparaît à la première page.
        loadingPill = row();
        loadingPill.setBackground(rounded(theme.card, 28));
        loadingPill.setPadding(dp(18), dp(12), dp(18), dp(12));
        IconView flower = new IconView(this, IconView.SPARKLES, theme.accent);
        loadingPill.addView(flower, new LinearLayout.LayoutParams(dp(24), dp(24)));
        TextView loadingText = text("  Chargement…", 15, theme.text, false);
        loadingPill.addView(loadingText);
        loadingPill.setVisibility(View.GONE);
        FrameLayout.LayoutParams loadParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT);
        loadParams.gravity = Gravity.CENTER;
        root.addView(loadingPill, loadParams);
        if (animationsEnabled()) {
            flower.animate().rotation(360f).setDuration(900)
                    .setInterpolator(new android.view.animation.LinearInterpolator())
                    .withEndAction(() -> {
                        if (loadingPill.getVisibility() == View.VISIBLE) {
                            flower.setRotation(0f);
                            flower.animate().rotation(360f).setDuration(900)
                                    .setInterpolator(new android.view.animation
                                            .LinearInterpolator()).start();
                        }
                    }).start();
        }
    }

    /**
     * Morphose salutation → navigation, courte et non bloquante.
     * Texte en alternance à chaque ouverture (0.7.9) : salut selon
     * l'heure, souvenirs du jour, lieu récent, nombre de souvenirs,
     * phrase courte, en rotation sans répéter la précédente. Que
     * des données déjà en mémoire ou en cache (première page,
     * index des lieux, cache rempli lors d'un chargement complet
     * précédent) : aucun scan, aucun retard d'ouverture, variante
     * sans donnée sautée.
     */
    private void playGreeting() {
        if (greetingShown || greetingPill == null) return;
        greetingShown = true;
        if (!animationsEnabled()) return;
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        int memories = store.greetingMemoriesCount(dayStamp(0));
        String place = recentPlaceLabel();
        long total = fullLoaded ? allMedia.size()
                : store.greetingTotalCount();
        boolean[] available = new boolean[GreetingLogic.VARIANT_COUNT];
        available[GreetingLogic.TIME] = true;
        available[GreetingLogic.MEMORIES] = memories > 0;
        available[GreetingLogic.PLACE] = place != null;
        available[GreetingLogic.COUNT] = total > 0;
        available[GreetingLogic.SHORT] = true;
        int variant = GreetingLogic.choose(
                store.greetingLastVariant(), available);
        store.setGreetingLastVariant(variant);
        String message = GreetingLogic.message(
                variant, hour, memories, place, total);
        greetingPill.setText(message);
        greetingPill.setTextSize(message.length() > 36 ? 14
                : message.length() > 27 ? 15 : 17);
        greetingPill.setVisibility(View.VISIBLE);
        greetingPill.setAlpha(0f);
        greetingPill.setScaleX(0.92f);
        greetingPill.setScaleY(0.92f);
        bottomGroup.setAlpha(0f);
        greetingPill.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(260).start();
        handler.postDelayed(() -> {
            greetingPill.animate().alpha(0f).scaleX(0.94f).scaleY(0.94f)
                    .setDuration(300).withEndAction(() ->
                            greetingPill.setVisibility(View.GONE)).start();
            bottomGroup.animate().alpha(1f).setDuration(340).start();
        }, 950);
    }

    /** Jour calendaire décalé, en yyyyMMdd (cache salutation). */
    private static int dayStamp(int dayOffset) {
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DAY_OF_MONTH, dayOffset);
        return cal.get(Calendar.YEAR) * 10000
                + (cal.get(Calendar.MONTH) + 1) * 100
                + cal.get(Calendar.DAY_OF_MONTH);
    }

    /**
     * Lieu majoritaire des médias récents déjà en mémoire, ou null :
     * lieux désactivés, base des villes pas encore chargée (jamais
     * d'attente), aucun lieu connu ou coordonnées brutes. Le
     * regroupement n'est relancé que sur la première page ; si la
     * bibliothèque complète est chargée sans cache de lieux, on
     * saute plutôt que regrouper 11 000 éléments à l'ouverture.
     */
    private String recentPlaceLabel() {
        if (!store.placesEnabled() || !CityNames.isReady()) return null;
        boolean cached = placeNameByUri != null
                && placeNameCacheSize == allMedia.size();
        if (!cached && allMedia.size() > 1000) return null;
        Map<String, String> byUri = placeNamesByUri();
        if (byUri == null || byUri.isEmpty()) return null;
        Map<String, Integer> counts = new HashMap<>();
        String best = null;
        int bestCount = 0;
        int limit = Math.min(60, allMedia.size());
        for (int i = 0; i < limit; i++) {
            String name = GreetingLogic.cleanPlaceLabel(
                    byUri.get(allMedia.get(i).uri));
            if (name == null) continue;
            int count = counts.containsKey(name)
                    ? counts.get(name) + 1 : 1;
            counts.put(name, count);
            if (count > bestCount) {
                bestCount = count;
                best = name;
            }
        }
        return best;
    }

    /**
     * Remplit le cache salutation depuis une bibliothèque complète
     * déjà chargée (fil d'arrière-plan des chargements, jamais à
     * l'ouverture) : total réel et souvenirs du jour et du
     * lendemain, captures exclues comme la carte Souvenirs.
     */
    private void updateGreetingCache(List<MediaItem> complete) {
        if (complete == null) return;
        List<MediaItem> noShots = new ArrayList<>();
        for (MediaItem item : complete) {
            if (!CleanLogic.isScreenshot(item)) noShots.add(item);
        }
        long now = System.currentTimeMillis();
        store.setGreetingCache(complete.size(),
                dayStamp(0), memoriesCount(noShots, now),
                dayStamp(1), memoriesCount(noShots,
                        now + 24L * 60 * 60 * 1000));
    }

    private static int memoriesCount(List<MediaItem> items, long when) {
        int total = 0;
        for (MemoriesLogic.MemoryGroup group
                : MemoriesLogic.memories(items, when)) {
            total += group.items.size();
        }
        return total;
    }

    private void updateLoading() {
        if (loadingPill == null) return;
        boolean loading = !dataLoaded && hasAnyMediaPermission();
        loadingPill.setVisibility(loading ? View.VISIBLE : View.GONE);
        if (!loading && dataLoaded) playGreeting();
    }

    private boolean selectionPanelVisible() {
        if (screen == SCR_VAULT) return !vaultSelection.isEmpty();
        return !selection.isEmpty()
                && (screen == SCR_PHOTOS || screen == SCR_LIST
                || screen == SCR_SEARCH);
    }

    private void updateNav() {
        boolean showNav = screen == SCR_PHOTOS || screen == SCR_ALBUMS
                || screen == SCR_SEARCH || screen == SCR_SETTINGS
                || screen == SCR_LIST || screen == SCR_CLEAN
                || screen == SCR_EPHEMERAL;
        // Pendant la sélection, le panneau bas remplace la navigation,
        // comme sur la capture de référence.
        boolean navVisible = showNav && !selectionPanelVisible();
        bottomBar.setVisibility(navVisible ? View.VISIBLE : View.GONE);
        // Le voile dégradé n'existe que derrière la barre de
        // navigation : laissé visible partout, il assombrissait
        // le bas de la session swipe & clean (boutons Supprimer /
        // Garder sous un voile noir, signalé le 2027-01-01) et du
        // panneau de sélection. Même cause, même correction.
        if (navVeil != null) {
            navVeil.setVisibility(navVisible ? View.VISIBLE : View.GONE);
        }
        for (int i = 0; i < 4; i++) {
            boolean active = i == screen;
            navSlots[i].setBackgroundColor(Color.TRANSPARENT);
            navIcons[i].setIconColor(active ? theme.onAccent : theme.muted);
        }
        if (screen >= SCR_PHOTOS && screen <= SCR_SETTINGS
                && navIndicator != null) {
            navIndicator.setVisibility(View.VISIBLE);
            float targetX = dp(58) * screen;
            if (animationsEnabled()
                    && Math.abs(navIndicator.getTranslationX() - targetX) > 1f) {
                navIndicator.animate().translationX(targetX)
                        .setDuration(280)
                        .setInterpolator(new OvershootInterpolator(0.8f))
                        .start();
            } else {
                navIndicator.setTranslationX(targetX);
            }
        } else if (navIndicator != null) {
            navIndicator.setVisibility(View.INVISIBLE);
        }
        boolean cleanActive = screen == SCR_CLEAN;
        GradientDrawable fabBg = new GradientDrawable();
        fabBg.setShape(GradientDrawable.OVAL);
        fabBg.setColor(cleanActive ? theme.accent
                : theme.nav);
        trashFab.setBackground(fabBg);
        IconView trashIcon = (IconView) trashFab.getChildAt(0);
        trashIcon.setIconColor(cleanActive ? theme.onAccent : 0xFFB388FF);
        trashIcon.setFilled(cleanActive);
    }

    /** Affiche un écran ; les écrans dynamiques sont reconstruits. */
    private void showScreen(int target, boolean refreshData) {
        // Un glisser de sélection ne survit jamais à un changement
        // d'écran : hérité, il avalait les taps en silence (0.6.3).
        endDragSelection();
        if (target != SCR_SESSION) releaseSwipeVideo();
        scrollKeeper.captureAll();
        if (target == SCR_VAULT) {
            vaultSavedPos = scrollKeeper.absPosition("vault");
            vaultAnchorUri = vaultSavedPos != null
                    && vaultSavedPos[0] >= 0
                    && vaultSavedPos[0] < currentVaultItems.size()
                    ? currentVaultItems.get(vaultSavedPos[0]).uri : null;
        }
        boolean sameScreen = target == screen;
        screen = target;
        if (!sameScreen && (target == SCR_SESSION || target == SCR_REVIEW
                || target == SCR_GROUPS)) {
            // Nouveau contexte de tri/vérification : départ en haut.
            // Le retour vers Super Delete, lui, garde sa position.
            scrollKeeper.reset("review");
            scrollKeeper.reset("groups");
            scrollKeeper.reset("groups-thumbs");
        }
        if (target == SCR_ALBUMS || target == SCR_SEARCH
                || target == SCR_CLEAN || target == SCR_LIST
                || target == SCR_EPHEMERAL) {
            ensureFullMedia();
        }
        if (target == SCR_SEARCH || target == SCR_SETTINGS || target == SCR_CLEAN
                || target == SCR_EPHEMERAL
                || target == SCR_SESSION || target == SCR_REVIEW || target == SCR_GROUPS
                || target == SCR_VAULT) {
            View old = screenViews.remove(target);
            if (old != null) screensBox.removeView(old);
            View built;
            switch (target) {
                case SCR_SEARCH: built = buildSearchScreen(); break;
                case SCR_SETTINGS: built = buildSettingsScreen(); break;
                case SCR_CLEAN: built = buildCleanScreen(); break;
                case SCR_SESSION: built = buildSessionScreen(); break;
                case SCR_REVIEW: built = buildReviewScreen(); break;
                case SCR_VAULT: built = buildVaultScreen(); break;
                case SCR_EPHEMERAL: built = buildEphemeralScreen(); break;
                default: built = buildGroupsScreen(); break;
            }
            screenViews.put(target, built);
            screensBox.addView(built, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT));
        }
        for (Map.Entry<Integer, View> entry : screenViews.entrySet()) {
            entry.getValue().setVisibility(
                    entry.getKey() == target ? View.VISIBLE : View.GONE);
        }
        View shown = screenViews.get(target);
        if (shown != null && animationsEnabled() && target != lastScreenForAnim
                && target <= SCR_CLEAN) {
            shown.setAlpha(0f);
            shown.setTranslationX(dp(target > lastScreenForAnim ? 24 : -24));
            shown.animate().alpha(1f).translationX(0f).setDuration(240).start();
        }
        lastScreenForAnim = target;
        updateNav();
        updateSelectionBar();
        updateLoading();
        if (refreshData) refresh();
        else updateEmptyState();
        scrollKeeper.restoreAll();
    }

    // ---- Écran Photos --------------------------------------------------------
    private View buildPhotosScreen() {
        LinearLayout layout = column();
        LinearLayout header = screenHeader("Photos");
        TextView menu = text("⋮", 24, theme.text, true);
        menu.setPadding(dp(12), dp(4), dp(6), dp(4));
        menu.setOnClickListener(v -> showPhotosMenu());
        header.addView(menu);
        layout.addView(header);

        photosList = new ListView(this);
        photosList.setDivider(null);
        photosList.setPadding(dp(3), 0, dp(3), dp(168));
        photosList.setClipToPadding(false);
        photosAdapter = new PhotosAdapter();
        photosList.setAdapter(photosAdapter);
        photosList.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(AbsListView view, int state) {
            }

            @Override
            public void onScroll(AbsListView view, int firstVisible,
                                 int visibleCount, int totalCount) {
                scrollKeeper.capture(view);
                if (PerfLogic.shouldLoadNextPage(firstVisible + visibleCount,
                        totalCount, loadingPage, hasMorePages && !fullLoaded)) {
                    loadNextPage();
                }
            }
        });
        scrollKeeper.register(photosList, "photos", false);
        installPinch(photosList, true);
        FrameLayout photosBox = new FrameLayout(this);
        photosBox.addView(photosList, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        // Poignée de défilement rapide glissable au bord droit
        // (0.7.2) : glisser parcourt toute la timeline
        // proportionnellement, rail + années + bulle mois/articles
        // pendant le geste. Remplace les flèches appui/appui long.
        FastScrollView photosHandle = new FastScrollView(this,
                photosFastModel(), theme.card, theme.text,
                theme.muted, theme.accent);
        photosHandle.attachTo(photosList,
                () -> scrollKeeper.capture(photosList));
        photosBox.addView(photosHandle, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        layout.addView(photosBox, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        return layout;
    }

    // ---- Défilement rapide glissable (0.7.2) -------------------------------
    // Poignée au bord droit glissée verticalement (FastScrollView) :
    // position proportionnelle dans toute la liste, rail avec
    // graduations et années, bulle mois + articles + miniature
    // pendant le geste, relâcher reste à l'endroit. Surfaces :
    // Photos, Albums, dossier ouvert, Recherche (corps + résultats),
    // Coffre, vérification Super Delete, Super Delete, captures
    // éphémères, groupes, Réglages.

    private FastScrollView fastHandle(View scrollable,
                                      FastScrollView.Model model) {
        FastScrollView handle = new FastScrollView(this, model,
                theme.card, theme.text, theme.muted, theme.accent);
        handle.attachTo(scrollable, () -> scrollKeeper.capture(scrollable));
        return handle;
    }

    /** Pose la poignée par-dessus un contenu défilant pleine zone. */
    private View withFastHandle(View content, View handle) {
        FrameLayout box = new FrameLayout(this);
        box.addView(content, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        box.addView(handle, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        return box;
    }

    /** Étiquette de bulle pour un index d'élément daté, ou null. */
    private interface FastLabel {
        String[] label(int index);

        String thumb(int index);
    }

    /**
     * Modèle générique pour une grille/liste : index = position dans
     * l'adaptateur, saut par setSelection, bulle fournie par l'écran
     * (mois/année si daté, sinon pourcentage).
     */
    private FastScrollView.Model listFastModel(AbsListView list,
                                               FastLabel label) {
        return new FastScrollView.Model() {
            @Override public boolean scrollable() {
                return list.getCount() > Math.max(1,
                        list.getLastVisiblePosition()
                                - list.getFirstVisiblePosition() + 1)
                        || list.getFirstVisiblePosition() > 0;
            }

            @Override public double currentFraction() {
                return ScrollLogic.fractionForIndex(
                        list.getFirstVisiblePosition(), list.getCount());
            }

            @Override public void jumpToFraction(double fraction) {
                int index = ScrollLogic.indexForFraction(
                        fraction, list.getCount());
                if (index >= 0) list.setSelection(index);
            }

            @Override public String[] bubble(double fraction) {
                int index = ScrollLogic.indexForFraction(
                        fraction, list.getCount());
                if (index < 0) return null;
                String[] custom = label == null ? null : label.label(index);
                if (custom != null) return custom;
                return new String[]{
                        Math.round(fraction * 100) + " %", ""};
            }

            @Override public String thumbUri(double fraction) {
                int index = ScrollLogic.indexForFraction(
                        fraction, list.getCount());
                return label == null || index < 0
                        ? null : label.thumb(index);
            }

            @Override public List<int[]> yearTicks() {
                return null;
            }

            @Override public int count() {
                return list.getCount();
            }

            @Override public void onDragStart() {
            }

            @Override public void onDragEnd(double fraction) {
            }
        };
    }

    /** Modèle pour un ScrollView : proportionnel au scrollY, bulle %. */
    private FastScrollView.Model scrollFastModel(ScrollView scroll) {
        return new FastScrollView.Model() {
            private int maxScroll() {
                if (scroll.getChildCount() == 0) return 0;
                int content = scroll.getChildAt(0).getHeight()
                        + scroll.getPaddingTop()
                        + scroll.getPaddingBottom();
                return Math.max(0, content - scroll.getHeight());
            }

            @Override public boolean scrollable() {
                return maxScroll() > dp(80);
            }

            @Override public double currentFraction() {
                return ScrollLogic.fractionForScroll(
                        scroll.getScrollY(), maxScroll());
            }

            @Override public void jumpToFraction(double fraction) {
                scroll.scrollTo(0, ScrollLogic.scrollForFraction(
                        fraction, maxScroll()));
            }

            @Override public String[] bubble(double fraction) {
                return new String[]{
                        Math.round(fraction * 100) + " %", ""};
            }

            @Override public String thumbUri(double fraction) {
                return null;
            }

            @Override public List<int[]> yearTicks() {
                return null;
            }

            @Override public int count() {
                return 0;
            }

            @Override public void onDragStart() {
            }

            @Override public void onDragEnd(double fraction) {
            }
        };
    }

    /** Dates de la timeline Photos affichée (cache par taille). */
    private long[] photosDates() {
        // Clé = identité de la liste affichée : un changement de tri
        // ou de filtre crée une nouvelle liste, même à taille égale.
        if (photosDatesCache == null
                || photosDatesCacheSource != displayedPhotos) {
            photosDatesCache = new long[displayedPhotos.size()];
            for (int i = 0; i < displayedPhotos.size(); i++) {
                photosDatesCache[i] = displayedPhotos.get(i).dateMillis;
            }
            photosDatesCacheSource = displayedPhotos;
        }
        return photosDatesCache;
    }

    /** Rangée Photos contenant l'élément d'index donné. */
    private int photoRowForItem(int itemIndex) {
        int row = 0;
        for (int r = 0; r < photoRows.size(); r++) {
            Object data = photoRows.get(r);
            if (data instanceof CleanLogic.DayGroup) continue;
            int offset = (Integer) ((Object[]) data)[0];
            if (offset > itemIndex) break;
            row = r;
        }
        return row;
    }

    /** Premier élément visible de la timeline Photos. */
    private int photosFirstItem() {
        if (photosList == null) return 0;
        int first = photosList.getFirstVisiblePosition();
        for (int r = Math.min(first, photoRows.size() - 1); r >= 0; r--) {
            Object data = photoRows.get(r);
            if (!(data instanceof CleanLogic.DayGroup)) {
                return (Integer) ((Object[]) data)[0];
            }
        }
        return 0;
    }

    /**
     * Lieux par uri (bulle Photos et recherche par ville), calculés
     * une fois par taille de bibliothèque et seulement si les lieux
     * sont activés. Nom personnalisé prioritaire, sinon ville
     * GeoNames embarquée la plus proche ; les coordonnées brutes
     * restent cherchables mais ne sont pas affichées dans la bulle.
     */
    private Map<String, String> placeNamesByUri() {
        if (!store.placesEnabled()) return null;
        if (placeNameByUri != null
                && placeNameCacheSize == allMedia.size()) {
            return placeNameByUri;
        }
        Map<String, String> names = store.placeNames();
        Map<String, String> byUri = new HashMap<>();
        Map<String, String> searchByUri = new HashMap<>();
        List<MemoriesLogic.PlaceGroup> places =
                MemoriesLogic.clusterPlaces(
                        geoIndex.located(allMedia),
                        MemoriesLogic.DEFAULT_RADIUS_METERS);
        for (MemoriesLogic.PlaceGroup place : places) {
            MemoriesLogic.City city = CityNames.nearest(this,
                    place.centerLatitude, place.centerLongitude);
            String label = place.label(names.get(place.key), city);
            String search = label + " "
                    + (city == null ? "" : city.name + " ")
                    + MemoriesLogic.coordinateLabel(
                            place.centerLatitude, place.centerLongitude);
            for (MediaItem item : place.items) {
                byUri.put(item.uri, label);
                searchByUri.put(item.uri, search);
            }
        }
        placeNameByUri = byUri;
        placeSearchByUri = searchByUri;
        placeNameCacheSize = allMedia.size();
        return byUri;
    }

    /** Lieu nommé majoritaire dans une plage d'éléments, ou null. */
    private String majorityPlace(int start, int end) {
        Map<String, String> byUri = placeNamesByUri();
        if (byUri == null || byUri.isEmpty()) return null;
        Map<String, Integer> counts = new HashMap<>();
        String best = null;
        int bestCount = 0;
        for (int i = start; i < end && i < displayedPhotos.size(); i++) {
            String name = byUri.get(displayedPhotos.get(i).uri);
            if (name == null) continue;
            int count = counts.containsKey(name)
                    ? counts.get(name) + 1 : 1;
            counts.put(name, count);
            if (count > bestCount) {
                bestCount = count;
                best = name;
            }
        }
        return best;
    }

    /**
     * Modèle Photos : fraction = position proportionnelle dans toute
     * la timeline affichée. Un glissement lointain suppose les
     * métadonnées complètes (légères, ~11 000 lignes, aucun bitmap) :
     * elles sont demandées dès la saisie de la poignée et la fraction
     * visée est réappliquée quand elles arrivent (voir refresh()).
     * Les miniatures restent chargées au fur et à mesure par la
     * grille, jamais toutes d'un coup.
     */
    private FastScrollView.Model photosFastModel() {
        return new FastScrollView.Model() {
            @Override public boolean scrollable() {
                return displayedPhotos.size() > store.gridColumns() * 4;
            }

            @Override public double currentFraction() {
                return ScrollLogic.fractionForIndex(
                        photosFirstItem(), displayedPhotos.size());
            }

            @Override public void jumpToFraction(double fraction) {
                photosFastFraction = fraction;
                int index = ScrollLogic.indexForFraction(
                        fraction, displayedPhotos.size());
                if (index >= 0 && photosList != null) {
                    photosList.setSelection(photoRowForItem(index));
                }
            }

            @Override public String[] bubble(double fraction) {
                int index = ScrollLogic.indexForFraction(
                        fraction, displayedPhotos.size());
                if (index < 0) return null;
                if (store.sortMode() != MediaLogic.SORT_DATE) {
                    return new String[]{
                            Math.round(fraction * 100) + " %", ""};
                }
                int[] range = ScrollLogic.monthRange(photosDates(), index);
                if (range == null) return null;
                String month = CleanLogic.MONTHS_FR[range[3]];
                String title = Character.toUpperCase(month.charAt(0))
                        + month.substring(1) + " " + range[2];
                int articles = range[1] - range[0];
                String subtitle = CleanLogic.formatCount(articles)
                        + (articles > 1 ? " articles" : " article");
                if (!fullLoaded) subtitle += " (chargement…)";
                String place = majorityPlace(range[0], range[1]);
                if (place != null) subtitle += " · " + place;
                return new String[]{title, subtitle};
            }

            @Override public String thumbUri(double fraction) {
                int index = ScrollLogic.indexForFraction(
                        fraction, displayedPhotos.size());
                if (index < 0) return null;
                int[] range = ScrollLogic.monthRange(photosDates(), index);
                int at = range != null ? range[0] : index;
                return at < displayedPhotos.size()
                        ? displayedPhotos.get(at).uri : null;
            }

            @Override public List<int[]> yearTicks() {
                if (store.sortMode() != MediaLogic.SORT_DATE) return null;
                long[] dates = photosDates();
                if (photosYearTicksCache == null
                        || photosYearTicksSource != dates) {
                    photosYearTicksCache = ScrollLogic.yearTicks(dates);
                    photosYearTicksSource = dates;
                }
                return photosYearTicksCache;
            }

            @Override public int count() {
                return displayedPhotos.size();
            }

            @Override public void onDragStart() {
                if (!fullLoaded) ensureFullMedia();
                placeNamesByUri();
            }

            @Override public void onDragEnd(double fraction) {
                // Chargement complet déjà là : la position tient toute
                // seule. Sinon refresh() réappliquera la fraction dès
                // l'arrivée des métadonnées, puis l'oubliera.
                if (fullLoaded) photosFastFraction = -1;
            }
        };
    }

    /** Bulle datée générique pour une liste d'éléments affichée. */
    private FastLabel datedLabel(
            final java.util.function.Supplier<List<MediaItem>> supplier) {
        return new FastLabel() {
            @Override public String[] label(int index) {
                List<MediaItem> items = supplier.get();
                if (index >= items.size()) return null;
                Calendar cal = Calendar.getInstance();
                cal.setTimeInMillis(items.get(index).dateMillis);
                String month = CleanLogic.MONTHS_FR[
                        cal.get(Calendar.MONTH)];
                return new String[]{
                        Character.toUpperCase(month.charAt(0))
                                + month.substring(1) + " "
                                + cal.get(Calendar.YEAR), ""};
            }

            @Override public String thumb(int index) {
                List<MediaItem> items = supplier.get();
                return index < items.size() ? items.get(index).uri : null;
            }
        };
    }

    private void showPhotosMenu() {
        String[] options = {
                "Trier par… (" + sortLabel(store.sortMode()) + ")",
                "Filtrer les médias… (" + filterLabel(store.mediaFilter()) + ")",
                "Taille de la grille… (" + store.gridColumns() + " colonnes)",
                "Super Delete",
                "Récemment supprimés",
                "Ouvrir l'appareil photo",
        };
        new NiceDialog.Builder(this)
                .setTitle("Photos")
                .setItems(options, (dialog, which) -> {
                    switch (which) {
                        case 0: chooseSort(); break;
                        case 1: chooseFilter(); break;
                        case 2: chooseGridSize(); break;
                        case 3: showScreen(SCR_CLEAN, true); break;
                        case 4: openList(LIST_TRASH, null, null); break;
                        default: openCamera(); break;
                    }
                })
                .show();
    }

    private String sortLabel(int mode) {
        return mode == MediaLogic.SORT_NAME ? "nom"
                : mode == MediaLogic.SORT_SIZE ? "taille" : "date";
    }

    private String filterLabel(int filter) {
        return filter == 1 ? "photos" : filter == 2 ? "vidéos" : "tout";
    }

    private void chooseSort() {
        String[] labels = {"Date (récentes d'abord)", "Nom", "Taille (grosses d'abord)"};
        new NiceDialog.Builder(this)
                .setTitle("Trier par")
                .setSingleChoiceItems(labels, store.sortMode(), (dialog, which) -> {
                    store.setSortMode(which);
                    dialog.dismiss();
                    // Nouveau tri volontaire : repartir en haut.
                    scrollKeeper.reset("photos");
                    scrollKeeper.reset("list");
                    scrollKeeper.reset("search-results");
                    refresh();
                    if (screen == SCR_SETTINGS) showScreen(SCR_SETTINGS, false);
                })
                .show();
    }

    private void chooseFilter() {
        String[] labels = {"Photos et vidéos", "Photos seulement", "Vidéos seulement"};
        new NiceDialog.Builder(this)
                .setTitle("Filtrer les médias")
                .setSingleChoiceItems(labels, store.mediaFilter(), (dialog, which) -> {
                    store.setMediaFilter(which);
                    dialog.dismiss();
                    scrollKeeper.reset("photos");
                    scrollKeeper.reset("list");
                    scrollKeeper.reset("search-results");
                    refresh();
                    if (screen == SCR_SETTINGS) showScreen(SCR_SETTINGS, false);
                })
                .show();
    }

    private void chooseGridSize() {
        String[] labels = {"2 colonnes", "3 colonnes", "4 colonnes",
                "5 colonnes", "6 colonnes"};
        new NiceDialog.Builder(this)
                .setTitle("Taille de la grille")
                .setSingleChoiceItems(labels, store.gridColumns() - 2, (dialog, which) -> {
                    store.setGridColumns(which + 2);
                    dialog.dismiss();
                    refresh();
                    if (screen == SCR_SETTINGS) showScreen(SCR_SETTINGS, false);
                })
                .show();
    }

    private void openCamera() {
        String[] labels = {"Prendre une photo", "Filmer une vidéo"};
        new NiceDialog.Builder(this)
                .setTitle("Appareil photo")
                .setItems(labels, (dialog, which) -> {
                    Intent intent = new Intent(which == 0
                            ? MediaStore.ACTION_IMAGE_CAPTURE
                            : MediaStore.ACTION_VIDEO_CAPTURE);
                    try {
                        startActivity(intent);
                    } catch (Exception e) {
                        toast("Aucune application appareil photo trouvée");
                    }
                })
                .show();
    }

    /** Pincement : change le nombre de colonnes (photos ou albums). */
    private void installPinch(View view, boolean photos) {
        final ScaleGestureDetector detector = new ScaleGestureDetector(this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    private float accumulated = 1f;

                    @Override
                    public boolean onScaleBegin(ScaleGestureDetector d) {
                        accumulated = 1f;
                        return true;
                    }

                    @Override
                    public boolean onScale(ScaleGestureDetector d) {
                        accumulated *= d.getScaleFactor();
                        int cols = photos ? store.gridColumns() : store.albumColumns();
                        int min = 2;
                        int max = photos ? 6 : 4;
                        if (accumulated > 1.35f && cols > min) {
                            setColumns(photos, cols - 1);
                            accumulated = 1f;
                        } else if (accumulated < 0.72f && cols < max) {
                            setColumns(photos, cols + 1);
                            accumulated = 1f;
                        }
                        return true;
                    }
                });
        view.setOnTouchListener(selectionTouchListener(detector));
    }

    /** Glisser de sélection sans pincement (recherche, coffre). */
    private void installDragSelection(View view) {
        view.setOnTouchListener(selectionTouchListener(null));
    }

    /**
     * Après un appui long, glisser le doigt sélectionne (ou désélectionne,
     * selon l'état de la première cellule) toute la plage traversée.
     * Hors glisser, le défilement et le pincement restent inchangés.
     *
     * Depuis la 0.7.11, le geste actif est capté en premier par
     * dispatchTouchEvent à l'activité (voir là-bas) ; ces
     * listeners restent le filet et le chemin du coffre.
     * Chemin tactile refait en 0.7.10. Avant, seul le listener de la
     * grille recevait les MOVE, et seulement après interception par
     * l'AbsListView, qui n'intercepte que sur déplacement vertical
     * au-delà du seuil : un glisser surtout horizontal (traverser une
     * rangée, comme la vidéo de référence) ne sélectionnait rien, et
     * le début du geste était perdu. Maintenant la cellule d'origine
     * (cible tactile du geste) transmet elle-même MOVE/UP dès que le
     * glisser est actif, et l'interception par la grille est bloquée
     * pendant le geste ; le listener de grille reste le chemin du
     * coffre (cellules non cliquables) et le filet si la grille a
     * intercepté avant l'appui long.
     */
    private View.OnTouchListener selectionTouchListener(
            ScaleGestureDetector detector) {
        return (v, event) -> {
            // Pincement : nourrir le détecteur avec tous les
            // événements, sinon il ne voit jamais le DOWN et le
            // changement de colonnes ne démarre pas. Hors glisser on
            // ne consomme rien : tap et défilement restent à la
            // grille et aux cellules.
            if (detector != null) detector.onTouchEvent(event);
            if (event.getPointerCount() > 1) {
                endDragSelection();
                return detector != null;
            }
            if (dragAnchorIndex < 0) return false;
            if (VaultLogic.dragIsStale(event.getActionMasked(), true)) {
                // Nouveau geste alors qu'un glisser est encore actif :
                // le geste précédent s'est terminé sans que son UP
                // nous parvienne. Oublier ce glisser hérité, ne jamais
                // avaler le tap (0.6.3).
                endDragSelection();
                return false;
            }
            if (!VaultLogic.dragTouchConsumes(event.getActionMasked(), true)) {
                return false;
            }
            return handleDragTouch(v, event);
        };
    }

    /**
     * Listener posé sur chaque cellule média : inerte hors glisser
     * (tap/appui long inchangés), il prend le geste en main dès que
     * l'appui long a démarré la sélection, dans toutes les
     * directions et sans attendre l'interception de la grille.
     */
    private View.OnTouchListener cellDragTouchListener() {
        return (v, event) -> {
            if (dragAnchorIndex < 0) return false;
            if (event.getPointerCount() > 1) {
                endDragSelection();
                return false;
            }
            if (!VaultLogic.dragTouchConsumes(event.getActionMasked(), true)) {
                return false;
            }
            return handleDragTouch(dragScrollView != null
                    ? dragScrollView : v, event);
        };
    }

    /** MOVE/UP/CANCEL d'un glisser de sélection actif. */
    private boolean handleDragTouch(View v, MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_MOVE: {
                dragFingerRawX = event.getRawX();
                dragFingerRawY = event.getRawY();
                if (v instanceof AbsListView) {
                    dragScrollView = (AbsListView) v;
                }
                if (dragScrollView != null) {
                    applyDragSelectionAt(dragScrollView,
                            dragFingerRawX, dragFingerRawY);
                }
                updateDragAutoScroll();
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                endDragSelection();
                return true;
            default:
                return true;
        }
    }

    /** Grille (AbsListView) ancêtre d'une vue, ou la vue elle-même. */
    private AbsListView absListAncestor(View view) {
        View current = view;
        while (current != null) {
            if (current instanceof AbsListView) {
                return (AbsListView) current;
            }
            android.view.ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return null;
    }

    private void beginDragSelection(List<MediaItem> context, int index,
                                    String anchorUri,
                                    boolean vault, boolean select,
                                    Set<String> baseSelection,
                                    View source) {
        dragContext = context;
        // L'uri de l'ancre fait foi si l'index porté par la
        // cellule ne désigne plus la même photo (0.7.11).
        int resolved = SelectionLogic.resolveTagIndex(
                context, index, anchorUri);
        dragAnchorIndex = resolved >= 0 ? resolved : index;
        dragLastIndex = dragAnchorIndex;
        dragSourceView = source;
        dragVault = vault;
        dragSelect = select;
        dragBaseSelection = new LinkedHashSet<>(baseSelection);
        // Grille et doigt connus dès l'appui long : tenir le doigt
        // près du bord sans bouger démarre déjà l'auto-défilement,
        // et la grille ne doit plus intercepter le geste (elle
        // enverrait un CANCEL à la cellule et reprendrait la main
        // pour défiler au lieu de sélectionner).
        dragScrollView = absListAncestor(source);
        if (source != null) {
            int[] loc = new int[2];
            source.getLocationOnScreen(loc);
            dragFingerRawX = loc[0] + source.getWidth() / 2f;
            dragFingerRawY = loc[1] + source.getHeight() / 2f;
        }
        if (dragScrollView != null
                && dragScrollView.getParent() != null) {
            dragScrollView.getParent()
                    .requestDisallowInterceptTouchEvent(true);
            dragScrollView.requestDisallowInterceptTouchEvent(true);
        }
        updateDragAutoScroll();
    }

    private void endDragSelection() {
        handler.removeCallbacks(dragAutoScroll);
        if (dragAnchorIndex >= 0 && dragScrollView != null) {
            scrollKeeper.capture(dragScrollView);
            if (dragScrollView.getParent() != null) {
                dragScrollView.getParent()
                        .requestDisallowInterceptTouchEvent(false);
            }
            dragScrollView.requestDisallowInterceptTouchEvent(false);
            // Une seule notification complète en fin de geste : les
            // autres écrans retrouvent l'état juste sans payer le
            // prix à chaque cellule traversée.
            if (dragVault) {
                if (vaultAdapter != null) {
                    vaultAdapter.notifyDataSetChanged();
                }
            } else {
                notifyCellAdapters();
            }
            updateSelectionBar();
        }
        if (dragSourceView != null) dragSourceView.setPressed(false);
        dragSourceView = null;
        dragScrollView = null;
        dragAnchorIndex = -1;
        dragLastIndex = -1;
        dragContext = null;
        dragBaseSelection = null;
    }

    /**
     * Hauteur visible utile de la grille : le panneau de sélection
     * flotte par-dessus son bas, la zone de bord basse se mesure
     * donc au-dessus du panneau (0.7.10 ; avant, elle était cachée
     * dessous et l'auto-défilement vers le bas ne partait
     * pratiquement jamais).
     */
    private int dragViewportHeight() {
        if (dragScrollView == null) return 0;
        int panelTopRelative = -1;
        if (selectionBar != null
                && selectionBar.getVisibility() == View.VISIBLE) {
            int[] listLoc = new int[2];
            int[] panelLoc = new int[2];
            dragScrollView.getLocationOnScreen(listLoc);
            selectionBar.getLocationOnScreen(panelLoc);
            panelTopRelative = panelLoc[1] - listLoc[1];
        }
        return SelectionLogic.effectiveViewportHeight(
                dragScrollView.getHeight(), panelTopRelative, dp(10));
    }

    /** Vitesse d'auto-défilement selon la position du doigt. */
    private int dragVelocity() {
        if (dragScrollView == null) return 0;
        int[] loc = new int[2];
        dragScrollView.getLocationOnScreen(loc);
        return SelectionLogic.autoScrollVelocity(
                dragFingerRawY - loc[1], dragViewportHeight(),
                dp(84), dp(15));
    }

    /** Démarre/arrête net l'auto-défilement selon la zone du doigt. */
    private void updateDragAutoScroll() {
        handler.removeCallbacks(dragAutoScroll);
        if (dragAnchorIndex >= 0 && dragVelocity() != 0) {
            handler.postDelayed(dragAutoScroll, 16);
        }
    }

    /**
     * Pagination Photos pendant le geste : adopter la liste
     * reconstruite si l'ancre y est stable, pour pouvoir étendre la
     * sélection aux pages nouvellement chargées.
     */
    private void adoptPhotosContextIfSafe() {
        if (dragVault || dragScrollView != photosList
                || displayedPhotos == null
                || dragContext == displayedPhotos) {
            return;
        }
        if (SelectionLogic.canAdoptContext(dragContext,
                displayedPhotos, dragAnchorIndex, dragLastIndex)) {
            dragContext = displayedPhotos;
        }
    }

    /** Notifie seulement l'adaptateur de la grille du geste. */
    private void notifyDragAdapter() {
        if (dragVault) {
            if (vaultAdapter != null) {
                vaultAdapter.notifyDataSetChanged();
            }
            updateVaultSubtitle();
        } else if (dragScrollView == photosList) {
            if (photosAdapter != null) {
                photosAdapter.notifyDataSetChanged();
            }
        } else if (dragScrollView == listGrid) {
            if (listAdapter != null) listAdapter.notifyDataSetChanged();
        } else if (dragScrollView == searchGrid) {
            if (searchAdapter != null) {
                searchAdapter.notifyDataSetChanged();
            }
        } else {
            notifyCellAdapters();
        }
    }

    /**
     * Applique la plage de sélection jusqu'à la cellule sous le
     * doigt. Doigt sur un en-tête de jour ou un interstice : cellule
     * la plus proche, la sélection ne cale plus. Doigt au-delà du
     * bord visible (par-dessus le panneau par exemple) : cellule
     * extrême visible dans cette direction.
     */
    private void applyDragSelectionAt(View v, float rawX, float rawY) {
        if (dragAnchorIndex < 0 || dragContext == null) return;
        adoptPhotosContextIfSafe();
        CellTag tag = cellTagAt(v, rawX, rawY);
        int index = tag == null ? -1
                : SelectionLogic.resolveTagIndex(
                        dragContext, tag.index, tag.uri);
        if (index < 0 && v instanceof AbsListView) {
            int[] loc = new int[2];
            v.getLocationOnScreen(loc);
            int direction = SelectionLogic.edgeDirection(
                    rawY - loc[1], dragViewportHeight(), dp(84));
            if (direction != 0) {
                index = edgeCellIndex(v, direction > 0);
            }
        }
        if (index < 0 || index == dragLastIndex) return;
        dragLastIndex = index;
        Set<String> target = dragVault ? vaultSelection : selection;
        target.clear();
        target.addAll(dragBaseSelection);
        SelectionLogic.applyRange(target, dragContext,
                dragAnchorIndex, index, dragSelect);
        updateSelectionBar();
        notifyDragAdapter();
    }

    /** Index résolu de la cellule visible extrême, ou -1. */
    private int edgeCellIndex(View root, boolean largest) {
        int best = -1;
        if (root.getVisibility() == View.VISIBLE
                && root.getTag() instanceof CellTag) {
            CellTag tag = (CellTag) root.getTag();
            if (tag.vault == dragVault) {
                best = SelectionLogic.resolveTagIndex(
                        dragContext, tag.index, tag.uri);
            }
        }
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                int found = edgeCellIndex(group.getChildAt(i), largest);
                if (found >= 0 && (best < 0
                        || (largest ? found > best : found < best))) {
                    best = found;
                }
            }
        }
        return best;
    }

    /**
     * Cellule sous le doigt (coordonnées écran), ou la plus proche
     * si le doigt est sur un en-tête/interstice dans la grille.
     * Coordonnées relatives accumulées depuis la grille : un seul
     * getLocationOnScreen par événement, plus un par cellule.
     */
    private CellTag cellTagAt(View root, float rawX, float rawY) {
        int[] loc = new int[2];
        root.getLocationOnScreen(loc);
        float x = rawX - loc[0];
        float y = rawY - loc[1];
        CellTag[] nearest = new CellTag[1];
        int[] best = new int[]{-1, -1};
        // Coordonnées relatives à la grille : l'offset de départ
        // annule le left/top propre de la racine, que la récursion
        // rajoute ; sans cela, une grille qui n'est pas à 0,0 dans
        // son parent décalait toutes les cellules (0.7.11).
        CellTag exact = cellTagAt(root, x, y,
                -root.getLeft(), -root.getTop(), nearest, best);
        if (exact != null) return exact;
        // Hors de la grille : pas de cellule proche, l'appelant
        // décidera via la cellule extrême (bord).
        if (x < 0 || y < 0 || x >= root.getWidth()
                || y >= root.getHeight()) {
            return null;
        }
        return nearest[0];
    }

    private CellTag cellTagAt(View view, float x, float y,
                              int offsetX, int offsetY,
                              CellTag[] nearest, int[] best) {
        if (view.getVisibility() != View.VISIBLE) return null;
        int left = offsetX + view.getLeft();
        int top = offsetY + view.getTop();
        if (view.getTag() instanceof CellTag) {
            CellTag tag = (CellTag) view.getTag();
            // Géométrie d'abord : l'index réel est résolu par uri
            // dans applyDragSelectionAt, une cellule dont l'index
            // porté est périmé n'est plus rejetée (0.7.11).
            if (tag.vault == dragVault && tag.uri != null) {
                int dy = y < top ? (int) (top - y)
                        : y >= top + view.getHeight()
                                ? (int) (y - (top + view.getHeight()) + 1)
                                : 0;
                int dx = x < left ? (int) (left - x)
                        : x >= left + view.getWidth()
                                ? (int) (x - (left + view.getWidth()) + 1)
                                : 0;
                if (SelectionLogic.isCloserCell(dy, dx, best[0], best[1])) {
                    best[0] = dy;
                    best[1] = dx;
                    nearest[0] = tag;
                }
                if (dx == 0 && dy == 0) return tag;
            }
            return null;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                CellTag found = cellTagAt(group.getChildAt(i), x, y,
                        left, top, nearest, best);
                if (found != null) return found;
            }
        }
        return null;
    }

    private void setColumns(boolean photos, int cols) {
        if (photos) store.setGridColumns(cols);
        else store.setAlbumColumns(cols);
        toast(cols + " colonnes");
        refresh();
    }

    // ---- Cellules média -------------------------------------------------------
    private FrameLayout makeCell() {
        FrameLayout cell = new FrameLayout(this);
        ImageView image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setBackgroundColor(theme.card);
        cell.addView(image, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        TextView badge = text("", 11, Color.WHITE, false);
        badge.setBackground(rounded(0x88000000, 8));
        badge.setPadding(dp(5), dp(1), dp(5), dp(1));
        FrameLayout.LayoutParams badgeParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT);
        badgeParams.gravity = Gravity.BOTTOM | Gravity.END;
        badgeParams.setMargins(0, 0, dp(4), dp(4));
        cell.addView(badge, badgeParams);
        View overlay = new View(this);
        cell.addView(overlay, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        // Les enfants ne captent jamais les touches : la cellule
        // (ou la grille, coffre 0.6.3) reçoit tap et appui long.
        image.setClickable(false);
        image.setFocusable(false);
        badge.setClickable(false);
        badge.setFocusable(false);
        overlay.setClickable(false);
        overlay.setFocusable(false);
        TextView check = text("✓", 16, theme.accent, true);
        check.setClickable(false);
        check.setFocusable(false);
        check.setGravity(Gravity.CENTER);
        GradientDrawable checkBg = new GradientDrawable();
        checkBg.setShape(GradientDrawable.OVAL);
        checkBg.setColor(Color.WHITE);
        check.setBackground(checkBg);
        FrameLayout.LayoutParams checkParams =
                new FrameLayout.LayoutParams(dp(28), dp(28));
        checkParams.gravity = Gravity.TOP | Gravity.END;
        checkParams.setMargins(0, dp(6), dp(6), 0);
        cell.addView(check, checkParams);
        return cell;
    }

    private void bindCell(FrameLayout cell, MediaItem item, List<MediaItem> context,
                          int indexInContext, boolean trashedContext) {
        ImageView image = (ImageView) cell.getChildAt(0);
        TextView badge = (TextView) cell.getChildAt(1);
        View overlay = cell.getChildAt(2);
        View check = cell.getChildAt(3);
        CellTag previousTag = cell.getTag() instanceof CellTag
                ? (CellTag) cell.getTag() : null;
        boolean sameCell = previousTag != null
                && item.uri.equals(previousTag.uri)
                && previousTag.index == indexInContext
                && previousTag.context == context
                && !previousTag.vault;
        if (!sameCell) {
            ThumbLoader.get(this).load(item.uri, image,
                    store.gridColumns() <= 3 ? 360 : 240);
        }
        if (item.isVideo) {
            badge.setVisibility(View.VISIBLE);
            badge.setText("▶ " + MediaLogic.formatDuration(item.durationMs));
        } else {
            badge.setVisibility(View.GONE);
        }
        boolean selected = selection.contains(item.uri);
        // Rebind léger pendant le glisser (0.7.10) : même cellule,
        // même élément, même index = seul l'état sélectionné peut
        // avoir changé. Sans cela, chaque notification rechargeait
        // toutes les miniatures visibles et reposait les listeners.
        if (sameCell) {
            bindSelectionVisual(cell, overlay, check, item, context,
                    indexInContext, false, selected);
            return;
        }
        bindSelectionVisual(cell, overlay, check, item, context,
                indexInContext, false, selected);
        cell.setOnTouchListener(cellDragTouchListener());
        cell.setOnClickListener(v -> onMediaClicked(item, context, indexInContext,
                trashedContext, v));
        cell.setOnLongClickListener(v -> {
            Set<String> base = new LinkedHashSet<>(selection);
            toggleSelection(item);
            if (pickingCoverForAlbumId == null) {
                beginDragSelection(context, indexInContext, item.uri,
                        false, selection.contains(item.uri), base, v);
            }
            return true;
        });
    }

    /**
     * Voile violet translucide + rond blanc à coche violette, comme la
     * capture. Fondu seulement quand la même cellule change d'état
     * (pas d'animation parasite au recyclage).
     */
    private void bindSelectionVisual(FrameLayout cell, View overlay, View check,
                                     MediaItem item, List<MediaItem> context,
                                     int indexInContext, boolean vault,
                                     boolean selected) {
        CellTag previous = cell.getTag() instanceof CellTag
                ? (CellTag) cell.getTag() : null;
        boolean sameCell = previous != null && item.uri.equals(previous.uri)
                && previous.vault == vault;
        boolean changed = sameCell && previous.selected != selected;
        CellTag tag = new CellTag();
        tag.uri = item.uri;
        tag.selected = selected;
        tag.context = context;
        tag.index = indexInContext;
        tag.vault = vault;
        cell.setTag(tag);
        overlay.setBackgroundColor(selected
                ? (theme.accent & 0x00FFFFFF) | 0x66000000
                : Color.TRANSPARENT);
        check.setVisibility(selected ? View.VISIBLE : View.GONE);
        overlay.animate().cancel();
        check.animate().cancel();
        if (changed && animationsEnabled()) {
            overlay.setAlpha(0f);
            overlay.animate().alpha(1f).setDuration(160).start();
            if (selected) {
                check.setAlpha(0f);
                check.setScaleX(0.6f);
                check.setScaleY(0.6f);
                check.animate().alpha(1f).scaleX(1f).scaleY(1f)
                        .setDuration(180).start();
            } else {
                check.setAlpha(1f);
                check.setScaleX(1f);
                check.setScaleY(1f);
            }
        } else {
            overlay.setAlpha(1f);
            check.setAlpha(1f);
            check.setScaleX(1f);
            check.setScaleY(1f);
        }
        cell.setContentDescription(item.name
                + (selected ? ", sélectionné" : ""));
    }

    private void onMediaClicked(MediaItem item, List<MediaItem> context,
                                int indexInContext, boolean trashedContext) {
        onMediaClicked(item, context, indexInContext, trashedContext, null);
    }

    private void onMediaClicked(MediaItem item, List<MediaItem> context,
                                int indexInContext, boolean trashedContext,
                                View cell) {
        if (pickingCoverForAlbumId != null) {
            store.setAlbumCover(pickingCoverForAlbumId, item.uri);
            toast("Couverture de « " + currentAlbumName + " » mise à jour");
            pickingCoverForAlbumId = null;
            showScreen(SCR_ALBUMS, true);
            return;
        }
        if (!selection.isEmpty()) {
            toggleSelection(item);
            return;
        }
        if (openingViewer) return;
        MediaHolder.items = new ArrayList<>(context);
        MediaHolder.index = Math.max(0, PerfLogic.clampIndex(
                indexInContext, MediaHolder.items.size()));
        MediaHolder.trashed = trashedContext;
        openViewer(cell);
    }

    /** Photos : en-têtes de jour + rangées de cellules. */
    private class PhotosAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return photoRows.size();
        }

        @Override
        public Object getItem(int position) {
            return photoRows.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public int getViewTypeCount() {
            return 2;
        }

        @Override
        public int getItemViewType(int position) {
            return photoRows.get(position) instanceof CleanLogic.DayGroup ? 0 : 1;
        }

        @Override
        @SuppressWarnings("unchecked")
        public View getView(int position, View convertView, ViewGroup parent) {
            Object rowData = photoRows.get(position);
            if (rowData instanceof CleanLogic.DayGroup) {
                CleanLogic.DayGroup group = (CleanLogic.DayGroup) rowData;
                LinearLayout header;
                TextView title;
                TextView weekday;
                FrameLayout dayButton;
                if (convertView instanceof LinearLayout
                        && ((LinearLayout) convertView).getChildCount() == 3
                        && ((LinearLayout) convertView).getChildAt(2)
                                instanceof FrameLayout) {
                    header = (LinearLayout) convertView;
                    title = (TextView) header.getChildAt(0);
                    weekday = (TextView) header.getChildAt(1);
                    dayButton = (FrameLayout) header.getChildAt(2);
                } else {
                    header = row();
                    header.setPadding(dp(16), dp(18), dp(12), dp(10));
                    title = text("", 20, theme.text, true);
                    weekday = text("", 14, theme.muted, false);
                    weekday.setPadding(dp(8), dp(4), 0, 0);
                    weekday.setLayoutParams(weight(1f));
                    dayButton = new FrameLayout(MainActivity.this);
                    dayButton.setLayoutParams(
                            new LinearLayout.LayoutParams(dp(44), dp(44)));
                    header.addView(title);
                    header.addView(weekday);
                    header.addView(dayButton);
                }
                title.setText(group.title);
                weekday.setText(group.weekday);
                // Cercle du jour (0.7.1, lot 2) : plus petit, contour
                // visible, coche toujours présente — pleine si tout
                // le jour est sélectionné, accent si partiel, en
                // filigrane si rien ne l'est. Avant : disque gris
                // vide, rien ne disait que c'était un bouton.
                boolean daySelected = SelectionLogic.isGroupFullySelected(
                        selection, group.items);
                boolean dayPartial = SelectionLogic
                        .isGroupPartiallySelected(selection, group.items);
                dayButton.removeAllViews();
                View circle = new View(MainActivity.this);
                GradientDrawable circleBg = new GradientDrawable();
                circleBg.setShape(GradientDrawable.OVAL);
                circleBg.setColor(daySelected ? theme.accent
                        : theme.dark ? 0xFF2A2A33 : 0xFFD8D8E0);
                circleBg.setStroke(dp(2), daySelected || dayPartial
                        ? theme.accent : theme.muted);
                circle.setBackground(circleBg);
                FrameLayout.LayoutParams circleParams =
                        new FrameLayout.LayoutParams(dp(30), dp(30));
                circleParams.gravity = Gravity.CENTER;
                dayButton.addView(circle, circleParams);
                TextView dayCheck = text("✓", 15,
                        daySelected ? theme.onAccent
                                : dayPartial ? theme.accent : theme.muted,
                        true);
                dayCheck.setGravity(Gravity.CENTER);
                if (!daySelected && !dayPartial) dayCheck.setAlpha(0.55f);
                FrameLayout.LayoutParams checkParams =
                        new FrameLayout.LayoutParams(dp(30), dp(30));
                checkParams.gravity = Gravity.CENTER;
                dayButton.addView(dayCheck, checkParams);
                dayButton.setContentDescription(daySelected
                        ? "Désélectionner tout le jour " + group.title
                        : "Sélectionner tout le jour " + group.title);
                dayButton.setOnClickListener(v -> {
                    // Médias chargés/affichés du jour uniquement : en
                    // pagination partielle, les pages non chargées ne
                    // sont pas sélectionnées en secret.
                    SelectionLogic.toggleGroup(selection, group.items);
                    updateSelectionBar();
                    notifyCellAdapters();
                });
                return header;
            }
            Object[] chunkData = (Object[]) rowData;
            int chunkStart = (Integer) chunkData[0];
            List<MediaItem> chunk = (List<MediaItem>) chunkData[1];
            int columns = store.gridColumns();
            LinearLayout rowLayout;
            if (convertView instanceof LinearLayout
                    && ((LinearLayout) convertView).getChildCount() == columns) {
                rowLayout = (LinearLayout) convertView;
            } else {
                rowLayout = row();
                rowLayout.setGravity(Gravity.TOP);
                for (int i = 0; i < columns; i++) {
                    FrameLayout cell = makeCell();
                    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                            0, dp(100), 1f);
                    params.setMargins(dp(1), dp(1), dp(1), dp(1));
                    cell.setLayoutParams(params);
                    rowLayout.addView(cell);
                }
            }
            int width = parent.getWidth() > 0 ? parent.getWidth() : dp(360);
            int cellSize = width / columns;
            for (int i = 0; i < columns; i++) {
                FrameLayout cell = (FrameLayout) rowLayout.getChildAt(i);
                LinearLayout.LayoutParams params =
                        (LinearLayout.LayoutParams) cell.getLayoutParams();
                params.height = cellSize;
                cell.setLayoutParams(params);
                if (i < chunk.size()) {
                    cell.setVisibility(View.VISIBLE);
                    MediaItem item = chunk.get(i);
                    bindCell(cell, item, displayedPhotos,
                            chunkStart + i, false);
                } else {
                    cell.setVisibility(View.INVISIBLE);
                }
            }
            return rowLayout;
        }
    }

    /** Grille simple de cellules (listes, recherche). */
    private class CellsAdapter extends BaseAdapter {
        private final boolean search;

        CellsAdapter(boolean search) {
            this.search = search;
        }

        private List<MediaItem> items() {
            return search ? displayedSearch : displayedList;
        }

        @Override
        public int getCount() {
            return items().size();
        }

        @Override
        public Object getItem(int position) {
            return items().get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            FrameLayout cell = convertView instanceof FrameLayout
                    ? (FrameLayout) convertView : makeCell();
            int columns = store.gridColumns();
            int width = parent.getWidth() > 0 ? parent.getWidth() : dp(360);
            cell.setLayoutParams(new GridView.LayoutParams(
                    GridView.LayoutParams.MATCH_PARENT, width / columns));
            boolean trashedContext = !search && listMode == LIST_TRASH;
            bindCell(cell, items().get(position), items(), position, trashedContext);
            return cell;
        }
    }

    // ---- Écran Albums ----------------------------------------------------------
    private View buildAlbumsScreen() {
        LinearLayout layout = column();
        layout.addView(screenHeader("Albums"));

        LinearLayout tools = row();
        tools.setPadding(dp(16), dp(2), dp(16), dp(10));
        EditText search = new EditText(this);
        search.setHint("Rechercher");
        search.setText(albumQuery);
        search.setSelection(albumQuery.length());
        search.setTextColor(theme.text);
        search.setHintTextColor(theme.muted);
        search.setSingleLine(true);
        search.setTextSize(15);
        search.setBackground(rounded(theme.card, 26));
        search.setPadding(dp(18), dp(12), dp(18), dp(12));
        LinearLayout.LayoutParams searchParams = weight(1f);
        searchParams.setMargins(0, 0, dp(10), 0);
        search.setLayoutParams(searchParams);
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                albumQuery = s.toString();
                scrollKeeper.reset("albums");
                refresh();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        // Icône loupe vectorielle de l'app (0.7.1), pas d'emoji.
        IconView albumSearchIcon = new IconView(this, IconView.SEARCH,
                theme.muted);
        LinearLayout.LayoutParams albumIconParams =
                new LinearLayout.LayoutParams(dp(30), dp(30));
        albumIconParams.gravity = Gravity.CENTER_VERTICAL;
        albumIconParams.setMargins(0, 0, dp(8), 0);
        tools.addView(albumSearchIcon, albumIconParams);
        tools.addView(search);
        FrameLayout add = circleButton(IconView.PLUS, theme.text, theme.card, 50,
                v -> createAlbumFlow());
        add.setContentDescription("Créer un album");
        tools.addView(add);
        FrameLayout grid = circleButton(IconView.GRID, theme.text, theme.card, 50,
                v -> {
                    int cols = store.albumColumns();
                    setColumns(false, cols >= 4 ? 2 : cols + 1);
                });
        grid.setContentDescription("Colonnes des albums");
        LinearLayout.LayoutParams gridParams =
                new LinearLayout.LayoutParams(dp(50), dp(50));
        gridParams.setMargins(dp(8), 0, 0, 0);
        grid.setLayoutParams(gridParams);
        tools.addView(grid);
        FrameLayout sort = circleButton(IconView.SORT, theme.text, theme.card, 50,
                v -> chooseAlbumSort());
        sort.setContentDescription("Trier les albums");
        LinearLayout.LayoutParams sortParams =
                new LinearLayout.LayoutParams(dp(50), dp(50));
        sortParams.setMargins(dp(8), 0, 0, 0);
        sort.setLayoutParams(sortParams);
        tools.addView(sort);
        layout.addView(tools);

        albumsGrid = new GridView(this);
        albumsGrid.setNumColumns(store.albumColumns());
        albumsGrid.setHorizontalSpacing(dp(10));
        albumsGrid.setVerticalSpacing(dp(10));
        albumsGrid.setPadding(dp(16), dp(4), dp(16), dp(112));
        albumsGrid.setClipToPadding(false);
        albumsAdapter = new AlbumsAdapter();
        albumsGrid.setAdapter(albumsAdapter);
        scrollKeeper.register(albumsGrid, "albums");
        installPinch(albumsGrid, false);
        FrameLayout albumsBox = new FrameLayout(this);
        albumsBox.addView(albumsGrid, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        albumsBox.addView(fastHandle(albumsGrid,
                listFastModel(albumsGrid, new FastLabel() {
                    @Override public String[] label(int index) {
                        if (index >= displayedAlbums.size()) return null;
                        MediaStoreHelper.Album album =
                                displayedAlbums.get(index);
                        return new String[]{album.name,
                                CleanLogic.formatCount(album.count)
                                        + (album.count > 1
                                                ? " éléments" : " élément")};
                    }

                    @Override public String thumb(int index) {
                        return index < displayedAlbums.size()
                                ? displayedAlbums.get(index).coverUri
                                : null;
                    }
                })), new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        layout.addView(albumsBox, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        return layout;
    }

    private void chooseAlbumSort() {
        String[] labels = {"Nom", "Nombre d'éléments", "Récents d'abord"};
        new NiceDialog.Builder(this)
                .setTitle("Trier les albums")
                .setSingleChoiceItems(labels, store.albumSort(), (dialog, which) -> {
                    store.setAlbumSort(which);
                    dialog.dismiss();
                    scrollKeeper.reset("albums");
                    refresh();
                })
                .show();
    }

    /**
     * Créer un album : MediaStore ne connaît un album que par ses médias,
     * donc on nomme l'album puis on choisit les photos à y copier.
     */
    private void createAlbumFlow() {
        EditText input = new EditText(this);
        input.setHint("Nom du nouvel album");
        input.setSingleLine(true);
        new NiceDialog.Builder(this)
                .setTitle("Créer un album")
                .setMessage("Nommez l'album, puis choisissez les photos à y mettre "
                        + "(appui long pour sélectionner).")
                .setView(input)
                .setNegativeButton("Annuler", null)
                .setPositiveButton("Continuer", (dialog, which) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) {
                        toast("Nom d'album vide");
                        return;
                    }
                    pendingNewAlbum = name;
                    clearSelectionQuietly();
                    showScreen(SCR_PHOTOS, true);
                    toast("Sélectionnez les photos pour « " + name
                            + " » (appui long), puis touchez Créer");
                })
                .show();
    }

    private class AlbumsAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return displayedAlbums.size();
        }

        @Override
        public Object getItem(int position) {
            return displayedAlbums.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            FrameLayout card;
            ImageView cover;
            TextView name;
            TextView count;
            TextView pin;
            if (convertView instanceof FrameLayout) {
                card = (FrameLayout) convertView;
                cover = (ImageView) card.getChildAt(0);
                LinearLayout texts = (LinearLayout) ((FrameLayout) card.getChildAt(2))
                        .getChildAt(0);
                name = (TextView) texts.getChildAt(0);
                count = (TextView) texts.getChildAt(1);
                pin = (TextView) card.getChildAt(3);
            } else {
                card = new FrameLayout(MainActivity.this);
                card.setBackgroundColor(theme.card);
                clipRounded(card, 20);
                cover = new ImageView(MainActivity.this);
                cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
                card.addView(cover, new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT));
                View gradient = new View(MainActivity.this);
                GradientDrawable grad = new GradientDrawable(
                        GradientDrawable.Orientation.TOP_BOTTOM,
                        new int[]{Color.TRANSPARENT, 0xCC000000}); // 0.7.1 : lisible sur image claire
                gradient.setBackground(grad);
                FrameLayout.LayoutParams gradParams = new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, dp(96));
                gradParams.gravity = Gravity.BOTTOM;
                card.addView(gradient, gradParams);
                FrameLayout textBox = new FrameLayout(MainActivity.this);
                LinearLayout texts = column();
                texts.setGravity(Gravity.CENTER_HORIZONTAL);
                name = text("", 15, Color.WHITE, true);
                name.setGravity(Gravity.CENTER);
                name.setSingleLine(true);
                // Ellipse en fin (0.7.1) : avant, texte centré rogné
                // des deux côtés sans « … ».
                name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                name.setShadowLayer(dp(3), 0, dp(1), 0xCC000000);
                count = text("", 12, 0xFFD8D8DE, false);
                count.setGravity(Gravity.CENTER);
                texts.addView(name);
                texts.addView(count);
                FrameLayout.LayoutParams textsParams = new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT);
                textsParams.gravity = Gravity.BOTTOM;
                textsParams.setMargins(dp(12), 0, dp(12), dp(10));
                textBox.addView(texts, textsParams);
                card.addView(textBox, new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT));
                pin = text("●", 13, theme.accent, false);
                FrameLayout.LayoutParams pinParams = new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT);
                pinParams.gravity = Gravity.TOP | Gravity.END;
                pinParams.setMargins(0, dp(6), dp(8), 0);
                card.addView(pin, pinParams);
            }
            int columns = Math.max(1, albumsGrid.getNumColumns());
            int width = parent.getWidth() > 0 ? parent.getWidth() : dp(360);
            int cardSize = (width - dp(32) - dp(10) * (columns - 1)) / columns;
            card.setLayoutParams(new GridView.LayoutParams(
                    GridView.LayoutParams.MATCH_PARENT,
                    Math.round(cardSize * 1.2f))); // portrait, comme la référence
            // Coins arrondis après recyclage/redimensionnement
            // (0.7.1) : l'outline n'était pas invalidé.
            card.invalidateOutline();

            MediaStoreHelper.Album album = displayedAlbums.get(position);
            Map<String, String> covers = store.albumCovers();
            String coverUri = covers.get(album.bucketId);
            if (coverUri == null) coverUri = album.coverUri;
            if (coverUri != null) {
                ThumbLoader.get(MainActivity.this).load(coverUri, cover, 420);
            } else {
                cover.setImageBitmap(null);
            }
            name.setText(album.name);
            count.setText(CleanLogic.formatCount(album.count));
            pin.setVisibility(store.isPinned(album.bucketId)
                    ? View.VISIBLE : View.GONE);
            card.setOnClickListener(v -> {
                if (album.bucketId.isEmpty()) {
                    showScreen(SCR_PHOTOS, true); // « Récents »
                } else {
                    openList(LIST_ALBUM, album.bucketId, album.name);
                }
            });
            card.setOnLongClickListener(v -> {
                if (!album.bucketId.isEmpty()) showAlbumMenu(album);
                return true;
            });
            return card;
        }
    }

    private void showAlbumMenu(MediaStoreHelper.Album album) {
        boolean pinned = store.isPinned(album.bucketId);
        String[] options = {
                pinned ? "Désépingler l'album" : "Épingler l'album",
                "Choisir la couverture…",
                "Couverture automatique",
                "Mettre l'album au coffre"
        };
        new NiceDialog.Builder(this)
                .setTitle(album.name)
                .setItems(options, (dialog, which) -> {
                    if (which == 0) {
                        boolean now = store.togglePinned(album.bucketId);
                        toast(now ? "Album épinglé" : "Album désépinglé");
                        refresh();
                    } else if (which == 1) {
                        pickingCoverForAlbumId = album.bucketId;
                        currentAlbumName = album.name;
                        openList(LIST_ALBUM, album.bucketId, album.name);
                        toast("Touchez la photo de couverture");
                    } else if (which == 2) {
                        store.setAlbumCover(album.bucketId, null);
                        toast("Couverture automatique rétablie");
                        refresh();
                    } else {
                        List<MediaItem> items = new ArrayList<>();
                        for (MediaItem item : allMedia) {
                            if (item.bucketId.equals(album.bucketId)) items.add(item);
                        }
                        moveItemsToVault(items);
                    }
                })
                .show();
    }

    // ---- Écran liste (favoris, vidéos, corbeille, album) -----------------------
    private View buildListScreen() {
        LinearLayout layout = column();
        LinearLayout header = row();
        header.setPadding(dp(12), dp(12), dp(16), dp(8));
        FrameLayout back = circleButton(IconView.CHEVRON, theme.text, theme.card, 44,
                v -> goBackFromList());
        back.setRotation(180f);
        header.addView(back);
        LinearLayout titles = column();
        titles.setPadding(dp(14), 0, 0, 0);
        titles.setLayoutParams(weight(1f));
        listTitle = text("", 24, theme.text, true);
        listSubtitle = text("", 13, theme.muted, false);
        titles.addView(listTitle);
        titles.addView(listSubtitle);
        header.addView(titles);
        TextView menu = text("⋮", 24, theme.text, true);
        menu.setPadding(dp(12), dp(4), dp(6), dp(4));
        menu.setOnClickListener(v -> showListMenu());
        header.addView(menu);
        layout.addView(header);

        listGrid = new GridView(this);
        listGrid.setNumColumns(store.gridColumns());
        listGrid.setHorizontalSpacing(dp(2));
        listGrid.setVerticalSpacing(dp(2));
        listGrid.setPadding(dp(2), 0, dp(2), dp(168));
        listGrid.setClipToPadding(false);
        listAdapter = new CellsAdapter(false);
        listGrid.setAdapter(listAdapter);
        scrollKeeper.register(listGrid, "list");
        installPinch(listGrid, true);
        FrameLayout listBox = new FrameLayout(this);
        listBox.addView(listGrid, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        listBox.addView(fastHandle(listGrid,
                listFastModel(listGrid, datedLabel(() -> displayedList))),
                new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        layout.addView(listBox, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        return layout;
    }

    private void openList(int mode, String albumId, String albumName) {
        boolean different = mode != listMode
                || (albumId == null ? currentAlbumId != null
                        : !albumId.equals(currentAlbumId));
        if (different) scrollKeeper.reset("list");
        listMode = mode;
        currentAlbumId = albumId;
        currentAlbumName = albumName;
        clearSelectionQuietly();
        showScreen(SCR_LIST, true);
    }

    private void goBackFromList() {
        clearSelectionQuietly();
        pickingCoverForAlbumId = null;
        if (listMode == LIST_ALBUM) showScreen(SCR_ALBUMS, true);
        else showScreen(SCR_SEARCH, true);
    }

    private void showListMenu() {
        List<String> options = new ArrayList<>();
        options.add("Trier par… (" + sortLabel(store.sortMode()) + ")");
        options.add("Taille de la grille… (" + store.gridColumns() + " colonnes)");
        if (listMode == LIST_ALBUM && currentAlbumId != null) {
            options.add(store.isPinned(currentAlbumId)
                    ? "Désépingler l'album" : "Épingler l'album");
            options.add("Choisir la couverture…");
        }
        if (listMode == LIST_TRASH && !displayedList.isEmpty()) {
            options.add("Tout restaurer");
            options.add("Tout supprimer définitivement");
        }
        new NiceDialog.Builder(this)
                .setTitle(listTitle.getText())
                .setItems(options.toArray(new String[0]), (dialog, which) -> {
                    String choice = options.get(which);
                    if (choice.startsWith("Trier")) chooseSort();
                    else if (choice.startsWith("Taille")) chooseGridSize();
                    else if (choice.contains("épingler")) {
                        store.togglePinned(currentAlbumId);
                        refresh();
                    } else if (choice.startsWith("Choisir")) {
                        pickingCoverForAlbumId = currentAlbumId;
                        toast("Touchez la photo de couverture");
                    } else if (choice.equals("Tout restaurer")) {
                        if (!MediaOps.requestTrash(this,
                                new ArrayList<>(displayedList), false, REQ_TRASH)) {
                            toast("Restauration indisponible");
                        }
                    } else if (choice.equals("Tout supprimer définitivement")) {
                        confirmDeleteAllTrash();
                    }
                })
                .show();
    }

    private void confirmDeleteAllTrash() {
        new NiceDialog.Builder(this)
                .setTitle("Vider la corbeille ?")
                .setMessage(displayedList.size()
                        + " élément(s) seront effacés définitivement.")
                .setNegativeButton("Annuler", null)
                .setPositiveButton("Tout supprimer", (dialog, which) -> {
                    if (!MediaOps.requestDelete(this,
                            new ArrayList<>(displayedList), REQ_DELETE)) {
                        int deleted = MediaOps.deleteDirect(this, displayedList);
                        toast(deleted + " supprimé(s)");
                        loadMedia();
                    }
                })
                .show();
    }

    // ---- Données ---------------------------------------------------------------
    /**
     * Chargement paresseux : première page de métadonnées seulement
     * (240 médias), affichée dès qu'elle arrive. Les pages suivantes
     * sont chargées au défilement, une page d'avance maximum.
     */
    private void loadMedia() {
        if (loadingPage) {
            reloadRequested = true;
            return;
        }
        if (fullLoaded) { // après une opération : recharger complet
            fullLoaded = false;
            ensureFullMedia();
            return;
        }
        loadingPage = true;
        hasMorePages = true;
        // Rechargement (retour visionneuse/éditeur…) : relire au
        // moins autant de médias qu'avant, sinon une position
        // profonde dans Photos serait perdue (0.4.5).
        final int limit = Math.max(PerfLogic.PAGE_SIZE, allMedia.size());
        new Thread(() -> {
            List<MediaItem> page = MediaStoreHelper.queryPage(
                    this, false, 0, limit);
            // Page complète (petite bibliothèque) : cache salutation
            // rempli ici, en arrière-plan, jamais à l'ouverture.
            if (page.size() < limit) updateGreetingCache(page);
            runOnUiThread(() -> {
                loadingPage = false;
                allMedia = page;
                hasMorePages = page.size() >= limit;
                albums = MediaStoreHelper.albumsOf(allMedia);
                dataLoaded = true;
                refresh();
                updateLoading();
                maybeStartAi();
                if (fullLoadRequested) {
                    fullLoadRequested = false;
                    ensureFullMedia();
                } else if (reloadRequested) {
                    reloadRequested = false;
                    loadMedia();
                }
            });
        }).start();
    }

    private void loadNextPage() {
        if (loadingPage || fullLoaded || !hasMorePages) return;
        loadingPage = true;
        final int offset = allMedia.size();
        new Thread(() -> {
            List<MediaItem> page = MediaStoreHelper.queryPage(
                    this, false, offset, PerfLogic.PAGE_SIZE);
            runOnUiThread(() -> {
                loadingPage = false;
                if (fullLoaded) return;
                // Évite les doublons si la bibliothèque a bougé entre pages.
                Set<String> known = new HashSet<>();
                for (MediaItem item : allMedia) known.add(item.uri);
                for (MediaItem item : page) {
                    if (!known.contains(item.uri)) allMedia.add(item);
                }
                hasMorePages = page.size() >= PerfLogic.PAGE_SIZE;
                albums = MediaStoreHelper.albumsOf(allMedia);
                refresh();
                if (fullLoadRequested) {
                    fullLoadRequested = false;
                    ensureFullMedia();
                } else if (reloadRequested) {
                    reloadRequested = false;
                    loadMedia();
                }
            });
        }).start();
    }

    /**
     * Métadonnées complètes, à la demande seulement (albums avec
     * compteurs justes, recherche, Super Delete, favoris, tris
     * nom/taille, corbeille). Jamais de bitmaps : ~11 000 lignes
     * légères, chargées en arrière-plan, l'écran reste réactif.
     */
    private void ensureFullMedia() {
        if (loadingPage && !fullLoaded) {
            fullLoadRequested = true;
            return;
        }
        if (fullLoaded) {
            refresh();
            return;
        }
        loadingPage = true;
        new Thread(() -> {
            List<MediaItem> all = MediaStoreHelper.queryAll(this, false);
            List<MediaItem> trashed = Build.VERSION.SDK_INT >= 30
                    ? MediaStoreHelper.queryAll(this, true)
                    : new ArrayList<>();
            // Bibliothèque complète déjà en main : cache salutation
            // (total + souvenirs) pour les prochaines ouvertures.
            updateGreetingCache(all);
            runOnUiThread(() -> {
                loadingPage = false;
                allMedia = all;
                trashedMedia = trashed;
                albums = MediaStoreHelper.albumsOf(allMedia);
                fullLoaded = true;
                hasMorePages = false;
                dataLoaded = true;
                refresh();
                updateLoading();
                // Écrans reconstruits avec les compteurs complets.
                if (screen == SCR_SEARCH || screen == SCR_CLEAN
                        || screen == SCR_EPHEMERAL) {
                    showScreen(screen, false);
                }
                maybeStartAi();
                if (reloadRequested) {
                    reloadRequested = false;
                    loadMedia();
                }
            });
        }).start();
    }

    private List<MediaItem> applyFilter(List<MediaItem> items) {
        int filter = store.mediaFilter();
        if (filter == 0) return new ArrayList<>(items);
        List<MediaItem> out = new ArrayList<>();
        for (MediaItem item : items) {
            if (filter == 1 && !item.isVideo) out.add(item);
            if (filter == 2 && item.isVideo) out.add(item);
        }
        return out;
    }

    /** Identités des rangées Photos (premier média de chaque rangée). */
    private List<String> photoRowKeys() {
        List<String> keys = new ArrayList<>();
        for (Object row : photoRows) {
            if (row instanceof CleanLogic.DayGroup) {
                CleanLogic.DayGroup group = (CleanLogic.DayGroup) row;
                keys.add(group.items.isEmpty() ? "jour"
                        : group.items.get(0).uri);
            } else {
                @SuppressWarnings("unchecked")
                List<MediaItem> items =
                        (List<MediaItem>) ((Object[]) row)[1];
                keys.add(items.isEmpty() ? "" : items.get(0).uri);
            }
        }
        return keys;
    }

    private List<String> itemKeys(List<MediaItem> items) {
        List<String> keys = new ArrayList<>();
        for (MediaItem item : items) keys.add(item.uri);
        return keys;
    }

    /**
     * Ré-ancre une grille après refresh : même élément visible, ou le
     * voisin qui prend sa place s'il a disparu. Jamais de retour en
     * haut après une action.
     */
    private void reanchor(GridView grid, String key, int[] saved,
                          String anchor, List<String> newKeys,
                          int columns) {
        if (grid == null || saved == null) return;
        int index = ScrollLogic.restoreIndex(saved[0], anchor, newKeys);
        if (index < 0) return;
        int width = grid.getWidth() > 0 ? grid.getWidth() : dp(360);
        int rowHeight = Math.max(1, width / Math.max(1, columns));
        int top = ScrollLogic.restoreTop(saved[1], rowHeight);
        scrollKeeper.setAbsPosition(key, index, top);
        scrollKeeper.restore(grid);
    }

    private void refresh() {
        // Ancres avant recalcul : position + identité du premier
        // élément visible de chaque grille (0.4.5).
        scrollKeeper.captureAll();
        int[] photosSaved = scrollKeeper.absPosition("photos");
        List<String> oldPhotoKeys = photoRowKeys();
        String photosAnchor = photosSaved != null
                && photosSaved[0] >= 0
                && photosSaved[0] < oldPhotoKeys.size()
                ? oldPhotoKeys.get(photosSaved[0]) : null;
        int[] albumsSaved = scrollKeeper.absPosition("albums");
        String albumsAnchor = albumsSaved != null
                && albumsSaved[0] >= 0
                && albumsSaved[0] < displayedAlbums.size()
                ? displayedAlbums.get(albumsSaved[0]).bucketId : null;
        int[] listSaved = scrollKeeper.absPosition("list");
        String listAnchor = listSaved != null
                && listSaved[0] >= 0
                && listSaved[0] < displayedList.size()
                ? displayedList.get(listSaved[0]).uri : null;
        int[] searchSaved = scrollKeeper.absPosition("search-results");
        String searchAnchor = searchSaved != null
                && searchSaved[0] >= 0
                && searchSaved[0] < displayedSearch.size()
                ? displayedSearch.get(searchSaved[0]).uri : null;
        if (!fullLoaded && dataLoaded
                && (store.sortMode() != MediaLogic.SORT_DATE
                || store.mediaFilter() != 0)) {
            ensureFullMedia();
        }
        // Photos.
        displayedPhotos = applyFilter(allMedia);
        MediaLogic.sort(displayedPhotos, store.sortMode());
        photoRows = new ArrayList<>();
        int columns = store.gridColumns();
        if (store.sortMode() == MediaLogic.SORT_DATE) {
            int offset = 0;
            for (CleanLogic.DayGroup group
                    : CleanLogic.groupByDay(displayedPhotos, System.currentTimeMillis())) {
                photoRows.add(group);
                for (int i = 0; i < group.items.size(); i += columns) {
                    photoRows.add(new Object[]{offset + i,
                            new ArrayList<>(group.items.subList(
                                    i, Math.min(i + columns, group.items.size())))});
                }
                offset += group.items.size();
            }
        } else {
            for (int i = 0; i < displayedPhotos.size(); i += columns) {
                photoRows.add(new Object[]{i,
                        new ArrayList<>(displayedPhotos.subList(
                                i, Math.min(i + columns, displayedPhotos.size())))});
            }
        }
        if (photosAdapter != null) photosAdapter.notifyDataSetChanged();
        if (photosList != null && photosFastFraction >= 0) {
            // Glissement rapide en cours (ou en attente du chargement
            // complet) : la fraction visée prime sur le ré-ancrage,
            // sinon l'arrivée des métadonnées ramènerait en arrière.
            int index = ScrollLogic.indexForFraction(
                    photosFastFraction, displayedPhotos.size());
            if (index >= 0) {
                int row = photoRowForItem(index);
                photosList.setSelection(row);
                scrollKeeper.setAbsPosition("photos", row, 0);
            }
            if (fullLoaded) photosFastFraction = -1;
        } else if (photosList != null && photosSaved != null
                && !(dragAnchorIndex >= 0
                        && dragScrollView == photosList)) {
            // Pendant un glisser de sélection, la position est tenue
            // par le geste : restaurer l'ancre ici (pagination qui
            // arrive en plein geste) faisait sauter la grille en
            // arrière sous le doigt (0.7.10).
            // Changement de colonnes : la rangée de l'ancre peut avoir
            // bougé ; sinon l'ancre (ou son voisin) reste à l'écran.
            List<String> newKeys = photoRowKeys();
            int index = ScrollLogic.restoreIndex(
                    photosSaved[0], photosAnchor, newKeys);
            if (index < 0 && photosAnchor != null) {
                index = -1;
            }
            if (photosAnchor != null && !newKeys.contains(photosAnchor)) {
                int itemIndex = -1;
                for (int i = 0; i < displayedPhotos.size(); i++) {
                    if (displayedPhotos.get(i).uri.equals(photosAnchor)) {
                        itemIndex = i;
                        break;
                    }
                }
                if (itemIndex >= 0) {
                    // Rangée contenant l'ancre (en-têtes de jour compris).
                    int seen = 0;
                    index = photosSaved[0];
                    for (int r = 0; r < photoRows.size(); r++) {
                        Object row = photoRows.get(r);
                        int size = row instanceof CleanLogic.DayGroup
                                ? 0
                                : ((List<?>) ((Object[]) row)[1]).size();
                        if (size > 0 && itemIndex < seen + size) {
                            index = r;
                            break;
                        }
                        seen += size;
                    }
                }
            }
            if (index >= 0) {
                int width = photosList.getWidth() > 0
                        ? photosList.getWidth() : dp(360);
                int top = ScrollLogic.restoreTop(photosSaved[1],
                        Math.max(1, width / Math.max(1, columns)));
                scrollKeeper.setAbsPosition("photos", index, top);
                scrollKeeper.restore(photosList);
            }
        }

        // Albums : « Récents » d'abord, épinglés ensuite, puis tri choisi.
        displayedAlbums = new ArrayList<>();
        if (!allMedia.isEmpty() && (albumQuery.trim().isEmpty()
                || MediaLogic.normalize("Récents")
                        .contains(MediaLogic.normalize(albumQuery.trim())))) {
            MediaStoreHelper.Album recents =
                    new MediaStoreHelper.Album("", "Récents", null);
            recents.count = allMedia.size();
            recents.coverUri = allMedia.get(0).uri;
            displayedAlbums.add(recents);
        }
        List<MediaStoreHelper.Album> sortedAlbums = new ArrayList<>(albums);
        Set<String> pinned = store.pinnedAlbums();
        Collections.sort(sortedAlbums, (a, b) -> {
            boolean pa = pinned.contains(a.bucketId);
            boolean pb = pinned.contains(b.bucketId);
            if (pa != pb) return pa ? -1 : 1;
            switch (store.albumSort()) {
                case 0:
                    return MediaLogic.normalize(a.name)
                            .compareTo(MediaLogic.normalize(b.name));
                case 1:
                    return Integer.compare(b.count, a.count);
                default:
                    return 0; // ordre MediaStore : récents d'abord
            }
        });
        for (MediaStoreHelper.Album album : sortedAlbums) {
            if (albumQuery.trim().isEmpty()
                    || MediaLogic.normalize(album.name)
                            .contains(MediaLogic.normalize(albumQuery.trim()))) {
                displayedAlbums.add(album);
            }
        }
        if (albumsGrid != null) {
            albumsGrid.setNumColumns(store.albumColumns());
            albumsAdapter.notifyDataSetChanged();
            List<String> albumKeys = new ArrayList<>();
            for (MediaStoreHelper.Album album : displayedAlbums) {
                albumKeys.add(album.bucketId);
            }
            reanchor(albumsGrid, "albums", albumsSaved, albumsAnchor,
                    albumKeys, store.albumColumns());
        }

        // Liste courante (seulement si l'écran liste est concerné).
        if (screen == SCR_LIST || fullLoaded) {
            displayedList = computeListItems();
        }
        MediaLogic.sort(displayedList, store.sortMode());
        if (listGrid != null) {
            listGrid.setNumColumns(store.gridColumns());
            listAdapter.notifyDataSetChanged();
            if (!(dragAnchorIndex >= 0
                    && dragScrollView == listGrid)) {
                reanchor(listGrid, "list", listSaved, listAnchor,
                        itemKeys(displayedList), store.gridColumns());
            }
        }
        updateListHeader();

        // Recherche (seulement avec requête ou métadonnées complètes).
        if (searchQuery.trim().isEmpty() || !fullLoaded) {
            displayedSearch = new ArrayList<>();
        } else {
            List<MediaItem> filtered = applyFilter(allMedia);
            displayedSearch = MediaLogic.filter(filtered, searchQuery);
            if (store.aiEnabled()) {
                String normalized = MediaLogic.normalize(searchQuery.trim());
                Set<String> seen = new HashSet<>();
                for (MediaItem item : displayedSearch) seen.add(item.uri);
                for (MediaItem item : filtered) {
                    if (!seen.contains(item.uri)
                            && AiIndex.matchesKeyword(
                                    aiIndex.categoriesOf(item), normalized)) {
                        displayedSearch.add(item);
                    }
                }
            }
        }
        // Texte dans les photos (0.7.12) : l'index OCR local des
        // captures alimente aussi la recherche principale, en une
        // passe, insensible aux accents. Rien n'est envoyé.
        if (!searchQuery.trim().isEmpty() && fullLoaded) {
            java.util.Map<String, String> ocr = ephemeral.ocrIndexMap();
            if (!ocr.isEmpty()) {
                String normalizedQuery =
                        MediaLogic.normalize(searchQuery.trim());
                Set<String> seen = new HashSet<>();
                for (MediaItem item : displayedSearch) seen.add(item.uri);
                for (MediaItem item : applyFilter(allMedia)) {
                    String text = ocr.get(item.uri);
                    if (!seen.contains(item.uri) && text != null
                            && MediaLogic.normalize(text)
                                    .contains(normalizedQuery)) {
                        displayedSearch.add(item);
                    }
                }
            }
        }
        if (store.placesEnabled() && !searchQuery.trim().isEmpty()
                && fullLoaded) {
            placeNamesByUri();
            if (placeSearchByUri != null && !placeSearchByUri.isEmpty()) {
                String normalizedQuery =
                        MediaLogic.normalize(searchQuery.trim());
                Set<String> seen = new HashSet<>();
                for (MediaItem item : displayedSearch) seen.add(item.uri);
                for (MediaItem item : applyFilter(allMedia)) {
                    String placeText = placeSearchByUri.get(item.uri);
                    if (!seen.contains(item.uri) && placeText != null
                            && (MediaLogic.normalize(placeText)
                                    .contains(normalizedQuery)
                                    || MediaLogic.normalize(placeText)
                                            .contains(normalizedQuery
                                                    .replace('.', ',')))) {
                        displayedSearch.add(item);
                    }
                }
            }
        }
        MediaLogic.sort(displayedSearch, store.sortMode());
        if (searchAdapter != null) searchAdapter.notifyDataSetChanged();
        if (!(dragAnchorIndex >= 0 && dragScrollView == searchGrid)) {
            reanchor(searchGrid, "search-results", searchSaved,
                    searchAnchor, itemKeys(displayedSearch),
                    store.gridColumns());
        }

        updateSelectionBar();
        updateEmptyState();
    }

    private List<MediaItem> computeListItems() {
        switch (listMode) {
            case LIST_FAVORITES: {
                Set<String> favs = store.favorites();
                List<MediaItem> out = new ArrayList<>();
                for (MediaItem item : applyFilter(allMedia)) {
                    if (favs.contains(item.uri)) out.add(item);
                }
                return out;
            }
            case LIST_VIDEOS: {
                List<MediaItem> out = new ArrayList<>();
                for (MediaItem item : allMedia) if (item.isVideo) out.add(item);
                return out;
            }
            case LIST_TRASH:
                return new ArrayList<>(trashedMedia);
            case LIST_AI:
                return aiIndex.itemsOfCategory(applyFilter(allMedia), aiCategory);
            case LIST_CUSTOM:
                return new ArrayList<>(customListItems);
            case LIST_ALBUM:
            default: {
                List<MediaItem> out = new ArrayList<>();
                if (currentAlbumId != null) {
                    for (MediaItem item : applyFilter(allMedia)) {
                        if (item.bucketId.equals(currentAlbumId)) out.add(item);
                    }
                }
                return out;
            }
        }
    }

    private void updateListHeader() {
        if (listTitle == null) return;
        String title;
        switch (listMode) {
            case LIST_FAVORITES: title = "Favoris"; break;
            case LIST_VIDEOS: title = "Vidéos"; break;
            case LIST_TRASH: title = "Corbeille"; break;
            case LIST_AI: title = AiIndex.categoryLabel(aiCategory); break;
            case LIST_CUSTOM: title = customListTitle; break;
            default: title = currentAlbumName == null ? "Album" : currentAlbumName;
        }
        if (pickingCoverForAlbumId != null) title = "Couverture de « " + title + " »";
        listTitle.setText(title);
        String subtitle = CleanLogic.formatCount(displayedList.size())
                + " élément" + (displayedList.size() > 1 ? "s" : "");
        if (listMode == LIST_TRASH) {
            subtitle += " · " + MediaLogic.formatSize(
                    CleanLogic.totalBytes(displayedList));
        }
        listSubtitle.setText(subtitle);
    }

    private void updateEmptyState() {
        if (emptyState == null) return;
        if (!hasAnyMediaPermission()) {
            showEmpty("Accès aux photos nécessaire",
                    "Pixelle affiche les photos et vidéos de votre téléphone. "
                            + "Autorisez l'accès pour les voir ici. Rien ne quitte l'appareil.",
                    "Autoriser l'accès", v -> requestMediaPermissions());
            return;
        }
        if (!dataLoaded) {
            emptyState.setVisibility(View.GONE);
            return;
        }
        switch (screen) {
            case SCR_PHOTOS:
                if (displayedPhotos.isEmpty()) {
                    if (hasPartialPermission()) {
                        showEmpty("Accès limité",
                                "Vous avez autorisé seulement certaines photos. "
                                        + "Vous pouvez en ajouter ou tout autoriser.",
                                "Choisir les photos", v -> requestMediaPermissions());
                    } else {
                        showEmpty("Aucun média",
                                "Aucune photo ni vidéo trouvée sur cet appareil.",
                                null, null);
                    }
                    return;
                }
                break;
            case SCR_ALBUMS:
                if (displayedAlbums.isEmpty()) {
                    showEmpty("Aucun album",
                            albumQuery.trim().isEmpty()
                                    ? "Aucune photo ni vidéo trouvée sur cet appareil."
                                    : "Aucun album ne correspond à « "
                                            + albumQuery.trim() + " ».",
                            null, null);
                    return;
                }
                break;
            case SCR_LIST:
                if (displayedList.isEmpty()) {
                    if (listMode == LIST_FAVORITES) {
                        showEmpty("Aucun favori",
                                "Touchez le cœur dans la visionneuse, ou glissez "
                                        + "une carte vers le haut dans Super Delete.",
                                null, null);
                    } else if (listMode == LIST_TRASH) {
                        showEmpty("Corbeille vide",
                                Build.VERSION.SDK_INT >= 30
                                        ? "Les médias mis à la corbeille apparaîtront ici. "
                                        + "Android les efface définitivement après 30 jours."
                                        : "Cette version d'Android n'a pas de corbeille MediaStore.",
                                null, null);
                    } else if (listMode == LIST_VIDEOS) {
                        showEmpty("Aucune vidéo",
                                "Aucune vidéo trouvée sur cet appareil.", null, null);
                    } else {
                        showEmpty("Album vide", "Cet album ne contient aucun média.",
                                null, null);
                    }
                    return;
                }
                break;
            default:
                break;
        }
        emptyState.setVisibility(View.GONE);
    }

    private void showEmpty(String title, String body, String buttonLabel,
                           View.OnClickListener listener) {
        emptyTitle.setText(title);
        emptyText.setText(body);
        if (buttonLabel != null) {
            emptyButton.setVisibility(View.VISIBLE);
            emptyButton.setText(buttonLabel);
            emptyButton.setOnClickListener(listener);
        } else {
            emptyButton.setVisibility(View.GONE);
        }
        emptyState.setVisibility(View.VISIBLE);
    }

    // ---- Sélection multiple -----------------------------------------------------
    /**
     * Panneau bas flottant de sélection (0.4.3), comme la capture :
     * grande carte sombre très arrondie au-dessus de la barre gestuelle,
     * « Sélectionnés N » + ✕, puis les actions icône + libellé.
     * Il remplace la navigation basse pendant la sélection.
     */
    private void buildSelectionBar(FrameLayout root) {
        selectionBar = column();
        selectionBar.setBackground(rounded(
                theme.dark ? 0xF21C1C22 : 0xF2FFFFFF, 30));
        selectionBar.setPadding(dp(18), dp(14), dp(18), dp(16));
        selectionBar.setElevation(dp(12));
        selectionBar.setVisibility(View.GONE);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT);
        params.gravity = Gravity.BOTTOM;
        params.setMargins(dp(14), 0, dp(14), dp(14));
        root.addView(selectionBar, params);
    }

    /** Une action du panneau : icône blanche + libellé dessous. */
    private LinearLayout selectionAction(int icon, String label,
                                         View.OnClickListener listener) {
        LinearLayout action = column();
        action.setGravity(Gravity.CENTER);
        action.setPadding(dp(2), dp(8), dp(2), dp(2));
        action.setContentDescription(label);
        IconView iconView = new IconView(this, icon, theme.text);
        action.addView(iconView, new LinearLayout.LayoutParams(dp(27), dp(27)));
        TextView labelView = text(label, 12, theme.text, false);
        labelView.setGravity(Gravity.CENTER);
        labelView.setSingleLine(true);
        labelView.setPadding(0, dp(5), 0, 0);
        action.addView(labelView);
        action.setOnClickListener(listener);
        return action;
    }

    private void addSelectionAction(LinearLayout actions, int icon,
                                    String label,
                                    View.OnClickListener listener) {
        actions.addView(selectionAction(icon, label, listener), weight(1f));
    }

    private void updateSelectionBar() {
        if (selectionBar == null) return;
        boolean visible = selectionPanelVisible();
        if (!visible) {
            selectionBar.setVisibility(View.GONE);
            selectionPanelWasVisible = false;
            selectionBarSignature = null;
            selectionCountView = null;
            selectionCollageButton = null;
            if (bottomBar != null) updateNav();
            return;
        }
        boolean vault = screen == SCR_VAULT;
        int count = vault ? vaultSelection.size() : selection.size();
        // Mise à jour en place pendant le glisser (0.7.10) : si la
        // structure du panneau n'a pas changé, seuls le compteur et
        // le libellé collage bougent. Reconstruire tout le panneau
        // à chaque cellule traversée saturait le geste.
        boolean trash = screen == SCR_LIST && listMode == LIST_TRASH;
        int collageCount = (!vault && !trash)
                ? collageSelection().size() : 0;
        boolean collageValid = CollageLogic.isValidCount(collageCount);
        String signature = vault + "|" + trash + "|"
                + (pendingNewAlbum != null) + "|" + collageValid;
        if (signature.equals(selectionBarSignature)
                && selectionCountView != null
                && selectionBar.getVisibility() == View.VISIBLE) {
            selectionCountView.setText(SelectionLogic.label(count));
            if (selectionCollageButton != null && collageValid) {
                selectionCollageButton.setText(
                        "Collage (" + collageCount + " photos)");
            }
            return;
        }
        selectionBarSignature = signature;
        selectionCountView = null;
        selectionCollageButton = null;
        selectionBar.removeAllViews();

        LinearLayout header = row();
        TextView countView = text(SelectionLogic.label(count), 16,
                theme.text, true);
        selectionCountView = countView;
        countView.setLayoutParams(weight(1f));
        header.addView(countView);
        FrameLayout close = new FrameLayout(this);
        close.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
        close.setContentDescription("Fermer la sélection");
        IconView closeIcon = new IconView(this, IconView.CLOSE, theme.text);
        FrameLayout.LayoutParams closeParams =
                new FrameLayout.LayoutParams(dp(20), dp(20));
        closeParams.gravity = Gravity.CENTER;
        close.addView(closeIcon, closeParams);
        close.setOnClickListener(v -> {
            pendingNewAlbum = null;
            if (vault) clearVaultSelection();
            else clearSelection();
        });
        header.addView(close);
        selectionBar.addView(header);

        if (!vault && pendingNewAlbum != null) {
            Button create = pillButton("Créer « " + pendingNewAlbum + " »",
                    theme.accent, theme.onAccent, v -> finishCreateAlbum());
            LinearLayout.LayoutParams createParams = matchWrap();
            createParams.setMargins(0, dp(8), 0, dp(4));
            selectionBar.addView(create, createParams);
        }

        LinearLayout actions = row();
        actions.setGravity(Gravity.CENTER_VERTICAL);
        if (vault) {
            addSelectionAction(actions, IconView.UNDO, "Restaurer",
                    v -> restoreVaultItems(selectedVaultItems()));
            addSelectionAction(actions, IconView.DELETE, "Supprimer",
                    v -> deleteVaultItems(selectedVaultItems()));
        } else if (screen == SCR_LIST && listMode == LIST_TRASH) {
            addSelectionAction(actions, IconView.SHARE, "Partager",
                    v -> shareSelection());
            addSelectionAction(actions, IconView.UNDO, "Restaurer",
                    v -> restoreSelection());
            addSelectionAction(actions, IconView.HEART, "Favori",
                    v -> favoriteSelection());
            addSelectionAction(actions, IconView.COPY, "Copier",
                    v -> chooseAlbumForSelection(false));
            addSelectionAction(actions, IconView.MOVE, "Déplacer",
                    v -> chooseAlbumForSelection(true));
            addSelectionAction(actions, IconView.DELETE, "Supprimer",
                    v -> deleteSelectionPermanently());
        } else {
            addSelectionAction(actions, IconView.SHARE, "Partager",
                    v -> shareSelection());
            addSelectionAction(actions, IconView.SHIELD, "Masquer",
                    v -> moveItemsToVault(selectedItems()));
            addSelectionAction(actions, IconView.HEART, "Favori",
                    v -> favoriteSelection());
            addSelectionAction(actions, IconView.COPY, "Copier",
                    v -> chooseAlbumForSelection(false));
            addSelectionAction(actions, IconView.MOVE, "Déplacer",
                    v -> chooseAlbumForSelection(true));
            addSelectionAction(actions, IconView.DELETE, "Supprimer",
                    v -> trashSelection());
        }
        selectionBar.addView(actions);

        if (!vault && !trash) {
            if (collageValid) {
                LinearLayout collageRow = row();
                collageRow.setGravity(Gravity.CENTER);
                Button collageButton = pillButton(
                        "Collage (" + collageCount + " photos)",
                        theme.accent, theme.onAccent, v -> {
                            MediaHolder.collageItems = collageSelection();
                            startActivity(new Intent(this, CollageActivity.class));
                        });
                LinearLayout.LayoutParams cp = matchWrap();
                cp.setMargins(0, dp(8), 0, 0);
                selectionCollageButton = collageButton;
                collageRow.addView(collageButton, cp);
                selectionBar.addView(collageRow);
            }
        }

        selectionBar.setVisibility(View.VISIBLE);
        if (!selectionPanelWasVisible && animationsEnabled()) {
            selectionBar.setAlpha(0f);
            selectionBar.setTranslationY(dp(28));
            selectionBar.animate().alpha(1f).translationY(0f)
                    .setDuration(240).start();
        } else {
            selectionBar.setAlpha(1f);
            selectionBar.setTranslationY(0f);
        }
        selectionPanelWasVisible = true;
        if (bottomBar != null) updateNav();
    }

    private List<MediaItem> selectedVaultItems() {
        List<MediaItem> out = new ArrayList<>();
        for (MediaItem item : currentVaultItems) {
            if (vaultSelection.contains(item.uri)) out.add(item);
        }
        return out;
    }

    private void clearVaultSelection() {
        vaultSelection.clear();
        endDragSelection();
        updateSelectionBar();
        if (vaultAdapter != null) vaultAdapter.notifyDataSetChanged();
        updateVaultSubtitle();
    }

    private void updateVaultSubtitle() {
        if (vaultSubtitle == null) return;
        vaultSubtitle.setText(vaultSelection.isEmpty()
                ? CleanLogic.formatCount(currentVaultItems.size())
                        + " élément(s) · "
                        + MediaLogic.formatSize(vault.totalBytes())
                : SelectionLogic.label(vaultSelection.size()));
    }

    private void toggleSelection(MediaItem item) {
        if (selection.contains(item.uri)) selection.remove(item.uri);
        else selection.add(item.uri);
        updateSelectionBar();
        notifyCellAdapters();
    }

    private void clearSelection() {
        clearSelectionQuietly();
        notifyCellAdapters();
    }

    private void clearSelectionQuietly() {
        selection.clear();
        endDragSelection();
        updateSelectionBar();
    }

    private void notifyCellAdapters() {
        if (photosAdapter != null) photosAdapter.notifyDataSetChanged();
        if (listAdapter != null) listAdapter.notifyDataSetChanged();
        if (searchAdapter != null) searchAdapter.notifyDataSetChanged();
    }

    /**
     * Photos sélectionnées dans l'ordre de toucher (collage), via
     * une table uri -> élément mise en cache : avant, chaque appel
     * balayait toute la bibliothèque pour chaque élément sélectionné
     * (0.7.10, appelé à chaque cellule traversée pendant le glisser).
     */
    private List<MediaItem> collageSelection() {
        if (mediaByUriSource != allMedia
                || mediaByUriSize != allMedia.size()) {
            mediaByUri.clear();
            for (MediaItem item : allMedia) {
                mediaByUri.put(item.uri, item);
            }
            mediaByUriSource = allMedia;
            mediaByUriSize = allMedia.size();
        }
        List<MediaItem> out = new ArrayList<>();
        for (String uri : selection) {
            MediaItem item = mediaByUri.get(uri);
            if (item != null && !item.isVideo) out.add(item);
        }
        return out;
    }

    private List<MediaItem> selectedItems() {
        List<MediaItem> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (MediaItem item : allMedia) {
            if (selection.contains(item.uri) && seen.add(item.uri)) {
                out.add(item);
            }
        }
        for (MediaItem item : trashedMedia) {
            if (selection.contains(item.uri) && seen.add(item.uri)) {
                out.add(item);
            }
        }
        return out;
    }

    private void shareSelection() {
        List<MediaItem> items = selectedItems();
        if (!items.isEmpty()) MediaOps.share(this, items);
    }

    private void favoriteSelection() {
        if (selection.isEmpty()) return;
        boolean allFav = store.favorites().containsAll(selection);
        store.setFavorites(new HashSet<>(selection), !allFav);
        toast(allFav ? "Retirés des favoris" : "Ajoutés aux favoris");
        clearSelection();
        refresh();
    }

    private void trashSelection() {
        List<MediaItem> items = selectedItems();
        if (items.isEmpty()) return;
        if (Build.VERSION.SDK_INT >= 30) {
            if (!MediaOps.requestTrash(this, items, true, REQ_TRASH)) {
                toast("Corbeille indisponible");
            }
        } else {
            new NiceDialog.Builder(this)
                    .setTitle("Supprimer " + items.size() + " élément(s) ?")
                    .setMessage("Cette version d'Android n'a pas de corbeille MediaStore.")
                    .setNegativeButton("Annuler", null)
                    .setPositiveButton("Supprimer", (dialog, which) -> {
                        int deleted = MediaOps.deleteDirect(this, items);
                        toast(deleted + " supprimé(s)");
                        clearSelectionQuietly();
                        loadMedia();
                    })
                    .show();
        }
    }

    private void restoreSelection() {
        List<MediaItem> items = selectedItems();
        if (!items.isEmpty()
                && !MediaOps.requestTrash(this, items, false, REQ_TRASH)) {
            toast("Restauration indisponible");
        }
    }

    private void deleteSelectionPermanently() {
        List<MediaItem> items = selectedItems();
        if (items.isEmpty()) return;
        // Demandée une seule fois (0.7.12) : Android 11+ demande
        // déjà confirmation, pas de second encadré avant.
        if (Build.VERSION.SDK_INT >= 30) {
            if (!MediaOps.requestDelete(this, items, REQ_DELETE)) {
                toast("Suppression impossible");
            }
            return;
        }
        new NiceDialog.Builder(this)
                .setTitle("Supprimer définitivement ?")
                .setMessage(items.size() + " élément(s) seront effacés pour de bon.")
                .setNegativeButton("Annuler", null)
                .setPositiveButton("Supprimer", (dialog, which) -> {
                    if (!MediaOps.requestDelete(this, items, REQ_DELETE)) {
                        int deleted = MediaOps.deleteDirect(this, items);
                        toast(deleted + " supprimé(s)");
                        clearSelectionQuietly();
                        loadMedia();
                    }
                })
                .show();
    }

    private void finishCreateAlbum() {
        List<MediaItem> items = selectedItems();
        if (items.isEmpty() || pendingNewAlbum == null) return;
        MediaStoreHelper.Album target = new MediaStoreHelper.Album(
                "", pendingNewAlbum, "Pictures/" + MediaOps.safeSegment(pendingNewAlbum) + "/");
        String name = pendingNewAlbum;
        toast("Création de l'album…");
        MediaOps.copyToAlbum(this, items, target, (verified, error) -> {
            if (verified.isEmpty()) {
                toast("Échec de la création"
                        + (error != null ? " : " + error : ""));
                return;
            }
            pendingNewAlbum = null;
            clearSelectionQuietly();
            toast("Album « " + name + " » créé (" + verified.size()
                    + " élément(s) copié(s))");
            loadMedia();
            showScreen(SCR_ALBUMS, false);
        });
    }

    private void chooseAlbumForSelection(boolean move) {
        List<MediaItem> items = selectedItems();
        if (items.isEmpty()) return;
        final List<MediaStoreHelper.Album> shownAlbums =
                new ArrayList<>(albums);
        List<String> names = new ArrayList<>();
        names.add("Nouvel album…");
        for (MediaStoreHelper.Album album : shownAlbums) names.add(album.name);
        new NiceDialog.Builder(this)
                .setTitle(move ? "Déplacer vers…" : "Copier vers…")
                .setItems(names.toArray(new String[0]), (dialog, which) -> {
                    if (which == 0) {
                        EditText input = new EditText(this);
                        input.setHint("Nom du nouvel album");
                        input.setSingleLine(true);
                        new NiceDialog.Builder(this)
                                .setTitle("Nouvel album")
                                .setView(input)
                                .setNegativeButton("Annuler", null)
                                .setPositiveButton("Créer", (d, w) -> {
                                    String name = input.getText().toString().trim();
                                    if (name.isEmpty()) {
                                        toast("Nom d'album vide");
                                        return;
                                    }
                                    MediaStoreHelper.Album target =
                                            new MediaStoreHelper.Album("", name,
                                                    "Pictures/" + MediaOps.safeSegment(name) + "/");
                                    copyOrMove(items, target, move);
                                })
                                .show();
                        return;
                    }
                    copyOrMove(items, shownAlbums.get(which - 1), move);
                })
                .show();
    }

    private void copyOrMove(List<MediaItem> items, MediaStoreHelper.Album target,
                            boolean move) {
        if (move && !target.bucketId.isEmpty()) {
            boolean allSame = true;
            for (MediaItem item : items) {
                if (!item.bucketId.equals(target.bucketId)) {
                    allSame = false;
                    break;
                }
            }
            if (allSame) {
                toast("Déjà dans cet album");
                return;
            }
        }
        toast("Copie en cours…");
        MediaOps.copyToAlbum(this, items, target, (verified, error) -> {
            if (verified.isEmpty()) {
                toast("Échec de la copie" + (error != null ? " : " + error : ""));
                return;
            }
            if (!move) {
                toast(verified.size() + " copié(s) dans " + target.name);
                clearSelectionQuietly();
                loadMedia();
                return;
            }
            // Déplacement : seuls les originaux à copie vérifiée partent.
            List<MediaItem> originals = new ArrayList<>();
            for (MediaItem item : verified) {
                if (!item.bucketId.equals(target.bucketId)) originals.add(item);
            }
            if (verified.size() < items.size()) {
                toast((items.size() - verified.size())
                        + " élément(s) non copiés, ils restent en place");
            }
            if (originals.isEmpty()) {
                toast("Copié dans " + target.name);
                clearSelectionQuietly();
                loadMedia();
                return;
            }
            pendingMoveOriginals = originals;
            if (Build.VERSION.SDK_INT >= 30
                    && !MediaOps.requestTrash(this, originals, true, REQ_TRASH)) {
                // Jamais de suppression définitive en repli silencieux.
                pendingMoveOriginals = null;
                toast("Copié dans " + target.name
                        + ", mais les originaux n'ont pas pu être retirés");
                clearSelectionQuietly();
                loadMedia();
            } else if (Build.VERSION.SDK_INT < 30) {
                int deleted = MediaOps.deleteDirect(this, originals);
                pendingMoveOriginals = null;
                toast(deleted > 0
                        ? "Déplacé dans " + target.name
                        : "Copié, mais les originaux n'ont pas pu être retirés");
                clearSelectionQuietly();
                loadMedia();
            }
        });
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_EPHEMERAL_FOLDER) {
            if (resultCode == RESULT_OK && data != null
                    && data.getData() != null) {
                Uri tree = data.getData();
                try {
                    getContentResolver().takePersistableUriPermission(tree,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                    ephemeral.setFolderUri(tree.toString());
                    toast("Dossier accordé : les suppressions programmées "
                            + "se feront sans dialogue");
                    new Thread(() -> {
                        EphemeralEngine.processDue(this);
                        runOnUiThread(() -> {
                            loadMedia();
                            if (screen == SCR_EPHEMERAL) {
                                showScreen(SCR_EPHEMERAL, false);
                            }
                        });
                    }).start();
                } catch (Exception e) {
                    toast("Accès au dossier refusé, rien n'a changé");
                }
            } else {
                toast("Aucun dossier choisi, suppressions via la "
                        + "corbeille système avec votre accord");
            }
            if (screen == SCR_EPHEMERAL) showScreen(SCR_EPHEMERAL, false);
            return;
        }
        if (requestCode == REQ_EPHEMERAL_TRASH) {
            if (resultCode == RESULT_OK) {
                long bytes = 0;
                for (MediaItem item : pendingEphemeralTrash) {
                    ephemeral.unschedule(item.uri);
                    ephemeral.recordTrashed(item.sizeBytes);
                    bytes += Math.max(0, item.sizeBytes);
                }
                toast(pendingEphemeralTrash.size()
                        + " capture(s) à la corbeille · "
                        + MediaLogic.formatSize(bytes)
                        + " (récupérables 30 jours)");
                pendingEphemeralTrash = new ArrayList<>();
                ephemeralSelection.clear();
                loadMedia();
            } else {
                toast("Suppression annulée, rien n'a été effacé");
            }
            if (screen == SCR_EPHEMERAL) showScreen(SCR_EPHEMERAL, false);
            return;
        }
        if (requestCode == REQ_CLEAN_TRASH) {
            if (resultCode == RESULT_OK) {
                // Suppressions confirmées : marquer triés, vider la vérification.
                Set<String> done = new HashSet<>();
                for (MediaItem item : reviewItems) {
                    // Supprimés ET épargnés en vérification sont triés :
                    // les épargnés ne doivent pas revenir à trier.
                    done.add(item.uri);
                }
                store.setCleanDone(done, true);
                long freed = 0;
                for (MediaItem item : reviewItems) {
                    if (!reviewKept.contains(item.uri)) {
                        freed += Math.max(0, item.sizeBytes);
                    }
                }
                toast((done.size() - reviewKept.size()) + " élément(s) à la corbeille · "
                        + MediaLogic.formatSize(freed)
                        + " libérables (récupérables 30 jours)");
                reviewItems = new ArrayList<>();
                reviewKept.clear();
                session = null;
                loadMedia();
                showScreen(SCR_CLEAN, false);
            } else {
                toast("Suppression annulée, rien n'a été effacé");
            }
            return;
        }
        if (requestCode == REQ_VAULT_EXPORT) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null
                    && pendingExportPassword != null) {
                android.net.Uri dest = data.getData();
                char[] password = pendingExportPassword;
                pendingExportPassword = null;
                new Thread(() -> {
                    boolean ok = false;
                    try (java.io.OutputStream out =
                                 getContentResolver().openOutputStream(dest, "wt")) {
                        ok = out != null && vault.exportBackup(out, password);
                    } catch (Exception ignored) { }
                    java.util.Arrays.fill(password, '\0');
                    boolean done = ok;
                    runOnUiThread(() -> toast(done
                            ? "Export du coffre enregistré (chiffré)"
                            : "Export impossible, coffre inchangé"));
                }).start();
            } else {
                if (pendingExportPassword != null) {
                    java.util.Arrays.fill(pendingExportPassword, '\0');
                }
                pendingExportPassword = null;
            }
            return;
        }
        if (requestCode == REQ_VAULT_IMPORT) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                android.net.Uri source = data.getData();
                askExportPassword("Mot de passe de l'export", password -> {
                    new Thread(() -> {
                        int imported = -1;
                        try (java.io.InputStream in =
                                     getContentResolver().openInputStream(source)) {
                            if (in != null) imported = vault.importBackup(in, password);
                        } catch (Exception ignored) { }
                        java.util.Arrays.fill(password, '\0');
                        int count = imported;
                        runOnUiThread(() -> {
                            toast(count >= 0
                                    ? count + " élément(s) importé(s) dans le coffre"
                                    : "Import refusé : fichier ou mot de passe invalide, coffre inchangé");
                            if (count > 0 && screen == SCR_VAULT && vaultUnlocked) {
                                showScreen(SCR_VAULT, false);
                            }
                        });
                    }).start();
                });
            }
            return;
        }
        if (requestCode == REQ_VAULT_TRASH) {
            if (resultCode == RESULT_OK) {
                toast(pendingVaultCopies.size() + " élément(s) dans « "
                        + store.vaultName() + " »");
                pendingVaultCopies = new ArrayList<>();
                pendingVaultOriginals = new ArrayList<>();
                clearSelectionQuietly();
                loadMedia();
                if (screen == SCR_VAULT) showScreen(SCR_VAULT, false);
            } else {
                List<MediaItem> copies = pendingVaultCopies;
                pendingVaultCopies = new ArrayList<>();
                pendingVaultOriginals = new ArrayList<>();
                new Thread(() -> {
                    for (MediaItem copy : copies) vault.remove(copy);
                }).start();
                toast("Annulé : rien n'a été mis au coffre, originaux intacts");
            }
            return;
        }
        if (requestCode == REQ_TRASH || requestCode == REQ_DELETE) {
            if (resultCode == RESULT_OK) {
                toast(pendingMoveOriginals != null ? "Déplacé" : "Fait");
            } else {
                toast(pendingMoveOriginals != null
                        ? "Copié, déplacement annulé pour les originaux"
                        : "Opération annulée");
            }
            pendingMoveOriginals = null;
            if (resultCode == RESULT_OK) {
                clearSelectionQuietly();
                loadMedia();
            }
            // Annulation du dialogue système : la sélection est gardée.
        }
    }

    // ---- Écran Recherche ---------------------------------------------------------
    private View buildSearchScreen() {
        LinearLayout layout = column();
        LinearLayout searchHeader = screenHeader("Recherche");
        searchHeader.setOnLongClickListener(v -> {
            openVault();
            return true;
        });
        layout.addView(searchHeader);

        EditText search = new EditText(this);
        search.setHint("Rechercher ici : nom, album, mois, texte…");
        search.setText(searchQuery);
        search.setSelection(searchQuery.length());
        search.setTextColor(theme.text);
        search.setHintTextColor(theme.muted);
        search.setSingleLine(true);
        search.setTextSize(15);
        search.setBackground(rounded(theme.card, 26));
        search.setPadding(dp(18), dp(13), dp(18), dp(13));
        LinearLayout searchRow = row();
        searchRow.setPadding(dp(16), dp(2), dp(16), dp(14));
        IconView searchIcon = new IconView(this, IconView.SEARCH,
                theme.muted);
        LinearLayout.LayoutParams searchIconParams =
                new LinearLayout.LayoutParams(dp(30), dp(30));
        searchIconParams.gravity = Gravity.CENTER_VERTICAL;
        searchIconParams.setMargins(0, 0, dp(8), 0);
        searchRow.addView(searchIcon, searchIconParams);
        search.setLayoutParams(weight(1f));
        searchRow.addView(search);
        layout.addView(searchRow);

        FrameLayout content = new FrameLayout(this);
        content.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        layout.addView(content);

        ScrollView scroll = new ScrollView(this);
        scrollKeeper.register(scroll, "search-body");
        LinearLayout body = column();
        body.setPadding(dp(16), dp(8), dp(16), dp(112)); // 0.7.1 : haut des tuiles non rogné
        scroll.addView(body);
        View searchBodyBox = withFastHandle(scroll,
                fastHandle(scroll, scrollFastModel(scroll)));
        content.addView(searchBodyBox);

        GridView results = new GridView(this);
        searchGrid = results;
        scrollKeeper.register(results, "search-results");
        results.setNumColumns(store.gridColumns());
        results.setHorizontalSpacing(dp(2));
        results.setVerticalSpacing(dp(2));
        results.setPadding(dp(2), 0, dp(2), dp(168));
        results.setClipToPadding(false);
        searchAdapter = new CellsAdapter(true);
        results.setAdapter(searchAdapter);
        installDragSelection(results);
        results.setVisibility(searchQuery.trim().isEmpty() ? View.GONE : View.VISIBLE);
        searchBodyBox.setVisibility(
                searchQuery.trim().isEmpty() ? View.VISIBLE : View.GONE);
        content.addView(results);
        View searchHandle = fastHandle(results,
                listFastModel(results, datedLabel(() -> displayedSearch)));
        searchHandle.setVisibility(results.getVisibility());
        content.addView(searchHandle, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        final Runnable[] pending = new Runnable[1];
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchQuery = s.toString();
                if (pending[0] != null) handler.removeCallbacks(pending[0]);
                pending[0] = () -> {
                    // Nouvelle recherche volontaire : résultats en haut,
                    // mais le corps Recherche garde sa position.
                    scrollKeeper.reset("search-results");
                    boolean searching = !searchQuery.trim().isEmpty();
                    results.setVisibility(searching ? View.VISIBLE : View.GONE);
                    searchHandle.setVisibility(
                            searching ? View.VISIBLE : View.GONE);
                    searchBodyBox.setVisibility(
                            searching ? View.GONE : View.VISIBLE);
                    results.setNumColumns(store.gridColumns());
                    refresh();
                };
                handler.postDelayed(pending[0], 250);
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        // Boutons d'accès rapide, comme la capture.
        int favCount = 0;
        Set<String> favs = store.favorites();
        int videoCount = 0;
        for (MediaItem item : allMedia) {
            if (favs.contains(item.uri)) favCount++;
            if (item.isVideo) videoCount++;
        }
        body.addView(searchButtonRow(
                searchButton(IconView.HEART, "Favoris", null, true,
                        v -> openList(LIST_FAVORITES, null, null)),
                searchButton(IconView.VIDEO, "Vidéos", null, true,
                        v -> openList(LIST_VIDEOS, null, null))));
        if (!store.hideVaultButton()) {
            body.addView(searchButtonRow(
                    searchButton(IconView.SIMILAR, "Similaires", null, true,
                            v -> openGroups(false)),
                    searchButton(IconView.LOCK, store.vaultName(),
                            null, true,
                            v -> openVault())));
        } else {
            body.addView(searchButtonRow(
                    searchButton(IconView.SIMILAR, "Similaires", null, true,
                            v -> openGroups(false)),
                    searchButton(IconView.TRASH, "Corbeille",
                            null, true,
                            v -> openList(LIST_TRASH, null, null))));
        }
        if (!store.hideVaultButton()) {
            body.addView(searchButtonRow(
                    searchButton(IconView.TRASH, "Corbeille",
                            null, true,
                            v -> openList(LIST_TRASH, null, null)),
                    searchButton(IconView.SPARKLES, "IA",
                            store.aiEnabled() && aiTotal > 0 ? Math.round(100f * aiDone / aiTotal) + " %" : null, true,
                            v -> toggleAi(!store.aiEnabled()))));
        } else {
            body.addView(searchButtonRow(
                    searchButton(IconView.SPARKLES, "IA",
                            store.aiEnabled() && aiTotal > 0 ? Math.round(100f * aiDone / aiTotal) + " %" : null, true,
                            v -> toggleAi(!store.aiEnabled())),
                    searchButton(IconView.HEART, "Favoris", null, true,
                            v -> openList(LIST_FAVORITES, null, null))));
        }

        body.addView(buildMemoriesPlacesCard());
        body.addView(searchButtonRow(
                searchButton(IconView.SCREENSHOT, "Captures éphémères",
                        ephemeral.enabled() ? "actif" : null, true,
                        v -> {
                            ephemeralTab = 0;
                            showScreen(SCR_EPHEMERAL, true);
                        }),
                searchButton(IconView.SCHEDULED, "Programmées",
                        String.valueOf(EphemeralLogic.pendingCount(
                                ephemeral.scheduled())), true,
                        v -> {
                            ephemeralTab = 1;
                            showScreen(SCR_EPHEMERAL, true);
                        })));
        if (!store.aiEnabled()) {
            // État « IA désactivée », comme la vidéo : aucune analyse,
            // aucune batterie utilisée, recherche nom/album/date active.
            LinearLayout aiOff = column();
            aiOff.setBackground(rounded(theme.card, 22));
            aiOff.setPadding(dp(20), dp(20), dp(20), dp(20));
            LinearLayout.LayoutParams aiOffParams = matchWrap();
            aiOffParams.setMargins(0, dp(14), 0, 0);
            aiOff.setLayoutParams(aiOffParams);
            TextView aiOffTitle = text("L'IA est désactivée", 17, theme.text, true);
            aiOffTitle.setGravity(Gravity.CENTER);
            aiOff.addView(aiOffTitle);
            TextView aiOffText = text("Les photos ne sont pas analysées et "
                    + "aucune batterie n'est utilisée. La recherche par nom, "
                    + "album et date fonctionne quand même.",
                    13, theme.muted, false);
            aiOffText.setGravity(Gravity.CENTER);
            aiOffText.setPadding(dp(8), dp(10), dp(8), dp(16));
            aiOff.addView(aiOffText);
            Button enable = pillButton("Activer l'IA", theme.accent,
                    theme.onAccent, v -> toggleAi(true));
            LinearLayout.LayoutParams enableParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            enableParams.gravity = Gravity.CENTER_HORIZONTAL;
            aiOff.addView(enable, enableParams);
            body.addView(aiOff);
        } else {
            // Analyse en cours ou terminée : progression + catégories réelles.
            int indexed = 0;
            for (MediaItem item : allMedia) {
                if (aiIndex.isIndexed(item)) indexed++;
            }
            LinearLayout aiCard = column();
            aiCard.setBackground(rounded(theme.card, 22));
            aiCard.setPadding(dp(18), dp(16), dp(18), dp(16));
            LinearLayout.LayoutParams aiCardParams = matchWrap();
            aiCardParams.setMargins(0, dp(14), 0, 0);
            aiCard.setLayoutParams(aiCardParams);
            LinearLayout aiTitleRow = row();
            aiTitleRow.addView(new IconView(this, IconView.SPARKLES, theme.accent),
                    new LinearLayout.LayoutParams(dp(24), dp(24)));
            TextView aiTitle = text(aiRunning
                    ? "  Analyse des photos"
                    : indexed < allMedia.size() ? "  Analyse en pause"
                    : "  Analyse terminée",
                    16, theme.text, true);
            aiTitle.setLayoutParams(weight(1f));
            aiTitleRow.addView(aiTitle);
            int percent = allMedia.isEmpty() ? 0
                    : Math.round(100f * indexed / allMedia.size());
            aiTitleRow.addView(text(percent + " %", 14, theme.muted, false));
            aiCard.addView(aiTitleRow);
            if (!allMedia.isEmpty()) {
                FrameLayout ringBox = new FrameLayout(this);
                ImageView ringThumb = new ImageView(this);
                ringThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
                ringThumb.setBackgroundColor(theme.surface);
                clipRounded(ringThumb, 40);
                FrameLayout.LayoutParams ringThumbParams =
                        new FrameLayout.LayoutParams(dp(64), dp(64));
                ringThumbParams.gravity = Gravity.CENTER;
                ringBox.addView(ringThumb, ringThumbParams);
                ThumbLoader.get(this).load(
                        allMedia.get(Math.min(indexed, allMedia.size() - 1)).uri,
                        ringThumb, 180);
                ringBox.addView(new RingView(percent),
                        new FrameLayout.LayoutParams(dp(80), dp(80)));
                LinearLayout.LayoutParams ringParams =
                        new LinearLayout.LayoutParams(dp(80), dp(80));
                ringParams.gravity = Gravity.CENTER_HORIZONTAL;
                ringParams.setMargins(0, dp(12), 0, 0);
                aiCard.addView(ringBox, ringParams);
            }
            TextView aiText = text(CleanLogic.formatCount(indexed) + " sur "
                    + CleanLogic.formatCount(allMedia.size())
                    + " analysées, sur ce téléphone uniquement. "
                    + "Rien n'est envoyé sur Internet.",
                    13, theme.muted, false);
            aiText.setPadding(0, dp(8), 0, 0);
            aiCard.addView(aiText);
            if (aiRunning) {
                ProgressBar bar = new ProgressBar(this, null,
                        android.R.attr.progressBarStyleHorizontal);
                bar.setMax(Math.max(1, allMedia.size()));
                bar.setProgressTintList(
                        android.content.res.ColorStateList.valueOf(theme.accent));
                bar.setProgress(indexed);
                LinearLayout.LayoutParams barParams = matchWrap();
                barParams.setMargins(0, dp(12), 0, 0);
                aiCard.addView(bar, barParams);
                Button cancel = pillButton("Annuler l'analyse", theme.surface,
                        theme.text, v -> {
                            aiCancelled = true;
                            toast("Analyse annulée, reprise possible plus tard");
                        });
                LinearLayout.LayoutParams cancelParams = matchWrap();
                cancelParams.setMargins(0, dp(12), 0, 0);
                aiCard.addView(cancel, cancelParams);
            } else if (indexed < allMedia.size()) {
                Button resume = pillButton("Reprendre l'analyse", theme.accent,
                        theme.onAccent, v -> {
                            aiCancelled = false;
                            maybeStartAi();
                            showScreen(SCR_SEARCH, false);
                        });
                LinearLayout.LayoutParams resumeParams = matchWrap();
                resumeParams.setMargins(0, dp(12), 0, 0);
                aiCard.addView(resume, resumeParams);
            }
            body.addView(aiCard);

            TextView quickTitle = text("Recherches rapides", 18, theme.text, true);
            quickTitle.setPadding(dp(2), dp(22), 0, dp(10));
            body.addView(quickTitle);
            HorizontalScrollView chipsScroll = new HorizontalScrollView(this);
            chipsScroll.setHorizontalScrollBarEnabled(false);
            scrollKeeper.register(chipsScroll, "search-chips");
            LinearLayout chips = row();
            Calendar nowCal = Calendar.getInstance();
            String[] quick = {"personnes", "selfies", "captures", "documents",
                    "vidéos",
                    CleanLogic.MONTHS_FR[nowCal.get(Calendar.MONTH)],
                    String.valueOf(nowCal.get(Calendar.YEAR))};
            for (String word : quick) {
                TextView chip = text(word, 14, theme.accent, false);
                chip.setBackground(rounded(theme.card, 22));
                chip.setPadding(dp(16), dp(9), dp(16), dp(9));
                LinearLayout.LayoutParams chipParams =
                        new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.WRAP_CONTENT,
                                LinearLayout.LayoutParams.WRAP_CONTENT);
                chipParams.setMargins(0, 0, dp(8), 0);
                chip.setLayoutParams(chipParams);
                chip.setOnClickListener(v -> search.setText(word));
                chips.addView(chip);
            }
            chipsScroll.addView(chips);
            body.addView(chipsScroll);

            TextView catTitle = text("Catégories", 18, theme.text, true);
            catTitle.setPadding(dp(2), dp(22), 0, dp(10));
            body.addView(catTitle);
            LinearLayout catCard = column();
            catCard.setBackground(rounded(theme.card, 22));
            catCard.setPadding(dp(16), dp(4), dp(16), dp(4));
            boolean firstCat = true;
            for (int category : AiIndex.CATEGORIES) {
                List<MediaItem> items =
                        aiIndex.itemsOfCategory(allMedia, category);
                if (items.isEmpty()) continue;
                if (!firstCat) catCard.addView(divider());
                firstCat = false;
                final int cat = category;
                LinearLayout catRow = row();
                catRow.setPadding(0, dp(12), 0, dp(12));
                LinearLayout catTexts = column();
                catTexts.setLayoutParams(weight(1f));
                catTexts.addView(text(AiIndex.categoryLabel(category),
                        16, theme.text, false));
                catTexts.addView(text(CleanLogic.formatCount(items.size())
                        + " photos", 12, theme.muted, false));
                catRow.addView(catTexts);
                addOverlapThumbs(catRow, items);
                IconView chevron = new IconView(this, IconView.CHEVRON, theme.muted);
                LinearLayout.LayoutParams chevParams =
                        new LinearLayout.LayoutParams(dp(18), dp(18));
                chevParams.setMargins(dp(8), 0, 0, 0);
                catRow.addView(chevron, chevParams);
                catRow.setOnClickListener(v -> {
                    aiCategory = cat;
                    openList(LIST_AI, null, null);
                });
                catCard.addView(catRow);
            }
            if (firstCat) {
                TextView none = text(aiRunning
                        ? "Analyse en cours, les catégories arrivent…"
                        : "Aucune catégorie trouvée pour l'instant.",
                        14, theme.muted, false);
                none.setPadding(0, dp(14), 0, dp(14));
                catCard.addView(none);
            }
            body.addView(catCard);
            TextView honesty = text("Détection de visages Android et "
                    + "heuristiques locales. Nature, animaux et nourriture "
                    + "ne sont pas affichés : sans modèle externe, rien de "
                    + "fiable ne les distingue sur l'appareil. "
                    + MemoriesLogic.OCR_HONESTY,
                    12, theme.muted, false);
            honesty.setPadding(dp(4), dp(14), dp(4), 0);
            body.addView(honesty);
        }
        return layout;
    }


    private void openCustomList(String title, List<MediaItem> items) {
        customListTitle = title;
        customListItems = new ArrayList<>(items);
        openList(LIST_CUSTOM, null, title);
    }

    /** Souvenirs + lieux (0.5.0), carte Recherche. */
    private View buildMemoriesPlacesCard() {
        LinearLayout card = column();
        card.setBackground(rounded(theme.card, 22));
        card.setPadding(dp(16), dp(6), dp(16), dp(10));
        LinearLayout.LayoutParams params = matchWrap();
        params.setMargins(0, dp(14), 0, 0);
        card.setLayoutParams(params);
        LinearLayout titleRow = row();
        titleRow.setPadding(0, dp(10), 0, dp(4));
        titleRow.addView(new IconView(this, IconView.PLACE, theme.accent),
                new LinearLayout.LayoutParams(dp(26), dp(26)));
        TextView title = text("Souvenirs et lieux", 17, theme.text, true);
        title.setPadding(dp(10), 0, 0, 0);
        titleRow.addView(title);
        card.addView(titleRow);
        List<MediaItem> noShots = new ArrayList<>();
        for (MediaItem item : allMedia) {
            if (!CleanLogic.isScreenshot(item)) noShots.add(item);
        }
        List<MemoriesLogic.MemoryGroup> memories =
                MemoriesLogic.memories(noShots, System.currentTimeMillis());
        if (memories.isEmpty()) {
            TextView none = text("Aucun souvenir aujourd'hui "
                    + "(même jour il y a 1, 2 ou 3 ans, ±3 jours).",
                    13, theme.muted, false);
            none.setPadding(0, dp(6), 0, dp(8));
            card.addView(none);
        } else {
            for (MemoriesLogic.MemoryGroup group : memories) {
                card.addView(divider());
                LinearLayout rowLayout = row();
                rowLayout.setPadding(0, dp(12), 0, dp(12));
                LinearLayout texts = column();
                texts.setLayoutParams(weight(1f));
                texts.addView(text(group.label(), 16, theme.text, true));
                texts.addView(text(group.subtitle(java.util.TimeZone.getDefault()),
                        12, theme.muted, false));
                rowLayout.addView(texts);
                addOverlapThumbs(rowLayout, group.items);
                final MemoriesLogic.MemoryGroup g = group;
                rowLayout.setOnClickListener(v ->
                        openCustomList(g.label(), g.items));
                card.addView(rowLayout);
            }
        }
        card.addView(divider());
        if (!store.placesEnabled()) {
            TextView placesText = text("Albums par lieu : regrouper les "
                    + "photos par coordonnées GPS déjà enregistrées "
                    + "dedans, sur ce téléphone uniquement.",
                    13, theme.muted, false);
            placesText.setPadding(0, dp(10), 0, dp(10));
            card.addView(placesText);
            Button enablePlaces = pillButton("Activer les albums par lieu",
                    theme.accent, theme.onAccent, v -> askEnablePlaces());
            card.addView(enablePlaces, matchWrap());
        } else {
            List<MemoriesLogic.PlaceGroup> places = MemoriesLogic.clusterPlaces(
                    geoIndex.located(allMedia), MemoriesLogic.DEFAULT_RADIUS_METERS);
            if (geoRunning) {
                TextView progress = text("Lecture des lieux… "
                        + CleanLogic.formatCount(geoDone) + " sur "
                        + CleanLogic.formatCount(geoTotal), 13, theme.muted, false);
                progress.setPadding(0, dp(10), 0, dp(8));
                card.addView(progress);
                Button cancel = pillButton("Annuler", theme.surface, theme.text,
                        v -> geoCancelled = true);
                card.addView(cancel, matchWrap());
            } else if (places.isEmpty()) {
                TextView none = text("Aucun lieu pour l'instant : lancez "
                        + "l'analyse, les photos sans GPS n'auront pas de lieu.",
                        13, theme.muted, false);
                none.setPadding(0, dp(10), 0, dp(10));
                card.addView(none);
                Button scan = pillButton("Analyser les lieux", theme.accent,
                        theme.onAccent, v -> startGeoScan());
                card.addView(scan, matchWrap());
            } else {
                Map<String, String> names = store.placeNames();
                for (MemoriesLogic.PlaceGroup place : places) {
                    LinearLayout rowLayout = row();
                    rowLayout.setPadding(0, dp(12), 0, dp(12));
                    LinearLayout texts = column();
                    texts.setLayoutParams(weight(1f));
                    MemoriesLogic.City city = CityNames.nearest(this,
                            place.centerLatitude, place.centerLongitude);
                    texts.addView(text(place.label(
                            names.get(place.key), city),
                            16, theme.text, false));
                    texts.addView(text(place.subtitle(
                            java.util.TimeZone.getDefault())
                            + " · " + MemoriesLogic.coordinateLabel(
                                    place.centerLatitude,
                                    place.centerLongitude),
                            12, theme.muted, false));
                    rowLayout.addView(texts);
                    addOverlapThumbs(rowLayout, place.items);
                    final MemoriesLogic.PlaceGroup pl = place;
                    rowLayout.setOnClickListener(v -> openCustomList(
                            CityNames.label(this,
                                    store.placeNames().get(pl.key),
                                    pl.centerLatitude, pl.centerLongitude),
                            pl.items));
                    rowLayout.setOnLongClickListener(v -> {
                        renamePlace(pl);
                        return true;
                    });
                    card.addView(rowLayout);
                    card.addView(divider());
                }
                Button rescan = pillButton("Mettre à jour les lieux",
                        theme.surface, theme.text, v -> startGeoScan());
                card.addView(rescan, matchWrap());
            }
            Button disable = pillButton("Désactiver les lieux et effacer l'index",
                    theme.surface, RED, v -> {
                        store.setPlacesEnabled(false);
                        geoCancelled = true;
                        geoIndex.clear();
                        showScreen(SCR_SEARCH, false);
                    });
            LinearLayout.LayoutParams disableParams = matchWrap();
            disableParams.setMargins(0, dp(8), 0, 0);
            card.addView(disable, disableParams);
        }
        TextView honesty = text(MemoriesLogic.PLACES_HONESTY + " "
                + MemoriesLogic.MEMORIES_HONESTY, 11, theme.muted, false);
        honesty.setPadding(0, dp(12), 0, dp(4));
        card.addView(honesty);
        return card;
    }

    private void renamePlace(MemoriesLogic.PlaceGroup place) {
        EditText input = new EditText(this);
        input.setHint("Nom du lieu (ex. Maison)");
        String current = store.placeNames().get(place.key);
        if (current != null) input.setText(current);
        input.setTextColor(theme.text);
        input.setHintTextColor(theme.muted);
        input.setSingleLine(true);
        new NiceDialog.Builder(this)
                .setTitle("Renommer ce lieu")
                .setMessage(CityNames.label(this, null,
                        place.centerLatitude, place.centerLongitude)
                        + " · " + MemoriesLogic.coordinateLabel(
                                place.centerLatitude,
                                place.centerLongitude)
                        + " — le nom reste sur ce téléphone.")
                .setView(input)
                .setNegativeButton("Annuler", null)
                .setPositiveButton("Enregistrer", (d, w) -> {
                    store.setPlaceName(place.key, input.getText().toString());
                    showScreen(SCR_SEARCH, false);
                })
                .show();
    }

    private void askEnablePlaces() {
        new NiceDialog.Builder(this)
                .setTitle("Albums par lieu")
                .setMessage("Pixelle lira les coordonnées GPS déjà "
                        + "enregistrées dans vos photos pour les regrouper "
                        + "par lieu, uniquement sur ce téléphone. Android "
                        + "demandera l'autorisation d'accès à la position "
                        + "des médias. Ce n'est pas votre position actuelle, "
                        + "et rien n'est envoyé sur Internet.")
                .setNegativeButton("Annuler", null)
                .setPositiveButton("Activer", (d, w) -> {
                    store.setPlacesEnabled(true);
                    if (Build.VERSION.SDK_INT >= 29 && !granted(
                            Manifest.permission.ACCESS_MEDIA_LOCATION)) {
                        requestPermissions(new String[]{
                                Manifest.permission.ACCESS_MEDIA_LOCATION},
                                REQ_MEDIA_LOCATION);
                    } else {
                        startGeoScan();
                    }
                    showScreen(SCR_SEARCH, false);
                })
                .show();
    }

    private void startGeoScan() {
        if (geoRunning) return;
        if (Build.VERSION.SDK_INT >= 29 && !granted(
                Manifest.permission.ACCESS_MEDIA_LOCATION)) {
            requestPermissions(new String[]{
                    Manifest.permission.ACCESS_MEDIA_LOCATION},
                    REQ_MEDIA_LOCATION);
            return;
        }
        geoRunning = true;
        geoCancelled = false;
        final List<MediaItem> snapshot = new ArrayList<>();
        for (MediaItem item : allMedia) if (!item.isVideo) snapshot.add(item);
        geoTotal = snapshot.size();
        geoDone = 0;
        showScreen(SCR_SEARCH, false);
        new Thread(() -> {
            int done = 0;
            for (MediaItem item : snapshot) {
                if (geoCancelled) break;
                if (!geoIndex.isKnown(item)) {
                    double[] gps = geoIndex.readGps(this, item);
                    if (gps != null) geoIndex.put(item, gps[0], gps[1], true);
                    else geoIndex.put(item, 0, 0, false);
                }
                done++;
                geoDone = done;
                if (done % 100 == 0) geoIndex.save();
            }
            geoIndex.save();
            geoRunning = false;
            runOnUiThread(() -> {
                if (screen == SCR_SEARCH) showScreen(SCR_SEARCH, false);
            });
        }).start();
    }

    /** 3 miniatures rondes qui se chevauchent, comme la référence. */
    private void addOverlapThumbs(LinearLayout parent, List<MediaItem> items) {
        for (int i = 0; i < Math.min(3, items.size()); i++) {
            ImageView thumb = new ImageView(this);
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumb.setBackgroundColor(theme.surface);
            clipRounded(thumb, 22);
            LinearLayout.LayoutParams params =
                    new LinearLayout.LayoutParams(dp(44), dp(44));
            params.setMargins(i == 0 ? dp(6) : -dp(14), 0, 0, 0);
            parent.addView(thumb, params);
            ThumbLoader.get(this).load(items.get(i).uri, thumb, 140);
        }
    }

    private LinearLayout searchButtonRow(View left, View right) {
        LinearLayout rowLayout = row();
        LinearLayout.LayoutParams leftParams = weight(1f);
        leftParams.setMargins(0, 0, dp(6), dp(10));
        left.setLayoutParams(leftParams);
        LinearLayout.LayoutParams rightParams = weight(1f);
        rightParams.setMargins(dp(6), 0, 0, dp(10));
        right.setLayoutParams(rightParams);
        rowLayout.addView(left);
        rowLayout.addView(right);
        return rowLayout;
    }

    private View searchButton(int icon, String label, String badge, boolean enabled,
                              View.OnClickListener listener) {
        LinearLayout button = row();
        button.setBackground(rounded(theme.card, 22));
        button.setPadding(dp(18), dp(18), dp(14), dp(18));
        IconView iconView = new IconView(this, icon, theme.accent);
        button.addView(iconView, new LinearLayout.LayoutParams(dp(26), dp(26)));
        TextView labelView = text("  " + label, 16, theme.text, false);
        labelView.setLayoutParams(weight(1f));
        button.addView(labelView);
        if (badge != null) {
            button.addView(text(badge, 13, theme.muted, false));
        }
        if (enabled) button.setOnClickListener(listener);
        return button;
    }

    // ---- Écran Réglages ------------------------------------------------------------
    private LinearLayout settingsSection(String title) {
        LinearLayout wrapper = column();
        LinearLayout.LayoutParams wrapperParams = matchWrap();
        wrapperParams.setMargins(0, dp(16), 0, 0);
        wrapper.setLayoutParams(wrapperParams);
        LinearLayout card = column();
        card.setBackground(rounded(theme.card, 22));
        card.setPadding(dp(16), dp(10), dp(16), dp(6));
        TextView label = text(title, 16, theme.text, true);
        label.setPadding(0, dp(4), 0, dp(6));
        card.addView(label);
        wrapper.addView(card);
        wrapper.setTag(card);
        return wrapper;
    }

    private LinearLayout sectionCard(LinearLayout section) {
        return (LinearLayout) section.getTag();
    }

    private View settingRow(int icon, String title, String subtitle, String value,
                            boolean enabled, View.OnClickListener listener) {
        LinearLayout rowLayout = row();
        rowLayout.setPadding(0, dp(12), 0, dp(12));
        IconView iconView = new IconView(this, icon, theme.text);
        rowLayout.addView(iconView, new LinearLayout.LayoutParams(dp(24), dp(24)));
        LinearLayout texts = column();
        texts.setPadding(dp(14), 0, dp(8), 0);
        texts.setLayoutParams(weight(1f));
        texts.addView(text(title, 15, theme.text, false));
        if (subtitle != null) {
            texts.addView(text(subtitle, 12, theme.muted, false));
        }
        rowLayout.addView(texts);
        if (value != null) {
            rowLayout.addView(text(value, 13, theme.muted, false));
        }
        if (enabled && listener != null) {
            IconView chevron = new IconView(this, IconView.CHEVRON, theme.muted);
            LinearLayout.LayoutParams chevParams =
                    new LinearLayout.LayoutParams(dp(18), dp(18));
            chevParams.setMargins(dp(6), 0, 0, 0);
            rowLayout.addView(chevron, chevParams);
            rowLayout.setOnClickListener(listener);
        }
        return rowLayout;
    }

    private View switchRow(int icon, String title, String subtitle, boolean checked,
                           Switch.OnCheckedChangeListener listener) {
        LinearLayout rowLayout = row();
        rowLayout.setPadding(0, dp(10), 0, dp(10));
        IconView iconView = new IconView(this, icon, theme.text);
        rowLayout.addView(iconView, new LinearLayout.LayoutParams(dp(24), dp(24)));
        LinearLayout texts = column();
        texts.setPadding(dp(14), 0, dp(8), 0);
        texts.setLayoutParams(weight(1f));
        texts.addView(text(title, 15, theme.text, false));
        if (subtitle != null) {
            texts.addView(text(subtitle, 12, theme.muted, false));
        }
        rowLayout.addView(texts);
        Switch toggle = new Switch(this);
        toggle.setChecked(checked);
        // Couleurs par état (0.7.1) : éteint = curseur gris, piste
        // grise ; avant, tout était violet et un interrupteur éteint
        // ressemblait à un allumé.
        int[][] states = new int[][]{
                new int[]{android.R.attr.state_checked},
                new int[]{}};
        toggle.setThumbTintList(new android.content.res.ColorStateList(
                states, new int[]{theme.accent, theme.muted}));
        toggle.setTrackTintList(new android.content.res.ColorStateList(
                states, new int[]{
                        (theme.accent & 0x00FFFFFF) | 0x66000000,
                        theme.divider}));
        toggle.setOnCheckedChangeListener(listener);
        rowLayout.addView(toggle);
        rowLayout.setOnClickListener(v -> toggle.toggle());
        return rowLayout;
    }

    private View divider() {
        View view = new View(this);
        view.setBackgroundColor(theme.divider);
        view.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 1));
        return view;
    }

    private View buildSettingsScreen() {
        LinearLayout layout = column();
        layout.addView(screenHeader("Réglages"));
        ScrollView scroll = new ScrollView(this);
        scrollKeeper.register(scroll, "settings");
        LinearLayout body = column();
        body.setPadding(dp(16), 0, dp(16), dp(112));
        scroll.addView(body);
        layout.addView(withFastHandle(scroll,
                        fastHandle(scroll, scrollFastModel(scroll))),
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // Nouveautés.
        LinearLayout news = row();
        news.setBackground(rounded(theme.card, 22));
        news.setPadding(dp(16), dp(14), dp(16), dp(14));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.logo);
        logo.setBackground(rounded(0xFFFFFFFF, 10));
        logo.setPadding(dp(3), dp(3), dp(3), dp(3));
        news.addView(logo, new LinearLayout.LayoutParams(dp(38), dp(38)));
        LinearLayout newsTexts = column();
        newsTexts.setPadding(dp(14), 0, 0, 0);
        newsTexts.setLayoutParams(weight(1f));
        newsTexts.addView(text("Nouveautés", 15, theme.text, true));
        newsTexts.addView(text("Tout ce qui change dans la 0.7.12", 12, theme.muted, false));
        news.addView(newsTexts);
        news.addView(new IconView(this, IconView.CHEVRON, theme.muted),
                new LinearLayout.LayoutParams(dp(18), dp(18)));
        news.setOnClickListener(v -> new NiceDialog.Builder(this)
                .setTitle("Nouveautés 0.7.12")
                .setMessage("• Liste 2.1 vérifiée point par "
                        + "point : lecteur vidéo avec "
                        + "vitesse (0,5× à 2×) et bouton "
                        + "muet mémorisés, recherche du "
                        + "texte dans les captures depuis "
                        + "la recherche principale, "
                        + "suppression définitive demandée "
                        + "une seule fois, écran partagé "
                        + "et plein écran corrects, photos "
                        + "éditées en meilleure qualité "
                        + "(JPEG 98), cache vidé en "
                        + "arrière-plan sans bloquer.\n"
                        + "• Sélection en glissant, "
                        + "vraiment réparée : appui long "
                        + "puis glisser sélectionne en "
                        + "continu toutes les photos "
                        + "traversées, dans toutes les "
                        + "directions, sans devoir "
                        + "toucher chaque photo. Le geste "
                        + "est suivi au niveau de "
                        + "l'écran entier, il ne peut "
                        + "plus être coupé en route. "
                        + "Bords haut/bas : défilement "
                        + "automatique en sélectionnant, "
                        + "arrêt net au centre ou au "
                        + "relâcher.\n"
                        + "• Sticker sans bandes blanches : "
                        + "l'enregistrement et le partage "
                        + "contiennent uniquement le sujet "
                        + "détouré sur transparence, bord "
                        + "propre, comme l'aperçu.\n"
                        + "• Sélection en glissant réparée : "
                        + "appui long puis glisser "
                        + "sélectionne en continu dans "
                        + "toutes les directions, sans "
                        + "caler sur les en-têtes de "
                        + "jour. Près du bas visible de "
                        + "la grille, au-dessus du "
                        + "panneau de sélection, elle "
                        + "défile toute seule en "
                        + "sélectionnant ; près du haut, "
                        + "elle remonte. Tenir le doigt "
                        + "au bord suffit, arrêt net au "
                        + "centre ou au relâcher, "
                        + "compteur sans saccade.\n"
                        + "• Salutation d'ouverture : "
                        + "la pilule alterne à chaque "
                        + "ouverture — salut selon l'heure "
                        + "(Bonjour, Bel après-midi, "
                        + "Bonsoir, Bonne nuit), souvenirs "
                        + "du jour (±3 jours), lieu récent "
                        + "(« Bonsoir depuis Cannes »), "
                        + "nombre de souvenirs et phrases "
                        + "courtes, sans jamais répéter "
                        + "la précédente ni retarder "
                        + "l'ouverture.\n"
                        + "• Sélection par glisser : "
                        + "doigt près du bord bas, la "
                        + "grille défile automatiquement "
                        + "en continuant de sélectionner ; "
                        + "près du bord haut, elle remonte. "
                        + "Vitesse selon la proximité du "
                        + "bord, arrêt net au centre ou au "
                        + "relâcher, pages suivantes "
                        + "chargées pendant le défilement.\n"
                        + "• Transitions fluides : "
                        + "ouvrir une photo et revenir "
                        + "ne saccade plus, sans double "
                        + "image, déformation ni flash ; "
                        + "interface et miniatures en "
                        + "fondu une fois la photo en "
                        + "place, position conservée.\n"
                        + "• Swipe & clean vidéo : "
                        + "bouton son sur la carte (état "
                        + "mémorisé, volume du téléphone, "
                        + "coupé dès qu'on quitte la carte) "
                        + "et lecteur en bas de la carte — "
                        + "barre glissable pour avancer ou "
                        + "reculer, temps écoulé/total, "
                        + "pause pendant le glissement puis "
                        + "reprise, boucle conservée. Même "
                        + "chose dans Glisser et trier.\n"
                        + "• Lieux : les albums par lieu "
                        + "affichent enfin un nom de ville "
                        + "(« Cannes », « Près de "
                        + "Carry-le-Rouet ») au lieu des seules "
                        + "coordonnées, grâce à la base GeoNames "
                        + "embarquée, hors ligne. Coordonnées en "
                        + "secondaire, nom personnalisé toujours "
                        + "prioritaire, recherche par ville, lieu "
                        + "dans la bulle de défilement et les "
                        + "infos photo.\n"
                        + "• Doublons, similaires et rafales : "
                        + "une copie sélectionnée pour "
                        + "suppression se voit enfin — voile "
                        + "rouge, badge « À supprimer », "
                        + "bouton du groupe en rouge. "
                        + "Retoucher la copie ou le bouton "
                        + "désélectionne, sans encadré.\n"
                        + "• Swipe & clean : le rouge et "
                        + "le vert reviennent vraiment. Au "
                        + "glissement, le voile plein couvre "
                        + "toute la carte — vert à droite, "
                        + "rouge à gauche, rose en haut — "
                        + "avec le rond blanc au centre, "
                        + "comme la vidéo.\n"
                        + "• Vidéos droites dans le swipe "
                        + "& clean : les vidéos portrait se "
                        + "lançaient sur le côté à cause d'une "
                        + "double rotation, corrigé pour toutes "
                        + "les rotations, cadrage sans "
                        + "déformation dans la carte.\n"
                        + "• Swipe & clean : plus de voile "
                        + "noir sur les boutons du bas, "
                        + "« Supprimer » sur une ligne, et "
                        + "voiles colorés au glissement comme "
                        + "la vidéo — vert à droite, rouge à "
                        + "gauche, rose en haut, avec le rond "
                        + "blanc au centre.\n"
                        + "• Collage compact et zoom par case : "
                        + "l'aperçu prend moins de place, les "
                        + "contrôles respirent, et l'en-tête ne "
                        + "chevauche plus la barre de statut. "
                        + "Pincez une photo du collage pour "
                        + "zoomer dans sa case, glissez pour la "
                        + "déplacer, double tap pour zoomer ou "
                        + "revenir plein cadre. L'export garde "
                        + "exactement le zoom de chaque case.\n"
                        + "• Défilement rapide glissable : "
                        + "la poignée au bord droit se glisse "
                        + "verticalement pour parcourir toute la "
                        + "timeline proportionnellement, comme dans "
                        + "la vidéo. Pendant le geste, un rail avec "
                        + "graduations et années apparaît, et une "
                        + "bulle indique le mois, le nombre "
                        + "d'articles et le lieu si vous l'avez "
                        + "nommé, avec une miniature du mois. "
                        + "Relâcher reste à l'endroit. Photos, "
                        + "Albums, dossier ouvert, Recherche, "
                        + "Coffre, Super Delete, captures éphémères "
                        + "et Réglages. Les anciennes flèches "
                        + "appui/appui long disparaissent.\n"
                        + "• Icônes verre partout : les 12 actions "
                        + "principales et 72 nouvelles icônes dans "
                        + "le même style (œil, lecture, pause, "
                        + "tri, verrou, éditeur, coffre empreinte "
                        + "et schéma, Super Delete, doublons, "
                        + "photos floues, rafales, programmées, "
                        + "collections, captures…), variante sombre "
                        + "ou claire selon le thème.\n"
                        + "• Verrou : éditer plus de 30 secondes "
                        + "ne redemande plus le code ; après un "
                        + "vrai arrière-plan, les éditeurs se "
                        + "referment aussi. Timeline triée dans "
                        + "le même ordre partout.\n"
                        + "• Visuel : barre de navigation opaque, "
                        + "bouton du jour lisible, albums nommés, "
                        + "thème Clair/Sombre/Système, "
                        + "interrupteurs éteints en gris, filtres "
                        + "Super Delete lisibles, texte contrasté "
                        + "sur les accents clairs.\n"
                        + "• Captures éphémères : nouvelle section "
                        + "(Super Delete, Recherche, Réglages). À chaque "
                        + "capture d'écran, une fenêtre propose de la "
                        + "supprimer dans 45 minutes, 2 heures ou 3 jours "
                        + "(durées modifiables, toutes débloquées), de la "
                        + "conserver, de la partager puis la supprimer, "
                        + "de la modifier. Programmées avec compte à "
                        + "rebours et annulation, collections illimitées, "
                        + "grille par jour, tri en glissant, recherche "
                        + "par le texte des captures (OCR sur l'appareil, "
                        + "rien n'est envoyé), mode silencieux, rappel "
                        + "mensuel. Suppression sans dialogue si vous "
                        + "accordez le dossier Screenshots, sinon "
                        + "corbeille système avec votre accord : Android "
                        + "l'impose.\n"
                        + "• Sticker : les stickers "
                        + "s'enchaînent. Après en avoir fermé un, "
                        + "l'appui long sur une autre photo relance "
                        + "le détourage (la page voisine promue par "
                        + "le balayage n'avait pas l'appui long).\n"
                        + "• Swipe & clean : choisissez le "
                        + "périmètre en haut de Super Delete — "
                        + "Photos, Captures d'écran, Vidéos ou "
                        + "Tout confondu. Le choix est mémorisé et "
                        + "s'applique à toutes les sessions "
                        + "(aléatoire, mois, doublons, similaires, "
                        + "rafales) comme aux compteurs. Photos "
                        + "floues reste réservé aux photos hors "
                        + "captures, et c'est dit dans l'écran.\n"
                        + "• Sticker : deux moteurs de détourage. "
                        + "ML Kit est simplifié (une seule sortie, "
                        + "image 1024 px) après son crash natif sur "
                        + "photo d'objet, et si il échoue, ne trouve "
                        + "rien ou s'arrête, un second moteur "
                        + "généraliste embarqué (U²-Netp, personnes, "
                        + "animaux et objets, hors ligne) prend le "
                        + "relais automatiquement. Le choix entre "
                        + "plusieurs sujets disparaît : un seul "
                        + "sujet combiné, plus fiable.\n"
                        + "• Sticker : l'initialisation du "
                        + "détourage ne se fait plus qu'une fois. "
                        + "En 0.6.2, le deuxième appel levait "
                        + "« already initialized » et bloquait "
                        + "tout ; ce cas vaut maintenant succès "
                        + "et le détourage continue.\n"
                        + "• Coffre : supprimer le dernier élément "
                        + "depuis la visionneuse ne renvoie plus sur "
                        + "l'écran d'accueil (boucle de reconstruction "
                        + "des miniatures sur liste vide). Réanalyse "
                        + "complète du coffre : suppression index "
                        + "d'abord (rien perdu si l'index échoue), "
                        + "import tout-ou-rien sans orphelin, export "
                        + "pré-contrôlé, erreurs journalisées.\n"
                        + "• Coffre réparé : toucher une miniature "
                        + "l'ouvre, appui long pour restaurer, "
                        + "supprimer ou sélectionner. Un geste de "
                        + "sélection hérité ne peut plus avaler les "
                        + "touches en silence, et toute erreur "
                        + "d'ouverture s'affiche et part au journal.\n"
                        + "• Sticker réparé : le détourage démarre "
                        + "maintenant correctement dans son "
                        + "processus isolé. Si un détourage échoue, "
                        + "le code d'erreur exact s'affiche en "
                        + "petit dans l'encadré et part au "
                        + "journal. Titre et bouton fermer de "
                        + "l'écran sticker replacés sous la barre "
                        + "de statut.\n"
                        + "• Correction du crash de détourage : le "
                        + "modèle tourne maintenant dans un processus "
                        + "isolé, s'il s'arrête sur une photo Pixelle "
                        + "reste ouverte et propose de réessayer. Le "
                        + "journal des crashs note aussi ces "
                        + "interruptions.\n"
                        + "• Sticker en appui long : sur une photo "
                        + "ouverte, appuyez longtemps, le sujet se "
                        + "détoure et se soulève. "
                        + "Enregistrez-le en PNG transparent dans "
                        + "l'album Stickers ou partagez-le ; s'il y a "
                        + "plusieurs sujets, choisissez le vôtre. Le "
                        + "modèle de détourage se télécharge une seule "
                        + "fois, ensuite tout se fait sur l'appareil, "
                        + "photo jamais envoyée.\n"
                        + "• Pixelle : nouveau nom, nouveau logo — "
                        + "moulinet coloré sur fond blanc.\n"
                        + "• Swipe & clean : les vidéos se "
                        + "lisent dans la carte (son au choix, en boucle), "
                        + "touchez pour pause/lecture.\n"
                        + "• Posters vidéo corrigés partout, coffre "
                        + "compris.\n"
                        + "• Correction visuelle : écran net, "
                        + "barre de navigation recentrée en bas.\n"
                        + "• Nettoyage intelligent : photos "
                        + "similaires visuelles, photos floues à "
                        + "vérifier, espace récupérable.\n"
                        + "• Coffre chiffré AES-GCM, schéma 3x3 en "
                        + "plus de l'empreinte et du code PIN, export "
                        + "de secours protégé par mot de passe.\n"
                        + "• Souvenirs « il y a un an » et albums par "
                        + "lieu en option, sans rien envoyer.\n"
                        + "• Recadrage vidéo, masque pinceau, collages "
                        + "de 2 à 9 photos.\n"
                        + "• La photo grandit depuis sa miniature, "
                        + "police arrondie.\n"
                        + "• Tout reste débloqué, sans publicité.")
                .setPositiveButton("OK", null)
                .show());
        body.addView(news);

        // Apparence.
        LinearLayout appearance = settingsSection("Apparence");
        LinearLayout appCard = sectionCard(appearance);
        // Choix de thème unique Clair / Sombre / Système (0.7.1) :
        // avant, un interrupteur + une ligne pour un état à 3
        // valeurs, l'état système n'était pas lisible. La préférence
        // theme_mode (0 système, 1 clair, 2 sombre) est inchangée,
        // aucune migration nécessaire.
        LinearLayout themeRow = row();
        themeRow.setPadding(0, dp(10), 0, dp(10));
        themeRow.addView(new IconView(this, IconView.MOON, theme.text),
                new LinearLayout.LayoutParams(dp(24), dp(24)));
        LinearLayout themeTexts = column();
        themeTexts.setPadding(dp(14), 0, dp(8), 0);
        themeTexts.setLayoutParams(weight(1f));
        themeTexts.addView(text("Thème", 15, theme.text, false));
        themeTexts.addView(text("Clair, sombre ou selon Android",
                12, theme.muted, false));
        themeRow.addView(themeTexts);
        appCard.addView(themeRow);
        LinearLayout themeChoices = row();
        themeChoices.setPadding(dp(38), 0, 0, dp(10));
        String[] themeLabels = {"Clair", "Sombre", "Système"};
        int[] themeModes = {1, 2, 0};
        for (int i = 0; i < themeLabels.length; i++) {
            final int mode = themeModes[i];
            boolean selected = store.themeMode() == mode;
            Button choice = pillButton(themeLabels[i],
                    selected ? theme.accent : theme.surface,
                    selected ? theme.onAccent : theme.text,
                    v -> {
                        store.setThemeMode(mode);
                        recreate();
                    });
            choice.setTextSize(14);
            choice.setPadding(dp(10), dp(8), dp(10), dp(8));
            LinearLayout.LayoutParams choiceParams = weight(1f);
            choiceParams.setMargins(i == 0 ? 0 : dp(4), 0,
                    i == themeLabels.length - 1 ? 0 : dp(4), 0);
            choice.setLayoutParams(choiceParams);
            themeChoices.addView(choice);
        }
        appCard.addView(themeChoices);
        appCard.addView(divider());
        LinearLayout accentRow = row();
        accentRow.setPadding(0, dp(12), 0, dp(4));
        accentRow.addView(new IconView(this, IconView.PALETTE, theme.text),
                new LinearLayout.LayoutParams(dp(24), dp(24)));
        TextView accentLabel = text("  Couleur du thème", 15, theme.text, false);
        accentLabel.setLayoutParams(weight(1f));
        accentRow.addView(accentLabel);
        TextView accentName = text(Theme.ACCENT_NAMES[store.accentIndex()],
                13, theme.onAccent, true);
        accentName.setBackground(rounded(theme.accent, 14));
        accentName.setPadding(dp(11), dp(4), dp(11), dp(4));
        accentRow.addView(accentName);
        appCard.addView(accentRow);
        for (int r = 0; r < 2; r++) {
            LinearLayout swatches = row();
            swatches.setPadding(dp(36), dp(4), 0, r == 1 ? dp(12) : dp(2));
            for (int c = 0; c < 6; c++) {
                final int index = r * 6 + c;
                FrameLayout swatch = new FrameLayout(this);
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(dp(12));
                bg.setColor(Theme.ACCENTS[index]);
                swatch.setBackground(bg);
                if (store.accentIndex() == index) {
                    TextView check = text("✓", 15, Color.WHITE, true);
                    check.setGravity(Gravity.CENTER);
                    swatch.addView(check, new FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            FrameLayout.LayoutParams.MATCH_PARENT));
                }
                LinearLayout.LayoutParams params =
                        new LinearLayout.LayoutParams(dp(38), dp(38));
                params.setMargins(0, 0, dp(9), 0);
                swatch.setLayoutParams(params);
                swatch.setContentDescription(Theme.ACCENT_NAMES[index]);
                swatch.setOnClickListener(v -> {
                    store.setAccentIndex(index);
                    toast("Thème : " + Theme.ACCENT_NAMES[index]);
                    recreate();
                });
                swatches.addView(swatch);
            }
            appCard.addView(swatches);
        }
        appCard.addView(divider());
        appCard.addView(settingRow(IconView.CALENDAR, "Format de date", null,
                datePatternLabel(), true, v -> chooseDatePattern()));
        appCard.addView(divider());
        appCard.addView(switchRow(IconView.SUN, "Luminosité maximale",
                "Pendant le visionnage", store.maxBrightness(),
                (button, isChecked) -> store.setMaxBrightness(isChecked)));
        appCard.addView(divider());
        body.addView(appearance);

        // Lecture vidéo (0.7.1) : les 3 réglages vidéo sortent
        // d'Apparence, clés de préférences inchangées.
        LinearLayout playback = settingsSection("Lecture");
        LinearLayout playCard = sectionCard(playback);
        playCard.addView(switchRow(IconView.PLAY, "Reprendre les vidéos",
                "Repartir de la dernière position", store.resumeVideo(),
                (button, isChecked) -> store.setResumeVideo(isChecked)));
        playCard.addView(divider());
        playCard.addView(switchRow(IconView.PLAY, "Lecture automatique",
                "Les vidéos démarrent à l'ouverture", store.autoplayVideo(),
                (button, isChecked) -> store.setAutoplayVideo(isChecked)));
        playCard.addView(divider());
        playCard.addView(switchRow(IconView.PLAY, "Répéter les vidéos",
                "Reboucler à la fin au lieu de s'arrêter", store.repeatVideo(),
                (button, isChecked) -> store.setRepeatVideo(isChecked)));
        body.addView(playback);

        // Confidentialité et sécurité.
        LinearLayout privacy = settingsSection("Confidentialité et sécurité");
        LinearLayout privCard = sectionCard(privacy);
        privCard.addView(switchRow(IconView.SPARKLES,
                "Analyse IA sur l'appareil", store.aiEnabled()
                        ? "Activée : catégories locales, rien ne quitte ce téléphone"
                        : "Désactivée : aucune analyse, aucune batterie",
                store.aiEnabled(), (button, isChecked) -> toggleAi(isChecked)));
        privCard.addView(divider());
        privCard.addView(settingRow(IconView.LOCK, store.vaultName(),
                vault.count() + " élément(s) · " + MediaLogic.formatSize(vault.totalBytes())
                        + " · ouvrir le coffre", null, true, v -> openVault()));
        privCard.addView(divider());
        privCard.addView(settingRow(IconView.PENCIL, "Nom du coffre",
                "Actuel : « " + store.vaultName() + " »", null, true,
                v -> renameVault()));
        privCard.addView(divider());
        privCard.addView(switchRow(IconView.EYE_OFF, "Masquer le bouton du coffre",
                "Réouverture : appui long sur le titre « Recherche »",
                store.hideVaultButton(), (button, isChecked) -> {
                    store.setHideVaultButton(isChecked);
                    toast(isChecked
                            ? "Bouton masqué. Appui long sur « Recherche » pour rouvrir"
                            : "Bouton du coffre visible dans Recherche");
                }));
        privCard.addView(divider());
        privCard.addView(switchRow(IconView.FINGERPRINT, "Empreinte pour le coffre",
                "Sinon, code PIN du coffre", store.vaultBiometric(),
                (button, isChecked) -> store.setVaultBiometric(isChecked)));
        privCard.addView(divider());
        privCard.addView(settingRow(IconView.FINGERPRINT, "Ajouter une empreinte",
                "Ouvre les réglages Android de sécurité", null, true, v -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS));
                    } catch (Exception e) {
                        toast("Réglages de sécurité indisponibles");
                    }
                }));
        privCard.addView(divider());
        privCard.addView(settingRow(IconView.LOCK, "Code PIN",
                store.hasPin() ? "Changer le code PIN" : "Définir un code PIN",
                null, true, v -> definePin(null)));
        privCard.addView(divider());
        privCard.addView(settingRow(IconView.PATTERN, "Schéma de déverrouillage",
                store.hasPattern() ? "Changer ou supprimer le schéma 3x3"
                        : "Ajouter un schéma 3x3 (le code PIN reste maître)",
                null, true, v -> managePattern()));
        privCard.addView(divider());
        privCard.addView(settingRow(IconView.SHIELD, "Export de secours du coffre",
                "Fichier unique chiffré, protégé par un mot de passe",
                null, true, v -> startVaultExport()));
        privCard.addView(divider());
        privCard.addView(settingRow(IconView.SHIELD, "Importer un export du coffre",
                "Restauration vérifiée, doublons ignorés",
                null, true, v -> startVaultImport()));
        privCard.addView(divider());
        privCard.addView(switchRow(IconView.LOCK,
                "Verrouiller toute l'application",
                "Empreinte ou code PIN à l'ouverture", store.appLock(),
                (button, isChecked) -> {
                    if (isChecked && !store.hasPin()) {
                        button.setChecked(false);
                        definePin(() -> {
                            store.setAppLock(true);
                            appUnlocked = true;
            PixelleApplication.sessionUnlocked = true;
                            showScreen(SCR_SETTINGS, false);
                        });
                    } else {
                        store.setAppLock(isChecked);
                        appUnlocked = true;
            PixelleApplication.sessionUnlocked = true;
                    }
                }));
        privCard.addView(divider());
        privCard.addView(switchRow(IconView.EYE_OFF,
                "Masquer dans les applications récentes",
                "Aperçu noir dans le multitâche", store.hideInRecents(),
                (button, isChecked) -> {
                    store.setHideInRecents(isChecked);
                    if (isChecked) {
                        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
                    } else {
                        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
                    }
                }));
        body.addView(privacy);

        // Fonctions.
        LinearLayout features = settingsSection("Fonctions");
        LinearLayout featCard = sectionCard(features);
        featCard.addView(settingRow(IconView.SUPER_DELETE, "Super Delete",
                "Glisser pour nettoyer photos et vidéos", null, true,
                v -> showScreen(SCR_CLEAN, true)));
        featCard.addView(divider());
        featCard.addView(settingRow(IconView.SCREENSHOT, "Captures éphémères",
                ephemeral.enabled()
                        ? "Actif : fenêtre après chaque capture"
                        : "Suppression programmée des captures d'écran",
                null, true, v -> {
                    ephemeralTab = 0;
                    showScreen(SCR_EPHEMERAL, true);
                }));
        featCard.addView(divider());
        featCard.addView(settingRow(IconView.FILTER, "Filtrer les médias", null,
                filterLabel(store.mediaFilter()), true, v -> chooseFilter()));
        featCard.addView(divider());
        featCard.addView(settingRow(IconView.GRID, "Taille de la grille", null,
                store.gridColumns() + " × " + store.gridColumns(), true,
                v -> chooseGridSize()));
        featCard.addView(divider());
        featCard.addView(settingRow(IconView.SORT, "Trier par", null,
                sortLabel(store.sortMode()), true, v -> chooseSort()));
        featCard.addView(divider());
        featCard.addView(settingRow(IconView.HEART, "Favoris",
                "Voir vos photos et vidéos favorites", null, true,
                v -> openList(LIST_FAVORITES, null, null)));
        featCard.addView(divider());
        featCard.addView(settingRow(IconView.TRASH, "Récemment supprimés",
                "Récupérer les éléments de la corbeille", null, true,
                v -> openList(LIST_TRASH, null, null)));
        featCard.addView(divider());
        featCard.addView(switchRow(IconView.SPARKLES, "Son de suppression",
                "Petit son quand une carte part à la corbeille",
                store.deleteSound(),
                (button, isChecked) -> store.setDeleteSound(isChecked)));
        featCard.addView(divider());
        featCard.addView(settingRow(IconView.CAMERA, "Ouvrir l'appareil photo",
                "Prendre des photos et vidéos", null, true, v -> openCamera()));
        body.addView(features);

        // À propos.
        LinearLayout about = settingsSection("À propos");
        LinearLayout aboutCard = sectionCard(about);
        aboutCard.addView(settingRow(IconView.INFO, "Version",
                "Pixelle " + installedVersionName(),
                installedVersionName(), true,
                v -> new NiceDialog.Builder(this)
                        .setTitle("Pixelle " + installedVersionName())
                        .setMessage("Tout est débloqué, sans publicité ni compte.")
                        .setPositiveButton("OK", null).show()));
        aboutCard.addView(divider());
        aboutCard.addView(settingRow(IconView.SPARKLES, "Rechercher une mise à jour",
                "Vérifier sur GitHub maintenant", null, true,
                v -> checkForUpdate(true)));
        aboutCard.addView(divider());
        long cacheBytes = dirSize(getCacheDir());
        aboutCard.addView(settingRow(IconView.TRASH, "Vider le cache",
                "Actuellement " + MediaLogic.formatSize(cacheBytes)
                        + " — les photos ne sont pas touchées",
                null, true, v -> clearCaches()));
        aboutCard.addView(divider());
        aboutCard.addView(settingRow(IconView.SHIELD, "Confidentialité",
                "Hors ligne ; Internet : mises à jour et modèle sticker",
                null, true, v -> new NiceDialog.Builder(this)
                        .setTitle("Confidentialité")
                        .setMessage("Pixelle fonctionne hors ligne : aucune "
                                + "photo n'est envoyée nulle part. Internet sert "
                                + "à vérifier et télécharger les mises à jour "
                                + "depuis GitHub (empreinte SHA-256 vérifiée) "
                                + "et, une seule fois, à télécharger le modèle "
                                + "de détourage du sticker via Google Play "
                                + "services. Le détourage se fait ensuite sur "
                                + "l'appareil.")
                        .setPositiveButton("OK", null)
                        .show()));
        aboutCard.addView(divider());
        aboutCard.addView(settingRow(IconView.PLACE, "Données de lieux",
                "Villes GeoNames (cities5000), licence CC BY 4.0",
                null, true, v -> new NiceDialog.Builder(this)
                        .setTitle("Données de lieux")
                        .setMessage("Les noms de villes viennent de "
                                + "GeoNames (base cities5000 embarquée, "
                                + "licence Creative Commons Attribution "
                                + "4.0, https://www.geonames.org). "
                                + "Le calcul de la ville la plus proche "
                                + "se fait hors ligne, sur l'appareil : "
                                + "aucune coordonnée n'est envoyée.")
                        .setPositiveButton("OK", null)
                        .show()));
        aboutCard.addView(divider());
        String crash = CrashLog.read(this);
        aboutCard.addView(settingRow(IconView.INFO, "Journal des crashs",
                crash == null ? "Aucun crash enregistré"
                        : "Toucher pour voir, copier ou partager le journal",
                null, true, v -> showCrashLog()));
        if (hasPartialPermission()) {
            aboutCard.addView(divider());
            aboutCard.addView(settingRow(IconView.PHOTO, "Accès limité aux photos",
                    "Choisir d'autres photos autorisées", null, true,
                    v -> requestMediaPermissions()));
        }
        if (!hasAnyMediaPermission() && permissionAsked) {
            aboutCard.addView(divider());
            aboutCard.addView(settingRow(IconView.SETTINGS,
                    "Réglages de l'application",
                    "Autoriser l'accès aux photos", null, true, v -> {
                        Intent intent = new Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:" + getPackageName()));
                        startActivity(intent);
                    }));
        }
        body.addView(about);

        TextView footer = text("Pixelle " + installedVersionName()
                + " — tout est débloqué, sans publicité ni compte.",
                12, theme.muted, false);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(dp(8), dp(24), dp(8), 0);
        body.addView(footer);
        return layout;
    }

    private void showCrashLog() {
        String crash = CrashLog.read(this);
        if (crash == null) {
            toast("Aucun crash enregistré");
            return;
        }
        TextView view = text(crash, 12, theme.text, false);
        view.setPadding(dp(18), dp(12), dp(18), dp(12));
        view.setTextIsSelectable(true);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(view);
        new NiceDialog.Builder(this)
                .setTitle("Journal des crashs")
                .setView(scroll)
                .setNegativeButton("Effacer", (d, w) -> {
                    CrashLog.clear(this);
                    showScreen(SCR_SETTINGS, false);
                })
                .setNeutralButton("Copier", (d, w) -> {
                    android.content.ClipboardManager clipboard =
                            (android.content.ClipboardManager)
                                    getSystemService(CLIPBOARD_SERVICE);
                    if (clipboard != null) {
                        clipboard.setPrimaryClip(android.content.ClipData
                                .newPlainText("Pixelle crash", crash));
                        new NiceDialog.Builder(this).setTitle("Journal copié")
                                .setMessage("Colle-le dans le chat pour le partager.")
                                .setPositiveButton("OK", null).show();
                    }
                })
                .setPositiveButton("Partager", (d, w) -> {
                    try {
                        Intent share = new Intent(Intent.ACTION_SEND);
                        share.setType("text/plain");
                        share.putExtra(Intent.EXTRA_SUBJECT,
                                "Pixelle — journal de crash");
                        share.putExtra(Intent.EXTRA_TEXT, crash);
                        startActivity(Intent.createChooser(share,
                                "Partager le journal"));
                    } catch (Exception e) {
                        toast("Aucune application pour partager le journal");
                    }
                })
                .show();
    }

    private String datePatternLabel() {
        return new SimpleDateFormat(store.datePattern(), Locale.FRENCH)
                .format(new Date());
    }

    private void chooseDatePattern() {
        String[] patterns = {"d MMM yyyy", "d MMMM yyyy", "dd/MM/yyyy", "yyyy-MM-dd"};
        String[] labels = new String[patterns.length];
        for (int i = 0; i < patterns.length; i++) {
            labels[i] = new SimpleDateFormat(patterns[i], Locale.FRENCH)
                    .format(new Date());
        }
        int selected = 0;
        for (int i = 0; i < patterns.length; i++) {
            if (patterns[i].equals(store.datePattern())) selected = i;
        }
        new NiceDialog.Builder(this)
                .setTitle("Format de date")
                .setSingleChoiceItems(labels, selected, (dialog, which) -> {
                    store.setDatePattern(patterns[which]);
                    dialog.dismiss();
                    showScreen(SCR_SETTINGS, false);
                })
                .show();
    }

    private long dirSize(File dir) {
        long total = 0;
        File[] files = dir == null ? null : dir.listFiles();
        if (files != null) {
            for (File file : files) {
                total += file.isDirectory() ? dirSize(file) : file.length();
            }
        }
        return total;
    }

    private void clearCaches() {
        // Arrière-plan (0.7.12) : vider le cache ne bloque plus
        // l'écran, les photos et index ne sont pas touchés.
        ThumbLoader.get(this).clearCache();
        toast("Vidage du cache…");
        new Thread(() -> {
            deleteRecursive(getCacheDir());
            java.io.File external = getExternalCacheDir();
            if (external != null) deleteRecursive(external);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                toast("Cache vidé — les photos n'ont pas été touchées");
                if (screen == SCR_SETTINGS) showScreen(SCR_SETTINGS, false);
            });
        }, "pixelle-clear-cache").start();
    }

    private void deleteRecursive(File file) {
        if (file == null) return;
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) deleteRecursive(child);
        }
        if (!file.equals(getCacheDir())) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
    }


    // ---- Périmètre du swipe & clean (0.6.6) --------------------------------
    private int cleanScreenW() {
        return getResources().getDisplayMetrics().widthPixels;
    }

    private int cleanScreenH() {
        return getResources().getDisplayMetrics().heightPixels;
    }

    private List<MediaItem> scopedCleanMedia() {
        return CleanLogic.filterScope(allMedia, store.cleanScope(),
                cleanScreenW(), cleanScreenH());
    }

    private void scopeUnavailable(String category) {
        new NiceDialog.Builder(this)
                .setTitle(category)
                .setMessage("Cette catégorie ne concerne que les "
                        + (CleanLogic.scopeAllowsBlur(store.cleanScope())
                                ? "images" : "photos hors captures")
                        + ". Périmètre actuel : "
                        + CleanLogic.scopeLabel(store.cleanScope())
                        + ". Changez le périmètre en haut de Super Delete "
                        + "pour l'utiliser.")
                .setPositiveButton("Compris", null)
                .show();
    }

    /** Choix Photos / Captures d'écran / Vidéos / Tout confondu. */
    private View cleanScopeSelector() {
        LinearLayout card = column();
        card.setBackground(rounded(theme.card, 22));
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams cardParams = matchWrap();
        cardParams.setMargins(0, 0, 0, dp(12));
        card.setLayoutParams(cardParams);
        card.addView(text("Que voulez-vous trier ?", 16, theme.text, true));
        TextView note = text("Le choix s'applique à toutes les sessions "
                + "ci-dessous et reste mémorisé. Photos floues : photos "
                + "hors captures uniquement.", 12, theme.muted, false);
        note.setPadding(0, dp(4), 0, dp(12));
        card.addView(note);
        int[] scopes = {CleanLogic.SCOPE_PHOTOS, CleanLogic.SCOPE_SCREENSHOTS,
                CleanLogic.SCOPE_VIDEOS, CleanLogic.SCOPE_ALL};
        int current = store.cleanScope();
        for (int rowIndex = 0; rowIndex < 2; rowIndex++) {
            LinearLayout rowLayout = row();
            if (rowIndex > 0) {
                LinearLayout.LayoutParams rp = matchWrap();
                rp.setMargins(0, dp(8), 0, 0);
                rowLayout.setLayoutParams(rp);
            }
            for (int col = 0; col < 2; col++) {
                final int scope = scopes[rowIndex * 2 + col];
                int count = CleanLogic.filterScope(allMedia, scope,
                        cleanScreenW(), cleanScreenH()).size();
                boolean selected = scope == current;
                // Style secondaire + compteur sous le libellé,
                // hauteurs égales (0.7.1) : avant, fond noir pur et
                // libellés sur deux lignes désalignées.
                Button pill = pillButton(CleanLogic.scopeLabel(scope)
                                + "\n" + CleanLogic.formatCount(count),
                        selected ? theme.accent : theme.surface,
                        selected ? theme.onAccent : theme.text,
                        v -> {
                            store.setCleanScope(scope);
                            showScreen(SCR_CLEAN, false);
                        });
                pill.setTextSize(14);
                pill.setPadding(dp(10), dp(10), dp(10), dp(10));
                if (!selected) {
                    GradientDrawable pillBg = rounded(theme.surface, 30);
                    pillBg.setStroke(dp(1), theme.divider);
                    pill.setBackground(pillBg);
                }
                LinearLayout.LayoutParams pp = weight(1f);
                pp.height = dp(64);
                pp.setMargins(col == 0 ? 0 : dp(4), 0, col == 0 ? dp(4) : 0, 0);
                pill.setLayoutParams(pp);
                pill.setContentDescription("Périmètre "
                        + CleanLogic.scopeLabel(scope)
                        + (selected ? ", sélectionné" : ""));
                rowLayout.addView(pill);
            }
            card.addView(rowLayout);
        }
        return card;
    }

    // ---- Captures éphémères (0.7.0) ------------------------------------------
    // Intégration de l'application de référence « Mark » en
    // réimplémentation originale : fenêtre après capture, délais tous
    // débloqués, programmées, collections illimitées, recherche OCR
    // sur l'appareil, mode silencieux. Aucun abonnement, aucune pub.

    private View ephemeralEntryCard() {
        LinearLayout card = column();
        card.setBackground(rounded(theme.card, 22));
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams params = matchWrap();
        params.setMargins(0, 0, 0, dp(12));
        card.setLayoutParams(params);
        LinearLayout top = row();
        top.addView(new IconView(this, IconView.CLOCK, theme.accent),
                new LinearLayout.LayoutParams(dp(26), dp(26)));
        LinearLayout texts = column();
        texts.setPadding(dp(12), 0, dp(8), 0);
        texts.setLayoutParams(weight(1f));
        texts.addView(text("Captures éphémères", 16, theme.text, true));
        int pending = EphemeralLogic.pendingCount(ephemeral.scheduled());
        texts.addView(text(ephemeral.enabled()
                        ? "Actif · " + pending + " en attente · "
                                + EphemeralLogic.statsLabel(
                                        ephemeral.deletedCount(),
                                        ephemeral.freedBytes(),
                                        ephemeral.trashBytes())
                        : "Suppression programmée des captures d'écran, "
                                + "tout débloqué",
                12, theme.muted, false));
        top.addView(texts);
        top.addView(new IconView(this, IconView.CHEVRON, theme.muted),
                new LinearLayout.LayoutParams(dp(18), dp(18)));
        card.addView(top);
        card.setOnClickListener(v -> {
            ephemeralTab = 0;
            showScreen(SCR_EPHEMERAL, true);
        });
        return card;
    }

    private List<MediaItem> ephemeralScreenshots() {
        return EphemeralEngine.screenshotsOf(this, allMedia);
    }

    private View buildEphemeralScreen() {
        LinearLayout layout = column();
        LinearLayout header = row();
        header.setPadding(dp(12), dp(14), dp(16), dp(6));
        FrameLayout back = circleButton(IconView.BACK, theme.text,
                theme.card, 46, v -> onBackPressed());
        header.addView(back);
        LinearLayout titles = column();
        titles.setPadding(dp(12), 0, 0, 0);
        titles.setLayoutParams(weight(1f));
        titles.addView(text("Captures éphémères", 24, theme.text, true));
        List<MediaItem> shots = ephemeralScreenshots();
        titles.addView(text(CleanLogic.formatCount(shots.size())
                        + " captures · "
                        + EphemeralLogic.pendingCount(ephemeral.scheduled())
                        + " programmée(s)",
                12, theme.muted, false));
        header.addView(titles);
        FrameLayout gear = circleButton(IconView.SETTINGS, theme.text,
                theme.card, 46, v -> {
                    ephemeralTab = 4;
                    showScreen(SCR_EPHEMERAL, false);
                });
        header.addView(gear);
        layout.addView(header);

        // Onglets : Accueil / Programmées / Captures / Collections.
        LinearLayout tabs = row();
        tabs.setPadding(dp(16), dp(4), dp(16), dp(10));
        String[] labels = {"Accueil", "Programmées", "Captures", "Collections"};
        for (int i = 0; i < labels.length; i++) {
            final int tab = i;
            boolean selected = ephemeralTab == tab;
            Button pill = pillButton(labels[i],
                    selected ? theme.accent : theme.card,
                    selected ? theme.onAccent : theme.text,
                    v -> {
                        ephemeralTab = tab;
                        showScreen(SCR_EPHEMERAL, false);
                    });
            pill.setTextSize(13);
            LinearLayout.LayoutParams pillParams = weight(1f);
            pillParams.setMargins(i == 0 ? 0 : dp(3), 0,
                    i == labels.length - 1 ? 0 : dp(3), 0);
            pill.setLayoutParams(pillParams);
            tabs.addView(pill);
        }
        layout.addView(tabs);

        ScrollView scroll = new ScrollView(this);
        scrollKeeper.register(scroll, "ephemeral-" + ephemeralTab);
        LinearLayout body = column();
        body.setPadding(dp(16), 0, dp(16), dp(112));
        scroll.addView(body);
        layout.addView(withFastHandle(scroll,
                        fastHandle(scroll, scrollFastModel(scroll))),
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        switch (ephemeralTab) {
            case 1:
                buildEphemeralProgrammed(body);
                break;
            case 2:
                buildEphemeralGrid(body, shots);
                break;
            case 3:
                buildEphemeralCollections(body, shots);
                break;
            case 4:
                buildEphemeralSettings(body);
                break;
            default:
                buildEphemeralHome(body, shots);
                break;
        }
        return layout;
    }

    private LinearLayout ephemeralCard(LinearLayout body) {
        LinearLayout card = column();
        card.setBackground(rounded(theme.card, 22));
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams params = matchWrap();
        params.setMargins(0, 0, 0, dp(12));
        card.setLayoutParams(params);
        body.addView(card);
        return card;
    }

    private void buildEphemeralHome(LinearLayout body, List<MediaItem> shots) {
        // Activation.
        LinearLayout activation = ephemeralCard(body);
        activation.addView(switchRow(IconView.CALENDAR,
                "Fenêtre après chaque capture",
                ephemeral.enabled()
                        ? "Actif : Pixelle surveille les nouvelles captures"
                        : "À chaque capture, choisir dans combien de temps "
                                + "elle sera supprimée",
                ephemeral.enabled(),
                (button, isChecked) -> setEphemeralEnabled(isChecked)));
        if (ephemeral.enabled()
                && Build.VERSION.SDK_INT >= 23
                && !Settings.canDrawOverlays(this)) {
            TextView warn = text("Fenêtre flottante non autorisée : "
                    + "vous recevrez une notification avec les mêmes "
                    + "délais à la place.", 12, theme.muted, false);
            warn.setPadding(dp(38), dp(4), 0, dp(8));
            activation.addView(warn);
            Button allow = pillButton("Autoriser la fenêtre flottante",
                    theme.accent, theme.onAccent,
                    v -> requestOverlayPermission());
            activation.addView(allow, matchWrap());
        }
        if (!EphemeralEngine.folderGranted(this, ephemeral)) {
            TextView folderNote = text("Pour supprimer sans dialogue à "
                    + "l'échéance, choisissez le dossier Screenshots "
                    + "une fois. Sinon Android demandera votre accord "
                    + "dans la corbeille système.", 12, theme.muted, false);
            folderNote.setPadding(dp(38), dp(8), 0, dp(8));
            activation.addView(folderNote);
            Button choose = pillButton("Choisir le dossier Screenshots",
                    theme.surface, theme.text, v -> chooseEphemeralFolder());
            activation.addView(choose, matchWrap());
        }

        // Durées affichées, modifiables, toutes débloquées.
        LinearLayout durations = ephemeralCard(body);
        durations.addView(text("Supprimer les captures après",
                16, theme.text, true));
        TextView durationsNote = text("Votre fenêtre affiche ces durées. "
                + "Touchez-en une pour la modifier. Toutes débloquées, "
                + "sans abonnement.", 12, theme.muted, false);
        durationsNote.setPadding(0, dp(4), 0, dp(12));
        durations.addView(durationsNote);
        LinearLayout durationRow = row();
        for (int slot = 0; slot < 3; slot++) {
            final int s = slot;
            String[] parts = EphemeralLogic.delayParts(
                    ephemeral.delayMinutes(slot));
            LinearLayout tile = column();
            tile.setGravity(Gravity.CENTER);
            tile.setBackground(rounded(slot == 0 ? theme.accent : theme.surface,
                    20));
            tile.setPadding(dp(6), dp(14), dp(6), dp(12));
            TextView number = text(parts[0], 26,
                    slot == 0 ? theme.onAccent : theme.text, true);
            number.setGravity(Gravity.CENTER);
            tile.addView(number);
            TextView unit = text(parts[1], 12,
                    slot == 0 ? theme.onAccent : theme.muted, false);
            unit.setGravity(Gravity.CENTER);
            tile.addView(unit);
            LinearLayout.LayoutParams tileParams = weight(1f);
            tileParams.setMargins(slot == 0 ? 0 : dp(4), 0,
                    slot == 2 ? 0 : dp(4), 0);
            tile.setLayoutParams(tileParams);
            tile.setContentDescription("Durée " + (slot + 1) + " : "
                    + EphemeralLogic.delayLabel(ephemeral.delayMinutes(slot))
                    + ", toucher pour modifier");
            tile.setOnClickListener(v -> chooseEphemeralDelay(
                    "Durée " + (s + 1), ephemeral.delayMinutes(s),
                    minutes -> {
                        ephemeral.setDelayMinutes(s, minutes);
                        showScreen(SCR_EPHEMERAL, false);
                    }));
            durationRow.addView(tile);
        }
        durations.addView(durationRow);

        // En attente + statistiques.
        LinearLayout statsRow = row();
        int pending = EphemeralLogic.pendingCount(ephemeral.scheduled());
        LinearLayout pendingCard = column();
        pendingCard.setBackground(rounded(theme.card, 22));
        pendingCard.setPadding(dp(16), dp(14), dp(16), dp(14));
        pendingCard.addView(text(pending + " en attente",
                17, theme.text, true));
        pendingCard.addView(text("Pas encore supprimée(s) · "
                        + MediaLogic.formatSize(EphemeralLogic.pendingBytes(
                                ephemeral.scheduled())),
                12, theme.muted, false));
        pendingCard.setOnClickListener(v -> {
            ephemeralTab = 1;
            showScreen(SCR_EPHEMERAL, false);
        });
        LinearLayout.LayoutParams pendingParams = weight(1f);
        pendingParams.setMargins(0, 0, dp(6), 0);
        pendingCard.setLayoutParams(pendingParams);
        statsRow.addView(pendingCard);
        LinearLayout statsCard = column();
        statsCard.setBackground(rounded(theme.accent, 22));
        statsCard.setPadding(dp(16), dp(14), dp(16), dp(14));
        statsCard.addView(text(
                CleanLogic.formatCount(ephemeral.deletedCount())
                        + " supprimée(s)", 17, theme.onAccent, true));
        statsCard.addView(text(MediaLogic.formatSize(ephemeral.freedBytes())
                        + " libérés · "
                        + MediaLogic.formatSize(ephemeral.trashBytes())
                        + " en corbeille",
                12, theme.onAccent, false));
        LinearLayout.LayoutParams statsParams = weight(1f);
        statsParams.setMargins(dp(6), 0, 0, 0);
        statsCard.setLayoutParams(statsParams);
        statsRow.addView(statsCard);
        LinearLayout.LayoutParams statsRowParams = matchWrap();
        statsRowParams.setMargins(0, 0, 0, dp(12));
        statsRow.setLayoutParams(statsRowParams);
        body.addView(statsRow);

        // Accès rapides.
        LinearLayout access = ephemeralCard(body);
        access.addView(settingRow(IconView.CLOCK, "Programmées",
                pending + " suppression(s) planifiée(s)", null, true,
                v -> {
                    ephemeralTab = 1;
                    showScreen(SCR_EPHEMERAL, false);
                }));
        access.addView(divider());
        access.addView(settingRow(IconView.PHOTO, "Captures d'écran",
                CleanLogic.formatCount(shots.size())
                        + " captures · grille, recherche, tri en glissant",
                null, true, v -> {
                    ephemeralTab = 2;
                    showScreen(SCR_EPHEMERAL, false);
                }));
        access.addView(divider());
        access.addView(settingRow(IconView.COLLECTIONS, "Collections",
                ephemeral.collections().size()
                        + " collection(s), illimitées", null, true,
                v -> {
                    ephemeralTab = 3;
                    showScreen(SCR_EPHEMERAL, false);
                }));
        access.addView(divider());
        access.addView(settingRow(IconView.SPARKLES,
                "Plus de fonctionnalités",
                "Mode silencieux, partager et supprimer, rappel "
                        + "mensuel : tout débloqué", null, true,
                v -> {
                    ephemeralTab = 4;
                    showScreen(SCR_EPHEMERAL, false);
                }));
    }

    private void setEphemeralEnabled(boolean enabled) {
        if (!enabled) {
            ephemeral.setEnabled(false);
            ScreenshotWatcherService.stop(this);
            toast("Captures éphémères désactivé, programmations conservées");
            showScreen(SCR_EPHEMERAL, false);
            return;
        }
        new NiceDialog.Builder(this)
                .setTitle("Activer les Captures éphémères ?")
                .setMessage("Pixelle surveillera les nouvelles captures "
                        + "d'écran et affichera une fenêtre pour choisir "
                        + "dans combien de temps les supprimer (ou les "
                        + "conserver). Un service de premier plan avec "
                        + "notification permanente est nécessaire, et "
                        + "la fenêtre flottante demande l'autorisation "
                        + "« afficher par-dessus les autres applications » "
                        + "(sinon, notification de repli). Rien n'est "
                        + "supprimé sans votre choix.")
                .setNegativeButton("Annuler", (d, w) ->
                        showScreen(SCR_EPHEMERAL, false))
                .setPositiveButton("Activer", (d, w) -> {
                    ephemeral.setEnabled(true);
                    if (ephemeral.lastSeenMillis() == 0L) {
                        ephemeral.setLastSeen("",
                                System.currentTimeMillis());
                    }
                    if (Build.VERSION.SDK_INT >= 33
                            && !granted("android.permission.POST_NOTIFICATIONS")) {
                        requestPermissions(new String[]{
                                "android.permission.POST_NOTIFICATIONS"},
                                REQ_POST_NOTIFICATIONS);
                    }
                    ScreenshotWatcherService.start(this);
                    if (Build.VERSION.SDK_INT >= 23
                            && !Settings.canDrawOverlays(this)) {
                        requestOverlayPermission();
                    }
                    showScreen(SCR_EPHEMERAL, false);
                })
                .show();
    }

    private void requestOverlayPermission() {
        try {
            Intent intent = new Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Exception e) {
            toast("Réglage de fenêtre flottante indisponible, "
                    + "notification de repli utilisée");
        }
    }

    private void chooseEphemeralFolder() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            startActivityForResult(intent, REQ_EPHEMERAL_FOLDER);
        } catch (Exception e) {
            toast("Sélecteur de dossier indisponible");
        }
    }

    private interface DelayChoice {
        void onChosen(long minutes);
    }

    private void chooseEphemeralDelay(String title, long currentMinutes,
                                      DelayChoice choice) {
        long[] presets = {15, 45, 60, 2 * 60, 6 * 60, 24 * 60,
                3 * 24 * 60, 7 * 24 * 60, 30 * 24 * 60};
        String[] labels = new String[presets.length + 1];
        int selected = -1;
        for (int i = 0; i < presets.length; i++) {
            labels[i] = EphemeralLogic.delayLabel(presets[i]);
            if (presets[i] == currentMinutes) selected = i;
        }
        labels[presets.length] = "Personnalisé…";
        new NiceDialog.Builder(this)
                .setTitle(title)
                .setSingleChoiceItems(labels, selected, (dialog, which) -> {
                    dialog.dismiss();
                    if (which < presets.length) {
                        choice.onChosen(presets[which]);
                    } else {
                        askCustomDelay(currentMinutes, choice);
                    }
                })
                .show();
    }

    private void askCustomDelay(long currentMinutes, DelayChoice choice) {
        EditText input = new EditText(this);
        input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        input.setText(String.valueOf(currentMinutes));
        input.setSelection(input.getText().length());
        input.setHint("Minutes");
        input.setTextColor(theme.text);
        input.setHintTextColor(theme.muted);
        input.setBackground(rounded(theme.surface, 18));
        input.setPadding(dp(16), dp(12), dp(16), dp(12));
        LinearLayout box = column();
        box.setPadding(dp(20), dp(8), dp(20), dp(4));
        box.addView(text("Durée en minutes (1 à 525 600)",
                13, theme.muted, false));
        box.addView(input, matchWrap());
        new NiceDialog.Builder(this)
                .setTitle("Durée personnalisée")
                .setView(box)
                .setNegativeButton("Annuler", null)
                .setPositiveButton("Valider", (d, w) -> {
                    try {
                        long minutes = Long.parseLong(
                                input.getText().toString().trim());
                        choice.onChosen(
                                EphemeralLogic.clampDelayMinutes(minutes));
                    } catch (NumberFormatException e) {
                        toast("Durée invalide, rien n'a changé");
                    }
                })
                .show();
    }

    // ---- Programmées -----------------------------------------------------------

    private void buildEphemeralProgrammed(LinearLayout body) {
        List<EphemeralLogic.Scheduled> scheduled = ephemeral.scheduled();
        long now = System.currentTimeMillis();
        if (!EphemeralEngine.folderGranted(this, ephemeral)) {
            LinearLayout folder = ephemeralCard(body);
            folder.addView(text("Dossier à choisir", 16, theme.text, true));
            TextView note = text("Sans le dossier Screenshots accordé, "
                    + "Android demande votre accord à chaque échéance "
                    + "(corbeille système). Choisissez le dossier une "
                    + "fois pour des suppressions sans dialogue.",
                    12, theme.muted, false);
            note.setPadding(0, dp(4), 0, dp(10));
            folder.addView(note);
            folder.addView(pillButton("Choisir le dossier Screenshots",
                    theme.accent, theme.onAccent,
                    v -> chooseEphemeralFolder()), matchWrap());
        }
        if (scheduled.isEmpty()) {
            LinearLayout empty = ephemeralCard(body);
            empty.addView(text("Aucune suppression programmée",
                    16, theme.text, true));
            TextView note = text("Choisissez un délai dans la fenêtre "
                    + "après capture, ou sélectionnez des captures dans "
                    + "l'onglet Captures.", 12, theme.muted, false);
            note.setPadding(0, dp(4), 0, 0);
            empty.addView(note);
            return;
        }
        List<MediaItem> needsTrash = new ArrayList<>();
        for (EphemeralLogic.Scheduled item : scheduled) {
            boolean exists = EphemeralEngine.mediaExists(this, item.uri);
            LinearLayout card = ephemeralCard(body);
            LinearLayout top = row();
            ImageView thumb = new ImageView(this);
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumb.setBackground(rounded(theme.surface, 14));
            if (exists) {
                ThumbLoader.get(this).load(item.uri, thumb, 240);
            }
            top.addView(thumb, new LinearLayout.LayoutParams(dp(56), dp(96)));
            LinearLayout texts = column();
            texts.setPadding(dp(12), 0, 0, 0);
            texts.setLayoutParams(weight(1f));
            texts.addView(text(item.name, 14, theme.text, true));
            String state;
            if (!exists || item.state == EphemeralLogic.STATE_GONE) {
                state = "Déjà supprimée manuellement";
            } else if (item.state == EphemeralLogic.STATE_NEEDS_ACTION) {
                state = "Échéance atteinte : accord Android requis "
                        + "(corbeille) ou dossier à choisir";
            } else {
                state = "Suppression "
                        + EphemeralLogic.countdownLabel(item.dueMillis, now)
                        + " · " + EphemeralLogic.formatDueDate(item.dueMillis);
            }
            texts.addView(text(state, 12, theme.muted, false));
            texts.addView(text(MediaLogic.formatSize(item.sizeBytes),
                    12, theme.muted, false));
            top.addView(texts);
            card.addView(top);
            LinearLayout actions = row();
            LinearLayout.LayoutParams actionsParams = matchWrap();
            actionsParams.setMargins(0, dp(10), 0, 0);
            actions.setLayoutParams(actionsParams);
            if (!exists || item.state == EphemeralLogic.STATE_GONE) {
                Button forget = pillButton("Retirer de la liste",
                        theme.surface, theme.text, v -> {
                            ephemeral.unschedule(item.uri);
                            showScreen(SCR_EPHEMERAL, false);
                        });
                forget.setLayoutParams(weight(1f));
                actions.addView(forget);
            } else {
                Button keep = pillButton("Conserver", theme.surface,
                        theme.text, v -> {
                            EphemeralEngine.cancel(this, item.uri);
                            toast("Capture conservée, suppression annulée");
                            showScreen(SCR_EPHEMERAL, false);
                        });
                keep.setLayoutParams(weight(1f));
                actions.addView(keep);
                Button nowButton = pillButton("Supprimer maintenant",
                        RED, Color.WHITE, v -> deleteEphemeralNow(item));
                LinearLayout.LayoutParams nowParams = weight(1f);
                nowParams.setMargins(dp(8), 0, 0, 0);
                nowButton.setLayoutParams(nowParams);
                actions.addView(nowButton);
                if (item.state == EphemeralLogic.STATE_NEEDS_ACTION) {
                    needsTrash.add(new MediaItem(item.uri, item.name, "",
                            "Screenshots", "Pictures/Screenshots/",
                            "image/png", item.createdMillis, item.sizeBytes,
                            0, 0, 0, false, false));
                }
            }
            card.addView(actions);
        }
        if (!needsTrash.isEmpty()) {
            Button trashAll = pillButton(
                    "Mettre à la corbeille (" + needsTrash.size()
                            + ", accord Android groupé)",
                    theme.accent, theme.onAccent,
                    v -> trashEphemeral(needsTrash));
            LinearLayout.LayoutParams params = matchWrap();
            params.setMargins(0, dp(4), 0, dp(12));
            trashAll.setLayoutParams(params);
            body.addView(trashAll);
        }
    }

    private void deleteEphemeralNow(EphemeralLogic.Scheduled item) {
        new Thread(() -> {
            boolean deleted = EphemeralEngine.deleteViaFolder(
                    this, ephemeral, item);
            runOnUiThread(() -> {
                if (deleted) {
                    ephemeral.recordDeleted(item.sizeBytes);
                    ephemeral.unschedule(item.uri);
                    toast("Capture supprimée · "
                            + MediaLogic.formatSize(item.sizeBytes)
                            + " libérés");
                    loadMedia();
                    showScreen(SCR_EPHEMERAL, false);
                } else {
                    trashEphemeral(Collections.singletonList(new MediaItem(
                            item.uri, item.name, "", "Screenshots",
                            "Pictures/Screenshots/", "image/png",
                            item.createdMillis, item.sizeBytes,
                            0, 0, 0, false, false)));
                }
            });
        }).start();
    }

    private void trashEphemeral(List<MediaItem> items) {
        if (items.isEmpty()) return;
        pendingEphemeralTrash = new ArrayList<>(items);
        if (Build.VERSION.SDK_INT >= 30) {
            if (!MediaOps.requestTrash(this, items, true,
                    REQ_EPHEMERAL_TRASH)) {
                pendingEphemeralTrash = new ArrayList<>();
                toast("Corbeille système indisponible pour ces captures");
            }
        } else {
            int deleted = MediaOps.deleteDirect(this, items);
            if (deleted > 0) {
                for (MediaItem item : items) {
                    ephemeral.unschedule(item.uri);
                    ephemeral.recordDeleted(item.sizeBytes);
                }
                toast(deleted + " capture(s) supprimée(s)");
                loadMedia();
            } else {
                toast("Suppression impossible sans accord Android");
            }
            pendingEphemeralTrash = new ArrayList<>();
            showScreen(SCR_EPHEMERAL, false);
        }
    }

    // ---- Grille captures + recherche OCR ----------------------------------------

    private void buildEphemeralGrid(LinearLayout body, List<MediaItem> shots) {
        // Recherche texte (OCR sur l'appareil) + nom/date/collection.
        EditText search = new EditText(this);
        search.setHint("Rechercher dans vos captures…");
        search.setText(ephemeralQuery);
        search.setSelection(ephemeralQuery.length());
        search.setTextColor(theme.text);
        search.setHintTextColor(theme.muted);
        search.setSingleLine(true);
        search.setTextSize(15);
        search.setBackground(rounded(theme.card, 26));
        search.setPadding(dp(18), dp(12), dp(18), dp(12));
        LinearLayout.LayoutParams searchParams = matchWrap();
        searchParams.setMargins(0, 0, 0, dp(10));
        search.setLayoutParams(searchParams);
        body.addView(search);
        final Runnable[] pending = new Runnable[1];
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                ephemeralQuery = s.toString();
                if (pending[0] != null) handler.removeCallbacks(pending[0]);
                pending[0] = () -> showScreen(SCR_EPHEMERAL, false);
                handler.postDelayed(pending[0], 400);
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        int indexed = ephemeral.ocrCount();
        LinearLayout ocrCard = ephemeralCard(body);
        ocrCard.addView(text("Recherche par le texte des captures",
                15, theme.text, true));
        TextView ocrNote = text("Les mots, noms, codes et prix sont lus "
                + "sur votre téléphone (OCR ML Kit, modèle téléchargé "
                + "une fois par Google Play services). Rien n'est "
                + "envoyé. " + indexed + " capture(s) déjà lue(s) sur "
                + shots.size() + ". Étiquettes auto type véhicule/"
                + "sport : absentes, aucun modèle local fiable ne les "
                + "distingue honnêtement.", 12, theme.muted, false);
        ocrNote.setPadding(0, dp(4), 0, dp(10));
        ocrCard.addView(ocrNote);
        if (ocrRunning) {
            Button cancel = pillButton("Annuler la lecture du texte",
                    theme.surface, theme.text, v -> ocrCancelled[0] = true);
            ocrCard.addView(cancel, matchWrap());
        } else if (indexed < shots.size()) {
            Button index = pillButton("Lire le texte des captures",
                    theme.accent, theme.onAccent,
                    v -> startOcrIndex(shots));
            ocrCard.addView(index, matchWrap());
        }

        // Filtres + tri en glissant.
        LinearLayout filterRow = row();
        String[] filterLabels = {"Toutes", "Programmées", "Conservées"};
        for (int i = 0; i < filterLabels.length; i++) {
            final int filter = i;
            boolean selected = ephemeralFilter == filter;
            Button pill = pillButton(filterLabels[i],
                    selected ? theme.accent : theme.card,
                    selected ? theme.onAccent : theme.text,
                    v -> {
                        ephemeralFilter = filter;
                        showScreen(SCR_EPHEMERAL, false);
                    });
            pill.setTextSize(13);
            LinearLayout.LayoutParams pillParams = weight(1f);
            pillParams.setMargins(i == 0 ? 0 : dp(3), 0,
                    i == filterLabels.length - 1 ? 0 : dp(3), 0);
            pill.setLayoutParams(pillParams);
            filterRow.addView(pill);
        }
        LinearLayout.LayoutParams filterParams = matchWrap();
        filterParams.setMargins(0, 0, 0, dp(10));
        filterRow.setLayoutParams(filterParams);
        body.addView(filterRow);

        List<EphemeralLogic.Scheduled> scheduled = ephemeral.scheduled();
        List<EphemeralLogic.Collection> collections = ephemeral.collections();
        List<MediaItem> visible = new ArrayList<>();
        for (MediaItem item : shots) {
            if (ephemeralCollection != null) {
                EphemeralLogic.Collection collection =
                        EphemeralLogic.findCollection(collections,
                                ephemeralCollection);
                if (collection == null
                        || !collection.uris.contains(item.uri)) continue;
            }
            if (!EphemeralLogic.inFilter(item, ephemeralFilter, scheduled)) {
                continue;
            }
            List<String> names = new ArrayList<>();
            for (EphemeralLogic.Collection collection : collections) {
                if (collection.uris.contains(item.uri)) {
                    names.add(collection.name);
                }
            }
            if (!EphemeralLogic.matchesSearch(item, ephemeralQuery,
                    ephemeral.ocrText(item.uri), names)) {
                continue;
            }
            visible.add(item);
        }

        Button swipe = pillButton("Glisser et trier ("
                        + visible.size() + ")",
                theme.accent, theme.onAccent, v -> {
                    if (visible.isEmpty()) {
                        toast("Aucune capture à trier ici");
                        return;
                    }
                    ephemeralSession = true;
                    store.setCleanScope(CleanLogic.SCOPE_SCREENSHOTS);
                    startSession("Captures éphémères",
                            new ArrayList<>(visible));
                });
        LinearLayout.LayoutParams swipeParams = matchWrap();
        swipeParams.setMargins(0, 0, 0, dp(6));
        swipe.setLayoutParams(swipeParams);
        body.addView(swipe);
        TextView swipeNote = text("Dans le tri : glisser à gauche "
                + "supprime, à droite conserve, vers le haut programme "
                + "la suppression dans "
                + EphemeralLogic.delayLabel(ephemeral.defaultDelayMinutes())
                + ". Annuler possible à chaque carte.",
                12, theme.muted, false);
        swipeNote.setPadding(dp(4), 0, dp(4), dp(12));
        body.addView(swipeNote);

        if (!ephemeralSelection.isEmpty()) {
            body.addView(ephemeralSelectionBar(visible));
        }
        if (ephemeralCollection != null) {
            LinearLayout collectionBar = row();
            TextView label = text("Collection « " + ephemeralCollection
                    + " »", 15, theme.text, true);
            label.setLayoutParams(weight(1f));
            collectionBar.addView(label);
            Button all = pillButton("Toutes", theme.surface, theme.text,
                    v -> {
                        ephemeralCollection = null;
                        showScreen(SCR_EPHEMERAL, false);
                    });
            collectionBar.addView(all);
            LinearLayout.LayoutParams barParams = matchWrap();
            barParams.setMargins(0, 0, 0, dp(10));
            collectionBar.setLayoutParams(barParams);
            body.addView(collectionBar);
        }

        if (visible.isEmpty()) {
            LinearLayout empty = ephemeralCard(body);
            empty.addView(text(shots.isEmpty()
                    ? "Aucune capture d'écran trouvée"
                    : "Aucune capture ne correspond",
                    16, theme.text, true));
            return;
        }
        // Grille groupée par jour, appui long = sélection.
        int columns = 3;
        int cellSize = Math.max(dp(90),
                (getResources().getDisplayMetrics().widthPixels
                        - dp(32)) / columns);
        for (CleanLogic.DayGroup group : CleanLogic.groupByDay(
                visible, System.currentTimeMillis())) {
            TextView dayTitle = text(group.title + " · " + group.weekday
                            + " · " + group.items.size(),
                    15, theme.text, true);
            dayTitle.setPadding(dp(2), dp(14), 0, dp(8));
            body.addView(dayTitle);
            for (int start = 0; start < group.items.size(); start += columns) {
                LinearLayout rowLayout = row();
                for (int col = 0; col < columns; col++) {
                    int index = start + col;
                    if (index >= group.items.size()) {
                        View spacer = new View(this);
                        spacer.setLayoutParams(weight(1f));
                        rowLayout.addView(spacer);
                        continue;
                    }
                    MediaItem item = group.items.get(index);
                    FrameLayout cell = new FrameLayout(this);
                    ImageView image = new ImageView(this);
                    image.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    image.setBackgroundColor(theme.card);
                    cell.addView(image, new FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            FrameLayout.LayoutParams.MATCH_PARENT));
                    ThumbLoader.get(this).load(item.uri, image, 360);
                    boolean selected = ephemeralSelection.contains(item.uri);
                    boolean isScheduled = EphemeralLogic.find(
                            scheduled, item.uri) != null;
                    if (selected || isScheduled) {
                        TextView badge = text(selected ? "✓" : "🕐",
                                13, Color.WHITE, true);
                        badge.setGravity(Gravity.CENTER);
                        GradientDrawable badgeBg = new GradientDrawable();
                        badgeBg.setShape(GradientDrawable.OVAL);
                        badgeBg.setColor(selected ? theme.accent : RED);
                        badge.setBackground(badgeBg);
                        FrameLayout.LayoutParams badgeParams =
                                new FrameLayout.LayoutParams(dp(26), dp(26));
                        badgeParams.gravity = Gravity.TOP | Gravity.END;
                        badgeParams.setMargins(0, dp(6), dp(6), 0);
                        cell.addView(badge, badgeParams);
                    }
                    LinearLayout.LayoutParams cellParams =
                            new LinearLayout.LayoutParams(0, cellSize, 1f);
                    cellParams.setMargins(col == 0 ? 0 : dp(1), 0,
                            col == columns - 1 ? 0 : dp(1), dp(2));
                    cell.setLayoutParams(cellParams);
                    cell.setContentDescription(item.name);
                    cell.setOnClickListener(v -> {
                        if (!ephemeralSelection.isEmpty()) {
                            toggleEphemeralSelection(item.uri);
                            return;
                        }
                        MediaHolder.items = new ArrayList<>(visible);
                        MediaHolder.index = visible.indexOf(item);
                        MediaHolder.trashed = false;
                        openViewer(cell);
                    });
                    cell.setOnLongClickListener(v -> {
                        toggleEphemeralSelection(item.uri);
                        return true;
                    });
                    rowLayout.addView(cell);
                }
                body.addView(rowLayout);
            }
        }
    }

    private void toggleEphemeralSelection(String uri) {
        if (!ephemeralSelection.remove(uri)) ephemeralSelection.add(uri);
        showScreen(SCR_EPHEMERAL, false);
    }

    private List<MediaItem> ephemeralSelectedItems(List<MediaItem> visible) {
        List<MediaItem> out = new ArrayList<>();
        for (MediaItem item : visible) {
            if (ephemeralSelection.contains(item.uri)) out.add(item);
        }
        return out;
    }

    private View ephemeralSelectionBar(List<MediaItem> visible) {
        LinearLayout bar = column();
        bar.setBackground(rounded(theme.accent, 22));
        bar.setPadding(dp(16), dp(12), dp(16), dp(12));
        LinearLayout.LayoutParams params = matchWrap();
        params.setMargins(0, 0, 0, dp(12));
        bar.setLayoutParams(params);
        bar.addView(text(ephemeralSelection.size() + " sélectionnée(s)",
                15, theme.onAccent, true));
        LinearLayout actions = row();
        LinearLayout.LayoutParams actionsParams = matchWrap();
        actionsParams.setMargins(0, dp(10), 0, 0);
        actions.setLayoutParams(actionsParams);
        Button schedule = pillButton("Programmer", theme.background,
                theme.text, v -> chooseEphemeralDelay(
                        "Supprimer la sélection dans",
                        ephemeral.defaultDelayMinutes(), minutes -> {
                            for (MediaItem item
                                    : ephemeralSelectedItems(visible)) {
                                EphemeralEngine.schedule(this, item, minutes);
                            }
                            ephemeralSelection.clear();
                            toast("Suppression programmée dans "
                                    + EphemeralLogic.delayLabel(minutes));
                            showScreen(SCR_EPHEMERAL, false);
                        }));
        schedule.setTextSize(13);
        schedule.setLayoutParams(weight(1f));
        actions.addView(schedule);
        Button collection = pillButton("Collection", theme.background,
                theme.text, v -> chooseCollectionForSelection(visible));
        collection.setTextSize(13);
        LinearLayout.LayoutParams collectionParams = weight(1f);
        collectionParams.setMargins(dp(6), 0, dp(6), 0);
        collection.setLayoutParams(collectionParams);
        actions.addView(collection);
        Button delete = pillButton("Supprimer", RED, Color.WHITE,
                v -> trashEphemeral(ephemeralSelectedItems(visible)));
        delete.setTextSize(13);
        delete.setLayoutParams(weight(1f));
        actions.addView(delete);
        bar.addView(actions);
        Button cancel = pillButton("Annuler la sélection",
                theme.accent, theme.onAccent, v -> {
                    ephemeralSelection.clear();
                    showScreen(SCR_EPHEMERAL, false);
                });
        LinearLayout.LayoutParams cancelParams = matchWrap();
        cancelParams.setMargins(0, dp(8), 0, 0);
        cancel.setLayoutParams(cancelParams);
        bar.addView(cancel);
        return bar;
    }

    private void chooseCollectionForSelection(List<MediaItem> visible) {
        List<EphemeralLogic.Collection> collections = ephemeral.collections();
        String[] labels = new String[collections.size() + 1];
        for (int i = 0; i < collections.size(); i++) {
            labels[i] = collections.get(i).name;
        }
        labels[collections.size()] = "Nouvelle collection…";
        new NiceDialog.Builder(this)
                .setTitle("Ajouter à une collection")
                .setItems(labels, (dialog, which) -> {
                    if (which < collections.size()) {
                        EphemeralLogic.Collection collection =
                                collections.get(which);
                        for (String uri : ephemeralSelection) {
                            if (!collection.uris.contains(uri)) {
                                collection.uris.add(uri);
                            }
                        }
                        ephemeral.saveCollections(collections);
                        ephemeralSelection.clear();
                        toast("Ajouté à « " + collection.name + " »");
                        showScreen(SCR_EPHEMERAL, false);
                    } else {
                        askCollectionName(name -> {
                            EphemeralLogic.Collection collection =
                                    new EphemeralLogic.Collection(name);
                            collection.uris.addAll(ephemeralSelection);
                            collections.add(collection);
                            ephemeral.saveCollections(collections);
                            ephemeralSelection.clear();
                            showScreen(SCR_EPHEMERAL, false);
                        });
                    }
                })
                .show();
    }

    private interface NameChoice {
        void onChosen(String name);
    }

    private void askCollectionName(NameChoice choice) {
        EditText input = new EditText(this);
        input.setHint("Nom de la collection");
        input.setTextColor(theme.text);
        input.setHintTextColor(theme.muted);
        input.setBackground(rounded(theme.surface, 18));
        input.setPadding(dp(16), dp(12), dp(16), dp(12));
        LinearLayout box = column();
        box.setPadding(dp(20), dp(8), dp(20), dp(4));
        box.addView(input, matchWrap());
        new NiceDialog.Builder(this)
                .setTitle("Nouvelle collection")
                .setView(box)
                .setNegativeButton("Annuler", null)
                .setPositiveButton("Créer", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) {
                        toast("Nom vide, collection non créée");
                        return;
                    }
                    if (EphemeralLogic.findCollection(
                            ephemeral.collections(), name) != null) {
                        toast("Cette collection existe déjà");
                        return;
                    }
                    choice.onChosen(name);
                })
                .show();
    }

    private void startOcrIndex(List<MediaItem> shots) {
        ocrRunning = true;
        ocrCancelled[0] = false;
        showScreen(SCR_EPHEMERAL, false);
        OcrIndex.indexScreenshots(this, shots, ocrCancelled,
                (done, total, finished, error) -> runOnUiThread(() -> {
                    if (finished) {
                        ocrRunning = false;
                        toast(error != null
                                ? "Lecture du texte indisponible (modèle "
                                        + "OCR pas encore téléchargé ?)"
                                : "Texte lu sur " + done + " capture(s), "
                                        + "recherche active");
                        if (screen == SCR_EPHEMERAL) {
                            showScreen(SCR_EPHEMERAL, false);
                        }
                    }
                }));
    }

    // ---- Collections ---------------------------------------------------------------

    private void buildEphemeralCollections(LinearLayout body,
                                           List<MediaItem> shots) {
        List<EphemeralLogic.Collection> collections = ephemeral.collections();
        LinearLayout intro = ephemeralCard(body);
        intro.addView(text("Collections illimitées", 16, theme.text, true));
        TextView note = text("Regroupez vos captures par sujet. "
                + "Ajout depuis l'onglet Captures : appui long, puis "
                + "Collection. Tout est débloqué.", 12, theme.muted, false);
        note.setPadding(0, dp(4), 0, dp(10));
        intro.addView(note);
        intro.addView(pillButton("Nouvelle collection", theme.accent,
                theme.onAccent, v -> askCollectionName(name -> {
                    List<EphemeralLogic.Collection> all =
                            ephemeral.collections();
                    all.add(new EphemeralLogic.Collection(name));
                    ephemeral.saveCollections(all);
                    showScreen(SCR_EPHEMERAL, false);
                })), matchWrap());
        Map<String, MediaItem> byUri = new HashMap<>();
        for (MediaItem item : shots) byUri.put(item.uri, item);
        for (EphemeralLogic.Collection collection : collections) {
            List<MediaItem> items = new ArrayList<>();
            for (String uri : collection.uris) {
                MediaItem item = byUri.get(uri);
                if (item != null) items.add(item);
            }
            LinearLayout card = ephemeralCard(body);
            LinearLayout top = row();
            LinearLayout texts = column();
            texts.setLayoutParams(weight(1f));
            texts.addView(text(collection.name, 16, theme.text, true));
            texts.addView(text(items.size() + " capture(s)",
                    12, theme.muted, false));
            top.addView(texts);
            addOverlapThumbs(top, items);
            card.addView(top);
            LinearLayout actions = row();
            LinearLayout.LayoutParams actionsParams = matchWrap();
            actionsParams.setMargins(0, dp(10), 0, 0);
            actions.setLayoutParams(actionsParams);
            Button open = pillButton("Ouvrir", theme.accent, theme.onAccent,
                    v -> {
                        ephemeralCollection = collection.name;
                        ephemeralTab = 2;
                        showScreen(SCR_EPHEMERAL, false);
                    });
            open.setLayoutParams(weight(1f));
            actions.addView(open);
            Button delete = pillButton("Supprimer la collection",
                    theme.surface, theme.text, v ->
                            new NiceDialog.Builder(this)
                                    .setTitle("Supprimer « "
                                            + collection.name + " » ?")
                                    .setMessage("Les captures elles-mêmes "
                                            + "ne sont pas touchées.")
                                    .setNegativeButton("Annuler", null)
                                    .setPositiveButton("Supprimer",
                                            (d, w) -> {
                                                List<EphemeralLogic.Collection>
                                                        all = ephemeral
                                                        .collections();
                                                all.removeIf(c -> c.name
                                                        .equals(collection
                                                                .name));
                                                ephemeral.saveCollections(all);
                                                if (collection.name.equals(
                                                        ephemeralCollection)) {
                                                    ephemeralCollection = null;
                                                }
                                                showScreen(SCR_EPHEMERAL,
                                                        false);
                                            })
                                    .show());
            LinearLayout.LayoutParams deleteParams = weight(1f);
            deleteParams.setMargins(dp(8), 0, 0, 0);
            delete.setLayoutParams(deleteParams);
            actions.addView(delete);
            card.addView(actions);
        }
    }

    // ---- Réglages de la section -------------------------------------------------------

    private void buildEphemeralSettings(LinearLayout body) {
        LinearLayout service = ephemeralCard(body);
        service.addView(text("Service", 16, theme.text, true));
        service.addView(switchRow(IconView.CALENDAR,
                "Fenêtre après chaque capture",
                ephemeral.enabled() ? "Actif" : "Désactivé",
                ephemeral.enabled(),
                (button, isChecked) -> setEphemeralEnabled(isChecked)));
        service.addView(divider());
        service.addView(settingRow(IconView.CALENDAR,
                "Fenêtre retardée",
                "Attendre avant d'afficher la fenêtre",
                ephemeral.windowDelaySec() + " s", true,
                v -> chooseWindowDelay()));
        service.addView(divider());
        service.addView(settingRow(IconView.CLOSE,
                "Fermeture sans choix",
                "Bouton ✕ ou « Capturer plus »",
                ephemeral.closeBehavior()
                        == EphemeralLogic.CLOSE_DEFAULT_DELAY
                        ? "Délai par défaut" : "Conserver", true,
                v -> chooseCloseBehavior()));
        service.addView(divider());
        boolean overlayOk = Build.VERSION.SDK_INT < 23
                || Settings.canDrawOverlays(this);
        service.addView(settingRow(IconView.EXPAND,
                "Fenêtre flottante",
                overlayOk ? "Autorisée"
                        : "Non autorisée : notification de repli",
                overlayOk ? "OK" : "Autoriser", true,
                v -> {
                    if (!overlayOk) requestOverlayPermission();
                }));

        LinearLayout silent = ephemeralCard(body);
        silent.addView(text("Plus de fonctionnalités — tout débloqué",
                16, theme.text, true));
        silent.addView(switchRow(IconView.EYE_OFF,
                "Mode de suppression automatique silencieuse",
                "Chaque nouvelle capture se supprime toute seule après "
                        + "ce délai, sans fenêtre. Annulable depuis "
                        + "Programmées.",
                ephemeral.silentEnabled(),
                (button, isChecked) -> {
                    ephemeral.setSilentEnabled(isChecked);
                    toast(isChecked
                            ? "Mode silencieux activé : suppression dans "
                                    + EphemeralLogic.delayLabel(
                                            ephemeral.silentDelayMinutes())
                            : "Mode silencieux désactivé");
                    showScreen(SCR_EPHEMERAL, false);
                }));
        silent.addView(divider());
        silent.addView(settingRow(IconView.CALENDAR,
                "Supprimer après (silencieux)", null,
                EphemeralLogic.delayLabel(ephemeral.silentDelayMinutes()),
                true, v -> chooseEphemeralDelay("Délai silencieux",
                        ephemeral.silentDelayMinutes(), minutes -> {
                            ephemeral.setSilentDelayMinutes(minutes);
                            showScreen(SCR_EPHEMERAL, false);
                        })));
        silent.addView(divider());
        silent.addView(settingRow(IconView.SHARE,
                "Partager et supprimer",
                "La capture se supprime toute seule ce délai après "
                        + "le partage",
                EphemeralLogic.delayLabel(ephemeral.shareDelayMinutes()),
                true, v -> chooseEphemeralDelay("Délai après partage",
                        ephemeral.shareDelayMinutes(), minutes -> {
                            ephemeral.setShareDelayMinutes(minutes);
                            showScreen(SCR_EPHEMERAL, false);
                        })));
        silent.addView(divider());
        silent.addView(switchRow(IconView.CALENDAR,
                "Rappel mensuel de nettoyage",
                "Le 1er du mois à 10 h, notification pour trier",
                ephemeral.monthlyReminder(),
                (button, isChecked) -> {
                    ephemeral.setMonthlyReminder(isChecked);
                    EphemeralEngine.armMonthlyReminder(this);
                    if (isChecked && Build.VERSION.SDK_INT >= 33
                            && !granted(
                                    "android.permission.POST_NOTIFICATIONS")) {
                        requestPermissions(new String[]{
                                "android.permission.POST_NOTIFICATIONS"},
                                REQ_POST_NOTIFICATIONS);
                    }
                }));

        LinearLayout deletion = ephemeralCard(body);
        deletion.addView(text("Suppression", 16, theme.text, true));
        boolean folderOk = EphemeralEngine.folderGranted(this, ephemeral);
        deletion.addView(settingRow(IconView.ALBUMS,
                "Dossier Screenshots",
                folderOk
                        ? "Accordé : suppressions sans dialogue à l'échéance"
                        : "Non accordé : corbeille système avec votre "
                                + "accord à chaque échéance",
                folderOk ? "OK" : "Choisir", true,
                v -> chooseEphemeralFolder()));
        deletion.addView(divider());
        deletion.addView(settingRow(IconView.TRASH, "Corbeille",
                "Récupérer les captures supprimées (30 jours)",
                null, true, v -> openList(LIST_TRASH, null, null)));
        TextView honesty = text("Android interdit de supprimer "
                + "silencieusement un média créé par une autre "
                + "application : sans le dossier accordé, l'accord "
                + "dans la corbeille système est obligatoire. "
                + "Alarmes exactes refusées : l'échéance peut glisser "
                + "de quelques minutes. Widgets d'écran d'accueil : "
                + "absents pour l'instant. Le texte OCR indexé reste "
                + "sur l'appareil et peut être effacé ci-dessous.",
                12, theme.muted, false);
        honesty.setPadding(0, dp(8), 0, dp(10));
        deletion.addView(honesty);
        deletion.addView(pillButton("Effacer le texte OCR indexé ("
                        + ephemeral.ocrCount() + ")",
                theme.surface, theme.text, v -> {
                    ephemeral.clearOcrIndex();
                    toast("Texte OCR effacé");
                    showScreen(SCR_EPHEMERAL, false);
                }), matchWrap());
    }

    private void chooseWindowDelay() {
        int[] values = {0, 2, 4, 8, 15};
        String[] labels = new String[values.length];
        int selected = 0;
        for (int i = 0; i < values.length; i++) {
            labels[i] = values[i] + " seconde(s)";
            if (values[i] == ephemeral.windowDelaySec()) selected = i;
        }
        new NiceDialog.Builder(this)
                .setTitle("Fenêtre retardée")
                .setSingleChoiceItems(labels, selected, (dialog, which) -> {
                    ephemeral.setWindowDelaySec(values[which]);
                    dialog.dismiss();
                    showScreen(SCR_EPHEMERAL, false);
                })
                .show();
    }

    private void chooseCloseBehavior() {
        String[] labels = {"Conserver la capture",
                "Programmer au délai par défaut ("
                        + EphemeralLogic.delayLabel(
                                ephemeral.defaultDelayMinutes()) + ")"};
        new NiceDialog.Builder(this)
                .setTitle("Fermeture sans choix")
                .setSingleChoiceItems(labels, ephemeral.closeBehavior(),
                        (dialog, which) -> {
                            ephemeral.setCloseBehavior(which);
                            dialog.dismiss();
                            showScreen(SCR_EPHEMERAL, false);
                        })
                .show();
    }


    // ---- Super Delete : accueil ---------------------------------------------------
    private View buildCleanScreen() {
        LinearLayout layout = column();
        layout.addView(screenHeader("Super Delete"));

        ScrollView scroll = new ScrollView(this);
        scrollKeeper.register(scroll, "clean");
        LinearLayout body = column();
        body.setPadding(dp(16), dp(6), dp(16), dp(112));
        scroll.addView(body);
        layout.addView(withFastHandle(scroll,
                        fastHandle(scroll, scrollFastModel(scroll))),
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        body.addView(ephemeralEntryCard());
        body.addView(cleanScopeSelector());
        final List<MediaItem> scoped = scopedCleanMedia();
        Set<String> done = store.cleanDone();
        int remaining = 0;
        for (MediaItem item : scoped) {
            if (!done.contains(item.uri)) remaining++;
        }
        int sorted = scoped.size() - remaining;
        int percent = scoped.isEmpty() ? 100
                : Math.round(100f * sorted / scoped.size());

        LinearLayout hero = column();
        hero.setBackground(rounded(theme.card, 24));
        hero.setPadding(dp(20), dp(18), dp(20), dp(18));
        LinearLayout heroTop = row();
        FrameLayout badge = new FrameLayout(this);
        badge.addView(new ScallopView(), new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        TextView percentView = text(percent + " %", 19, theme.onAccent, true);
        percentView.setGravity(Gravity.CENTER);
        badge.addView(percentView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        heroTop.addView(badge, new LinearLayout.LayoutParams(dp(84), dp(84)));
        LinearLayout heroTexts = column();
        heroTexts.setPadding(dp(18), 0, 0, 0);
        heroTexts.setLayoutParams(weight(1f));
        heroTexts.addView(text(remaining == 0
                        ? "Plus rien à trier"
                        : CleanLogic.formatCount(remaining)
                                + (remaining > 1
                                        ? " éléments restants à trier"
                                        : " élément restant à trier"),
                19, theme.text, true));
        heroTexts.addView(text(MediaLogic.formatSize(CleanLogic.totalBytes(scoped))
                + " au total · " + CleanLogic.scopeLabel(store.cleanScope()),
                13, theme.muted, false));
        heroTop.addView(heroTexts);
        hero.addView(heroTop);
        Button start = pillButton("Commencer le nettoyage",
                theme.accent, theme.onAccent, v -> {
                    List<MediaItem> scope = unsorted(scopedCleanMedia());
                    if (scope.isEmpty()) {
                        toast(CleanLogic.scopeEmptyMessage(store.cleanScope()));
                    } else {
                        startSession(CleanLogic.scopeLabel(store.cleanScope()),
                                scope);
                    }
                });
        LinearLayout.LayoutParams startParams = matchWrap();
        startParams.setMargins(0, dp(16), 0, 0);
        hero.addView(start, startParams);
        body.addView(hero);

        LinearLayout trio = row();
        trio.setPadding(0, dp(12), 0, dp(4));
        View dup = cleanTile(IconView.DUPLICATES, "Doublons", v -> openGroups(true));
        View sim = cleanTile(IconView.SIMILAR, "Similaires", v -> openGroups(false));
        View random = cleanTile(IconView.DICE, "Aléatoire 30", v -> {
            List<MediaItem> scope = unsorted(scopedCleanMedia());
            if (scope.isEmpty()) {
                toast(CleanLogic.scopeEmptyMessage(store.cleanScope()));
                return;
            }
            Collections.shuffle(scope, new Random());
            startSession("Aléatoire",
                    scope.subList(0, Math.min(30, scope.size())));
        });
        LinearLayout.LayoutParams p1 = weight(1f);
        p1.setMargins(0, 0, dp(5), 0);
        dup.setLayoutParams(p1);
        LinearLayout.LayoutParams p2 = weight(1f);
        p2.setMargins(dp(5), 0, dp(5), 0);
        sim.setLayoutParams(p2);
        LinearLayout.LayoutParams p3 = weight(1f);
        p3.setMargins(dp(5), 0, 0, 0);
        random.setLayoutParams(p3);
        trio.addView(dup);
        trio.addView(sim);
        trio.addView(random);
        body.addView(trio);
        LinearLayout smartCard = column();
        smartCard.setBackground(rounded(theme.card, 22));
        smartCard.setPadding(dp(16), dp(4), dp(16), dp(4));
        LinearLayout.LayoutParams smartParams = matchWrap();
        smartParams.setMargins(0, dp(12), 0, 0);
        smartCard.setLayoutParams(smartParams);
        smartCard.addView(cleanRow(IconView.BLURRY, "Photos floues", new ArrayList<>(),
                v -> openBlur()));
        smartCard.addView(divider());
        smartCard.addView(cleanRow(IconView.BURST, "Rafales (même minute)", new ArrayList<>(),
                v -> openBurst()));
        TextView smartNote = text("Similaires visuels et photos floues : "
                + "analyse des images sur ce téléphone, résultats à "
                + "vérifier avant toute suppression. Les captures sont "
                + "exclues des photos floues.", 12, theme.muted, false);
        smartNote.setPadding(0, dp(8), 0, dp(10));
        smartCard.addView(smartNote);
        body.addView(smartCard);

        long now = System.currentTimeMillis();
        TextView quickTitle = text("Sélection rapide", 18, theme.text, true);
        quickTitle.setPadding(dp(2), dp(20), 0, dp(10));
        body.addView(quickTitle);
        LinearLayout quickCard = column();
        quickCard.setBackground(rounded(theme.card, 22));
        quickCard.setPadding(dp(16), dp(4), dp(16), dp(4));
        String[] pickLabels = {"7 derniers jours", "Captures d'écran",
                "Grosses vidéos", "WhatsApp", "Grosses photos"};
        boolean first = true;
        for (int pick = 0; pick < pickLabels.length; pick++) {
            List<MediaItem> items = CleanLogic.quickPick(scoped, pick, now,
                    cleanScreenW(), cleanScreenH());
            if (items.isEmpty()) continue;
            if (!first) quickCard.addView(divider());
            first = false;
            final int pickIndex = pick;
            final String label = pickLabels[pick];
            quickCard.addView(cleanRow(label, items, v -> {
                List<MediaItem> scope = unsorted(
                        CleanLogic.quickPick(scopedCleanMedia(), pickIndex,
                                System.currentTimeMillis(),
                                cleanScreenW(), cleanScreenH()));
                if (scope.isEmpty()) {
                    toast("Déjà tout trié dans « " + label + " »");
                } else {
                    startSession(label, scope);
                }
            }));
        }
        if (first) {
            TextView none = text("Rien à signaler ici.", 14, theme.muted, false);
            none.setPadding(0, dp(12), 0, dp(12));
            quickCard.addView(none);
        }
        body.addView(quickCard);

        List<CleanLogic.MonthGroup> months = CleanLogic.monthsOf(scoped, now);
        int currentYear = -1;
        LinearLayout monthCard = null;
        for (CleanLogic.MonthGroup month : months) {
            if (month.year != currentYear) {
                currentYear = month.year;
                TextView yearTitle = text(String.valueOf(currentYear),
                        18, theme.text, true);
                yearTitle.setPadding(dp(2), dp(22), 0, dp(10));
                body.addView(yearTitle);
                monthCard = column();
                monthCard.setBackground(rounded(theme.card, 22));
                monthCard.setPadding(dp(16), dp(4), dp(16), dp(4));
                body.addView(monthCard);
            } else if (monthCard != null) {
                monthCard.addView(divider());
            }
            final CleanLogic.MonthGroup monthGroup = month;
            monthCard.addView(cleanRow(month.label, month.items, v -> {
                List<MediaItem> scope = unsorted(monthGroup.items);
                if (scope.isEmpty()) {
                    toast("Déjà tout trié pour " + monthGroup.label);
                } else {
                    startSession(monthGroup.label, scope);
                }
            }));
        }

        if (sorted > 0) {
            Button reset = pillButton("Réinitialiser la progression du tri",
                    theme.card, theme.text, v -> new NiceDialog.Builder(this)
                            .setTitle("Réinitialiser ?")
                            .setMessage("Les " + CleanLogic.formatCount(sorted)
                                    + " éléments déjà triés redeviendront "
                                    + "« à trier ». Aucune photo n'est touchée.")
                            .setNegativeButton("Annuler", null)
                            .setPositiveButton("Réinitialiser", (d, w) -> {
                                store.clearCleanDone();
                                showScreen(SCR_CLEAN, false);
                            })
                            .show());
            LinearLayout.LayoutParams resetParams = matchWrap();
            resetParams.setMargins(0, dp(22), 0, 0);
            body.addView(reset, resetParams);
        }
        return layout;
    }

    /** Badge festonné violet, comme la référence Super Delete. */
    private class ScallopView extends View {
        ScallopView() { super(MainActivity.this); }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float base = Math.min(cx, cy) - dp(4);
            android.graphics.Path path = new android.graphics.Path();
            int lobes = 12;
            for (int i = 0; i <= lobes * 8; i++) {
                double a = i * Math.PI * 2 / (lobes * 8);
                float r = base * (0.92f + 0.08f
                        * (float) Math.cos(a * lobes));
                float x = cx + (float) Math.cos(a) * r;
                float y = cy + (float) Math.sin(a) * r;
                if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            path.close();
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setColor(theme.accent);
            canvas.drawPath(path, paint);
        }
    }

    private View cleanTile(int icon, String label, View.OnClickListener listener) {
        LinearLayout tile = column();
        tile.setGravity(Gravity.CENTER);
        tile.setBackground(rounded(theme.card, 20));
        tile.setPadding(dp(6), dp(16), dp(6), dp(14));
        tile.addView(new IconView(this, icon, theme.accent),
                new LinearLayout.LayoutParams(dp(28), dp(28)));
        TextView labelView = text(label, 13, theme.text, false);
        labelView.setGravity(Gravity.CENTER);
        labelView.setPadding(0, dp(8), 0, 0);
        tile.addView(labelView);
        tile.setOnClickListener(listener);
        return tile;
    }

    /** Ligne sélection rapide / mois : libellé, compteurs, 3 miniatures. */
    private View cleanRow(String label, List<MediaItem> items,
                          View.OnClickListener listener) {
        return cleanRow(-1, label, items, listener);
    }

    /** Même ligne avec icône verre à gauche (0.7.2). */
    private View cleanRow(int icon, String label, List<MediaItem> items,
                          View.OnClickListener listener) {
        LinearLayout rowLayout = row();
        rowLayout.setPadding(0, dp(12), 0, dp(12));
        if (icon >= 0) {
            IconView iconView = new IconView(this, icon, theme.accent);
            LinearLayout.LayoutParams iconParams =
                    new LinearLayout.LayoutParams(dp(30), dp(30));
            iconParams.setMargins(0, 0, dp(12), 0);
            iconParams.gravity = Gravity.CENTER_VERTICAL;
            rowLayout.addView(iconView, iconParams);
        }
        LinearLayout texts = column();
        texts.setLayoutParams(weight(1f));
        texts.addView(text(label, 16, theme.text, false));
        texts.addView(text(items.isEmpty() ? "Analyse à la demande"
                        : CleanLogic.formatCount(items.size()) + " éléments · "
                                + MediaLogic.formatSize(CleanLogic.totalBytes(items)),
                12, theme.muted, false));
        rowLayout.addView(texts);
        addOverlapThumbs(rowLayout, items);
        IconView chevron = new IconView(this, IconView.CHEVRON, theme.muted);
        LinearLayout.LayoutParams chevParams =
                new LinearLayout.LayoutParams(dp(18), dp(18));
        chevParams.setMargins(dp(8), 0, 0, 0);
        rowLayout.addView(chevron, chevParams);
        rowLayout.setOnClickListener(listener);
        return rowLayout;
    }

    private List<MediaItem> unsorted(List<MediaItem> items) {
        Set<String> done = store.cleanDone();
        List<MediaItem> out = new ArrayList<>();
        for (MediaItem item : items) {
            if (!done.contains(item.uri)) out.add(item);
        }
        Collections.sort(out, (a, b) -> Long.compare(b.dateMillis, a.dateMillis));
        return out;
    }

    // ---- Session de tri swipe-and-clean ------------------------------------------
    private void startSession(String title, List<MediaItem> scope) {
        if (scope == null || scope.isEmpty()) {
            new NiceDialog.Builder(this)
                    .setTitle(title)
                    .setMessage(CleanLogic.scopeEmptyMessage(store.cleanScope()))
                    .setPositiveButton("Compris", null)
                    .show();
            return;
        }
        int cleanScope = store.cleanScope();
        sessionTitle = cleanScope == CleanLogic.SCOPE_ALL
                || title.equals(CleanLogic.scopeLabel(cleanScope))
                ? title
                : title + " · " + CleanLogic.scopeLabel(cleanScope);
        session = new SwipeSession(scope);
        sessionPrevFavorite.clear();
        sessionPrevDone.clear();
        showScreen(SCR_SESSION, false);
    }

    private View buildSessionScreen() {
        // Nouvelle carte (décision, annulation, entrée) : l'ancien
        // lecteur est libéré avant d'en créer un autre.
        releaseSwipeVideo();
        LinearLayout layout = column();
        layout.setBackgroundColor(Color.BLACK);
        if (session == null || session.isFinished()) {
            // Ne devrait pas arriver : retour à l'accueil du nettoyage.
            handler.post(() -> showScreen(SCR_CLEAN, true));
            return layout;
        }

        // En-tête : ✕, titre + position, annuler.
        LinearLayout header = row();
        header.setPadding(dp(16), dp(12), dp(16), dp(8));
        FrameLayout close = circleButton(IconView.CLOSE, Color.WHITE,
                0xFF1C1C22, 52, v -> exitSession());
        close.setContentDescription("Fermer la session");
        header.addView(close);
        LinearLayout titles = column();
        titles.setPadding(dp(16), 0, dp(8), 0);
        titles.setLayoutParams(weight(1f));
        titles.addView(text(sessionTitle, 21, Color.WHITE, true));
        titles.addView(text(session.position() + " sur " + session.total(),
                13, 0xFF9A9AA6, false));
        header.addView(titles);
        FrameLayout undo = circleButton(IconView.UNDO,
                session.canUndo() ? Color.WHITE : 0xFF55555F,
                0xFF1C1C22, 52, v -> undoDecision());
        undo.setContentDescription("Annuler le dernier choix");
        header.addView(undo);
        layout.addView(header);

        // Fine barre de progression violette.
        LinearLayout progress = row();
        progress.setPadding(dp(16), dp(2), dp(16), dp(10));
        View fill = new View(this);
        fill.setBackground(rounded(theme.accent, 3));
        fill.setLayoutParams(new LinearLayout.LayoutParams(
                0, dp(4), Math.max(0.001f, session.decidedCount())));
        View rest = new View(this);
        rest.setBackground(rounded(0xFF2A2145, 3));
        rest.setLayoutParams(new LinearLayout.LayoutParams(
                0, dp(4), Math.max(0.001f, session.total() - session.decidedCount())));
        progress.addView(fill);
        progress.addView(rest);
        layout.addView(progress);

        // Pile de cartes.
        FrameLayout stack = new FrameLayout(this);
        stack.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        MediaItem next = session.next();
        if (next != null) {
            FrameLayout nextCard = makeSwipeCard(next, false);
            nextCard.setScaleX(0.96f);
            nextCard.setScaleY(0.96f);
            nextCard.setAlpha(0.85f);
            FrameLayout.LayoutParams nextParams = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT);
            nextParams.setMargins(dp(14), dp(4), dp(14), dp(8));
            stack.addView(nextCard, nextParams);
        }
        FrameLayout card = makeSwipeCard(session.current(), true);
        FrameLayout.LayoutParams cardParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT);
        cardParams.setMargins(dp(10), 0, dp(10), dp(4));
        stack.addView(card, cardParams);
        layout.addView(stack);
        installSwipe(card);
        // Préchargement net des 2 prochaines cartes, sans bloquer le geste.
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int screenH = getResources().getDisplayMetrics().heightPixels;
        for (MediaItem upcoming : session.upcoming(2)) {
            ThumbLoader.get(this).preloadSharp(upcoming, screenW, screenH);
        }

        // Bas : corbeille + badge, Supprimer, Garder, cœur.
        LinearLayout bottom = row();
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        bottom.setPadding(dp(16), dp(10), dp(16), dp(18 + bottomInset / Math.max(1, dp(1))));
        FrameLayout trashBox = new FrameLayout(this);
        FrameLayout trashButton = circleButton(IconView.TRASH, RED, 0xFF1C1C22, 60,
                v -> { if (!decisionInFlight) openReviewFromSession(); });
        trashButton.setContentDescription("Vérifier les suppressions en attente");
        trashBox.addView(trashButton, new FrameLayout.LayoutParams(dp(60), dp(60)));
        int pending = session.pendingDeleteCount();
        if (pending > 0) {
            TextView badge = text(String.valueOf(pending), 12, Color.WHITE, true);
            badge.setGravity(Gravity.CENTER);
            GradientDrawable badgeBg = new GradientDrawable();
            badgeBg.setShape(GradientDrawable.OVAL);
            badgeBg.setColor(RED);
            badge.setBackground(badgeBg);
            FrameLayout.LayoutParams badgeParams =
                    new FrameLayout.LayoutParams(dp(24), dp(24));
            badgeParams.gravity = Gravity.TOP | Gravity.END;
            trashBox.addView(badge, badgeParams);
        }
        bottom.addView(trashBox, new LinearLayout.LayoutParams(dp(64), dp(64)));

        // « Supprimer » sur une ligne, jamais coupé (« Supprime /
        // r » sur la capture du 2027-01-01) : padding horizontal
        // réduit, une seule ligne, poids supérieur à Garder, même
        // hauteur pour les deux boutons pleins lumineux.
        Button delete = pillButton("Supprimer", RED, Color.WHITE,
                v -> animateDecision(card, SwipeSession.Decision.DELETE));
        delete.setSingleLine(true);
        delete.setPadding(dp(6), dp(12), dp(6), dp(12));
        delete.setMinWidth(0);
        LinearLayout.LayoutParams deleteParams =
                new LinearLayout.LayoutParams(0, dp(60), 1.3f);
        deleteParams.setMargins(dp(10), 0, dp(5), 0);
        delete.setLayoutParams(deleteParams);
        bottom.addView(delete);
        Button keep = pillButton("Garder", GREEN, Color.WHITE,
                v -> animateDecision(card, SwipeSession.Decision.KEEP));
        keep.setSingleLine(true);
        keep.setPadding(dp(6), dp(12), dp(6), dp(12));
        keep.setMinWidth(0);
        LinearLayout.LayoutParams keepParams =
                new LinearLayout.LayoutParams(0, dp(60), 1f);
        keepParams.setMargins(dp(5), 0, dp(10), 0);
        keep.setLayoutParams(keepParams);
        bottom.addView(keep);

        FrameLayout heart = new FrameLayout(this);
        GradientDrawable heartBg = new GradientDrawable();
        heartBg.setShape(GradientDrawable.OVAL);
        heartBg.setColor(0xFF1C1C22);
        heart.setBackground(heartBg);
        IconView heartIcon = new IconView(this, IconView.HEART, PINK);
        heartIcon.setFilled(true);
        FrameLayout.LayoutParams heartIconParams =
                new FrameLayout.LayoutParams(dp(30), dp(30));
        heartIconParams.gravity = Gravity.CENTER;
        heart.addView(heartIcon, heartIconParams);
        heart.setContentDescription("Favori");
        heart.setOnClickListener(v ->
                animateDecision(card, SwipeSession.Decision.FAVORITE));
        bottom.addView(heart, new LinearLayout.LayoutParams(dp(60), dp(60)));
        layout.addView(bottom);
        return layout;
    }

    /**
     * Carte de tri comme la vidéo : fond flouté de la même image,
     * photo NETTE au centre à la résolution de l'écran (jamais la
     * miniature de grille étirée — c'était le flou signalé), voile,
     * rond central, pastille date/taille.
     *
     * Vidéo (0.5.2, signalé par l'utilisateur : « je ne peux pas
     * voir les vidéos sur le swipe & clean ») : avant, la carte ne
     * contenait que deux ImageView, aucun lecteur — au mieux un
     * poster figé, au pire noir. Carte courante : poster net
     * immédiat dessous, lecture muette en boucle par-dessus
     * (TextureView, qui suit translation/rotation/clip de la carte
     * pendant le geste, contrairement à une SurfaceView), tap =
     * pause/lecture. Carte suivante : poster préchargé seulement,
     * aucun second lecteur.
     */
    private FrameLayout makeSwipeCard(MediaItem item, boolean current) {
        FrameLayout card = new FrameLayout(this);
        card.setBackgroundColor(0xFF1C1C22);
        clipRounded(card, 28);
        ImageView blurred = new ImageView(this);
        blurred.setScaleType(ImageView.ScaleType.CENTER_CROP);
        blurred.setAlpha(0.85f);
        card.addView(blurred, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        ThumbLoader.get(this).load(item.uri, blurred, 180);
        if (Build.VERSION.SDK_INT >= 31) {
            blurred.setRenderEffect(RenderEffect.createBlurEffect(
                    42f, 42f, Shader.TileMode.CLAMP));
        }
        View darken = new View(this);
        darken.setBackgroundColor(0x33000000);
        card.addView(darken, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        ImageView image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        card.addView(image, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        ThumbLoader.get(this).loadSharp(item, image,
                getResources().getDisplayMetrics().widthPixels,
                getResources().getDisplayMetrics().heightPixels);

        if (item.isVideo && current) {
            TextureView texture = new TextureView(this);
            texture.setAlpha(0f); // poster visible jusqu'à la 1re image
            card.addView(texture, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT));
            startSwipeVideo(item, texture);
        }

        View veil = new View(this);
        veil.setTag("swipeVeil");
        veil.setAlpha(0f);
        card.addView(veil, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        FrameLayout centerBadge = new FrameLayout(this);
        centerBadge.setTag("swipeBadge");
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setShape(GradientDrawable.OVAL);
        badgeBg.setColor(Color.WHITE);
        centerBadge.setBackground(badgeBg);
        centerBadge.setAlpha(0f);
        FrameLayout.LayoutParams badgeParams =
                new FrameLayout.LayoutParams(dp(120), dp(120));
        badgeParams.gravity = Gravity.CENTER;
        card.addView(centerBadge, badgeParams);

        if (item.isVideo && current) {
            TextView playBadge = text("▶", 30, Color.WHITE, true);
            playBadge.setGravity(Gravity.CENTER);
            GradientDrawable playBg = new GradientDrawable();
            playBg.setShape(GradientDrawable.OVAL);
            playBg.setColor(0x99000000);
            playBadge.setBackground(playBg);
            playBadge.setVisibility(View.GONE);
            FrameLayout.LayoutParams playParams =
                    new FrameLayout.LayoutParams(dp(76), dp(76));
            playParams.gravity = Gravity.CENTER;
            card.addView(playBadge, playParams);
            swipePlayBadge = playBadge;
        }

        if (item.isVideo && current) {
            addSwipeVideoControls(card, item);
        }

        String date = new SimpleDateFormat(store.datePattern(), Locale.FRENCH)
                .format(new Date(item.dateMillis));
        TextView pill = text(date + " · " + MediaLogic.formatSize(item.sizeBytes)
                        + (item.isVideo
                        ? " · ▶ " + MediaLogic.formatDuration(item.durationMs)
                                : ""),
                13, Color.WHITE, false);
        pill.setBackground(rounded(0x99000000, 16));
        pill.setPadding(dp(13), dp(6), dp(13), dp(6));
        FrameLayout.LayoutParams pillParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT);
        pillParams.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        pillParams.setMargins(0, 0, 0, dp(item.isVideo && current ? 76 : 18));
        card.addView(pill, pillParams);
        return card;
    }

    /**
     * Lecture muette en boucle dans la carte courante. Un seul
     * lecteur à la fois ; tout rappel asynchrone vérifie la
     * génération pour ne jamais agir sur une carte déjà décidée.
     */
    private void startSwipeVideo(MediaItem item, TextureView texture) {
        releaseSwipeVideo();
        swipeTexture = texture;
        swipeVideoUri = item.uri;
        swipeVideoUserPaused = false;
        swipeVideoPrepared = false;
        final int gen = ++swipeVideoGen;
        texture.setSurfaceTextureListener(
                new TextureView.SurfaceTextureListener() {
                    @Override
                    public void onSurfaceTextureAvailable(
                            SurfaceTexture surface, int width, int height) {
                        if (gen != swipeVideoGen) return;
                        new Thread(() -> {
                            int rotation = 0;
                            int codedW = 0;
                            int codedH = 0;
                            android.media.MediaMetadataRetriever retriever =
                                    new android.media.MediaMetadataRetriever();
                            try {
                                retriever.setDataSource(MainActivity.this,
                                        Uri.parse(item.uri));
                                String raw = retriever.extractMetadata(
                                        android.media.MediaMetadataRetriever
                                                .METADATA_KEY_VIDEO_ROTATION);
                                if (raw != null) {
                                    rotation = Integer.parseInt(raw);
                                }
                                // Dimensions codées (avant rotation) :
                                // comparées à celles du lecteur pour
                                // savoir s'il a déjà pivoté (0.7.4).
                                String rawW = retriever.extractMetadata(
                                        android.media.MediaMetadataRetriever
                                                .METADATA_KEY_VIDEO_WIDTH);
                                String rawH = retriever.extractMetadata(
                                        android.media.MediaMetadataRetriever
                                                .METADATA_KEY_VIDEO_HEIGHT);
                                if (rawW != null) {
                                    codedW = Integer.parseInt(rawW);
                                }
                                if (rawH != null) {
                                    codedH = Integer.parseInt(rawH);
                                }
                            } catch (Exception ignored) {
                            } finally {
                                try { retriever.release(); }
                                catch (Exception ignored) { }
                            }
                            final int found = rotation;
                            final int foundW = codedW;
                            final int foundH = codedH;
                            handler.post(() -> {
                                if (gen != swipeVideoGen) return;
                                swipeVideoRotation = found;
                                swipeVideoCodedW = foundW;
                                swipeVideoCodedH = foundH;
                                createSwipePlayer(item, surface, gen);
                            });
                        }).start();
                    }

                    private void createSwipePlayer(MediaItem item,
                            SurfaceTexture surface, int gen) {
                        try {
                            MediaPlayer player = new MediaPlayer();
                            swipePlayer = player;
                            player.setSurface(new Surface(surface));
                            player.setDataSource(MainActivity.this,
                                    Uri.parse(item.uri));
                            player.setLooping(true);
                            player.setAudioAttributes(
                                    new AudioAttributes.Builder()
                                            .setUsage(AudioAttributes
                                                    .USAGE_MEDIA)
                                            .setContentType(AudioAttributes
                                                    .CONTENT_TYPE_MOVIE)
                                            .build());
                            float vol = store.swipeVideoSound() ? 1f : 0f;
                            player.setVolume(vol, vol);
                            player.setOnVideoSizeChangedListener(
                                    (mp, w, h) -> fitSwipeTexture(w, h));
                            player.setOnInfoListener((mp, what, extra) -> {
                                if (what == MediaPlayer
                                        .MEDIA_INFO_VIDEO_RENDERING_START
                                        && gen == swipeVideoGen
                                        && swipeTexture != null) {
                                    swipeTexture.setAlpha(1f);
                                }
                                return false;
                            });
                            player.setOnPreparedListener(mp -> {
                                if (gen != swipeVideoGen) return;
                                swipeVideoPrepared = true;
                                try {
                                    swipeDurationMs = Math.max(0,
                                            mp.getDuration());
                                } catch (Exception ignored) {
                                    swipeDurationMs = item.durationMs;
                                }
                                updateSwipeVideoControls();
                                handler.removeCallbacks(swipeProgressTick);
                                handler.post(swipeProgressTick);
                                fitSwipeTexture(mp.getVideoWidth(),
                                        mp.getVideoHeight());
                                if (!swipeVideoUserPaused
                                        && activityResumed
                                        && screen == SCR_SESSION
                                        && !decisionInFlight) {
                                    mp.start();
                                    applySwipeSound();
                                    // Filet si l'info de 1re image
                                    // n'arrive pas : révéler quand même.
                                    handler.postDelayed(() -> {
                                        if (gen == swipeVideoGen
                                                && swipeTexture != null) {
                                            swipeTexture.setAlpha(1f);
                                        }
                                    }, 400);
                                } else if (swipePlayBadge != null) {
                                    swipePlayBadge.setVisibility(View.VISIBLE);
                                }
                            });
                            player.setOnErrorListener((mp, what, extra) -> {
                                if (gen == swipeVideoGen) {
                                    releaseSwipeVideo();
                                    toast("Vidéo illisible ici : "
                                            + "poster affiché");
                                }
                                return true;
                            });
                            player.prepareAsync();
                        } catch (Exception e) {
                            if (gen == swipeVideoGen) {
                                releaseSwipeVideo();
                                toast("Vidéo illisible ici : poster affiché");
                            }
                        }
                    }

                    @Override
                    public void onSurfaceTextureSizeChanged(
                            SurfaceTexture surface, int width, int height) {
                        if (gen == swipeVideoGen && swipePlayer != null) {
                            try {
                                fitSwipeTexture(swipePlayer.getVideoWidth(),
                                        swipePlayer.getVideoHeight());
                            } catch (Exception ignored) { }
                        }
                    }

                    @Override
                    public boolean onSurfaceTextureDestroyed(
                            SurfaceTexture surface) {
                        if (gen == swipeVideoGen) releaseSwipeVideo();
                        return true;
                    }

                    @Override
                    public void onSurfaceTextureUpdated(
                            SurfaceTexture surface) {
                    }
                });
    }

    /**
     * Cadre la vidéo en « tenir dans la carte », sans déformation.
     * MediaPlayer applique déjà la rotation métadonnée vers la
     * Surface et rapporte les dimensions pivotées : re-pivoter
     * ici donnait une vidéo sur le côté (double rotation,
     * signalé le 2027-01-01). SwipeVideoLogic.textureFit décide
     * d'après les dimensions codées/rapportées ; en pratique on
     * ne fait plus que cadrer le rapport d'affichage.
     */
    private void fitSwipeTexture(int videoW, int videoH) {
        TextureView texture = swipeTexture;
        if (texture == null || videoW <= 0 || videoH <= 0) return;
        int viewW = texture.getWidth();
        int viewH = texture.getHeight();
        if (viewW <= 0 || viewH <= 0) {
            final int gen = swipeVideoGen;
            texture.post(() -> {
                if (gen == swipeVideoGen) fitSwipeTexture(videoW, videoH);
            });
            return;
        }
        float[] fit = SwipeVideoLogic.textureFit(viewW, viewH,
                videoW, videoH, swipeVideoCodedW, swipeVideoCodedH,
                swipeVideoRotation);
        Matrix matrix = new Matrix();
        matrix.setScale(fit[0], fit[1], viewW / 2f, viewH / 2f);
        if (fit[2] != 0f) {
            matrix.postRotate(fit[2], viewW / 2f, viewH / 2f);
        }
        texture.setTransform(matrix);
    }

    /** Libère le lecteur de la carte ; sans effet s'il n'y en a pas. */
    private void releaseSwipeVideo() {
        handler.removeCallbacks(swipeProgressTick);
        abandonSwipeAudioFocus();
        swipeVideoGen++;
        MediaPlayer player = swipePlayer;
        swipePlayer = null;
        swipeTexture = null;
        swipePlayBadge = null;
        swipeVideoUri = null;
        swipeVideoPrepared = false;
        swipeVideoUserPaused = false;
        swipeVideoRotation = 0;
        swipeVideoCodedW = 0;
        swipeVideoCodedH = 0;
        swipeSoundIcon = null;
        swipeSeekView = null;
        swipeTimeText = null;
        swipeDurationMs = 0;
        swipeSeekFraction = 0f;
        swipeScrubbing = false;
        swipeWasPlayingBeforeScrub = false;
        if (player != null) {
            try { player.stop(); } catch (Exception ignored) { }
            try { player.release(); } catch (Exception ignored) { }
        }
    }

    /** Tap sur la carte vidéo : pause / lecture. */
    private void toggleSwipeVideo() {
        if (swipePlayer == null || !swipeVideoPrepared) return;
        try {
            if (swipePlayer.isPlaying()) {
                swipePlayer.pause();
                abandonSwipeAudioFocus();
                swipeVideoUserPaused = true;
                if (swipePlayBadge != null) {
                    swipePlayBadge.setVisibility(View.VISIBLE);
                }
            } else {
                swipePlayer.start();
                applySwipeSound();
                swipeVideoUserPaused = false;
                if (swipePlayBadge != null) {
                    swipePlayBadge.setVisibility(View.GONE);
                }
                if (swipeTexture != null) swipeTexture.setAlpha(1f);
            }
        } catch (Exception ignored) {
        }
    }


    /**
     * Contrôles de la carte vidéo courante (0.7.7, demande :
     * « je ne peux pas écouter le son… j'aimerais bien aussi
     * avoir un lecteur pour avancer la vidéo ») : bouton son
     * haut-droit (état mémorisé), barre de progression glissable
     * en bas avec temps écoulé/total. Enfants cliquables de la
     * carte : ils consomment leurs touches, donc aucun conflit
     * avec le swipe garder/supprimer/favori ni le tap pause.
     * Carte suivante : aucun contrôle, aucun lecteur, aucun son.
     * Même carte pour Glisser et trier (captures éphémères).
     */
    private void addSwipeVideoControls(FrameLayout card, MediaItem item) {
        swipeDurationMs = Math.max(0, item.durationMs);
        swipeSeekFraction = 0f;

        FrameLayout sound = new FrameLayout(this);
        GradientDrawable soundBg = new GradientDrawable();
        soundBg.setShape(GradientDrawable.OVAL);
        soundBg.setColor(0x99000000);
        sound.setBackground(soundBg);
        IconView soundIcon = new IconView(this,
                store.swipeVideoSound()
                        ? IconView.VOLUME : IconView.VOLUME_OFF,
                Color.WHITE);
        FrameLayout.LayoutParams iconParams =
                new FrameLayout.LayoutParams(dp(36), dp(36));
        iconParams.gravity = Gravity.CENTER;
        sound.addView(soundIcon, iconParams);
        sound.setContentDescription(store.swipeVideoSound()
                ? "Couper le son de la vidéo"
                : "Activer le son de la vidéo");
        sound.setOnClickListener(v -> toggleSwipeSound(sound));
        FrameLayout.LayoutParams soundParams =
                new FrameLayout.LayoutParams(dp(52), dp(52));
        soundParams.gravity = Gravity.TOP | Gravity.END;
        soundParams.setMargins(0, dp(14), dp(14), 0);
        card.addView(sound, soundParams);
        swipeSoundIcon = soundIcon;

        LinearLayout bar = row();
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(rounded(0x99000000, 20));
        bar.setPadding(dp(14), dp(4), dp(14), dp(4));
        TextView time = text("0:00 / "
                + MediaLogic.formatDuration(swipeDurationMs),
                12, Color.WHITE, false);
        time.setSingleLine(true);
        bar.addView(time);
        swipeTimeText = time;

        View seek = new View(this) {
            @Override
            protected void onDraw(Canvas canvas) {
                super.onDraw(canvas);
                float pad = dp(10);
                float cy = getHeight() / 2f;
                Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeWidth(dp(5));
                paint.setColor(0x66FFFFFF);
                canvas.drawLine(pad, cy, getWidth() - pad, cy, paint);
                float x = pad + swipeSeekFraction
                        * Math.max(0f, getWidth() - 2f * pad);
                paint.setColor(theme.accent);
                canvas.drawLine(pad, cy, x, cy, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.WHITE);
                canvas.drawCircle(x, cy, dp(9), paint);
                paint.setColor(theme.accent);
                canvas.drawCircle(x, cy, dp(5), paint);
            }
        };
        seek.setContentDescription("Avancer ou reculer la vidéo");
        seek.setOnTouchListener((view, event) -> {
            float fraction = SwipeVideoLogic.seekFraction(
                    event.getX(), view.getWidth(), dp(10));
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    swipeScrubbing = true;
                    swipeWasPlayingBeforeScrub = swipePlayer != null
                            && swipeVideoPrepared
                            && isSwipePlaying();
                    if (swipeWasPlayingBeforeScrub) {
                        try { swipePlayer.pause(); }
                        catch (Exception ignored) { }
                    }
                    scrubSwipeVideoTo(fraction);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (swipeScrubbing) scrubSwipeVideoTo(fraction);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (swipeScrubbing) scrubSwipeVideoTo(fraction);
                    swipeScrubbing = false;
                    if (swipeWasPlayingBeforeScrub
                            && !swipeVideoUserPaused
                            && swipePlayer != null
                            && swipeVideoPrepared) {
                        try {
                            swipePlayer.start();
                            applySwipeSound();
                        } catch (Exception ignored) { }
                    }
                    swipeWasPlayingBeforeScrub = false;
                    updateSwipeVideoControls();
                    return true;
                default:
                    return true;
            }
        });
        LinearLayout.LayoutParams seekParams =
                new LinearLayout.LayoutParams(0, dp(44), 1f);
        seekParams.setMargins(dp(10), 0, 0, 0);
        bar.addView(seek, seekParams);
        swipeSeekView = seek;

        FrameLayout.LayoutParams barParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, dp(52));
        barParams.gravity = Gravity.BOTTOM;
        barParams.setMargins(dp(14), 0, dp(14), dp(14));
        card.addView(bar, barParams);
    }

    private boolean isSwipePlaying() {
        try {
            return swipePlayer != null && swipePlayer.isPlaying();
        } catch (Exception ignored) {
            return false;
        }
    }

    private void scrubSwipeVideoTo(float fraction) {
        swipeSeekFraction = fraction;
        long target = SwipeVideoLogic.seekPositionMs(
                fraction, swipeDurationMs);
        if (swipePlayer != null && swipeVideoPrepared) {
            try { swipePlayer.seekTo((int) target); }
            catch (Exception ignored) { }
        }
        if (swipeTimeText != null) {
            swipeTimeText.setText(MediaLogic.formatDuration(target)
                    + " / " + MediaLogic.formatDuration(swipeDurationMs));
        }
        if (swipeSeekView != null) swipeSeekView.invalidate();
        if (swipeTexture != null) swipeTexture.setAlpha(1f);
    }

    /** Barre + temps suivent la lecture (tick 250 ms). */
    private void updateSwipeVideoControls() {
        if (swipeScrubbing) return;
        long position = 0;
        if (swipePlayer != null && swipeVideoPrepared) {
            try {
                position = Math.max(0, swipePlayer.getCurrentPosition());
                int duration = swipePlayer.getDuration();
                if (duration > 0) swipeDurationMs = duration;
            } catch (Exception ignored) { }
        }
        swipeSeekFraction = SwipeVideoLogic.playedFraction(
                position, swipeDurationMs);
        if (swipeTimeText != null) {
            swipeTimeText.setText(MediaLogic.formatDuration(position)
                    + " / " + MediaLogic.formatDuration(swipeDurationMs));
        }
        if (swipeSeekView != null) swipeSeekView.invalidate();
    }

    /** Bascule son on/off, état mémorisé entre les cartes. */
    private void toggleSwipeSound(View button) {
        boolean enabled = !store.swipeVideoSound();
        store.setSwipeVideoSound(enabled);
        if (swipeSoundIcon != null) {
            swipeSoundIcon.setType(enabled
                    ? IconView.VOLUME : IconView.VOLUME_OFF);
        }
        button.setContentDescription(enabled
                ? "Couper le son de la vidéo"
                : "Activer le son de la vidéo");
        applySwipeSound();
    }

    /**
     * Applique l'état son au lecteur courant : volume système
     * respecté (1,0 = niveau du téléphone), focus audio demandé
     * seulement si le son est actif et la vidéo en lecture,
     * abandonné dès que le son est coupé.
     */
    private void applySwipeSound() {
        boolean enabled = store.swipeVideoSound();
        if (swipePlayer != null) {
            float vol = enabled ? 1f : 0f;
            try { swipePlayer.setVolume(vol, vol); }
            catch (Exception ignored) { }
        }
        if (enabled && isSwipePlaying()) {
            requestSwipeAudioFocus();
        } else if (!enabled) {
            abandonSwipeAudioFocus();
        }
    }

    private void requestSwipeAudioFocus() {
        try {
            AudioManager audio = (AudioManager)
                    getSystemService(AUDIO_SERVICE);
            if (audio == null) return;
            if (swipeAudioFocus == null) {
                swipeAudioFocus = new AudioFocusRequest.Builder(
                        AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(
                                        AudioAttributes.CONTENT_TYPE_MOVIE)
                                .build())
                        .setOnAudioFocusChangeListener(change -> {
                            if (change == AudioManager
                                            .AUDIOFOCUS_LOSS
                                    || change == AudioManager
                                            .AUDIOFOCUS_LOSS_TRANSIENT) {
                                if (swipePlayer != null) {
                                    try { swipePlayer.setVolume(0f, 0f); }
                                    catch (Exception ignored) { }
                                }
                            } else if (change == AudioManager
                                    .AUDIOFOCUS_GAIN) {
                                applySwipeSound();
                            }
                        })
                        .build();
            }
            audio.requestAudioFocus(swipeAudioFocus);
        } catch (Exception ignored) { }
    }

    private void abandonSwipeAudioFocus() {
        if (swipeAudioFocus == null) return;
        try {
            AudioManager audio = (AudioManager)
                    getSystemService(AUDIO_SERVICE);
            if (audio != null) {
                audio.abandonAudioFocusRequest(swipeAudioFocus);
            }
        } catch (Exception ignored) { }
    }

    private void setCardFeedback(FrameLayout card, SwipeSession.Decision decision,
                                 float strength) {
        View veil = card.findViewWithTag("swipeVeil");
        FrameLayout badge = (FrameLayout) card.findViewWithTag("swipeBadge");
        if (veil == null || badge == null) return;
        float s = Math.max(0f, Math.min(1f, strength));
        if (decision == null || s <= 0.01f) {
            veil.animate().cancel();
            badge.animate().cancel();
            veil.setAlpha(0f);
            badge.setAlpha(0f);
            return;
        }
        // Voile plein carte au-dessus de la photo et de la vidéo,
        // rond blanc au-dessus du voile (0.7.5).
        veil.bringToFront();
        badge.bringToFront();
        int color = decision == SwipeSession.Decision.DELETE ? RED
                : decision == SwipeSession.Decision.KEEP ? GREEN : PINK;
        veil.setBackgroundColor(color);
        // Voile plein comme la vidéo de référence (0.7.4) :
        // droite vert, gauche rouge, haut rose, opacité
        // proportionnelle au glissement jusqu'à pleine au seuil.
        veil.animate().cancel();
        badge.animate().cancel();
        veil.setAlpha(SwipeVideoLogic.veilAlpha(s));
        // Haut : cœur en session normale, horloge en Glisser et
        // trier (programmer la suppression de la capture).
        // Cause du bug 0.7.4 (« il n'y a pas le rouge et le
        // vert », vidéo du 2027-01-01) : la clé d'icône était
        // écrite dans badge.setTag(...), écrasant l'étiquette de
        // recherche « swipeBadge ». Dès le premier ACTION_MOVE,
        // findViewWithTag("swipeBadge") rendait null et chaque
        // appel suivant abandonnait : voile et rond figés à
        // l'opacité quasi nulle du premier mouvement, jamais
        // rouges ni verts. La clé vit maintenant sur l'icône
        // enfant, l'étiquette du rond ne change jamais.
        String badgeKey = SwipeVideoLogic.badgeKey(decision.name(),
                ephemeralSession);
        String currentKey = badge.getChildCount() > 0
                ? String.valueOf(badge.getChildAt(0).getTag()) : null;
        if (!badgeKey.equals(currentKey)) {
            badge.removeAllViews();
            int icon = decision == SwipeSession.Decision.DELETE ? IconView.TRASH
                    : decision == SwipeSession.Decision.KEEP ? IconView.CHECK
                    : ephemeralSession ? IconView.CLOCK : IconView.HEART;
            IconView iconView = new IconView(this, icon, color);
            iconView.setTag(badgeKey);
            // Glyphe coloré sur rond blanc, pas la tuile verre.
            iconView.setGlyphOnly(true);
            iconView.setFilled(decision == SwipeSession.Decision.FAVORITE
                    && !ephemeralSession);
            FrameLayout.LayoutParams params =
                    new FrameLayout.LayoutParams(dp(56), dp(56));
            params.gravity = Gravity.CENTER;
            badge.addView(iconView, params);
        }
        badge.setAlpha(Math.min(1f, s * 1.8f));
        float scale = 0.7f + 0.3f * s;
        badge.setScaleX(scale);
        badge.setScaleY(scale);
    }

    /** Efface voile et rond central en fondu (retour élastique). */
    private void fadeCardFeedback(FrameLayout card) {
        View veil = card.findViewWithTag("swipeVeil");
        View badge = card.findViewWithTag("swipeBadge");
        if (veil != null) {
            veil.animate().alpha(0f).setDuration(260).start();
        }
        if (badge != null) {
            badge.animate().alpha(0f).setDuration(260).start();
        }
    }

    private void installSwipe(FrameLayout card) {
        final float[] down = new float[2];
        final long[] downAt = new long[1];
        final boolean[] dragging = {false};
        final VelocityTracker[] tracker = new VelocityTracker[1];
        card.setOnTouchListener((view, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (decisionInFlight) return true;
                    tracker[0] = VelocityTracker.obtain();
                    tracker[0].addMovement(event);
                    down[0] = event.getRawX();
                    down[1] = event.getRawY();
                    downAt[0] = event.getEventTime();
                    dragging[0] = true;
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    if (!dragging[0]) return true;
                    if (tracker[0] != null) tracker[0].addMovement(event);
                    float dx = event.getRawX() - down[0];
                    float dy = event.getRawY() - down[1];
                    if (dy < -dp(36) && Math.abs(dy) > Math.abs(dx)) {
                        // Vers le haut : favori.
                        card.setTranslationX(dx * 0.3f);
                        card.setTranslationY(dy);
                        card.setRotation(0f);
                        setCardFeedback(card, SwipeSession.Decision.FAVORITE,
                                SwipeVideoLogic.veilStrength(dy, dp(105)));
                    } else {
                        card.setTranslationX(dx);
                        card.setTranslationY(dy * 0.15f);
                        float rotation = dx / dp(28);
                        card.setRotation(Math.max(-12f, Math.min(12f, rotation)));
                        setCardFeedback(card,
                                dx < 0 ? SwipeSession.Decision.DELETE
                                        : SwipeSession.Decision.KEEP,
                                SwipeVideoLogic.veilStrength(dx, dp(100)));
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    dragging[0] = false;
                    float dx = event.getRawX() - down[0];
                    float dy = event.getRawY() - down[1];
                    float vx = 0, vy = 0;
                    if (tracker[0] != null) {
                        tracker[0].computeCurrentVelocity(1000);
                        vx = tracker[0].getXVelocity();
                        vy = tracker[0].getYVelocity();
                        tracker[0].recycle();
                        tracker[0] = null;
                    }
                    boolean up = event.getActionMasked() == MotionEvent.ACTION_UP;
                    if (up && SwipeVideoLogic.isTap(dx, dy,
                            event.getEventTime() - downAt[0], dp(14))) {
                        // Tap : pause/lecture de la vidéo de la carte,
                        // aucun effet sur une photo.
                        setCardFeedback(card, null, 0f);
                        toggleSwipeVideo();
                    } else if (up && (dy < -dp(105) || (dy < -dp(40) && vy < -1400))
                            && Math.abs(dy) > Math.abs(dx)) {
                        animateDecision(card, SwipeSession.Decision.FAVORITE);
                    } else if (up && (dx < -dp(100)
                            || (dx < -dp(36) && vx < -1400))) {
                        animateDecision(card, SwipeSession.Decision.DELETE);
                    } else if (up && (dx > dp(100)
                            || (dx > dp(36) && vx > 1400))) {
                        animateDecision(card, SwipeSession.Decision.KEEP);
                    } else {
                        // Retour élastique : le voile s'efface en
                        // fondu avec le retour de la carte.
                        fadeCardFeedback(card);
                        card.animate()
                                .translationX(0f).translationY(0f).rotation(0f)
                                .setDuration(260)
                                .setInterpolator(new OvershootInterpolator(1.6f))
                                .start();
                    }
                    return true;
                }
                default:
                    return true;
            }
        });
    }

    private void animateDecision(FrameLayout card, SwipeSession.Decision decision) {
        if (decisionInFlight) return;
        decisionInFlight = true;
        // Figer la vidéo pendant la sortie de la carte ; le lecteur
        // est libéré à la reconstruction de l'écran (applyDecision).
        if (swipePlayer != null) {
            try {
                if (swipePlayer.isPlaying()) swipePlayer.pause();
            } catch (Exception ignored) { }
        }
        handler.removeCallbacks(swipeProgressTick);
        abandonSwipeAudioFocus();
        if (decision == SwipeSession.Decision.DELETE) playDeleteSound();
        setCardFeedback(card, decision, 1f);
        float width = Math.max(card.getWidth(), dp(360));
        float targetX = decision == SwipeSession.Decision.DELETE ? -width * 1.2f
                : decision == SwipeSession.Decision.KEEP ? width * 1.2f : 0f;
        float targetY = decision == SwipeSession.Decision.FAVORITE
                ? -card.getHeight() * 0.9f : card.getTranslationY();
        float targetRotation = decision == SwipeSession.Decision.FAVORITE ? 0f
                : decision == SwipeSession.Decision.DELETE ? -14f : 14f;
        card.animate()
                .translationX(targetX).translationY(targetY)
                .rotation(targetRotation).alpha(0.9f)
                .setDuration(210)
                .withEndAction(() -> applyDecision(decision))
                .start();
    }

    private void playDeleteSound() {
        if (!store.deleteSound()) return;
        try {
            android.media.AudioManager audio = (android.media.AudioManager)
                    getSystemService(AUDIO_SERVICE);
            if (audio != null && audio.getRingerMode()
                    != android.media.AudioManager.RINGER_MODE_NORMAL) return;
            android.media.ToneGenerator tone = new android.media.ToneGenerator(
                    android.media.AudioManager.STREAM_NOTIFICATION, 35);
            tone.startTone(android.media.ToneGenerator.TONE_PROP_BEEP, 90);
            handler.postDelayed(tone::release, 250);
        } catch (Exception ignored) {
        }
    }

    private void applyDecision(SwipeSession.Decision decision) {
        decisionInFlight = false;
        if (session == null || session.isFinished()) return;
        MediaItem item = session.decide(decision);
        if (item == null) return;
        sessionPrevDone.put(item.uri, store.cleanDone().contains(item.uri));
        sessionPrevFavorite.put(item.uri, store.isFavorite(item.uri));
        if (decision == SwipeSession.Decision.KEEP
                || decision == SwipeSession.Decision.FAVORITE) {
            store.setCleanDone(Collections.singleton(item.uri), true);
        }
        if (decision == SwipeSession.Decision.FAVORITE && ephemeralSession) {
            EphemeralEngine.schedule(this, item,
                    ephemeral.defaultDelayMinutes());
            toast("Suppression programmée dans "
                    + EphemeralLogic.delayLabel(
                            ephemeral.defaultDelayMinutes()));
        } else if (decision == SwipeSession.Decision.FAVORITE) {
            store.setFavorites(Collections.singleton(item.uri), true);
            toast("Ajouté aux favoris");
        }
        if (session.isFinished()) {
            openReviewFromSession();
        } else {
            showScreen(SCR_SESSION, false);
        }
    }

    private void undoDecision() {
        if (decisionInFlight) return;
        if (session == null || !session.canUndo()) return;
        Object[] undone = session.undo();
        if (undone == null) return;
        MediaItem item = (MediaItem) undone[0];
        SwipeSession.Decision decision = (SwipeSession.Decision) undone[1];
        Boolean prevDone = sessionPrevDone.get(item.uri);
        if (prevDone != null && !prevDone
                && decision != SwipeSession.Decision.DELETE) {
            store.setCleanDone(Collections.singleton(item.uri), false);
        }
        Boolean prevFav = sessionPrevFavorite.get(item.uri);
        if (decision == SwipeSession.Decision.FAVORITE && ephemeralSession) {
            EphemeralEngine.cancel(this, item.uri);
        } else if (decision == SwipeSession.Decision.FAVORITE
                && prevFav != null && !prevFav) {
            store.setFavorites(Collections.singleton(item.uri), false);
        }
        showScreen(SCR_SESSION, false);
    }

    private void exitSession() {
        if (decisionInFlight) return;
        if (session != null && session.pendingDeleteCount() > 0) {
            openReviewFromSession();
        } else {
            session = null;
            boolean backEphemeral = ephemeralSession;
            ephemeralSession = false;
            if (backEphemeral) {
                ephemeralTab = 2;
                showScreen(SCR_EPHEMERAL, true);
            } else {
                showScreen(SCR_CLEAN, true);
            }
        }
    }

    private void openReviewFromSession() {
        reviewFromSession = true;
        reviewItems = session == null
                ? new ArrayList<>() : session.pendingDeletes();
        reviewKept.clear();
        showScreen(SCR_REVIEW, false);
    }

    // ---- Écran de vérification avant suppression -----------------------------------
    private View buildReviewScreen() {
        LinearLayout layout = column();
        layout.setBackgroundColor(theme.background);
        LinearLayout header = row();
        header.setPadding(dp(12), dp(12), dp(16), dp(6));
        FrameLayout back = circleButton(IconView.CHEVRON, theme.text, theme.card, 44,
                v -> {
                    if (reviewFromSession && session != null && !session.isFinished()) {
                        showScreen(SCR_SESSION, false);
                    } else if (reviewFromSession) {
                        session = null;
                        showScreen(SCR_CLEAN, true);
                    } else {
                        showScreen(SCR_GROUPS, false);
                    }
                });
        back.setRotation(180f);
        header.addView(back);
        LinearLayout titles = column();
        titles.setPadding(dp(14), 0, 0, 0);
        titles.setLayoutParams(weight(1f));
        int deleteCount = 0;
        for (MediaItem item : reviewItems) {
            if (!reviewKept.contains(item.uri)) deleteCount++;
        }
        titles.addView(text(deleteCount > 0
                ? "Supprimer ces " + deleteCount + " ?"
                : "Rien à supprimer", 21, theme.text, true));
        titles.addView(text("Touche une photo pour la garder", 13, theme.muted, false));
        header.addView(titles);
        layout.addView(header);

        if (reviewFromSession && session != null && session.isFinished()) {
            TextView summary = text("Session terminée : "
                    + session.countOf(SwipeSession.Decision.KEEP) + " gardé(s), "
                    + session.countOf(SwipeSession.Decision.FAVORITE) + " favori(s), "
                    + session.pendingDeleteCount() + " à supprimer.",
                    14, theme.muted, false);
            summary.setPadding(dp(20), dp(4), dp(20), dp(8));
            layout.addView(summary);
        }

        List<MediaItem> toDelete = new ArrayList<>();
        for (MediaItem item : reviewItems) {
            if (!reviewKept.contains(item.uri)) toDelete.add(item);
        }
        long bytes = CleanLogic.totalBytes(toDelete);

        if (reviewItems.isEmpty()) {
            TextView empty = text("Aucune suppression en attente. "
                    + "Tout ce que vous avez trié est gardé.",
                    15, theme.muted, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(32), dp(48), dp(32), dp(24));
            layout.addView(empty);
        } else {
            GridView grid = new GridView(this);
            reviewGrid = grid;
            scrollKeeper.register(grid, "review");
            grid.setNumColumns(3);
            grid.setHorizontalSpacing(dp(3));
            grid.setVerticalSpacing(dp(3));
            grid.setPadding(dp(3), dp(6), dp(3), dp(10));
            grid.setAdapter(new BaseAdapter() {
                @Override
                public int getCount() {
                    return reviewItems.size();
                }

                @Override
                public Object getItem(int position) {
                    return reviewItems.get(position);
                }

                @Override
                public long getItemId(int position) {
                    return position;
                }

                @Override
                public View getView(int position, View convertView, ViewGroup parent) {
                    FrameLayout cell = convertView instanceof FrameLayout
                            ? (FrameLayout) convertView : makeCell();
                    int width = parent.getWidth() > 0 ? parent.getWidth() : dp(360);
                    cell.setLayoutParams(new GridView.LayoutParams(
                            GridView.LayoutParams.MATCH_PARENT, width / 3));
                    MediaItem item = reviewItems.get(position);
                    ImageView image = (ImageView) cell.getChildAt(0);
                    TextView badge = (TextView) cell.getChildAt(1);
                    View overlay = cell.getChildAt(2);
                    View check = cell.getChildAt(3);
                    ThumbLoader.get(MainActivity.this).load(item.uri, image, 360);
                    if (item.isVideo) {
                        badge.setVisibility(View.VISIBLE);
                        badge.setText("▶ "
                                + MediaLogic.formatDuration(item.durationMs));
                    } else {
                        badge.setVisibility(View.GONE);
                    }
                    boolean kept = reviewKept.contains(item.uri);
                    overlay.setBackgroundColor(kept ? 0x6600A651 : Color.TRANSPARENT);
                    TextView mark = (TextView) check;
                    mark.setText(kept ? "✓" : "✕");
                    GradientDrawable markBg = new GradientDrawable();
                    markBg.setShape(GradientDrawable.OVAL);
                    markBg.setColor(kept ? GREEN : RED);
                    mark.setBackground(markBg);
                    check.setVisibility(View.VISIBLE);
                    cell.setOnClickListener(v -> {
                        if (reviewKept.contains(item.uri)) {
                            reviewKept.remove(item.uri);
                            if (reviewFromSession && session != null) {
                                session.remarkDelete(item.uri);
                            }
                        } else {
                            reviewKept.add(item.uri);
                            if (reviewFromSession && session != null) {
                                session.unmarkDelete(item.uri);
                            }
                        }
                        showScreen(SCR_REVIEW, false);
                    });
                    cell.setOnLongClickListener(null);
                    return cell;
                }
            });
            FrameLayout gridBox = new FrameLayout(this);
            gridBox.addView(grid, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT));
            gridBox.addView(fastHandle(grid,
                    listFastModel(grid, datedLabel(() -> reviewItems))),
                    new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
            layout.addView(gridBox, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        }

        LinearLayout footer = row();
        footer.setPadding(dp(16), dp(8), dp(16),
                dp(16) + bottomInset);
        if (!toDelete.isEmpty()) {
            Button keepAll = pillButton("Tout garder", theme.card, theme.text, v -> {
                Set<String> done = new HashSet<>();
                for (MediaItem item : reviewItems) done.add(item.uri);
                store.setCleanDone(done, true);
                if (reviewFromSession && session != null) session.keepAllPending();
                reviewItems = new ArrayList<>();
                reviewKept.clear();
                toast("Tout est gardé");
                if (reviewFromSession && session != null && !session.isFinished()) {
                    showScreen(SCR_SESSION, false);
                } else {
                    session = null;
                    showScreen(SCR_CLEAN, true);
                }
            });
            LinearLayout.LayoutParams keepParams = weight(1f);
            keepParams.setMargins(0, 0, dp(6), 0);
            footer.addView(keepAll, keepParams);
            Button confirm = pillButton(
                    "Supprimer · " + MediaLogic.formatSize(bytes),
                    RED, Color.WHITE, v -> confirmReviewDelete(toDelete));
            LinearLayout.LayoutParams confirmParams = weight(1f);
            confirmParams.setMargins(dp(6), 0, 0, 0);
            footer.addView(confirm, confirmParams);
        } else {
            Button doneButton = pillButton("Terminé", theme.accent, theme.onAccent,
                    v -> {
                        Set<String> done = new HashSet<>();
                        for (MediaItem item : reviewItems) done.add(item.uri);
                        store.setCleanDone(done, true);
                        reviewItems = new ArrayList<>();
                        reviewKept.clear();
                        session = null;
                        showScreen(SCR_CLEAN, true);
                    });
            footer.addView(doneButton, matchWrap());
        }
        layout.addView(footer);
        return layout;
    }

    private void confirmReviewDelete(List<MediaItem> toDelete) {
        if (Build.VERSION.SDK_INT >= 30) {
            if (!MediaOps.requestTrash(this, toDelete, true, REQ_CLEAN_TRASH)) {
                toast("Corbeille indisponible");
            }
        } else {
            new NiceDialog.Builder(this)
                    .setTitle("Supprimer " + toDelete.size() + " élément(s) ?")
                    .setMessage("Cette version d'Android n'a pas de corbeille "
                            + "MediaStore : suppression définitive, "
                            + MediaLogic.formatSize(CleanLogic.totalBytes(toDelete))
                            + " libérés.")
                    .setNegativeButton("Annuler", null)
                    .setPositiveButton("Supprimer", (dialog, which) -> {
                        int deleted = MediaOps.deleteDirect(this, toDelete);
                        Set<String> done = new HashSet<>();
                        for (MediaItem item : reviewItems) done.add(item.uri);
                        store.setCleanDone(done, true);
                        toast(deleted + " supprimé(s)");
                        reviewItems = new ArrayList<>();
                        reviewKept.clear();
                        session = null;
                        loadMedia();
                        showScreen(SCR_CLEAN, false);
                    })
                    .show();
        }
    }

    // ---- Doublons et similaires -----------------------------------------------------
    private void openGroups(boolean duplicates) {
        if (!duplicates && !CleanLogic.scopeAllowsImages(store.cleanScope())) {
            scopeUnavailable("Similaires");
            return;
        }
        groupsAreDuplicates = duplicates;
        groupsBurst = false;
        groupsTitle = duplicates ? "Doublons" : "Similaires";
        groups = new ArrayList<>();
        reviewFromSession = false;
        scanning = true;
        scanCancelled = false;
        scanPercent = 0;
        List<MediaItem> scopedThumb = scopedCleanMedia();
        scanThumbUri = scopedThumb.isEmpty() ? null : scopedThumb.get(0).uri;
        scanGeneration++;
        showScreen(SCR_GROUPS, false);
        if (duplicates) scanDuplicates();
        else scanSimilar();
    }

    private void openBurst() {
        if (!CleanLogic.scopeAllowsImages(store.cleanScope())) {
            scopeUnavailable("Rafales");
            return;
        }
        groupsAreDuplicates = false;
        groupsBurst = true;
        groupsTitle = "Rafales";
        groups = new ArrayList<>();
        reviewFromSession = false;
        scanning = true;
        scanCancelled = false;
        scanPercent = 0;
        List<MediaItem> scopedThumb = scopedCleanMedia();
        scanThumbUri = scopedThumb.isEmpty() ? null : scopedThumb.get(0).uri;
        scanGeneration++;
        showScreen(SCR_GROUPS, false);
        scanBurst();
    }

    private void openBlur() {
        if (!CleanLogic.scopeAllowsBlur(store.cleanScope())) {
            scopeUnavailable("Photos floues");
            return;
        }
        groupsAreDuplicates = false;
        groupsBurst = false;
        groupsTitle = "Photos floues";
        groups = new ArrayList<>();
        reviewFromSession = false;
        scanning = true;
        scanCancelled = false;
        scanPercent = 0;
        List<MediaItem> scopedThumb = scopedCleanMedia();
        scanThumbUri = scopedThumb.isEmpty() ? null : scopedThumb.get(0).uri;
        scanGeneration++;
        showScreen(SCR_GROUPS, false);
        scanSmart(true);
    }

    /** Écran de scan plein écran, comme la vidéo. */
    private View buildScanScreen() {
        LinearLayout layout = column();
        layout.setBackgroundColor(theme.background);
        layout.setGravity(Gravity.CENTER_HORIZONTAL);
        layout.setPadding(dp(32), dp(48), dp(32), dp(32) + bottomInset);
        FrameLayout ringBox = new FrameLayout(this);
        ImageView thumb = new ImageView(this);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.setBackgroundColor(theme.card);
        clipRounded(thumb, 110);
        FrameLayout.LayoutParams thumbParams =
                new FrameLayout.LayoutParams(dp(190), dp(190));
        thumbParams.gravity = Gravity.CENTER;
        ringBox.addView(thumb, thumbParams);
        if (scanThumbUri != null) {
            ThumbLoader.get(this).load(scanThumbUri, thumb, 420);
        }
        RingView ring = new RingView(scanPercent);
        ringBox.addView(ring, new FrameLayout.LayoutParams(dp(220), dp(220)));
        layout.addView(ringBox, new LinearLayout.LayoutParams(dp(220), dp(220)));
        TextView percent = text(scanPercent + " %", 30, theme.text, true);
        percent.setGravity(Gravity.CENTER);
        percent.setPadding(0, dp(26), 0, dp(8));
        layout.addView(percent);
        TextView title = text(groupsAreDuplicates
                ? "Recherche de doublons"
                : "Photos floues".equals(groupsTitle)
                        ? "Recherche de photos floues"
                        : groupsBurst ? "Recherche de rafales"
                        : "Recherche de photos similaires",
                19, theme.text, true);
        title.setGravity(Gravity.CENTER);
        layout.addView(title);
        TextView subtitle = text(CleanLogic.formatCount(scopedCleanMedia().size())
                + " éléments · " + CleanLogic.scopeLabel(store.cleanScope())
                + ". Tout reste sur ce téléphone.",
                14, theme.muted, false);
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setPadding(dp(12), dp(10), dp(12), dp(30));
        layout.addView(subtitle);
        Button cancel = pillButton("Annuler", theme.card, theme.text, v -> {
            scanCancelled = true;
            scanning = false;
            scanGeneration++;
            showScreen(SCR_CLEAN, true);
        });
        layout.addView(cancel, matchWrap());
        return layout;
    }

    /** Anneau de progression violet autour de la photo scannée. */
    private class RingView extends View {
        private final int percent;

        RingView(int percent) {
            super(MainActivity.this);
            this.percent = percent;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float stroke = dp(10);
            RectF rect = new RectF(stroke, stroke,
                    getWidth() - stroke, getHeight() - stroke);
            Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
            track.setStyle(Paint.Style.STROKE);
            track.setStrokeWidth(stroke);
            track.setColor(theme.dark ? 0xFF2A2145 : 0xFFE7E2FF);
            canvas.drawArc(rect, 0, 360, false, track);
            Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
            arc.setStyle(Paint.Style.STROKE);
            arc.setStrokeWidth(stroke);
            arc.setStrokeCap(Paint.Cap.ROUND);
            arc.setColor(theme.accent);
            canvas.drawArc(rect, -90, 360f * percent / 100f, false, arc);
            double a = Math.toRadians(-90 + 360f * percent / 100f);
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float radius = (getWidth() - stroke * 2) / 2f;
            Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
            dot.setColor(Color.WHITE);
            canvas.drawCircle(cx + (float) Math.cos(a) * radius,
                    cy + (float) Math.sin(a) * radius, dp(5), dot);
        }
    }

    private void updateScanUi(int generation, int percent, String thumbUri) {
        runOnUiThread(() -> {
            if (generation != scanGeneration || !scanning || screen != SCR_GROUPS) return;
            if (percent == scanPercent && thumbUri != null
                    && thumbUri.equals(scanThumbUri)) return;
            scanPercent = percent;
            if (thumbUri != null) scanThumbUri = thumbUri;
            showScreen(SCR_GROUPS, false);
        });
    }

    /** Similaires visuels : empreintes perceptuelles, cache incrémental. */
    private void scanSimilar() { scanSmart(false); }

    private void scanBurst() {
        final int generation = scanGeneration;
        final List<MediaItem> snapshot = scopedCleanMedia();
        new Thread(() -> {
            List<List<MediaItem>> result = CleanLogic.similarGroups(snapshot);
            if (scanCancelled || generation != scanGeneration) return;
            runOnUiThread(() -> {
                if (generation != scanGeneration || scanCancelled) return;
                scanning = false;
                groups = result;
                toast(groups.isEmpty() ? "Aucune rafale trouvée"
                        : groups.size() + " groupe(s) de rafales");
                if (screen == SCR_GROUPS) showScreen(SCR_GROUPS, false);
            });
        }).start();
    }

    private void scanSmart(boolean blur) {
        final int generation = scanGeneration;
        final List<MediaItem> snapshot = new ArrayList<>();
        for (MediaItem item : scopedCleanMedia()) {
            if (item.isVideo) continue;
            if (blur && CleanLogic.isScreenshot(item,
                    cleanScreenW(), cleanScreenH())) continue;
            snapshot.add(item);
        }
        final Set<String> favorites = store.favorites();
        new Thread(() -> {
            List<SmartCleanLogic.Candidate> candidates = new ArrayList<>();
            int done = 0;
            for (MediaItem item : snapshot) {
                if (scanCancelled || generation != scanGeneration) break;
                boolean fav = favorites.contains(item.uri);
                SmartCleanLogic.Candidate c = smartIndex.cached(item, fav);
                if (c == null && !smartIndex.isKnown(item)) {
                    c = smartIndex.analyze(this, item, fav);
                    if (c != null) smartIndex.put(c);
                    else smartIndex.putFailure(item);
                }
                if (c != null) candidates.add(c);
                done++;
                if (done % 25 == 0 || done == snapshot.size()) {
                    smartIndex.save();
                    updateScanUi(generation, snapshot.isEmpty() ? 100
                            : Math.round(100f * done / snapshot.size()), item.uri);
                }
            }
            smartIndex.save();
            if (scanCancelled || generation != scanGeneration) return;
            if (blur) {
                List<SmartCleanLogic.Candidate> blurry =
                        SmartCleanLogic.blurCandidates(candidates, true);
                List<MediaItem> items = SmartCleanIndex.mapUris(snapshot, blurry);
                runOnUiThread(() -> {
                    if (generation != scanGeneration || scanCancelled) return;
                    scanning = false;
                    if (items.isEmpty()) {
                        toast("Aucune photo floue détectée");
                        showScreen(SCR_CLEAN, true);
                    } else {
                        toast(items.size() + " photo(s) peut-être floue(s), "
                                + MediaLogic.formatSize(CleanLogic.totalBytes(items))
                                + " — à vérifier une à une");
                        startSession("Photos floues", items);
                    }
                });
            } else {
                List<SmartCleanLogic.SimilarGroup> found =
                        SmartCleanLogic.groupSimilar(candidates);
                Map<String, MediaItem> byUri = new HashMap<>();
                for (MediaItem m : snapshot) byUri.put(m.uri, m);
                List<List<MediaItem>> result = new ArrayList<>();
                for (SmartCleanLogic.SimilarGroup g : found) {
                    List<MediaItem> group = new ArrayList<>();
                    for (SmartCleanLogic.Candidate c : g.members) {
                        MediaItem m = byUri.get(c.uri);
                        if (m != null) group.add(m);
                    }
                    if (group.size() > 1) result.add(group);
                }
                runOnUiThread(() -> {
                    if (generation != scanGeneration || scanCancelled) return;
                    scanning = false;
                    groups = result;
                    toast(groups.isEmpty()
                            ? "Aucune photo visuellement similaire trouvée"
                            : groups.size() + " groupe(s) de similaires visuels");
                    if (screen == SCR_GROUPS) showScreen(SCR_GROUPS, false);
                });
            }
        }).start();
    }


    private boolean inReview(String uri) {
        for (MediaItem existing : reviewItems) {
            if (existing.uri.equals(uri)) return true;
        }
        return false;
    }

    private java.util.Set<String> reviewUriSet() {
        java.util.Set<String> uris = new java.util.LinkedHashSet<>();
        for (MediaItem existing : reviewItems) uris.add(existing.uri);
        return uris;
    }

    /** Applique l'ensemble d'URI à la vérification, ordre conservé. */
    private void applyReviewUris(java.util.Set<String> uris,
                                 List<MediaItem> candidates) {
        List<MediaItem> next = new ArrayList<>();
        for (MediaItem existing : reviewItems) {
            if (uris.contains(existing.uri)) next.add(existing);
        }
        for (MediaItem candidate : candidates) {
            if (uris.contains(candidate.uri) && !next.contains(candidate)) {
                boolean present = false;
                for (MediaItem kept : next) {
                    if (kept.uri.equals(candidate.uri)) present = true;
                }
                if (!present) next.add(candidate);
            }
        }
        reviewItems = next;
    }

    private View buildGroupsScreen() {
        if (scanning) return buildScanScreen();
        LinearLayout layout = column();
        LinearLayout header = row();
        header.setPadding(dp(12), dp(12), dp(16), dp(6));
        FrameLayout back = circleButton(IconView.CHEVRON, theme.text, theme.card, 44,
                v -> showScreen(SCR_CLEAN, true));
        back.setRotation(180f);
        header.addView(back);
        LinearLayout titles = column();
        titles.setPadding(dp(14), 0, 0, 0);
        titles.setLayoutParams(weight(1f));
        titles.addView(text(groupsTitle, 24, theme.text, true));
        titles.addView(text(groupsAreDuplicates
                        ? "Même taille et même empreinte SHA-256 complète"
                        : groupsBurst
                                ? "Mêmes dimensions, prises à moins d'une minute"
                                : "Images qui se ressemblent, meilleure copie gardée",
                12, theme.muted, false));
        header.addView(titles);
        layout.addView(header);

        ScrollView scroll = new ScrollView(this);
        scrollKeeper.register(scroll, "groups");
        LinearLayout body = column();
        body.setPadding(dp(16), dp(8), dp(16), dp(16));
        scroll.addView(body);
        layout.addView(withFastHandle(scroll,
                        fastHandle(scroll, scrollFastModel(scroll))),
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        if (groups.isEmpty()) {
            TextView empty = text(groupsAreDuplicates
                            ? "Aucun doublon trouvé, ou analyse pas encore lancée."
                            : groupsBurst ? "Aucune rafale trouvée."
                                    : "Aucune photo visuellement similaire trouvée.",
                    15, theme.muted, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(24), dp(40), dp(24), dp(20));
            body.addView(empty);
            if (groupsAreDuplicates) {
                Button scan = pillButton("Analyser les doublons",
                        theme.accent, theme.onAccent, v -> openGroups(true));
                body.addView(scan, matchWrap());
            }
        } else {
            long reclaimable = 0;
            int extras = 0;
            for (List<MediaItem> group : groups) {
                extras += group.size() - 1;
                for (int i = 1; i < group.size(); i++) reclaimable += group.get(i).sizeBytes;
            }
            TextView summary = text(groups.size() + " groupe(s) · "
                    + extras + " copie(s) en trop · "
                    + MediaLogic.formatSize(reclaimable) + " récupérables",
                    14, theme.muted, false);
            summary.setPadding(dp(2), 0, dp(2), dp(12));
            body.addView(summary);

            for (List<MediaItem> group : groups) {
                LinearLayout card = column();
                card.setBackground(rounded(theme.card, 20));
                card.setPadding(dp(14), dp(12), dp(14), dp(12));
                LinearLayout.LayoutParams cardParams = matchWrap();
                cardParams.setMargins(0, 0, 0, dp(10));
                card.setLayoutParams(cardParams);
                long groupReclaimable = 0;
                for (int i = 1; i < group.size(); i++) {
                    groupReclaimable += group.get(i).sizeBytes;
                }
                card.addView(text(groupsAreDuplicates
                                ? group.size() + " copies · "
                                        + MediaLogic.formatSize(group.get(0).sizeBytes)
                                        + " chacune"
                                : group.size() + " photos semblables · "
                                        + MediaLogic.formatSize(groupReclaimable)
                                        + " récupérables",
                        14, theme.text, true));
                HorizontalScrollView thumbsScroll = new HorizontalScrollView(this);
                thumbsScroll.setHorizontalScrollBarEnabled(false);
                scrollKeeper.register(thumbsScroll,
                        "groups-thumbs-" + group.get(0).uri);
                LinearLayout thumbs = row();
                thumbs.setPadding(0, dp(10), 0, dp(4));
                for (int i = 0; i < group.size(); i++) {
                    MediaItem item = group.get(i);
                    FrameLayout thumbBox = new FrameLayout(this);
                    ImageView thumb = new ImageView(this);
                    thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    thumb.setBackgroundColor(theme.surface);
                    clipRounded(thumb, 12);
                    thumbBox.addView(thumb, new FrameLayout.LayoutParams(
                            dp(84), dp(84)));
                    ThumbLoader.get(this).load(item.uri, thumb, 240);
                    if (item.isVideo) {
                        TextView durationBadge = text("▶ "
                                + MediaLogic.formatDuration(item.durationMs),
                                10, Color.WHITE, true);
                        durationBadge.setBackground(rounded(0x88000000, 8));
                        durationBadge.setPadding(dp(5), dp(1), dp(5), dp(1));
                        FrameLayout.LayoutParams durationParams =
                                new FrameLayout.LayoutParams(
                                        FrameLayout.LayoutParams.WRAP_CONTENT,
                                        FrameLayout.LayoutParams.WRAP_CONTENT);
                        durationParams.gravity = Gravity.BOTTOM | Gravity.END;
                        durationParams.setMargins(0, 0, dp(4), dp(4));
                        thumbBox.addView(durationBadge, durationParams);
                    }
                    if (i == 0) {
                        TextView keepBadge = text("Gardé", 11, Color.WHITE, true);
                        keepBadge.setBackground(rounded(GREEN, 10));
                        keepBadge.setPadding(dp(8), dp(3), dp(8), dp(3));
                        FrameLayout.LayoutParams badgeParams =
                                new FrameLayout.LayoutParams(
                                        FrameLayout.LayoutParams.WRAP_CONTENT,
                                        FrameLayout.LayoutParams.WRAP_CONTENT);
                        badgeParams.gravity = Gravity.BOTTOM | Gravity.START;
                        badgeParams.setMargins(dp(6), 0, 0, dp(6));
                        thumbBox.addView(keepBadge, badgeParams);
                    }
                    boolean extraSelected = i > 0 && inReview(item.uri);
                    boolean extraFavorite = i > 0 && store.isFavorite(item.uri);
                    if (extraSelected) {
                        View veil = new View(this);
                        GradientDrawable veilBg = rounded(0x59FF4040, 12);
                        veilBg.setStroke(dp(3), RED);
                        veil.setBackground(veilBg);
                        thumbBox.addView(veil, new FrameLayout.LayoutParams(
                                dp(84), dp(84)));
                        TextView deleteBadge = text("À supprimer", 11,
                                Color.WHITE, true);
                        deleteBadge.setBackground(rounded(RED, 10));
                        deleteBadge.setPadding(dp(8), dp(3), dp(8), dp(3));
                        FrameLayout.LayoutParams deleteParams =
                                new FrameLayout.LayoutParams(
                                        FrameLayout.LayoutParams.WRAP_CONTENT,
                                        FrameLayout.LayoutParams.WRAP_CONTENT);
                        deleteParams.gravity = Gravity.BOTTOM | Gravity.START;
                        deleteParams.setMargins(dp(6), 0, 0, dp(6));
                        thumbBox.addView(deleteBadge, deleteParams);
                        TextView cross = text("✕", 13, Color.WHITE, true);
                        cross.setGravity(Gravity.CENTER);
                        GradientDrawable crossBg = new GradientDrawable();
                        crossBg.setShape(GradientDrawable.OVAL);
                        crossBg.setColor(RED);
                        crossBg.setStroke(dp(2), Color.WHITE);
                        cross.setBackground(crossBg);
                        FrameLayout.LayoutParams crossParams =
                                new FrameLayout.LayoutParams(dp(24), dp(24));
                        crossParams.gravity = Gravity.TOP | Gravity.END;
                        crossParams.setMargins(0, dp(5), dp(5), 0);
                        thumbBox.addView(cross, crossParams);
                    } else if (extraFavorite) {
                        TextView favBadge = text("Favori gardé", 11,
                                Color.WHITE, true);
                        favBadge.setBackground(rounded(GREEN, 10));
                        favBadge.setPadding(dp(8), dp(3), dp(8), dp(3));
                        FrameLayout.LayoutParams favParams =
                                new FrameLayout.LayoutParams(
                                        FrameLayout.LayoutParams.WRAP_CONTENT,
                                        FrameLayout.LayoutParams.WRAP_CONTENT);
                        favParams.gravity = Gravity.BOTTOM | Gravity.START;
                        favParams.setMargins(dp(6), 0, 0, dp(6));
                        thumbBox.addView(favBadge, favParams);
                    }
                    LinearLayout.LayoutParams thumbParams =
                            new LinearLayout.LayoutParams(dp(84), dp(84));
                    thumbParams.setMargins(0, 0, dp(8), 0);
                    thumbBox.setLayoutParams(thumbParams);
                    final int indexInGroup = i;
                    thumbBox.setOnClickListener(v -> {
                        if (indexInGroup > 0 && !store.isFavorite(item.uri)) {
                            // Bascule silencieuse : l'état se voit sur la
                            // copie, le bouton du groupe et le compteur bas.
                            java.util.Set<String> uris = reviewUriSet();
                            CleanLogic.toggleOne(uris, item.uri);
                            applyReviewUris(uris, group);
                            showScreen(SCR_GROUPS, false);
                            return;
                        }
                        if (openingViewer) return;
                        MediaHolder.items = new ArrayList<>(group);
                        MediaHolder.index = Math.max(0, PerfLogic.clampIndex(
                                indexInGroup, MediaHolder.items.size()));
                        MediaHolder.trashed = false;
                        openViewer(v);
                    });
                    thumbBox.setOnLongClickListener(v -> {
                        if (openingViewer) return true;
                        MediaHolder.items = new ArrayList<>(group);
                        MediaHolder.index = Math.max(0, PerfLogic.clampIndex(
                                indexInGroup, MediaHolder.items.size()));
                        MediaHolder.trashed = false;
                        openViewer(v);
                        return true;
                    });
                    thumbs.addView(thumbBox);
                }
                thumbsScroll.addView(thumbs);
                card.addView(thumbsScroll);
                TextView hint = text(
                        "Touchez une copie pour la sélectionner ou la retirer"
                                + " · appui long pour l'ouvrir",
                        12, theme.muted, false);
                hint.setPadding(dp(2), dp(6), dp(2), 0);
                card.addView(hint);
                List<MediaItem> eligible = new ArrayList<>();
                List<String> eligibleUris = new ArrayList<>();
                int selectedCount = 0;
                for (int i = 1; i < group.size(); i++) {
                    MediaItem extra = group.get(i);
                    if (store.isFavorite(extra.uri)) continue;
                    eligible.add(extra);
                    eligibleUris.add(extra.uri);
                    if (inReview(extra.uri)) selectedCount++;
                }
                int groupState = CleanLogic.groupSelectionState(
                        selectedCount, eligible.size());
                String buttonLabel;
                int buttonBg;
                int buttonFg;
                if (eligible.isEmpty()) {
                    buttonLabel = "Copies favorites gardées";
                    buttonBg = theme.surface;
                    buttonFg = theme.muted;
                } else if (groupState == CleanLogic.GROUP_ALL) {
                    buttonLabel = "✓ Sélectionné pour suppression"
                            + " — toucher pour annuler";
                    buttonBg = RED;
                    buttonFg = Color.WHITE;
                } else if (groupState == CleanLogic.GROUP_PARTIAL) {
                    buttonLabel = "✓ " + selectedCount + "/" + eligible.size()
                            + " sélectionnée(s) — toucher pour tout sélectionner";
                    buttonBg = 0x33FF4040;
                    buttonFg = RED;
                } else {
                    buttonLabel = "Supprimer les " + eligible.size()
                            + " copie(s) en trop";
                    buttonBg = theme.surface;
                    buttonFg = RED;
                }
                Button addExtras = pillButton(buttonLabel, buttonBg, buttonFg,
                        v -> {
                            if (eligible.isEmpty()) return;
                            java.util.Set<String> uris = reviewUriSet();
                            CleanLogic.toggleGroup(uris, eligibleUris);
                            applyReviewUris(uris, eligible);
                            showScreen(SCR_GROUPS, false);
                        });
                if (eligible.isEmpty()) {
                    addExtras.setEnabled(false);
                    addExtras.setAlpha(0.6f);
                }
                LinearLayout.LayoutParams addParams = matchWrap();
                addParams.setMargins(0, dp(8), 0, 0);
                card.addView(addExtras, addParams);
                body.addView(card);
            }
        }

        if (!reviewItems.isEmpty()) {
            LinearLayout footer = column();
            footer.setPadding(dp(16), dp(8), dp(16), dp(16) + bottomInset);
            Button verify = pillButton(
                    "Vérifier les suppressions (" + reviewItems.size() + " · "
                            + MediaLogic.formatSize(
                            CleanLogic.totalBytes(reviewItems)) + ")",
                    RED, Color.WHITE, v -> {
                        reviewKept.clear();
                        showScreen(SCR_REVIEW, false);
                    });
            footer.addView(verify, matchWrap());
            layout.addView(footer);
        }
        return layout;
    }

    /**
     * Analyse des doublons : candidats par taille exacte, empreinte
     * échantillonnée (début/milieu/fin) en arrière-plan, progression,
     * annulable, résultats mis en cache sur l'appareil.
     */
    private void scanDuplicates() {
        final int generation = scanGeneration;
        List<List<MediaItem>> candidateGroups =
                CleanLogic.duplicateCandidates(scopedCleanMedia());
        List<MediaItem> candidates = new ArrayList<>();
        for (List<MediaItem> group : candidateGroups) candidates.addAll(group);
        if (candidates.isEmpty()) {
            scanning = false;
            groups = new ArrayList<>();
            toast("Aucun doublon : aucune taille en double");
            showScreen(SCR_GROUPS, false);
            return;
        }
        new Thread(() -> {
            Map<String, String> cache = loadHashCache();
            Map<String, String> hashes = new HashMap<>();
            int doneCount = 0;
            for (MediaItem item : candidates) {
                if (scanCancelled || generation != scanGeneration) break;
                String key = "full|" + item.uri + "|" + item.sizeBytes
                        + "|" + item.dateMillis;
                String hash = cache.get(key);
                if (hash == null) {
                    hash = fullHash(item);
                    if (hash != null) cache.put(key, hash);
                }
                if (hash != null) hashes.put(item.uri, hash);
                doneCount++;
                if (doneCount % 4 == 0 || doneCount == candidates.size()) {
                    int total = Math.max(1, allMedia.size());
                    int base = total - candidates.size();
                    updateScanUi(generation, Math.min(100, Math.round(
                            100f * (base + doneCount) / total)), item.uri);
                }
            }
            saveHashCache(cache);
            runOnUiThread(() -> {
                if (generation != scanGeneration || scanCancelled) return;
                if (isFinishing() || isDestroyed()) return;
                scanning = false;
                groups = CleanLogic.groupByHash(candidates,
                        item -> hashes.get(item.uri));
                toast(groups.isEmpty()
                        ? "Aucun doublon exact trouvé"
                        : groups.size() + " groupe(s) de doublons");
                if (screen == SCR_GROUPS) showScreen(SCR_GROUPS, false);
            });
        }).start();
    }

    /** Empreinte SHA-256 complète du fichier : doublons exacts seulement. */
    private String fullHash(MediaItem item) {
        try (InputStream stream = getContentResolver()
                .openInputStream(Uri.parse(item.uri))) {
            if (stream == null) return null;
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[128 * 1024];
            int read;
            long total = 0;
            while ((read = stream.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
                total += read;
                if (scanCancelled) return null;
            }
            if (item.sizeBytes > 0 && total != item.sizeBytes) return null;
            StringBuilder hex = new StringBuilder();
            for (byte b : digest.digest()) {
                hex.append(String.format(Locale.FRENCH, "%02x", b));
            }
            return hex.toString();
        } catch (Exception e) {
            return null;
        }
    }

    private File hashCacheFile() {
        return new File(getCacheDir(), "doublons-cache.tsv");
    }

    private Map<String, String> loadHashCache() {
        Map<String, String> cache = new HashMap<>();
        File file = hashCacheFile();
        if (!file.exists()) return cache;
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            String line;
            while ((line = reader.readLine()) != null) {
                int tab = line.lastIndexOf('\t');
                if (tab > 0) cache.put(line.substring(0, tab), line.substring(tab + 1));
            }
        } catch (Exception ignored) {
            // Cache illisible : on repart de zéro.
        }
        return cache;
    }

    private void saveHashCache(Map<String, String> cache) {
        File tmp = new File(getCacheDir(), "doublons-cache.tsv.tmp");
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(tmp))) {
            for (Map.Entry<String, String> entry : cache.entrySet()) {
                writer.write(entry.getKey());
                writer.write('\t');
                writer.write(entry.getValue());
                writer.newLine();
            }
            writer.flush();
        } catch (Exception ignored) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return;
        }
        if (!tmp.renameTo(hashCacheFile())) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        }
    }


    // ---- IA locale ---------------------------------------------------------------
    private void toggleAi(boolean enabled) {
        store.setAiEnabled(enabled);
        if (enabled) {
            aiCancelled = false;
            toast("IA activée : analyse sur ce téléphone uniquement");
            maybeStartAi();
        } else {
            aiCancelled = true;
            toast("IA désactivée : aucune analyse, aucune batterie");
        }
        if (screen == SCR_SEARCH) showScreen(SCR_SEARCH, false);
        else if (screen == SCR_SETTINGS) showScreen(SCR_SETTINGS, false);
    }

    /** Indexation incrémentale en arrière-plan, annulable, reprise par cache. */
    private void maybeStartAi() {
        if (!store.aiEnabled() || aiRunning || allMedia.isEmpty()) return;
        boolean pending = false;
        for (MediaItem item : allMedia) {
            if (!aiIndex.isIndexed(item)) { pending = true; break; }
        }
        if (!pending) return;
        aiRunning = true;
        aiCancelled = false;
        final List<MediaItem> snapshot = new ArrayList<>(allMedia);
        final boolean snapshotComplete = fullLoaded;
        aiTotal = snapshot.size();
        new Thread(() -> {
            int done = 0;
            long lastUi = 0;
            for (MediaItem item : snapshot) {
                if (aiCancelled || !store.aiEnabled()) break;
                if (!aiIndex.isIndexed(item)) {
                    aiIndex.put(item, aiIndex.analyze(this, item));
                }
                done++;
                aiDone = done;
                if (done % 250 == 0) aiIndex.save();
                long now = System.currentTimeMillis();
                if (now - lastUi > 1800) {
                    lastUi = now;
                    runOnUiThread(() -> {
                        if (screen == SCR_SEARCH && searchQuery.trim().isEmpty()
                                && !isFinishing() && !isDestroyed()) {
                            showScreen(SCR_SEARCH, false);
                        }
                    });
                }
            }
            // Snapshot : allMedia est mutée par le fil UI (pagination),
            // l'itérer ici pouvait lever ConcurrentModificationException.
            Set<String> alive = new HashSet<>();
            for (MediaItem item : snapshot) alive.add(item.uri);
            if (snapshotComplete && !aiCancelled) aiIndex.purge(alive);
            aiIndex.save();
            aiRunning = false;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (screen == SCR_SEARCH && searchQuery.trim().isEmpty()) {
                    showScreen(SCR_SEARCH, false);
                } else {
                    refresh();
                }
                // Bibliothèque complète arrivée pendant l'analyse : reprendre.
                if (!aiCancelled && store.aiEnabled()) maybeStartAi();
            });
        }).start();
    }

    // ---- Coffre privé --------------------------------------------------------------
    private EditText pinInput(String hint) {
        EditText input = new EditText(this);
        input.setHint(hint);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_NUMBER
                | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        return input;
    }

    private void definePin(Runnable after) {
        if (store.hasPin()) {
            EditText current = pinInput("Code PIN actuel");
            new NiceDialog.Builder(this)
                    .setTitle("Changer le code PIN")
                    .setView(current)
                    .setNegativeButton("Annuler", null)
                    .setPositiveButton("Continuer", (d, w) -> {
                        if (store.pinLockRemainingMs() > 0) {
                            toast("Trop d'essais : réessayez dans "
                                    + Math.max(1, store.pinLockRemainingMs() / 1000)
                                    + " s");
                        } else if (store.checkPin(current.getText().toString())) {
                            store.recordPinSuccess();
                            newPinDialog(after);
                        } else {
                            store.recordPinFailure();
                            toast("Code PIN actuel incorrect");
                        }
                    })
                    .show();
        } else {
            newPinDialog(after);
        }
    }

    private void newPinDialog(Runnable after) {
        EditText input = pinInput("Nouveau code PIN (4 à 8 chiffres)");
        new NiceDialog.Builder(this)
                .setTitle("Définir un code PIN")
                .setMessage("Il protège le coffre et, si vous l'activez, "
                        + "toute l'application. Stocké en empreinte salée, "
                        + "jamais en clair.")
                .setView(input)
                .setNegativeButton("Annuler", null)
                .setPositiveButton("Continuer", (d, w) -> {
                    String pin = input.getText().toString().trim();
                    if (!pin.matches("\\d{4,8}")) {
                        toast("Code PIN : 4 à 8 chiffres");
                        return;
                    }
                    EditText confirm = pinInput("Confirmer le code PIN");
                    new NiceDialog.Builder(this)
                            .setTitle("Confirmer le code PIN")
                            .setView(confirm)
                            .setNegativeButton("Annuler", null)
                            .setPositiveButton("Enregistrer", (d2, w2) -> {
                                if (!pin.equals(confirm.getText().toString().trim())) {
                                    toast("Les deux codes ne correspondent pas");
                                    return;
                                }
                                store.setPin(pin);
                                toast("Code PIN enregistré");
                                if (after != null) after.run();
                            })
                            .show();
                })
                .show();
    }

    private void askPin(String title, Runnable onSuccess, Runnable onCancel) {
        EditText input = pinInput("Code PIN");
        new NiceDialog.Builder(this)
                .setTitle(title)
                .setView(input)
                .setCancelable(false)
                .setNegativeButton("Annuler", (d, w) -> {
                    if (onCancel != null) onCancel.run();
                })
                .setPositiveButton("Déverrouiller", (d, w) -> {
                    long wait = store.pinLockRemainingMs();
                    if (wait > 0) {
                        toast("Trop d'essais : réessayez dans "
                                + Math.max(1, wait / 1000) + " s");
                        askPin(title, onSuccess, onCancel);
                    } else if (store.checkPin(input.getText().toString())) {
                        store.recordPinSuccess();
                        onSuccess.run();
                    } else {
                        store.recordPinFailure();
                        toast("Code PIN incorrect");
                        askPin(title, onSuccess, onCancel);
                    }
                })
                .show();
    }

    private boolean biometricAvailable() {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                BiometricManager manager = getSystemService(BiometricManager.class);
                return manager != null && manager.canAuthenticate(
                        BiometricManager.Authenticators.BIOMETRIC_WEAK)
                        == BiometricManager.BIOMETRIC_SUCCESS;
            } catch (Exception e) {
                return false;
            }
        }
        return Build.VERSION.SDK_INT >= 28;
    }

    private void authenticateBiometric(String title, Runnable onSuccess,
                                       Runnable onFallback) {
        if (Build.VERSION.SDK_INT < 28 || !biometricAvailable()) {
            onFallback.run();
            return;
        }
        final boolean[] settled = {false};
        try {
            BiometricPrompt prompt = new BiometricPrompt.Builder(this)
                    .setTitle(title)
                    .setSubtitle("Empreinte digitale")
                    .setNegativeButton("Code PIN", getMainExecutor(),
                            (dialog, which) -> {
                                if (!settled[0]) {
                                    settled[0] = true;
                                    onFallback.run();
                                }
                            })
                    .build();
            prompt.authenticate(new CancellationSignal(), getMainExecutor(),
                    new BiometricPrompt.AuthenticationCallback() {
                        @Override
                        public void onAuthenticationSucceeded(
                                BiometricPrompt.AuthenticationResult result) {
                            if (!settled[0]) {
                                settled[0] = true;
                                onSuccess.run();
                            }
                        }

                        @Override
                        public void onAuthenticationError(int errorCode,
                                                          CharSequence errString) {
                            if (!settled[0]) {
                                settled[0] = true;
                                onFallback.run();
                            }
                        }
                    });
        } catch (Exception e) {
            if (!settled[0]) onFallback.run();
        }
    }

    private void openVault() {
        if (vaultUnlocked) {
            showScreen(SCR_VAULT, false);
            return;
        }
        Runnable unlock = () -> {
            vaultUnlocked = true;
            showScreen(SCR_VAULT, false);
            maybeMigrateVault();
        };
        if (!store.hasPin()) {
            new NiceDialog.Builder(this)
                    .setTitle(store.vaultName())
                    .setMessage("Première ouverture : définissez un code PIN. "
                            + "Les médias du coffre vivent dans l'espace privé "
                            + "de l'application, invisibles de la galerie.")
                    .setNegativeButton("Annuler", null)
                    .setPositiveButton("Définir le code PIN",
                            (d, w) -> definePin(unlock))
                    .show();
        } else if (store.vaultBiometric() && biometricAvailable()) {
            authenticateBiometric("Déverrouiller « " + store.vaultName() + " »",
                    unlock,
                    () -> askPinOrPattern(unlock));
        } else {
            askPinOrPattern(unlock);
        }
    }

    private void askPinOrPattern(Runnable unlock) {
        if (!store.hasPattern()) {
            askPin("Déverrouiller « " + store.vaultName() + " »", unlock, null);
            return;
        }
        new NiceDialog.Builder(this)
                .setTitle("Déverrouiller « " + store.vaultName() + " »")
                .setMessage("Schéma ou code PIN ?")
                .setNegativeButton("Code PIN", (d, w) -> askPin(
                        "Déverrouiller « " + store.vaultName() + " »", unlock, null))
                .setPositiveButton("Schéma", (d, w) -> askPattern(unlock))
                .show();
    }

    private void askPattern(Runnable unlock) {
        PatternView view = new PatternView(this);
        view.setLayoutParams(new LinearLayout.LayoutParams(dp(260), dp(260)));
        NiceDialog dialog = new NiceDialog.Builder(this)
                .setTitle("Tracez votre schéma")
                .setView(view)
                .setCancelable(false)
                .setNegativeButton("Code PIN", (d, w) -> askPin(
                        "Déverrouiller « " + store.vaultName() + " »", unlock, null))
                .show();
        view.setListener(normalized -> {
            if (!VaultCryptoLogic.isValidPattern(normalized)) {
                toast("Schéma trop court : 4 points minimum");
                return;
            }
            long wait = store.pinLockRemainingMs();
            if (wait > 0) {
                toast("Trop d'essais : réessayez dans "
                        + Math.max(1, wait / 1000) + " s");
                return;
            }
            if (store.checkPattern(normalized)) {
                store.recordPinSuccess();
                dialog.dismiss();
                unlock.run();
            } else {
                store.recordPinFailure();
                toast("Schéma incorrect");
            }
        });
    }

    private void managePattern() {
        if (!store.hasPin()) {
            toast("Définissez d'abord un code PIN");
            definePin(null);
            return;
        }
        askPin("Code PIN actuel", () -> {
            if (store.hasPattern()) {
                new NiceDialog.Builder(this)
                        .setTitle("Schéma de déverrouillage")
                        .setMessage("Changer le schéma, ou le supprimer ? "
                                + "Le code PIN reste toujours valable.")
                        .setNegativeButton("Supprimer", (d, w) -> {
                            store.clearPattern();
                            toast("Schéma supprimé");
                            if (screen == SCR_SETTINGS) showScreen(SCR_SETTINGS, false);
                        })
                        .setPositiveButton("Changer", (d, w) -> definePattern())
                        .show();
            } else {
                definePattern();
            }
        }, null);
    }

    private void definePattern() {
        PatternView view = new PatternView(this);
        view.setLayoutParams(new LinearLayout.LayoutParams(dp(260), dp(260)));
        final java.util.List<Integer>[] first = new java.util.List[1];
        NiceDialog dialog = new NiceDialog.Builder(this)
                .setTitle("Nouveau schéma (4 points minimum)")
                .setView(view)
                .setNegativeButton("Annuler", null)
                .show();
        view.setListener(normalized -> {
            if (!VaultCryptoLogic.isValidPattern(normalized)) {
                toast("Schéma trop court : 4 points minimum");
                return;
            }
            if (first[0] == null) {
                first[0] = normalized;
                toast("Tracez le même schéma pour confirmer");
            } else if (first[0].equals(normalized)) {
                if (store.setPattern(normalized)) {
                    toast("Schéma enregistré");
                } else {
                    toast("Schéma non enregistré");
                }
                dialog.dismiss();
                if (screen == SCR_SETTINGS) showScreen(SCR_SETTINGS, false);
            } else {
                first[0] = null;
                toast("Les deux schémas diffèrent, recommencez");
            }
        });
    }

    private interface PasswordCallback { void onPassword(char[] password); }

    private void askExportPassword(String title, PasswordCallback callback) {
        EditText input = new EditText(this);
        input.setHint("Mot de passe (12 caractères minimum)");
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        new NiceDialog.Builder(this)
                .setTitle(title)
                .setView(input)
                .setNegativeButton("Annuler", null)
                .setPositiveButton("Continuer", (d, w) -> {
                    char[] password = input.getText().toString().toCharArray();
                    if (password.length < 12) {
                        toast("Mot de passe trop court : 12 caractères minimum");
                        java.util.Arrays.fill(password, '\0');
                        return;
                    }
                    callback.onPassword(password);
                })
                .show();
    }

    private void startVaultExport() {
        if (!store.hasPin()) { toast("Définissez d'abord un code PIN"); return; }
        askPin("Code PIN du coffre", () -> askExportPassword(
                "Mot de passe de l'export", password -> {
                    EditText confirm = new EditText(this);
                    confirm.setHint("Confirmez le mot de passe");
                    confirm.setSingleLine(true);
                    confirm.setInputType(InputType.TYPE_CLASS_TEXT
                            | InputType.TYPE_TEXT_VARIATION_PASSWORD);
                    new NiceDialog.Builder(this)
                            .setTitle("Confirmer le mot de passe")
                            .setMessage("Sans ce mot de passe, l'export est "
                                    + "irrécupérable. Conservez-le à part.")
                            .setView(confirm)
                            .setNegativeButton("Annuler", (d, w) ->
                                    java.util.Arrays.fill(password, '\0'))
                            .setPositiveButton("Choisir le fichier", (d, w) -> {
                                if (!java.util.Arrays.equals(password,
                                        confirm.getText().toString().toCharArray())) {
                                    toast("Les mots de passe diffèrent");
                                    java.util.Arrays.fill(password, '\0');
                                    return;
                                }
                                pendingExportPassword = password;
                                Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                                intent.addCategory(Intent.CATEGORY_OPENABLE);
                                intent.setType("application/octet-stream");
                                intent.putExtra(Intent.EXTRA_TITLE,
                                        "super-gallery-coffre.sgvx");
                                try {
                                    startActivityForResult(intent, REQ_VAULT_EXPORT);
                                } catch (Exception e) {
                                    pendingExportPassword = null;
                                    toast("Aucun sélecteur de fichier disponible");
                                }
                            })
                            .show();
                }), null);
    }

    private void startVaultImport() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        try {
            startActivityForResult(intent, REQ_VAULT_IMPORT);
        } catch (Exception e) {
            toast("Aucun sélecteur de fichier disponible");
        }
    }

    /** Migration clair -> chiffré en arrière-plan, reprenable. */
    private void maybeMigrateVault() {
        if (vaultMigrationRunning) return;
        vaultMigrationRunning = true;
        new Thread(() -> {
            int migrated = -2;
            try {
                if (!vault.cryptoReady()) {
                    runOnUiThread(() -> toast("Clé du coffre illisible : "
                            + "données conservées intactes, import de secours possible"));
                } else if (vault.hasLegacyPlain()) {
                    migrated = vault.migrateLegacy(null);
                }
            } catch (Exception ignored) { }
            vaultMigrationRunning = false;
            int result = migrated;
            if (result > 0) {
                runOnUiThread(() -> {
                    toast("Coffre chiffré : " + result + " élément(s) migré(s)");
                    if (screen == SCR_VAULT && vaultUnlocked) {
                        showScreen(SCR_VAULT, false);
                    }
                });
            } else if (result == -1) {
                runOnUiThread(() -> toast("Chiffrement du coffre interrompu : "
                        + "rien n'a été perdu, reprise à la prochaine ouverture"));
            }
        }).start();
    }

    private void renameVault() {
        EditText input = new EditText(this);
        input.setText(store.vaultName());
        input.setSingleLine(true);
        input.setSelection(input.getText().length());
        new NiceDialog.Builder(this)
                .setTitle("Nom du coffre")
                .setView(input)
                .setNegativeButton("Annuler", null)
                .setPositiveButton("Enregistrer", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) {
                        toast("Nom vide");
                        return;
                    }
                    store.setVaultName(name);
                    toast("Coffre renommé « " + name + " »");
                    if (screen == SCR_SETTINGS) showScreen(SCR_SETTINGS, false);
                    else if (screen == SCR_SEARCH) showScreen(SCR_SEARCH, false);
                    else if (screen == SCR_VAULT) showScreen(SCR_VAULT, false);
                })
                .show();
    }

    /** Copie vérifiée dans le coffre, puis corbeille système des originaux. */
    private void moveItemsToVault(List<MediaItem> items) {
        List<MediaItem> targets = new ArrayList<>();
        for (MediaItem item : items) {
            if (!vault.isVaultItem(item) && !item.isTrashed) targets.add(item);
        }
        if (targets.isEmpty()) {
            toast("Rien à mettre au coffre");
            return;
        }
        new NiceDialog.Builder(this)
                .setTitle("Mettre au coffre ?")
                .setMessage(targets.size() + " élément(s) seront copiés dans "
                        + "l'espace privé de l'application (copie vérifiée par "
                        + "empreinte), puis les originaux iront à la corbeille "
                        + "Android avec votre confirmation. Restauration "
                        + "possible depuis le coffre.")
                .setNegativeButton("Annuler", null)
                .setPositiveButton("Mettre au coffre", (d, w) -> {
                    toast("Copie vers le coffre…");
                    new Thread(() -> {
                        List<MediaItem> copies = new ArrayList<>();
                        List<MediaItem> originals = new ArrayList<>();
                        for (MediaItem item : targets) {
                            MediaItem copy = vault.copyIn(item);
                            if (copy != null) {
                                copies.add(copy);
                                originals.add(item);
                            }
                        }
                        int failed = targets.size() - copies.size();
                        runOnUiThread(() -> {
                            if (copies.isEmpty()) {
                                toast("Échec de la copie : originaux intacts");
                                return;
                            }
                            if (failed > 0) {
                                toast(failed + " élément(s) non copiés, "
                                        + "ils restent dans la galerie");
                            }
                            if (Build.VERSION.SDK_INT >= 30) {
                                pendingVaultCopies = copies;
                                pendingVaultOriginals = originals;
                                if (!MediaOps.requestTrash(this, originals,
                                        true, REQ_VAULT_TRASH)) {
                                    pendingVaultCopies = new ArrayList<>();
                                    pendingVaultOriginals = new ArrayList<>();
                                    new Thread(() -> {
                                        for (MediaItem copy : copies) {
                                            vault.remove(copy);
                                        }
                                    }).start();
                                    toast("Corbeille indisponible : annulé, "
                                            + "originaux intacts");
                                }
                            } else {
                                new Thread(() -> {
                                    int moved = 0;
                                    for (int i = 0; i < originals.size(); i++) {
                                        int deleted = MediaOps.deleteDirect(this,
                                                Collections.singletonList(
                                                        originals.get(i)));
                                        if (deleted > 0) moved++;
                                        else vault.remove(copies.get(i));
                                    }
                                    final int movedCount = moved;
                                    runOnUiThread(() -> {
                                        toast(movedCount + " élément(s) dans « "
                                                + store.vaultName() + " »");
                                        clearSelectionQuietly();
                                        loadMedia();
                                    });
                                }).start();
                            }
                        });
                    }).start();
                })
                .show();
    }

    private View buildVaultScreen() {
        LinearLayout layout = column();
        LinearLayout header = row();
        header.setPadding(dp(12), dp(12), dp(16), dp(8));
        FrameLayout back = circleButton(IconView.CHEVRON, theme.text, theme.card, 44,
                v -> {
                    vaultUnlocked = false;
                    clearVaultSelection();
                    showScreen(SCR_SEARCH, true);
                });
        back.setRotation(180f);
        header.addView(back);
        List<MediaItem> items = vault.items();
        currentVaultItems = items;
        LinearLayout titles = column();
        titles.setPadding(dp(14), 0, 0, 0);
        titles.setLayoutParams(weight(1f));
        titles.addView(text(store.vaultName(), 24, theme.text, true));
        vaultSubtitle = text("", 13, theme.muted, false);
        titles.addView(vaultSubtitle);
        updateVaultSubtitle();
        header.addView(titles);
        FrameLayout lock = circleButton(IconView.LOCK, theme.text, theme.card, 44,
                v -> {
                    vaultUnlocked = false;
                    clearVaultSelection();
                    toast("Coffre verrouillé");
                    showScreen(SCR_SEARCH, true);
                });
        lock.setContentDescription("Verrouiller le coffre");
        header.addView(lock);
        layout.addView(header);

        if (items.isEmpty()) {
            TextView empty = text("Coffre vide.\n\nOuvrez une photo et touchez "
                    + "l'œil barré, ou sélectionnez des médias puis « Coffre », "
                    + "ou appui long sur un album.",
                    15, theme.muted, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(36), dp(64), dp(36), dp(24));
            layout.addView(empty);
        } else {
            GridView grid = new GridView(this);
            vaultGrid = grid;
            scrollKeeper.register(grid, "vault");
            grid.setNumColumns(3);
            grid.setHorizontalSpacing(dp(2));
            grid.setVerticalSpacing(dp(2));
            grid.setPadding(dp(2), dp(4), dp(2), dp(150));
            grid.setClipToPadding(false);
            installDragSelection(grid);
            // Tap / appui long au niveau de la grille (0.6.3) : les
            // listeners posés sur chaque cellule d'une GridView sont
            // à la merci de l'interception des gestes par
            // l'AbsListView ; l'item click de la grille est le chemin
            // canonique, toujours livré.
            grid.setOnItemClickListener((parent, view, position, id) -> {
                int action = VaultLogic.tapAction(vaultSelection.isEmpty(),
                        openingViewer, position, items.size());
                if (action == VaultLogic.TAP_TOGGLE_SELECTION) {
                    toggleVaultSelection(items.get(position));
                } else if (action == VaultLogic.TAP_OPEN) {
                    openVaultItem(items, position, view);
                } else if (action == VaultLogic.TAP_ERROR) {
                    vaultOpenError("position invalide");
                }
                // TAP_IGNORE_OPENING : double tap, visionneuse en cours.
            });
            grid.setOnItemLongClickListener((parent, view, position, id) -> {
                int action = VaultLogic.longAction(vaultSelection.isEmpty(),
                        position, items.size());
                if (action == VaultLogic.LONG_MENU) {
                    showVaultItemMenu(items.get(position), items, position);
                } else if (action == VaultLogic.LONG_DRAG_SELECTION) {
                    MediaItem item = items.get(position);
                    Set<String> base = new LinkedHashSet<>(vaultSelection);
                    toggleVaultSelection(item);
                    beginDragSelection(items, position, item.uri, true,
                            vaultSelection.contains(item.uri), base, view);
                } else {
                    vaultOpenError("position invalide");
                }
                return true;
            });
            reanchor(grid, "vault", vaultSavedPos, vaultAnchorUri,
                    itemKeys(items), 3);
            vaultAdapter = new BaseAdapter() {
                @Override public int getCount() { return items.size(); }
                @Override public Object getItem(int position) { return items.get(position); }
                @Override public long getItemId(int position) { return position; }

                @Override
                public View getView(int position, View convertView, ViewGroup parent) {
                    FrameLayout cell = convertView instanceof FrameLayout
                            ? (FrameLayout) convertView : makeCell();
                    int width = parent.getWidth() > 0 ? parent.getWidth() : dp(360);
                    cell.setLayoutParams(new GridView.LayoutParams(
                            GridView.LayoutParams.MATCH_PARENT, width / 3));
                    MediaItem item = items.get(position);
                    ImageView image = (ImageView) cell.getChildAt(0);
                    TextView badge = (TextView) cell.getChildAt(1);
                    View overlay = cell.getChildAt(2);
                    View check = cell.getChildAt(3);
                    ThumbLoader.get(MainActivity.this).loadMemory(item.uri, image, 360);
                    if (item.isVideo) {
                        badge.setVisibility(View.VISIBLE);
                        badge.setText("▶ " + MediaLogic.formatDuration(item.durationMs));
                    } else {
                        badge.setVisibility(View.GONE);
                    }
                    boolean selected = vaultSelection.contains(item.uri);
                    bindSelectionVisual(cell, overlay, check, item, items,
                            position, true, selected);
                    // Aucun listener sur la cellule : tap et appui
                    // long arrivent par la grille (0.6.3). Une cellule
                    // cliquable empêcherait l'item click de la grille.
                    cell.setClickable(false);
                    cell.setLongClickable(false);
                    cell.setFocusable(false);
                    // Inerte hors glisser ; pendant le glisser, la
                    // cellule transmet MOVE/UP comme les autres
                    // grilles (0.7.10).
                    cell.setOnTouchListener(cellDragTouchListener());
                    return cell;
                }
            };
            grid.setAdapter(vaultAdapter);
            FrameLayout gridBox = new FrameLayout(this);
            gridBox.addView(grid, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT));
            final List<MediaItem> vaultItemsForHandle = items;
            gridBox.addView(fastHandle(grid,
                    listFastModel(grid,
                            datedLabel(() -> vaultItemsForHandle))),
                    new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
            layout.addView(gridBox, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        }

        LinearLayout footer = row();
        footer.setPadding(dp(16), dp(8), dp(16), dp(16) + bottomInset);
        if (vaultSelection.isEmpty()) {
            TextView hint = text("Touchez pour ouvrir. Appui long : restaurer, "
                    + "supprimer ou sélectionner. "
                    + "Verrouillage automatique à la sortie.",
                    12, theme.muted, false);
            hint.setGravity(Gravity.CENTER);
            footer.addView(hint, matchWrap());
        }
        // Sélection non vide : actions dans le panneau bas flottant
        // commun (Restaurer / Supprimer), comme les autres écrans.
        layout.addView(footer);
        return layout;
    }

    private void toggleVaultSelection(MediaItem item) {
        if (vaultSelection.contains(item.uri)) vaultSelection.remove(item.uri);
        else vaultSelection.add(item.uri);
        updateSelectionBar();
        if (vaultAdapter != null) vaultAdapter.notifyDataSetChanged();
        updateVaultSubtitle();
    }

    /**
     * Ouvre un élément du coffre dans la visionneuse. Jamais de
     * silence : échec = encadré honnête + entrée au journal
     * (type d'erreur seul, ni nom ni URI).
     */
    private void openVaultItem(List<MediaItem> items, int position, View cell) {
        try {
            if (!VaultLogic.validIndex(position, items.size())) {
                vaultOpenError("position invalide");
                return;
            }
            MediaHolder.items = new ArrayList<>(items);
            MediaHolder.index = position;
            MediaHolder.trashed = false;
            expectingVaultReturn = true;
            if (!openViewer(cell)) {
                expectingVaultReturn = false;
                if (!openingViewer) vaultOpenError("visionneuse non ouverte");
            }
        } catch (Throwable e) {
            expectingVaultReturn = false;
            openingViewer = false;
            vaultOpenError(e.getClass().getSimpleName());
        }
    }

    private void vaultOpenError(String detail) {
        CrashLog.record(this, "coffre", "ouverture impossible", detail);
        new NiceDialog.Builder(this)
                .setTitle("Coffre")
                .setMessage("Impossible d'ouvrir cet élément du coffre. "
                        + "Il est conservé intact.\n\nDétail technique : "
                        + detail)
                .setPositiveButton("OK", null)
                .show();
    }

    private void showVaultItemMenu(MediaItem item, List<MediaItem> items, int position) {
        String[] options = {"Ouvrir", "Restaurer dans la galerie",
                "Sélectionner", "Supprimer définitivement"};
        new NiceDialog.Builder(this)
                .setTitle(item.name)
                .setItems(options, (dialog, which) -> {
                    if (which == 0) {
                        if (!openingViewer) openVaultItem(items, position, null);
                    } else if (which == 1) {
                        restoreVaultItems(Collections.singletonList(item));
                    } else if (which == 2) {
                        toggleVaultSelection(item);
                    } else {
                        deleteVaultItems(Collections.singletonList(item));
                    }
                })
                .show();
    }

    private void restoreVaultItems(List<MediaItem> items) {
        if (items.isEmpty()) return;
        toast("Restauration…");
        new Thread(() -> {
            int restored = 0;
            for (MediaItem item : items) {
                try {
                    if (vault.restore(item)) restored++;
                } catch (Throwable e) {
                    CrashLog.record(this, "coffre",
                            "restauration impossible",
                            e.getClass().getSimpleName());
                }
            }
            final int count = restored;
            if (count < items.size()) {
                CrashLog.record(this, "coffre", "restauration incomplète",
                        count + "/" + items.size());
            }
            runOnUiThread(() -> {
                vaultSelection.clear();
                toast(count + " élément(s) restauré(s) dans la galerie");
                loadMedia();
                if (screen == SCR_VAULT) showScreen(SCR_VAULT, false);
            });
        }).start();
    }

    private void deleteVaultItems(List<MediaItem> items) {
        if (items.isEmpty()) return;
        new NiceDialog.Builder(this)
                .setTitle("Supprimer définitivement ?")
                .setMessage(items.size() + " élément(s) du coffre seront effacés "
                        + "pour de bon, sans corbeille.")
                .setNegativeButton("Annuler", null)
                .setPositiveButton("Supprimer", (d, w) -> new Thread(() -> {
                    int deleted = 0;
                    for (MediaItem item : items) {
                        try {
                            if (vault.remove(item)) deleted++;
                        } catch (Throwable e) {
                            CrashLog.record(this, "coffre",
                                    "suppression impossible",
                                    e.getClass().getSimpleName());
                        }
                    }
                    final int count = deleted;
                    if (count < items.size()) {
                        CrashLog.record(this, "coffre",
                                "suppression incomplète",
                                count + "/" + items.size());
                    }
                    runOnUiThread(() -> {
                        vaultSelection.clear();
                        toast(count + " élément(s) supprimé(s) du coffre");
                        if (screen == SCR_VAULT) showScreen(SCR_VAULT, false);
                    });
                }).start())
                .show();
    }

    // ---- Verrouillage de l'application ----------------------------------------------
    private void showAppLock() {
        if (appRoot == null) return;
        if (lockOverlay == null) {
            lockOverlay = new FrameLayout(this);
            lockOverlay.setBackgroundColor(theme.background);
            lockOverlay.setClickable(true);
            LinearLayout content = column();
            content.setGravity(Gravity.CENTER_HORIZONTAL);
            content.setPadding(dp(36), dp(80), dp(36), dp(36));
            FrameLayout badge = new FrameLayout(this);
            GradientDrawable badgeBg = new GradientDrawable();
            badgeBg.setShape(GradientDrawable.OVAL);
            badgeBg.setColor(theme.card);
            badge.setBackground(badgeBg);
            IconView lockIcon = new IconView(this, IconView.LOCK, theme.accent);
            FrameLayout.LayoutParams iconParams =
                    new FrameLayout.LayoutParams(dp(40), dp(40));
            iconParams.gravity = Gravity.CENTER;
            badge.addView(lockIcon, iconParams);
            content.addView(badge, new LinearLayout.LayoutParams(dp(84), dp(84)));
            TextView title = text("Pixelle verrouillée", 22, theme.text, true);
            title.setGravity(Gravity.CENTER);
            title.setPadding(0, dp(24), 0, dp(8));
            content.addView(title);
            TextView subtitle = text("Empreinte ou code PIN pour continuer.",
                    14, theme.muted, false);
            subtitle.setGravity(Gravity.CENTER);
            subtitle.setPadding(0, 0, 0, dp(24));
            content.addView(subtitle);
            EditText pin = pinInput("Code PIN");
            pin.setTextColor(theme.text);
            pin.setHintTextColor(theme.muted);
            pin.setBackground(rounded(theme.card, 26));
            pin.setPadding(dp(18), dp(13), dp(18), dp(13));
            content.addView(pin, matchWrap());
            Button unlock = pillButton("Déverrouiller", theme.accent, theme.onAccent,
                    v -> {
                        if (store.pinLockRemainingMs() > 0) {
                            toast("Trop d'essais : réessayez dans "
                                    + Math.max(1, store.pinLockRemainingMs() / 1000)
                                    + " s");
                        } else if (store.checkPin(pin.getText().toString())) {
                            store.recordPinSuccess();
                            pin.setText("");
                            appUnlocked = true;
            PixelleApplication.sessionUnlocked = true;
                            lockOverlay.setVisibility(View.GONE);
                            checkForUpdateOnOpen();
                        } else {
                            store.recordPinFailure();
                            toast("Code PIN incorrect");
                        }
                    });
            LinearLayout.LayoutParams unlockParams = matchWrap();
            unlockParams.setMargins(0, dp(14), 0, 0);
            content.addView(unlock, unlockParams);
            if (biometricAvailable()) {
                Button fingerprint = pillButton("Empreinte digitale", theme.card,
                        theme.text, v -> authenticateBiometric(
                                "Déverrouiller Pixelle",
                                () -> {
                                    appUnlocked = true;
            PixelleApplication.sessionUnlocked = true;
                                    lockOverlay.setVisibility(View.GONE);
                                    checkForUpdateOnOpen();
                                },
                                () -> toast("Empreinte indisponible, utilisez le code PIN")));
                LinearLayout.LayoutParams fpParams = matchWrap();
                fpParams.setMargins(0, dp(10), 0, 0);
                content.addView(fingerprint, fpParams);
            }
            lockOverlay.addView(content, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT));
            appRoot.addView(lockOverlay, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT));
        }
        lockOverlay.setVisibility(View.VISIBLE);
        lockOverlay.bringToFront();
        if (biometricAvailable()) {
            handler.postDelayed(() -> {
                if (lockOverlay != null
                        && lockOverlay.getVisibility() == View.VISIBLE
                        && !appUnlocked) {
                    authenticateBiometric("Déverrouiller Pixelle",
                            () -> {
                                appUnlocked = true;
            PixelleApplication.sessionUnlocked = true;
                                lockOverlay.setVisibility(View.GONE);
                                checkForUpdateOnOpen();
                            },
                            () -> { });
                }
            }, 350);
        }
    }

    // ---- Mise à jour directe depuis GitHub -----------------------------------
    private String installedVersionName() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            return info.versionName == null ? "?" : info.versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "?";
        }
    }

    private int installedVersionCode() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28
                    ? (int) info.getLongVersionCode() : info.versionCode;
        } catch (PackageManager.NameNotFoundException e) {
            return 0;
        }
    }

    private void checkForUpdateOnOpen() {
        if (updatePromptHandledThisSession) return;
        updatePromptHandledThisSession = true;
        checkForUpdate(false);
    }

    /**
     * manual=false : silence si à jour ou échec réseau, dialogue seulement
     * si nouvelle version. manual=true : réponse explicite dans les 3 cas.
     */
    private void checkForUpdate(final boolean manual) {
        if (manual) toast("Recherche de mise à jour…");
        new Thread(() -> {
            try {
                UpdateLogic.Info info = UpdateChecker.fetchLatest();
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (UpdateLogic.isUpdateAvailable(installedVersionCode(), info)) {
                        showUpdateDialog(info);
                    } else if (manual) {
                        new NiceDialog.Builder(this)
                                .setTitle("Aucune mise à jour")
                                .setMessage("Pixelle est à jour (version "
                                        + installedVersionName() + ").")
                                .setPositiveButton("OK", null)
                                .show();
                    }
                });
            } catch (Exception e) {
                if (manual) {
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        new NiceDialog.Builder(this)
                                .setTitle("Vérification impossible")
                                .setMessage("Impossible de vérifier les mises à jour "
                                        + "sur GitHub pour le moment. Vérifiez la "
                                        + "connexion Internet, puis réessayez.\n\n"
                                        + "Détail : " + e.getMessage())
                                .setPositiveButton("OK", null)
                                .show();
                    });
                }
            }
        }).start();
    }

    private void showUpdateDialog(UpdateLogic.Info info) {
        String message = "La version " + info.version + " de Pixelle "
                + "est disponible sur GitHub (vous avez la "
                + installedVersionName() + ").";
        if (!info.notes.trim().isEmpty()) {
            message += "\n\n" + info.notes.trim();
        }
        new NiceDialog.Builder(this)
                .setTitle("Nouvelle version " + info.version + " disponible")
                .setMessage(message)
                .setPositiveButton("Mettre à jour",
                        (dialog, which) -> startUpdateDownload(info))
                .setNegativeButton("Plus tard", null)
                .show();
    }

    private void startUpdateDownload(UpdateLogic.Info info) {
        LinearLayout layout = column();
        layout.setPadding(dp(20), dp(16), dp(20), dp(8));
        TextView label = text("Téléchargement de la version " + info.version + "…",
                14, theme.text, false);
        layout.addView(label);
        ProgressBar progressBar = new ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setIndeterminate(true);
        layout.addView(progressBar);
        NiceDialog progressDialog = new NiceDialog.Builder(this)
                .setTitle("Mise à jour")
                .setView(layout)
                .setCancelable(false)
                .show();

        new Thread(() -> {
            try {
                File apk = UpdateChecker.downloadApk(this, info, (percent, bytes) ->
                        runOnUiThread(() -> {
                            if (percent >= 0) {
                                progressBar.setIndeterminate(false);
                                progressBar.setProgress(percent);
                                label.setText("Téléchargement de la version "
                                        + info.version + " : " + percent + " %");
                            }
                        }));
                runOnUiThread(() -> {
                    progressDialog.dismiss();
                    if (isFinishing() || isDestroyed()) return;
                    installDownloadedApk(apk);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    progressDialog.dismiss();
                    if (isFinishing() || isDestroyed()) return;
                    new NiceDialog.Builder(this)
                            .setTitle("Mise à jour interrompue")
                            .setMessage(e.getMessage())
                            .setPositiveButton("OK", null)
                            .show();
                });
            }
        }).start();
    }

    private boolean canInstallPackages() {
        return Build.VERSION.SDK_INT < 26
                || getPackageManager().canRequestPackageInstalls();
    }

    private void installDownloadedApk(File apk) {
        if (canInstallPackages()) {
            launchInstaller(apk);
            return;
        }
        pendingInstallFile = apk;
        new NiceDialog.Builder(this)
                .setTitle("Autorisation nécessaire")
                .setMessage("Pour installer la mise à jour téléchargée depuis "
                        + "GitHub, Android demande d'autoriser Pixelle à "
                        + "installer des applications. Activez « Autoriser "
                        + "depuis cette source », puis revenez ici : "
                        + "l'installation démarrera automatiquement.")
                .setPositiveButton("Ouvrir le réglage", (dialog, which) -> {
                    Intent intent = new Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:" + getPackageName()));
                    startActivity(intent);
                })
                .setNegativeButton("Annuler", (dialog, which) ->
                        pendingInstallFile = null)
                .show();
    }

    private void launchInstaller(File apk) {
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(ApkProvider.uriFor(apk), ApkProvider.MIME_APK);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(intent);
    }

    /** Écran partagé (0.7.12) : état et position conservés. */
    @Override
    public void onMultiWindowModeChanged(boolean isInMultiWindowMode) {
        super.onMultiWindowModeChanged(isInMultiWindowMode);
        if (isInMultiWindowMode) scrollKeeper.captureAll();
    }

    @Override
    public void onBackPressed() {
        if (lockOverlay != null && lockOverlay.getVisibility() == View.VISIBLE) {
            return; // verrouillé : pas de contournement par retour
        } else if (scanning) {
            scanCancelled = true;
            scanning = false;
            scanGeneration++;
            showScreen(SCR_CLEAN, true);
        } else if (screen == SCR_VAULT && !vaultSelection.isEmpty()) {
            clearVaultSelection();
        } else if (screen == SCR_VAULT) {
            vaultUnlocked = false;
            vaultSelection.clear();
            showScreen(SCR_SEARCH, true);
        } else if (!selection.isEmpty()) {
            pendingNewAlbum = null;
            clearSelection();
        } else if (screen == SCR_SESSION) {
            exitSession();
        } else if (screen == SCR_REVIEW) {
            if (reviewFromSession && session != null && !session.isFinished()) {
                showScreen(SCR_SESSION, false);
            } else if (reviewFromSession) {
                session = null;
                showScreen(SCR_CLEAN, true);
            } else {
                showScreen(SCR_GROUPS, false);
            }
        } else if (screen == SCR_EPHEMERAL && !ephemeralSelection.isEmpty()) {
            ephemeralSelection.clear();
            showScreen(SCR_EPHEMERAL, false);
        } else if (screen == SCR_EPHEMERAL && ephemeralTab != 0) {
            ephemeralTab = 0;
            showScreen(SCR_EPHEMERAL, false);
        } else if (screen == SCR_EPHEMERAL) {
            showScreen(SCR_CLEAN, true);
        } else if (screen == SCR_GROUPS || screen == SCR_CLEAN) {
            showScreen(SCR_PHOTOS, true);
        } else if (screen == SCR_LIST) {
            goBackFromList();
        } else if (screen != SCR_PHOTOS) {
            showScreen(SCR_PHOTOS, true);
        } else {
            super.onBackPressed();
        }
    }
}
