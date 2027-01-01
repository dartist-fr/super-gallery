package fr.dartist.supergallery;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.DocumentsContract;
import android.provider.MediaStore;

import java.util.ArrayList;
import java.util.List;

/**
 * Mécanique Android des « Captures éphémères » (0.7.0) :
 * programmation persistante + alarmes (survit fermeture et
 * redémarrage), suppression à l'échéance, notifications, détection
 * de la dernière capture.
 *
 * Suppression réelle, honnêtement : Android interdit de supprimer
 * silencieusement un média créé par une autre application. Deux
 * voies seulement :
 *  1. le dossier Screenshots accordé une fois par l'utilisateur
 *     (SAF, « Choisissez le dossier » comme la référence) :
 *     suppression définitive à l'échéance, sans dialogue ;
 *  2. sinon, la corbeille système MediaStore, qui exige l'accord
 *     de l'utilisateur dans un dialogue Android groupé — proposé
 *     depuis Programmées, jamais en silence.
 * Jamais de suppression sans délai choisi par l'utilisateur ou
 * mode silencieux explicitement activé par lui.
 */
public final class EphemeralEngine {

    public static final String ACTION_DUE =
            "fr.dartist.supergallery.EPHEMERAL_DUE";
    public static final String ACTION_MONTHLY =
            "fr.dartist.supergallery.EPHEMERAL_MONTHLY";
    public static final String ACTION_CHOOSE =
            "fr.dartist.supergallery.EPHEMERAL_CHOOSE";
    public static final String EXTRA_URI = "uri";
    public static final String EXTRA_DELAY_MIN = "delay_min";
    public static final String EXTRA_OPEN_TAB = "open_tab";

    public static final String CHANNEL_SERVICE = "ephemeral_service";
    public static final String CHANNEL_ALERTS = "ephemeral_alerts";
    public static final int NOTIF_SERVICE = 7101;
    public static final int NOTIF_ALERT = 7102;
    public static final int NOTIF_MONTHLY = 7103;

    private EphemeralEngine() {
    }

    // ---- Programmation ------------------------------------------------------

    /** Programme (ou reprogramme) la suppression d'une capture. */
    public static void schedule(Context context, MediaItem item,
                                long delayMinutes) {
        EphemeralStore store = new EphemeralStore(context);
        long now = System.currentTimeMillis();
        store.schedule(new EphemeralLogic.Scheduled(item.uri, item.name,
                item.sizeBytes, now,
                EphemeralLogic.dueAt(now, delayMinutes),
                EphemeralLogic.STATE_PENDING));
        armAlarm(context);
    }

    public static void scheduleUri(Context context, String uri, String name,
                                   long sizeBytes, long delayMinutes) {
        EphemeralStore store = new EphemeralStore(context);
        long now = System.currentTimeMillis();
        store.schedule(new EphemeralLogic.Scheduled(uri, name, sizeBytes, now,
                EphemeralLogic.dueAt(now, delayMinutes),
                EphemeralLogic.STATE_PENDING));
        armAlarm(context);
    }

    /** Annule une programmation (Conserver) : la capture reste. */
    public static void cancel(Context context, String uri) {
        new EphemeralStore(context).unschedule(uri);
        armAlarm(context);
    }

