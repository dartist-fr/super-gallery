package fr.dartist.supergallery;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Logique pure du coffre renforcé (préparation 0.5.0) : AUCUNE dépendance
 * Android, Java 8, testable sur JVM ordinaire comme MediaItem/MediaLogic.
 * Tout ce qui touche Android Keystore, les fichiers, MediaStore, SAF ou
 * l'UI reste dans VaultStore/MainActivity/ViewerActivity/ThumbLoader,
 * qui appellent cette classe.
 *
 * Formats définis ici (stables, versionnés, ne jamais réinterpréter) :
 *
 * 1) Fichier média chiffré « SGV1 » (et conteneur d'export « SGX1 »,
 *    même mécanique, magic différent donc AAD différent) :
 *    en-tête fixe 32 octets, puis enregistrements de chunks AES-256-GCM.
 *      [0..3]   magic "SGV1" ou "SGX1"
 *      [4]      version = 1
 *      [5]      flags : bit0 = plainLength connu
 *      [6..7]   headerLen u16 BE = 32
 *      [8..11]  chunkSize u32 BE (taille claire d'un chunk plein)
 *      [12..19] noncePrefix aléatoire 8 octets, unique par fichier
 *      [20..27] plainLength i64 BE, -1 si inconnu à l'écriture
 *      [28..31] réservé, zéro à l'écriture, ignoré à la lecture v1
 *    Puis, pour chaque chunk i (0,1,2,...) :
 *      u32 BE cipherLen, puis cipherLen octets = chiffré + tag GCM 16.
 *    IV du chunk i = noncePrefix (8) || u32 BE i  (12 octets).
 *    AAD du chunk i = magic || version || chunkSize u32 || noncePrefix
 *                     || u32 BE i || finalFlag (0 ou 1).
 *    Le dernier enregistrement est TOUJOURS un chunk final vide
 *    (cipherLen = 16, tag seul, finalFlag = 1) : il rend détectables
 *    troncature, réordonnancement, duplication et suppression de chunk,
 *    même quand plainLength est inconnu (copie en flux depuis MediaStore).
 *    plainLength n'est volontairement PAS dans l'AAD (inconnu en flux) :
 *    le modifier ne forge aucun clair, il fait seulement échouer la
 *    validation de taille totale. La taille claire de référence est
 *    celle de l'index (colonne 11), comptée pendant le chiffrement.
 *    Un chunk n'est libéré en clair qu'après vérification de son tag.
 *
 * 2) Petit blob chiffré « SGI1 » (index du coffre) :
 *    magic 4 || version 1 || IV 12 || chiffré+tag, AAD = domaine fourni
 *    par l'appelant (ex. "supergallery-vault-index-v2").
 *
 * 3) Clé DEK emballée « SGK1 » (par la clé Keystore, ou par un mot de
 *    passe d'export) :
 *    magic 4 || version 1 || type 1 (1=Keystore, 2=mot de passe)
 *    || iterations u32 || saltLen u8 || salt || ivLen u8 || IV
 *    || cipherLen u16 || DEK chiffrée+tag. AAD = "SGV-DEK-v1" || type.
 *    Pour Keystore, le chiffrement se fait côté Android sans IV imposé
 *    (randomized encryption) et l'IV produit est rangé via encodeWrappedKey.
 *
 * 4) Export secours : préambule « SGXP » puis flux SGX1 dont le clair
 *    est un zip (manifest.tsv + files/<nom>) construit côté Android.
 *      [0..3] "SGXP"  [4] version=1  [5] réservé
 *      [6..7] preambleLen u16 BE = 32
 *      [8..11] iterations PBKDF2 u32 BE
 *      [12..27] sel 16 octets
 *      [28..31] réservé zéro
 *    Clé = PBKDF2-HMAC-SHA256 (voir deriveExportKey pour la
 *    normalisation du mot de passe, identique JVM/Android).
 *
 * 5) Schéma 3x3 : cellules 0..8 ligne par ligne, 4 à 9 points sans
 *    répétition, point intermédiaire inséré comme Android. Stocké
 *    exactement comme le PIN de Store : sel 16 octets en hex séparé,
 *    hash "pbkdf2$60000$<hex 64>" (PBKDF2-HMAC-SHA256, 256 bits).
 *
 * 6) Ligne d'index v2 : les 11 colonnes TSV historiques de VaultStore
 *    + colonne 12 = SHA-256 hex du clair, colonne 13 = version de
 *    chiffrement (0 = clair hérité, 1 = SGV1). Lecture tolérante
 *    11..13 colonnes, écriture toujours 13.
 */
public final class VaultCryptoLogic {

    private VaultCryptoLogic() {
    }

    // ---- Constantes -----------------------------------------------------

    public static final String MAGIC_VAULT_FILE = "SGV1";
    public static final String MAGIC_EXPORT_STREAM = "SGX1";
    public static final String MAGIC_SMALL_BLOB = "SGI1";
    public static final String MAGIC_WRAPPED_KEY = "SGK1";
    public static final String MAGIC_EXPORT_PREAMBLE = "SGXP";

    public static final int FORMAT_VERSION = 1;
    public static final int HEADER_LEN = 32;
    public static final int EXPORT_PREAMBLE_LEN = 32;
    public static final int NONCE_PREFIX_LEN = 8;
    public static final int GCM_TAG_BITS = 128;
    public static final int GCM_TAG_LEN = 16;
    public static final int IV_LEN = 12;
    public static final int DEK_LEN = 32;          // AES-256
    public static final int SALT_LEN = 16;

    /** 256 Kio : compromis miniature/vidéo (accès aléatoire) et surcoût. */
    public static final int DEFAULT_CHUNK_SIZE = 256 * 1024;
    public static final int MIN_CHUNK_SIZE = 64 * 1024;
    public static final int MAX_CHUNK_SIZE = 4 * 1024 * 1024;

    /** Même coût que le PIN actuel de Store (PIN_ITERATIONS = 60 000). */
    public static final int PATTERN_ITERATIONS = 60_000;
    /** Export : le mot de passe est la seule protection du fichier. */
    public static final int EXPORT_ITERATIONS = 600_000;
    public static final int MIN_IMPORT_ITERATIONS = 100_000;
    public static final int MAX_IMPORT_ITERATIONS = 2_000_000;
    public static final int MIN_EXPORT_PASSWORD_LEN = 12;
    public static final int MAX_EXPORT_PASSWORD_LEN = 256;

    public static final int WRAP_TYPE_KEYSTORE = 1;
    public static final int WRAP_TYPE_PASSWORD = 2;

    public static final int ENC_PLAIN_LEGACY = 0;
    public static final int ENC_SGV1 = 1;

    private static final int FLAG_PLAIN_LENGTH_KNOWN = 1;

    // ---- En-tête de flux chiffré -----------------------------------------

