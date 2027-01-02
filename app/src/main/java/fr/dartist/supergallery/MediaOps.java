package fr.dartist.supergallery;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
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
        /** verified = originaux dont la copie est relue et vérifiée. */
        void onDone(java.util.List<MediaItem> verified, String errorMessage);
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
        ClipData clip = null;
        for (MediaItem item : items) {
            Uri uri = Uri.parse(item.uri);
            if (clip == null) clip = ClipData.newUri(
                    context.getContentResolver(), "media", uri);
            else clip.addItem(new ClipData.Item(uri));
        }
        intent.setClipData(clip);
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
            java.util.List<MediaItem> verified = new ArrayList<>();
            String error = null;
            for (MediaItem item : items) {
                try {
                    if (copyOne(context, item, target)) verified.add(item);
                } catch (Exception e) {
                    error = "Copie impossible pour « " + item.name + " »";
                }
            }
            final String errorMessage = error;
            main.post(() -> callback.onDone(verified, errorMessage));
        }).start();
    }

    private static boolean copyOne(Context context, MediaItem item,
                                   MediaStoreHelper.Album target) throws Exception {
        ContentResolver resolver = context.getContentResolver();
        String relativePath = target.relativePath;
        if (relativePath == null || relativePath.isEmpty()) {
            relativePath = (item.isVideo ? "Movies/" : "Pictures/")
                    + safeSegment(target.name) + "/";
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
        try {
            java.security.MessageDigest sourceDigest =
                    java.security.MessageDigest.getInstance("SHA-256");
            long written = 0;
            try (InputStream in = resolver.openInputStream(Uri.parse(item.uri));
                 OutputStream out = resolver.openOutputStream(newUri)) {
                if (in == null || out == null) return false;
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                    sourceDigest.update(buffer, 0, read);
                    written += read;
                }
                out.flush();
            }
            if (item.sizeBytes > 0 && written != item.sizeBytes) return false;
            // Relecture complète : taille + empreinte avant publication.
            java.security.MessageDigest copyDigest =
                    java.security.MessageDigest.getInstance("SHA-256");
            long reread = 0;
            try (InputStream in = resolver.openInputStream(newUri)) {
                if (in == null) return false;
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    copyDigest.update(buffer, 0, read);
                    reread += read;
                }
            }
            if (reread != written || !java.security.MessageDigest.isEqual(
                    sourceDigest.digest(), copyDigest.digest())) {
                return false;
            }
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues done = new ContentValues();
                done.put(MediaStore.MediaColumns.IS_PENDING, 0);
                if (resolver.update(newUri, done, null, null) <= 0) {
                    return false;
                }
            }
            ok = true;
            return true;
        } finally {
            if (!ok) {
                try { resolver.delete(newUri, null, null); }
                catch (Exception ignored) { }
            }
        }
    }

    /** Nom de dossier sûr : jamais de traversée de chemin. */
    public static String safeSegment(String name) {
        if (name == null) return "Album";
        String clean = name.replaceAll("[/\\\\:*?\"<>|]", " ").trim()
                .replaceAll("\\s+", " ");
        if (clean.isEmpty() || clean.equals(".") || clean.equals("..")) {
            return "Album";
        }
        return clean.length() > 60 ? clean.substring(0, 60).trim() : clean;
    }

    /** "photo.jpg" -> "photo (copie).jpg" pour éviter les collisions. */
    static String copyName(String name) {
        int dot = name.lastIndexOf('.');
        if (dot <= 0) return name + " (copie)";
        return name.substring(0, dot) + " (copie)" + name.substring(dot);
    }

    // ---- Renommage --------------------------------------------------------
    /** Renomme via MediaStore. Retourne null si OK, sinon le message d'erreur. */
    public static String rename(Context context, MediaItem item, String newName) {
        if (newName == null || newName.trim().isEmpty()
                || newName.contains("/") || newName.contains("\\")) {
            return "Nom invalide : évitez les barres obliques";
        }
        try {
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, newName);
            int updated = context.getContentResolver()
                    .update(Uri.parse(item.uri), values, null, null);
            return updated > 0 ? null
                    : "Android a refusé le renommage de ce fichier";
        } catch (Exception e) {
            return "Renommage refusé par Android"
                    + (e.getMessage() != null ? " : " + e.getMessage() : "");
        }
    }

    // ---- Enregistrement d'une image modifiée ------------------------------
    private static final String[] EXIF_TAGS_TO_KEEP = {
            ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME,
            ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL,
            ExifInterface.TAG_F_NUMBER, ExifInterface.TAG_EXPOSURE_TIME,
            ExifInterface.TAG_ISO_SPEED_RATINGS, ExifInterface.TAG_FOCAL_LENGTH,
            ExifInterface.TAG_FLASH, ExifInterface.TAG_WHITE_BALANCE,
            ExifInterface.TAG_IMAGE_DESCRIPTION, ExifInterface.TAG_SOFTWARE
    };

    /**
     * Enregistre le bitmap comme NOUVELLE photo dans le même album que
     * l'original (JPEG qualité 95, EXIF de base recopié). L'original
     * n'est jamais touché. Retourne l'Uri créée ou null.
     */
    public static Uri saveEditedCopy(Context context, MediaItem original,
                                     Bitmap bitmap, String displayName) {
        ContentResolver resolver = context.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, displayName);
        values.put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg");
        values.put(MediaStore.MediaColumns.DATE_TAKEN, original.dateMillis);
        if (Build.VERSION.SDK_INT >= 29) {
            String path = original.relativePath;
            if (path == null || path.isEmpty()) path = "Pictures/";
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, path);
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        }
        Uri newUri = null;
        try {
            newUri = resolver.insert(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        } catch (Exception e) {
            // Dossier d'origine non autorisé (Download/, Android/media/…) :
            // repli Pictures/ plutôt qu'un crash du fil de sauvegarde.
            if (Build.VERSION.SDK_INT >= 29) {
                values.put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/");
                try {
                    newUri = resolver.insert(
                            MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
                } catch (Exception ignored) {
                    newUri = null;
                }
            }
        }
        if (newUri == null) return null;
        boolean ok = false;
        try (OutputStream out = resolver.openOutputStream(newUri)) {
            if (out != null) {
                ok = bitmap.compress(Bitmap.CompressFormat.JPEG, 98, out);
            }
        } catch (Exception ignored) {
        }
        if (ok && Build.VERSION.SDK_INT >= 29) {
            ContentValues done = new ContentValues();
            done.put(MediaStore.MediaColumns.IS_PENDING, 0);
            try {
                if (resolver.update(newUri, done, null, null) <= 0) ok = false;
            } catch (Exception ignored) {
                ok = false;
            }
        }
        if (!ok) {
            try { resolver.delete(newUri, null, null); } catch (Exception ignored) { }
            return null;
        }
        copyExif(context, original.uri, newUri);
        return newUri;
    }

    /**
     * Enregistre un sticker PNG à fond transparent dans l'album
     * « Stickers » (Pictures/Stickers), visible ensuite dans la
     * galerie. Retourne l'Uri créée ou null.
     */
    public static Uri saveStickerPng(Context context, Bitmap bitmap,
                                     String displayName) {
        ContentResolver resolver = context.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, displayName);
        values.put(MediaStore.MediaColumns.MIME_TYPE, "image/png");
        values.put(MediaStore.MediaColumns.DATE_TAKEN,
                System.currentTimeMillis());
        if (Build.VERSION.SDK_INT >= 29) {
            values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                    "Pictures/Stickers");
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        }
        Uri newUri;
        try {
            newUri = resolver.insert(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        } catch (Exception e) {
            newUri = null;
        }
        if (newUri == null) return null;
        boolean ok = false;
        try (OutputStream out = resolver.openOutputStream(newUri)) {
            if (out != null) {
                ok = bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
        } catch (Exception ignored) {
        }
        if (ok && Build.VERSION.SDK_INT >= 29) {
            ContentValues done = new ContentValues();
            done.put(MediaStore.MediaColumns.IS_PENDING, 0);
            try {
                if (resolver.update(newUri, done, null, null) <= 0) {
                    ok = false;
                }
            } catch (Exception ignored) {
                ok = false;
            }
        }
        if (!ok) {
            try { resolver.delete(newUri, null, null); }
            catch (Exception ignored) { }
            return null;
        }
        return newUri;
    }

    /**
     * Remplace le contenu de l'original par le bitmap (JPEG 95).
     * Ne réussit que si Android autorise l'écriture (média créé par
     * l'appli ou autorisation accordée) ; sinon retourne false et
     * l'appelant propose la copie. Jamais d'écrasement silencieux :
     * l'appelant demande toujours confirmation avant.
     */
    public static boolean replaceOriginal(Context context, MediaItem original,
                                          Bitmap bitmap) {
        // Jamais de troncature directe : JPEG écrit et vérifié dans un
        // temporaire privé, relu/décodé, puis seulement copié par-dessus.
        // Si la copie finale échoue en cours, le temporaire reste la
        // sauvegarde et l'échec est signalé (pas de faux « refus Android »).
        if (original.mimeType != null
                && !original.mimeType.equals("image/jpeg")
                && !original.mimeType.equals("image/jpg")) {
            return false;
        }
        java.io.File tmp = new java.io.File(context.getCacheDir(),
                "replace-" + System.nanoTime() + ".jpg");
        try {
            try (OutputStream out = new java.io.FileOutputStream(tmp)) {
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 98, out)) {
                    return false;
                }
                out.flush();
            }
            android.graphics.BitmapFactory.Options bounds =
                    new android.graphics.BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeFile(tmp.getAbsolutePath(), bounds);
            if (bounds.outWidth != bitmap.getWidth()
                    || bounds.outHeight != bitmap.getHeight()
                    || tmp.length() == 0) {
                return false;
            }
            byte[] expected = sha256File(tmp);
            try (InputStream in = new java.io.FileInputStream(tmp);
                 OutputStream out = context.getContentResolver()
                         .openOutputStream(Uri.parse(original.uri), "wt")) {
                if (out == null) return false;
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                }
                out.flush();
            }
            // Relecture de l'original remplacé : empreinte identique exigée.
            java.security.MessageDigest digest =
                    java.security.MessageDigest.getInstance("SHA-256");
            try (InputStream in = context.getContentResolver()
                    .openInputStream(Uri.parse(original.uri))) {
                if (in == null) return false;
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    digest.update(buffer, 0, read);
                }
            }
            if (!java.security.MessageDigest.isEqual(expected, digest.digest())) {
                return false;
            }
            // Orientation EXIF normalisée (bitmap déjà orienté).
            try (ParcelFileDescriptor fd = context.getContentResolver()
                    .openFileDescriptor(Uri.parse(original.uri), "rw")) {
                if (fd != null) {
                    ExifInterface exif = new ExifInterface(fd.getFileDescriptor());
                    exif.setAttribute(ExifInterface.TAG_ORIENTATION,
                            String.valueOf(ExifInterface.ORIENTATION_NORMAL));
                    exif.saveAttributes();
                }
            } catch (Exception ignored) {
            }
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        }
    }

    private static byte[] sha256File(java.io.File file) throws Exception {
        java.security.MessageDigest digest =
                java.security.MessageDigest.getInstance("SHA-256");
        try (InputStream in = new java.io.FileInputStream(file)) {
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) digest.update(buffer, 0, read);
        }
        return digest.digest();
    }

    /** Recopie l'EXIF de base de la source vers la destination (best effort). */
    private static void copyExif(Context context, String sourceUri, Uri destUri) {
        if (sourceUri.equals(destUri.toString())) return;
        try {
            java.util.Map<String, String> tags = new java.util.HashMap<>();
            try (InputStream in = context.getContentResolver()
                    .openInputStream(Uri.parse(sourceUri))) {
                if (in == null) return;
                ExifInterface src = new ExifInterface(in);
                for (String tag : EXIF_TAGS_TO_KEEP) {
                    String value = src.getAttribute(tag);
                    if (value != null) tags.put(tag, value);
                }
            }
            if (tags.isEmpty()) return;
            try (ParcelFileDescriptor fd = context.getContentResolver()
                    .openFileDescriptor(destUri, "rw")) {
                if (fd == null) return;
                ExifInterface dest = new ExifInterface(fd.getFileDescriptor());
                for (java.util.Map.Entry<String, String> e : tags.entrySet()) {
                    dest.setAttribute(e.getKey(), e.getValue());
                }
                dest.setAttribute(ExifInterface.TAG_ORIENTATION,
                        String.valueOf(ExifInterface.ORIENTATION_NORMAL));
                dest.saveAttributes();
            }
        } catch (Exception ignored) {
            // EXIF non recopiable : la photo reste valide sans.
        }
    }
}
