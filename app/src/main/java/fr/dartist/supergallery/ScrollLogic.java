package fr.dartist.supergallery;

import java.util.List;

/**
 * Logique pure de restauration de position (0.4.5) : après une action,
 * l'écran doit rester où l'utilisateur était. Si l'élément d'ancrage
 * existe encore, on revient dessus ; s'il a disparu (suppression,
 * retrait de favori…), le voisin qui prend sa place reste à l'écran,
 * jamais de retour en haut sauf liste vide.
 */
public final class ScrollLogic {
    private ScrollLogic() {
    }

    /**
     * Index à restaurer dans la nouvelle liste.
     *
     * @param savedIndex premier élément visible avant l'action
     * @param anchorKey  identité de cet élément (uri, album…), ou null
     * @param newKeys    identités de la nouvelle liste, dans l'ordre
     * @return index dans newKeys, ou -1 si la liste est vide
     */
    public static int restoreIndex(int savedIndex, String anchorKey,
                            List<String> newKeys) {
        if (newKeys == null || newKeys.isEmpty()) return -1;
        if (anchorKey != null) {
            int found = newKeys.indexOf(anchorKey);
            if (found >= 0) return found;
        }
        // Ancre disparue : le voisin prend sa place au même endroit.
        if (savedIndex < 0) return 0;
        return Math.min(savedIndex, newKeys.size() - 1);
    }

    /** Décalage haut restauré, borné pour ne pas créer de vide. */
    public static int restoreTop(int savedTop, int rowHeight) {
        if (savedTop >= 0) return 0;
        if (rowHeight > 0) return Math.max(savedTop, -(rowHeight - 1));
        return savedTop;
    }

    /** scrollY restauré, borné au contenu réellement défilable. */
    public static int clampScroll(int saved, int contentSize, int viewportSize) {
        int max = Math.max(0, contentSize - Math.max(0, viewportSize));
        if (saved < 0) return 0;
        return Math.min(saved, max);
    }

    /**
     * Rangée contenant l'élément d'ancrage après un changement de
     * colonnes : l'élément reste visible même si les rangées bougent.
     *
     * @param anchorItemIndex index de l'élément dans la liste plate,
     *                        ou -1 s'il a disparu
     * @param savedRow        rangée visible avant l'action
     * @param columns         nouveau nombre de colonnes
     * @param rowCount        nombre de rangées après l'action
     */
    /**
     * Saut des flèches de défilement rapide (0.7.1) : un appui déplace
     * d'environ 85 % de la hauteur visible, jamais moins d'une rangée
     * ni plus que le contenu restant. Signe : positif vers le bas.
     */
    public static int fastScrollOffset(boolean down, int viewportHeight,
                                       int minStep) {
        int step = Math.max(Math.max(1, minStep),
                (int) Math.round(Math.max(0, viewportHeight) * 0.85));
        return down ? step : -step;
    }

    /** Cible d'un appui long : tout en haut ou tout en bas, bornée. */
    public static int fastScrollTarget(boolean down, int count) {
        if (count <= 0) return -1;
        return down ? count - 1 : 0;
    }

    public static int restoreRowForItem(int anchorItemIndex, int savedRow,
                                 int columns, int rowCount) {
        if (rowCount <= 0) return -1;
        if (anchorItemIndex >= 0 && columns > 0) {
            return Math.min(anchorItemIndex / columns, rowCount - 1);
        }
        if (savedRow < 0) return 0;
        return Math.min(savedRow, rowCount - 1);
    }
}
