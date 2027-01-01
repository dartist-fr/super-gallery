package fr.dartist.supergallery;

import android.content.Context;
import android.net.Uri;

import java.io.InputStream;

/** Ouverture de flux média, coffre chiffré compris. */
public final class MediaStreams {
    private MediaStreams() {
    }

    public static boolean isVaultUri(String uri) {
        return uri != null && uri.startsWith(
                "content://" + VaultStore.AUTHORITY + "/");
    }

    public static InputStream open(Context context, String uriString)
            throws Exception {
        if (isVaultUri(uriString)) {
            String name = Uri.parse(uriString).getLastPathSegment();
            VaultStore vault = new VaultStore(context);
            MediaItem probe = new MediaItem(uriString, name, "coffre", "",
                    null, "", 0, 0, 0, 0, 0, false, false);
            return vault.openPlainStream(probe);
        }
        return context.getContentResolver().openInputStream(Uri.parse(uriString));
    }
}