    /**
     * Arme l'alarme sur la prochaine échéance. Alarme exacte si
     * Android l'autorise, sinon alarme approchée (quelques minutes
     * de marge, dit dans l'interface) : jamais de crash.
     */
    public static void armAlarm(Context context) {
        EphemeralStore store = new EphemeralStore(context);
        AlarmManager alarms = (AlarmManager)
                context.getSystemService(Context.ALARM_SERVICE);
        if (alarms == null) return;
        PendingIntent pending = duePendingIntent(context);
        long next = EphemeralLogic.nextDue(store.scheduled());
        try {
            if (next < 0) {
                alarms.cancel(pending);
                return;
            }
            long when = Math.max(next, System.currentTimeMillis() + 1000L);
            if (Build.VERSION.SDK_INT >= 31 && !alarms.canScheduleExactAlarms()) {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pending);
            } else if (Build.VERSION.SDK_INT >= 23) {
                alarms.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP, when, pending);
            } else {
                alarms.setExact(AlarmManager.RTC_WAKEUP, when, pending);
            }
        } catch (SecurityException e) {
            try {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,
                        Math.max(next, System.currentTimeMillis() + 1000L),
                        pending);
            } catch (Exception ignored) {
                // L'échéance sera traitée à la prochaine ouverture.
            }
        }
    }

    public static void armMonthlyReminder(Context context) {
        EphemeralStore store = new EphemeralStore(context);
        AlarmManager alarms = (AlarmManager)
                context.getSystemService(Context.ALARM_SERVICE);
        if (alarms == null) return;
        Intent intent = new Intent(context, EphemeralReceiver.class);
        intent.setAction(ACTION_MONTHLY);
        PendingIntent pending = PendingIntent.getBroadcast(context, 7104,
                intent, PendingIntent.FLAG_UPDATE_CURRENT
                        | PendingIntent.FLAG_IMMUTABLE);
        try {
            if (!store.monthlyReminder()) {
                alarms.cancel(pending);
                return;
            }
            long when = EphemeralLogic.nextMonthlyReminder(
                    System.currentTimeMillis());
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pending);
        } catch (Exception ignored) {
            // Rappel seulement : jamais bloquant.
        }
    }

    private static PendingIntent duePendingIntent(Context context) {
        Intent intent = new Intent(context, EphemeralReceiver.class);
        intent.setAction(ACTION_DUE);
        return PendingIntent.getBroadcast(context, 7105, intent,
                PendingIntent.FLAG_UPDATE_CURRENT
                        | PendingIntent.FLAG_IMMUTABLE);
    }

    // ---- Échéances -------------------------------------------------------------

    /**
     * Traite les échéances atteintes. Retourne le nombre de captures
     * effectivement supprimées. Celles qui ne peuvent pas l'être
     * sans accord passent en « action requise » et sont signalées
     * par notification (une seule, groupée).
     */
    public static int processDue(Context context) {
        EphemeralStore store = new EphemeralStore(context);
        List<EphemeralLogic.Scheduled> all = store.scheduled();
        List<EphemeralLogic.Scheduled> due = EphemeralLogic.dueItems(
                all, System.currentTimeMillis());
        if (due.isEmpty()) {
            armAlarm(context);
            return 0;
        }
        int deleted = 0;
        int needsAction = 0;
        for (EphemeralLogic.Scheduled item : due) {
            if (!mediaExists(context, item.uri)) {
                // Déjà supprimée manuellement : état honnête, pas d'erreur.
                item.state = EphemeralLogic.STATE_GONE;
                continue;
            }
            if (deleteViaFolder(context, store, item)) {
                store.recordDeleted(item.sizeBytes);
                all = EphemeralLogic.remove(all, item.uri);
                deleted++;
            } else {
                item.state = EphemeralLogic.STATE_NEEDS_ACTION;
                needsAction++;
            }
        }
        store.saveScheduled(all);
        armAlarm(context);
        if (needsAction > 0) {
            notifyNeedsAction(context, needsAction);
        }
        return deleted;
    }

    /** Le média existe-t-il encore dans MediaStore ? */
    public static boolean mediaExists(Context context, String uri) {
        if (uri == null || uri.isEmpty()) return false;
        try (Cursor cursor = context.getContentResolver().query(
                Uri.parse(uri), new String[]{MediaStore.MediaColumns._ID},
                null, null, null)) {
            return cursor != null && cursor.moveToFirst();
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Suppression définitive via le dossier Screenshots accordé
     * (SAF) : retrouve le document par nom dans l'arbre accordé et
     * le supprime. Faux si aucun dossier accordé ou document absent.
     */
    public static boolean deleteViaFolder(Context context, EphemeralStore store,
                                          EphemeralLogic.Scheduled item) {
        String folder = store.folderUri();
        if (folder == null || folder.isEmpty()) return false;
        try {
            Uri treeUri = Uri.parse(folder);
            String treeDocId = DocumentsContract.getTreeDocumentId(treeUri);
            Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
                    treeUri, treeDocId);
            String[] projection = {
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME};
            try (Cursor cursor = context.getContentResolver().query(
                    childrenUri, projection, null, null, null)) {
                if (cursor == null) return false;
                while (cursor.moveToNext()) {
                    String docId = cursor.getString(0);
                    String name = cursor.getString(1);
                    if (name != null && name.equals(item.name)) {
                        Uri docUri = DocumentsContract
                                .buildDocumentUriUsingTree(treeUri, docId);
                        return DocumentsContract.deleteDocument(
                                context.getContentResolver(), docUri);
                    }
                }
            }
        } catch (Exception e) {
            return false;
        }
        return false;
    }

    /** Le dossier accordé est-il encore accessible en écriture ? */
    public static boolean folderGranted(Context context, EphemeralStore store) {
        String folder = store.folderUri();
        if (folder == null || folder.isEmpty()) return false;
        for (android.content.UriPermission permission
                : context.getContentResolver().getPersistedUriPermissions()) {
            if (permission.getUri().toString().equals(folder)
                    && permission.isWritePermission()) {
                return true;
            }
        }
        return false;
    }

    // ---- Détection des nouvelles captures -----------------------------------------

    /**
     * Capture la plus récente strictement après le repère, ou null.
     * Requête bornée (dernières images), détection CleanLogic.
     */
    public static MediaItem latestScreenshotAfter(Context context,
                                                  long afterMillis,
                                                  String afterUri) {
        int screenW = context.getResources().getDisplayMetrics().widthPixels;
        int screenH = context.getResources().getDisplayMetrics().heightPixels;
        String[] projection = {
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.BUCKET_ID,
                MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
                MediaStore.MediaColumns.RELATIVE_PATH,
                MediaStore.MediaColumns.MIME_TYPE,
                MediaStore.MediaColumns.DATE_MODIFIED,
                MediaStore.MediaColumns.DATE_ADDED,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.WIDTH,
                MediaStore.MediaColumns.HEIGHT};
        try (Cursor cursor = context.getContentResolver().query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, projection,
                null, null,
                MediaStore.MediaColumns.DATE_ADDED + " DESC")) {
            if (cursor == null) return null;
            int scanned = 0;
            while (cursor.moveToNext() && scanned < 60) {
                scanned++;
                long id = cursor.getLong(0);
                String uri = ContentUris.withAppendedId(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                        .toString();
                long modified = cursor.getLong(6) * 1000L;
                long added = cursor.getLong(7) * 1000L;
                long date = Math.max(modified, added);
                if (date < afterMillis) return null;
                if (date == afterMillis && uri.equals(afterUri)) return null;
                MediaItem item = new MediaItem(uri, cursor.getString(1),
                        cursor.getString(2), cursor.getString(3),
                        cursor.getString(4), cursor.getString(5), date,
                        cursor.getLong(8), cursor.getInt(9),
                        cursor.getInt(10), 0, false, false);
                if (CleanLogic.isScreenshot(item, screenW, screenH)) {
                    return item;
                }
            }
        } catch (Exception ignored) {
            return null;
        }
        return null;
    }

    // ---- Notifications --------------------------------------------------------------

    public static void ensureChannels(Context context) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager manager = (NotificationManager)
                context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;
        NotificationChannel service = new NotificationChannel(CHANNEL_SERVICE,
                "Captures éphémères (service)",
                NotificationManager.IMPORTANCE_LOW);
        service.setDescription("Surveillance des nouvelles captures d'écran");
        manager.createNotificationChannel(service);
        NotificationChannel alerts = new NotificationChannel(CHANNEL_ALERTS,
                "Captures éphémères",
                NotificationManager.IMPORTANCE_DEFAULT);
        alerts.setDescription("Nouvelle capture et suppressions programmées");
        manager.createNotificationChannel(alerts);
    }

    public static Notification serviceNotification(Context context) {
        ensureChannels(context);
        Intent open = new Intent(context, MainActivity.class);
        open.putExtra(EXTRA_OPEN_TAB, 0);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pending = PendingIntent.getActivity(context, 7106, open,
                PendingIntent.FLAG_UPDATE_CURRENT
                        | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(context, CHANNEL_SERVICE)
                : new Notification.Builder(context);
        return builder
                .setSmallIcon(android.R.drawable.ic_menu_camera)
                .setContentTitle("Captures éphémères actif")
                .setContentText("Pixelle surveille les nouvelles captures")
                .setContentIntent(pending)
                .setOngoing(true)
                .build();
    }

    /** Repli quand la fenêtre flottante n'est pas autorisée. */
    public static void notifyNewScreenshot(Context context, MediaItem item) {
        ensureChannels(context);
        EphemeralStore store = new EphemeralStore(context);
        Intent open = new Intent(context, MainActivity.class);
        open.putExtra(EXTRA_OPEN_TAB, 0);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent content = PendingIntent.getActivity(context, 7107, open,
                PendingIntent.FLAG_UPDATE_CURRENT
                        | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(context, CHANNEL_ALERTS)
                : new Notification.Builder(context);
        builder.setSmallIcon(android.R.drawable.ic_menu_camera)
                .setContentTitle("Nouvelle capture d'écran")
                .setContentText("Supprimer cette capture dans…")
                .setContentIntent(content)
                .setAutoCancel(true);
        for (int slot = 0; slot < 3; slot++) {
            long delay = store.delayMinutes(slot);
            builder.addAction(0, EphemeralLogic.delayLabel(delay),
                    choosePendingIntent(context, item, delay, 7110 + slot));
        }
        NotificationManager manager = (NotificationManager)
                context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) manager.notify(NOTIF_ALERT, builder.build());
    }

    private static PendingIntent choosePendingIntent(Context context,
                                                     MediaItem item,
                                                     long delayMinutes,
                                                     int requestCode) {
        Intent intent = new Intent(context, EphemeralReceiver.class);
        intent.setAction(ACTION_CHOOSE);
        intent.putExtra(EXTRA_URI, item.uri);
        intent.putExtra("name", item.name);
        intent.putExtra("size", item.sizeBytes);
        intent.putExtra(EXTRA_DELAY_MIN, delayMinutes);
        return PendingIntent.getBroadcast(context, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT
                        | PendingIntent.FLAG_IMMUTABLE);
    }

    public static void notifyNeedsAction(Context context, int count) {
        ensureChannels(context);
        Intent open = new Intent(context, MainActivity.class);
        open.putExtra(EXTRA_OPEN_TAB, 1); // Programmées
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent content = PendingIntent.getActivity(context, 7108, open,
                PendingIntent.FLAG_UPDATE_CURRENT
                        | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(context, CHANNEL_ALERTS)
                : new Notification.Builder(context);
        builder.setSmallIcon(android.R.drawable.ic_menu_delete)
                .setContentTitle(count + " capture(s) à supprimer")
                .setContentText("Android demande votre accord : touchez "
                        + "pour ouvrir Programmées")
                .setContentIntent(content)
                .setAutoCancel(true);
        NotificationManager manager = (NotificationManager)
                context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) manager.notify(NOTIF_ALERT, builder.build());
    }

    public static void notifyMonthly(Context context) {
        ensureChannels(context);
        Intent open = new Intent(context, MainActivity.class);
        open.putExtra(EXTRA_OPEN_TAB, 2); // grille captures
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent content = PendingIntent.getActivity(context, 7109, open,
                PendingIntent.FLAG_UPDATE_CURRENT
                        | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(context, CHANNEL_ALERTS)
                : new Notification.Builder(context);
        builder.setSmallIcon(android.R.drawable.ic_menu_camera)
                .setContentTitle("Nettoyage mensuel des captures")
                .setContentText("Triez vos captures d'écran en glissant")
                .setContentIntent(content)
                .setAutoCancel(true);
        NotificationManager manager = (NotificationManager)
                context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) manager.notify(NOTIF_MONTHLY, builder.build());
    }

    /** Partage d'une capture (Partager et supprimer, partage simple). */
    public static Intent shareIntent(MediaItem item) {
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType(item.mimeType == null ? "image/*" : item.mimeType);
        share.putExtra(Intent.EXTRA_STREAM, Uri.parse(item.uri));
        share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        return Intent.createChooser(share, "Partager la capture");
    }

    /** Captures présentes dans une liste de médias déjà chargée. */
    public static List<MediaItem> screenshotsOf(Context context,
                                                List<MediaItem> allMedia) {
        int screenW = context.getResources().getDisplayMetrics().widthPixels;
        int screenH = context.getResources().getDisplayMetrics().heightPixels;
        List<MediaItem> out = new ArrayList<>();
        for (MediaItem item : allMedia) {
            if (CleanLogic.isScreenshot(item, screenW, screenH)) out.add(item);
        }
        return out;
    }
}
