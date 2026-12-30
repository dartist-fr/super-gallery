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

    private MediaHolder() {
    }
}
