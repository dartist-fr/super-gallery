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
import java.util.HashSet;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import java.security.KeyStore;

/**
 * Coffre privé : les médias sont copiés dans l'espace privé de
 * l'application, chiffrés AES-256-GCM (0.5.0, clé DEK emballée par
 * Android Keystore, index chiffré). Copie vérifiée par taille +
 * empreinte SHA-256 du clair AVANT que l'appelant demande la mise à
 * la corbeille de l'original. Migration des anciens fichiers en
 * clair élément par élément, vérifiée, reprenable. Aucune perte
 * possible : si copie, chiffrement ou vérification échoue,
 * l'original n'est jamais touché. Si la DEK devient illisible,
 * aucune nouvelle clé n'est créée par-dessus les données.
 */
public final class VaultStore {

    // Verrou partagé : chaque activité crée son VaultStore, les
    // opérations de fond ne doivent pas se marcher sur l'index.
    private static final Object LOCK = new Object();

    private final Context context;
    private final File dir;
    private final File indexFile;
    private final File encIndexFile;
    private final File dekFile;
    private static SecretKey cachedDek = null;
    public static final String AUTHORITY = "fr.dartist.supergallery.vault";

    public VaultStore(Context context) {
        this.context = context.getApplicationContext();
        dir = new File(context.getFilesDir(), "coffre");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        indexFile = new File(dir, "index.tsv");
        encIndexFile = new File(dir, "index-v2.enc");
        dekFile = new File(dir, "dek.sgk");
    }

    public List<MediaItem> items() { synchronized (LOCK) { return itemsLocked(); } }
    private List<MediaItem> itemsLocked() {
        List<MediaItem> out = new ArrayList<>();
        List<String> lines = readIndexLines();
        if (lines == null) return out;
        for (String line : lines) {
            String[] parts = line.split("\t", -1);
            if (parts.length < 11) continue;
            File file = safeFile(parts[0]);
            if (file == null || !file.exists()) continue;
            boolean enc = parts.length > 11 && "1".equals(parts[11]);
            long plainSize = parseLong(parts[10]);
            if (plainSize <= 0 && !enc) plainSize = file.length();
            String uri = enc
                    ? "content://" + AUTHORITY + "/" + file.getName()
                    : Uri.fromFile(file).toString();
            out.add(new MediaItem(uri, parts[1], "coffre", parts[2],
                    parts[3].isEmpty() ? null : parts[3], parts[4],
                    parseLong(parts[5]), plainSize,
                    parseInt(parts[6]), parseInt(parts[7]),
                    parseLong(parts[8]), "1".equals(parts[9]), false));
        }
        out.sort((a, b) -> Long.compare(b.dateMillis, a.dateMillis));
        return out;
    }

    public boolean hasLegacyPlain() {
        List<String> lines = readIndexLines();
        if (lines == null) return false;
        for (String line : lines) {
            String[] p = line.split("\t", -1);
            if (p.length >= 11 && !(p.length > 11 && "1".equals(p[11]))) return true;
        }
        return false;
    }

    public boolean cryptoReady() {
        try { return dek() != null; } catch (Exception e) { return false; }
    }

