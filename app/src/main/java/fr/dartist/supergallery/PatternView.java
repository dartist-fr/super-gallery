package fr.dartist.supergallery;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/** Schéma de déverrouillage 3x3 du coffre. */
public class PatternView extends View {
    public interface Listener {
        void onPattern(List<Integer> normalized);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<Integer> touched = new ArrayList<>();
    private float fingerX = -1;
    private float fingerY = -1;
    private Listener listener;
    private int dotColor = 0xFFB39DDB;
    private int lineColor = 0xFF8E6BFF;

    public PatternView(Context context) {
        super(context);
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public void setColors(int dotColor, int lineColor) {
        this.dotColor = dotColor;
        this.lineColor = lineColor;
        invalidate();
    }

    private float centerX(int cell) {
        return (cell % 3 + 0.5f) * getWidth() / 3f;
    }

    private float centerY(int cell) {
        return (cell / 3 + 0.5f) * getHeight() / 3f;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(dp(4));
        paint.setColor(lineColor);
        List<Integer> path = VaultCryptoLogic.normalizePattern(touched);
        if (path != null && !path.isEmpty()) {
            for (int i = 1; i < path.size(); i++) {
                canvas.drawLine(centerX(path.get(i - 1)), centerY(path.get(i - 1)),
                        centerX(path.get(i)), centerY(path.get(i)), paint);
            }
            if (fingerX >= 0) {
                int last = path.get(path.size() - 1);
                canvas.drawLine(centerX(last), centerY(last), fingerX, fingerY, paint);
            }
        }
        paint.setStyle(Paint.Style.FILL);
        for (int cell = 0; cell < 9; cell++) {
            boolean selected = path != null && path.contains(cell);
            paint.setColor(selected ? lineColor : dotColor);
            canvas.drawCircle(centerX(cell), centerY(cell),
                    dp(selected ? 13 : 9), paint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        float x = event.getX();
        float y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                touched.clear();
                fingerX = x; fingerY = y;
                addCell(x, y);
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                fingerX = x; fingerY = y;
                addCell(x, y);
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                fingerX = -1; fingerY = -1;
                List<Integer> normalized =
                        VaultCryptoLogic.normalizePattern(touched);
                touched.clear();
                invalidate();
                if (listener != null && normalized != null
                        && !normalized.isEmpty()) {
                    listener.onPattern(normalized);
                }
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    private void addCell(float x, float y) {
        float cellW = getWidth() / 3f;
        float cellH = getHeight() / 3f;
        float radius = Math.min(cellW, cellH) * 0.36f;
        for (int cell = 0; cell < 9; cell++) {
            float dx = x - centerX(cell);
            float dy = y - centerY(cell);
            if (dx * dx + dy * dy <= radius * radius
                    && (touched.isEmpty()
                    || touched.get(touched.size() - 1) != cell)) {
                touched.add(cell);
                return;
            }
        }
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
