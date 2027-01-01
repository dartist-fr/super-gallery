package fr.dartist.supergallery;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * Défilement rapide glissable (0.7.2), réimplémentation originale du
 * comportement montré en vidéo par l'utilisateur : une poignée au
 * bord droit que l'on glisse verticalement pour parcourir toute la
 * liste proportionnellement. Pendant le glissement, un rail fin avec
 * graduations et années apparaît à droite et une bulle flottante près
 * de la poignée indique la période (mois + année, nombre d'articles,
 * lieu si connu) avec une miniature. Relâcher reste à l'endroit ;
 * la poignée s'efface après le défilement et réapparaît dès que la
 * liste bouge. Remplace les flèches appui/appui long de la 0.7.1.
 *
 * <p>Superposition pleine zone : elle n'intercepte les touches que
 * sur la poignée visible (bord droit), le reste passe à la liste.</p>
 */
final class FastScrollView extends FrameLayout {

    /** Modèle fourni par l'écran (Photos, grille, ScrollView…). */
    interface Model {
        /** Le contenu dépasse-t-il l'écran (poignée utile) ? */
        boolean scrollable();

        /** Fraction actuelle 0..1 (position de la poignée). */
        double currentFraction();

        /** Aller à la fraction du rail (glissement). */
        void jumpToFraction(double fraction);

        /** Bulle : {titre, sous-titre} ou null. */
        String[] bubble(double fraction);

        /** Miniature de la bulle (uri) ou null. */
        String thumbUri(double fraction);

        /** Graduations d'années {année, index} ou null. */
        List<int[]> yearTicks();

        /** Nombre d'éléments (pour les fractions des années). */
        int count();

        void onDragStart();

        void onDragEnd(double fraction);
    }

    private final Model model;
    private final int cardColor;
    private final int textColor;
    private final int mutedColor;
    private final int accentColor;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final RailView rail;
    private HandleView handle;
    private final LinearLayout bubble;
    private final ImageView bubbleThumb;
    private final TextView bubbleTitle;
    private final TextView bubbleSubtitle;

    private boolean dragging;
    private boolean handleShown;
    private double fraction;
    private String lastThumbUri;

    private final Runnable hideRunnable = () -> {
        if (dragging) return;
        handleShown = false;
        handle.animate().alpha(0f).setDuration(250)
                .withEndAction(() -> handle.setVisibility(INVISIBLE))
                .start();
    };

