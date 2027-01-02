package fr.dartist.supergallery;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Règles pures de la sélection multiple (0.4.3), testables sur JVM :
 * sélection d'un jour entier, compteur et plage au glisser.
 * Les URI sont les clés de sélection, comme dans l'écran principal.
 */
public final class SelectionLogic {

    private SelectionLogic() {
    }

    /** Libellé du panneau bas, comme la capture de référence. */
    public static String label(int count) {
        return "Sélectionnés " + Math.max(0, count);
    }

    /** Nombre d'éléments du groupe présents dans la sélection. */
    public static int selectedCount(Set<String> selection,
                                    List<MediaItem> group) {
        if (selection == null || group == null || group.isEmpty()) return 0;
        Set<String> seen = new HashSet<>();
        int count = 0;
        for (MediaItem item : group) {
            if (item != null && item.uri != null && seen.add(item.uri)
                    && selection.contains(item.uri)) {
                count++;
            }
        }
        return count;
    }

    /** Vrai seulement si tout le groupe chargé est sélectionné. */
    public static boolean isGroupFullySelected(Set<String> selection,
                                               List<MediaItem> group) {
        if (group == null || group.isEmpty()) return false;
        Set<String> unique = new HashSet<>();
        for (MediaItem item : group) {
            if (item != null && item.uri != null) unique.add(item.uri);
        }
        return !unique.isEmpty()
                && selectedCount(selection, group) == unique.size();
    }

    /** Vrai si une partie seulement du groupe est sélectionnée. */
    public static boolean isGroupPartiallySelected(
            Set<String> selection, List<MediaItem> group) {
        int selected = selectedCount(selection, group);
        return selected > 0
                && !isGroupFullySelected(selection, group);
    }

    /**
     * Bascule un groupe : partiellement sélectionné ou vide = tout
     * sélectionner ; entièrement sélectionné = tout désélectionner.
     * Ne touche que les médias du groupe fourni (donc chargés/affichés).
     *
     * @return vrai si le groupe finit sélectionné
     */
    public static boolean toggleGroup(Set<String> selection,
                                      List<MediaItem> group) {
        if (selection == null || group == null || group.isEmpty()) {
            return false;
        }
        boolean select = !isGroupFullySelected(selection, group);
        for (MediaItem item : group) {
            if (item == null || item.uri == null) continue;
            if (select) selection.add(item.uri);
            else selection.remove(item.uri);
        }
        return select;
    }

    /**
     * Applique une plage inclusive (glisser après appui long), dans les
     * deux sens, indices bornés à la liste. Retourne le nombre d'URI
     * uniques touchées.
     */
    public static int applyRange(Set<String> selection,
                                 List<MediaItem> context,
                                 int anchorIndex, int currentIndex,
                                 boolean select) {
        if (selection == null || context == null || context.isEmpty()) {
            return 0;
        }
        int from = clamp(Math.min(anchorIndex, currentIndex),
                context.size());
        int to = clamp(Math.max(anchorIndex, currentIndex),
                context.size());
        Set<String> seen = new HashSet<>();
        for (int i = from; i <= to; i++) {
            MediaItem item = context.get(i);
            if (item == null || item.uri == null || !seen.add(item.uri)) {
                continue;
            }
            if (select) selection.add(item.uri);
            else selection.remove(item.uri);
        }
        return seen.size();
    }

    /**
     * Défilement automatique pendant le glisser de sélection
     * (0.7.9) : doigt dans la zone de bord haute = vitesse
     * négative (remonter), zone basse = positive (descendre),
     * proportionnelle à la proximité du bord, bornée à
     * maxVelocity au bord et au-delà, nulle au centre. fingerY est
     * relatif au haut de la grille visible.
     */
    public static int autoScrollVelocity(float fingerY,
                                         int viewportHeight,
                                         int edgeZonePx,
                                         int maxVelocityPx) {
        if (viewportHeight <= 0 || edgeZonePx <= 0
                || maxVelocityPx <= 0) {
            return 0;
        }
        int edge = Math.min(edgeZonePx, viewportHeight / 2);
        if (edge <= 0) return 0;
        float proximity;
        int sign;
        if (fingerY < edge) {
            proximity = (edge - fingerY) / edge;
            sign = -1;
        } else if (fingerY > viewportHeight - edge) {
            proximity = (fingerY - (viewportHeight - edge)) / edge;
            sign = 1;
        } else {
            return 0;
        }
        proximity = Math.max(0f, Math.min(1f, proximity));
        // Démarrage doux dès l'entrée dans la zone, plein régime
        // au bord : 20 % à 100 % de la vitesse maximale.
        float factor = 0.2f + 0.8f * proximity;
        return sign * Math.max(1, Math.round(maxVelocityPx * factor));
    }

    private static int clamp(int index, int size) {
        if (index < 0) return 0;
        if (index >= size) return size - 1;
        return index;
    }
}
