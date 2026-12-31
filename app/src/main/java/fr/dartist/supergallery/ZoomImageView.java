package fr.dartist.supergallery;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.provider.Settings;
import android.view.VelocityTracker;
import android.view.animation.DecelerateInterpolator;
import android.view.ViewConfiguration;
import android.widget.ImageView;

/**
 * Image plein écran avec zoom au pincement, double tap pour zoomer,
 * déplacement au doigt quand zoomée, et balayage horizontal suivi au
 * doigt (0.4.1) : non zoomée, le glissement horizontal est transmis
 * à la visionneuse qui fait glisser la photo et sa voisine ; zoomée,
 * le doigt déplace d'abord dans la photo et le balayage ne prend le
 * relais qu'au bord de l'image, en continuant de pousser.
 */
public class ZoomImageView extends ImageView {

    public interface TapListener {
        void onTap();
    }

    /** Balayage suivi au doigt, piloté par la visionneuse (pager). */
    public interface PageDragListener {
        /** Déplacement horizontal cumulé du doigt, en pixels. */
        void onPageDrag(float dx);

        /** Relâchement : vélocité horizontale en pixels/seconde. */
        void onPageRelease(float velocityX);

        /** Geste interrompu (pincement, annulation système). */
        void onPageCancel();
    }

    private final Matrix matrix = new Matrix();
    private final ScaleGestureDetector scaleDetector;
    private final GestureDetector gestureDetector;
    private Bitmap bitmap;
    private float userScale = 1f;
    private float translateX = 0f;
    private float translateY = 0f;
    private float lastX;
    private float lastY;
    private float downX;
    private float downY;
    private float pageDx;
    private float edgeOverscroll;
    private boolean pageDragging;
    private boolean pendingTransform = false;
    private final int touchSlop;
    private VelocityTracker velocityTracker;
    private PageDragListener pageDragListener;
    private TapListener tapListener;