    /** DEK : créée seulement si aucune donnée chiffrée n'existe. */
    synchronized SecretKey dek() throws Exception {
        if (cachedDek != null) return cachedDek;
        SecretKey kek = kek();
        if (dekFile.exists()) {
            byte[] blob = Files.readAllBytes(dekFile.toPath());
            byte[] dekBytes = VaultCryptoLogic.unwrapDek(kek,
                    VaultCryptoLogic.parseWrappedKey(blob));
            cachedDek = VaultCryptoLogic.dekFromBytes(dekBytes);
            VaultCryptoLogic.wipe(dekBytes);
            return cachedDek;
        }
        if (encIndexFile.exists() || hasEncryptedFiles()) {
            throw new IllegalStateException(
                    "Clé du coffre introuvable, données conservées intactes");
        }
        byte[] dekBytes = VaultCryptoLogic.generateDek();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, kek);
        cipher.updateAAD(VaultCryptoLogic.wrapAad(
                VaultCryptoLogic.WRAP_TYPE_KEYSTORE));
        byte[] cipherBytes = cipher.doFinal(dekBytes);
        byte[] blob = VaultCryptoLogic.encodeWrappedKey(
                VaultCryptoLogic.WRAP_TYPE_KEYSTORE, 0, new byte[0],
                cipher.getIV(), cipherBytes);
        File tmp = new File(dir, "dek.sgk.tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(blob); out.flush(); out.getFD().sync();
        }
        if (!tmp.renameTo(dekFile)) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            throw new IllegalStateException("Écriture de la clé du coffre impossible");
        }
        cachedDek = VaultCryptoLogic.dekFromBytes(dekBytes);
        VaultCryptoLogic.wipe(dekBytes);
        return cachedDek;
    }

    private boolean hasEncryptedFiles() {
        File[] files = dir.listFiles();
        if (files == null) return false;
        for (File f : files) if (f.getName().endsWith(".sgv")) return true;
        return false;
    }

    private SecretKey kek() throws Exception {
        String alias = "supergallery_vault_kek_v1";
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(alias)) {
            return (SecretKey) ks.getKey(alias, null);
        }
        KeyGenerator gen = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(alias,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setUserAuthenticationRequired(false)
                .setInvalidatedByBiometricEnrollment(false)
                .build());
        return gen.generateKey();
    }

    /** Flux clair d'un élément (déchiffrement en flux si .sgv). */
    public InputStream openPlainStream(MediaItem item) throws Exception {
        File file = fileOf(item);
        if (file == null || !file.exists()) return null;
        if (file.getName().endsWith(".sgv")) {
            return new VaultCryptoLogic.ChunkDecryptingInputStream(
                    new FileInputStream(file), dek(),
                    VaultCryptoLogic.MAGIC_VAULT_FILE);
        }
        return new FileInputStream(file);
    }

    public File fileByName(String name) { return safeFile(name); }

    public long plainSizeByName(String name) {
        List<String> lines = readIndexLines();
        if (lines != null) {
            for (String line : lines) {
                String[] p = line.split("\t", -1);
                if (p.length > 10 && p[0].equals(name)) return parseLong(p[10]);
            }
        }
        return -1;
    }

    /**
     * Migration clair -> chiffré, élément par élément, vérifiée par
     * déchiffrement complet avant suppression du clair. Retourne le
     * nombre migré, -1 si arrêt sur échec (le reste est intact).
     */
    public int migrateLegacy(java.util.function.IntConsumer progress) {
        synchronized (LOCK) {
            List<String> lines = readIndexLines();
            if (lines == null) return -1;
            int migrated = 0;
            int total = 0;
            for (String line : lines) {
                String[] p = line.split("\t", -1);
                if (p.length >= 11 && !(p.length > 11 && "1".equals(p[11]))) total++;
            }
            for (int i = 0; i < lines.size(); i++) {
                String[] parts = lines.get(i).split("\t", -1);
                if (parts.length < 11
                        || (parts.length > 11 && "1".equals(parts[11]))) continue;
                File plain = safeFile(parts[0]);
                if (plain == null || !plain.exists()) continue;
                String encName = plain.getName() + ".sgv";
                File tmp = new File(dir, encName + ".tmp");
                File dest = new File(dir, encName);
                try {
                    String plainHash = hashFile(plain);
                    long plainSize = plain.length();
                    try (InputStream in = new FileInputStream(plain);
                         FileOutputStream out = new FileOutputStream(tmp)) {
                        VaultCryptoLogic.encryptStream(in, out, dek(), plainSize);
                        out.flush(); out.getFD().sync();
                    }
                    VaultCryptoLogic.StreamResult check;
                    try (InputStream in = new FileInputStream(tmp)) {
                        check = VaultCryptoLogic.decryptStream(in,
                                new java.io.ByteArrayOutputStream() {
                                    @Override public void write(int b) { }
                                    @Override public void write(byte[] b, int o, int l) { }
                                }, dek(), VaultCryptoLogic.MAGIC_VAULT_FILE);
                    }
                    if (check.plainBytes != plainSize
                            || !plainHash.equals(check.plainSha256Hex)) {
                        //noinspection ResultOfMethodCallIgnored
                        tmp.delete();
                        return -1;
                    }
                    if (dest.exists()) dest.delete();
                    if (!tmp.renameTo(dest)) return -1;
                    String[] np = new String[13];
                    System.arraycopy(parts, 0, np, 0, Math.min(11, parts.length));
                    for (int k = 0; k < np.length; k++) if (np[k] == null) np[k] = "";
                    np[0] = encName;
                    np[10] = String.valueOf(plainSize);
                    np[11] = "1";
                    np[12] = plainHash;
                    lines.set(i, String.join("\t", np));
                    if (!writeIndexLines(lines)) return -1;
                    //noinspection ResultOfMethodCallIgnored
                    plain.delete();
                    migrated++;
                    if (progress != null) progress.accept(
                            total == 0 ? 100 : migrated * 100 / total);
                } catch (Exception e) {
                    //noinspection ResultOfMethodCallIgnored
                    tmp.delete();
                    return -1;
                }
            }
            return migrated;
        }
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
        String fileName = UUID.randomUUID().toString()
                + extensionOf(item.name) + ".sgv";
        File dest = new File(dir, fileName);
        File tmp = new File(dir, fileName + ".tmp");
        try {
            InputStream raw = context.getContentResolver()
                    .openInputStream(Uri.parse(item.uri));
            if (raw == null) return null;
            VaultCryptoLogic.StreamResult result;
            try (InputStream in = raw;
                 FileOutputStream out = new FileOutputStream(tmp)) {
                result = VaultCryptoLogic.encryptStream(in, out, dek(),
                        item.sizeBytes > 0 ? item.sizeBytes : -1);
                out.flush(); out.getFD().sync();
            }
            if (item.sizeBytes > 0 && result.plainBytes != item.sizeBytes) {
                tmp.delete(); return null;
            }
            VaultCryptoLogic.StreamResult check;
            try (InputStream in = new FileInputStream(tmp)) {
                check = VaultCryptoLogic.decryptStream(in,
                        new java.io.ByteArrayOutputStream() {
                            @Override public void write(int b) { }
                            @Override public void write(byte[] b, int o, int l) { }
                        }, dek(), VaultCryptoLogic.MAGIC_VAULT_FILE);
            }
            if (check.plainBytes != result.plainBytes
                    || !check.plainSha256Hex.equals(result.plainSha256Hex)) {
                tmp.delete(); return null;
            }
            if (!tmp.renameTo(dest)) { tmp.delete(); return null; }
            if (!appendIndex(fileName, item, result.plainBytes,
                    result.plainSha256Hex)) {
                dest.delete(); return null;
            }
            return new MediaItem("content://" + AUTHORITY + "/" + fileName,
                    item.name, "coffre", item.bucketName, item.relativePath,
                    item.mimeType, item.dateMillis, result.plainBytes,
                    item.width, item.height, item.durationMs, item.isVideo, false);
        } catch (Exception e) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            //noinspection ResultOfMethodCallIgnored
            dest.delete();
            return null;
        }
    }

    /** Retire un élément du coffre (fichier privé + index). */
    public boolean remove(MediaItem vaultItem) { synchronized (LOCK) { return removeLocked(vaultItem); } }
    private boolean removeLocked(MediaItem vaultItem) {
        File file = fileOf(vaultItem);
        if (file == null) return false;
        // Index d'abord (0.6.4) : si l'index est illisible ou son
        // écriture échoue, fichier et index restent intacts et
        // l'élément est conservé. L'ordre inverse perdait le
        // fichier puis échouait sur l'index (élément fantôme,
        // export ensuite impossible).
        if (!rewriteIndexExcluding(file.getName())) return false;
        return !file.exists() || file.delete();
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
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream in = openPlainStream(vaultItem);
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
                    String expectedHash = indexHashOf(file.getName());
                    ok = (vaultItem.sizeBytes <= 0
                            || written == vaultItem.sizeBytes)
                            && (expectedHash == null
                            || expectedHash.equals(hex(digest.digest())));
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
            Uri uri = Uri.parse(vaultItem.uri);
            String segment = uri.getLastPathSegment();
            if (segment == null) {
                String path = uri.getPath();
                if (path == null) return null;
                segment = new File(path).getName();
            }
            return safeFile(segment);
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
                && (item.uri.startsWith("file:")
                || item.uri.startsWith("content://" + AUTHORITY + "/"));
    }

    // ---- Index ----------------------------------------------------------------

    private boolean appendIndex(String fileName, MediaItem item,
                                long plainSize, String plainHash) {
        List<String> lines = readIndexLines();
        if (lines == null) return false;
        lines.add(String.join("\t", fileName, clean(item.name),
                clean(item.bucketName),
                item.relativePath == null ? "" : clean(item.relativePath),
                clean(item.mimeType), String.valueOf(item.dateMillis),
                String.valueOf(item.width), String.valueOf(item.height),
                String.valueOf(item.durationMs), item.isVideo ? "1" : "0",
                String.valueOf(plainSize), "1",
                plainHash == null ? "" : plainHash));
        return writeIndexLines(lines);
    }

    private String indexHashOf(String fileName) {
        List<String> lines = readIndexLines();
        if (lines == null) return null;
        for (String line : lines) {
            String[] p = line.split("\t", -1);
            if (p.length > 12 && p[0].equals(fileName)
                    && VaultCryptoLogic.isSha256Hex(p[12])) return p[12];
        }
        return null;
    }

    /** Index chiffré atomique (index-v2.enc) ; l'ancien clair est retiré après. */
    private boolean writeIndexLines(List<String> lines) {
        try {
            StringBuilder sb = new StringBuilder();
            for (String line : lines) sb.append(line).append('\n');
            byte[] blob = VaultCryptoLogic.encryptSmallBlob(dek(), "index-v2",
                    sb.toString().getBytes(StandardCharsets.UTF_8));
            File tmp = new File(dir, "index-v2.enc.tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(blob); out.flush(); out.getFD().sync();
            }
            if (!tmp.renameTo(encIndexFile)) {
                tmp.delete(); return false;
            }
            //noinspection ResultOfMethodCallIgnored
            indexFile.delete();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Null si lecture ratée : l'appelant abandonne sans réécrire. */
    private List<String> readIndexLines() {
        List<String> lines = new ArrayList<>();
        try {
            if (encIndexFile.exists()) {
                byte[] plain = VaultCryptoLogic.decryptSmallBlob(dek(), "index-v2",
                        Files.readAllBytes(encIndexFile.toPath()));
                for (String line : new String(plain, StandardCharsets.UTF_8)
                        .split("\n", -1)) {
                    if (!line.trim().isEmpty()) lines.add(line);
                }
                return lines;
            }
        } catch (Exception e) {
            return null;
        }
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

    // ---- Export / import de secours chiffré -------------------------------
    /** Fichier unique protégé par mot de passe (SGXP + zip chiffré SGX1). */
    public boolean exportBackup(OutputStream destination, char[] password) {
        synchronized (LOCK) {
            try {
                VaultCryptoLogic.validateExportPassword(password);
                List<String> lines = readIndexLines();
                if (lines == null) return false;
                // Pré-contrôle (0.6.4) : tous les fichiers présents
                // avant d'écrire le moindre octet, sinon l'export
                // partiel écrasait le fichier de destination.
                for (String line : lines) {
                    String[] p = line.split("\t", -1);
                    if (p.length < 11) continue;
                    File f = safeFile(p[0]);
                    if (f == null || !f.exists()) return false;
                }
                byte[] salt = VaultCryptoLogic.randomBytes(
                        VaultCryptoLogic.SALT_LEN);
                SecretKey key = VaultCryptoLogic.deriveExportKey(password, salt,
                        VaultCryptoLogic.EXPORT_ITERATIONS);
                destination.write(VaultCryptoLogic.encodeExportPreamble(
                        VaultCryptoLogic.EXPORT_ITERATIONS, salt));
                List<String> manifest = new ArrayList<>();
                List<String[]> entries = new ArrayList<>();
                for (String line : lines) {
                    String[] p = line.split("\t", -1);
                    if (p.length < 11) continue;
                    String entryName = p[0].replace(".sgv", "");
                    String[] mp = p.clone();
                    mp[0] = entryName;
                    manifest.add(String.join("\t", mp));
                    entries.add(new String[]{entryName, p[0]});
                }
                try (VaultCryptoLogic.ChunkEncryptingOutputStream enc =
                             new VaultCryptoLogic.ChunkEncryptingOutputStream(
                                     destination, key,
                                     VaultCryptoLogic.MAGIC_EXPORT_STREAM,
                                     VaultCryptoLogic.DEFAULT_CHUNK_SIZE,
                                     VaultCryptoLogic.randomBytes(
                                             VaultCryptoLogic.NONCE_PREFIX_LEN), -1);
                     ZipOutputStream zip = new ZipOutputStream(enc)) {
                    zip.setLevel(0);
                    zip.putNextEntry(new ZipEntry("manifest.tsv"));
                    zip.write(String.join("\n", manifest)
                            .getBytes(StandardCharsets.UTF_8));
                    zip.closeEntry();
                    for (String[] entry : entries) {
                        File file = safeFile(entry[1]);
                        if (file == null || !file.exists()) return false;
                        zip.putNextEntry(new ZipEntry("files/" + entry[0]));
                        MediaItem probe = new MediaItem(
                                "content://" + AUTHORITY + "/" + entry[1],
                                entry[0], "coffre", "", null, "", 0, 0, 0, 0, 0,
                                false, false);
                        try (InputStream in = openPlainStream(probe)) {
                            byte[] buf = new byte[64 * 1024];
                            int read;
                            while ((read = in.read(buf)) != -1) {
                                zip.write(buf, 0, read);
                            }
                        }
                        zip.closeEntry();
                    }
                    zip.finish();
                }
                destination.flush();
                return true;
            } catch (Exception e) {
                return false;
            }
        }
    }

    /** Import tout-ou-rien vérifié ; retourne le nombre importé, -1 si échec. */
    public int importBackup(InputStream source, char[] password) {
        synchronized (LOCK) {
            File staging = new File(context.getCacheDir(),
                    "coffre-import-" + UUID.randomUUID());
            List<File> committed = new ArrayList<>();
            try {
                byte[] preambleBytes = new byte[VaultCryptoLogic.EXPORT_PREAMBLE_LEN];
                int got = 0;
                while (got < preambleBytes.length) {
                    int read = source.read(preambleBytes, got,
                            preambleBytes.length - got);
                    if (read < 0) throw new IllegalStateException("import refusé");
                    got += read;
                }
                VaultCryptoLogic.ExportPreamble preamble =
                        VaultCryptoLogic.parseExportPreamble(preambleBytes);
                SecretKey key = VaultCryptoLogic.deriveExportKey(password,
                        preamble.salt, preamble.iterations);
                //noinspection ResultOfMethodCallIgnored
                staging.mkdirs();
                List<String> manifest = null;
                Set<String> extracted = new HashSet<>();
                try (VaultCryptoLogic.ChunkDecryptingInputStream dec =
                             new VaultCryptoLogic.ChunkDecryptingInputStream(
                                     source, key,
                                     VaultCryptoLogic.MAGIC_EXPORT_STREAM);
                     ZipInputStream zip = new ZipInputStream(dec)) {
                    ZipEntry entry;
                    byte[] buf = new byte[64 * 1024];
                    while ((entry = zip.getNextEntry()) != null) {
                        String name = entry.getName();
                        if (!VaultCryptoLogic.isSafeExportEntryName(name)) throw new IllegalStateException("import refusé");
                        if ("manifest.tsv".equals(name)) {
                            java.io.ByteArrayOutputStream bos =
                                    new java.io.ByteArrayOutputStream();
                            int read;
                            while ((read = zip.read(buf)) != -1) bos.write(buf, 0, read);
                            manifest = new ArrayList<>();
                            for (String line : new String(bos.toByteArray(),
                                    StandardCharsets.UTF_8).split("\n", -1)) {
                                if (!line.trim().isEmpty()) manifest.add(line);
                            }
                        } else {
                            name = name.substring("files/".length());
                            File out = new File(staging, name);
                            try (FileOutputStream fos = new FileOutputStream(out)) {
                                int read;
                                while ((read = zip.read(buf)) != -1) {
                                    fos.write(buf, 0, read);
                                }
                            }
                            extracted.add(name);
                        }
                        zip.closeEntry();
                    }
                }
                if (manifest == null) throw new IllegalStateException("import refusé");
                List<String> lines = readIndexLines();
                if (lines == null) throw new IllegalStateException("import refusé");
                Set<String> existingHashes = new HashSet<>();
                for (String line : lines) {
                    String[] p = line.split("\t", -1);
                    if (p.length > 12) existingHashes.add(p[12]);
                }
                int imported = 0;
                for (String line : manifest) {
                    String[] p = line.split("\t", -1);
                    if (p.length < 11 || !extracted.contains(p[0])) throw new IllegalStateException("import refusé");
                    File plain = new File(staging, p[0]);
                    String hash = hashFile(plain);
                    if (p.length > 12 && VaultCryptoLogic.isSha256Hex(p[12])
                            && !hash.equals(p[12])) throw new IllegalStateException("import refusé");
                    if (existingHashes.contains(hash)) continue;
                    String encName = UUID.randomUUID().toString()
                            + extensionOf(p[1]) + ".sgv";
                    File tmp = new File(dir, encName + ".tmp");
                    File dest = new File(dir, encName);
                    try (InputStream in = new FileInputStream(plain);
                         FileOutputStream out = new FileOutputStream(tmp)) {
                        VaultCryptoLogic.encryptStream(in, out, dek(),
                                plain.length());
                        out.flush(); out.getFD().sync();
                    }
                    if (!tmp.renameTo(dest)) throw new IllegalStateException("import refusé");
                    committed.add(dest);
                    String[] np = new String[13];
                    System.arraycopy(p, 0, np, 0, Math.min(11, p.length));
                    for (int k = 0; k < np.length; k++) if (np[k] == null) np[k] = "";
                    np[0] = encName;
                    np[10] = String.valueOf(plain.length());
                    np[11] = "1";
                    np[12] = hash;
                    lines.add(String.join("\t", np));
                    existingHashes.add(hash);
                    imported++;
                }
                if (!writeIndexLines(lines)) {
                    for (File f : committed) f.delete();
                    throw new IllegalStateException("import refusé");
                }
                return imported;
            } catch (Exception e) {
                // Tout-ou-rien (0.6.4) : les fichiers déjà posés
                // dans le coffre sont retirés, l'index n'a pas été
                // réécrit, aucun orphelin chiffré ne subsiste.
                for (File f : committed) {
                    //noinspection ResultOfMethodCallIgnored
                    f.delete();
                }
                return -1;
            } finally {
                deleteRecursive(staging);
            }
        }
    }

    private static void deleteRecursive(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) for (File c : children) deleteRecursive(c);
        //noinspection ResultOfMethodCallIgnored
        file.delete();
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