    FastScrollView(Context context, Model model, int cardColor,
                   int textColor, int mutedColor, int accentColor) {
        super(context);
        this.model = model;
        this.cardColor = cardColor;
        this.textColor = textColor;
        this.mutedColor = mutedColor;
        this.accentColor = accentColor;

        rail = new RailView(context);
        rail.setVisibility(INVISIBLE);
        LayoutParams railParams = new LayoutParams(dp(76),
                LayoutParams.MATCH_PARENT);
        railParams.gravity = Gravity.END;
        addView(rail, railParams);

        bubble = new LinearLayout(context);
        bubble.setOrientation(LinearLayout.HORIZONTAL);
        bubble.setGravity(Gravity.CENTER_VERTICAL);
        bubble.setBackground(rounded(cardColor, 26));
        bubble.setElevation(dp(8));
        bubble.setPadding(dp(8), dp(8), dp(18), dp(8));
        bubble.setVisibility(INVISIBLE);
        bubbleThumb = new ImageView(context);
        bubbleThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        bubbleThumb.setClipToOutline(true);
        bubbleThumb.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setOval(0, 0, view.getWidth(), view.getHeight());
            }
        });
        bubble.addView(bubbleThumb,
                new LinearLayout.LayoutParams(dp(42), dp(42)));
        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(dp(10), 0, 0, 0);
        bubbleTitle = new TextView(context);
        bubbleTitle.setTextSize(15);
        bubbleTitle.setTextColor(textColor);
        bubbleTitle.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        bubbleSubtitle = new TextView(context);
        bubbleSubtitle.setTextSize(12);
        bubbleSubtitle.setTextColor(mutedColor);
        texts.addView(bubbleTitle);
        texts.addView(bubbleSubtitle);
        bubble.addView(texts);
        LayoutParams bubbleParams = new LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        bubbleParams.gravity = Gravity.TOP | Gravity.END;
        bubbleParams.setMargins(0, 0, dp(52), 0);
        addView(bubble, bubbleParams);

        handle = new HandleView(context);
        handle.setElevation(dp(6));
        handle.setVisibility(INVISIBLE);
        handle.setAlpha(0f);
        handle.setContentDescription(
                "Défilement rapide : glisser pour parcourir");
        LayoutParams handleParams = new LayoutParams(dp(36), dp(56));
        handleParams.gravity = Gravity.TOP | Gravity.END;
        handleParams.setMargins(0, 0, dp(4), 0);
        addView(handle, handleParams);
    }

    private int dp(float value) {
        return Math.round(value
                * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable rounded(int color, float radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp));
        return drawable;
    }

    /**
     * Branche la poignée sur une vue défilante : elle suit la position
     * et réapparaît à chaque défilement. {@code onScrollCapture} est
     * appelé aussi (conservation de position de l'écran).
     */
    void attachTo(View scrollable, Runnable onScrollCapture) {
        scrollable.setOnScrollChangeListener((v, x, y, oldX, oldY) -> {
            if (onScrollCapture != null) onScrollCapture.run();
            if (!dragging) {
                fraction = model.currentFraction();
                positionHandle();
                showHandle();
            }
        });
        post(() -> {
            fraction = model.currentFraction();
            positionHandle();
        });
    }

    private void showHandle() {
        if (!model.scrollable()) return;
        handleShown = true;
        handle.setVisibility(VISIBLE);
        handle.animate().cancel();
        handle.setAlpha(1f);
        handler.removeCallbacks(hideRunnable);
        handler.postDelayed(hideRunnable, 2000);
    }

    private float railTop() {
        return dp(36);
    }

    private float railBottom() {
        return Math.max(railTop() + 1, getHeight() - dp(36));
    }

    private float handleCenterY() {
        return railTop() + (float) fraction * (railBottom() - railTop());
    }

    private void positionHandle() {
        if (getHeight() == 0) return;
        handle.setTranslationY(handleCenterY() - handle.getHeight() / 2f);
        float bubbleY = handleCenterY() - dp(29);
        bubbleY = Math.max(dp(8),
                Math.min(bubbleY, getHeight() - dp(74)));
        bubble.setTranslationY(bubbleY);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        positionHandle();
    }

    private boolean nearHandle(float x, float y) {
        return handleShown && x > getWidth() - dp(60)
                && Math.abs(y - handleCenterY()) < dp(52);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN
                && nearHandle(event.getX(), event.getY())) {
            return true;
        }
        return dragging;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (!nearHandle(event.getX(), event.getY())) return false;
                dragging = true;
                handler.removeCallbacks(hideRunnable);
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                model.onDragStart();
                rail.setVisibility(VISIBLE);
                rail.invalidate();
                bubble.setVisibility(VISIBLE);
                bubble.setAlpha(1f);
                dragTo(event.getY());
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragging) return false;
                dragTo(event.getY());
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (!dragging) return false;
                dragging = false;
                rail.setVisibility(INVISIBLE);
                bubble.animate().alpha(0f).setDuration(200)
                        .withEndAction(
                                () -> bubble.setVisibility(INVISIBLE))
                        .start();
                model.onDragEnd(fraction);
                handler.removeCallbacks(hideRunnable);
                handler.postDelayed(hideRunnable, 1400);
                return true;
            default:
                return dragging;
        }
    }

    private void dragTo(float y) {
        double f = (y - railTop()) / (railBottom() - railTop());
        fraction = ScrollLogic.clampFraction(f);
        positionHandle();
        rail.invalidate(); // point de position sur le rail
        model.jumpToFraction(fraction);
        String[] label = model.bubble(fraction);
        if (label != null && label.length > 0) {
            bubbleTitle.setText(label[0]);
            bubbleSubtitle.setText(label.length > 1 ? label[1] : "");
            bubbleSubtitle.setVisibility(
                    label.length > 1 && label[1] != null
                            && !label[1].isEmpty() ? VISIBLE : GONE);
        }
        String thumb = model.thumbUri(fraction);
        if (thumb != null && !thumb.equals(lastThumbUri)) {
            lastThumbUri = thumb;
            bubbleThumb.setVisibility(VISIBLE);
            ThumbLoader.get(getContext()).load(thumb, bubbleThumb, 160);
        } else if (thumb == null) {
            lastThumbUri = null;
            bubbleThumb.setVisibility(GONE);
        }
    }

    /** Rail fin à droite : graduations + années pendant le glissement. */
    private final class RailView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        RailView(Context context) {
            super(context);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float top = railTop();
            float bottom = railBottom();
            float tickRight = getWidth() - dp(10);
            // Graduations régulières.
            paint.setColor(mutedColor);
            paint.setAlpha(140);
            paint.setStrokeWidth(dp(1.4f));
            int steps = Math.max(8, (int) ((bottom - top) / dp(16)));
            for (int i = 0; i <= steps; i++) {
                float y = top + (bottom - top) * i / steps;
                boolean major = i % 5 == 0;
                canvas.drawLine(tickRight - dp(major ? 10 : 6), y,
                        tickRight, y, paint);
            }
            // Années à leur position proportionnelle.
            List<int[]> ticks = model.yearTicks();
            if (ticks != null && model.count() > 1) {
                paint.setAlpha(255);
                paint.setColor(textColor);
                paint.setTextSize(dp(11));
                paint.setTextAlign(Paint.Align.RIGHT);
                float lastLabelY = -dp(30);
                for (int[] tick : ticks) {
                    double f = ScrollLogic.fractionForIndex(
                            tick[1], model.count());
                    float y = top + (float) f * (bottom - top);
                    if (y - lastLabelY < dp(22)) continue;
                    lastLabelY = y;
                    canvas.drawText(String.valueOf(tick[0]),
                            tickRight - dp(16), y + dp(4), paint);
                }
            }
            // Point de position actuelle sur le rail.
            paint.setColor(accentColor);
            paint.setAlpha(255);
            canvas.drawCircle(tickRight - dp(4), handleCenterY(),
                    dp(3), paint);
        }
    }

    /** Poignée pilule double chevron au bord droit. */
    private final class HandleView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        HandleView(Context context) {
            super(context);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(cardColor);
            canvas.drawRoundRect(new RectF(0, 0, w, h), dp(18), dp(18),
                    paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(dragging ? accentColor : textColor);
            paint.setStrokeWidth(dp(2.6f));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            float cx = w / 2f;
            // Chevron haut puis chevron bas.
            canvas.drawLine(cx - dp(7), h / 2f - dp(6), cx,
                    h / 2f - dp(13), paint);
            canvas.drawLine(cx, h / 2f - dp(13), cx + dp(7),
                    h / 2f - dp(6), paint);
            canvas.drawLine(cx - dp(7), h / 2f + dp(6), cx,
                    h / 2f + dp(13), paint);
            canvas.drawLine(cx, h / 2f + dp(13), cx + dp(7),
                    h / 2f + dp(6), paint);
        }
    }
}