    public ZoomImageView(Context context) {
        super(context);
        setScaleType(ScaleType.MATRIX);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        scaleDetector = new ScaleGestureDetector(context,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(ScaleGestureDetector detector) {
                        float factor = detector.getScaleFactor();
                        float newScale = clamp(userScale * factor, 1f, 6f);
                        factor = newScale / userScale;
                        userScale = newScale;
                        // Zoom centré sur le point de pincement.
                        translateX = detector.getFocusX()
                                - (detector.getFocusX() - translateX) * factor;
                        translateY = detector.getFocusY()
                                - (detector.getFocusY() - translateY) * factor;
                        applyMatrix();
                        return true;
                    }
                });
        gestureDetector = new GestureDetector(context,
                new GestureDetector.SimpleOnGestureListener() {
                    @Override
                    public boolean onDoubleTap(MotionEvent e) {
                        float targetScale = userScale > 1.01f ? 1f : 2.5f;
                        float targetX = targetScale == 1f ? 0f
                                : e.getX() * (1f - targetScale);
                        float targetY = targetScale == 1f ? 0f
                                : e.getY() * (1f - targetScale);
                        animateZoom(targetScale, targetX, targetY);
                        return true;
                    }

                    @Override
                    public boolean onSingleTapConfirmed(MotionEvent e) {
                        if (tapListener != null) tapListener.onTap();
                        return true;
                    }

                });
    }

    /** Zoom double tap animé (instantané si animations désactivées). */
    private void animateZoom(float targetScale, float targetX, float targetY) {
        boolean enabled = true;
        try {
            enabled = Settings.Global.getFloat(getContext().getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f;
        } catch (Exception ignored) {
        }
        if (!enabled) {
            userScale = targetScale;
            translateX = targetX;
            translateY = targetY;
            applyMatrix();
            return;
        }
        final float fromScale = userScale;
        final float fromX = translateX;
        final float fromY = translateY;
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(240);
        animator.setInterpolator(new DecelerateInterpolator(1.5f));
        animator.addUpdateListener(animation -> {
            float t = (float) animation.getAnimatedValue();
            userScale = fromScale + (targetScale - fromScale) * t;
            translateX = fromX + (targetX - fromX) * t;
            translateY = fromY + (targetY - fromY) * t;
            applyMatrix();
        });
        animator.start();
    }

    public void setPageDragListener(PageDragListener listener) {
        pageDragListener = listener;
    }

    public boolean isZoomed() {
        return userScale > 1.01f;
    }

    public void setTapListener(TapListener listener) {
        tapListener = listener;
    }

    /** Remplace l'image sans perdre zoom/déplacement (placeholder -> nette). */
    public void setBitmapKeepTransform(Bitmap bmp) {
        if (bitmap == null) {
            setBitmap(bmp);
            return;
        }
        bitmap = bmp;
        setImageBitmap(bmp);
        applyMatrix();
    }

    /** État de zoom {échelle, x, y} pour le conserver après action. */
    public float[] zoomState() {
        return new float[]{userScale, translateX, translateY};
    }

    /** Restaure zoom/déplacement, même avant l'arrivée du bitmap. */
    public void restoreZoom(float[] state) {
        if (state == null || state.length < 3) return;
        userScale = clamp(state[0], 1f, 6f);
        translateX = state[1];
        translateY = state[2];
        pendingTransform = userScale > 1.01f;
        applyMatrix();
    }

    public void setBitmap(Bitmap bmp) {
        bitmap = bmp;
        if (!pendingTransform) {
            userScale = 1f;
            translateX = 0f;
            translateY = 0f;
        }
        pendingTransform = false;
        setImageBitmap(bmp);
        applyMatrix();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        applyMatrix();
    }

    private void applyMatrix() {
        if (bitmap == null || getWidth() == 0 || getHeight() == 0) return;
        float baseScale = Math.min(
                (float) getWidth() / bitmap.getWidth(),
                (float) getHeight() / bitmap.getHeight());
        float drawnW = bitmap.getWidth() * baseScale * userScale;
        float drawnH = bitmap.getHeight() * baseScale * userScale;
        // Empêcher de perdre l'image hors écran quand elle est zoomée.
        if (drawnW <= getWidth()) {
            translateX = (getWidth() - drawnW) / 2f;
        } else {
            translateX = clamp(translateX, getWidth() - drawnW, 0f);
        }
        if (drawnH <= getHeight()) {
            translateY = (getHeight() - drawnH) / 2f;
        } else {
            translateY = clamp(translateY, getHeight() - drawnH, 0f);
        }
        matrix.reset();
        matrix.postScale(baseScale * userScale, baseScale * userScale);
        matrix.postTranslate(translateX, translateY);
        setImageMatrix(matrix);
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        scaleDetector.onTouchEvent(event);
        gestureDetector.onTouchEvent(event);
        if (velocityTracker == null) velocityTracker = VelocityTracker.obtain();
        velocityTracker.addMovement(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = lastX = event.getX();
                downY = lastY = event.getY();
                pageDx = 0f;
                edgeOverscroll = 0f;
                pageDragging = false;
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                // Pincement : le balayage en cours est annulé proprement,
                // la photo revient à sa place pendant qu'on zoome.
                if (pageDragging) {
                    pageDragging = false;
                    if (pageDragListener != null) pageDragListener.onPageCancel();
                }
                edgeOverscroll = 0f;
                break;
            case MotionEvent.ACTION_POINTER_UP: {
                // Recaler l'origine sur le doigt restant : sinon le
                // déplacement d'avant pincement déclenche d'un coup un
                // balayage de page quand on lève un doigt.
                int remaining = event.getActionIndex() == 0 ? 1 : 0;
                if (remaining < event.getPointerCount()) {
                    downX = lastX = event.getX(remaining);
                    downY = lastY = event.getY(remaining);
                    pageDx = 0f;
                    edgeOverscroll = 0f;
                }
                break;
            }
            case MotionEvent.ACTION_MOVE:
                if (event.getPointerCount() == 1) {
                    handleMove(event);
                }
                lastX = event.getX();
                lastY = event.getY();
                break;
            case MotionEvent.ACTION_UP:
                if (pageDragging) {
                    velocityTracker.computeCurrentVelocity(1000);
                    float velocityX = velocityTracker.getXVelocity();
                    pageDragging = false;
                    if (pageDragListener != null) {
                        pageDragListener.onPageRelease(velocityX);
                    }
                }
                recycleVelocityTracker();
                break;
            case MotionEvent.ACTION_CANCEL:
                if (pageDragging) {
                    pageDragging = false;
                    if (pageDragListener != null) pageDragListener.onPageCancel();
                }
                recycleVelocityTracker();
                break;
            default:
                break;
        }
        return true;
    }

    private void recycleVelocityTracker() {
        if (velocityTracker != null) {
            velocityTracker.recycle();
            velocityTracker = null;
        }
    }

    private void handleMove(MotionEvent event) {
        float stepX = event.getX() - lastX;
        float stepY = event.getY() - lastY;
        if (pageDragging) {
            pageDx += stepX;
            if (pageDragListener != null) pageDragListener.onPageDrag(pageDx);
            return;
        }
        float totalX = event.getX() - downX;
        float totalY = event.getY() - downY;
        boolean horizontal = Math.abs(totalX) > touchSlop
                && Math.abs(totalX) > Math.abs(totalY) * 1.2f;
        if (!isZoomed()) {
            if (horizontal) startPageDrag(totalX);
            return;
        }
        // Zoomée : panoramique d'abord. Le balayage ne prend le relais
        // qu'au bord horizontal de l'image, si on continue de pousser.
        float drawnW = drawnWidth();
        if (drawnW <= getWidth()) {
            // Image zoomée mais plus étroite que l'écran : rien à
            // déplacer horizontalement, le glissement change de page.
            translateY += stepY;
            applyMatrix();
            if (horizontal) startPageDrag(totalX);
            return;
        }
        float minTranslateX = getWidth() - drawnW;
        boolean atLeftEdge = translateX >= -0.5f && stepX > 0;
        boolean atRightEdge = translateX <= minTranslateX + 0.5f && stepX < 0;
        if (atLeftEdge || atRightEdge) {
            edgeOverscroll += stepX;
            translateY += stepY;
            applyMatrix();
            if (Math.abs(edgeOverscroll) > touchSlop
                    && Math.abs(edgeOverscroll) > Math.abs(totalY) * 1.2f) {
                startPageDrag(edgeOverscroll);
            }
        } else {
            edgeOverscroll = 0f;
            translateX += stepX;
            translateY += stepY;
            applyMatrix();
        }
    }

    private void startPageDrag(float rawDx) {
        pageDragging = true;
        // Le seuil franchi ne doit pas faire sauter la photo : elle
        // part de 0 et suit ensuite le doigt 1:1.
        pageDx = rawDx - Math.signum(rawDx) * touchSlop;
        if (getParent() != null) {
            getParent().requestDisallowInterceptTouchEvent(true);
        }
        if (pageDragListener != null) pageDragListener.onPageDrag(pageDx);
    }

    private float drawnWidth() {
        if (bitmap == null || getWidth() == 0 || getHeight() == 0) return 0f;
        float baseScale = Math.min(
                (float) getWidth() / bitmap.getWidth(),
                (float) getHeight() / bitmap.getHeight());
        return bitmap.getWidth() * baseScale * userScale;
    }
}
