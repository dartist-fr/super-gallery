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
    // ---- Défilement rapide glissable (0.7.2) --------------------------
    // Poignée au bord droit glissée verticalement : la position de la
    // poignée sur le rail (fraction 0..1) correspond proportionnellement
    // à la position dans la liste / le contenu, comme la vidéo de
    // référence. Remplace les flèches appui/appui long de la 0.7.1.

    /** Fraction bornée à [0,1] (NaN traité comme 0). */
    public static double clampFraction(double fraction) {
        if (Double.isNaN(fraction) || fraction < 0) return 0;
        return Math.min(fraction, 1);
    }

    /**
     * Index d'élément pour une fraction du rail : 0 = premier,
     * 1 = dernier, proportionnel entre les deux.
     */
    public static int indexForFraction(double fraction, int count) {
        if (count <= 0) return -1;
        if (count == 1) return 0;
        return (int) Math.round(clampFraction(fraction) * (count - 1));
    }

    /** Fraction du rail pour un index (inverse d'indexForFraction). */
    public static double fractionForIndex(int index, int count) {
        if (count <= 1) return 0;
        int clamped = Math.max(0, Math.min(index, count - 1));
        return (double) clamped / (count - 1);
    }

    /** Fraction du rail pour un scrollY (ScrollView). */
    public static double fractionForScroll(int scrollY, int maxScroll) {
        if (maxScroll <= 0) return 0;
        return clampFraction((double) scrollY / maxScroll);
    }

    /** scrollY cible pour une fraction du rail (ScrollView). */
    public static int scrollForFraction(double fraction, int maxScroll) {
        if (maxScroll <= 0) return 0;
        return (int) Math.round(clampFraction(fraction) * maxScroll);
    }

    /**
     * Mois contenant l'élément {@code index} dans une liste triée par
     * date décroissante : retourne {premierIndexDuMois,
     * indexAprèsLeMois, année, mois 0-11}, ou null si liste vide.
     * Sert à la bulle « décembre 2026, 295 articles ».
     */
    public static int[] monthRange(long[] datesDesc, int index) {
        if (datesDesc == null || datesDesc.length == 0) return null;
        int clamped = Math.max(0, Math.min(index, datesDesc.length - 1));
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.setTimeInMillis(datesDesc[clamped]);
        int year = cal.get(java.util.Calendar.YEAR);
        int month = cal.get(java.util.Calendar.MONTH);
        int start = clamped;
        while (start > 0 && sameMonth(datesDesc[start - 1], year, month)) {
            start--;
        }
        int end = clamped + 1;
        while (end < datesDesc.length
                && sameMonth(datesDesc[end], year, month)) {
            end++;
        }
        return new int[]{start, end, year, month};
    }

    private static boolean sameMonth(long millis, int year, int month) {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.setTimeInMillis(millis);
        return cal.get(java.util.Calendar.YEAR) == year
                && cal.get(java.util.Calendar.MONTH) == month;
    }

    /**
     * Graduations d'années du rail : pour chaque année présente,
     * {année, premierIndexDeLAnnée} dans l'ordre de la liste
     * (décroissante). La fraction se déduit par fractionForIndex.
     */
    public static java.util.List<int[]> yearTicks(long[] datesDesc) {
        java.util.List<int[]> ticks = new java.util.ArrayList<>();
        if (datesDesc == null) return ticks;
        java.util.Calendar cal = java.util.Calendar.getInstance();
        int lastYear = Integer.MIN_VALUE;
        for (int i = 0; i < datesDesc.length; i++) {
            cal.setTimeInMillis(datesDesc[i]);
            int year = cal.get(java.util.Calendar.YEAR);
            if (year != lastYear) {
                ticks.add(new int[]{year, i});
                lastYear = year;
            }
        }
        return ticks;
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
