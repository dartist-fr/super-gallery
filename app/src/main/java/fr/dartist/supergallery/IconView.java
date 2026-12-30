package fr.dartist.supergallery;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/**
 * Icônes vectorielles dessinées en code (originales, aucun asset repris) :
 * traits ronds façon captures, grille 24x24.
 */
public final class IconView extends View {

    public static final int PHOTO = 0;
    public static final int ALBUMS = 1;
    public static final int SEARCH = 2;
    public static final int SETTINGS = 3;
    public static final int TRASH = 4;
    public static final int HEART = 5;
    public static final int CHECK = 6;
    public static final int CLOSE = 7;
    public static final int UNDO = 8;
    public static final int PLUS = 9;
    public static final int SORT = 10;
    public static final int GRID = 11;
    public static final int LOCK = 12;
    public static final int SPARKLES = 13;
    public static final int PLAY = 14;
    public static final int SIMILAR = 15;
    public static final int CAMERA = 16;
    public static final int FILTER = 17;
    public static final int MOON = 18;
    public static final int PALETTE = 19;
    public static final int CALENDAR = 20;
    public static final int SUN = 21;
    public static final int SHIELD = 22;
    public static final int INFO = 23;
    public static final int CHEVRON = 24;
    public static final int DICE = 25;
    public static final int COPY = 26;
    public static final int EXPAND = 27;
    public static final int PENCIL = 28;
    public static final int EYE_OFF = 29;
    public static final int SHARE = 30;
    public static final int MORE = 31;
    public static final int LENS = 32;
    public static final int ROTATE = 33;
    public static final int WALLPAPER = 34;
    public static final int OPEN_WITH = 35;
    public static final int CROP = 36;
    public static final int ADJUST = 37;
    public static final int MARKUP = 38;
    public static final int REDO = 39;
    public static final int COMPARE = 40;
    public static final int BACK = 41;
    public static final int FULLSCREEN = 42;
    public static final int FLIP_H = 43;
    public static final int FLIP_V = 44;
    public static final int PAUSE = 45;
    public static final int MOVE = 46;

    private int type;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean filled;