    public static final class Header {
        public final String magic;
        public final int version;
        public final int chunkSize;
        public final byte[] noncePrefix;   // 8 octets, copie défensive
        public final long plainLength;     // -1 si inconnu

        Header(String magic, int version, int chunkSize,
               byte[] noncePrefix, long plainLength) {
            this.magic = magic;
            this.version = version;
            this.chunkSize = chunkSize;
            this.noncePrefix = noncePrefix.clone();
            this.plainLength = plainLength;
        }
    }

    public static byte[] encodeHeader(String magic, int chunkSize,
                                      byte[] noncePrefix, long plainLength) {
        validateMagic(magic);
        validateChunkSize(chunkSize);
        if (noncePrefix == null || noncePrefix.length != NONCE_PREFIX_LEN) {
            throw new IllegalArgumentException("noncePrefix: 8 octets requis");
        }
        if (plainLength < -1) {
            throw new IllegalArgumentException("plainLength < -1");
        }
        byte[] out = new byte[HEADER_LEN];
        writeAscii(out, 0, magic);
        out[4] = (byte) FORMAT_VERSION;
        out[5] = (byte) (plainLength >= 0 ? FLAG_PLAIN_LENGTH_KNOWN : 0);
        writeU16(out, 6, HEADER_LEN);
        writeU32(out, 8, chunkSize);
        System.arraycopy(noncePrefix, 0, out, 12, NONCE_PREFIX_LEN);
        writeI64(out, 20, plainLength);
        return out;
    }

    /** Rejette tout en-tête douteux : jamais de lecture « au mieux ». */
    public static Header parseHeader(byte[] bytes) throws IOException {
        if (bytes == null || bytes.length < HEADER_LEN) {
            throw new IOException("En-tête coffre tronqué");
        }
        String magic = readAscii(bytes, 0, 4);
        if (!MAGIC_VAULT_FILE.equals(magic)
                && !MAGIC_EXPORT_STREAM.equals(magic)) {
            throw new IOException("Magic coffre inconnu");
        }
        int version = bytes[4] & 0xFF;
        if (version != FORMAT_VERSION) {
            throw new IOException("Version coffre non gérée: " + version);
        }
        int headerLen = readU16(bytes, 6);
        if (headerLen != HEADER_LEN) {
            throw new IOException("Longueur d'en-tête coffre invalide");
        }
        long chunkSize = readU32(bytes, 8);
        if (chunkSize < MIN_CHUNK_SIZE || chunkSize > MAX_CHUNK_SIZE) {
            throw new IOException("Taille de chunk coffre invalide");
        }
        byte[] noncePrefix = Arrays.copyOfRange(bytes, 12, 20);
        long plainLength = readI64(bytes, 20);
        boolean known = (bytes[5] & FLAG_PLAIN_LENGTH_KNOWN) != 0;
        if (known && plainLength < 0) {
            throw new IOException("plainLength coffre incohérent");
        }
        if (!known) plainLength = -1;
        return new Header(magic, version, (int) chunkSize,
                noncePrefix, plainLength);
    }

    /** Vrai si les 4 premiers octets annoncent un flux SGV1/SGX1. */
    public static boolean looksEncrypted(byte[] firstBytes) {
        if (firstBytes == null || firstBytes.length < 4) return false;
        String magic = readAscii(firstBytes, 0, 4);
        return MAGIC_VAULT_FILE.equals(magic)
                || MAGIC_EXPORT_STREAM.equals(magic);
    }

    private static void validateMagic(String magic) {
        if (!MAGIC_VAULT_FILE.equals(magic)
                && !MAGIC_EXPORT_STREAM.equals(magic)) {
            throw new IllegalArgumentException("Magic non autorisé: " + magic);
        }
    }

    private static void validateChunkSize(int chunkSize) {
        if (chunkSize < MIN_CHUNK_SIZE || chunkSize > MAX_CHUNK_SIZE) {
            throw new IllegalArgumentException("chunkSize hors bornes");
        }
    }

    // ---- Mathématiques de chunks (accès aléatoire vidéo) -----------------

    /** Nombre de chunks de données (hors chunk final vide). */
    public static long dataChunkCount(long plainLength, int chunkSize) {
        if (plainLength < 0) throw new IllegalArgumentException("plainLength");
        validateChunkSize(chunkSize);
        if (plainLength == 0) return 0;
        return (plainLength + chunkSize - 1) / chunkSize;
    }

    /** Taille totale du fichier chiffré pour un clair de plainLength. */
    public static long cipherFileLength(long plainLength, int chunkSize) {
        long chunks = dataChunkCount(plainLength, chunkSize);
        // en-tête + par chunk (4 + clair + tag) + chunk final (4 + tag)
        return HEADER_LEN + plainLength
                + chunks * (4L + GCM_TAG_LEN) + (4L + GCM_TAG_LEN);
    }

    public static long chunkIndexForOffset(long plainOffset, int chunkSize) {
        if (plainOffset < 0) throw new IllegalArgumentException("offset");
        validateChunkSize(chunkSize);
        return plainOffset / chunkSize;
    }

    public static int offsetInChunk(long plainOffset, int chunkSize) {
        if (plainOffset < 0) throw new IllegalArgumentException("offset");
        validateChunkSize(chunkSize);
        return (int) (plainOffset % chunkSize);
    }

    /**
     * Décalage dans le fichier chiffré de l'enregistrement du chunk i.
     * Valable parce que tous les chunks avant le dernier sont pleins.
     */
    public static long recordFileOffset(long chunkIndex, int chunkSize) {
        if (chunkIndex < 0 || chunkIndex > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("chunkIndex");
        }
        validateChunkSize(chunkSize);
        return HEADER_LEN + chunkIndex * (4L + chunkSize + GCM_TAG_LEN);
    }

    /** Longueur claire du chunk i, plainLength effectif connu (index). */
    public static int plainChunkLength(long plainLength, int chunkSize,
                                       long chunkIndex) {
        long chunks = dataChunkCount(plainLength, chunkSize);
        if (chunkIndex < 0 || chunkIndex >= chunks) {
            throw new IllegalArgumentException("chunkIndex hors fichier");
        }
        long remaining = plainLength - chunkIndex * (long) chunkSize;
        return (int) Math.min(chunkSize, remaining);
    }

    static byte[] chunkIv(byte[] noncePrefix, long chunkIndex) {
        if (chunkIndex < 0 || chunkIndex > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("chunkIndex");
        }
        byte[] iv = new byte[IV_LEN];
        System.arraycopy(noncePrefix, 0, iv, 0, NONCE_PREFIX_LEN);
        writeU32(iv, 8, chunkIndex);
        return iv;
    }

