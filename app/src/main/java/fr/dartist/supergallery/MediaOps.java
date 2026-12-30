package fr.dartist.supergallery;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Opérations sur les médias : partage, corbeille, suppression,
 * copie et déplacement entre albums via MediaStore.
 */
public final class MediaOps {

    public interface CopyCallback {
        void onDone(int copiedCount, String errorMessage);
    }

    private MediaOps() {
    }

    // ---- Partage ---------------------------------------------------------
    public static void share(Context context, List<MediaItem> items) {
        if (items.isEmpty()) return;
        Intent intent;
        if (items.size() == 1) {
            intent = new Intent(Intent.ACTION_SEND);
            intent.putExtra(Intent.EXTRA_STREAM, Uri.parse(items.get(0).uri));
            intent.setType(items.get(0).mimeType);
        } else {
            intent = new Intent(Intent.ACTION_SEND_MULTIPLE);
            ArrayList<Uri> uris = new ArrayList<>();
            boolean hasImage = false;
            boolean hasVideo = false;
            for (MediaItem item : items) {
                uris.add(Uri.parse(item.uri));
                if (item.isVideo) hasVideo = true;
                else hasImage = true;
            }
            intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
            intent.setType(hasImage && hasVideo ? "*/*" : hasVideo ? "video/*" : "image/*");
        }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        context.startActivity(Intent.createChooser(intent, "Partager"));
    }

    // ---- Corbeille / suppression -----------------------------------------
    private static List<Uri> urisOf(List<MediaItem> items) {
        List<Uri> uris = new ArrayList<>();
        for (MediaItem item : items) uris.add(Uri.parse(item.uri));
        return uris;
    }

    /**
     * Demande système de mise à la corbeille (trash=true) ou de restauration
     * (trash=false). Android 11+ uniquement ; retourne false avant.
     * L'utilisateur confirme dans la boîte de dialogue système.
     */
    public static boolean requestTrash(Activity activity, List<MediaItem> items,
                                       boolean trash, int requestCode) {
        if (Build.VERSION.SDK_INT < 30 || items.isEmpty()) return false;
        try {
            PendingIntent pending = MediaStore.createTrashRequest(
                    activity.getContentResolver(), urisOf(items), trash);
            activity.startIntentSenderForResult(pending.getIntentSender(),
                    requestCode, null, 0, 0, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Demande système de suppression définitive. Android 11+ uniquement. */
    public static boolean requestDelete(Activity activity, List<MediaItem> items,
                                        int requestCode) {
        if (Build.VERSION.SDK_INT < 30 || items.isEmpty()) return false;
        try {
            PendingIntent pending = MediaStore.createDeleteRequest(
                    activity.getContentResolver(), urisOf(items));
            activity.startIntentSenderForResult(pending.getIntentSender(),
                    requestCode, null, 0, 0, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Suppression directe (anciennes versions d'Android, ou médias créés
     * par l'application). Retourne le nombre de médias supprimés.
     */
    public static int deleteDirect(Context context, List<MediaItem> items) {
        int deleted = 0;
        ContentResolver resolver = context.getContentResolver();
        for (MediaItem item : items) {
            try {
                deleted += resolver.delete(Uri.parse(item.uri), null, null);
            } catch (Exception ignored) {
                // Média protégé par une autre application : on le laisse.
            }
        }
        return deleted;
    }

    // ---- Copie / déplacement ---------------------------------------------
    /**
     * Copie les médias dans l'album cible en créant de nouvelles entrées
     * MediaStore dans le même dossier. Fonctionne proprement sur Android 10+.
     * Le déplacement = copie puis mise à la corbeille des originaux
     * (gérée par l'appelant, car elle demande une confirmation système).
     */
    public static void copyToAlbum(Context context, List<MediaItem> items,
                                   MediaStoreHelper.Album target, CopyCallback callback) {
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            int copied = 0;
            String error = null;
            for (MediaItem item : items) {
                try {
                    if (copyOne(context, item, target)) copied++;
                } catch (Exception e) {
                    error = e.getMessage();
                }
            }
            final int result = copied;
            final String errorMessage = error;
            main.post(() -> callback.onDone(result, errorMessage));
        }).start();
    }

    private static boolean copyOne(Context context, MediaItem item,
                                   MediaStoreHelper.Album target) throws Exception {
        ContentResolver resolver = context.getContentResolver();
        String relativePath = target.relativePath;
        if (relativePath == null || relativePath.isEmpty()) {
            relativePath = (item.isVideo ? "Movies/" : "Pictures/") + target.name + "/";
        }

        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, copyName(item.name));
        values.put(MediaStore.MediaColumns.MIME_TYPE, item.mimeType);
        if (Build.VERSION.SDK_INT >= 29) {
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath);
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        }

        Uri collection = item.isVideo
                ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
        Uri newUri = resolver.insert(collection, values);
        if (newUri == null) return false;

        boolean ok = false;
        try (InputStream in = resolver.openInputStream(Uri.parse(item.uri));
             OutputStream out = resolver.openOutputStream(newUri)) {
            if (in == null || out == null) return false;
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            ok = true;
        } finally {
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues done = new ContentValues();
                done.put(MediaStore.MediaColumns.IS_PENDING, 0);
                resolver.update(newUri, done, null, null);
            }
            if (!ok) {
                try {
                    resolver.delete(newUri, null, null);
                } catch (Exception ignored) {
                }
            }
        }
        return ok;
    }

    /** "photo.jpg" -> "photo (copie).jpg" pour éviter les collisions. */
    static String copyName(String name) {
        int dot = name.lastIndexOf('.');
        if (dot <= 0) return name + " (copie)";
        return name.substring(0, dot) + " (copie)" + name.substring(dot);
    }
}
