package fr.dartist.supergallery;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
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
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Écran principal : galerie, albums, favoris, corbeille, recherche,
 * tri, sélection multiple et réglages (thème, accent, luminosité).
 */
public class MainActivity extends Activity {

    private static final int REQ_PERMISSIONS = 1;
    private static final int REQ_TRASH = 2;
    private static final int REQ_DELETE = 3;

    private static final int TAB_ALL = 0;
    private static final int TAB_ALBUMS = 1;
    private static final int TAB_FAVORITES = 2;
    private static final int TAB_TRASH = 3;

    private Store store;
    private Theme theme;

    private List<MediaItem> allMedia = new ArrayList<>();
    private List<MediaItem> trashedMedia = new ArrayList<>();
    private List<MediaItem> displayed = new ArrayList<>();
    private List<MediaStoreHelper.Album> albums = new ArrayList<>();
    private List<MediaStoreHelper.Album> displayedAlbums = new ArrayList<>();

    private int currentTab = TAB_ALL;
    private String currentAlbumId = null;
    private String currentAlbumName = null;
    private String pickingCoverForAlbumId = null;
    private String query = "";
    private final Set<String> selection = new LinkedHashSet<>();
    private List<MediaItem> pendingMoveOriginals = null;
    private boolean permissionAsked = false;

    // Mise à jour directe : proposition une seule fois par session (un
    // « Plus tard » ne repropose pas avant la prochaine ouverture).
    private static boolean updatePromptHandledThisSession = false;
    private File pendingInstallFile = null;

