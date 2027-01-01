package fr.dartist.supergallery;

import java.util.ArrayList;
import java.util.List;

/**
 * Liste de médias en cours de visionnage, partagée entre l'écran principal
 * et la visionneuse (évite de sérialiser des milliers d'éléments en Intent).
 */
public final class MediaHolder {
    public static List<MediaItem> items = new ArrayList<>();
    public static int index = 0;
    public static boolean trashed = false;
    public static List<MediaItem> collageItems = new ArrayList<>();
    /** Cellule d'origine pour la transition miniature (écran), ou null. */
    public static float[] sourceRect = null;
    public static String sourceUri = null;

    private MediaHolder() {
    }
}