    public IconView(Context context, int type, int color) {
        super(context);
        this.type = type;
        paint.setColor(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    public void setIconColor(int color) {
        paint.setColor(color);
        invalidate();
    }

    public void setType(int type) {
        this.type = type;
        invalidate();
    }

    public void setFilled(boolean filled) {
        this.filled = filled;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float size = Math.min(getWidth(), getHeight());
        if (size <= 0) return;
        float scale = size / 24f;
        canvas.translate((getWidth() - size) / 2f, (getHeight() - size) / 2f);
        canvas.scale(scale, scale);
        paint.setStrokeWidth(1.9f);
        paint.setStyle(filled ? Paint.Style.FILL : Paint.Style.STROKE);

        switch (type) {
            case PHOTO: {
                paint.setStrokeWidth(2.3f);
                canvas.drawRoundRect(new RectF(3, 5, 21, 19), 2.5f, 2.5f, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(8.5f, 10f, 1.6f, paint);
                Path m = new Path();
                m.moveTo(4, 18);
                m.lineTo(10, 12.5f);
                m.lineTo(14, 16);
                m.lineTo(16.5f, 14);
                m.lineTo(20, 18);
                m.close();
                canvas.drawPath(m, paint);
                break;
            }
            case ALBUMS: {
                paint.setStyle(Paint.Style.FILL);
                canvas.drawRoundRect(new RectF(4, 4, 10.5f, 10.5f), 2f, 2f, paint);
                canvas.drawRoundRect(new RectF(13.5f, 4, 20, 10.5f), 2f, 2f, paint);
                canvas.drawRoundRect(new RectF(4, 13.5f, 10.5f, 20), 2f, 2f, paint);
                canvas.drawRoundRect(new RectF(13.5f, 13.5f, 20, 20), 2f, 2f, paint);
                break;
            }
            case SEARCH: {
                paint.setStrokeWidth(2.6f);
                canvas.drawCircle(10.5f, 10.5f, 6.5f, paint);
                canvas.drawLine(15.5f, 15.5f, 20.5f, 20.5f, paint);
                break;
            }
            case SETTINGS: {
                paint.setStrokeWidth(2.5f);
                canvas.drawCircle(12, 12, 3.2f, paint);
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4;
                    float x1 = 12 + (float) Math.cos(a) * 6.2f;
                    float y1 = 12 + (float) Math.sin(a) * 6.2f;
                    float x2 = 12 + (float) Math.cos(a) * 9.2f;
                    float y2 = 12 + (float) Math.sin(a) * 9.2f;
                    canvas.drawLine(x1, y1, x2, y2, paint);
                }
                break;
            }
            case TRASH: {
                Path bin = new Path();
                bin.moveTo(5.5f, 7);
                bin.lineTo(18.5f, 7);
                bin.lineTo(17.6f, 19.5f);
                bin.lineTo(6.4f, 19.5f);
                bin.close();
                canvas.drawPath(bin, paint);
                canvas.drawLine(3.5f, 7, 20.5f, 7, paint);
                canvas.drawLine(9.5f, 7, 9.5f, 4.5f, paint);
                canvas.drawLine(14.5f, 7, 14.5f, 4.5f, paint);
                canvas.drawLine(9.5f, 4.5f, 14.5f, 4.5f, paint);
                if (!filled) {
                    canvas.drawLine(9.5f, 10.5f, 9.8f, 16.5f, paint);
                    canvas.drawLine(14.5f, 10.5f, 14.2f, 16.5f, paint);
                }
                break;
            }
            case HEART: {
                Path heart = new Path();
                heart.moveTo(12, 20.2f);
                heart.cubicTo(5, 15.5f, 3.2f, 11.8f, 3.2f, 8.6f);
                heart.cubicTo(3.2f, 5.6f, 5.4f, 3.8f, 8.1f, 3.8f);
                heart.cubicTo(9.9f, 3.8f, 11.3f, 4.8f, 12, 6.2f);
                heart.cubicTo(12.7f, 4.8f, 14.1f, 3.8f, 15.9f, 3.8f);
                heart.cubicTo(18.6f, 3.8f, 20.8f, 5.6f, 20.8f, 8.6f);
                heart.cubicTo(20.8f, 11.8f, 19, 15.5f, 12, 20.2f);
                heart.close();
                canvas.drawPath(heart, paint);
                break;
            }
            case CHECK: {
                Path check = new Path();
                check.moveTo(4.5f, 12.5f);
                check.lineTo(9.5f, 17.5f);
                check.lineTo(19.5f, 6.5f);
                paint.setStrokeWidth(2.6f);
                canvas.drawPath(check, paint);
                break;
            }
            case CLOSE: {
                canvas.drawLine(6, 6, 18, 18, paint);
                canvas.drawLine(18, 6, 6, 18, paint);
                break;
            }
            case UNDO: {
                Path undo = new Path();
                undo.moveTo(8.5f, 6.5f);
                undo.lineTo(4.5f, 10.5f);
                undo.lineTo(8.5f, 14.5f);
                canvas.drawPath(undo, paint);
                Path arc = new Path();
                arc.moveTo(5, 10.5f);
                arc.lineTo(14, 10.5f);
                arc.cubicTo(18.5f, 10.5f, 20, 13.5f, 20, 16);
                arc.cubicTo(20, 18.5f, 18.5f, 20, 16, 20);
                arc.lineTo(10, 20);
                canvas.drawPath(arc, paint);
                break;
            }
            case PLUS: {
                canvas.drawLine(12, 5, 12, 19, paint);
                canvas.drawLine(5, 12, 19, 12, paint);
                break;
            }
            case SORT: {
                canvas.drawLine(5, 7, 19, 7, paint);
                canvas.drawLine(5, 12, 15, 12, paint);
                canvas.drawLine(5, 17, 11, 17, paint);
                break;
            }
            case GRID: {
                for (int r = 0; r < 3; r++) {
                    for (int c = 0; c < 3; c++) {
                        float x = 4.5f + c * 5.5f;
                        float y = 4.5f + r * 5.5f;
                        paint.setStyle(Paint.Style.FILL);
                        canvas.drawRoundRect(new RectF(x, y, x + 3.6f, y + 3.6f),
                                1f, 1f, paint);
                    }
                }
                break;
            }
            case LOCK: {
                canvas.drawRoundRect(new RectF(5.5f, 10.5f, 18.5f, 20), 2f, 2f, paint);
                Path shackle = new Path();
                shackle.moveTo(8.5f, 10.5f);
                shackle.lineTo(8.5f, 8);
                shackle.cubicTo(8.5f, 5.5f, 10, 4, 12, 4);
                shackle.cubicTo(14, 4, 15.5f, 5.5f, 15.5f, 8);
                shackle.lineTo(15.5f, 10.5f);
                canvas.drawPath(shackle, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(12, 15.2f, 1.7f, paint);
                break;
            }
            case SPARKLES: {
                star(canvas, 10, 11, 6.5f);
                star(canvas, 17.5f, 5.5f, 3f);
                star(canvas, 18, 16.5f, 2.4f);
                break;
            }
            case PLAY: {
                Path play = new Path();
                play.moveTo(8, 5.5f);
                play.lineTo(19, 12);
                play.lineTo(8, 18.5f);
                play.close();
                paint.setStyle(Paint.Style.FILL);
                canvas.drawPath(play, paint);
                break;
            }
            case SIMILAR: {
                canvas.drawRoundRect(new RectF(8, 8, 20, 20), 2f, 2f, paint);
                canvas.drawRoundRect(new RectF(4, 4, 16, 16), 2f, 2f, paint);
                break;
            }
            case CAMERA: {
                canvas.drawRoundRect(new RectF(3, 7.5f, 21, 19), 2.5f, 2.5f, paint);
                Path bump = new Path();
                bump.moveTo(8.5f, 7.5f);
                bump.lineTo(10, 5);
                bump.lineTo(14, 5);
                bump.lineTo(15.5f, 7.5f);
                canvas.drawPath(bump, paint);
                canvas.drawCircle(12, 13.2f, 3.4f, paint);
                break;
            }
            case FILTER: {
                Path funnel = new Path();
                funnel.moveTo(4, 5);
                funnel.lineTo(20, 5);
                funnel.lineTo(14, 12.5f);
                funnel.lineTo(14, 19);
                funnel.lineTo(10, 17);
                funnel.lineTo(10, 12.5f);
                funnel.close();
                canvas.drawPath(funnel, paint);
                break;
            }
            case MOON: {
                Path moon = new Path();
                moon.moveTo(19.5f, 14.5f);
                moon.cubicTo(17.5f, 17.5f, 14.5f, 19.5f, 11, 19.5f);
                moon.cubicTo(6.5f, 19.5f, 4, 16, 4, 11.8f);
                moon.cubicTo(4, 8, 6.5f, 5, 10.5f, 4.5f);
                moon.cubicTo(9, 6.5f, 8.5f, 9, 10, 11);
                moon.cubicTo(11.8f, 13.5f, 15.5f, 14.8f, 19.5f, 14.5f);
                moon.close();
                canvas.drawPath(moon, paint);
                break;
            }
            case PALETTE: {
                canvas.drawCircle(12, 12, 8.5f, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(8.5f, 9.5f, 1.5f, paint);
                canvas.drawCircle(13.5f, 7.5f, 1.5f, paint);
                canvas.drawCircle(16.5f, 11.5f, 1.5f, paint);
                canvas.drawCircle(9, 15.5f, 1.5f, paint);
                break;
            }
            case CALENDAR: {
                canvas.drawRoundRect(new RectF(4, 5.5f, 20, 20), 2.5f, 2.5f, paint);
                canvas.drawLine(4, 10, 20, 10, paint);
                canvas.drawLine(8, 3.5f, 8, 7.5f, paint);
                canvas.drawLine(16, 3.5f, 16, 7.5f, paint);
                break;
            }
            case SUN: {
                canvas.drawCircle(12, 12, 4f, paint);
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4;
                    canvas.drawLine(
                            12 + (float) Math.cos(a) * 6.8f,
                            12 + (float) Math.sin(a) * 6.8f,
                            12 + (float) Math.cos(a) * 9.4f,
                            12 + (float) Math.sin(a) * 9.4f, paint);
                }
                break;
            }
            case SHIELD: {
                Path shield = new Path();
                shield.moveTo(12, 3.5f);
                shield.lineTo(19, 6);
                shield.lineTo(19, 11.5f);
                shield.cubicTo(19, 16.5f, 16, 19.2f, 12, 20.5f);
                shield.cubicTo(8, 19.2f, 5, 16.5f, 5, 11.5f);
                shield.lineTo(5, 6);
                shield.close();
                canvas.drawPath(shield, paint);
                break;
            }
            case INFO: {
                canvas.drawCircle(12, 12, 8.5f, paint);
                canvas.drawLine(12, 11, 12, 16.5f, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(12, 7.8f, 1.4f, paint);
                break;
            }
            case CHEVRON: {
                Path chevron = new Path();
                chevron.moveTo(9, 5.5f);
                chevron.lineTo(15.5f, 12);
                chevron.lineTo(9, 18.5f);
                canvas.drawPath(chevron, paint);
                break;
            }
            case DICE: {
                canvas.drawRoundRect(new RectF(4, 4, 20, 20), 3.5f, 3.5f, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(8.5f, 8.5f, 1.6f, paint);
                canvas.drawCircle(15.5f, 8.5f, 1.6f, paint);
                canvas.drawCircle(12, 12, 1.6f, paint);
                canvas.drawCircle(8.5f, 15.5f, 1.6f, paint);
                canvas.drawCircle(15.5f, 15.5f, 1.6f, paint);
                break;
            }
            case COPY: {
                canvas.drawRoundRect(new RectF(9, 9, 20, 20), 2f, 2f, paint);
                Path back = new Path();
                back.moveTo(15, 9);
                back.lineTo(15, 6);
                back.cubicTo(15, 4.8f, 14.2f, 4, 13, 4);
                back.lineTo(6, 4);
                back.cubicTo(4.8f, 4, 4, 4.8f, 4, 6);
                back.lineTo(4, 13);
                back.cubicTo(4, 14.2f, 4.8f, 15, 6, 15);
                back.lineTo(9, 15);
                canvas.drawPath(back, paint);
                break;
            }
            case PAUSE: {
                paint.setStyle(Paint.Style.FILL);
                canvas.drawRoundRect(new RectF(6, 5, 10, 19), 1.5f, 1.5f, paint);
                canvas.drawRoundRect(new RectF(14, 5, 18, 19), 1.5f, 1.5f, paint);
                break;
            }
            case EXPAND: {
                Path up = new Path();
                up.moveTo(7, 9.5f);
                up.lineTo(12, 5);
                up.lineTo(17, 9.5f);
                canvas.drawPath(up, paint);
                Path down = new Path();
                down.moveTo(7, 14.5f);
                down.lineTo(12, 19);
                down.lineTo(17, 14.5f);
                canvas.drawPath(down, paint);
                break;
            }

            case PENCIL: {
                Path pencil = new Path();
                pencil.moveTo(4.5f, 19.5f);
                pencil.lineTo(5.6f, 15.4f);
                pencil.lineTo(16.2f, 4.8f);
                pencil.lineTo(19.2f, 7.8f);
                pencil.lineTo(8.6f, 18.4f);
                pencil.close();
                canvas.drawPath(pencil, paint);
                canvas.drawLine(14.4f, 6.6f, 17.4f, 9.6f, paint);
                break;
            }
            case EYE_OFF: {
                Path eye = new Path();
                eye.moveTo(3, 12);
                eye.cubicTo(6, 6.5f, 9.5f, 4.5f, 12, 4.5f);
                eye.cubicTo(14.5f, 4.5f, 18, 6.5f, 21, 12);
                eye.cubicTo(18, 17.5f, 14.5f, 19.5f, 12, 19.5f);
                eye.cubicTo(9.5f, 19.5f, 6, 17.5f, 3, 12);
                eye.close();
                canvas.drawPath(eye, paint);
                canvas.drawCircle(12, 12, 3.2f, paint);
                canvas.drawLine(4.5f, 4.5f, 19.5f, 19.5f, paint);
                break;
            }
            case SHARE: {
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(6, 12, 2.6f, paint);
                canvas.drawCircle(17.5f, 5.5f, 2.6f, paint);
                canvas.drawCircle(17.5f, 18.5f, 2.6f, paint);
                paint.setStyle(Paint.Style.STROKE);
                canvas.drawLine(8.2f, 10.8f, 15.3f, 6.7f, paint);
                canvas.drawLine(8.2f, 13.2f, 15.3f, 17.3f, paint);
                break;
            }
            case MORE: {
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(12, 5.5f, 1.9f, paint);
                canvas.drawCircle(12, 12, 1.9f, paint);
                canvas.drawCircle(12, 18.5f, 1.9f, paint);
                break;
            }
            case LENS: {
                canvas.drawCircle(12, 12, 8.5f, paint);
                canvas.drawCircle(12, 12, 3.4f, paint);
                canvas.drawLine(12, 3.5f, 12, 8.6f, paint);
                canvas.drawLine(19.4f, 16.2f, 15, 13.7f, paint);
                canvas.drawLine(4.6f, 16.2f, 9, 13.7f, paint);
                break;
            }
            case ROTATE: {
                Path arc = new Path();
                arc.addArc(new RectF(4.5f, 4.5f, 19.5f, 19.5f), -40, 290);
                canvas.drawPath(arc, paint);
                Path head = new Path();
                head.moveTo(19.8f, 3.8f);
                head.lineTo(19.6f, 8.6f);
                head.lineTo(15f, 7.2f);
                head.close();
                paint.setStyle(Paint.Style.FILL);
                canvas.drawPath(head, paint);
                break;
            }
            case WALLPAPER: {
                canvas.drawRoundRect(new RectF(6.5f, 3.5f, 17.5f, 20.5f), 2f, 2f, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(10.5f, 8.5f, 1.4f, paint);
                Path m = new Path();
                m.moveTo(7.5f, 18.5f);
                m.lineTo(11.5f, 13.5f);
                m.lineTo(14f, 16f);
                m.lineTo(15.5f, 14.5f);
                m.lineTo(16.5f, 18.5f);
                m.close();
                canvas.drawPath(m, paint);
                break;
            }
            case OPEN_WITH: {
                canvas.drawRoundRect(new RectF(4.5f, 9.5f, 14.5f, 19.5f), 2f, 2f, paint);
                canvas.drawLine(13, 4.5f, 19.5f, 4.5f, paint);
                canvas.drawLine(19.5f, 4.5f, 19.5f, 11f, paint);
                canvas.drawLine(19.5f, 4.5f, 10.5f, 13.5f, paint);
                break;
            }
            case CROP: {
                canvas.drawLine(7, 3.5f, 7, 17f, paint);
                canvas.drawLine(7, 17f, 20.5f, 17f, paint);
                canvas.drawLine(17, 20.5f, 17, 7f, paint);
                canvas.drawLine(17, 7f, 3.5f, 7f, paint);
                break;
            }
            case ADJUST: {
                canvas.drawLine(4.5f, 8f, 19.5f, 8f, paint);
                canvas.drawCircle(15f, 8f, 2.6f, paint);
                canvas.drawLine(4.5f, 16f, 19.5f, 16f, paint);
                canvas.drawCircle(9f, 16f, 2.6f, paint);
                break;
            }
            case MARKUP: {
                Path nib = new Path();
                nib.moveTo(5, 19f);
                nib.cubicTo(7, 12f, 12, 6f, 19, 4.5f);
                nib.cubicTo(18, 12f, 13, 17.5f, 6.5f, 19.5f);
                nib.close();
                canvas.drawPath(nib, paint);
                canvas.drawLine(5, 19f, 9.5f, 14.5f, paint);
                break;
            }
            case REDO: {
                Path redo = new Path();
                redo.moveTo(15.5f, 6.5f);
                redo.lineTo(19.5f, 10.5f);
                redo.lineTo(15.5f, 14.5f);
                canvas.drawPath(redo, paint);
                Path arc2 = new Path();
                arc2.moveTo(19, 10.5f);
                arc2.lineTo(10, 10.5f);
                arc2.cubicTo(5.5f, 10.5f, 4, 13.5f, 4, 16);
                arc2.cubicTo(4, 18.5f, 5.5f, 20, 8, 20);
                arc2.lineTo(14, 20);
                canvas.drawPath(arc2, paint);
                break;
            }
            case COMPARE: {
                canvas.drawRoundRect(new RectF(4, 5f, 20, 19f), 2f, 2f, paint);
                canvas.drawLine(12, 5f, 12, 19f, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawRect(new RectF(12, 5f, 20, 19f), paint);
                break;
            }
            case BACK: {
                Path back = new Path();
                back.moveTo(14.5f, 5f);
                back.lineTo(8, 12f);
                back.lineTo(14.5f, 19f);
                paint.setStrokeWidth(2.4f);
                canvas.drawPath(back, paint);
                break;
            }
            case FULLSCREEN: {
                canvas.drawLine(4, 9f, 4, 4f, paint);
                canvas.drawLine(4, 4f, 9, 4f, paint);
                canvas.drawLine(15, 4f, 20, 4f, paint);
                canvas.drawLine(20, 4f, 20, 9f, paint);
                canvas.drawLine(20, 15f, 20, 20f, paint);
                canvas.drawLine(20, 20f, 15, 20f, paint);
                canvas.drawLine(9, 20f, 4, 20f, paint);
                canvas.drawLine(4, 20f, 4, 15f, paint);
                break;
            }
            case FLIP_H: {
                canvas.drawLine(12, 4f, 12, 20f, paint);
                Path left = new Path();
                left.moveTo(9.5f, 7f);
                left.lineTo(4.5f, 12f);
                left.lineTo(9.5f, 17f);
                left.close();
                canvas.drawPath(left, paint);
                Path right = new Path();
                right.moveTo(14.5f, 7f);
                right.lineTo(19.5f, 12f);
                right.lineTo(14.5f, 17f);
                right.close();
                canvas.drawPath(right, paint);
                break;
            }
            case FLIP_V: {
                canvas.drawLine(4f, 12f, 20f, 12f, paint);
                Path up = new Path();
                up.moveTo(7f, 9.5f);
                up.lineTo(12f, 4.5f);
                up.lineTo(17f, 9.5f);
                up.close();
                canvas.drawPath(up, paint);
                Path down = new Path();
                down.moveTo(7f, 14.5f);
                down.lineTo(12f, 19.5f);
                down.lineTo(17f, 14.5f);
                down.close();
                canvas.drawPath(down, paint);
                break;
            }
            case MOVE: {
                // Dossier + flèche, comme l'action Déplacer du panneau.
                Path folder = new Path();
                folder.moveTo(3.5f, 6.5f);
                folder.lineTo(9.5f, 6.5f);
                folder.lineTo(11.5f, 9f);
                folder.lineTo(20.5f, 9f);
                folder.lineTo(20.5f, 18.5f);
                folder.lineTo(3.5f, 18.5f);
                folder.close();
                canvas.drawPath(folder, paint);
                canvas.drawLine(9f, 14f, 15f, 14f, paint);
                Path arrow = new Path();
                arrow.moveTo(13f, 11.5f);
                arrow.lineTo(15.5f, 14f);
                arrow.lineTo(13f, 16.5f);
                canvas.drawPath(arrow, paint);
                break;
            }
            default:
                canvas.drawCircle(12, 12, 7, paint);
        }
    }

    private void star(Canvas canvas, float cx, float cy, float r) {
        Path star = new Path();
        float inner = r * 0.28f;
        star.moveTo(cx, cy - r);
        star.lineTo(cx + inner, cy - inner);
        star.lineTo(cx + r, cy);
        star.lineTo(cx + inner, cy + inner);
        star.lineTo(cx, cy + r);
        star.lineTo(cx - inner, cy + inner);
        star.lineTo(cx - r, cy);
        star.lineTo(cx - inner, cy - inner);
        star.close();
        Paint.Style old = paint.getStyle();
        paint.setStyle(Paint.Style.FILL);
        canvas.drawPath(star, paint);
        paint.setStyle(old);
    }
}