    private LinearLayout selectionBar;
    private TextView selectionCount;
    private TextView statusView;
    private TextView albumHeader;
    private GridView gridView;
    private ListView albumList;
    private LinearLayout emptyState;
    private TextView emptyTitle;
    private TextView emptyText;
    private Button emptyButton;
    private Button[] tabButtons = new Button[4];
    private MediaAdapter mediaAdapter;
    private AlbumAdapter albumAdapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = new Store(this);
        theme = Theme.from(this, store);
        buildUi();
        checkForUpdateOnOpen();
        if (hasAnyMediaPermission()) {
            loadMedia();
        } else {
            requestMediaPermissions();
            refresh();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Retour de l'écran « installer des applis inconnues » : si
        // l'autorisation vient d'être accordée, lancer l'installation.
        if (pendingInstallFile != null && canInstallPackages()) {
            File apk = pendingInstallFile;
            pendingInstallFile = null;
            launchInstaller(apk);
        }
        // Recharger au retour de la visionneuse ou des réglages système :
        // corbeille, favoris et permissions ont pu changer.
        if (hasAnyMediaPermission()) loadMedia();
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
        } else {
            return new String[]{Manifest.permission.READ_EXTERNAL_STORAGE};
        }
    }

    private boolean granted(String permission) {
        return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean hasFullPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            return granted(Manifest.permission.READ_MEDIA_IMAGES)
                    || granted(Manifest.permission.READ_MEDIA_VIDEO);
        }
        return granted(Manifest.permission.READ_EXTERNAL_STORAGE);
    }

    private boolean hasPartialPermission() {
        return Build.VERSION.SDK_INT >= 34
                && granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                && !hasFullPermission();
    }

    private boolean hasAnyMediaPermission() {
        return hasFullPermission() || hasPartialPermission();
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
        }
    }

    // ---- Interface ----------------------------------------------------------
    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private Button makeButton(String label, boolean accent) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextSize(13);
        button.setAllCaps(false);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(18));
        bg.setColor(accent ? theme.accent : theme.surface);
        button.setBackground(bg);
        button.setTextColor(accent ? theme.onAccent : theme.text);
        button.setPadding(dp(14), dp(6), dp(14), dp(6));
        return button;
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.background);

        // Barre de sélection multiple (cachée hors sélection).
        selectionBar = new LinearLayout(this);
        selectionBar.setOrientation(LinearLayout.HORIZONTAL);
        selectionBar.setGravity(Gravity.CENTER_VERTICAL);
        selectionBar.setBackgroundColor(theme.accent);
        selectionBar.setPadding(dp(8), dp(6), dp(8), dp(6));
        selectionBar.setVisibility(View.GONE);
        selectionCount = new TextView(this);
        selectionCount.setTextColor(theme.onAccent);
        selectionCount.setTextSize(15);
        selectionBar.addView(selectionCount);
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.addView(selectionAction("Partager", v -> shareSelection()));
        actions.addView(selectionAction("★ Favori", v -> favoriteSelection()));
        actions.addView(selectionAction("Copier…", v -> chooseAlbumForSelection(false)));
        actions.addView(selectionAction("Déplacer…", v -> chooseAlbumForSelection(true)));
        actions.addView(selectionAction(
                Build.VERSION.SDK_INT >= 30 ? "Corbeille" : "Supprimer",
                v -> trashSelection()));
        if (Build.VERSION.SDK_INT >= 30) {
            actions.addView(selectionAction("Restaurer", v -> restoreSelection()));
            actions.addView(selectionAction("Supprimer définitivement",
                    v -> deleteSelectionPermanently()));
        }
        scroll.addView(actions);
        selectionBar.addView(scroll);
        Button closeSelection = new Button(this);
        closeSelection.setText("✕");
        closeSelection.setTextColor(theme.onAccent);
        closeSelection.setBackgroundColor(Color.TRANSPARENT);
        closeSelection.setOnClickListener(v -> clearSelection());
        selectionBar.addView(closeSelection);
        root.addView(selectionBar);

        // En-tête.
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(14), dp(8), dp(4));
        TextView title = new TextView(this);
        title.setText("Super Gallery");
        title.setTextSize(24);
        title.setTextColor(theme.text);
        title.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(title);
        TextView version = new TextView(this);
        version.setText("v" + installedVersionName());
        version.setTextColor(theme.muted);
        version.setTextSize(12);
        header.addView(version);
        Button settings = new Button(this);
        settings.setText("⚙");
        settings.setTextSize(20);
        settings.setTextColor(theme.text);
        settings.setBackgroundColor(Color.TRANSPARENT);
        settings.setOnClickListener(v -> showSettings());
        header.addView(settings);
        root.addView(header);

        // Recherche.
        EditText search = new EditText(this);
        search.setHint("Rechercher : nom, album, mois (ex. juin)…");
        search.setTextColor(theme.text);
        search.setHintTextColor(theme.muted);
        search.setSingleLine(true);
        GradientDrawable searchBg = new GradientDrawable();
        searchBg.setCornerRadius(dp(20));
        searchBg.setColor(theme.surface);
        search.setBackground(searchBg);
        search.setPadding(dp(16), dp(10), dp(16), dp(10));
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        searchParams.setMargins(dp(16), dp(8), dp(16), dp(8));
        search.setLayoutParams(searchParams);
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                query = s.toString();
                refresh();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        root.addView(search);

        // Onglets.
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setPadding(dp(16), dp(2), dp(16), dp(6));
        String[] labels = {"Tout", "Albums", "Favoris", "Corbeille"};
        for (int i = 0; i < labels.length; i++) {
            final int tab = i;
            Button button = makeButton(labels[i], false);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            params.setMargins(dp(2), 0, dp(2), 0);
            button.setLayoutParams(params);
            button.setOnClickListener(v -> {
                currentTab = tab;
                currentAlbumId = null;
                pickingCoverForAlbumId = null;
                clearSelectionQuietly();
                refresh();
            });
            tabButtons[i] = button;
            tabs.addView(button);
        }
        root.addView(tabs);

        // Tri + état.
        LinearLayout sortRow = new LinearLayout(this);
        sortRow.setOrientation(LinearLayout.HORIZONTAL);
        sortRow.setGravity(Gravity.CENTER_VERTICAL);
        sortRow.setPadding(dp(16), 0, dp(16), dp(6));
        TextView sortLabel = new TextView(this);
        sortLabel.setText("Trier : ");
        sortLabel.setTextColor(theme.muted);
        sortRow.addView(sortLabel);
        Spinner sortSpinner = new Spinner(this);
        ArrayAdapter<String> sortAdapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item,
                new String[]{"Date", "Nom", "Taille"});
        sortAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        sortSpinner.setAdapter(sortAdapter);
        sortSpinner.setSelection(store.sortMode());
        sortSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                store.setSortMode(position);
                refresh();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        sortRow.addView(sortSpinner);
        statusView = new TextView(this);
        statusView.setTextColor(theme.muted);
        statusView.setTextSize(12);
        statusView.setGravity(Gravity.END);
        statusView.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        sortRow.addView(statusView);
        root.addView(sortRow);

        // En-tête d'album ouvert / choix de couverture.
        albumHeader = new TextView(this);
        albumHeader.setTextColor(theme.text);
        albumHeader.setTextSize(16);
        albumHeader.setPadding(dp(16), dp(4), dp(16), dp(8));
        albumHeader.setVisibility(View.GONE);
        albumHeader.setOnClickListener(v -> {
            currentAlbumId = null;
            pickingCoverForAlbumId = null;
            refresh();
        });
        root.addView(albumHeader);

        // Contenu.
        FrameLayout content = new FrameLayout(this);
        content.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        gridView = new GridView(this);
        gridView.setNumColumns(store.gridColumns());
        gridView.setHorizontalSpacing(dp(2));
        gridView.setVerticalSpacing(dp(2));
        gridView.setPadding(dp(2), 0, dp(2), dp(2));
        mediaAdapter = new MediaAdapter();
        gridView.setAdapter(mediaAdapter);
        gridView.setOnItemClickListener((parent, view, position, id) ->
                onMediaClicked(position));
        gridView.setOnItemLongClickListener((parent, view, position, id) -> {
            toggleSelection(displayed.get(position));
            return true;
        });
        installPinchToChangeColumns();
        content.addView(gridView);

        albumList = new ListView(this);
        albumList.setDivider(null);
        albumAdapter = new AlbumAdapter();
        albumList.setAdapter(albumAdapter);
        albumList.setVisibility(View.GONE);
        albumList.setOnItemClickListener((parent, view, position, id) -> {
            MediaStoreHelper.Album album = displayedAlbums.get(position);
            currentAlbumId = album.bucketId;
            currentAlbumName = album.name;
            refresh();
        });
        albumList.setOnItemLongClickListener((parent, view, position, id) -> {
            showAlbumMenu(displayedAlbums.get(position));
            return true;
        });
        content.addView(albumList);

        emptyState = new LinearLayout(this);
        emptyState.setOrientation(LinearLayout.VERTICAL);
        emptyState.setGravity(Gravity.CENTER);
        emptyState.setPadding(dp(32), dp(32), dp(32), dp(32));
        emptyState.setVisibility(View.GONE);
        emptyTitle = new TextView(this);
        emptyTitle.setTextSize(19);
        emptyTitle.setTextColor(theme.text);
        emptyTitle.setGravity(Gravity.CENTER);
        emptyState.addView(emptyTitle);
        emptyText = new TextView(this);
        emptyText.setTextSize(14);
        emptyText.setTextColor(theme.muted);
        emptyText.setGravity(Gravity.CENTER);
        emptyText.setPadding(0, dp(10), 0, dp(18));
        emptyState.addView(emptyText);
        emptyButton = makeButton("Autoriser l'accès", true);
        emptyState.addView(emptyButton);
        content.addView(emptyState);

        root.addView(content);
        setContentView(root);
    }

    private Button selectionAction(String label, View.OnClickListener listener) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextSize(13);
        button.setAllCaps(false);
        button.setTextColor(theme.onAccent);
        button.setBackgroundColor(Color.TRANSPARENT);
        button.setOnClickListener(listener);
        return button;
    }

    /** Pincement sur la grille : change le nombre de colonnes (2 à 6). */
    private void installPinchToChangeColumns() {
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
                        int columns = store.gridColumns();
                        if (accumulated > 1.35f && columns > 2) {
                            store.setGridColumns(columns - 1);
                            gridView.setNumColumns(columns - 1);
                            accumulated = 1f;
                            toast((columns - 1) + " colonnes");
                        } else if (accumulated < 0.72f && columns < 6) {
                            store.setGridColumns(columns + 1);
                            gridView.setNumColumns(columns + 1);
                            accumulated = 1f;
                            toast((columns + 1) + " colonnes");
                        }
                        return true;
                    }
                });
        gridView.setOnTouchListener((view, event) -> {
            if (event.getPointerCount() > 1) {
                detector.onTouchEvent(event);
                return true;
            }
            return false;
        });
    }

    // ---- Données ------------------------------------------------------------
    private void loadMedia() {
        new Thread(() -> {
            List<MediaItem> all = MediaStoreHelper.queryAll(this, false);
            List<MediaItem> trashed = Build.VERSION.SDK_INT >= 30
                    ? MediaStoreHelper.queryAll(this, true)
                    : new ArrayList<>();
            runOnUiThread(() -> {
                allMedia = all;
                trashedMedia = trashed;
                albums = MediaStoreHelper.albumsOf(allMedia);
                sortAlbums();
                refresh();
            });
        }).start();
    }

    private void sortAlbums() {
        Set<String> pinned = store.pinnedAlbums();
        Collections.sort(albums, (a, b) -> {
            boolean pa = pinned.contains(a.bucketId);
            boolean pb = pinned.contains(b.bucketId);
            if (pa != pb) return pa ? -1 : 1;
            return MediaLogic.normalize(a.name).compareTo(MediaLogic.normalize(b.name));
        });
    }

    private List<MediaItem> baseListForTab() {
        switch (currentTab) {
            case TAB_FAVORITES: {
                Set<String> favs = store.favorites();
                List<MediaItem> out = new ArrayList<>();
                for (MediaItem item : allMedia) {
                    if (favs.contains(item.uri)) out.add(item);
                }
                return out;
            }
            case TAB_TRASH:
                return new ArrayList<>(trashedMedia);
            case TAB_ALBUMS:
                if (currentAlbumId == null) return new ArrayList<>();
                return albumItems(currentAlbumId);
            case TAB_ALL:
            default:
                return new ArrayList<>(allMedia);
        }
    }

    private List<MediaItem> albumItems(String bucketId) {
        List<MediaItem> out = new ArrayList<>();
        for (MediaItem item : allMedia) {
            if (item.bucketId.equals(bucketId)) out.add(item);
        }
        return out;
    }

    private void refresh() {
        for (int i = 0; i < tabButtons.length; i++) {
            boolean active = i == currentTab;
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(18));
            bg.setColor(active ? theme.accent : theme.surface);
            tabButtons[i].setBackground(bg);
            tabButtons[i].setTextColor(active ? theme.onAccent : theme.text);
        }

        boolean showAlbums = currentTab == TAB_ALBUMS && currentAlbumId == null;
        albumList.setVisibility(showAlbums ? View.VISIBLE : View.GONE);
        gridView.setVisibility(showAlbums ? View.GONE : View.VISIBLE);

        if (pickingCoverForAlbumId != null) {
            albumHeader.setVisibility(View.VISIBLE);
            albumHeader.setText("← Touchez la photo de couverture de « "
                    + currentAlbumName + " »");
        } else if (currentTab == TAB_ALBUMS && currentAlbumId != null) {
            albumHeader.setVisibility(View.VISIBLE);
            albumHeader.setText("← " + currentAlbumName);
        } else {
            albumHeader.setVisibility(View.GONE);
        }

        displayedAlbums = new ArrayList<>();
        for (MediaStoreHelper.Album album : albums) {
            if (query.trim().isEmpty()
                    || MediaLogic.normalize(album.name)
                            .contains(MediaLogic.normalize(query.trim()))) {
                displayedAlbums.add(album);
            }
        }
        displayed = MediaLogic.filter(baseListForTab(), query);
        MediaLogic.sort(displayed, store.sortMode());
        mediaAdapter.notifyDataSetChanged();
        albumAdapter.notifyDataSetChanged();

        // État vide / permissions.
        if (!hasAnyMediaPermission()) {
            showEmpty("Accès aux photos nécessaire",
                    "Super Gallery affiche les photos et vidéos de votre téléphone. "
                            + "Autorisez l'accès pour les voir ici. Rien ne quitte l'appareil.",
                    "Autoriser l'accès", v -> requestMediaPermissions());
        } else if (showAlbums && displayedAlbums.isEmpty()) {
            if (!query.trim().isEmpty() && !albums.isEmpty()) {
                showEmpty("Aucun album trouvé",
                        "Aucun album ne correspond à « " + query.trim() + " ».", null, null);
            } else {
                showEmpty("Aucun album", "Aucune photo ni vidéo trouvée sur cet appareil.",
                        null, null);
            }
        } else if (!showAlbums && displayed.isEmpty()) {
            if (!query.trim().isEmpty()) {
                showEmpty("Aucun résultat",
                        "Rien ne correspond à « " + query.trim() + " ».", null, null);
            } else if (currentTab == TAB_FAVORITES) {
                showEmpty("Aucun favori",
                        "Touchez l'étoile ☆ dans la visionneuse pour ajouter un favori.",
                        null, null);
            } else if (currentTab == TAB_TRASH) {
                showEmpty("Corbeille vide",
                        Build.VERSION.SDK_INT >= 30
                                ? "Les médias mis à la corbeille apparaîtront ici. "
                                + "Android les efface définitivement après 30 jours."
                                : "Cette version d'Android n'a pas de corbeille MediaStore.",
                        null, null);
            } else if (hasPartialPermission()) {
                showEmpty("Accès limité",
                        "Vous avez autorisé seulement certaines photos. "
                                + "Vous pouvez en ajouter ou tout autoriser.",
                        "Choisir les photos", v -> requestMediaPermissions());
            } else {
                showEmpty("Aucun média",
                        "Aucune photo ni vidéo trouvée sur cet appareil.", null, null);
            }
        } else {
            emptyState.setVisibility(View.GONE);
        }

        String status;
        if (showAlbums) {
            status = displayedAlbums.size() + " album" + (displayedAlbums.size() > 1 ? "s" : "");
        } else {
            status = displayed.size() + " élément" + (displayed.size() > 1 ? "s" : "");
        }
        if (hasPartialPermission()) status += " · accès limité";
        statusView.setText(status);
        updateSelectionBar();
    }

    private void showEmpty(String title, String text, String buttonLabel,
                           View.OnClickListener listener) {
        emptyTitle.setText(title);
        emptyText.setText(text);
        if (buttonLabel != null) {
            emptyButton.setVisibility(View.VISIBLE);
            emptyButton.setText(buttonLabel);
            emptyButton.setOnClickListener(listener);
        } else {
            emptyButton.setVisibility(View.GONE);
        }
        emptyState.setVisibility(View.VISIBLE);
    }

    // ---- Interactions médias --------------------------------------------------
    private void onMediaClicked(int position) {
        if (position < 0 || position >= displayed.size()) return;
        MediaItem item = displayed.get(position);
        if (pickingCoverForAlbumId != null) {
            store.setAlbumCover(pickingCoverForAlbumId, item.uri);
            toast("Couverture de « " + currentAlbumName + " » mise à jour");
            pickingCoverForAlbumId = null;
            currentAlbumId = null;
            refresh();
            return;
        }
        if (!selection.isEmpty()) {
            toggleSelection(item);
            return;
        }
        MediaHolder.items = new ArrayList<>(displayed);
        MediaHolder.index = position;
        MediaHolder.trashed = currentTab == TAB_TRASH;
        startActivity(new Intent(this, ViewerActivity.class));
    }

    private void toggleSelection(MediaItem item) {
        if (selection.contains(item.uri)) selection.remove(item.uri);
        else selection.add(item.uri);
        updateSelectionBar();
        mediaAdapter.notifyDataSetChanged();
    }

    private void clearSelection() {
        clearSelectionQuietly();
        refresh();
    }

    private void clearSelectionQuietly() {
        selection.clear();
        updateSelectionBar();
    }

    private void updateSelectionBar() {
        if (selectionBar == null) return;
        selectionBar.setVisibility(selection.isEmpty() ? View.GONE : View.VISIBLE);
        selectionCount.setText(selection.size() + " sélectionné"
                + (selection.size() > 1 ? "s" : ""));
    }

    private List<MediaItem> selectedItems() {
        List<MediaItem> out = new ArrayList<>();
        for (MediaItem item : displayed) {
            if (selection.contains(item.uri)) out.add(item);
        }
        // Médias sélectionnés puis filtrés par la recherche : les retrouver.
        if (out.size() < selection.size()) {
            for (MediaItem item : allMedia) {
                if (selection.contains(item.uri) && !out.contains(item)) out.add(item);
            }
            for (MediaItem item : trashedMedia) {
                if (selection.contains(item.uri) && !out.contains(item)) out.add(item);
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
        Set<String> favs = store.favorites();
        boolean allFav = favs.containsAll(selection);
        store.setFavorites(new HashSet<>(selection), !allFav);
        toast(allFav ? "Retirés des favoris" : "Ajoutés aux favoris");
        clearSelection();
    }

    private void trashSelection() {
        List<MediaItem> items = selectedItems();
        if (items.isEmpty()) return;
        if (currentTab == TAB_TRASH) {
            toast("Déjà dans la corbeille — utilisez Restaurer ou Supprimer définitivement");
            return;
        }
        if (Build.VERSION.SDK_INT >= 30) {
            if (!MediaOps.requestTrash(this, items, true, REQ_TRASH)) {
                toast("Corbeille indisponible");
            }
        } else {
            new AlertDialog.Builder(this)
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
        if (currentTab != TAB_TRASH) {
            toast("Ouvrez l'onglet Corbeille pour restaurer");
            return;
        }
        List<MediaItem> items = selectedItems();
        if (!items.isEmpty()
                && !MediaOps.requestTrash(this, items, false, REQ_TRASH)) {
            toast("Restauration indisponible");
        }
    }

    private void deleteSelectionPermanently() {
        if (currentTab != TAB_TRASH) {
            toast("La suppression définitive se fait depuis la corbeille");
            return;
        }
        List<MediaItem> items = selectedItems();
        if (items.isEmpty()) return;
        new AlertDialog.Builder(this)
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

    private void chooseAlbumForSelection(boolean move) {
        List<MediaItem> items = selectedItems();
        if (items.isEmpty()) return;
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
                    toast("Copie en cours…");
                    MediaOps.copyToAlbum(this, items, target, (copied, error) -> {
                        if (copied == 0) {
                            toast("Échec de la copie" + (error != null ? " : " + error : ""));
                            return;
                        }
                        if (!move) {
                            toast(copied + " copié(s) dans " + target.name);
                            clearSelectionQuietly();
                            loadMedia();
                            return;
                        }
                        // Déplacement : retirer les originaux après copie réussie.
                        List<MediaItem> originals = new ArrayList<>();
                        for (MediaItem item : items) {
                            if (!item.bucketId.equals(target.bucketId)) originals.add(item);
                        }
                        if (originals.isEmpty()) {
                            toast("Copié dans " + target.name);
                            clearSelectionQuietly();
                            loadMedia();
                            return;
                        }
                        pendingMoveOriginals = originals;
                        boolean requested = MediaOps.requestTrash(
                                this, originals, true, REQ_TRASH);
                        if (!requested) {
                            int deleted = MediaOps.deleteDirect(this, originals);
                            pendingMoveOriginals = null;
                            toast(deleted > 0
                                    ? "Déplacé dans " + target.name
                                    : "Copié, mais les originaux n'ont pas pu être retirés");
                            clearSelectionQuietly();
                            loadMedia();
                        }
                    });
                })
                .show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_TRASH || requestCode == REQ_DELETE) {
            if (resultCode == RESULT_OK) {
                toast(pendingMoveOriginals != null ? "Déplacé" : "Fait");
            } else {
                toast(pendingMoveOriginals != null
                        ? "Copié, déplacement annulé pour les originaux"
                        : "Opération annulée");
            }
            pendingMoveOriginals = null;
            clearSelectionQuietly();
            loadMedia();
        }
    }

    // ---- Albums ----------------------------------------------------------------
    private void showAlbumMenu(MediaStoreHelper.Album album) {
        boolean pinned = store.isPinned(album.bucketId);
        String[] options = {
                pinned ? "Désépingler l'album" : "Épingler l'album",
                "Choisir la couverture…",
                "Couverture automatique"
        };
        new AlertDialog.Builder(this)
                .setTitle(album.name)
                .setItems(options, (dialog, which) -> {
                    if (which == 0) {
                        boolean now = store.togglePinned(album.bucketId);
                        toast(now ? "Album épinglé" : "Album désépinglé");
                        sortAlbums();
                        refresh();
                    } else if (which == 1) {
                        pickingCoverForAlbumId = album.bucketId;
                        currentAlbumId = album.bucketId;
                        currentAlbumName = album.name;
                        refresh();
                    } else {
                        store.setAlbumCover(album.bucketId, null);
                        toast("Couverture automatique rétablie");
                        refresh();
                    }
                })
                .show();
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
            return (int) info.getLongVersionCode();
        } catch (PackageManager.NameNotFoundException e) {
            return 0;
        }
    }

    /** Vérification silencieuse à l'ouverture, une fois par session. */
    private void checkForUpdateOnOpen() {
        if (updatePromptHandledThisSession) return;
        updatePromptHandledThisSession = true;
        checkForUpdate(false);
    }

    /**
     * Vérifie update.json sur GitHub en arrière-plan.
     * manual=false (ouverture) : silence si à jour ou si échec réseau,
     * dialogue seulement si une nouvelle version existe.
     * manual=true (bouton des réglages) : réponse explicite dans les
     * trois cas, jamais « à jour » sur un échec.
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
                        new AlertDialog.Builder(this)
                                .setTitle("Aucune mise à jour")
                                .setMessage("Super Gallery est à jour (version "
                                        + installedVersionName() + ").")
                                .setPositiveButton("OK", null)
                                .show();
                    }
                });
            } catch (Exception e) {
                if (manual) {
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        new AlertDialog.Builder(this)
                                .setTitle("Vérification impossible")
                                .setMessage("Impossible de vérifier les mises à jour "
                                        + "sur GitHub pour le moment. Vérifiez la "
                                        + "connexion Internet, puis réessayez.\n\n"
                                        + "Détail : " + e.getMessage())
                                .setPositiveButton("OK", null)
                                .show();
                    });
                }
                // À l'ouverture, un échec réseau reste silencieux.
            }
        }).start();
    }

    private void showUpdateDialog(UpdateLogic.Info info) {
        String message = "La version " + info.version + " de Super Gallery "
                + "est disponible sur GitHub (vous avez la "
                + installedVersionName() + ").";
        if (!info.notes.trim().isEmpty()) {
            message += "\n\n" + info.notes.trim();
        }
        new AlertDialog.Builder(this)
                .setTitle("Nouvelle version " + info.version + " disponible")
                .setMessage(message)
                .setPositiveButton("Mettre à jour",
                        (dialog, which) -> startUpdateDownload(info))
                .setNegativeButton("Plus tard", null)
                .show();
    }

    private void startUpdateDownload(UpdateLogic.Info info) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(20), dp(16), dp(20), dp(8));
        TextView label = new TextView(this);
        label.setText("Téléchargement de la version " + info.version + "…");
        layout.addView(label);
        ProgressBar progressBar = new ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setIndeterminate(true);
        layout.addView(progressBar);
        AlertDialog progressDialog = new AlertDialog.Builder(this)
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
                    new AlertDialog.Builder(this)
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
        // Autorisation « installer des applis inconnues » pas encore accordée :
        // expliquer, ouvrir le réglage système, installer au retour (onResume).
        pendingInstallFile = apk;
        new AlertDialog.Builder(this)
                .setTitle("Autorisation nécessaire")
                .setMessage("Pour installer la mise à jour téléchargée depuis "
                        + "GitHub, Android demande d'autoriser Super Gallery à "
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

    // ---- Réglages ----------------------------------------------------------------
    private void showSettings() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(20), dp(12), dp(20), dp(4));

        TextView themeLabel = settingsLabel("Thème");
        layout.addView(themeLabel);
        LinearLayout themeRow = new LinearLayout(this);
        themeRow.setOrientation(LinearLayout.HORIZONTAL);
        String[] modes = {"Système", "Clair", "Sombre"};
        for (int i = 0; i < modes.length; i++) {
            final int mode = i;
            Button button = makeButton(modes[i], store.themeMode() == mode);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            params.setMargins(dp(2), dp(4), dp(2), dp(4));
            button.setLayoutParams(params);
            button.setOnClickListener(v -> {
                store.setThemeMode(mode);
                recreate();
            });
            themeRow.addView(button);
        }
        layout.addView(themeRow);

        layout.addView(settingsLabel("Couleur d'accent"));
        LinearLayout accentRow1 = new LinearLayout(this);
        LinearLayout accentRow2 = new LinearLayout(this);
        for (int i = 0; i < Theme.ACCENTS.length; i++) {
            final int index = i;
            Button swatch = new Button(this);
            swatch.setText(store.accentIndex() == index ? "✓" : "");
            swatch.setTextColor(Color.WHITE);
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            bg.setColor(Theme.ACCENTS[index]);
            swatch.setBackground(bg);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(40), dp(40));
            params.setMargins(dp(4), dp(4), dp(4), dp(4));
            swatch.setLayoutParams(params);
            swatch.setContentDescription(Theme.ACCENT_NAMES[index]);
            swatch.setOnClickListener(v -> {
                store.setAccentIndex(index);
                toast("Accent : " + Theme.ACCENT_NAMES[index]);
                recreate();
            });
            (i < 6 ? accentRow1 : accentRow2).addView(swatch);
        }
        layout.addView(accentRow1);
        layout.addView(accentRow2);

        Switch brightness = new Switch(this);
        brightness.setText("Luminosité maximale en visionnage");
        brightness.setChecked(store.maxBrightness());
        brightness.setPadding(0, dp(12), 0, dp(4));
        brightness.setOnCheckedChangeListener((buttonView, isChecked) ->
                store.setMaxBrightness(isChecked));
        layout.addView(brightness);

        layout.addView(settingsLabel("Format de date"));
        String[] patterns = {"d MMM yyyy", "dd/MM/yyyy", "yyyy-MM-dd"};
        String[] patternLabels = {"30 déc. 2026", "30/12/2026", "2026-12-30"};
        Spinner dateSpinner = new Spinner(this);
        ArrayAdapter<String> dateAdapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, patternLabels);
        dateAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        dateSpinner.setAdapter(dateAdapter);
        for (int i = 0; i < patterns.length; i++) {
            if (patterns[i].equals(store.datePattern())) dateSpinner.setSelection(i);
        }
        dateSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                store.setDatePattern(patterns[position]);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        layout.addView(dateSpinner);

        if (hasPartialPermission()) {
            Button more = makeButton("Choisir d'autres photos autorisées", false);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            params.setMargins(0, dp(14), 0, dp(4));
            more.setLayoutParams(params);
            more.setOnClickListener(v -> requestMediaPermissions());
            layout.addView(more);
        }
        if (!hasAnyMediaPermission() && permissionAsked) {
            Button openSettings = makeButton("Ouvrir les réglages de l'application", false);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            params.setMargins(0, dp(14), 0, dp(4));
            openSettings.setLayoutParams(params);
            openSettings.setOnClickListener(v -> {
                Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName()));
                startActivity(intent);
            });
            layout.addView(openSettings);
        }

        layout.addView(settingsLabel("Mise à jour"));
        TextView currentVersion = new TextView(this);
        currentVersion.setText("Version installée : " + installedVersionName());
        currentVersion.setTextColor(theme.muted);
        currentVersion.setTextSize(13);
        layout.addView(currentVersion);
        Button checkUpdate = makeButton("Rechercher une mise à jour", true);
        LinearLayout.LayoutParams updateParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        updateParams.setMargins(0, dp(8), 0, dp(4));
        checkUpdate.setLayoutParams(updateParams);
        checkUpdate.setOnClickListener(v -> checkForUpdate(true));
        layout.addView(checkUpdate);

        TextView about = new TextView(this);
        about.setText("Super Gallery " + installedVersionName()
                + " — galerie hors ligne, sans publicité ; Internet sert "
                + "uniquement à vérifier les mises à jour sur GitHub. "
                + "Pincez la grille pour changer le nombre de colonnes. "
                + "Appui long sur un média : sélection multiple. "
                + "Appui long sur un album : épingler, couverture.");
        about.setTextColor(theme.muted);
        about.setTextSize(12);
        about.setPadding(0, dp(14), 0, dp(8));
        layout.addView(about);

        new AlertDialog.Builder(this)
                .setTitle("Réglages")
                .setView(layout)
                .setPositiveButton("Fermer", null)
                .show();
    }

    private TextView settingsLabel(String text) {
        TextView label = new TextView(this);
        label.setText(text);
        label.setTextColor(theme.text);
        label.setTextSize(15);
        label.setPadding(0, dp(12), 0, dp(2));
        return label;
    }

    @Override
    public void onBackPressed() {
        if (!selection.isEmpty()) {
            clearSelection();
        } else if (pickingCoverForAlbumId != null || currentAlbumId != null) {
            pickingCoverForAlbumId = null;
            currentAlbumId = null;
            refresh();
        } else {
            super.onBackPressed();
        }
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    // ---- Adaptateurs ------------------------------------------------------------
    private class MediaAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return displayed.size();
        }

        @Override
        public Object getItem(int position) {
            return displayed.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            FrameLayout cell;
            ImageView image;
            TextView badge;
            View checkOverlay;
            if (convertView instanceof FrameLayout) {
                cell = (FrameLayout) convertView;
                image = (ImageView) cell.getChildAt(0);
                badge = (TextView) cell.getChildAt(1);
                checkOverlay = cell.getChildAt(2);
            } else {
                cell = new FrameLayout(MainActivity.this);
                image = new ImageView(MainActivity.this);
                image.setScaleType(ImageView.ScaleType.CENTER_CROP);
                image.setBackgroundColor(theme.surface);
                cell.addView(image, new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT));
                badge = new TextView(MainActivity.this);
                badge.setTextColor(Color.WHITE);
                badge.setTextSize(11);
                badge.setBackgroundColor(0x88000000);
                badge.setPadding(dp(5), dp(1), dp(5), dp(1));
                FrameLayout.LayoutParams badgeParams = new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT);
                badgeParams.gravity = Gravity.BOTTOM | Gravity.END;
                badgeParams.setMargins(0, 0, dp(4), dp(4));
                cell.addView(badge, badgeParams);
                checkOverlay = new View(MainActivity.this);
                cell.addView(checkOverlay, new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT));
            }
            int columns = Math.max(1, gridView.getNumColumns());
            int cellSize = parent.getWidth() > 0
                    ? (parent.getWidth() - dp(4)) / columns : dp(120);
            cell.setLayoutParams(new GridView.LayoutParams(
                    GridView.LayoutParams.MATCH_PARENT, cellSize));

            MediaItem item = displayed.get(position);
            ThumbLoader.get(MainActivity.this).load(item.uri, image, 360);
            if (item.isVideo) {
                badge.setVisibility(View.VISIBLE);
                badge.setText("▶ " + MediaLogic.formatDuration(item.durationMs));
            } else if (store.isFavorite(item.uri)) {
                badge.setVisibility(View.VISIBLE);
                badge.setText("★");
            } else {
                badge.setVisibility(View.GONE);
            }
            boolean selected = selection.contains(item.uri);
            checkOverlay.setBackgroundColor(selected
                    ? (theme.accent & 0x00FFFFFF) | 0x66000000
                    : Color.TRANSPARENT);
            return cell;
        }
    }

    private class AlbumAdapter extends BaseAdapter {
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
            LinearLayout row;
            ImageView cover;
            TextView name;
            TextView count;
            if (convertView instanceof LinearLayout) {
                row = (LinearLayout) convertView;
                cover = (ImageView) row.getChildAt(0);
                LinearLayout texts = (LinearLayout) row.getChildAt(1);
                name = (TextView) texts.getChildAt(0);
                count = (TextView) texts.getChildAt(1);
            } else {
                row = new LinearLayout(MainActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(16), dp(8), dp(16), dp(8));
                cover = new ImageView(MainActivity.this);
                cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
                cover.setBackgroundColor(theme.surface);
                row.addView(cover, new LinearLayout.LayoutParams(dp(64), dp(64)));
                LinearLayout texts = new LinearLayout(MainActivity.this);
                texts.setOrientation(LinearLayout.VERTICAL);
                texts.setPadding(dp(14), 0, 0, 0);
                name = new TextView(MainActivity.this);
                name.setTextSize(17);
                name.setTextColor(theme.text);
                count = new TextView(MainActivity.this);
                count.setTextSize(13);
                count.setTextColor(theme.muted);
                texts.addView(name);
                texts.addView(count);
                row.addView(texts);
            }
            MediaStoreHelper.Album album = displayedAlbums.get(position);
            Map<String, String> covers = store.albumCovers();
            String coverUri = covers.get(album.bucketId);
            if (coverUri == null) coverUri = album.coverUri;
            if (coverUri != null) {
                ThumbLoader.get(MainActivity.this).load(coverUri, cover, 240);
            }
            name.setText((store.isPinned(album.bucketId) ? "📌 " : "") + album.name);
            count.setText(album.count + " élément" + (album.count > 1 ? "s" : ""));
            return row;
        }
    }
}
