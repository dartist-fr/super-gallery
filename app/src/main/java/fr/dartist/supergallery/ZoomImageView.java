package fr.dartist.supergallery;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.widget.ImageView;

/**
 * Image plein écran avec zoom au pincement, double tap pour zoomer,
 * déplacement au doigt quand zoomée, et balayage horizontal
 * (non zoomée) pour passer au média suivant/précédent.
 */
public class ZoomImageView extends ImageView {

    public interface TapListener {
        void onTap();
    }

    public interface SwipeListener {
        /** direction : +1 = média suivant, -1 = précédent. */
        void onSwipe(int direction);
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
    private SwipeListener swipeListener;
    private TapListener tapListener;

    public ZoomImageView(Context context) {
        super(context);
        setScaleType(ScaleType.MATRIX);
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
                        if (userScale > 1.01f) {
                            userScale = 1f;
                            translateX = 0f;
                            translateY = 0f;
                        } else {
                            userScale = 2.5f;
                            translateX = e.getX() * (1f - userScale);
                            translateY = e.getY() * (1f - userScale);
                        }
                        applyMatrix();
                        return true;
                    }

                    @Override
                    public boolean onSingleTapConfirmed(MotionEvent e) {
                        if (tapListener != null) tapListener.onTap();
                        return true;
                    }

                    @Override
                    public boolean onFling(MotionEvent e1, MotionEvent e2,
                                           float velocityX, float velocityY) {
                        if (userScale <= 1.01f && swipeListener != null
                                && Math.abs(velocityX) > 600
                                && Math.abs(velocityX) > Math.abs(velocityY) * 1.5f) {
                            swipeListener.onSwipe(velocityX < 0 ? 1 : -1);
                            return true;
                        }
                        return false;
                    }
                });
    }

    public void setSwipeListener(SwipeListener listener) {
        swipeListener = listener;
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

    public void setBitmap(Bitmap bmp) {
        bitmap = bmp;
        userScale = 1f;
        translateX = 0f;
        translateY = 0f;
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
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lastX = event.getX();
                lastY = event.getY();
                break;
            case MotionEvent.ACTION_MOVE:
                if (event.getPointerCount() == 1 && userScale > 1.01f) {
                    translateX += event.getX() - lastX;
                    translateY += event.getY() - lastY;
                    applyMatrix();
                }
                lastX = event.getX();
                lastY = event.getY();
                break;
            default:
                break;
        }
        return true;
    }
}
