package fr.dartist.supergallery;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/**
 * Icônes vectorielles dessinées en code (tracés originaux, aucun asset
 * repris), grille 24x24, trait fin, extrémités et jonctions rondes,
 * coins arrondis. Style 0.7.0 restauré en 0.7.1 après rejet du verre
 * dépoli ; flèches haut/bas conservées dans ce style. Teinté par
 * l'appelant (accent/thème) ; {@link #setFilled} = état actif plein.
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
    /** Nouvelles en 0.7.1 : défilement rapide et section captures. */
    public static final int CHEVRON_UP = 47;
    public static final int CHEVRON_DOWN = 48;
    public static final int CLOCK = 49;
    public static final int FOLDER = 50;
    public static final int BELL = 51;
    public static final int VIDEO = 52;
    public static final int STICKER = 53;
    /** Supprimer (corbeille ✕), icône verre fournie par l'utilisateur. */
    public static final int DELETE = 54;

    /** Nombre d'icônes du jeu (planche de présentation). */
    public static final int COUNT = 55;

    /**
     * Icônes verre fournies par l'utilisateur (0.7.1) : 12 actions
     * principales en PNG dans assets/icons/dark|light, variante selon
     * le thème. Les autres icônes restent les glyphes 0.7.0.
     */
    private static volatile boolean darkTheme = true;
    private static final java.util.Map<String, Bitmap> GLASS_CACHE =
            new java.util.HashMap<>();

    public static void setDarkTheme(boolean dark) {
        darkTheme = dark;
    }

    private String glassAsset() {
        switch (type) {
            case PHOTO: return "photos";
            case ALBUMS: return "albums";
            case SEARCH: return "search";
            case SETTINGS: return "settings";
            case TRASH: return "trash";
            case DELETE: return "delete";
            case HEART: return "heart";
            case SHARE: return "share";
            case COPY: return "copy";
            case MOVE: return "move";
            case INFO: return "info";
            case PENCIL: return "pencil";
            default: return null;
        }
    }

    private Bitmap glassBitmap() {
        String name = glassAsset();
        if (name == null) return null;
        String path = "icons/" + (darkTheme ? "dark" : "light")
                + "/" + name + ".png";
        synchronized (GLASS_CACHE) {
            Bitmap cached = GLASS_CACHE.get(path);
            if (cached != null) return cached;
            try (java.io.InputStream in =
                    getContext().getAssets().open(path)) {
                Bitmap bitmap = BitmapFactory.decodeStream(in);
                if (bitmap != null) GLASS_CACHE.put(path, bitmap);
                return bitmap;
            } catch (Exception e) {
                return null; // repli glyphe dessiné
            }
        }
    }

    private int type;
    private int glyphColor;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean filled;

    public IconView(Context context, int type, int color) {
        super(context);
        this.type = type;
        this.glyphColor = color;
        paint.setColor(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    public void setIconColor(int color) {
        glyphColor = color;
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

    private void stroke() {
        paint.setStyle(Paint.Style.STROKE);
    }

    private void fill() {
        paint.setStyle(Paint.Style.FILL);
    }

    private Path path(float... points) {
        Path p = new Path();
        p.moveTo(points[0], points[1]);
        for (int i = 2; i + 1 < points.length; i += 2) {
            p.lineTo(points[i], points[i + 1]);
        }
        return p;
    }

    private void line(Canvas canvas, float x1, float y1, float x2, float y2) {
        canvas.drawLine(x1, y1, x2, y2, paint);
    }

    private void roundRect(Canvas canvas, float l, float t, float r, float b,
                           float radius) {
        canvas.drawRoundRect(new RectF(l, t, r, b), radius, radius, paint);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float size = Math.min(getWidth(), getHeight());
        if (size <= 0) return;
        Bitmap glass = glassBitmap();
        if (glass != null) {
            float left = (getWidth() - size) / 2f;
            float top = (getHeight() - size) / 2f;
            paint.setStyle(Paint.Style.FILL);
            canvas.drawBitmap(glass, null,
                    new RectF(left, top, left + size, top + size), paint);
            return;
        }
        float scale = size / 24f;
        canvas.translate((getWidth() - size) / 2f, (getHeight() - size) / 2f);
        canvas.scale(scale, scale);
        paint.setColor(glyphColor);
        // Style 0.7.0 restauré (0.7.1) : glyphe seul, couleur de
        // l'appelant respectée, trait fin. Le verre dépoli essayé
        // en 0.7.1 a été rejeté par l'utilisateur ; seules les
        // flèches haut/bas nouvelles sont conservées, dans ce style.
        paint.setStrokeWidth(2.0f);
        if (filled) fill(); else stroke();

        switch (type) {
            case PHOTO: {
                stroke();
                roundRect(canvas, 3, 4.5f, 21, 19.5f, 3f);
                fill();
                canvas.drawCircle(8.6f, 9.6f, 1.5f, paint);
                stroke();
                canvas.drawPath(path(3.8f, 17.8f, 9.4f, 12.6f, 13.4f, 16f,
                        15.8f, 13.8f, 20.2f, 17.8f), paint);
                break;
            }
            case ALBUMS: {
                // Deux cartes empilées, celle de devant pleine image.
                stroke();
                canvas.drawPath(path(8.5f, 3.8f, 17.2f, 3.8f, 20.2f, 6.8f,
                        20.2f, 15.5f), paint);
                roundRect(canvas, 3.8f, 8.5f, 15.5f, 20.2f, 2.6f);
                fill();
                canvas.drawCircle(7.6f, 12.4f, 1.3f, paint);
                stroke();
                canvas.drawPath(path(4.6f, 18.6f, 9f, 14.8f, 11.8f, 17.2f,
                        13.4f, 15.8f, 14.8f, 18.6f), paint);
                break;
            }
            case SEARCH: {
                stroke();
                canvas.drawCircle(10.8f, 10.8f, 6.3f, paint);
                line(canvas, 15.6f, 15.6f, 20.4f, 20.4f);
                break;
            }
            case SETTINGS: {
                // Engrenage : anneau + 8 dents courtes et régulières.
                stroke();
                canvas.drawCircle(12, 12, 6.6f, paint);
                canvas.drawCircle(12, 12, 2.6f, paint);
                paint.setStrokeWidth(2.6f);
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4 + Math.PI / 8;
                    line(canvas,
                            12 + (float) Math.cos(a) * 7.4f,
                            12 + (float) Math.sin(a) * 7.4f,
                            12 + (float) Math.cos(a) * 9.4f,
                            12 + (float) Math.sin(a) * 9.4f);
                }
                break;
            }
            case DELETE:
            case TRASH: {
                stroke();
                line(canvas, 4, 6.8f, 20, 6.8f);
                canvas.drawPath(path(9.2f, 6.8f, 9.2f, 4.6f, 14.8f, 4.6f,
                        14.8f, 6.8f), paint);
                Path bin = path(6, 6.8f, 6.9f, 18.6f, 7.6f, 19.6f,
                        16.4f, 19.6f, 17.1f, 18.6f, 18, 6.8f);
                canvas.drawPath(bin, paint);
                if (!filled) {
                    line(canvas, 9.8f, 10.4f, 10.1f, 16.2f);
                    line(canvas, 14.2f, 10.4f, 13.9f, 16.2f);
                }
                break;
            }
            case HEART: {
                Path heart = new Path();
                heart.moveTo(12, 20);
                heart.cubicTo(6.2f, 16.2f, 3.6f, 13.2f, 3.6f, 9.8f);
                heart.cubicTo(3.6f, 6.8f, 5.8f, 4.8f, 8.4f, 4.8f);
                heart.cubicTo(10.1f, 4.8f, 11.4f, 5.7f, 12, 7);
                heart.cubicTo(12.6f, 5.7f, 13.9f, 4.8f, 15.6f, 4.8f);
                heart.cubicTo(18.2f, 4.8f, 20.4f, 6.8f, 20.4f, 9.8f);
                heart.cubicTo(20.4f, 13.2f, 17.8f, 16.2f, 12, 20);
                heart.close();
                canvas.drawPath(heart, paint);
                break;
            }
            case CHECK: {
                stroke();
                paint.setStrokeWidth(2.4f);
                canvas.drawPath(path(4.6f, 12.6f, 9.6f, 17.4f, 19.4f, 6.8f),
                        paint);
                break;
            }
            case CLOSE: {
                stroke();
                line(canvas, 6.2f, 6.2f, 17.8f, 17.8f);
                line(canvas, 17.8f, 6.2f, 6.2f, 17.8f);
                break;
            }
            case UNDO: {
                stroke();
                canvas.drawPath(path(9, 5.6f, 4.8f, 9.8f, 9, 14), paint);
                Path arc = new Path();
                arc.moveTo(5.4f, 9.8f);
                arc.lineTo(13.6f, 9.8f);
                arc.cubicTo(17.4f, 9.8f, 19.6f, 12.4f, 19.6f, 15.4f);
                arc.cubicTo(19.6f, 18.2f, 17.6f, 19.8f, 14.8f, 19.8f);
                arc.lineTo(10.4f, 19.8f);
                canvas.drawPath(arc, paint);
                break;
            }
            case REDO: {
                stroke();
                canvas.drawPath(path(15, 5.6f, 19.2f, 9.8f, 15, 14), paint);
                Path arc = new Path();
                arc.moveTo(18.6f, 9.8f);
                arc.lineTo(10.4f, 9.8f);
                arc.cubicTo(6.6f, 9.8f, 4.4f, 12.4f, 4.4f, 15.4f);
                arc.cubicTo(4.4f, 18.2f, 6.4f, 19.8f, 9.2f, 19.8f);
                arc.lineTo(13.6f, 19.8f);
                canvas.drawPath(arc, paint);
                break;
            }
            case PLUS: {
                stroke();
                line(canvas, 12, 5, 12, 19);
                line(canvas, 5, 12, 19, 12);
                break;
            }
            case SORT: {
                // Barres décroissantes + flèche de sens.
                stroke();
                line(canvas, 4, 6.4f, 14.5f, 6.4f);
                line(canvas, 4, 12, 11.5f, 12);
                line(canvas, 4, 17.6f, 8.5f, 17.6f);
                line(canvas, 18.4f, 5.4f, 18.4f, 17.4f);
                canvas.drawPath(path(15.6f, 14.8f, 18.4f, 18.2f, 21.2f, 14.8f),
                        paint);
                break;
            }
            case GRID: {
                stroke();
                roundRect(canvas, 4, 4, 10.8f, 10.8f, 2f);
                roundRect(canvas, 13.2f, 4, 20, 10.8f, 2f);
                roundRect(canvas, 4, 13.2f, 10.8f, 20, 2f);
                roundRect(canvas, 13.2f, 13.2f, 20, 20, 2f);
                break;
            }
            case LOCK: {
                stroke();
                roundRect(canvas, 5.4f, 10.6f, 18.6f, 20, 2.6f);
                Path shackle = new Path();
                shackle.moveTo(8.4f, 10.6f);
                shackle.lineTo(8.4f, 8.2f);
                shackle.cubicTo(8.4f, 5.8f, 10, 4.2f, 12, 4.2f);
                shackle.cubicTo(14, 4.2f, 15.6f, 5.8f, 15.6f, 8.2f);
                shackle.lineTo(15.6f, 10.6f);
                canvas.drawPath(shackle, paint);
                fill();
                canvas.drawCircle(12, 14.8f, 1.6f, paint);
                line(canvas, 12, 15.6f, 12, 17.4f);
                break;
            }
            case SPARKLES: {
                star(canvas, 10.4f, 11.6f, 6.2f);
                star(canvas, 17.8f, 5.6f, 2.9f);
                star(canvas, 18.4f, 16.8f, 2.3f);
                break;
            }
            case PLAY: {
                Path play = new Path();
                play.moveTo(8.2f, 5.8f);
                play.lineTo(18.6f, 12);
                play.lineTo(8.2f, 18.2f);
                play.close();
                fill();
                canvas.drawPath(play, paint);
                break;
            }
            case PAUSE: {
                fill();
                roundRect(canvas, 6.4f, 5.2f, 10.2f, 18.8f, 1.6f);
                roundRect(canvas, 13.8f, 5.2f, 17.6f, 18.8f, 1.6f);
                break;
            }
            case SIMILAR: {
                stroke();
                roundRect(canvas, 8.6f, 8.6f, 20, 20, 2.6f);
                roundRect(canvas, 4, 4, 15.4f, 15.4f, 2.6f);
                fill();
                canvas.drawCircle(8.2f, 8.2f, 1.2f, paint);
                break;
            }
            case CAMERA: {
                stroke();
                roundRect(canvas, 3, 7.6f, 21, 19.4f, 3f);
                canvas.drawPath(path(8.4f, 7.6f, 9.8f, 5f, 14.2f, 5f,
                        15.6f, 7.6f), paint);
                canvas.drawCircle(12, 13.5f, 3.5f, paint);
                fill();
                canvas.drawCircle(17.8f, 10.8f, 1f, paint);
                break;
            }
            case FILTER: {
                stroke();
                Path funnel = path(4.2f, 5, 19.8f, 5, 14.2f, 12.2f,
                        14.2f, 18.8f, 9.8f, 16.8f, 9.8f, 12.2f);
                funnel.close();
                canvas.drawPath(funnel, paint);
                break;
            }
            case MOON: {
                Path moon = new Path();
                moon.moveTo(19.8f, 14.8f);
                moon.cubicTo(17.8f, 17.8f, 14.8f, 19.8f, 11.4f, 19.8f);
                moon.cubicTo(6.9f, 19.8f, 4.2f, 16.4f, 4.2f, 12.2f);
                moon.cubicTo(4.2f, 8.2f, 6.8f, 5.2f, 10.6f, 4.4f);
                moon.cubicTo(9.2f, 6.6f, 8.8f, 9.4f, 10.2f, 11.6f);
                moon.cubicTo(12, 14.2f, 15.8f, 15.2f, 19.8f, 14.8f);
                moon.close();
                canvas.drawPath(moon, paint);
                break;
            }
            case PALETTE: {
                stroke();
                canvas.drawCircle(12, 12, 8.2f, paint);
                fill();
                canvas.drawCircle(8.4f, 9.6f, 1.5f, paint);
                canvas.drawCircle(13.2f, 7.4f, 1.5f, paint);
                canvas.drawCircle(16.4f, 11.4f, 1.5f, paint);
                canvas.drawCircle(9.2f, 15.6f, 1.5f, paint);
                stroke();
                canvas.drawCircle(14.8f, 15.8f, 1.9f, paint);
                break;
            }
            case CALENDAR: {
                stroke();
                roundRect(canvas, 4, 5.6f, 20, 20, 2.8f);
                line(canvas, 4, 10.2f, 20, 10.2f);
                line(canvas, 8, 3.6f, 8, 7.4f);
                line(canvas, 16, 3.6f, 16, 7.4f);
                fill();
                canvas.drawCircle(8.2f, 14.2f, 1.1f, paint);
                canvas.drawCircle(12, 14.2f, 1.1f, paint);
                canvas.drawCircle(15.8f, 14.2f, 1.1f, paint);
                canvas.drawCircle(8.2f, 17.4f, 1.1f, paint);
                canvas.drawCircle(12, 17.4f, 1.1f, paint);
                break;
            }
            case SUN: {
                stroke();
                canvas.drawCircle(12, 12, 4.1f, paint);
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4;
                    line(canvas,
                            12 + (float) Math.cos(a) * 6.9f,
                            12 + (float) Math.sin(a) * 6.9f,
                            12 + (float) Math.cos(a) * 9.2f,
                            12 + (float) Math.sin(a) * 9.2f);
                }
                break;
            }
            case SHIELD: {
                stroke();
                Path shield = new Path();
                shield.moveTo(12, 3.6f);
                shield.lineTo(18.8f, 5.8f);
                shield.lineTo(18.8f, 11.4f);
                shield.cubicTo(18.8f, 16.2f, 16, 19f, 12, 20.4f);
                shield.cubicTo(8, 19f, 5.2f, 16.2f, 5.2f, 11.4f);
                shield.lineTo(5.2f, 5.8f);
                shield.close();
                canvas.drawPath(shield, paint);
                canvas.drawPath(path(9.2f, 11.8f, 11.2f, 13.8f, 14.9f, 9.8f),
                        paint);
                break;
            }
            case INFO: {
                stroke();
                canvas.drawCircle(12, 12, 8.4f, paint);
                line(canvas, 12, 11.2f, 12, 16.4f);
                fill();
                canvas.drawCircle(12, 7.9f, 1.35f, paint);
                break;
            }
            case CHEVRON: {
                stroke();
                paint.setStrokeWidth(2.3f);
                canvas.drawPath(path(9.4f, 5.6f, 15.4f, 12, 9.4f, 18.4f),
                        paint);
                break;
            }
            case BACK: {
                stroke();
                paint.setStrokeWidth(2.3f);
                canvas.drawPath(path(14.6f, 5.6f, 8.6f, 12, 14.6f, 18.4f),
                        paint);
                break;
            }
            case CHEVRON_UP: {
                stroke();
                paint.setStrokeWidth(2.5f);
                canvas.drawPath(path(5.8f, 15.4f, 12, 8.8f, 18.2f, 15.4f),
                        paint);
                break;
            }
            case CHEVRON_DOWN: {
                stroke();
                paint.setStrokeWidth(2.5f);
                canvas.drawPath(path(5.8f, 8.6f, 12, 15.2f, 18.2f, 8.6f),
                        paint);
                break;
            }
            case EXPAND: {
                stroke();
                paint.setStrokeWidth(2.3f);
                canvas.drawPath(path(7, 9.6f, 12, 4.8f, 17, 9.6f), paint);
                canvas.drawPath(path(7, 14.4f, 12, 19.2f, 17, 14.4f), paint);
                break;
            }
            case DICE: {
                stroke();
                roundRect(canvas, 4.2f, 4.2f, 19.8f, 19.8f, 4f);
                fill();
                canvas.drawCircle(8.6f, 8.6f, 1.55f, paint);
                canvas.drawCircle(15.4f, 8.6f, 1.55f, paint);
                canvas.drawCircle(12, 12, 1.55f, paint);
                canvas.drawCircle(8.6f, 15.4f, 1.55f, paint);
                canvas.drawCircle(15.4f, 15.4f, 1.55f, paint);
                break;
            }
            case COPY: {
                stroke();
                roundRect(canvas, 9.2f, 9.2f, 20, 20, 2.6f);
                Path back = new Path();
                back.moveTo(15.4f, 9.2f);
                back.lineTo(15.4f, 6.4f);
                back.cubicTo(15.4f, 5.1f, 14.5f, 4.2f, 13.2f, 4.2f);
                back.lineTo(6.4f, 4.2f);
                back.cubicTo(5.1f, 4.2f, 4.2f, 5.1f, 4.2f, 6.4f);
                back.lineTo(4.2f, 13.2f);
                back.cubicTo(4.2f, 14.5f, 5.1f, 15.4f, 6.4f, 15.4f);
                back.lineTo(9.2f, 15.4f);
                canvas.drawPath(back, paint);
                break;
            }
            case PENCIL: {
                stroke();
                Path pencil = path(4.8f, 19.2f, 5.8f, 15.2f, 16.4f, 4.6f,
                        19.4f, 7.6f, 8.8f, 18.2f);
                pencil.close();
                canvas.drawPath(pencil, paint);
                line(canvas, 14.6f, 6.4f, 17.6f, 9.4f);
                break;
            }
            case EYE_OFF: {
                stroke();
                Path eye = new Path();
                eye.moveTo(3.2f, 12);
                eye.cubicTo(5.8f, 7, 9.2f, 5, 12, 5);
                eye.cubicTo(14.8f, 5, 18.2f, 7, 20.8f, 12);
                eye.cubicTo(18.2f, 17, 14.8f, 19, 12, 19);
                eye.cubicTo(9.2f, 19, 5.8f, 17, 3.2f, 12);
                eye.close();
                canvas.drawPath(eye, paint);
                canvas.drawCircle(12, 12, 3.1f, paint);
                line(canvas, 4.6f, 4.6f, 19.4f, 19.4f);
                break;
            }
            case SHARE: {
                stroke();
                line(canvas, 8.4f, 10.7f, 15.2f, 6.8f);
                line(canvas, 8.4f, 13.3f, 15.2f, 17.2f);
                canvas.drawCircle(6, 12, 2.7f, paint);
                canvas.drawCircle(17.6f, 5.6f, 2.7f, paint);
                canvas.drawCircle(17.6f, 18.4f, 2.7f, paint);
                break;
            }
            case MORE: {
                fill();
                canvas.drawCircle(12, 5.4f, 1.9f, paint);
                canvas.drawCircle(12, 12, 1.9f, paint);
                canvas.drawCircle(12, 18.6f, 1.9f, paint);
                break;
            }
            case LENS: {
                stroke();
                canvas.drawCircle(12, 12, 8.4f, paint);
                canvas.drawCircle(12, 12, 3.6f, paint);
                line(canvas, 12, 3.6f, 12, 8.4f);
                line(canvas, 19.3f, 16.2f, 15.1f, 13.8f);
                line(canvas, 4.7f, 16.2f, 8.9f, 13.8f);
                break;
            }
            case ROTATE: {
                stroke();
                Path arc = new Path();
                arc.addArc(new RectF(4.6f, 4.6f, 19.4f, 19.4f), -45, 285);
                canvas.drawPath(arc, paint);
                canvas.drawPath(path(19.9f, 3.9f, 19.7f, 8.8f, 15f, 7.3f),
                        paint);
                break;
            }
            case WALLPAPER: {
                stroke();
                roundRect(canvas, 6.6f, 3.4f, 17.4f, 20.6f, 2.6f);
                fill();
                canvas.drawCircle(10.4f, 8.4f, 1.3f, paint);
                stroke();
                canvas.drawPath(path(7.6f, 18.4f, 11.4f, 13.8f, 13.8f, 16.2f,
                        15.2f, 14.8f, 16.4f, 18.4f), paint);
                break;
            }
            case OPEN_WITH: {
                stroke();
                Path box = new Path();
                box.moveTo(10.6f, 5.4f);
                box.lineTo(6.4f, 5.4f);
                box.cubicTo(5.1f, 5.4f, 4.2f, 6.3f, 4.2f, 7.6f);
                box.lineTo(4.2f, 17.6f);
                box.cubicTo(4.2f, 18.9f, 5.1f, 19.8f, 6.4f, 19.8f);
                box.lineTo(16.4f, 19.8f);
                box.cubicTo(17.7f, 19.8f, 18.6f, 18.9f, 18.6f, 17.6f);
                box.lineTo(18.6f, 13.4f);
                canvas.drawPath(box, paint);
                canvas.drawPath(path(13.4f, 4.2f, 19.8f, 4.2f, 19.8f, 10.6f),
                        paint);
                line(canvas, 19.4f, 4.6f, 11.4f, 12.6f);
                break;
            }
            case CROP: {
                stroke();
                canvas.drawPath(path(7, 3.8f, 7, 16.4f, 7.6f, 17, 20.2f, 17),
                        paint);
                canvas.drawPath(path(17, 20.2f, 17, 7.6f, 16.4f, 7, 3.8f, 7),
                        paint);
                break;
            }
            case ADJUST: {
                stroke();
                line(canvas, 4.4f, 7.4f, 19.6f, 7.4f);
                line(canvas, 4.4f, 12, 19.6f, 12);
                line(canvas, 4.4f, 16.6f, 19.6f, 16.6f);
                fill();
                canvas.drawCircle(15.4f, 7.4f, 2.5f, paint);
                canvas.drawCircle(8.6f, 12, 2.5f, paint);
                canvas.drawCircle(13.6f, 16.6f, 2.5f, paint);
                break;
            }
            case MARKUP: {
                stroke();
                Path nib = new Path();
                nib.moveTo(5.2f, 18.8f);
                nib.cubicTo(6.8f, 12.4f, 11.6f, 6.4f, 18.8f, 4.8f);
                nib.cubicTo(18, 12f, 13.2f, 17.2f, 6.8f, 19.2f);
                nib.close();
                canvas.drawPath(nib, paint);
                canvas.drawCircle(10.4f, 13.6f, 1.7f, paint);
                break;
            }
            case COMPARE: {
                stroke();
                roundRect(canvas, 4, 5, 20, 19, 2.8f);
                line(canvas, 12, 5, 12, 19);
                fill();
                Path half = new Path();
                half.moveTo(12, 6);
                half.lineTo(17.2f, 6);
                half.cubicTo(18.8f, 6, 19.2f, 7, 19.2f, 8.4f);
                half.lineTo(19.2f, 15.6f);
                half.cubicTo(19.2f, 17, 18.8f, 18, 17.2f, 18);
                half.lineTo(12, 18);
                half.close();
                canvas.drawPath(half, paint);
                break;
            }
            case FULLSCREEN: {
                stroke();
                canvas.drawPath(path(9.2f, 4.2f, 4.2f, 4.2f, 4.2f, 9.2f),
                        paint);
                canvas.drawPath(path(14.8f, 4.2f, 19.8f, 4.2f, 19.8f, 9.2f),
                        paint);
                canvas.drawPath(path(19.8f, 14.8f, 19.8f, 19.8f, 14.8f, 19.8f),
                        paint);
                canvas.drawPath(path(9.2f, 19.8f, 4.2f, 19.8f, 4.2f, 14.8f),
                        paint);
                break;
            }
            case FLIP_H: {
                stroke();
                line(canvas, 12, 4.2f, 12, 7.4f);
                line(canvas, 12, 10.4f, 12, 13.6f);
                line(canvas, 12, 16.6f, 12, 19.8f);
                Path left = path(9.4f, 7.2f, 4.6f, 12, 9.4f, 16.8f);
                left.close();
                canvas.drawPath(left, paint);
                Path right = path(14.6f, 7.2f, 19.4f, 12, 14.6f, 16.8f);
                right.close();
                canvas.drawPath(right, paint);
                break;
            }
            case FLIP_V: {
                stroke();
                line(canvas, 4.2f, 12, 7.4f, 12);
                line(canvas, 10.4f, 12, 13.6f, 12);
                line(canvas, 16.6f, 12, 19.8f, 12);
                Path up = path(7.2f, 9.4f, 12, 4.6f, 16.8f, 9.4f);
                up.close();
                canvas.drawPath(up, paint);
                Path down = path(7.2f, 14.6f, 12, 19.4f, 16.8f, 14.6f);
                down.close();
                canvas.drawPath(down, paint);
                break;
            }
            case MOVE: {
                stroke();
                folder(canvas);
                line(canvas, 8.8f, 14.6f, 14.6f, 14.6f);
                canvas.drawPath(path(12.6f, 12.2f, 15f, 14.6f, 12.6f, 17),
                        paint);
                break;
            }
            case FOLDER: {
                stroke();
                folder(canvas);
                break;
            }
            case CLOCK: {
                stroke();
                canvas.drawCircle(12, 12, 8.4f, paint);
                canvas.drawPath(path(12, 7.6f, 12, 12, 15.4f, 14), paint);
                break;
            }
            case BELL: {
                stroke();
                Path bell = new Path();
                bell.moveTo(6.2f, 16.8f);
                bell.cubicTo(7.4f, 15.4f, 7.8f, 13.8f, 7.8f, 11.4f);
                bell.cubicTo(7.8f, 7.8f, 9.6f, 5.6f, 12, 5.6f);
                bell.cubicTo(14.4f, 5.6f, 16.2f, 7.8f, 16.2f, 11.4f);
                bell.cubicTo(16.2f, 13.8f, 16.6f, 15.4f, 17.8f, 16.8f);
                bell.close();
                canvas.drawPath(bell, paint);
                canvas.drawPath(path(9.8f, 19.4f, 10.4f, 20.4f, 13.6f, 20.4f,
                        14.2f, 19.4f), paint);
                break;
            }
            case VIDEO: {
                stroke();
                roundRect(canvas, 3, 6, 15.6f, 18, 3f);
                Path cam = path(15.6f, 10.6f, 20.8f, 7.8f, 20.8f, 16.2f,
                        15.6f, 13.4f);
                cam.close();
                canvas.drawPath(cam, paint);
                break;
            }
            case STICKER: {
                stroke();
                Path sheet = new Path();
                sheet.moveTo(5.4f, 4.2f);
                sheet.lineTo(15.4f, 4.2f);
                sheet.cubicTo(17.6f, 4.2f, 19.2f, 5.8f, 19.2f, 8);
                sheet.lineTo(19.2f, 13.2f);
                sheet.lineTo(13.8f, 19.8f);
                sheet.lineTo(8.2f, 19.8f);
                sheet.cubicTo(6.6f, 19.8f, 5.4f, 18.6f, 5.4f, 17);
                sheet.close();
                canvas.drawPath(sheet, paint);
                canvas.drawPath(path(19.2f, 13.2f, 14.6f, 13.2f, 13.8f, 19.8f),
                        paint);
                star(canvas, 11.4f, 10.8f, 3.6f);
                break;
            }
            default:
                stroke();
                canvas.drawCircle(12, 12, 7, paint);
        }
    }

    private void folder(Canvas canvas) {
        Path folder = new Path();
        folder.moveTo(3.6f, 7.4f);
        folder.cubicTo(3.6f, 6.1f, 4.5f, 5.2f, 5.8f, 5.2f);
        folder.lineTo(9.6f, 5.2f);
        folder.lineTo(11.8f, 7.8f);
        folder.lineTo(18.2f, 7.8f);
        folder.cubicTo(19.5f, 7.8f, 20.4f, 8.7f, 20.4f, 10);
        folder.lineTo(20.4f, 17f);
        folder.cubicTo(20.4f, 18.3f, 19.5f, 19.2f, 18.2f, 19.2f);
        folder.lineTo(5.8f, 19.2f);
        folder.cubicTo(4.5f, 19.2f, 3.6f, 18.3f, 3.6f, 17);
        folder.close();
        canvas.drawPath(folder, paint);
    }

    private void star(Canvas canvas, float cx, float cy, float r) {
        Path star = new Path();
        float inner = r * 0.3f;
        star.moveTo(cx, cy - r);
        star.quadTo(cx + inner, cy - inner, cx + r, cy);
        star.quadTo(cx + inner, cy + inner, cx, cy + r);
        star.quadTo(cx - inner, cy + inner, cx - r, cy);
        star.quadTo(cx - inner, cy - inner, cx, cy - r);
        star.close();
        Paint.Style old = paint.getStyle();
        paint.setStyle(Paint.Style.FILL);
        canvas.drawPath(star, paint);
        paint.setStyle(old);
    }
}
