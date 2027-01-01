package fr.dartist.supergallery;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Éditeur photo, comme les captures : Recadrer (ratios défilants, règle de
 * redressement, retournements, rotations), Ajuster (19 curseurs), Filtres
 * (30, intensité réglable), Annoter (dessin, néon, texte, formes, emoji,
 * floutage/pixelisation). Tout débloqué, aucun badge Pro.
 * Aperçu sur bitmap échantillonné, rendu final pleine résolution.
 */
public class EditorActivity extends Activity {

    private static final int TAB_CROP = 0;
    private static final int TAB_ADJUST = 1;
    private static final int TAB_FILTERS = 2;
    private static final int TAB_MARKUP = 3;

    private static final int TOOL_DRAW = 0;
    private static final int TOOL_NEON = 1;
    private static final int TOOL_TEXT = 2;
    private static final int TOOL_RECT = 3;
    private static final int TOOL_CIRCLE = 4;
    private static final int TOOL_ARROW = 5;
    private static final int TOOL_LINE = 6;
    private static final int TOOL_EMOJI = 7;
    private static final int TOOL_BLUR = 8;
    private static final int TOOL_PIXEL = 9;

    private static final String[] TOOL_LABELS = {
            "Dessin", "Néon", "Texte", "Rectangle", "Cercle",
            "Flèche", "Ligne", "Emoji", "Flouter", "Pixeliser"
    };

    private static final int[] MARKUP_COLORS = {
            0xFFFFFFFF, 0xFF000000, 0xFFFF4040, 0xFFFF9500, 0xFFFFD60A,
            0xFF30D158, 0xFF64D2FF, 0xFF7C4DFF, 0xFFFF4D8D, 0xFFBF5AF2
    };

    /** Une annotation, coordonnées normalisées 0..1 sur l'image recadrée. */
    static final class Annotation {
        int tool;
        int color;
        float width; // fraction de la largeur
        final List<float[]> points = new ArrayList<>();
        String text;

        Annotation copy() {
            Annotation a = new Annotation();
            a.tool = tool;
            a.color = color;
            a.width = width;
            a.text = text;
            for (float[] p : points) a.points.add(new float[]{p[0], p[1]});
            return a;
        }
    }

    /** État complet éditable, pour annuler/refaire. */
    private static final class State {
        float[] crop = {0f, 0f, 1f, 1f};
        float straighten = 0f;
        boolean flipH = false;
        boolean flipV = false;
        int rotation = 0; // quarts de tour horaires
        float[] adjust = new float[EditLogic.ADJUST_LABELS.length];
        // Retouche type LightCraft (0.4.2, réimplémentation originale) :
        // courbe 5 points (sorties 0..1), mixeur 8 bandes x
        // teinte/saturation/luminance, étalonnage 3 zones x
        // teinte/force, préréglage + intensité, masque local.
        float[] curve = {0f, 0.25f, 0.5f, 0.75f, 1f};
        float[][] mixer = new float[8][3];
        float[][] grading = new float[3][2];
        int preset = -1;
        float presetIntensity = 1f;
        int maskType = 0; // 0 aucun, 1 radial, 2 linéaire, 3 pinceau
        List<BrushMaskLogic.Stroke> brushStrokes = new ArrayList<>();
        float maskExposure = 0f;
        float maskSize = 0.45f;
        float maskFeather = 0.35f;
        float maskAngle = 0f;
        int cropRatioIndex = 1; // Libre, dans l'état annuler/refaire
        int filter = 0;
        float filterIntensity = 1f;
        List<Annotation> annotations = new ArrayList<>();

        State copy() {
            State s = new State();
            s.crop = crop.clone();
            s.straighten = straighten;
            s.flipH = flipH;
            s.flipV = flipV;
            s.rotation = rotation;
            s.adjust = adjust.clone();
            s.curve = curve.clone();
            s.mixer = new float[8][3];
            for (int i = 0; i < 8; i++) s.mixer[i] = mixer[i].clone();
            s.grading = new float[3][2];
            for (int i = 0; i < 3; i++) s.grading[i] = grading[i].clone();
            s.preset = preset;
            s.presetIntensity = presetIntensity;
            s.maskType = maskType;
            s.maskExposure = maskExposure;
            s.maskSize = maskSize;
            s.maskFeather = maskFeather;
            s.maskAngle = maskAngle;
            s.brushStrokes = BrushMaskLogic.copyStrokes(brushStrokes);
            s.cropRatioIndex = cropRatioIndex;
            s.filter = filter;
            s.filterIntensity = filterIntensity;
            for (Annotation a : annotations) s.annotations.add(a.copy());
            return s;
        }
    }

    private Store store;
    private Theme theme;
    private MediaItem item;
    private Bitmap previewSource;   // échantillonné, orientation EXIF appliquée
    private Bitmap rendered;        // aperçu rendu courant
    private State state = new State();
    private final List<State> undoStack = new ArrayList<>();
    private final List<State> redoStack = new ArrayList<>();
    private int tab = TAB_CROP;
    private int tool = TOOL_DRAW;
    private int markupColor = MARKUP_COLORS[2];
    private float markupWidth = 0.012f;
    private String pendingText = null;
    private boolean comparing = false;
    private final java.util.Set<String> expandedSections =
            new java.util.HashSet<>(java.util.Collections.singleton("Lumière"));
    private int mixerBand = 0;
    private float brushRadius = BrushMaskLogic.DEFAULT_RADIUS;
    private float brushFeather = BrushMaskLogic.DEFAULT_FEATHER;
    private boolean brushErase = false;
    private List<BrushMaskLogic.Stamp> currentBrushStamps = null;
    private float[] lastBrushPoint = null;
    private int gradingZone = 0;
    private boolean dirty = false;

