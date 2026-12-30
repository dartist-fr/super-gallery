package fr.dartist.supergallery;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Coffre privé : les médias sont copiés dans l'espace privé de
 * l'application (invisible des autres applis et de la galerie système),
 * copie vérifiée par taille + empreinte SHA-256 AVANT que l'appelant
 * demande la mise à la corbeille de l'original. Restauration inverse.
 * Aucune perte possible : si la copie ou sa vérification échoue,
 * l'original n'est jamais touché.
 */
public final class VaultStore {

    // Verrou partagé : chaque activité crée son VaultStore, les
    // opérations de fond ne doivent pas se marcher sur l'index.
    private static final Object LOCK = new Object();

    private final Context context;
    private final File dir;
    private final File indexFile;

    public VaultStore(Context context) {
        this.context = context.getApplicationContext();
        dir = new File(context.getFilesDir(), "coffre");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        indexFile = new File(dir, "index.tsv");
    }

    public List<MediaItem> items() { synchronized (LOCK) { return itemsLocked(); } }
    private List<MediaItem> itemsLocked() {
        List<MediaItem> out = new ArrayList<>();
        if (!indexFile.exists()) return out;
        try (BufferedReader reader = new BufferedReader(new FileReader(indexFile))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String[] parts = line.split("\t", -1);
                if (parts.length < 11) continue;
                File file = safeFile(parts[0]);
                if (file == null || !file.exists()) continue;
                out.add(new MediaItem(
                        Uri.fromFile(file).toString(),
                        parts[1], "coffre", parts[2],
                        parts[3].isEmpty() ? null : parts[3],
                        parts[4],
                        parseLong(parts[5]), file.length(),
                        parseInt(parts[6]), parseInt(parts[7]),
                        parseLong(parts[8]),
                        "1".equals(parts[9]), false));
            }
        } catch (Exception ignored) {
            // Index illisible : coffre affiché vide plutôt que crash.
        }
        out.sort((a, b) -> Long.compare(b.dateMillis, a.dateMillis));
        return out;
    }

    public int count() {
        return items().size();
    }

    public long totalBytes() {
        long total = 0;
        for (MediaItem item : items()) total += item.sizeBytes;
        return total;
    }

    /**
     * Copie le média dans le coffre et vérifie taille + empreinte.
     * Retourne l'élément du coffre, ou null si échec (original intact).
     * L'appelant supprime ensuite l'original via la corbeille système ;
     * si l'utilisateur refuse, appeler remove() pour annuler proprement.
     */
    public MediaItem copyIn(MediaItem item) { synchronized (LOCK) { return copyInLocked(item); } }
    private MediaItem copyInLocked(MediaItem item) {
        String ext = extensionOf(item.name);
        String fileName = UUID.randomUUID().toString() + ext;
        File dest = new File(dir, fileName);
        String sourceHash;
        try {
            sourceHash = copyAndHash(
                    context.getContentResolver().openInputStream(Uri.parse(item.uri)),
                    dest);
            if (sourceHash == null) {
                //noinspection ResultOfMethodCallIgnored
                dest.delete();
                return null;
            }
            String destHash = hashFile(dest);
            if (!sourceHash.equals(destHash)
                    || (item.sizeBytes > 0 && dest.length() != item.sizeBytes)) {
                //noinspection ResultOfMethodCallIgnored
                dest.delete();
                return null;
            }
        } catch (Exception e) {
            //noinspection ResultOfMethodCallIgnored
            dest.delete();
            return null;
        }
        if (!appendIndex(fileName, item)) {
            // Sans index, l'élément serait invisible au coffre alors que
            // l'original partirait à la corbeille : échec propre.
            //noinspection ResultOfMethodCallIgnored
            dest.delete();
            return null;
        }
        return new MediaItem(Uri.fromFile(dest).toString(), item.name,
                "coffre", item.bucketName, item.relativePath, item.mimeType,
                item.dateMillis, dest.length(), item.width, item.height,
                item.durationMs, item.isVideo, false);
    }

    /** Retire un élément du coffre (fichier privé + index). */
    public boolean remove(MediaItem vaultItem) { synchronized (LOCK) { return removeLocked(vaultItem); } }
    private boolean removeLocked(MediaItem vaultItem) {
        File file = fileOf(vaultItem);
        if (file == null) return false;
        boolean deleted = !file.exists() || file.delete();
        boolean indexOk = rewriteIndexExcluding(file.getName());
        return deleted && indexOk;
    }

    /**
     * Restaure vers la galerie : nouvelle entrée MediaStore dans l'album
     * d'origine, copie vérifiée, puis fichier du coffre supprimé.
     * Retourne true si restauré. Échec = élément toujours au coffre.
     */
    public boolean restore(MediaItem vaultItem) { synchronized (LOCK) { return restoreLocked(vaultItem); } }
    private boolean restoreLocked(MediaItem vaultItem) {
        File file = fileOf(vaultItem);
        if (file == null || !file.exists()) return false;
        ContentResolver resolver = context.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, vaultItem.name);
        values.put(MediaStore.MediaColumns.MIME_TYPE, vaultItem.mimeType);
        values.put(MediaStore.MediaColumns.DATE_TAKEN, vaultItem.dateMillis);
        if (Build.VERSION.SDK_INT >= 29) {
            String path = vaultItem.relativePath;
            if (path == null || path.isEmpty()) {
                path = (vaultItem.isVideo ? "Movies/" : "Pictures/")
                        + vaultItem.bucketName + "/";
            }
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, path);
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        }
        Uri collection = vaultItem.isVideo
                ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
        Uri newUri;
        try {
            newUri = resolver.insert(collection, values);
        } catch (Exception e) {
            return false;
        }
        if (newUri == null) return false;
        boolean ok = false;
        try {
            String sourceHash = hashFile(file);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream in = new FileInputStream(file);
                 OutputStream out = resolver.openOutputStream(newUri)) {
                if (out != null) {
                    byte[] buffer = new byte[64 * 1024];
                    int read;
                    long written = 0;
                    while ((read = in.read(buffer)) != -1) {
                        out.write(buffer, 0, read);
                        digest.update(buffer, 0, read);
                        written += read;
                    }
                    ok = written == file.length()
                            && sourceHash.equals(hex(digest.digest()));
                }
            }
        } catch (Exception ignored) {
            ok = false;
        }
        if (!ok) {
            try { resolver.delete(newUri, null, null); } catch (Exception ignored) { }
            return false;
        }
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues done = new ContentValues();
            done.put(MediaStore.MediaColumns.IS_PENDING, 0);
            try {
                if (resolver.update(newUri, done, null, null) == 0) {
                    resolver.delete(newUri, null, null);
                    return false;
                }
            } catch (Exception e) {
                try { resolver.delete(newUri, null, null); }
                catch (Exception ignored) { }
                return false;
            }
        }
        return remove(vaultItem);
    }

    /** Renomme un élément du coffre (index seulement, fichier inchangé). */
    public boolean rename(MediaItem vaultItem, String newName) { synchronized (LOCK) { return renameLocked(vaultItem, newName); } }
    private boolean renameLocked(MediaItem vaultItem, String newName) {
        File file = fileOf(vaultItem);
        if (file == null) return false;
        List<String> lines = readIndexLines();
        if (lines == null) return false;
        List<String> out = new ArrayList<>();
        boolean changed = false;
        for (String line : lines) {
            String[] parts = line.split("\t", -1);
            if (parts.length >= 11 && parts[0].equals(file.getName())) {
                parts[1] = clean(newName);
                line = String.join("\t", parts);
                changed = true;
            }
            out.add(line);
        }
        return changed && writeIndexLines(out);
    }

    public File fileOf(MediaItem vaultItem) {
        try {
            String path = Uri.parse(vaultItem.uri).getPath();
            if (path == null) return null;
            return safeFile(new File(path).getName());
        } catch (Exception e) {
            return null;
        }
    }

    /** Fichier du coffre par nom simple uniquement (anti traversée). */
    private File safeFile(String name) {
        if (name == null || name.isEmpty() || name.contains("/")
                || name.contains("\\") || name.contains("..")) {
            return null;
        }
        try {
            File file = new File(dir, name);
            String dirPath = dir.getCanonicalPath();
            return file.getCanonicalPath().startsWith(dirPath + File.separator)
                    ? file : null;
        } catch (Exception e) {
            return null;
        }
    }

    public boolean isVaultItem(MediaItem item) {
        return item != null && "coffre".equals(item.bucketId)
                && item.uri.startsWith("file:");
    }

    // ---- Index ----------------------------------------------------------------

    private boolean appendIndex(String fileName, MediaItem item) {
        try (java.io.FileOutputStream fos =
                     new java.io.FileOutputStream(indexFile, true);
             BufferedWriter writer = new BufferedWriter(
                     new java.io.OutputStreamWriter(fos,
                             java.nio.charset.StandardCharsets.UTF_8))) {
            writer.write(String.join("\t",
                    fileName,
                    clean(item.name),
                    clean(item.bucketName),
                    item.relativePath == null ? "" : clean(item.relativePath),
                    clean(item.mimeType),
                    String.valueOf(item.dateMillis),
                    String.valueOf(item.width),
                    String.valueOf(item.height),
                    String.valueOf(item.durationMs),
                    item.isVideo ? "1" : "0",
                    String.valueOf(item.sizeBytes)));
            writer.newLine();
            writer.flush();
            fos.getFD().sync();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Réécriture atomique de l'index : fichier temporaire puis renommage. */
    private boolean writeIndexLines(List<String> lines) {
        File tmp = new File(dir, "index.tsv.tmp");
        try (java.io.FileOutputStream fos = new java.io.FileOutputStream(tmp);
             BufferedWriter writer = new BufferedWriter(
                     new java.io.OutputStreamWriter(fos,
                             java.nio.charset.StandardCharsets.UTF_8))) {
            for (String line : lines) {
                writer.write(line);
                writer.newLine();
            }
            writer.flush();
            fos.getFD().sync();
        } catch (Exception e) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return false;
        }
        if (tmp.renameTo(indexFile)) return true;
        // Repli : copie puis suppression du temporaire.
        try (InputStream in = new FileInputStream(tmp);
             OutputStream out = new FileOutputStream(indexFile)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Null si lecture ratée : l'appelant abandonne sans réécrire. */
    private List<String> readIndexLines() {
        List<String> lines = new ArrayList<>();
        if (!indexFile.exists()) return lines;
        try (BufferedReader reader = new BufferedReader(new FileReader(indexFile))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.trim().isEmpty()) lines.add(line);
            }
        } catch (Exception e) {
            return null;
        }
        return lines;
    }

    private boolean rewriteIndexExcluding(String fileName) {
        List<String> lines = readIndexLines();
        if (lines == null) return false;
        List<String> out = new ArrayList<>();
        for (String line : lines) {
            String[] parts = line.split("\t", -1);
            if (parts.length >= 1 && parts[0].equals(fileName)) continue;
            out.add(line);
        }
        return writeIndexLines(out);
    }

    private static String clean(String value) {
        return value == null ? "" : value.replace('\t', ' ').replace('\n', ' ');
    }

    private static long parseLong(String value) {
        try { return Long.parseLong(value); } catch (Exception e) { return 0; }
    }

    private static int parseInt(String value) {
        try { return Integer.parseInt(value); } catch (Exception e) { return 0; }
    }

    private static String extensionOf(String name) {
        if (name == null) return "";
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) return "";
        String ext = name.substring(dot).toLowerCase(Locale.FRENCH);
        return ext.matches("\\.[a-z0-9]{1,5}") ? ext : "";
    }

    private String copyAndHash(InputStream in, File dest) throws Exception {
        if (in == null) return null;
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream input = in;
             java.io.FileOutputStream out = new FileOutputStream(dest)) {
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = input.read(buffer)) != -1) {
                out.write(buffer, 0, read);
                digest.update(buffer, 0, read);
            }
            out.flush();
            out.getFD().sync();
        }
        return hex(digest.digest());
    }

    private String hashFile(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
        }
        return hex(digest.digest());
    }

    private static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) sb.append(String.format(Locale.FRENCH, "%02x", b));
        return sb.toString();
    }
}
