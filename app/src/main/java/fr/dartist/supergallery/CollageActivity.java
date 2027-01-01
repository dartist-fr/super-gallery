package fr.dartist.supergallery;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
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

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.background);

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
        LinearLayout.LayoutParams viewParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        viewParams.setMargins(dp(14), dp(8), dp(14), dp(8));
        root.addView(collageView, viewParams);

        statusView = text("Touchez deux cases pour échanger leurs photos.",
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
                LinearLayout.LayoutParams.MATCH_PARENT, dp(300)));
        setContentView(root);

        new Thread(() -> {
            for (int i = 0; i < photos.size(); i++) {
                previews[i] = ThumbLoader.decodeSampled(this, photos.get(i).uri,
                        700, 700, false, PerfLogic.NEIGHBOR_MAX_BYTES);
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
                    int[] src = CollageLogic.coverSourceRect(bitmap.getWidth(),
                            bitmap.getHeight(), r[2], r[3]);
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

        CollageView() {
            super(CollageActivity.this);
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
            int cw = Math.round(w);
            int ch = Math.round(h);
            int borderPx = CollageLogic.borderPx(borderFraction, cw, ch);
            int[][] rects = CollageLogic.cellRects(layout, cw, ch, borderPx);
            for (int cell = 0; cell < rects.length && cell < order.length; cell++) {
                int[] r = rects[cell];
                RectF dest = new RectF(canvasRect.left + r[0],
                        canvasRect.top + r[1],
                        canvasRect.left + r[0] + r[2],
                        canvasRect.top + r[1] + r[3]);
                Bitmap bitmap = previews[order[cell]];
                if (bitmap != null && !bitmap.isRecycled()) {
                    int[] src = CollageLogic.coverSourceRect(bitmap.getWidth(),
                            bitmap.getHeight(), r[2], r[3]);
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
            if (event.getActionMasked() != MotionEvent.ACTION_UP) return true;
            float x = event.getX() - canvasRect.left;
            float y = event.getY() - canvasRect.top;
            int cell = CollageLogic.cellAt(layout,
                    Math.round(canvasRect.width()),
                    Math.round(canvasRect.height()),
                    CollageLogic.borderPx(borderFraction,
                            Math.round(canvasRect.width()),
                            Math.round(canvasRect.height())),
                    CollageLogic.borderPx(borderFraction,
                            Math.round(canvasRect.width()),
                            Math.round(canvasRect.height())),
                    Math.round(x), Math.round(y));
            if (cell < 0) return true;
            if (tappedCell < 0) {
                tappedCell = cell;
            } else if (tappedCell == cell) {
                tappedCell = -1;
            } else {
                order = CollageLogic.swappedOrder(order, tappedCell, cell);
                tappedCell = -1;
            }
            invalidate();
            return true;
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
