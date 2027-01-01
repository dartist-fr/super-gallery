package fr.dartist.supergallery;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.InputStream;

/**
 * Service des Captures éphémères (0.7.0), activé explicitement par
 * l'utilisateur : surveille MediaStore, détecte chaque nouvelle
 * capture d'écran et affiche la fenêtre flottante « Supprimer cette
 * capture dans… » (délais tous débloqués, Conserver, Partager et
 * supprimer, modifier, rappel, Capturer plus).
 *
 * Fenêtre flottante = permission « afficher par-dessus les autres
 * applications » demandée à l'activation ; refusée, repli sur une
 * notification avec les mêmes délais. Mode silencieux activé par
 * l'utilisateur : aucune fenêtre, suppression programmée au délai
 * choisi, annulable depuis Programmées.
 */
public class ScreenshotWatcherService extends Service {

    private final Handler handler = new Handler(Looper.getMainLooper());
    private ContentObserver observer;
    private View overlay;
    private MediaItem overlayItem;
    private boolean checkPending = false;

    public static void start(Context context) {
        Intent intent = new Intent(context, ScreenshotWatcherService.class);
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                context.startForegroundService(intent);
            } else {
                context.startService(intent);
            }
        } catch (Exception ignored) {
            // Démarrage refusé (arrière-plan) : reprise à l'ouverture.
        }
    }

    public static void stop(Context context) {
        context.stopService(new Intent(context, ScreenshotWatcherService.class));
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        CrashLog.install(this);
        EphemeralStore store = new EphemeralStore(this);
        if (!store.enabled()) {
            stopSelf();
            return;
        }
        // Repère initial : ne jamais proposer les captures anciennes.
        if (store.lastSeenMillis() == 0L) {
            store.setLastSeen("", System.currentTimeMillis());
        }
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(EphemeralEngine.NOTIF_SERVICE,
                        EphemeralEngine.serviceNotification(this),
                        android.content.pm.ServiceInfo
                                .FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(EphemeralEngine.NOTIF_SERVICE,
                        EphemeralEngine.serviceNotification(this));
            }
        } catch (Exception e) {
            CrashLog.record(this, "captures éphémères",
                    "service de premier plan refusé",
                    e.getClass().getSimpleName());
            stopSelf();
            return;
        }
        observer = new ContentObserver(handler) {
            @Override
            public void onChange(boolean selfChange, Uri uri) {
                scheduleCheck();
            }
        };
        getContentResolver().registerContentObserver(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, observer);
        EphemeralEngine.processDue(this);
        EphemeralEngine.armAlarm(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!new EphemeralStore(this).enabled()) {
            stopSelf();
            return START_NOT_STICKY;
        }
        scheduleCheck();
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        if (observer != null) {
            getContentResolver().unregisterContentObserver(observer);
            observer = null;
        }
        dismissOverlay(false);
        super.onDestroy();
    }

    /** Débounce : MediaStore notifie plusieurs fois par capture. */
    private void scheduleCheck() {
        if (checkPending) return;
        checkPending = true;
        handler.postDelayed(() -> {
            checkPending = false;
            checkForNewScreenshot();
        }, 1200L);
    }

    private void checkForNewScreenshot() {
        EphemeralStore store = new EphemeralStore(this);
        if (!store.enabled()) return;
        MediaItem item = EphemeralEngine.latestScreenshotAfter(this,
                store.lastSeenMillis(), store.lastSeenUri());
        if (item == null) return;
        store.setLastSeen(item.uri, item.dateMillis);
        if (store.silentEnabled()) {
            // Mode silencieux choisi par l'utilisateur : programmation
            // directe, annulable depuis Programmées.
            EphemeralEngine.schedule(this, item, store.silentDelayMinutes());
            return;
        }
        int delaySec = store.windowDelaySec();
        handler.postDelayed(() -> showWindowOrNotification(item),
                delaySec * 1000L);
    }

    private void showWindowOrNotification(MediaItem item) {
        if (!EphemeralEngine.mediaExists(this, item.uri)) return;
        boolean canOverlay = Build.VERSION.SDK_INT < 23
                || Settings.canDrawOverlays(this);
        if (!canOverlay) {
            EphemeralEngine.notifyNewScreenshot(this, item);
            return;
        }
        dismissOverlay(false);
        overlayItem = item;
        try {
            overlay = buildOverlay(item);
            WindowManager manager = (WindowManager)
                    getSystemService(WINDOW_SERVICE);
            WindowManager.LayoutParams params =
                    new WindowManager.LayoutParams(
                            WindowManager.LayoutParams.MATCH_PARENT,
                            WindowManager.LayoutParams.WRAP_CONTENT,
                            Build.VERSION.SDK_INT >= 26
                                    ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                                    : WindowManager.LayoutParams.TYPE_PHONE,
                            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                            PixelFormat.TRANSLUCENT);
            params.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            params.y = dp(12);
            manager.addView(overlay, params);
        } catch (Exception e) {
            overlay = null;
            EphemeralEngine.notifyNewScreenshot(this, item);
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(radiusDp));
        bg.setColor(color);
        return bg;
    }

    private TextView label(String value, int sizeSp, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sizeSp);
        view.setTextColor(color);
        view.setTypeface(bold ? Fonts.bold(this) : Fonts.regular(this));
        return view;
    }

    private Button pill(String text, int bg, int fg, View.OnClickListener click) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextSize(14);
        button.setAllCaps(false);
        button.setTypeface(Fonts.bold(this));
        button.setTextColor(fg);
        button.setBackground(rounded(bg, 26));
        button.setPadding(dp(10), dp(10), dp(10), dp(10));
        button.setOnClickListener(click);
        return button;
    }

    private LinearLayout.LayoutParams weight(float w) {
        return new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, w);
    }

    /** Fenêtre après capture, style Pixelle (violet, encadré arrondi). */
    private View buildOverlay(MediaItem item) {
        Theme theme = Theme.from(this, new Store(this));
        EphemeralStore store = new EphemeralStore(this);
        FrameLayout root = new FrameLayout(this);
        root.setPadding(dp(10), 0, dp(10), 0);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(rounded(theme.dark ? 0xFF1C1C22 : 0xFFFFFFFF, 28));
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.setElevation(dp(12));
        root.addView(card, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        // Aperçu de la capture.
        FrameLayout previewBox = new FrameLayout(this);
        ImageView preview = new ImageView(this);
        preview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        preview.setBackground(rounded(theme.surface, 16));
        previewBox.addView(preview, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        Button captureMore = pill("Capturer plus", theme.surface, theme.text,
                v -> dismissOverlay(true));
        FrameLayout.LayoutParams moreParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT);
        moreParams.gravity = Gravity.BOTTOM;
        moreParams.setMargins(dp(6), 0, dp(6), dp(6));
        previewBox.addView(captureMore, moreParams);
        loadPreview(item.uri, preview);
        top.addView(previewBox, new LinearLayout.LayoutParams(dp(104), dp(190)));

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setPadding(dp(14), 0, 0, 0);
        right.setLayoutParams(weight(1f));
        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = label("Pixelle", 20, theme.text, true);
        title.setLayoutParams(weight(1f));
        titleRow.addView(title);
        // Rappel : programmer au délai par défaut et fermer.
        FrameLayout bell = new FrameLayout(this);
        bell.setBackground(rounded(theme.accent, 30));
        IconView bellIcon = new IconView(this, IconView.BELL,
                theme.onAccent);
        FrameLayout.LayoutParams bellParams =
                new FrameLayout.LayoutParams(dp(22), dp(22));
        bellParams.gravity = Gravity.CENTER;
        bell.addView(bellIcon, bellParams);
        bell.setContentDescription("Me rappeler plus tard");
        bell.setOnClickListener(v -> {
            EphemeralEngine.schedule(this, item, store.defaultDelayMinutes());
            dismissOverlay(false);
        });
        titleRow.addView(bell, new LinearLayout.LayoutParams(dp(40), dp(40)));
        right.addView(titleRow);
        TextView subtitle = label("Supprimer cette capture dans",
                14, theme.muted, false);
        subtitle.setPadding(0, dp(2), 0, dp(10));
        right.addView(subtitle);

        // Trois délais, tous débloqués.
        for (int rowIndex = 0; rowIndex < 2; rowIndex++) {
            LinearLayout rowLayout = new LinearLayout(this);
            rowLayout.setOrientation(LinearLayout.HORIZONTAL);
            int count = rowIndex == 0 ? 2 : 2;
            for (int col = 0; col < count; col++) {
                int slot = rowIndex * 2 + col;
                Button button;
                if (slot < 3) {
                    final long delay = store.delayMinutes(slot);
                    String[] parts = EphemeralLogic.delayParts(delay);
                    button = pill(parts[0] + " " + parts[1],
                            slot == 0 ? theme.accent : theme.surface,
                            slot == 0 ? theme.onAccent : theme.text,
                            v -> {
                                EphemeralEngine.schedule(this, item, delay);
                                dismissOverlay(false);
                            });
                } else {
                    button = pill("Conserver", theme.surface, theme.text,
                            v -> dismissOverlay(false));
                }
                LinearLayout.LayoutParams params = weight(1f);
                params.setMargins(col == 0 ? 0 : dp(4), rowIndex == 0 ? 0 : dp(8),
                        col == 0 ? dp(4) : 0, 0);
                button.setLayoutParams(params);
                rowLayout.addView(button);
            }
            right.addView(rowLayout);
        }
        top.addView(right);
        card.addView(top);

        // Partager et supprimer / partager / modifier / fermer.
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams actionsParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        actionsParams.setMargins(0, dp(12), 0, 0);
        actions.setLayoutParams(actionsParams);
        Button shareDelete = pill("Partager et supprimer\nSupprimée dans "
                        + EphemeralLogic.delayLabel(store.shareDelayMinutes()),
                theme.text, theme.background, v -> {
                    EphemeralEngine.schedule(this, item,
                            store.shareDelayMinutes());
                    dismissOverlay(false);
                    Intent share = EphemeralEngine.shareIntent(item);
                    share.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    try {
                        startActivity(share);
                    } catch (Exception ignored) {
                        // Programmation déjà faite, annulable.
                    }
                });
        shareDelete.setTextSize(13);
        shareDelete.setLayoutParams(weight(1.6f));
        actions.addView(shareDelete);
        actions.addView(actionCircle(IconView.SHARE, theme, v -> {
            dismissOverlay(false);
            Intent share = EphemeralEngine.shareIntent(item);
            share.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                startActivity(share);
            } catch (Exception ignored) {
            }
        }));
        actions.addView(actionCircle(IconView.PENCIL, theme, v -> {
            dismissOverlay(false);
            MediaHolder.items = java.util.Collections.singletonList(item);
            MediaHolder.index = 0;
            Intent edit = new Intent(this, EditorActivity.class);
            edit.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                startActivity(edit);
            } catch (Exception ignored) {
            }
        }));
        actions.addView(actionCircle(IconView.CLOSE, theme, v -> dismissOverlay(true)));
        card.addView(actions);
        return root;
    }

    private FrameLayout actionCircle(int iconType, Theme theme,
                                     View.OnClickListener click) {
        FrameLayout circle = new FrameLayout(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(theme.surface);
        circle.setBackground(bg);
        IconView icon = new IconView(this, iconType, theme.text);
        FrameLayout.LayoutParams iconParams =
                new FrameLayout.LayoutParams(dp(24), dp(24));
        iconParams.gravity = Gravity.CENTER;
        circle.addView(icon, iconParams);
        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(dp(52), dp(52));
        params.setMargins(dp(8), 0, 0, 0);
        circle.setLayoutParams(params);
        circle.setOnClickListener(click);
        return circle;
    }

    private void loadPreview(String uri, ImageView preview) {
        new Thread(() -> {
            Bitmap bitmap = null;
            try (InputStream in = getContentResolver()
                    .openInputStream(Uri.parse(uri))) {
                if (in != null) {
                    BitmapFactory.Options bounds = new BitmapFactory.Options();
                    bounds.inJustDecodeBounds = true;
                    BitmapFactory.decodeStream(in, null, bounds);
                }
            } catch (Exception ignored) {
            }
            try (InputStream in = getContentResolver()
                    .openInputStream(Uri.parse(uri))) {
                if (in != null) {
                    BitmapFactory.Options options = new BitmapFactory.Options();
                    options.inSampleSize = 4;
                    bitmap = BitmapFactory.decodeStream(in, null, options);
                }
            } catch (Exception ignored) {
            }
            Bitmap result = bitmap;
            handler.post(() -> {
                if (result != null) preview.setImageBitmap(result);
            });
        }).start();
    }

    /**
     * Ferme la fenêtre. Sans choix explicite (✕, Capturer plus) :
     * comportement réglable — conserver, ou délai par défaut.
     */
    private void dismissOverlay(boolean withoutChoice) {
        if (overlay == null) return;
        if (withoutChoice && overlayItem != null) {
            EphemeralStore store = new EphemeralStore(this);
            if (store.closeBehavior()
                    == EphemeralLogic.CLOSE_DEFAULT_DELAY) {
                EphemeralEngine.schedule(this, overlayItem,
                        store.defaultDelayMinutes());
            }
        }
        try {
            WindowManager manager = (WindowManager)
                    getSystemService(WINDOW_SERVICE);
            manager.removeView(overlay);
        } catch (Exception ignored) {
        }
        overlay = null;
        overlayItem = null;
    }
}
