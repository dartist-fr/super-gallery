package fr.dartist.supergallery;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Collages photo (0.5.0) : 2 à 9 photos, grilles, ratios, bordures,
 * échange par deux touches, enregistrement dans l'album de la
 * première photo. Aperçu échantillonné, export séquentiel (une
 * photo en mémoire à la fois en plus du canevas).
 * 0.7.3 : aperçu compact borné, insets système, zoom par pincement
 * et déplacement au doigt dans chaque case (double tap = zoom ou
 * retour plein cadre), export fidèle au zoom de chaque case.
 */
public class CollageActivity extends Activity {
    private Theme theme;
    private List<MediaItem> photos = new ArrayList<>();
    private Bitmap[] previews;
    private CollageLogic.Layout layout;
    private int ratioIndex = 0;
    private int borderColorIndex = 0;
    private float borderFraction = CollageLogic.DEFAULT_BORDER_FRACTION;
    private int[] order;
    private int tappedCell = -1;
    /** Zoom/centre par photo {zoom, centreX, centreY} (suit la photo). */
    private float[][] transforms;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean saving = false;

    private CollageView collageView;
    private LinearLayout layoutsRow;
    private TextView statusView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Store store = new Store(this);
        theme = Theme.from(this, store);
        photos = new ArrayList<>(MediaHolder.collageItems);
        if (!CollageLogic.isValidCount(photos.size())) {
            finish();
            return;
        }
        layout = CollageLogic.defaultLayout(photos.size());
        order = CollageLogic.identityOrder(photos.size());
        previews = new Bitmap[photos.size()];
        transforms = new float[photos.size()][];
        for (int i = 0; i < transforms.length; i++) {
            transforms[i] = new float[]{1f, 0.5f, 0.5f};
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.background);
        // Insets système (0.7.3) : sans eux, l'en-tête et le bouton
        // Enregistrer chevauchaient l'heure et la barre de statut
        // (capture du 2027-01-01), comme le sticker en 0.6.2.
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(0, insets.getSystemWindowInsetTop(), 0,
                    insets.getSystemWindowInsetBottom());
            return insets;
        });
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
        }

        LinearLayout header = row();
        header.setPadding(dp(8), dp(10), dp(16), dp(4));
        TextView back = text("‹", 30, theme.text, false);
        back.setPadding(dp(10), 0, dp(10), 0);
        back.setOnClickListener(v -> finish());
        header.addView(back);
        TextView title = text("Collage · " + photos.size() + " photos",
                18, theme.text, true);
        title.setLayoutParams(weight(1f));
        header.addView(title);
        Button save = new Button(this);
        save.setText("Enregistrer");
        save.setAllCaps(false);
        save.setTextColor(theme.onAccent);
        save.setBackground(rounded(theme.accent, 22));
        save.setPadding(dp(18), dp(6), dp(18), dp(6));
        save.setOnClickListener(v -> saveCollage(save));
        header.addView(save);
        root.addView(header);

        collageView = new CollageView();
        // Aperçu compact (0.7.3) : hauteur bornée, le collage est
        // centré dedans au ratio choisi, les contrôles prennent le
        // reste de l'écran au lieu d'être écrasés en bas.
        android.util.DisplayMetrics metrics =
                getResources().getDisplayMetrics();
        int previewHeight = CollageLogic.previewBoxHeightPx(
                metrics.widthPixels, metrics.heightPixels);
        LinearLayout.LayoutParams viewParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, previewHeight);
        viewParams.setMargins(dp(14), dp(8), dp(14), dp(8));
        root.addView(collageView, viewParams);

        statusView = text("Pincez une photo pour zoomer, glissez pour la déplacer.\nTouchez deux cases pour échanger leurs photos.",
                12, theme.muted, false);
        statusView.setGravity(Gravity.CENTER);
        statusView.setPadding(dp(16), 0, dp(16), dp(4));
        root.addView(statusView);

        ScrollView scroll = new ScrollView(this);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(14), dp(4), dp(14), dp(18));

        panel.addView(label("Grille"));
        HorizontalScrollView layoutsScroll = new HorizontalScrollView(this);
        layoutsScroll.setHorizontalScrollBarEnabled(false);
        layoutsRow = row();
        layoutsScroll.addView(layoutsRow);
        panel.addView(layoutsScroll);
        buildLayoutChips();

        panel.addView(label("Format"));
        HorizontalScrollView ratioScroll = new HorizontalScrollView(this);
        ratioScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout ratioRow = row();
        for (int i = 0; i < CollageLogic.RATIO_LABELS.length; i++) {
            final int index = i;
            TextView chip = chip(CollageLogic.RATIO_LABELS[i], index == ratioIndex);
            chip.setOnClickListener(v -> {
                ratioIndex = index;
                rebuildPanelChips(ratioRow, CollageLogic.RATIO_LABELS, ratioIndex);
                collageView.invalidate();
            });
            ratioRow.addView(chip);
        }
        ratioScroll.addView(ratioRow);
        panel.addView(ratioScroll);

        panel.addView(label("Couleur de bordure"));
        HorizontalScrollView colorScroll = new HorizontalScrollView(this);
        colorScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout colorRow = row();
        for (int i = 0; i < CollageLogic.BORDER_COLORS.length; i++) {
            final int index = i;
            TextView chip = chip(CollageLogic.BORDER_COLOR_NAMES[i],
                    index == borderColorIndex);
            chip.setOnClickListener(v -> {
                borderColorIndex = index;
                rebuildPanelChips(colorRow, CollageLogic.BORDER_COLOR_NAMES,
                        borderColorIndex);
                collageView.invalidate();
            });
            colorRow.addView(chip);
        }
        colorScroll.addView(colorRow);
        panel.addView(colorScroll);

        panel.addView(label("Épaisseur de bordure"));
        SeekBar border = new SeekBar(this);
        border.setMax(100);
        border.setProgress(Math.round(borderFraction
                / CollageLogic.MAX_BORDER_FRACTION * 100));
        border.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!fromUser) return;
                borderFraction = progress / 100f
                        * CollageLogic.MAX_BORDER_FRACTION;
                collageView.invalidate();
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });
        panel.addView(border);

        scroll.addView(panel);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);

        new Thread(() -> {
            for (int i = 0; i < photos.size(); i++) {
                previews[i] = ThumbLoader.decodeSampled(this, photos.get(i).uri,
                        1000, 1000, false, PerfLogic.NEIGHBOR_MAX_BYTES);
                runOnUiThread(() -> collageView.invalidate());
            }
        }).start();
    }

    private void buildLayoutChips() {
        layoutsRow.removeAllViews();
        for (CollageLogic.Layout candidate : CollageLogic.layoutsFor(photos.size())) {
            TextView chip = chip(candidate.label,
                    layout != null && candidate.id.equals(layout.id));
            chip.setOnClickListener(v -> {
                layout = candidate;
                tappedCell = -1;
                buildLayoutChips();
                collageView.invalidate();
            });
            layoutsRow.addView(chip);
        }
    }

    private void rebuildPanelChips(LinearLayout rowLayout, String[] labels,
                                   int selected) {
        for (int i = 0; i < rowLayout.getChildCount(); i++) {
            View child = rowLayout.getChildAt(i);
            if (child instanceof TextView) {
                styleChip((TextView) child, i == selected);
            }
        }
    }

    private void saveCollage(Button saveButton) {
        if (saving) return;
        saving = true;
        saveButton.setEnabled(false);
        statusView.setText("Création du collage…");
        new Thread(() -> {
            Bitmap canvasBitmap = null;
            boolean ok = false;
            try {
                int[] size = CollageLogic.exportSize(
                        CollageLogic.ratioAt(ratioIndex),
                        CollageLogic.DEFAULT_EXPORT_LONG_EDGE);
                canvasBitmap = Bitmap.createBitmap(size[0], size[1],
                        Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(canvasBitmap);
                canvas.drawColor(CollageLogic.BORDER_COLORS[borderColorIndex]);
                int borderPx = CollageLogic.borderPx(borderFraction,
                        size[0], size[1]);
                int[][] rects = CollageLogic.cellRects(layout, size[0], size[1],
                        borderPx);
                Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
                for (int cell = 0; cell < rects.length && cell < order.length;
                     cell++) {
                    MediaItem photo = photos.get(order[cell]);
                    int[] r = rects[cell];
                    Bitmap bitmap = ThumbLoader.decodeSampled(this, photo.uri,
                            Math.max(r[2], 1) * 2, Math.max(r[3], 1) * 2,
                            false, 64L * 1024 * 1024);
                    if (bitmap == null) continue;
                    float[] t = transforms[order[cell]];
                    int[] src = CollageLogic.transformedSourceRect(
                            bitmap.getWidth(), bitmap.getHeight(),
                            r[2], r[3], t[0], t[1], t[2]);
                    canvas.drawBitmap(bitmap,
                            new Rect(src[0], src[1], src[0] + src[2],
                                    src[1] + src[3]),
                            new Rect(r[0], r[1], r[0] + r[2], r[1] + r[3]),
                            paint);
                    bitmap.recycle();
                }
                ok = MediaOps.saveEditedCopy(this, photos.get(0), canvasBitmap,
                        CollageLogic.displayName(photos.size())) != null;
            } catch (OutOfMemoryError | RuntimeException ignored) {
                ok = false;
            } finally {
                if (canvasBitmap != null) canvasBitmap.recycle();
            }
            boolean done = ok;
            runOnUiThread(() -> {
                saving = false;
                saveButton.setEnabled(true);
                if (done) {
                    statusView.setText("Collage enregistré dans l'album de la "
                            + "première photo.");
                    new NiceDialog.Builder(this)
                            .setTitle("Collage enregistré")
                            .setMessage("Il est dans l'album de la première photo.")
                            .setPositiveButton("OK", (d, w) -> finish())
                            .show();
                } else {
                    statusView.setText("Enregistrement impossible, réessayez.");
                }
            });
        }).start();
    }

    private final class CollageView extends View {
        private RectF canvasRect = new RectF();

        // État du geste en cours (0.7.3) : tap différé (échange),
        // double tap (zoom), glisser (déplacement), pincement (zoom).
        private int gestureCell = -1;
        private float downX;
        private float downY;
        private long downTime;
        private float lastX;
        private float lastY;
        private boolean moved;
        private boolean pinching;
        private float pinchStartDist;
        private float[] pinchStartTransform;
        private RectF gestureCellRect = new RectF();
        private Runnable pendingTap;
        private int pendingTapCell = -1;

        CollageView() {
            super(CollageActivity.this);
        }

        private int[][] currentRects() {
            int cw = Math.round(canvasRect.width());
            int ch = Math.round(canvasRect.height());
            int borderPx = CollageLogic.borderPx(borderFraction, cw, ch);
            return CollageLogic.cellRects(layout, cw, ch, borderPx);
        }

        private RectF cellDest(int[] r) {
            return new RectF(canvasRect.left + r[0], canvasRect.top + r[1],
                    canvasRect.left + r[0] + r[2],
                    canvasRect.top + r[1] + r[3]);
        }

        private int cellAtPoint(float x, float y) {
            int cw = Math.round(canvasRect.width());
            int ch = Math.round(canvasRect.height());
            int borderPx = CollageLogic.borderPx(borderFraction, cw, ch);
            return CollageLogic.cellAt(layout, cw, ch, borderPx, borderPx,
                    Math.round(x - canvasRect.left),
                    Math.round(y - canvasRect.top));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float ratio = CollageLogic.ratioAt(ratioIndex);
            float w = getWidth();
            float h = w / ratio;
            if (h > getHeight()) {
                h = getHeight();
                w = h * ratio;
            }
            canvasRect.set((getWidth() - w) / 2f, (getHeight() - h) / 2f,
                    (getWidth() + w) / 2f, (getHeight() + h) / 2f);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG
                    | Paint.FILTER_BITMAP_FLAG);
            paint.setColor(CollageLogic.BORDER_COLORS[borderColorIndex]);
            canvas.drawRoundRect(canvasRect, dp(10), dp(10), paint);
            int[][] rects = currentRects();
            for (int cell = 0; cell < rects.length && cell < order.length; cell++) {
                int[] r = rects[cell];
                RectF dest = cellDest(r);
                Bitmap bitmap = previews[order[cell]];
                if (bitmap != null && !bitmap.isRecycled()) {
                    float[] t = transforms[order[cell]];
                    int[] src = CollageLogic.transformedSourceRect(
                            bitmap.getWidth(), bitmap.getHeight(),
                            r[2], r[3], t[0], t[1], t[2]);
                    canvas.drawBitmap(bitmap,
                            new Rect(src[0], src[1], src[0] + src[2],
                                    src[1] + src[3]), dest, paint);
                } else {
                    paint.setColor(theme.card);
                    canvas.drawRect(dest, paint);
                }
                if (cell == tappedCell) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(dp(3));
                    paint.setColor(theme.accent);
                    canvas.drawRect(dest, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            switch (action) {
                case MotionEvent.ACTION_DOWN: {
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    gestureCell = cellAtPoint(event.getX(), event.getY());
                    downX = lastX = event.getX();
                    downY = lastY = event.getY();
                    downTime = event.getEventTime();
                    moved = false;
                    pinching = false;
                    if (gestureCell >= 0) {
                        int[][] rects = currentRects();
                        if (gestureCell < rects.length) {
                            gestureCellRect = cellDest(rects[gestureCell]);
                        }
                    }
                    return true;
                }
                case MotionEvent.ACTION_POINTER_DOWN: {
                    if (event.getPointerCount() >= 2 && gestureCell >= 0) {
                        pinching = true;
                        moved = true;
                        cancelPendingTap();
                        pinchStartDist = pointerDistance(event);
                        pinchStartTransform =
                                transforms[order[gestureCell]].clone();
                    }
                    return true;
                }
                case MotionEvent.ACTION_MOVE: {
                    if (gestureCell < 0) return true;
                    if (pinching && event.getPointerCount() >= 2) {
                        float dist = pointerDistance(event);
                        if (pinchStartDist > 0f && dist > 0f) {
                            Bitmap bitmap = previews[order[gestureCell]];
                            if (bitmap != null) {
                                float focalX = (event.getX(0) + event.getX(1))
                                        / 2f - gestureCellRect.left;
                                float focalY = (event.getY(0) + event.getY(1))
                                        / 2f - gestureCellRect.top;
                                transforms[order[gestureCell]] =
                                        CollageLogic.pinchedTransform(
                                                bitmap.getWidth(),
                                                bitmap.getHeight(),
                                                Math.round(gestureCellRect.width()),
                                                Math.round(gestureCellRect.height()),
                                                pinchStartTransform[0],
                                                pinchStartTransform[1],
                                                pinchStartTransform[2],
                                                dist / pinchStartDist,
                                                focalX, focalY);
                                invalidate();
                            }
                        }
                        return true;
                    }
                    float x = event.getX();
                    float y = event.getY();
                    if (!moved && Math.hypot(x - downX, y - downY) > dp(8)) {
                        moved = true;
                        cancelPendingTap();
                    }
                    if (moved) {
                        Bitmap bitmap = previews[order[gestureCell]];
                        if (bitmap != null) {
                            float[] t = transforms[order[gestureCell]];
                            float[] center = CollageLogic.pannedCenter(
                                    bitmap.getWidth(), bitmap.getHeight(),
                                    Math.round(gestureCellRect.width()),
                                    Math.round(gestureCellRect.height()),
                                    t[0], t[1], t[2], x - lastX, y - lastY);
                            t[1] = center[0];
                            t[2] = center[1];
                            invalidate();
                        }
                    }
                    lastX = x;
                    lastY = y;
                    return true;
                }
                case MotionEvent.ACTION_POINTER_UP: {
                    // Fin du pincement : le doigt restant ne doit pas
                    // enchaîner sur un déplacement ou un tap.
                    moved = true;
                    pinching = false;
                    lastX = event.getX();
                    lastY = event.getY();
                    return true;
                }
                case MotionEvent.ACTION_UP: {
                    boolean tap = !moved && !pinching && gestureCell >= 0
                            && event.getEventTime() - downTime < 400
                            && Math.hypot(event.getX() - downX,
                                    event.getY() - downY) <= dp(8);
                    int cell = gestureCell;
                    float tapX = event.getX() - gestureCellRect.left;
                    float tapY = event.getY() - gestureCellRect.top;
                    gestureCell = -1;
                    pinching = false;
                    if (!tap) return true;
                    if (pendingTap != null && pendingTapCell == cell) {
                        // Double tap sur la même case : zoom ou retour
                        // plein cadre, pas d'échange.
                        cancelPendingTap();
                        Bitmap bitmap = previews[order[cell]];
                        if (bitmap != null) {
                            transforms[order[cell]] =
                                    CollageLogic.doubleTapTransform(
                                            bitmap.getWidth(),
                                            bitmap.getHeight(),
                                            Math.round(gestureCellRect.width()),
                                            Math.round(gestureCellRect.height()),
                                            transforms[order[cell]][0],
                                            tapX, tapY);
                            tappedCell = -1;
                            invalidate();
                        }
                        return true;
                    }
                    // Tap simple différé de 280 ms pour laisser le
                    // double tap arriver ; sinon échange par deux
                    // touches, comme avant.
                    if (pendingTap != null) {
                        // Tap rapide sur une autre case : le premier
                        // tap compte tout de suite (sélection), puis
                        // celui-ci échangera.
                        Runnable first = pendingTap;
                        cancelPendingTap();
                        first.run();
                    }
                    pendingTapCell = cell;
                    pendingTap = () -> {
                        pendingTap = null;
                        pendingTapCell = -1;
                        if (tappedCell < 0) {
                            tappedCell = cell;
                        } else if (tappedCell == cell) {
                            tappedCell = -1;
                        } else {
                            order = CollageLogic.swappedOrder(
                                    order, tappedCell, cell);
                            tappedCell = -1;
                        }
                        invalidate();
                    };
                    handler.postDelayed(pendingTap, 280);
                    return true;
                }
                case MotionEvent.ACTION_CANCEL: {
                    gestureCell = -1;
                    pinching = false;
                    moved = false;
                    return true;
                }
                default:
                    return true;
            }
        }

        private float pointerDistance(MotionEvent event) {
            float dx = event.getX(0) - event.getX(1);
            float dy = event.getY(0) - event.getY(1);
            return (float) Math.hypot(dx, dy);
        }

        private void cancelPendingTap() {
            if (pendingTap != null) {
                handler.removeCallbacks(pendingTap);
                pendingTap = null;
                pendingTapCell = -1;
            }
        }
    }

    private LinearLayout row() {
        LinearLayout layoutRow = new LinearLayout(this);
        layoutRow.setOrientation(LinearLayout.HORIZONTAL);
        layoutRow.setGravity(Gravity.CENTER_VERTICAL);
        return layoutRow;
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
        if (bold) view.setTypeface(Fonts.bold(this));
        return view;
    }

    private TextView label(String value) {
        TextView view = text(value, 13, theme.muted, true);
        view.setPadding(0, dp(12), 0, dp(6));
        return view;
    }

    private TextView chip(String value, boolean selected) {
        TextView chip = text(value, 13, theme.text, false);
        chip.setPadding(dp(14), dp(8), dp(14), dp(8));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, 0, dp(8), 0);
        chip.setLayoutParams(params);
        styleChip(chip, selected);
        return chip;
    }

    private void styleChip(TextView chip, boolean selected) {
        chip.setTextColor(selected ? theme.onAccent : theme.text);
        chip.setBackground(rounded(selected ? theme.accent : theme.card, 18));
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
