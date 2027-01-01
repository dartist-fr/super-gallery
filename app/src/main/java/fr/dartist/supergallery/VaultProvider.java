package fr.dartist.supergallery;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.ParcelFileDescriptor;
import android.os.ProxyFileDescriptorCallback;
import android.os.storage.StorageManager;
import android.system.ErrnoException;
import android.system.OsConstants;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.RandomAccessFile;

/**
 * Lecture des vidéos du coffre chiffré en accès aléatoire, sans
 * jamais écrire de clair sur le disque : chaque lecture déchiffre
 * le ou les chunks AES-GCM concernés.
 */
public class VaultProvider extends ContentProvider {
    private HandlerThread thread;
    private Handler handler;

    @Override
    public boolean onCreate() {
        thread = new HandlerThread("coffre-video");
        thread.start();
        handler = new Handler(thread.getLooper());
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode)
            throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("lecture seule");
        String name = uri.getLastPathSegment();
        VaultStore vault = new VaultStore(getContext());
        File file = vault.fileByName(name);
        if (file == null || !file.exists()) {
            throw new FileNotFoundException("élément du coffre introuvable");
        }
        if (!name.endsWith(".sgv")) {
            return ParcelFileDescriptor.open(file,
                    ParcelFileDescriptor.MODE_READ_ONLY);
        }
        long plainSize = vault.plainSizeByName(name);
        try {
            StorageManager storage = getContext()
                    .getSystemService(StorageManager.class);
            return storage.openProxyFileDescriptor(
                    ParcelFileDescriptor.MODE_READ_ONLY,
                    new Callback(file, plainSize, vault), handler);
        } catch (IOException e) {
            throw new FileNotFoundException("coffre illisible");
        }
    }

    private static final class Callback extends ProxyFileDescriptorCallback {
        private final RandomAccessFile raf;
        private final VaultCryptoLogic.Header header;
        private final javax.crypto.SecretKey dek;
        private final long plainSize;
        private byte[] cachedChunk;
        private long cachedIndex = -1;

        Callback(File file, long plainSize, VaultStore vault) throws IOException {
            raf = new RandomAccessFile(file, "r");
            byte[] headerBytes = new byte[VaultCryptoLogic.HEADER_LEN];
            raf.readFully(headerBytes);
            header = VaultCryptoLogic.parseHeader(headerBytes);
            try {
                dek = vault.dek();
            } catch (Exception e) {
                throw new IOException(e);
            }
            this.plainSize = plainSize > 0 ? plainSize
                    : Math.max(0, header.plainLength);
        }

        @Override
        public long onGetSize() {
            return plainSize;
        }

        @Override
        public synchronized int onRead(long offset, int size, byte[] data)
                throws ErrnoException {
            try {
                if (offset >= plainSize) return 0;
                int total = (int) Math.min(size, plainSize - offset);
                int written = 0;
                while (written < total) {
                    long pos = offset + written;
                    long chunkIndex = VaultCryptoLogic.chunkIndexForOffset(
                            pos, header.chunkSize);
                    int inChunk = VaultCryptoLogic.offsetInChunk(
                            pos, header.chunkSize);
                    byte[] chunk = chunk(chunkIndex);
                    int n = Math.min(total - written, chunk.length - inChunk);
                    System.arraycopy(chunk, inChunk, data, written, n);
                    written += n;
                }
                return written;
            } catch (IOException e) {
                throw new ErrnoException("onRead", OsConstants.EIO);
            }
        }

        private byte[] chunk(long index) throws IOException {
            if (index == cachedIndex && cachedChunk != null) return cachedChunk;
            long recordOffset = VaultCryptoLogic.recordFileOffset(
                    index, header.chunkSize);
            raf.seek(recordOffset);
            int len = raf.readInt();
            if (len < VaultCryptoLogic.GCM_TAG_LEN
                    || len > header.chunkSize + VaultCryptoLogic.GCM_TAG_LEN) {
                throw new IOException("chunk invalide");
            }
            byte[] cipher = new byte[len];
            raf.readFully(cipher);
            cachedChunk = VaultCryptoLogic.decryptChunk(dek, header, index, cipher);
            cachedIndex = index;
            return cachedChunk;
        }

        @Override
        public void onRelease() {
            try { raf.close(); } catch (IOException ignored) { }
        }
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection,
                                  String[] selectionArgs, String sortOrder) {
        return null;
    }
    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String selection, String[] args) { return 0; }
    @Override public int update(Uri uri, ContentValues values, String selection,
                                String[] args) { return 0; }
}
