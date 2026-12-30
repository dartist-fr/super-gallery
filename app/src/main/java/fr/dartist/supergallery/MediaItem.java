package fr.dartist.supergallery;

/**
 * Un média (photo ou vidéo) lu depuis MediaStore.
 * Classe volontairement sans dépendance Android pour pouvoir être testée
 * sur une JVM ordinaire (voir tests/).
 */
public final class MediaItem {
    public final String uri;          // content://...
    public String name; // mutable après renommage         // nom de fichier
    public final String bucketId;     // identifiant d'album MediaStore
    public final String bucketName;   // nom d'album
    public final String relativePath; // ex. "DCIM/Camera/" (peut être null avant Android 10)
    public final String mimeType;
    public final long dateMillis;     // date de prise de vue, sinon de modification
    public final long sizeBytes;
    public final int width;
    public final int height;
    public final long durationMs;     // vidéos uniquement, 0 sinon
    public final boolean isVideo;
    public final boolean isTrashed;

    public MediaItem(String uri, String name, String bucketId, String bucketName,
                     String relativePath, String mimeType, long dateMillis, long sizeBytes,
                     int width, int height, long durationMs, boolean isVideo, boolean isTrashed) {
        this.uri = uri;
        this.name = name == null ? "" : name;
        this.bucketId = bucketId == null ? "" : bucketId;
        this.bucketName = bucketName == null ? "Sans album" : bucketName;
        this.relativePath = relativePath;
        this.mimeType = mimeType == null ? (isVideo ? "video/*" : "image/*") : mimeType;
        this.dateMillis = dateMillis;
        this.sizeBytes = sizeBytes;
        this.width = width;
        this.height = height;
        this.durationMs = durationMs;
        this.isVideo = isVideo;
        this.isTrashed = isTrashed;
    }
}