    static byte[] chunkAad(Header header, long chunkIndex, boolean isFinal) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(24);
        byte[] magic = header.magic.getBytes(StandardCharsets.US_ASCII);
        out.write(magic, 0, magic.length);
        out.write(header.version);
        byte[] tmp = new byte[4];
        writeU32(tmp, 0, header.chunkSize);
        out.write(tmp, 0, 4);
        out.write(header.noncePrefix, 0, NONCE_PREFIX_LEN);
        writeU32(tmp, 0, chunkIndex);
        out.write(tmp, 0, 4);
        out.write(isFinal ? 1 : 0);
        return out.toByteArray();
    }

    // ---- Chiffrement / déchiffrement de flux ------------------------------

    public static final class StreamResult {
        public final long plainBytes;
        public final String plainSha256Hex;
        public final long dataChunks;

        StreamResult(long plainBytes, String plainSha256Hex, long dataChunks) {
            this.plainBytes = plainBytes;
            this.plainSha256Hex = plainSha256Hex;
            this.dataChunks = dataChunks;
        }
    }

    public static StreamResult encryptStream(InputStream in, OutputStream out,
                                             SecretKey key, long plainLength)
            throws IOException {
        return encryptStream(in, out, key, MAGIC_VAULT_FILE,
                DEFAULT_CHUNK_SIZE, randomBytes(NONCE_PREFIX_LEN), plainLength);
    }

    /** Surcharge déterministe pour les tests (nonce/chunk imposés). */
    public static StreamResult encryptStream(InputStream in, OutputStream out,
                                             SecretKey key, String magic,
                                             int chunkSize, byte[] noncePrefix,
                                             long plainLength)
            throws IOException {
        ChunkEncryptingOutputStream encryptor = new ChunkEncryptingOutputStream(
                out, key, magic, chunkSize, noncePrefix, plainLength);
        byte[] buffer = new byte[64 * 1024];
        int read;
        while ((read = in.read(buffer)) != -1) {
            encryptor.write(buffer, 0, read);
        }
        encryptor.finish();
        return new StreamResult(encryptor.plainBytes(),
                encryptor.plainSha256Hex(), encryptor.dataChunks());
    }

    /**
     * Déchiffre tout le flux en vérifiant chaque tag, le chunk final,
     * l'absence d'octets après le chunk final et, si connu, plainLength.
     * C'est la vérification complète (migration, restauration, export) ;
     * l'affichage peut se contenter de ChunkDecryptingInputStream.
     */
    public static StreamResult decryptStream(InputStream in, OutputStream out,
                                             SecretKey key, String expectedMagic)
            throws IOException {
        ChunkDecryptingInputStream decryptor =
                new ChunkDecryptingInputStream(in, key, expectedMagic);
        MessageDigest digest = sha256();
        byte[] buffer = new byte[64 * 1024];
        long total = 0;
        int read;
        while ((read = decryptor.read(buffer)) != -1) {
            out.write(buffer, 0, read);
            digest.update(buffer, 0, read);
            total += read;
        }
        out.flush();
        return new StreamResult(total, toHex(digest.digest()),
                decryptor.dataChunksRead());
    }

    /**
     * Écriture chiffrée en flux. close() termine (chunk final) puis ferme
     * le flux sous-jacent : ZipOutputStream posé dessus peut donc être
     * fermé normalement pour l'export. flush() ne termine jamais.
     */
    public static final class ChunkEncryptingOutputStream extends OutputStream {
        private final OutputStream out;
        private final SecretKey key;
        private final Header header;
        private final byte[] chunkBuffer;
        private final MessageDigest digest = sha256();
        private int buffered = 0;
        private long chunkIndex = 0;
        private long plainBytes = 0;
        private boolean finished = false;

        public ChunkEncryptingOutputStream(OutputStream out, SecretKey key,
                                           String magic, int chunkSize,
                                           byte[] noncePrefix,
                                           long plainLength)
                throws IOException {
            if (out == null || key == null) {
                throw new IllegalArgumentException("flux/clé null");
            }
            this.out = out;
            this.key = key;
            this.header = new Header(magic, FORMAT_VERSION, chunkSize,
                    noncePrefix, plainLength);
            this.chunkBuffer = new byte[chunkSize];
            out.write(encodeHeader(magic, chunkSize, noncePrefix, plainLength));
        }

        @Override
        public void write(int b) throws IOException {
            write(new byte[]{(byte) b}, 0, 1);
        }

        @Override
        public void write(byte[] bytes, int offset, int length)
                throws IOException {
            if (finished) throw new IOException("Flux coffre déjà terminé");
            if (bytes == null) throw new NullPointerException("bytes");
            int pos = offset;
            int remaining = length;
            while (remaining > 0) {
                int take = Math.min(remaining, chunkBuffer.length - buffered);
                System.arraycopy(bytes, pos, chunkBuffer, buffered, take);
                buffered += take;
                pos += take;
                remaining -= take;
                if (buffered == chunkBuffer.length) flushChunk();
            }
        }

        private void flushChunk() throws IOException {
            writeChunk(chunkBuffer, buffered, false);
            digest.update(chunkBuffer, 0, buffered);
            plainBytes += buffered;
            buffered = 0;
            chunkIndex++;
        }

        private void writeChunk(byte[] plain, int length, boolean isFinal)
                throws IOException {
            try {
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(
                        GCM_TAG_BITS, chunkIv(header.noncePrefix, chunkIndex)));
                cipher.updateAAD(chunkAad(header, chunkIndex, isFinal));
                byte[] cipherBytes = cipher.doFinal(plain, 0, length);
                byte[] len = new byte[4];
                writeU32(len, 0, cipherBytes.length);
                out.write(len);
                out.write(cipherBytes);
            } catch (IOException e) {
                throw e;
            } catch (Exception e) {
                throw new IOException("Chiffrement coffre impossible", e);
            }
        }

        /** Écrit le dernier chunk partiel + le chunk final vide. */
        public void finish() throws IOException {
            if (finished) return;
            if (buffered > 0) flushChunk();
            if (header.plainLength >= 0 && plainBytes != header.plainLength) {
                // Le fichier produit est incohérent : l'appelant doit le
                // jeter (il écrit toujours dans un temporaire vérifié).
                throw new IOException("Taille claire inattendue: "
                        + plainBytes + " != " + header.plainLength);
            }
            writeChunk(new byte[0], 0, true);
            finished = true;
            out.flush();
        }

        @Override
        public void flush() throws IOException {
            out.flush();
        }

        @Override
        public void close() throws IOException {
            try {
                finish();
            } finally {
                out.close();
            }
        }

        public long plainBytes() {
            return plainBytes + buffered;
        }

        public long dataChunks() {
            return chunkIndex + (buffered > 0 ? 1 : 0);
        }

        /** Valable seulement après finish(). */
        public String plainSha256Hex() {
            if (!finished) throw new IllegalStateException("finish() d'abord");
            return toHex(digest.digest());
        }

        public Header header() {
            return header;
        }
    }

    /**
     * Lecture déchiffrée en flux : un chunk n'est libéré qu'après
     * vérification de son tag. EOF (-1) seulement après chunk final
     * vérifié et absence d'octets surnuméraires ; toute troncature ou
     * altération lève IOException au lieu d'un EOF silencieux.
     * mark/reset non gérés : envelopper dans BufferedInputStream si le
     * lecteur (EXIF) en a besoin.
     */
    public static final class ChunkDecryptingInputStream extends InputStream {
        private final InputStream in;
        private final SecretKey key;
        private final Header header;
        private byte[] plainChunk = new byte[0];
        private int plainPos = 0;
        private long chunkIndex = 0;
        private long plainBytes = 0;
        private boolean sawFinal = false;
        private boolean eof = false;

        public ChunkDecryptingInputStream(InputStream in, SecretKey key,
                                          String expectedMagic)
                throws IOException {
            if (in == null || key == null) {
                throw new IllegalArgumentException("flux/clé null");
            }
            this.in = in;
            this.key = key;
            byte[] headerBytes = readFully(in, HEADER_LEN);
            this.header = parseHeader(headerBytes);
            if (expectedMagic != null && !expectedMagic.equals(header.magic)) {
                throw new IOException("Magic coffre inattendu: " + header.magic);
            }
        }

        public Header header() {
            return header;
        }

        public long dataChunksRead() {
            return sawFinal ? chunkIndex : chunkIndex;
        }

        private boolean fill() throws IOException {
            if (eof) return false;
            if (plainPos < plainChunk.length) return true;
            byte[] lenBytes = readUpTo(in, 4);
            if (lenBytes.length == 0) {
                throw new IOException("Flux coffre tronqué: chunk final absent");
            }
            if (lenBytes.length < 4) {
                throw new IOException("Flux coffre tronqué: longueur de chunk");
            }
            long cipherLen = readU32(lenBytes, 0);
            if (cipherLen < GCM_TAG_LEN
                    || cipherLen > (long) header.chunkSize + GCM_TAG_LEN) {
                throw new IOException("Longueur de chunk coffre invalide");
            }
            byte[] cipherBytes = readFully(in, (int) cipherLen);
            boolean isFinal = cipherLen == GCM_TAG_LEN;
            // Un chunk de données vide n'existe pas : cipherLen == tag
            // signifie chunk final, et son AAD doit le confirmer.
            byte[] plain = decryptChunkBytes(key, header, chunkIndex,
                    cipherBytes, isFinal);
            if (isFinal) {
                if (plain.length != 0) {
                    throw new IOException("Chunk final coffre non vide");
                }
                if (in.read() != -1) {
                    throw new IOException("Octets après le chunk final coffre");
                }
                if (header.plainLength >= 0
                        && plainBytes != header.plainLength) {
                    throw new IOException("Taille claire coffre incohérente");
                }
                sawFinal = true;
                eof = true;
                plainChunk = new byte[0];
                plainPos = 0;
                return false;
            }
            if (plain.length == 0) {
                throw new IOException("Chunk de données coffre vide");
            }
            // Tous les chunks sauf le dernier de données sont pleins :
            // un chunk court suivi d'autres données est une altération.
            // On ne peut le savoir qu'au chunk suivant ; la taille totale
            // et les tags bornent déjà le risque, et l'accès aléatoire
            // suppose cette invariant (garantie par l'écrivain).
            plainChunk = plain;
            plainPos = 0;
            plainBytes += plain.length;
            chunkIndex++;
            return true;
        }

        @Override
        public int read() throws IOException {
            if (!fill()) return -1;
            return plainChunk[plainPos++] & 0xFF;
        }

        @Override
        public int read(byte[] bytes, int offset, int length)
                throws IOException {
            if (bytes == null) throw new NullPointerException("bytes");
            if (length == 0) return 0;
            if (!fill()) return -1;
            int take = Math.min(length, plainChunk.length - plainPos);
            System.arraycopy(plainChunk, plainPos, bytes, offset, take);
            plainPos += take;
            return take;
        }

        @Override
        public long skip(long count) throws IOException {
            long skipped = 0;
            byte[] scratch = new byte[8192];
            while (skipped < count) {
                int read = read(scratch, 0,
                        (int) Math.min(scratch.length, count - skipped));
                if (read == -1) break;
                skipped += read;
            }
            return skipped;
        }

        @Override
        public int available() {
            return plainChunk.length - plainPos;
        }

        @Override
        public void close() throws IOException {
            in.close();
        }
    }

    /**
     * Déchiffre un enregistrement isolé (accès aléatoire vidéo via
     * ProxyFileDescriptorCallback côté Android). cipherBytes inclut le tag.
     */
    public static byte[] decryptChunk(SecretKey key, Header header,
                                      long chunkIndex, byte[] cipherBytes)
            throws IOException {
        if (cipherBytes == null || cipherBytes.length < GCM_TAG_LEN
                || cipherBytes.length > header.chunkSize + GCM_TAG_LEN) {
            throw new IOException("Chunk coffre invalide");
        }
        return decryptChunkBytes(key, header, chunkIndex, cipherBytes, false);
    }

    private static byte[] decryptChunkBytes(SecretKey key, Header header,
                                            long chunkIndex,
                                            byte[] cipherBytes,
                                            boolean isFinal)
            throws IOException {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(
                    GCM_TAG_BITS, chunkIv(header.noncePrefix, chunkIndex)));
            cipher.updateAAD(chunkAad(header, chunkIndex, isFinal));
            return cipher.doFinal(cipherBytes);
        } catch (Exception e) {
            // Tag invalide, mauvaise clé, chunk déplacé : même réponse,
            // aucun clair partiel, aucun détail exploitable.
            throw new IOException("Chunk coffre illisible ou altéré", e);
        }
    }

    // ---- Petit blob (index) ------------------------------------------------

    public static byte[] encryptSmallBlob(SecretKey key, String domain,
                                          byte[] plain) throws IOException {
        return encryptSmallBlob(key, domain, plain, randomBytes(IV_LEN));
    }

    public static byte[] encryptSmallBlob(SecretKey key, String domain,
                                          byte[] plain, byte[] iv)
            throws IOException {
        if (key == null || domain == null || plain == null
                || iv == null || iv.length != IV_LEN) {
            throw new IllegalArgumentException("blob coffre: paramètres");
        }
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key,
                    new GCMParameterSpec(GCM_TAG_BITS, iv));
            cipher.updateAAD(domain.getBytes(StandardCharsets.UTF_8));
            byte[] cipherBytes = cipher.doFinal(plain);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            out.write(MAGIC_SMALL_BLOB.getBytes(StandardCharsets.US_ASCII));
            out.write(FORMAT_VERSION);
            out.write(iv);
            out.write(cipherBytes);
            return out.toByteArray();
        } catch (Exception e) {
            throw new IOException("Chiffrement index coffre impossible", e);
        }
    }

    public static byte[] decryptSmallBlob(SecretKey key, String domain,
                                          byte[] blob) throws IOException {
        if (key == null || domain == null || blob == null
                || blob.length < 4 + 1 + IV_LEN + GCM_TAG_LEN
                || !MAGIC_SMALL_BLOB.equals(readAscii(blob, 0, 4))
                || (blob[4] & 0xFF) != FORMAT_VERSION) {
            throw new IOException("Blob coffre invalide");
        }
        byte[] iv = Arrays.copyOfRange(blob, 5, 5 + IV_LEN);
        byte[] cipherBytes = Arrays.copyOfRange(blob, 5 + IV_LEN, blob.length);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key,
                    new GCMParameterSpec(GCM_TAG_BITS, iv));
            cipher.updateAAD(domain.getBytes(StandardCharsets.UTF_8));
            return cipher.doFinal(cipherBytes);
        } catch (Exception e) {
            throw new IOException("Blob coffre illisible ou altéré", e);
        }
    }

    // ---- DEK et emballage ---------------------------------------------------

    public static byte[] generateDek() {
        return randomBytes(DEK_LEN);
    }

    public static SecretKey dekFromBytes(byte[] dek) {
        if (dek == null || dek.length != DEK_LEN) {
            throw new IllegalArgumentException("DEK: 32 octets requis");
        }
        return new SecretKeySpec(dek, "AES");
    }

    public static final class WrappedKey {
        public final int type;
        public final int iterations;   // 0 pour Keystore
        public final byte[] salt;      // vide pour Keystore
        public final byte[] iv;
        public final byte[] cipherBytes;

        WrappedKey(int type, int iterations, byte[] salt, byte[] iv,
                   byte[] cipherBytes) {
            this.type = type;
            this.iterations = iterations;
            this.salt = salt.clone();
            this.iv = iv.clone();
            this.cipherBytes = cipherBytes.clone();
        }
    }

    public static byte[] wrapAad(int type) {
        byte[] base = "SGV-DEK-v1".getBytes(StandardCharsets.US_ASCII);
        byte[] aad = Arrays.copyOf(base, base.length + 1);
        aad[base.length] = (byte) type;
        return aad;
    }

    public static byte[] encodeWrappedKey(int type, int iterations,
                                          byte[] salt, byte[] iv,
                                          byte[] cipherBytes) {
        if (type != WRAP_TYPE_KEYSTORE && type != WRAP_TYPE_PASSWORD) {
            throw new IllegalArgumentException("type d'emballage");
        }
        if (salt == null) salt = new byte[0];
        if (iv == null || iv.length != IV_LEN
                || cipherBytes == null
                || cipherBytes.length != DEK_LEN + GCM_TAG_LEN
                || salt.length > 64 || iterations < 0) {
            throw new IllegalArgumentException("DEK emballée: paramètres");
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] magic = MAGIC_WRAPPED_KEY.getBytes(StandardCharsets.US_ASCII);
        out.write(magic, 0, magic.length);
        out.write(FORMAT_VERSION);
        out.write(type);
        byte[] tmp = new byte[4];
        writeU32(tmp, 0, iterations);
        out.write(tmp, 0, 4);
        out.write(salt.length);
        out.write(salt, 0, salt.length);
        out.write(iv.length);
        out.write(iv, 0, iv.length);
        byte[] len = new byte[2];
        writeU16(len, 0, cipherBytes.length);
        out.write(len, 0, 2);
        out.write(cipherBytes, 0, cipherBytes.length);
        return out.toByteArray();
    }

    public static WrappedKey parseWrappedKey(byte[] blob) throws IOException {
        if (blob == null || blob.length < 4 + 1 + 1 + 4 + 1 + 1 + IV_LEN + 2
                || !MAGIC_WRAPPED_KEY.equals(readAscii(blob, 0, 4))
                || (blob[4] & 0xFF) != FORMAT_VERSION) {
            throw new IOException("DEK emballée invalide");
        }
        int type = blob[5] & 0xFF;
        if (type != WRAP_TYPE_KEYSTORE && type != WRAP_TYPE_PASSWORD) {
            throw new IOException("Type d'emballage DEK inconnu");
        }
        long iterations = readU32(blob, 6);
        if (iterations > MAX_IMPORT_ITERATIONS) {
            throw new IOException("Itérations DEK hors bornes");
        }
        int pos = 10;
        int saltLen = blob[pos++] & 0xFF;
        if (saltLen > 64 || pos + saltLen + 1 > blob.length) {
            throw new IOException("Sel DEK invalide");
        }
        byte[] salt = Arrays.copyOfRange(blob, pos, pos + saltLen);
        pos += saltLen;
        int ivLen = blob[pos++] & 0xFF;
        if (ivLen != IV_LEN || pos + ivLen + 2 > blob.length) {
            throw new IOException("IV DEK invalide");
        }
        byte[] iv = Arrays.copyOfRange(blob, pos, pos + ivLen);
        pos += ivLen;
        int cipherLen = readU16(blob, pos);
        pos += 2;
        if (cipherLen != DEK_LEN + GCM_TAG_LEN
                || pos + cipherLen != blob.length) {
            throw new IOException("Longueur DEK emballée invalide");
        }
        byte[] cipherBytes = Arrays.copyOfRange(blob, pos, pos + cipherLen);
        return new WrappedKey(type, (int) iterations, salt, iv, cipherBytes);
    }

    /**
     * Emballe la DEK avec une clé AES fournie et un IV imposé. Réservé
     * au mot de passe d'export et aux tests : côté Keystore, l'IV doit
     * être généré par Android Keystore (voir PLAN.md), puis rangé avec
     * encodeWrappedKey.
     */
    public static byte[] wrapDek(SecretKey wrappingKey, int type,
                                 int iterations, byte[] salt, byte[] iv,
                                 byte[] dek) throws IOException {
        if (wrappingKey == null || dek == null || dek.length != DEK_LEN
                || iv == null || iv.length != IV_LEN) {
            throw new IllegalArgumentException("emballage DEK: paramètres");
        }
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, wrappingKey,
                    new GCMParameterSpec(GCM_TAG_BITS, iv));
            cipher.updateAAD(wrapAad(type));
            byte[] cipherBytes = cipher.doFinal(dek);
            return encodeWrappedKey(type, iterations, salt, iv, cipherBytes);
        } catch (Exception e) {
            throw new IOException("Emballage DEK impossible", e);
        }
    }

    /** Déballe avec une clé AES fournie (mot de passe, ou test JVM). */
    public static byte[] unwrapDek(SecretKey wrappingKey, WrappedKey wrapped)
            throws IOException {
        if (wrappingKey == null || wrapped == null) {
            throw new IllegalArgumentException("déballage DEK: paramètres");
        }
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, wrappingKey,
                    new GCMParameterSpec(GCM_TAG_BITS, wrapped.iv));
            cipher.updateAAD(wrapAad(wrapped.type));
            byte[] dek = cipher.doFinal(wrapped.cipherBytes);
            if (dek.length != DEK_LEN) {
                wipe(dek);
                throw new IOException("DEK déballée de mauvaise taille");
            }
            return dek;
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("DEK illisible (mauvaise clé ou altérée)", e);
        }
    }

    // ---- Mot de passe d'export ----------------------------------------------

    /**
     * Dérivation export. Le mot de passe est d'abord haché en
     * SHA-256(UTF-8) puis encodé en hex ASCII : PBEKeySpec ne convertit
     * pas les char non-ASCII de la même façon selon le fournisseur
     * (SunJCE tronque à 8 bits, Conscrypt utilise UTF-8), un mot de
     * passe accentué créé sur le téléphone doit rester ouvrable
     * ailleurs. L'entrée PBKDF2 est donc toujours de l'ASCII.
     * L'appelant efface son char[] après usage.
     */
    public static SecretKey deriveExportKey(char[] password, byte[] salt,
                                            int iterations) throws IOException {
        validateExportPassword(password);
        if (salt == null || salt.length < SALT_LEN || salt.length > 64) {
            throw new IllegalArgumentException("sel export invalide");
        }
        if (iterations < MIN_IMPORT_ITERATIONS
                || iterations > MAX_IMPORT_ITERATIONS) {
            throw new IllegalArgumentException("itérations export hors bornes");
        }
        byte[] passwordBytes = new String(password)
                .getBytes(StandardCharsets.UTF_8);
        char[] pbkdfInput = toHex(sha256().digest(passwordBytes))
                .toCharArray();
        wipe(passwordBytes);
        try {
            PBEKeySpec spec = new PBEKeySpec(pbkdfInput, salt, iterations, 256);
            try {
                byte[] keyBytes = SecretKeyFactory
                        .getInstance("PBKDF2WithHmacSHA256")
                        .generateSecret(spec).getEncoded();
                SecretKey key = new SecretKeySpec(keyBytes, "AES");
                wipe(keyBytes);
                return key;
            } finally {
                spec.clearPassword();
            }
        } catch (Exception e) {
            throw new IOException("Dérivation du mot de passe impossible", e);
        } finally {
            Arrays.fill(pbkdfInput, '\0');
        }
    }

    /** Lève IllegalArgumentException avec un message affichable en FR. */
    public static void validateExportPassword(char[] password) {
        if (password == null || password.length < MIN_EXPORT_PASSWORD_LEN) {
            throw new IllegalArgumentException(
                    "Mot de passe d'export : " + MIN_EXPORT_PASSWORD_LEN
                            + " caractères minimum");
        }
        if (password.length > MAX_EXPORT_PASSWORD_LEN) {
            throw new IllegalArgumentException(
                    "Mot de passe d'export trop long");
        }
        boolean allSame = true;
        for (int i = 1; i < password.length; i++) {
            if (password[i] != password[0]) {
                allSame = false;
                break;
            }
        }
        if (allSame) {
            throw new IllegalArgumentException(
                    "Mot de passe d'export trop simple");
        }
    }

    public static final class ExportPreamble {
        public final int iterations;
        public final byte[] salt;

        ExportPreamble(int iterations, byte[] salt) {
            this.iterations = iterations;
            this.salt = salt.clone();
        }
    }

    public static byte[] encodeExportPreamble(int iterations, byte[] salt) {
        if (salt == null || salt.length != SALT_LEN
                || iterations < MIN_IMPORT_ITERATIONS
                || iterations > MAX_IMPORT_ITERATIONS) {
            throw new IllegalArgumentException("préambule export invalide");
        }
        byte[] out = new byte[EXPORT_PREAMBLE_LEN];
        writeAscii(out, 0, MAGIC_EXPORT_PREAMBLE);
        out[4] = (byte) FORMAT_VERSION;
        writeU16(out, 6, EXPORT_PREAMBLE_LEN);
        writeU32(out, 8, iterations);
        System.arraycopy(salt, 0, out, 12, SALT_LEN);
        return out;
    }

    public static ExportPreamble parseExportPreamble(byte[] bytes)
            throws IOException {
        if (bytes == null || bytes.length < EXPORT_PREAMBLE_LEN
                || !MAGIC_EXPORT_PREAMBLE.equals(readAscii(bytes, 0, 4))
                || (bytes[4] & 0xFF) != FORMAT_VERSION
                || readU16(bytes, 6) != EXPORT_PREAMBLE_LEN) {
            throw new IOException("Fichier d'export coffre invalide");
        }
        long iterations = readU32(bytes, 8);
        if (iterations < MIN_IMPORT_ITERATIONS
                || iterations > MAX_IMPORT_ITERATIONS) {
            // Borne basse anti-rétrogradation, borne haute anti-DoS :
            // un fichier piégé ne doit pas bloquer le téléphone.
            throw new IOException("Paramètres d'export coffre refusés");
        }
        byte[] salt = Arrays.copyOfRange(bytes, 12, 12 + SALT_LEN);
        return new ExportPreamble((int) iterations, salt);
    }

    // ---- Schéma 3x3 -----------------------------------------------------------

    /**
     * Normalise une suite de cellules touchées : insère le point
     * intermédiaire sauté (comme le schéma Android), ignore les
     * répétitions immédiates d'une cellule déjà prise. Retourne la
     * suite canonique, ou null si une cellule est hors 0..8.
     * La longueur minimale se vérifie avec isValidPattern.
     */
    public static List<Integer> normalizePattern(List<Integer> raw) {
        if (raw == null) return null;
        List<Integer> out = new ArrayList<>();
        boolean[] used = new boolean[9];
        for (Integer cellBoxed : raw) {
            if (cellBoxed == null) return null;
            int cell = cellBoxed;
            if (cell < 0 || cell > 8) return null;
            if (used[cell]) continue;
            if (!out.isEmpty()) {
                int mid = midpoint(out.get(out.size() - 1), cell);
                if (mid >= 0 && !used[mid]) {
                    out.add(mid);
                    used[mid] = true;
                }
            }
            out.add(cell);
            used[cell] = true;
        }
        return out;
    }

    /** Point exactement entre a et b sur la grille 3x3, sinon -1. */
    static int midpoint(int a, int b) {
        int ax = a % 3, ay = a / 3, bx = b % 3, by = b / 3;
        if (((ax + bx) % 2 != 0) || ((ay + by) % 2 != 0)) return -1;
        int mid = ((ay + by) / 2) * 3 + (ax + bx) / 2;
        return mid == a || mid == b ? -1 : mid;
    }

    public static boolean isValidPattern(List<Integer> normalized) {
        if (normalized == null
                || normalized.size() < 4 || normalized.size() > 9) {
            return false;
        }
        boolean[] used = new boolean[9];
        for (Integer cellBoxed : normalized) {
            if (cellBoxed == null) return false;
            int cell = cellBoxed;
            if (cell < 0 || cell > 8 || used[cell]) return false;
            used[cell] = true;
        }
        // Une suite valide est déjà normalisée : aucun saut par-dessus
        // un point libre ne doit subsister.
        List<Integer> renormalized = normalizePattern(normalized);
        return normalized.equals(renormalized);
    }

    /** Encodage canonique haché, ex. "pattern-v1:01258". */
    public static String encodePattern(List<Integer> normalized) {
        if (!isValidPattern(normalized)) {
            throw new IllegalArgumentException("Schéma invalide");
        }
        StringBuilder sb = new StringBuilder("pattern-v1:");
        for (Integer cell : normalized) sb.append((char) ('0' + cell));
        return sb.toString();
    }

    /**
     * Hash de schéma au format exact du PIN de Store :
     * sel hex séparé côté Store, valeur "pbkdf2$60000$<hex 64>".
     * Retourne null en cas d'échec, comme Store.pbkdf2Hex retourne "" :
     * l'appelant ne doit alors rien stocker.
     */
    public static String hashPattern(List<Integer> normalized, byte[] salt) {
        return hashSecret(encodePattern(normalized), salt, PATTERN_ITERATIONS);
    }

    public static boolean verifyPattern(List<Integer> normalized,
                                        String saltHex, String encoded) {
        if (!isValidPattern(normalized)) return false;
        return verifySecret(encodePattern(normalized), saltHex, encoded);
    }

    // ---- Secret salé (conventions Store) -------------------------------------

    public static String hashSecret(String secret, byte[] salt, int iterations) {
        if (secret == null || salt == null || salt.length == 0
                || iterations < 10_000 || iterations > 1_000_000) {
            return null;
        }
        String hex = pbkdf2Hex(secret, salt, iterations);
        if (hex.length() != 64) return null;
        return "pbkdf2$" + iterations + "$" + hex;
    }

    /** Même validation stricte que Store.checkPin. */
    public static boolean verifySecret(String secret, String saltHex,
                                       String encoded) {
        if (secret == null || encoded == null
                || !encoded.startsWith("pbkdf2$")) {
            return false;
        }
        String[] parts = encoded.split("\\$");
        if (parts.length != 3) return false;
        int iterations;
        try {
            iterations = Integer.parseInt(parts[1]);
        } catch (NumberFormatException e) {
            return false;
        }
        if (iterations < 10_000 || iterations > 1_000_000
                || parts[2].length() != 64) {
            return false;
        }
        byte[] salt = fromHex(saltHex);
        if (salt.length == 0) return false;
        String actual = pbkdf2Hex(secret, salt, iterations);
        return constantTimeEquals(parts[2], actual);
    }

    private static String pbkdf2Hex(String secret, byte[] salt, int iterations) {
        char[] chars = secret.toCharArray();
        PBEKeySpec spec = new PBEKeySpec(chars, salt, iterations, 256);
        try {
            byte[] hash = SecretKeyFactory
                    .getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec).getEncoded();
            String hex = toHex(hash);
            wipe(hash);
            return hex;
        } catch (Exception e) {
            return "";
        } finally {
            spec.clearPassword();
            Arrays.fill(chars, '\0');
        }
    }

    public static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) return false;
        return MessageDigest.isEqual(
                a.getBytes(StandardCharsets.UTF_8),
                b.getBytes(StandardCharsets.UTF_8));
    }

    // ---- Ligne d'index v2 / manifest d'export --------------------------------

    public static final class IndexEntry {
        public String fileName;
        public String name;
        public String bucketName;
        public String relativePath;   // "" si inconnu, jamais null après parse
        public String mimeType;
        public long dateMillis;
        public int width;
        public int height;
        public long durationMs;
        public boolean isVideo;
        public long plainSizeBytes;   // colonne 11 historique, comptée à l'écriture
        public String plainSha256Hex; // colonne 12, "" si hérité inconnu
        public int encVersion;        // colonne 13, 0 clair / 1 SGV1
    }

    /**
     * Parse une ligne d'index (11 à 13 colonnes). Null si la ligne est
     * inexploitable : l'appelant la conserve telle quelle à la
     * réécriture plutôt que de la perdre silencieusement.
     */
    public static IndexEntry parseIndexLine(String line) {
        if (line == null) return null;
        String[] parts = line.split("\t", -1);
        if (parts.length < 11) return null;
        if (!isSafeVaultFileName(parts[0])) return null;
        IndexEntry entry = new IndexEntry();
        entry.fileName = parts[0];
        entry.name = parts[1];
        entry.bucketName = parts[2];
        entry.relativePath = parts[3];
        entry.mimeType = parts[4];
        entry.dateMillis = parseLong(parts[5]);
        entry.width = parseInt(parts[6]);
        entry.height = parseInt(parts[7]);
        entry.durationMs = parseLong(parts[8]);
        entry.isVideo = "1".equals(parts[9]);
        entry.plainSizeBytes = parseLong(parts[10]);
        entry.plainSha256Hex = parts.length >= 12 ? parts[11] : "";
        entry.encVersion = parts.length >= 13 ? parseInt(parts[12])
                : ENC_PLAIN_LEGACY;
        if (entry.encVersion != ENC_PLAIN_LEGACY
                && entry.encVersion != ENC_SGV1) {
            return null;
        }
        if (!entry.plainSha256Hex.isEmpty()
                && !isSha256Hex(entry.plainSha256Hex)) {
            return null;
        }
        if (entry.plainSizeBytes < 0) return null;
        return entry;
    }

    public static String formatIndexLine(IndexEntry entry) {
        if (entry == null || !isSafeVaultFileName(entry.fileName)) {
            throw new IllegalArgumentException("entrée d'index invalide");
        }
        return String.join("\t",
                entry.fileName,
                cleanField(entry.name),
                cleanField(entry.bucketName),
                cleanField(entry.relativePath),
                cleanField(entry.mimeType),
                String.valueOf(entry.dateMillis),
                String.valueOf(entry.width),
                String.valueOf(entry.height),
                String.valueOf(entry.durationMs),
                entry.isVideo ? "1" : "0",
                String.valueOf(entry.plainSizeBytes),
                entry.plainSha256Hex == null ? "" : entry.plainSha256Hex,
                String.valueOf(entry.encVersion));
    }

    private static String cleanField(String value) {
        return value == null ? ""
                : value.replace('\t', ' ').replace('\n', ' ')
                        .replace('\r', ' ');
    }

    /**
     * Nom de fichier simple du coffre : uuid + extension courte, ou
     * uuid.sgv. Même esprit anti-traversée que VaultStore.safeFile,
     * en plus strict (aucun séparateur, aucun "..", pas de nom caché).
     */
    public static boolean isSafeVaultFileName(String name) {
        if (name == null || name.isEmpty() || name.length() > 80) return false;
        if (name.startsWith(".") || name.contains("..")) return false;
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || c == '-' || c == '_'
                    || c == '.';
            if (!ok) return false;
        }
        return true;
    }

    /**
     * Entrée zip d'export acceptée : "manifest.tsv" ou
     * "files/<nom simple>". Tout le reste (../, absolu, dossier,
     * fichier surprise) est refusé à l'import.
     */
    public static boolean isSafeExportEntryName(String name) {
        if (name == null) return false;
        if ("manifest.tsv".equals(name)) return true;
        if (!name.startsWith("files/")) return false;
        return isSafeVaultFileName(name.substring("files/".length()));
    }

    public static boolean isSha256Hex(String value) {
        if (value == null || value.length() != 64) return false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            boolean ok = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f');
            if (!ok) return false;
        }
        return true;
    }

    // ---- Décisions de sécurité (testables, sans Android) ----------------------

    public enum KeyAction {
        /** Aucune DEK, aucune donnée chiffrée : créer DEK + emballage. */
        CREATE_NEW_DEK,
        /** DEK emballée présente et déballée : l'utiliser. */
        USE_EXISTING_DEK,
        /**
         * Données chiffrées présentes mais DEK absente/illisible :
         * ne JAMAIS créer une nouvelle DEK (elle orphelinerait les
         * données), ne rien supprimer, proposer l'import de secours.
         */
        BLOCKED_NEVER_RECREATE
    }

    public static KeyAction decideKeyAction(boolean hasWrappedDek,
                                            boolean hasEncryptedData,
                                            boolean unwrapSucceeded) {
        if (hasWrappedDek && unwrapSucceeded) return KeyAction.USE_EXISTING_DEK;
        if (!hasWrappedDek && !hasEncryptedData) return KeyAction.CREATE_NEW_DEK;
        return KeyAction.BLOCKED_NEVER_RECREATE;
    }

    public enum MigrationAction {
        /** Déjà chiffré et indexé v2 : rien à faire (nettoyer le clair). */
        DONE_CLEAN_PLAINTEXT,
        /** Clair indexé, pas de chiffré : chiffrer vers temporaire. */
        ENCRYPT_PLAINTEXT,
        /** Chiffré présent non indexé : le vérifier, puis l'adopter. */
        VERIFY_AND_ADOPT_ENCRYPTED,
        /** Ni clair ni chiffré indexés : ne rien inventer, signaler. */
        MISSING_REPORT_ONLY
    }

    /**
     * Reprise de migration après crash, par élément. L'ordre d'écriture
     * côté VaultStore (temporaire chiffré vérifié -> renommage .sgv ->
     * index v2 fsync -> retrait index hérité -> suppression du clair)
     * fait que chaque état intermédiaire retombe sur une de ces actions
     * sans perte : le clair n'est supprimé qu'en DONE_CLEAN_PLAINTEXT.
     */
    public static MigrationAction decideMigrationAction(
            boolean plainFileExists, boolean encryptedFileExists,
            boolean inLegacyIndex, boolean inV2Index) {
        if (inV2Index && encryptedFileExists) {
            return MigrationAction.DONE_CLEAN_PLAINTEXT;
        }
        if (encryptedFileExists && (inLegacyIndex || plainFileExists)) {
            return MigrationAction.VERIFY_AND_ADOPT_ENCRYPTED;
        }
        if (plainFileExists && inLegacyIndex) {
            return MigrationAction.ENCRYPT_PLAINTEXT;
        }
        return MigrationAction.MISSING_REPORT_ONLY;
    }

    // ---- Utilitaires -----------------------------------------------------------

    public static byte[] randomBytes(int length) {
        byte[] bytes = new byte[length];
        new SecureRandom().nextBytes(bytes);
        return bytes;
    }

    public static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 indisponible", e);
        }
    }

    public static String sha256Hex(byte[] bytes) {
        return toHex(sha256().digest(bytes));
    }

    public static void wipe(byte[] bytes) {
        if (bytes != null) Arrays.fill(bytes, (byte) 0);
    }

    public static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format(Locale.FRENCH, "%02x", b));
        }
        return sb.toString();
    }

    /** Hex strict : longueur impaire ou caractère invalide -> tableau vide. */
    public static byte[] fromHex(String hex) {
        if (hex == null || hex.length() % 2 != 0) return new byte[0];
        byte[] out = new byte[hex.length() / 2];
        for (int i = 0; i < out.length; i++) {
            int hi = Character.digit(hex.charAt(i * 2), 16);
            int lo = Character.digit(hex.charAt(i * 2 + 1), 16);
            if (hi < 0 || lo < 0) return new byte[0];
            out[i] = (byte) ((hi << 4) | lo);
        }
        return out;
    }

    private static byte[] readFully(InputStream in, int length)
            throws IOException {
        byte[] out = new byte[length];
        int pos = 0;
        while (pos < length) {
            int read = in.read(out, pos, length - pos);
            if (read == -1) throw new IOException("Flux coffre tronqué");
            pos += read;
        }
        return out;
    }

    private static byte[] readUpTo(InputStream in, int length)
            throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(length);
        while (out.size() < length) {
            int b = in.read();
            if (b == -1) break;
            out.write(b);
        }
        return out.toByteArray();
    }

    private static String readAscii(byte[] bytes, int offset, int length) {
        return new String(bytes, offset, length, StandardCharsets.US_ASCII);
    }

    private static void writeAscii(byte[] out, int offset, String value) {
        byte[] bytes = value.getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(bytes, 0, out, offset, bytes.length);
    }

    private static void writeU16(byte[] out, int offset, int value) {
        out[offset] = (byte) (value >>> 8);
        out[offset + 1] = (byte) value;
    }

    private static int readU16(byte[] bytes, int offset) {
        return ((bytes[offset] & 0xFF) << 8) | (bytes[offset + 1] & 0xFF);
    }

    private static void writeU32(byte[] out, int offset, long value) {
        out[offset] = (byte) (value >>> 24);
        out[offset + 1] = (byte) (value >>> 16);
        out[offset + 2] = (byte) (value >>> 8);
        out[offset + 3] = (byte) value;
    }

    private static long readU32(byte[] bytes, int offset) {
        return ((long) (bytes[offset] & 0xFF) << 24)
                | ((long) (bytes[offset + 1] & 0xFF) << 16)
                | ((long) (bytes[offset + 2] & 0xFF) << 8)
                | (bytes[offset + 3] & 0xFFL);
    }

    private static void writeI64(byte[] out, int offset, long value) {
        for (int i = 7; i >= 0; i--) {
            out[offset + i] = (byte) value;
            value >>>= 8;
        }
    }

    private static long readI64(byte[] bytes, int offset) {
        long value = 0;
        for (int i = 0; i < 8; i++) {
            value = (value << 8) | (bytes[offset + i] & 0xFFL);
        }
        return value;
    }

    private static long parseLong(String value) {
        try {
            return Long.parseLong(value);
        } catch (Exception e) {
            return 0;
        }
    }

    private static int parseInt(String value) {
        try {
            return Integer.parseInt(value);
        } catch (Exception e) {
            return 0;
        }
    }
}