    private EditCanvas canvasView;
    private LinearLayout panelBox;
    private TextView dimensionsView;
    private TextView angleView;
    private final TextView[] tabViews = new TextView[4];
    private final IconView[] tabIcons = new IconView[4];
    private FrameLayout undoButton;
    private FrameLayout redoButton;
    private Button saveButton;
    private final Handler handler = new Handler(Looper.getMainLooper());
    // Position des panneaux conservée après chaque action (0.4.5).
    private final ScrollKeeper scrollKeeper = new ScrollKeeper();
    private Runnable pendingRender;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        CrashLog.install(this);
        store = new Store(this);
        if (store.hideInRecents()) {
            getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        }
        theme = Theme.from(this, store);
        int safeIndex = PerfLogic.clampIndex(MediaHolder.index,
                MediaHolder.items.size());
        item = safeIndex < 0 ? null : MediaHolder.items.get(safeIndex);
        CrashLog.setContext("éditeur", item);
        if (item == null || item.isVideo) {
            showFatal("L'éditeur concerne les photos");
            return;
        }
        if (savedInstanceState != null) {
            tab = savedInstanceState.getInt("tab", TAB_CROP);
            tool = savedInstanceState.getInt("tool", TOOL_DRAW);
            mixerBand = savedInstanceState.getInt("mixerBand", 0);
            gradingZone = savedInstanceState.getInt("gradingZone", 0);
            String sections = savedInstanceState.getString("sections");
            if (sections != null && !sections.isEmpty()) {
                expandedSections.clear();
                for (String name : sections.split("\n")) {
                    expandedSections.add(name);
                }
            }
            scrollKeeper.restoreFrom(savedInstanceState, "scrollPositions");
        }
        buildUi();
        new Thread(() -> {
            Bitmap bitmap = ThumbLoader.decodeSampled(this, item.uri, 1440, 1440, false,
                    8_000_000L);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    if (bitmap != null) bitmap.recycle();
                    return;
                }
                previewSource = bitmap;
                if (bitmap == null) {
                    showFatal("Impossible de charger cette photo");
                    return;
                }
                updateDimensions();
                renderPreview();
                buildPanel();
            });
        }).start();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("tab", tab);
        outState.putInt("tool", tool);
        outState.putInt("mixerBand", mixerBand);
        outState.putInt("gradingZone", gradingZone);
        outState.putString("sections",
                String.join("\n", expandedSections));
        scrollKeeper.saveTo(outState, "scrollPositions");
    }

    @Override
    public void onConfigurationChanged(
            android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        scrollKeeper.captureAll();
        scrollKeeper.restoreAll();
    }

    /** Erreur bloquante en joli encadré, puis fermeture à la validation. */
    private void showFatal(String message) {
        new NiceDialog.Builder(this)
                .setTitle("Information")
                .setMessage(message)
                .setCancelable(false)
                .setPositiveButton("OK", (d, w) -> finish())
                .show();
    }

    // ---- Interface ---------------------------------------------------------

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

        // En-tête : ✕, annuler/refaire, comparer, Enregistrer.
        LinearLayout header = row();
        header.setPadding(dp(10), dp(8), dp(12), dp(4));
        header.addView(iconButton(IconView.CLOSE, "Fermer", v -> confirmClose()));
        LinearLayout spacer = new LinearLayout(this);
        spacer.setLayoutParams(weight(1f));
        header.addView(spacer);
        undoButton = iconButton(IconView.UNDO, "Annuler", v -> undo());
        redoButton = iconButton(IconView.REDO, "Refaire", v -> redo());
        header.addView(undoButton);
        header.addView(redoButton);
        FrameLayout compare = iconButton(IconView.COMPARE,
                "Maintenir pour voir l'original", null);
        compare.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                comparing = true;
                canvasView.invalidate();
            } else if (event.getActionMasked() == MotionEvent.ACTION_UP
                    || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                comparing = false;
                canvasView.invalidate();
            }
            return true;
        });
        header.addView(compare);
        Button save = new Button(this);
        saveButton = save;
        save.setText("Enregistrer");
        save.setTextColor(Color.WHITE);
        save.setTextSize(15);
        save.setAllCaps(false);
        save.setBackground(rounded(0xFF2C2C34, 22));
        save.setPadding(dp(20), dp(8), dp(20), dp(8));
        save.setOnClickListener(v -> chooseSaveMode());
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        saveParams.setMargins(dp(10), 0, 0, 0);
        header.addView(save, saveParams);
        root.addView(header);

        dimensionsView = text("", 13, 0xFFC9C9D1, false);
        dimensionsView.setGravity(Gravity.CENTER);
        dimensionsView.setPadding(0, dp(2), 0, dp(6));
        root.addView(dimensionsView);

        canvasView = new EditCanvas();
        canvasView.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(canvasView);

        panelBox = new LinearLayout(this);
        panelBox.setOrientation(LinearLayout.VERTICAL);
        panelBox.setBackgroundColor(0xFF101014);
        root.addView(panelBox);

        // Onglets bas : Recadrer / Ajuster / Filtres / Annoter.
        LinearLayout tabs = row();
        tabs.setBackgroundColor(Color.BLACK);
        tabs.setPadding(dp(8), dp(6), dp(8), dp(10));
        String[] labels = {"Recadrer", "Ajuster", "Filtres", "Annoter"};
        int[] icons = {IconView.CROP, IconView.ADJUST, IconView.FILTER, IconView.MARKUP};
        for (int i = 0; i < 4; i++) {
            final int index = i;
            LinearLayout tabBox = new LinearLayout(this);
            tabBox.setOrientation(LinearLayout.VERTICAL);
            tabBox.setGravity(Gravity.CENTER);
            tabBox.setLayoutParams(weight(1f));
            IconView icon = new IconView(this, icons[i], Color.WHITE);
            tabBox.addView(icon, new LinearLayout.LayoutParams(dp(26), dp(26)));
            TextView label = text(labels[i], 12, Color.WHITE, false);
            label.setGravity(Gravity.CENTER);
            tabBox.addView(label);
            tabViews[i] = label;
            tabIcons[i] = icon;
            tabBox.setOnClickListener(v -> {
                if (tab == index) return; // même onglet : rien ne bouge
                scrollKeeper.captureAll();
                tab = index;
                updateTabs();
                buildPanel();
                renderPreview();
            });
            tabs.addView(tabBox);
        }
        root.addView(tabs);
        setContentView(root);
        updateTabs();
    }

    private void updateTabs() {
        for (int i = 0; i < 4; i++) {
            tabViews[i].setTextColor(i == tab ? Color.WHITE : 0xFF8E8E98);
            tabViews[i].setTypeface(null,
                    i == tab ? android.graphics.Typeface.BOLD
                            : android.graphics.Typeface.NORMAL);
            if (tabIcons[i] != null) {
                tabIcons[i].setIconColor(i == tab ? Color.WHITE : 0xFF8E8E98);
            }
        }
    }

    private FrameLayout iconButton(int icon, String description,
                                   View.OnClickListener listener) {
        FrameLayout box = new FrameLayout(this);
        IconView iconView = new IconView(this, icon, Color.WHITE);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(dp(26), dp(26));
        params.gravity = Gravity.CENTER;
        box.addView(iconView, params);
        box.setContentDescription(description);
        if (listener != null) box.setOnClickListener(listener);
        box.setLayoutParams(new LinearLayout.LayoutParams(dp(46), dp(46)));
        return box;
    }

    private void updateDimensions() {
        int w = item.width > 0 ? item.width
                : (previewSource != null ? previewSource.getWidth() : 0);
        int h = item.height > 0 ? item.height
                : (previewSource != null ? previewSource.getHeight() : 0);
        if (state.rotation % 2 != 0) {
            int t = w; w = h; h = t;
        }
        int outW = Math.round(w * (state.crop[2] - state.crop[0]));
        int outH = Math.round(h * (state.crop[3] - state.crop[1]));
        dimensionsView.setText(outW + " × " + outH);
    }

    // ---- Panneaux par onglet -------------------------------------------------

    private void tintSeek(SeekBar seek) {
        android.content.res.ColorStateList tint =
                android.content.res.ColorStateList.valueOf(theme.accent);
        seek.setProgressTintList(tint);
        seek.setThumbTintList(tint);
    }

    private void buildPanel() {
        scrollKeeper.captureAll();
        panelBox.removeAllViews();
        if (previewSource == null) return;
        switch (tab) {
            case TAB_CROP: buildCropPanel(); break;
            case TAB_ADJUST: buildAdjustPanel(); break;
            case TAB_FILTERS: buildFiltersPanel(); break;
            default: buildMarkupPanel(); break;
        }
        scrollKeeper.restoreAll();
    }

    private void buildCropPanel() {
        // Retournements + règle de redressement + rotations, comme la capture.
        LinearLayout tools = row();
        tools.setPadding(dp(14), dp(8), dp(14), 0);
        tools.addView(iconButton(IconView.FLIP_H, "Retourner horizontalement", v -> {
            pushUndo();
            state.flipH = !state.flipH;
            afterChange();
        }));
        tools.addView(iconButton(IconView.FLIP_V, "Retourner verticalement", v -> {
            pushUndo();
            state.flipV = !state.flipV;
            afterChange();
        }));
        LinearLayout rulerBox = new LinearLayout(this);
        rulerBox.setOrientation(LinearLayout.VERTICAL);
        rulerBox.setLayoutParams(weight(1f));
        angleView = text(formatAngle(state.straighten), 13, 0xFFC9C9D1, false);
        angleView.setGravity(Gravity.CENTER);
        rulerBox.addView(angleView);
        RulerView ruler = new RulerView();
        ruler.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(44)));
        rulerBox.addView(ruler);
        tools.addView(rulerBox);
        tools.addView(iconButton(IconView.ROTATE, "Pivoter à gauche", v -> {
            pushUndo();
            state.rotation = (state.rotation + 3) % 4;
            afterChange();
        }));
        FrameLayout rotateRight = iconButton(IconView.ROTATE, "Pivoter à droite", v -> {
            pushUndo();
            state.rotation = (state.rotation + 1) % 4;
            afterChange();
        });
        rotateRight.setScaleX(-1f);
        tools.addView(rotateRight);
        panelBox.addView(tools);

        // Rangée de ratios défilante.
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scrollKeeper.register(scroll, "editor-ratios");
        LinearLayout ratios = row();
        ratios.setPadding(dp(12), dp(8), dp(12), dp(12));
        for (int i = 0; i < EditLogic.CROP_LABELS.length; i++) {
            final int index = i;
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER);
            boolean selected = index == state.cropRatioIndex;
            card.setBackground(rounded(selected ? Color.WHITE : 0xFF1D1D24, 16));
            card.setPadding(dp(10), dp(10), dp(10), dp(8));
            // Aperçu du ratio : rectangle proportionné.
            float ratio = EditLogic.resolveRatio(index,
                    previewSource.getWidth() / (float) previewSource.getHeight(),
                    getResources().getDisplayMetrics().widthPixels
                            / (float) getResources().getDisplayMetrics().heightPixels);
            FrameLayout shapeBox = new FrameLayout(this);
            View shape = new View(this);
            android.graphics.drawable.GradientDrawable shapeBg =
                    new android.graphics.drawable.GradientDrawable();
            shapeBg.setStroke(dp(2), selected ? Color.BLACK : Color.WHITE);
            shapeBg.setCornerRadius(dp(3));
            shape.setBackground(shapeBg);
            int sw = dp(30), sh = dp(30);
            if (ratio > 0) {
                if (ratio >= 1f) sh = Math.max(dp(10), Math.round(dp(30) / ratio));
                else sw = Math.max(dp(10), Math.round(dp(30) * ratio));
            }
            FrameLayout.LayoutParams shapeParams =
                    new FrameLayout.LayoutParams(sw, sh);
            shapeParams.gravity = Gravity.CENTER;
            shapeBox.addView(shape, shapeParams);
            card.addView(shapeBox, new LinearLayout.LayoutParams(dp(44), dp(36)));
            TextView label = text(EditLogic.CROP_LABELS[i], 12,
                    selected ? Color.BLACK : Color.WHITE, selected);
            label.setGravity(Gravity.CENTER);
            card.addView(label);
            LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            cardParams.setMargins(0, 0, dp(8), 0);
            card.setLayoutParams(cardParams);
            card.setOnClickListener(v -> {
                pushUndo();
                state.cropRatioIndex = index;
                float r = EditLogic.resolveRatio(index,
                        transformedWidth() / (float) transformedHeight(),
                        getResources().getDisplayMetrics().widthPixels
                                / (float) getResources().getDisplayMetrics().heightPixels);
                if (r > 0) {
                    state.crop = EditLogic.centeredCrop(r,
                            transformedWidth(), transformedHeight());
                }
                buildPanel();
                afterChange();
            });
            ratios.addView(card);
        }
        scroll.addView(ratios);
        panelBox.addView(scroll);
    }

    private String formatAngle(float angle) {
        return String.format(Locale.FRENCH, "%.1f°", angle);
    }

    // ---- Retouche en panneaux (inspiré LightCraft, original) ------------

    private interface FloatSetter { void set(float value); }

    private void addSlider(LinearLayout list, String label, float value,
                           float min, float max, FloatSetter setter) {
        LinearLayout rowLayout = row();
        rowLayout.setPadding(0, dp(4), 0, dp(4));
        TextView labelView = text(label, 13, Color.WHITE, false);
        labelView.setLayoutParams(new LinearLayout.LayoutParams(dp(118),
                LinearLayout.LayoutParams.WRAP_CONTENT));
        rowLayout.addView(labelView);
        SeekBar seek = new SeekBar(this);
        tintSeek(seek);
        seek.setMax(200);
        seek.setProgress(Math.round((value - min) / (max - min) * 200));
        seek.setLayoutParams(weight(1f));
        TextView valueView = text(String.valueOf(Math.round(value * 100)),
                12, 0xFF9A9AA6, false);
        valueView.setGravity(Gravity.END);
        valueView.setLayoutParams(new LinearLayout.LayoutParams(dp(40),
                LinearLayout.LayoutParams.WRAP_CONTENT));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!fromUser) return;
                float v = min + progress / 200f * (max - min);
                setter.set(v);
                valueView.setText(String.valueOf(Math.round(v * 100)));
                dirty = true;
                scheduleRender();
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { pushUndo(); }
            @Override public void onStopTrackingTouch(SeekBar bar) { renderPreview(); }
        });
        rowLayout.addView(seek);
        rowLayout.addView(valueView);
        list.addView(rowLayout);
    }

    private void addAdjustSlider(LinearLayout list, int index) {
        addSlider(list, EditLogic.ADJUST_LABELS[index], state.adjust[index],
                -1f, 1f, v -> state.adjust[index] = v);
    }

    private LinearLayout addSection(LinearLayout list, String title) {
        boolean expanded = expandedSections.contains(title);
        LinearLayout header = row();
        header.setBackground(rounded(0xFF1D1D24, 14));
        header.setPadding(dp(14), dp(10), dp(14), dp(10));
        TextView titleView = text(title, 14, Color.WHITE, true);
        titleView.setLayoutParams(weight(1f));
        header.addView(titleView);
        header.addView(text(expanded ? "⌄" : "›", 16, theme.accent, true));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, dp(8), 0, dp(2));
        header.setLayoutParams(params);
        header.setOnClickListener(v -> {
            if (expanded) expandedSections.remove(title);
            else expandedSections.add(title);
            buildPanel();
        });
        list.addView(header);
        if (!expanded) return null;
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(4), dp(2), dp(4), dp(6));
        list.addView(body);
        return body;
    }

    private void addChips(LinearLayout list, String scrollKey,
                          String[] labels, int selected,
                          java.util.function.IntConsumer onPick) {
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scrollKeeper.register(scroll, scrollKey);
        LinearLayout chips = row();
        chips.setPadding(0, dp(6), 0, dp(6));
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            TextView chip = text(labels[i], 13,
                    i == selected ? Color.WHITE : 0xFFC9C9D1, i == selected);
            chip.setBackground(rounded(i == selected ? theme.accent : 0xFF1D1D24, 18));
            chip.setPadding(dp(14), dp(8), dp(14), dp(8));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            params.setMargins(0, 0, dp(8), 0);
            chip.setLayoutParams(params);
            chip.setOnClickListener(v -> onPick.accept(index));
            chips.addView(chip);
        }
        scroll.addView(chips);
        list.addView(scroll);
    }

    private void buildAdjustPanel() {
        LinearLayout header = row();
        header.setPadding(dp(16), dp(10), dp(16), dp(2));
        TextView title = text("Retouche", 15, Color.WHITE, true);
        title.setLayoutParams(weight(1f));
        header.addView(title);
        TextView reset = text("Réinitialiser", 13, theme.accent, true);
        reset.setOnClickListener(v -> {
            pushUndo();
            state.adjust = new float[EditLogic.ADJUST_LABELS.length];
            state.curve = new float[]{0f, 0.25f, 0.5f, 0.75f, 1f};
            state.mixer = new float[8][3];
            state.grading = new float[3][2];
            state.preset = -1;
            state.presetIntensity = 1f;
            state.maskType = 0;
            state.maskExposure = 0f;
            state.maskSize = 0.45f;
            state.maskFeather = 0.35f;
            state.maskAngle = 0f;
            state.brushStrokes = new ArrayList<>();
            buildPanel();
            afterChange();
        });
        header.addView(reset);
        panelBox.addView(header);

        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scrollKeeper.register(scroll, "editor-adjust");
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(252)));
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(16), dp(4), dp(16), dp(12));

        LinearLayout light = addSection(list, "Lumière");
        if (light != null) {
            for (int i : new int[]{EditLogic.ADJ_EXPOSURE, EditLogic.ADJ_CONTRAST,
                    EditLogic.ADJ_HIGHLIGHTS, EditLogic.ADJ_SHADOWS,
                    EditLogic.ADJ_WHITES, EditLogic.ADJ_BLACKS,
                    EditLogic.ADJ_BRIGHTNESS, EditLogic.ADJ_GAMMA}) {
                addAdjustSlider(light, i);
            }
        }
        LinearLayout color = addSection(list, "Couleur");
        if (color != null) {
            for (int i : new int[]{EditLogic.ADJ_TEMPERATURE, EditLogic.ADJ_TINT,
                    EditLogic.ADJ_VIBRANCE, EditLogic.ADJ_SATURATION,
                    EditLogic.ADJ_HUE, EditLogic.ADJ_WHITE_BALANCE}) {
                addAdjustSlider(color, i);
            }
        }
        LinearLayout curveSection = addSection(list, "Courbe des tons");
        if (curveSection != null) {
            CurveView curveView = new CurveView();
            curveView.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(150)));
            curveSection.addView(curveView);
            TextView hint = text("Glisse les points pour modeler les tons",
                    12, 0xFF9A9AA6, false);
            hint.setGravity(Gravity.CENTER);
            curveSection.addView(hint);
        }
        LinearLayout mixerSection = addSection(list, "Mixeur couleur");
        if (mixerSection != null) {
            addChips(mixerSection, "editor-chips-mixer",
                    LightCraftLogic.BAND_NAMES, mixerBand, index -> {
                mixerBand = index;
                buildPanel();
            });
            String[] mixerLabels = {"Teinte", "Saturation", "Luminance"};
            for (int k = 0; k < 3; k++) {
                final int channel = k;
                addSlider(mixerSection, mixerLabels[k],
                        state.mixer[mixerBand][k], -1f, 1f,
                        v -> state.mixer[mixerBand][channel] = v);
            }
        }
        LinearLayout gradingSection = addSection(list, "Étalonnage");
        if (gradingSection != null) {
            addChips(gradingSection, "editor-chips-grading",
                    new String[]{"Ombres", "Moyens", "Hautes lumières"},
                    gradingZone, index -> {
                        gradingZone = index;
                        buildPanel();
                    });
            addSlider(gradingSection, "Teinte",
                    state.grading[gradingZone][0] / 360f, 0f, 1f,
                    v -> state.grading[gradingZone][0] = v * 360f);
            addSlider(gradingSection, "Force",
                    state.grading[gradingZone][1], 0f, 1f,
                    v -> state.grading[gradingZone][1] = v);
        }
        LinearLayout effects = addSection(list, "Effets");
        if (effects != null) {
            for (int i : new int[]{EditLogic.ADJ_CLARITY, EditLogic.ADJ_VIGNETTE,
                    EditLogic.ADJ_GRAIN, EditLogic.ADJ_BLUR}) {
                addAdjustSlider(effects, i);
            }
        }
        LinearLayout detail = addSection(list, "Détail");
        if (detail != null) {
            addAdjustSlider(detail, EditLogic.ADJ_SHARPNESS);
            TextView note = text("Netteté par convolution ; réduction de bruit : vague suivante",
                    12, 0xFF9A9AA6, false);
            detail.addView(note);
        }
        LinearLayout mask = addSection(list, "Masque local");
        if (mask != null) {
            addChips(mask, "editor-chips-mask",
                    new String[]{"Aucun", "Radial", "Linéaire", "Pinceau"},
                    state.maskType, index -> {
                        pushUndo();
                        state.maskType = index;
                        buildPanel();
                        afterChange();
                    });
            if (state.maskType != 0) {
                addSlider(mask, "Exposition locale", state.maskExposure,
                        -1f, 1f, v -> state.maskExposure = v);
                if (state.maskType == 3) {
                    TextView hint = text("Peignez la zone au doigt sur la photo : "
                            + "l'exposition locale ne s'applique que là.",
                            12, 0xFF9A9AA6, false);
                    mask.addView(hint);
                    addChips(mask, "editor-chips-brush-mode",
                            new String[]{"Peindre", "Effacer"},
                            brushErase ? 1 : 0, index -> {
                                brushErase = index == 1;
                                buildPanel();
                            });
                    addSlider(mask, "Taille du pinceau", brushRadius,
                            BrushMaskLogic.MIN_RADIUS, BrushMaskLogic.MAX_RADIUS,
                            v -> brushRadius = v);
                    addSlider(mask, "Plume du pinceau", brushFeather, 0f, 1f,
                            v -> brushFeather = v);
                    addChips(mask, "editor-chips-brush-actions",
                            new String[]{"Annuler le trait", "Tout effacer"}, -1,
                            index -> {
                                pushUndo();
                                if (index == 0) {
                                    state.brushStrokes =
                                            BrushMaskLogic.withoutLastStroke(
                                                    state.brushStrokes);
                                } else {
                                    state.brushStrokes = new ArrayList<>();
                                }
                                afterChange();
                            });
                } else {
                    addSlider(mask, state.maskType == 1 ? "Taille" : "Position",
                            state.maskSize, 0.05f, 0.95f, v -> state.maskSize = v);
                    addSlider(mask, "Plume", state.maskFeather, 0f, 1f,
                            v -> state.maskFeather = v);
                    if (state.maskType == 2) {
                        addSlider(mask, "Angle", state.maskAngle / 180f, 0f, 1f,
                                v -> state.maskAngle = v * 180f);
                    }
                }
            }
        }
        LinearLayout presets = addSection(list, "Préréglages");
        if (presets != null) {
            String[] names = new String[LightCraftLogic.PRESET_NAMES.length + 1];
            names[0] = "Aucun";
            System.arraycopy(LightCraftLogic.PRESET_NAMES, 0, names, 1,
                    LightCraftLogic.PRESET_NAMES.length);
            addChips(presets, "editor-chips-presets", names, state.preset + 1, index -> {
                pushUndo();
                state.preset = index - 1;
                buildPanel();
                afterChange();
            });
            if (state.preset >= 0) {
                addSlider(presets, "Intensité", state.presetIntensity,
                        0f, 1f, v -> state.presetIntensity = v);
            }
        }

        scroll.addView(list);
        panelBox.addView(scroll);
    }

    /** Courbe des tons interactive : 5 points glissables verticalement. */
    private final class CurveView extends View {
        CurveView() { super(EditorActivity.this); }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth(), h = getHeight();
            Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
            grid.setColor(0xFF2C2C34);
            grid.setStrokeWidth(dp(1));
            for (int i = 0; i <= 4; i++) {
                canvas.drawLine(w * i / 4f, 0, w * i / 4f, h, grid);
                canvas.drawLine(0, h * i / 4f, w, h * i / 4f, grid);
            }
            Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
            line.setColor(theme.accent);
            line.setStrokeWidth(dp(3));
            line.setStyle(Paint.Style.STROKE);
            android.graphics.Path path = new android.graphics.Path();
            int[] lut = curveLut();
            for (int x = 0; x <= 64; x++) {
                float px = w * x / 64f;
                float py = h - lut[x * 255 / 64] / 255f * h;
                if (x == 0) path.moveTo(px, py); else path.lineTo(px, py);
            }
            canvas.drawPath(path, line);
            Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
            dot.setColor(Color.WHITE);
            for (int i = 0; i < 5; i++) {
                canvas.drawCircle(w * i / 4f, h - state.curve[i] * h, dp(7), dot);
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                pushUndo();
            }
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN
                    || event.getActionMasked() == MotionEvent.ACTION_MOVE) {
                int index = Math.round(event.getX() / Math.max(1, getWidth()) * 4f);
                index = Math.max(0, Math.min(4, index));
                float value = 1f - event.getY() / Math.max(1, getHeight());
                float low = index == 0 ? 0f : state.curve[index - 1];
                float high = index == 4 ? 1f : state.curve[index + 1];
                state.curve[index] = Math.max(low, Math.min(high,
                        Math.max(0f, Math.min(1f, value))));
                dirty = true;
                invalidate();
                scheduleRender();
                return true;
            }
            if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                renderPreview();
                return true;
            }
            return super.onTouchEvent(event);
        }
    }

    private void buildFiltersPanel() {
        LinearLayout header = row();
        header.setPadding(dp(16), dp(10), dp(16), dp(2));
        TextView title = text("Filtres", 15, Color.WHITE, true);
        title.setLayoutParams(weight(1f));
        header.addView(title);
        TextView intensityLabel = text("Intensité", 12, 0xFF9A9AA6, false);
        header.addView(intensityLabel);
        SeekBar intensity = new SeekBar(this);
        tintSeek(intensity);
        intensity.setMax(100);
        intensity.setProgress(Math.round(state.filterIntensity * 100));
        intensity.setLayoutParams(new LinearLayout.LayoutParams(dp(130),
                LinearLayout.LayoutParams.WRAP_CONTENT));
        intensity.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!fromUser) return;
                state.filterIntensity = progress / 100f;
                dirty = true;
                scheduleRender();
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
                pushUndo();
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                renderPreview();
            }
        });
        header.addView(intensity);
        panelBox.addView(header);

        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scrollKeeper.register(scroll, "editor-filters");
        LinearLayout rowLayout = row();
        rowLayout.setPadding(dp(12), dp(8), dp(12), dp(12));
        float thumbRatio = Math.min(120f / previewSource.getWidth(),
                120f / previewSource.getHeight());
        Bitmap thumbSource = Bitmap.createScaledBitmap(previewSource,
                Math.max(1, Math.round(previewSource.getWidth() * thumbRatio)),
                Math.max(1, Math.round(previewSource.getHeight() * thumbRatio)),
                true);
        for (int i = 0; i < EditLogic.FILTER_NAMES.length; i++) {
            final int index = i;
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER);
            boolean selected = index == state.filter;
            card.setBackground(rounded(selected ? theme.accent : 0xFF1D1D24, 14));
            card.setPadding(dp(6), dp(6), dp(6), dp(6));
            android.widget.ImageView thumb = new android.widget.ImageView(this);
            thumb.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            Bitmap filtered = applyMatrix(thumbSource,
                    EditLogic.filterMatrix(index));
            thumb.setImageBitmap(filtered);
            card.addView(thumb, new LinearLayout.LayoutParams(dp(64), dp(64)));
            TextView label = text(EditLogic.FILTER_NAMES[i], 11,
                    selected ? Color.WHITE : 0xFFC9C9D1, selected);
            label.setGravity(Gravity.CENTER);
            label.setPadding(0, dp(5), 0, 0);
            card.addView(label);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            params.setMargins(0, 0, dp(8), 0);
            card.setLayoutParams(params);
            card.setOnClickListener(v -> {
                pushUndo();
                state.filter = index;
                buildPanel();
                afterChange();
            });
            rowLayout.addView(card);
        }
        scroll.addView(rowLayout);
        panelBox.addView(scroll);
    }

    private void buildMarkupPanel() {
        HorizontalScrollView toolsScroll = new HorizontalScrollView(this);
        toolsScroll.setHorizontalScrollBarEnabled(false);
        scrollKeeper.register(toolsScroll, "editor-tools");
        LinearLayout tools = row();
        tools.setPadding(dp(12), dp(10), dp(12), dp(4));
        // Icônes verre des outils d'annotation (0.7.2).
        int[] toolIcons = {IconView.BRUSH, IconView.SPARKLES,
                IconView.TEXT, IconView.SHAPES, IconView.SHAPES,
                IconView.MARKUP, IconView.MARKUP, IconView.EMOJI,
                IconView.BLUR, IconView.GRID};
        for (int i = 0; i < TOOL_LABELS.length; i++) {
            final int index = i;
            LinearLayout chip = row();
            chip.setGravity(android.view.Gravity.CENTER_VERTICAL);
            chip.addView(new IconView(this, toolIcons[i], Color.WHITE),
                    new LinearLayout.LayoutParams(dp(22), dp(22)));
            TextView chipLabel = text(TOOL_LABELS[i], 13,
                    i == tool ? Color.WHITE : 0xFFC9C9D1, i == tool);
            chipLabel.setPadding(dp(7), 0, 0, 0);
            chip.addView(chipLabel);
            chip.setBackground(rounded(i == tool ? theme.accent : 0xFF1D1D24, 18));
            chip.setPadding(dp(10), dp(6), dp(14), dp(6));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            params.setMargins(0, 0, dp(8), 0);
            chip.setLayoutParams(params);
            chip.setOnClickListener(v -> {
                tool = index;
                if (tool == TOOL_TEXT) askText(false);
                else if (tool == TOOL_EMOJI) askEmoji();
                buildPanel();
            });
            tools.addView(chip);
        }
        toolsScroll.addView(tools);
        panelBox.addView(toolsScroll);

        LinearLayout colors = row();
        colors.setPadding(dp(14), dp(8), dp(14), dp(4));
        for (int color : MARKUP_COLORS) {
            FrameLayout dot = new FrameLayout(this);
            android.graphics.drawable.GradientDrawable bg =
                    new android.graphics.drawable.GradientDrawable();
            bg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            bg.setColor(color);
            if (color == markupColor) bg.setStroke(dp(3), Color.WHITE);
            dot.setBackground(bg);
            LinearLayout.LayoutParams params =
                    new LinearLayout.LayoutParams(dp(30), dp(30));
            params.setMargins(0, 0, dp(8), 0);
            dot.setLayoutParams(params);
            dot.setOnClickListener(v -> {
                markupColor = color;
                buildPanel();
            });
            colors.addView(dot);
        }
        panelBox.addView(colors);

        LinearLayout widthRow = row();
        widthRow.setPadding(dp(16), dp(2), dp(16), dp(12));
        TextView widthLabel = text("Épaisseur", 13, Color.WHITE, false);
        widthRow.addView(widthLabel);
        SeekBar width = new SeekBar(this);
        tintSeek(width);
        width.setMax(100);
        width.setProgress(Math.round((markupWidth - 0.004f) / 0.04f * 100));
        width.setLayoutParams(weight(1f));
        width.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                markupWidth = 0.004f + progress / 100f * 0.04f;
            }

            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });
        widthRow.addView(width);
        panelBox.addView(widthRow);
    }

    private void askText(boolean emoji) {
        EditText input = new EditText(this);
        input.setHint(emoji ? "Emoji" : "Votre texte");
        input.setSingleLine(true);
        new NiceDialog.Builder(this)
                .setTitle(emoji ? "Emoji" : "Texte à placer")
                .setMessage("Touchez ensuite la photo pour le placer.")
                .setView(input)
                .setNegativeButton("Annuler", null)
                .setPositiveButton("Placer", (dialog, which) -> {
                    String value = input.getText().toString().trim();
                    if (!value.isEmpty()) pendingText = value;
                })
                .show();
    }

    private void askEmoji() {
        String[] emojis = {"😀", "😍", "😂", "🥳", "❤️", "🔥", "⭐", "👍",
                "🎉", "🌸", "🐶", "🐱", "🍕", "⚽", "🎵", "✨"};
        new NiceDialog.Builder(this)
                .setTitle("Emoji à placer")
                .setItems(emojis, (dialog, which) -> pendingText = emojis[which])
                .show();
    }

    // ---- Historique ----------------------------------------------------------

    private void pushUndo() {
        undoStack.add(state.copy());
        if (undoStack.size() > 60) undoStack.remove(0);
        redoStack.clear();
        dirty = true;
    }

    private void undo() {
        if (undoStack.isEmpty()) {
            return; // Rien à annuler : l'état des boutons le montre déjà.
        }
        redoStack.add(state.copy());
        state = undoStack.remove(undoStack.size() - 1);
        buildPanel();
        afterChange();
    }

    private void redo() {
        if (redoStack.isEmpty()) {
            return; // Rien à refaire : l'état des boutons le montre déjà.
        }
        undoStack.add(state.copy());
        state = redoStack.remove(redoStack.size() - 1);
        buildPanel();
        afterChange();
    }

    private void updateHistoryButtons() {
        if (undoButton != null) {
            undoButton.setAlpha(undoStack.isEmpty() ? 0.35f : 1f);
            redoButton.setAlpha(redoStack.isEmpty() ? 0.35f : 1f);
        }
        if (saveButton != null) saveButton.setAlpha(dirty ? 1f : 0.55f);
    }

    private void afterChange() {
        dirty = true;
        updateHistoryButtons();
        updateDimensions();
        renderPreview();
    }

    private void confirmClose() {
        if (!dirty) {
            finish();
            return;
        }
        new NiceDialog.Builder(this)
                .setTitle("Quitter sans enregistrer ?")
                .setMessage("Les modifications non enregistrées seront perdues.")
                .setNegativeButton("Continuer l'édition", null)
                .setPositiveButton("Quitter", (dialog, which) -> finish())
                .show();
    }

    @Override
    public void onBackPressed() {
        confirmClose();
    }

    @Override
    public void finish() {
        super.finish();
        try {
            if (Settings.Global.getFloat(getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f) {
                overridePendingTransition(android.R.anim.slide_in_left,
                        android.R.anim.slide_out_right);
            }
        } catch (Exception ignored) {
        }
    }

    // ---- Rendu ---------------------------------------------------------------

    private int transformedWidth() {
        if (previewSource == null) return 1;
        return state.rotation % 2 != 0
                ? previewSource.getHeight() : previewSource.getWidth();
    }

    private int transformedHeight() {
        if (previewSource == null) return 1;
        return state.rotation % 2 != 0
                ? previewSource.getWidth() : previewSource.getHeight();
    }

    private void scheduleRender() {
        if (pendingRender != null) handler.removeCallbacks(pendingRender);
        pendingRender = this::renderPreview;
        handler.postDelayed(pendingRender, 70);
    }

    private void renderPreview() {
        if (previewSource == null) return;
        Bitmap next;
        try {
            next = render(previewSource, tab == TAB_CROP);
        } catch (OutOfMemoryError | RuntimeException e) {
            return; // garder l'aperçu précédent plutôt que crasher
        }
        Bitmap old = rendered;
        rendered = next;
        if (old != null && old != next && old != previewSource) old.recycle();
        canvasView.invalidate();
    }

    @Override
    protected void onDestroy() {
        if (pendingRender != null) handler.removeCallbacks(pendingRender);
        if (rendered != null && rendered != previewSource) rendered.recycle();
        if (previewSource != null) previewSource.recycle();
        rendered = null;
        previewSource = null;
        super.onDestroy();
    }

    /**
     * Rend l'image éditée. cropPreview=true : image transformée non
     * recadrée (pour l'overlay de recadrage), sans annotations.
     */
    private Bitmap render(Bitmap source, boolean cropPreview) {
        Bitmap transformed = transform(source);
        Bitmap cropped = cropPreview ? transformed : cropBitmap(transformed);
        float[] effectiveAdjust = state.adjust.clone();
        if (state.preset >= 0) {
            float[] preset = LightCraftLogic.blendPreset(
                    state.preset, state.presetIntensity);
            for (int i = 0; i < effectiveAdjust.length && i < preset.length; i++) {
                effectiveAdjust[i] = Math.max(-1f, Math.min(1f,
                        effectiveAdjust[i] + preset[i]));
            }
        }
        float[] matrix = EditLogic.multiply(
                EditLogic.blendWithIdentity(
                        EditLogic.filterMatrix(state.filter), state.filterIntensity),
                EditLogic.adjustMatrix(effectiveAdjust));
        Bitmap colored = applyMatrix(cropped, matrix);
        Bitmap lightCraft = applyLightCraft(colored);
        Bitmap effected = applySpatialEffects(lightCraft, effectiveAdjust);
        if (!cropPreview && !state.annotations.isEmpty()) {
            if (effected == source || !effected.isMutable()) {
                effected = effected.copy(Bitmap.Config.ARGB_8888, true);
            }
            Canvas canvas = new Canvas(effected);
            for (Annotation annotation : state.annotations) {
                drawAnnotation(canvas, annotation, effected);
            }
        }
        if (effected == source) {
            effected = source.copy(Bitmap.Config.ARGB_8888, false);
        }
        // Libérer les intermédiaires (jamais la source, jamais le final).
        for (Bitmap step : new Bitmap[]{transformed, cropped, colored, lightCraft}) {
            if (step != null && step != source && step != effected
                    && !step.isRecycled()) {
                step.recycle();
            }
        }
        return effected;
    }

    /** Rotation 90°, retournements, redressement (canvas élargi). */
    private Bitmap transform(Bitmap source) {
        Matrix matrix = new Matrix();
        if (state.flipH) matrix.postScale(-1, 1);
        if (state.flipV) matrix.postScale(1, -1);
        if (state.rotation != 0) matrix.postRotate(state.rotation * 90f);
        Bitmap step = (state.flipH || state.flipV || state.rotation != 0)
                ? Bitmap.createBitmap(source, 0, 0, source.getWidth(),
                        source.getHeight(), matrix, true)
                : source;
        if (Math.abs(state.straighten) < 0.01f) {
            return step; // identité : pas de copie plein cadre inutile
        }
        double rad = Math.toRadians(Math.abs(state.straighten));
        int w = step.getWidth();
        int h = step.getHeight();
        int newW = (int) Math.ceil(w * Math.cos(rad) + h * Math.sin(rad));
        int newH = (int) Math.ceil(w * Math.sin(rad) + h * Math.cos(rad));
        Bitmap out = Bitmap.createBitmap(newW, newH, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        canvas.drawColor(Color.BLACK);
        canvas.translate(newW / 2f, newH / 2f);
        canvas.rotate(state.straighten);
        canvas.drawBitmap(step, -w / 2f, -h / 2f,
                new Paint(Paint.FILTER_BITMAP_FLAG));
        if (step != source) step.recycle();
        return out;
    }

    private Bitmap cropBitmap(Bitmap transformed) {
        float[] r = EditLogic.clampCrop(state.crop, 0.02f);
        int x = Math.round(r[0] * transformed.getWidth());
        int y = Math.round(r[1] * transformed.getHeight());
        int w = Math.max(1, Math.round((r[2] - r[0]) * transformed.getWidth()));
        int h = Math.max(1, Math.round((r[3] - r[1]) * transformed.getHeight()));
        x = Math.min(x, transformed.getWidth() - 1);
        y = Math.min(y, transformed.getHeight() - 1);
        w = Math.min(w, transformed.getWidth() - x);
        h = Math.min(h, transformed.getHeight() - y);
        if (x == 0 && y == 0 && w == transformed.getWidth()
                && h == transformed.getHeight()) {
            return transformed; // recadrage plein cadre : pas de copie
        }
        return Bitmap.createBitmap(transformed, x, y, w, h);
    }

    private Bitmap applyMatrix(Bitmap source, float[] matrixValues) {
        float[] identity = EditLogic.identity();
        boolean neutral = true;
        for (int i = 0; i < 20; i++) {
            if (Math.abs(matrixValues[i] - identity[i]) > 0.001f) {
                neutral = false;
                break;
            }
        }
        if (neutral) return source;
        Bitmap out = Bitmap.createBitmap(source.getWidth(), source.getHeight(),
                Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        ColorMatrix colorMatrix = new ColorMatrix();
        colorMatrix.set(matrixValues);
        paint.setColorFilter(new ColorMatrixColorFilter(colorMatrix));
        canvas.drawBitmap(source, 0, 0, paint);
        return out;
    }

    private int[] curveLut() {
        float[][] points = new float[5][2];
        for (int i = 0; i < 5; i++) {
            points[i][0] = i / 4f;
            points[i][1] = state.curve[i];
        }
        return LightCraftLogic.curveLut(points);
    }

    /**
     * Passe pixel retouche (courbe, mixeur, étalonnage, masque local).
     * Neutre partout = aucune copie, aucun coût. Aperçu échantillonné
     * comme avant ; rendu final pleine résolution en arrière-plan.
     */
    private Bitmap applyLightCraft(Bitmap source) {
        boolean curveActive = false;
        float[] identityCurve = {0f, 0.25f, 0.5f, 0.75f, 1f};
        for (int i = 0; i < 5; i++) {
            if (Math.abs(state.curve[i] - identityCurve[i]) > 0.001f) {
                curveActive = true;
            }
        }
        boolean mixerActive = false;
        for (float[] band : state.mixer) {
            for (float v : band) if (Math.abs(v) > 0.001f) mixerActive = true;
        }
        boolean gradingActive = false;
        for (float[] zone : state.grading) {
            if (zone[1] > 0.001f) gradingActive = true;
        }
        boolean maskActive = state.maskType != 0
                && Math.abs(state.maskExposure) > 0.001f
                && (state.maskType != 3
                || !BrushMaskLogic.isEmpty(state.brushStrokes));
        if (!curveActive && !mixerActive && !gradingActive && !maskActive) {
            return source;
        }
        int w = source.getWidth(), h = source.getHeight();
        int[] pixels = new int[w * h];
        source.getPixels(pixels, 0, w, 0, 0, w, h);
        int[] lut = curveActive ? curveLut() : null;
        float[] brushGrid = null;
        int brushGridW = 0, brushGridH = 0;
        if (maskActive && state.maskType == 3) {
            int[] gridSize = BrushMaskLogic.gridSizeFor(w, h);
            brushGridW = gridSize[0];
            brushGridH = gridSize[1];
            brushGrid = BrushMaskLogic.sampledWeights(brushGridW, brushGridH,
                    state.brushStrokes, w, h);
        }
        for (int y = 0; y < h; y++) {
            float ny = h <= 1 ? 0.5f : y / (float) (h - 1);
            for (int x = 0; x < w; x++) {
                int i = y * w + x;
                int pixel = pixels[i];
                int r = Color.red(pixel), g = Color.green(pixel), b = Color.blue(pixel);
                if (lut != null) {
                    r = lut[r]; g = lut[g]; b = lut[b];
                }
                if (mixerActive) {
                    int[] mixed = LightCraftLogic.applyMixerPixel(r, g, b, state.mixer);
                    r = mixed[0]; g = mixed[1]; b = mixed[2];
                }
                if (gradingActive) {
                    int[] graded = LightCraftLogic.applyGradingPixel(r, g, b, state.grading);
                    r = graded[0]; g = graded[1]; b = graded[2];
                }
                if (maskActive) {
                    float nx = w <= 1 ? 0.5f : x / (float) (w - 1);
                    float weight = state.maskType == 3
                            ? BrushMaskLogic.sampleWeight(brushGrid, brushGridW,
                                    brushGridH, nx, ny)
                            : state.maskType == 1
                            ? LightCraftLogic.radialMaskWeight(nx, ny, 0.5f, 0.5f,
                                    state.maskSize, state.maskFeather)
                            : LightCraftLogic.linearMaskWeight(nx, ny,
                                    state.maskAngle, state.maskSize,
                                    state.maskFeather);
                    int[] exposed = LightCraftLogic.applyLocalExposurePixel(
                            r, g, b, weight, state.maskExposure * 2f);
                    r = exposed[0]; g = exposed[1]; b = exposed[2];
                }
                pixels[i] = Color.argb(Color.alpha(pixel), r, g, b);
            }
        }
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        out.setPixels(pixels, 0, w, 0, 0, w, h);
        return out;
    }

    /** Netteté/clarté (convolution), flou, grain, vignettage. */
    private Bitmap applySpatialEffects(Bitmap source, float[] adjust) {
        Bitmap result = source;
        float sharp = adjust[EditLogic.ADJ_SHARPNESS]
                + adjust[EditLogic.ADJ_CLARITY] * 0.7f;
        if (Math.abs(sharp) > 0.02f) {
            Bitmap sharpened = convolve(result, sharp);
            if (result != source) result.recycle();
            result = sharpened;
        }
        float blur = adjust[EditLogic.ADJ_BLUR];
        if (blur > 0.02f) {
            int factor = Math.max(2, Math.round(2 + blur * 14));
            Bitmap small = Bitmap.createScaledBitmap(result,
                    Math.max(1, result.getWidth() / factor),
                    Math.max(1, result.getHeight() / factor), true);
            Bitmap back = Bitmap.createScaledBitmap(small,
                    result.getWidth(), result.getHeight(), true);
            small.recycle();
            if (result != source) result.recycle();
            result = back;
        }
        float grain = adjust[EditLogic.ADJ_GRAIN];
        float vignette = adjust[EditLogic.ADJ_VIGNETTE];
        if (grain > 0.02f || Math.abs(vignette) > 0.02f) {
            if (result == source) {
                result = source.copy(Bitmap.Config.ARGB_8888, true);
            }
            Canvas canvas = new Canvas(result);
            if (grain > 0.02f) {
                Random random = new Random(42);
                Paint paint = new Paint();
                int dots = Math.min(20_000, (int) (result.getWidth()
                        * result.getHeight() * 0.02f * grain));
                for (int i = 0; i < dots; i++) {
                    int gray = random.nextInt(256);
                    paint.setColor(Color.argb((int) (90 * grain), gray, gray, gray));
                    int x = random.nextInt(result.getWidth());
                    int y = random.nextInt(result.getHeight());
                    canvas.drawRect(x, y, x + 2, y + 2, paint);
                }
            }
            if (Math.abs(vignette) > 0.02f) {
                float cx = result.getWidth() / 2f;
                float cy = result.getHeight() / 2f;
                float radius = Math.max(cx, cy) * 1.25f;
                int edge = vignette > 0
                        ? Color.argb((int) (200 * vignette), 0, 0, 0)
                        : Color.argb((int) (200 * -vignette), 255, 255, 255);
                Paint paint = new Paint();
                paint.setShader(new RadialGradient(cx, cy, radius,
                        Color.TRANSPARENT, edge, Shader.TileMode.CLAMP));
                canvas.drawRect(0, 0, result.getWidth(), result.getHeight(), paint);
            }
        }
        return result;
    }

    /** Convolution netteté par bandes : jamais deux tableaux plein cadre. */
    private Bitmap convolve(Bitmap source, float amount) {
        int w = source.getWidth();
        int h = source.getHeight();
        Bitmap result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        if (w < 3 || h < 3) {
            Canvas canvas = new Canvas(result);
            canvas.drawBitmap(source, 0, 0, null);
            return result;
        }
        float center = 1f + 4f * amount;
        int strip = 256;
        int[] pixels = new int[w * (strip + 2)];
        int[] out = new int[w * strip];
        for (int top = 0; top < h; top += strip) {
            int rows = Math.min(strip, h - top);
            int srcTop = Math.max(0, top - 1);
            int srcRows = Math.min(h - srcTop, rows + (top == 0 ? 1 : 2));
            source.getPixels(pixels, 0, w, 0, srcTop, w, srcRows);
            for (int y = 0; y < rows; y++) {
                int globalY = top + y;
                int srcY = globalY - srcTop;
                for (int x = 0; x < w; x++) {
                    int i = srcY * w + x;
                    int centerPixel = pixels[i];
                    if (globalY == 0 || globalY == h - 1 || x == 0 || x == w - 1) {
                        out[y * w + x] = centerPixel;
                        continue;
                    }
                    int r = Math.round(Color.red(centerPixel) * center
                            - amount * (Color.red(pixels[i - w])
                                    + Color.red(pixels[i + w])
                                    + Color.red(pixels[i - 1])
                                    + Color.red(pixels[i + 1])));
                    int g = Math.round(Color.green(centerPixel) * center
                            - amount * (Color.green(pixels[i - w])
                                    + Color.green(pixels[i + w])
                                    + Color.green(pixels[i - 1])
                                    + Color.green(pixels[i + 1])));
                    int b = Math.round(Color.blue(centerPixel) * center
                            - amount * (Color.blue(pixels[i - w])
                                    + Color.blue(pixels[i + w])
                                    + Color.blue(pixels[i - 1])
                                    + Color.blue(pixels[i + 1])));
                    out[y * w + x] = Color.argb(Color.alpha(centerPixel),
                            clamp255(r), clamp255(g), clamp255(b));
                }
            }
            result.setPixels(out, 0, w, 0, top, w, rows);
        }
        return result;
    }

    private static int clamp255(int v) {
        return Math.max(0, Math.min(255, v));
    }

    // ---- Annotations -----------------------------------------------------------

    private void drawAnnotation(Canvas canvas, Annotation a, Bitmap base) {
        float w = base.getWidth();
        float h = base.getHeight();
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(a.color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(Math.max(1f, a.width * w));
        if (a.tool == TOOL_NEON) {
            paint.setShadowLayer(a.width * w * 2.2f, 0, 0, a.color);
        }
        if (a.points.isEmpty()) return;
        switch (a.tool) {
            case TOOL_DRAW:
            case TOOL_NEON: {
                Path path = new Path();
                path.moveTo(a.points.get(0)[0] * w, a.points.get(0)[1] * h);
                for (int i = 1; i < a.points.size(); i++) {
                    path.lineTo(a.points.get(i)[0] * w, a.points.get(i)[1] * h);
                }
                canvas.drawPath(path, paint);
                break;
            }
            case TOOL_RECT:
            case TOOL_CIRCLE:
            case TOOL_LINE:
            case TOOL_ARROW: {
                if (a.points.size() < 2) break;
                float x1 = a.points.get(0)[0] * w;
                float y1 = a.points.get(0)[1] * h;
                float x2 = a.points.get(a.points.size() - 1)[0] * w;
                float y2 = a.points.get(a.points.size() - 1)[1] * h;
                if (a.tool == TOOL_RECT) {
                    canvas.drawRect(Math.min(x1, x2), Math.min(y1, y2),
                            Math.max(x1, x2), Math.max(y1, y2), paint);
                } else if (a.tool == TOOL_CIRCLE) {
                    canvas.drawOval(new RectF(Math.min(x1, x2), Math.min(y1, y2),
                            Math.max(x1, x2), Math.max(y1, y2)), paint);
                } else {
                    canvas.drawLine(x1, y1, x2, y2, paint);
                    if (a.tool == TOOL_ARROW) {
                        double angle = Math.atan2(y2 - y1, x2 - x1);
                        float head = Math.max(14f, a.width * w * 3.2f);
                        for (double offset : new double[]{2.65, -2.65}) {
                            canvas.drawLine(x2, y2,
                                    x2 + (float) (head * Math.cos(angle + offset)),
                                    y2 + (float) (head * Math.sin(angle + offset)),
                                    paint);
                        }
                    }
                }
                break;
            }
            case TOOL_TEXT:
            case TOOL_EMOJI: {
                if (a.text == null) break;
                Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                textPaint.setColor(a.color);
                textPaint.setTextSize(Math.max(18f, a.width * w * 7f));
                textPaint.setTypeface(Fonts.bold(this));
                if (a.tool == TOOL_TEXT) {
                    textPaint.setShadowLayer(4f, 0, 2f, 0xAA000000);
                }
                canvas.drawText(a.text, a.points.get(0)[0] * w,
                        a.points.get(0)[1] * h, textPaint);
                break;
            }
            case TOOL_BLUR:
            case TOOL_PIXEL: {
                float radius = Math.max(10f, a.width * w * 3f);
                for (float[] point : a.points) {
                    int cx = Math.round(point[0] * w);
                    int cy = Math.round(point[1] * h);
                    int left = Math.max(0, (int) (cx - radius));
                    int top = Math.max(0, (int) (cy - radius));
                    int right = Math.min(base.getWidth(), (int) (cx + radius));
                    int bottom = Math.min(base.getHeight(), (int) (cy + radius));
                    if (right - left < 4 || bottom - top < 4) continue;
                    Bitmap patch = Bitmap.createBitmap(base, left, top,
                            right - left, bottom - top);
                    int factor = a.tool == TOOL_PIXEL ? 10 : 6;
                    Bitmap small = Bitmap.createScaledBitmap(patch,
                            Math.max(1, patch.getWidth() / factor),
                            Math.max(1, patch.getHeight() / factor), true);
                    Bitmap back = Bitmap.createScaledBitmap(small,
                            patch.getWidth(), patch.getHeight(),
                            a.tool == TOOL_BLUR);
                    canvas.save();
                    Path clip = new Path();
                    clip.addCircle(cx, cy, radius, Path.Direction.CW);
                    canvas.clipPath(clip);
                    canvas.drawBitmap(back, left, top,
                            new Paint(Paint.FILTER_BITMAP_FLAG));
                    canvas.restore();
                    patch.recycle();
                    small.recycle();
                    back.recycle();
                }
                break;
            }
            default:
                break;
        }
    }

    // ---- Enregistrement -----------------------------------------------------------

    private void chooseSaveMode() {
        VaultStore vault = new VaultStore(this);
        if (vault.isVaultItem(item)) {
            new NiceDialog.Builder(this)
                    .setTitle("Photo du coffre")
                    .setMessage("Pour ne pas faire sortir cette photo du "
                            + "coffre, l'enregistrement dans la galerie est "
                            + "bloqué. Restaurez-la d'abord si vous voulez "
                            + "l'éditer puis la remettre au coffre.")
                    .setPositiveButton("OK", null).show();
            return;
        }
        if (MediaHolder.trashed) {
            new NiceDialog.Builder(this)
                    .setTitle("Photo à la corbeille")
                    .setMessage("Restaurez d'abord ce média pour l'éditer.")
                    .setPositiveButton("OK", null).show();
            return;
        }
        if (previewSource == null) return;
        new NiceDialog.Builder(this)
                .setTitle("Enregistrer")
                .setItems(new String[]{
                        "Enregistrer une copie (recommandé)",
                        "Remplacer l'original"}, (dialog, which) -> {
                    if (which == 0) {
                        save(false);
                    } else if (item.mimeType != null
                            && !item.mimeType.equals("image/jpeg")
                            && !item.mimeType.equals("image/jpg")) {
                        new NiceDialog.Builder(this)
                                .setTitle("Remplacement impossible")
                                .setMessage("Le remplacement ne concerne que "
                                        + "les photos JPEG, pour ne pas "
                                        + "convertir silencieusement ce "
                                        + "format. Enregistrer une copie "
                                        + "à la place ?")
                                .setNegativeButton("Non", null)
                                .setPositiveButton("Enregistrer une copie",
                                        (d, w) -> save(false))
                                .show();
                    } else if (item.width > 8000 || item.height > 8000
                            || (long) item.width * item.height > 16_000_000L) {
                        // Le rendu est plafonné en mémoire : remplacer
                        // réduirait la résolution de façon irréversible.
                        new NiceDialog.Builder(this)
                                .setTitle("Photo très haute résolution")
                                .setMessage("Cette photo dépasse la taille "
                                        + "que l'éditeur peut rendre sans "
                                        + "la réduire. Remplacer "
                                        + "l'original la réduirait "
                                        + "définitivement : seul "
                                        + "l'enregistrement en copie est "
                                        + "proposé.")
                                .setNegativeButton("Non", null)
                                .setPositiveButton("Enregistrer une copie",
                                        (d, w) -> save(false))
                                .show();
                    } else {
                        new NiceDialog.Builder(this)
                                .setTitle("Remplacer l'original ?")
                                .setMessage("« " + item.name + " » sera écrasé "
                                        + "par la version modifiée. Si Android "
                                        + "refuse l'écriture, une copie sera "
                                        + "proposée à la place.")
                                .setNegativeButton("Annuler", null)
                                .setPositiveButton("Remplacer",
                                        (d, w) -> save(true))
                                .show();
                    }
                })
                .show();
    }

    private void save(boolean replace) {
        NiceDialog progress = NiceDialog.showProgress(this, "Enregistrer",
                "Enregistrement pleine résolution…");
        new Thread(() -> {
          try {
            Bitmap full = ThumbLoader.decodeSampled(this, item.uri, 8000, 8000, false,
                    64_000_000L);
            String result;
            boolean success = false;
            if (full == null) {
                result = "Impossible de relire la photo en pleine résolution";
            } else {
                Bitmap edited;
                try {
                    edited = render(full, false);
                } catch (OutOfMemoryError oom) {
                    // Repli résolution moitié plutôt qu'un thread mort.
                    full.recycle();
                    full = ThumbLoader.decodeSampled(this, item.uri, 4000, 4000, false,
                            32_000_000L);
                    if (full == null) {
                        runOnUiThread(() -> {
                            progress.dismiss();
                            NiceDialog.feedback(this,
                                    "Échec : mémoire insuffisante pour cette photo");
                        });
                        return;
                    }
                    try {
                        edited = render(full, false);
                    } catch (OutOfMemoryError oom2) {
                        full.recycle();
                        runOnUiThread(() -> {
                            progress.dismiss();
                            NiceDialog.feedback(this,
                                    "Échec : mémoire insuffisante pour cette photo");
                        });
                        return;
                    }
                }
                if (replace) {
                    success = MediaOps.replaceOriginal(this, item, edited);
                    result = success
                            ? "Original remplacé"
                            : "Android a refusé d'écraser l'original";
                    if (!success) {
                        edited.recycle();
                        full.recycle();
                        runOnUiThread(() -> {
                            progress.dismiss();
                            new NiceDialog.Builder(this)
                                    .setTitle("Remplacement refusé")
                                    .setMessage("Android ne permet pas d'écraser "
                                            + "cette photo (elle vient d'une "
                                            + "autre application). Enregistrer "
                                            + "une copie à la place ?")
                                    .setNegativeButton("Non", null)
                                    .setPositiveButton("Enregistrer une copie",
                                            (d, w) -> save(false))
                                    .show();
                        });
                        return;
                    }
                } else {
                    Uri created = MediaOps.saveEditedCopy(this, item, edited,
                            EditLogic.editedName(item.name));
                    success = created != null;
                    result = success
                            ? "Copie enregistrée dans " + item.bucketName
                            : "Échec de l'enregistrement de la copie";
                }
                edited.recycle();
                full.recycle();
                if (success) ThumbLoader.get(this).invalidate(item.uri);
            }
            final String message = result;
            final boolean ok = success;
            runOnUiThread(() -> {
                progress.dismiss();
                // Succès : retour à la visionneuse. Échec : encadré.
                NiceDialog.feedback(this, message);
                if (ok) {
                    dirty = false;
                    finish();
                }
            });
          } catch (Throwable e) {
            // Jamais de thread mort silencieux ni de crash à l'enregistrement.
            runOnUiThread(() -> {
                progress.dismiss();
                NiceDialog.feedback(this,
                        "Échec de l'enregistrement de cette photo");
            });
          }
        }).start();
    }

    // ---- Canvas d'édition -----------------------------------------------------------

    private final class EditCanvas extends View {
        private RectF imageRect = new RectF();
        private Annotation currentAnnotation;
        private int dragMode = 0; // 0 rien, 1 déplacer, 2..5 coins
        private float lastX;
        private float lastY;

        EditCanvas() {
            super(EditorActivity.this);
            setBackgroundColor(Color.BLACK);
        }

        private Bitmap displayed() {
            return comparing ? previewSource : rendered;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            Bitmap bitmap = displayed();
            if (bitmap == null) {
                Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
                paint.setColor(0xFF9A9AA6);
                paint.setTextSize(dp(15));
                paint.setTextAlign(Paint.Align.CENTER);
                canvas.drawText("Chargement…", getWidth() / 2f, getHeight() / 2f, paint);
                return;
            }
            float scale = Math.min((float) getWidth() / bitmap.getWidth(),
                    (float) getHeight() / bitmap.getHeight());
            float w = bitmap.getWidth() * scale;
            float h = bitmap.getHeight() * scale;
            imageRect.set((getWidth() - w) / 2f, (getHeight() - h) / 2f,
                    (getWidth() + w) / 2f, (getHeight() + h) / 2f);
            canvas.drawBitmap(bitmap, null, imageRect,
                    new Paint(Paint.FILTER_BITMAP_FLAG));
            if (tab == TAB_CROP && !comparing) drawCropOverlay(canvas);
            if (tab == TAB_ADJUST && state.maskType == 3 && !comparing) {
                drawBrushVeil(canvas);
            }
            if (tab == TAB_MARKUP && currentAnnotation != null && rendered != null) {
                // Aperçu de l'annotation en cours, à l'échelle de l'écran.
                canvas.save();
                canvas.translate(imageRect.left, imageRect.top);
                canvas.scale(imageRect.width() / rendered.getWidth(),
                        imageRect.height() / rendered.getHeight());
                drawAnnotation(canvas, currentAnnotation, rendered);
                canvas.restore();
            }
        }

        private void drawBrushVeil(Canvas canvas) {
            List<BrushMaskLogic.Stroke> strokes =
                    new ArrayList<>(state.brushStrokes);
            if (currentBrushStamps != null && !currentBrushStamps.isEmpty()) {
                strokes.add(new BrushMaskLogic.Stroke(currentBrushStamps,
                        brushErase, 1f));
            }
            if (strokes.isEmpty()) return;
            int gw = 96;
            int gh = Math.max(1, Math.round(96f * imageRect.height()
                    / Math.max(1f, imageRect.width())));
            float[] grid = BrushMaskLogic.sampledWeights(gw, gh, strokes,
                    Math.round(imageRect.width()), Math.round(imageRect.height()));
            Paint veil = new Paint();
            veil.setColor(0xFFFF3B5C);
            float cellW = imageRect.width() / gw;
            float cellH = imageRect.height() / gh;
            for (int y = 0; y < gh; y++) {
                for (int x = 0; x < gw; x++) {
                    int alpha = BrushMaskLogic.overlayAlpha(grid[y * gw + x]);
                    if (alpha <= 0) continue;
                    veil.setAlpha(alpha);
                    canvas.drawRect(imageRect.left + x * cellW,
                            imageRect.top + y * cellH,
                            imageRect.left + (x + 1) * cellW + 1,
                            imageRect.top + (y + 1) * cellH + 1, veil);
                }
            }
        }

        private void drawCropOverlay(Canvas canvas) {
            float left = imageRect.left + state.crop[0] * imageRect.width();
            float top = imageRect.top + state.crop[1] * imageRect.height();
            float right = imageRect.left + state.crop[2] * imageRect.width();
            float bottom = imageRect.top + state.crop[3] * imageRect.height();
            Paint dim = new Paint();
            dim.setColor(0x99000000);
            canvas.drawRect(imageRect.left, imageRect.top, imageRect.right, top, dim);
            canvas.drawRect(imageRect.left, bottom, imageRect.right,
                    imageRect.bottom, dim);
            canvas.drawRect(imageRect.left, top, left, bottom, dim);
            canvas.drawRect(right, top, imageRect.right, bottom, dim);
            Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
            line.setColor(Color.WHITE);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(dp(2));
            canvas.drawRect(left, top, right, bottom, line);
            line.setStrokeWidth(1f);
            line.setColor(0xAAFFFFFF);
            for (int i = 1; i <= 2; i++) {
                float x = left + (right - left) * i / 3f;
                float y = top + (bottom - top) * i / 3f;
                canvas.drawLine(x, top, x, bottom, line);
                canvas.drawLine(left, y, right, y, line);
            }
            // Poignées d'angle épaisses, comme la capture.
            Paint handle = new Paint(Paint.ANTI_ALIAS_FLAG);
            handle.setColor(Color.WHITE);
            handle.setStrokeWidth(dp(4));
            handle.setStrokeCap(Paint.Cap.ROUND);
            float len = dp(22);
            canvas.drawLine(left, top, left + len, top, handle);
            canvas.drawLine(left, top, left, top + len, handle);
            canvas.drawLine(right, top, right - len, top, handle);
            canvas.drawLine(right, top, right, top + len, handle);
            canvas.drawLine(left, bottom, left + len, bottom, handle);
            canvas.drawLine(left, bottom, left, bottom - len, handle);
            canvas.drawLine(right, bottom, right - len, bottom, handle);
            canvas.drawLine(right, bottom, right, bottom - len, handle);
        }

        private float[] toNormalized(float x, float y) {
            float nx = (x - imageRect.left) / Math.max(1f, imageRect.width());
            float ny = (y - imageRect.top) / Math.max(1f, imageRect.height());
            return new float[]{EditLogic.clamp(nx, 0f, 1f),
                    EditLogic.clamp(ny, 0f, 1f)};
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (rendered == null) return true;
            float x = event.getX();
            float y = event.getY();
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    lastX = x;
                    lastY = y;
                    if (tab == TAB_CROP) {
                        dragMode = cropDragMode(x, y);
                        if (dragMode != 0) pushUndo();
                    } else if (tab == TAB_MARKUP) {
                        startAnnotation(x, y);
                    } else if (tab == TAB_ADJUST && state.maskType == 3) {
                        pushUndo();
                        currentBrushStamps = new ArrayList<>();
                        lastBrushPoint = toNormalized(x, y);
                        currentBrushStamps.add(new BrushMaskLogic.Stamp(
                                lastBrushPoint[0], lastBrushPoint[1],
                                brushRadius, brushFeather));
                        invalidate();
                    }
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (tab == TAB_CROP && dragMode != 0) {
                        moveCrop(x - lastX, y - lastY);
                        invalidate();
                    } else if (tab == TAB_ADJUST && state.maskType == 3
                            && currentBrushStamps != null) {
                        float[] point = toNormalized(x, y);
                        int aspectW = rendered != null ? rendered.getWidth() : 1;
                        int aspectH = rendered != null ? rendered.getHeight() : 1;
                        currentBrushStamps.addAll(
                                BrushMaskLogic.stampsAlongSegment(
                                        lastBrushPoint[0], lastBrushPoint[1],
                                        point[0], point[1], brushRadius,
                                        brushFeather, aspectW, aspectH));
                        lastBrushPoint = point;
                        invalidate();
                    } else if (tab == TAB_MARKUP && currentAnnotation != null) {
                        float[] point = toNormalized(x, y);
                        if (tool == TOOL_DRAW || tool == TOOL_NEON
                                || tool == TOOL_BLUR || tool == TOOL_PIXEL) {
                            currentAnnotation.points.add(point);
                        } else if (currentAnnotation.points.size() >= 2) {
                            currentAnnotation.points.set(1, point);
                        }
                        invalidate();
                    }
                    lastX = x;
                    lastY = y;
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (tab == TAB_CROP && dragMode != 0) {
                        dragMode = 0;
                        updateDimensions();
                        renderPreview();
                    } else if (tab == TAB_ADJUST && state.maskType == 3
                            && currentBrushStamps != null) {
                        if (!currentBrushStamps.isEmpty()
                                && state.brushStrokes.size()
                                < BrushMaskLogic.MAX_STROKES
                                && BrushMaskLogic.totalStamps(state.brushStrokes)
                                + currentBrushStamps.size()
                                <= BrushMaskLogic.MAX_STAMPS_TOTAL) {
                            state.brushStrokes.add(new BrushMaskLogic.Stroke(
                                    currentBrushStamps, brushErase, 1f));
                        }
                        currentBrushStamps = null;
                        lastBrushPoint = null;
                        dirty = true;
                        renderPreview();
                    } else if (tab == TAB_MARKUP && currentAnnotation != null) {
                        state.annotations.add(currentAnnotation);
                        currentAnnotation = null;
                        dirty = true;
                        renderPreview();
                    }
                    break;
                default:
                    break;
            }
            return true;
        }

        private int cropDragMode(float x, float y) {
            float left = imageRect.left + state.crop[0] * imageRect.width();
            float top = imageRect.top + state.crop[1] * imageRect.height();
            float right = imageRect.left + state.crop[2] * imageRect.width();
            float bottom = imageRect.top + state.crop[3] * imageRect.height();
            float tol = dp(34);
            if (Math.abs(x - left) < tol && Math.abs(y - top) < tol) return 2;
            if (Math.abs(x - right) < tol && Math.abs(y - top) < tol) return 3;
            if (Math.abs(x - left) < tol && Math.abs(y - bottom) < tol) return 4;
            if (Math.abs(x - right) < tol && Math.abs(y - bottom) < tol) return 5;
            if (x > left && x < right && y > top && y < bottom) return 1;
            return 0;
        }

        private void moveCrop(float dxPx, float dyPx) {
            float dx = dxPx / Math.max(1f, imageRect.width());
            float dy = dyPx / Math.max(1f, imageRect.height());
            float[] r = state.crop.clone();
            float ratio = EditLogic.resolveRatio(state.cropRatioIndex,
                    transformedWidth() / (float) transformedHeight(),
                    getResources().getDisplayMetrics().widthPixels
                            / (float) getResources().getDisplayMetrics().heightPixels);
            if (dragMode == 1) {
                float w = r[2] - r[0];
                float h = r[3] - r[1];
                r[0] = EditLogic.clamp(r[0] + dx, 0f, 1f - w);
                r[1] = EditLogic.clamp(r[1] + dy, 0f, 1f - h);
                r[2] = r[0] + w;
                r[3] = r[1] + h;
            } else {
                if (dragMode == 2 || dragMode == 4) r[0] += dx;
                if (dragMode == 3 || dragMode == 5) r[2] += dx;
                if (dragMode == 2 || dragMode == 3) r[1] += dy;
                if (dragMode == 4 || dragMode == 5) r[3] += dy;
                r = EditLogic.clampCrop(r, 0.05f);
                if (ratio > 0) {
                    // Hauteur déduite du ratio (en pixels image).
                    float widthPx = (r[2] - r[0]) * transformedWidth();
                    float heightFrac = (widthPx / ratio) / transformedHeight();
                    if (dragMode == 2 || dragMode == 3) {
                        r[1] = r[3] - heightFrac;
                    } else {
                        r[3] = r[1] + heightFrac;
                    }
                    r = EditLogic.clampCrop(r, 0.05f);
                }
            }
            state.crop = r;
            dirty = true;
            updateDimensions();
        }

        private void startAnnotation(float x, float y) {
            pushUndo();
            float[] point = toNormalized(x, y);
            Annotation annotation = new Annotation();
            annotation.tool = tool;
            annotation.color = markupColor;
            annotation.width = markupWidth;
            annotation.points.add(point);
            if (tool == TOOL_TEXT || tool == TOOL_EMOJI) {
                if (pendingText == null) {
                    undoStack.remove(undoStack.size() - 1);
                    // L'encadré de choix s'ouvre juste après, pas d'encart.
                    if (tool == TOOL_TEXT) askText(false);
                    else askEmoji();
                    return;
                }
                annotation.text = pendingText;
                state.annotations.add(annotation);
                dirty = true;
                renderPreview();
                return;
            }
            if (tool == TOOL_RECT || tool == TOOL_CIRCLE
                    || tool == TOOL_LINE || tool == TOOL_ARROW) {
                annotation.points.add(point.clone());
            }
            currentAnnotation = annotation;
        }
    }

    /** Règle graduée de redressement, -45° à +45°, glisser pour régler. */
    private final class RulerView extends View {
        private float lastX;
        private boolean pushed;

        RulerView() {
            super(EditorActivity.this);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setStrokeCap(Paint.Cap.ROUND);
            float centerX = getWidth() / 2f;
            float pxPerDegree = dp(7);
            for (int degree = -45; degree <= 45; degree++) {
                float x = centerX + (degree - state.straighten) * pxPerDegree;
                if (x < 0 || x > getWidth()) continue;
                boolean major = degree % 15 == 0;
                boolean medium = degree % 5 == 0;
                paint.setColor(degree == 0 ? theme.accent : 0xFF8E8E98);
                paint.setStrokeWidth(major ? dp(2) : 1.5f);
                float height = major ? dp(20) : medium ? dp(14) : dp(8);
                canvas.drawLine(x, getHeight() / 2f - height / 2f,
                        x, getHeight() / 2f + height / 2f, paint);
            }
            paint.setColor(theme.accent);
            paint.setStrokeWidth(dp(3));
            canvas.drawLine(centerX, dp(4), centerX, getHeight() - dp(4), paint);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    lastX = event.getX();
                    pushed = false;
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (!pushed) {
                        pushUndo();
                        pushed = true;
                    }
                    float deltaDegrees = (lastX - event.getX()) / dp(7);
                    state.straighten = EditLogic.clamp(
                            state.straighten + deltaDegrees, -45f, 45f);
                    if (Math.abs(state.straighten) < 0.4f) state.straighten = 0f;
                    lastX = event.getX();
                    if (angleView != null) {
                        angleView.setText(formatAngle(state.straighten));
                    }
                    dirty = true;
                    invalidate();
                    scheduleRender();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    renderPreview();
                    break;
                default:
                    break;
            }
            return true;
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

    private android.graphics.drawable.GradientDrawable rounded(int color, int radiusDp) {
        android.graphics.drawable.GradientDrawable drawable =
                new android.graphics.drawable.GradientDrawable();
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
