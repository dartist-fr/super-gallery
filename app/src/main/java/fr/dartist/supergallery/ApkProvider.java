package fr.dartist.supergallery;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Fournit l'APK de mise à jour téléchargé (dans le cache de l'application)
 * à l'installateur Android, sans AndroidX/FileProvider.
 * Autorité : fr.dartist.supergallery.apkprovider, non exporté, accès par
 * autorisation temporaire sur l'URI (FLAG_GRANT_READ_URI_PERMISSION).
 * Seuls les fichiers .apk du dossier cache/updates sont servis.
 */
public class ApkProvider extends ContentProvider {

    public static final String AUTHORITY = "fr.dartist.supergallery.apkprovider";
    public static final String MIME_APK = "application/vnd.android.package-archive";

    /** URI à donner à l'installateur pour un APK du dossier cache/updates. */
    public static Uri uriFor(File apkFile) {
        return new Uri.Builder()
                .scheme("content")
                .authority(AUTHORITY)
                .appendPath(apkFile.getName())
                .build();
    }

    private File resolve(Uri uri) throws FileNotFoundException {
        String name = uri.getLastPathSegment();
        if (name == null || name.contains("/") || name.contains("..")
                || !name.endsWith(".apk")) {
            throw new FileNotFoundException("Fichier non autorisé : " + uri);
        }
        File dir = new File(getContext().getCacheDir(), "updates");
        File file = new File(dir, name);
        if (!file.isFile()) {
            throw new FileNotFoundException("APK introuvable : " + name);
        }
        return file;
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode)
            throws FileNotFoundException {
        return ParcelFileDescriptor.open(resolve(uri),
                ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri uri) {
        return MIME_APK;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        try {
            File file = resolve(uri);
            MatrixCursor cursor = new MatrixCursor(new String[]{
                    OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
            cursor.addRow(new Object[]{file.getName(), file.length()});
            return cursor;
        } catch (FileNotFoundException e) {
            return null;
        }
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("Lecture seule");
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("Lecture seule");
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection,
                      String[] selectionArgs) {
        throw new UnsupportedOperationException("Lecture seule");
    }
}
