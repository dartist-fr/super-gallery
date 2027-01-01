package fr.dartist.supergallery;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Lecture des photos et vidéos depuis MediaStore. */
public final class MediaStoreHelper {

    /**
     * Ordre unique pagination + affichage (0.7.1, lot 1) : la même
     * clé que MediaItem.dateMillis (datetaken si présent, sinon
     * date_modified), puis critères secondaires déterministes.
     * Avant, la pagination triait par DATE_MODIFIED et l'affichage
     * re-triait par datetaken : pages incohérentes, photos récentes
     * à mtime ancien absentes des premières pages.
     */
    static final String SORT_ORDER =
            "CASE WHEN datetaken > 0 THEN datetaken"
            + " ELSE date_modified * 1000 END DESC,"
            + " date_modified DESC, _id DESC";

    private MediaStoreHelper() {
    }

    /** Un album MediaStore (bucket) et ses informations d'affichage. */
    public static final class Album {
        public final String bucketId;
        public final String name;
        public String relativePath; // dossier de destination pour copie/déplacement
        public int count;
        public String coverUri;           // média le plus récent par défaut

        Album(String bucketId, String name, String relativePath) {
            this.bucketId = bucketId;
            this.name = name;
            this.relativePath = relativePath;
        }
    }

    /**
     * Tous les médias visibles (photos + vidéos), triés par date décroissante.
     * Avec trashedOnly, ne retourne que la corbeille (Android 11+).
     */
    public static List<MediaItem> queryAll(Context context, boolean trashedOnly) {
        return queryPage(context, trashedOnly, 0, -1);
    }

    /**
     * Une page de médias (métadonnées seulement, aucun bitmap) :
     * LIMIT/OFFSET côté MediaStore, première page affichée tout de
     * suite, suivantes au fur et à mesure du défilement.
     * limit <= 0 = tout (chargement complet à la demande seulement :
     * albums, recherche, Super Delete, tris non-date).
     */
    public static List<MediaItem> queryPage(Context context, boolean trashedOnly,
                                            int offset, int limit) {
        List<MediaItem> items = new ArrayList<>();
        ContentResolver resolver = context.getContentResolver();
        Uri collection = MediaStore.Files.getContentUri("external");

        List<String> projection = new ArrayList<>();
        projection.add(MediaStore.Files.FileColumns._ID);
        projection.add(MediaStore.MediaColumns.DISPLAY_NAME);
        projection.add(MediaStore.MediaColumns.DATE_MODIFIED);
        projection.add(MediaStore.MediaColumns.SIZE);
        projection.add(MediaStore.MediaColumns.MIME_TYPE);
        projection.add(MediaStore.Files.FileColumns.MEDIA_TYPE);
        projection.add("bucket_id");
        projection.add("bucket_display_name");
        projection.add("width");
        projection.add("height");
        projection.add("duration");
        projection.add("datetaken");
        if (Build.VERSION.SDK_INT >= 29) {
            projection.add(MediaStore.MediaColumns.RELATIVE_PATH);
        }
        if (Build.VERSION.SDK_INT >= 30) {
            projection.add(MediaStore.MediaColumns.IS_TRASHED);
        }

        String selection = MediaStore.Files.FileColumns.MEDIA_TYPE + " IN (?,?)";
        String[] args = {
                String.valueOf(MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE),
                String.valueOf(MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO)
        };

        Cursor cursor = null;
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                Bundle queryArgs = new Bundle();
                queryArgs.putString(ContentResolver.QUERY_ARG_SQL_SELECTION, selection);
                queryArgs.putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, args);
                queryArgs.putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER,
                        SORT_ORDER);
                queryArgs.putInt(MediaStore.QUERY_ARG_MATCH_TRASHED,
                        trashedOnly ? MediaStore.MATCH_ONLY : MediaStore.MATCH_DEFAULT);
                if (limit > 0) {
                    queryArgs.putInt(ContentResolver.QUERY_ARG_LIMIT, limit);
                    queryArgs.putInt(ContentResolver.QUERY_ARG_OFFSET, offset);
                }
                cursor = resolver.query(collection,
                        projection.toArray(new String[0]), queryArgs, null);
            } else {
                if (trashedOnly) return items; // pas de corbeille avant Android 11
                cursor = resolver.query(collection, projection.toArray(new String[0]),
                        selection, args, SORT_ORDER);
            }
            if (cursor == null) return items;

            int idCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID);
            int nameCol = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME);
            int modifiedCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED);
            int sizeCol = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE);
            int mimeCol = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE);
            int typeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.MEDIA_TYPE);
            int bucketCol = cursor.getColumnIndex("bucket_id");
            int bucketNameCol = cursor.getColumnIndex("bucket_display_name");
            int widthCol = cursor.getColumnIndex("width");
            int heightCol = cursor.getColumnIndex("height");
            int durationCol = cursor.getColumnIndex("duration");
            int takenCol = cursor.getColumnIndex("datetaken");
            int pathCol = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH);
            int trashedCol = cursor.getColumnIndex(MediaStore.MediaColumns.IS_TRASHED);

            if (Build.VERSION.SDK_INT < 30 && offset > 0) {
                cursor.moveToPosition(offset - 1);
            }
            while (cursor.moveToNext()) {
                if (limit > 0 && items.size() >= limit) break;
                long id = cursor.getLong(idCol);
                boolean isVideo = cursor.getInt(typeCol)
                        == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO;
                Uri base = isVideo
                        ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                        : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
                Uri uri = ContentUris.withAppendedId(base, id);

                long taken = takenCol >= 0 ? cursor.getLong(takenCol) : 0L;
                long modified = modifiedCol >= 0 ? cursor.getLong(modifiedCol) * 1000L : 0L;
                long date = taken > 0 ? taken : modified;

                items.add(new MediaItem(
                        uri.toString(),
                        nameCol >= 0 ? cursor.getString(nameCol) : "",
                        bucketCol >= 0 ? cursor.getString(bucketCol) : "",
                        bucketNameCol >= 0 ? cursor.getString(bucketNameCol) : null,
                        pathCol >= 0 ? cursor.getString(pathCol) : null,
                        mimeCol >= 0 ? cursor.getString(mimeCol) : null,
                        date,
                        sizeCol >= 0 ? cursor.getLong(sizeCol) : 0L,
                        widthCol >= 0 ? cursor.getInt(widthCol) : 0,
                        heightCol >= 0 ? cursor.getInt(heightCol) : 0,
                        durationCol >= 0 ? cursor.getLong(durationCol) : 0L,
                        isVideo,
                        trashedCol >= 0 && cursor.getInt(trashedCol) != 0));
            }
        } catch (Exception e) {
            // Permission refusée ou fournisseur indisponible : liste vide,
            // l'écran d'état vide explique la situation à l'utilisateur.
        } finally {
            if (cursor != null) cursor.close();
        }
        return items;
    }

    /** Regroupe les médias par album, couverture = média le plus récent. */
    public static List<Album> albumsOf(List<MediaItem> items) {
        Map<String, Album> map = new LinkedHashMap<>();
        for (MediaItem item : items) {
            Album album = map.get(item.bucketId);
            if (album == null) {
                album = new Album(item.bucketId,
                        MediaLogic.albumDisplayName(item.bucketName, item.relativePath),
                        item.relativePath);
                album.coverUri = item.uri;
                map.put(item.bucketId, album);
            }
            album.count++;
            if (album.relativePath == null && item.relativePath != null) {
                album.relativePath = item.relativePath;
            }
        }
        return new ArrayList<>(map.values());
    }
}
