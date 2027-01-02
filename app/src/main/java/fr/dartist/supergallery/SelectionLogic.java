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
     * Hauteur réellement visible de la grille pendant la sélection
     * (0.7.10) : le panneau de sélection flotte par-dessus le bas de
     * la grille, donc la zone de bord basse doit être mesurée
     * au-dessus de lui, pas au bas physique de la grille. Avant, les
     * 76 dp du bas étaient entièrement cachés sous le panneau :
     * doigt au bas visible de la grille = vitesse nulle, il fallait
     * glisser par-dessus le panneau jusqu'au bord de l'écran.
     *
     * @param listHeight hauteur de la grille
     * @param panelTopRelative haut du panneau relatif au haut de la
     *        grille, ou valeur hors bornes si aucun panneau
     * @param margin marge gardée entre grille visible et panneau
     */
    public static int effectiveViewportHeight(int listHeight,
                                              int panelTopRelative,
                                              int margin) {
        if (listHeight <= 0) return 0;
        if (panelTopRelative <= 0 || panelTopRelative >= listHeight) {
            return listHeight;
        }
        int visible = panelTopRelative - Math.max(0, margin);
        // Panneau très haut (petit écran) : garder au moins la
        // moitié de la grille comme zone utile plutôt que rien.
        return Math.max(listHeight / 2, Math.min(listHeight, visible));
    }

    /**
     * Direction d'auto-défilement : -1 bord haut, +1 bord bas,
     * 0 au centre ou dimensions invalides. fingerY est relatif au
     * haut de la zone visible (voir effectiveViewportHeight).
     */
    public static int edgeDirection(float fingerY, int viewportHeight,
                                    int edgeZonePx) {
        if (viewportHeight <= 0 || edgeZonePx <= 0) return 0;
        int edge = Math.min(edgeZonePx, viewportHeight / 2);
        if (edge <= 0) return 0;
        if (fingerY < edge) return -1;
        if (fingerY > viewportHeight - edge) return 1;
        return 0;
    }

    /**
     * Défilement automatique pendant le glisser de sélection
     * (0.7.9, zone visible corrigée en 0.7.10) : doigt dans la zone
     * de bord haute = vitesse négative (remonter), zone basse =
     * positive (descendre), proportionnelle à la proximité du bord,
     * bornée à maxVelocity au bord et au-delà, nulle au centre.
     * fingerY est relatif au haut de la grille visible. Le signe est
     * celui attendu par AbsListView.scrollListBy : positif = vers
     * les éléments suivants (bas de liste), négatif = vers les
     * précédents (vérifié dans le code source Android :
     * scrollListBy(y) appelle trackMotionScroll(-y, -y)).
     */
    public static int autoScrollVelocity(float fingerY,
                                         int viewportHeight,
                                         int edgeZonePx,
                                         int maxVelocityPx) {
        if (maxVelocityPx <= 0) return 0;
        int sign = edgeDirection(fingerY, viewportHeight, edgeZonePx);
        if (sign == 0) return 0;
        int edge = Math.min(edgeZonePx, viewportHeight / 2);
        float proximity = sign < 0
                ? (edge - fingerY) / edge
                : (fingerY - (viewportHeight - edge)) / edge;
        proximity = Math.max(0f, Math.min(1f, proximity));
        // Démarrage doux dès l'entrée dans la zone, plein régime
        // au bord : 15 % à 100 % de la vitesse maximale.
        float factor = 0.15f + 0.85f * proximity;
        return sign * Math.max(1, Math.round(maxVelocityPx * factor));
    }

    /**
     * Une cellule visible correspond-elle à l'index attendu dans le
     * contexte de sélection ? Comparaison par identité d'élément
     * (uri à l'index), pas par identité de liste : la pagination
     * reconstruit displayedPhotos (nouvel objet) pendant le geste,
     * les cellules déjà visibles portent encore l'ancienne liste et
     * étaient rejetées en silence (0.7.10).
     */
    public static boolean tagMatchesContext(List<MediaItem> context,
                                            int index, String uri) {
        if (context == null || uri == null) return false;
        if (index < 0 || index >= context.size()) return false;
        MediaItem item = context.get(index);
        return item != null && uri.equals(item.uri);
    }

    /**
     * Peut-on adopter la liste reconstruite (pagination) comme
     * nouveau contexte sans perdre l'ancre ? Seulement si elle est
     * au moins aussi longue et que l'ancre (et le dernier index
     * atteint, s'il était dans l'ancienne liste) désigne toujours
     * le même élément : les indices restent alors valides et la
     * plage peut s'étendre aux pages nouvellement chargées.
     */
    public static boolean canAdoptContext(List<MediaItem> oldContext,
                                          List<MediaItem> newContext,
                                          int anchorIndex,
                                          int lastIndex) {
        if (oldContext == null || newContext == null) return false;
        if (newContext.size() < oldContext.size()) return false;
        if (anchorIndex < 0 || anchorIndex >= oldContext.size()) {
            return false;
        }
        MediaItem anchor = oldContext.get(anchorIndex);
        if (anchor == null
                || !tagMatchesContext(newContext, anchorIndex,
                        anchor.uri)) {
            return false;
        }
        if (lastIndex >= 0 && lastIndex < oldContext.size()) {
            MediaItem last = oldContext.get(lastIndex);
            if (last == null
                    || !tagMatchesContext(newContext, lastIndex,
                            last.uri)) {
                return false;
            }
        }
        return true;
    }

    /** Index d'une uri dans le contexte, ou -1 si absente. */
    public static int indexOfUri(List<MediaItem> context, String uri) {
        if (context == null || uri == null) return -1;
        for (int i = 0; i < context.size(); i++) {
            MediaItem item = context.get(i);
            if (item != null && uri.equals(item.uri)) return i;
        }
        return -1;
    }

    /**
     * Index réel de la cellule sous le doigt (0.7.11). En 0.7.10,
     * une cellule dont l'index porté ne désignait plus la même uri
     * dans le contexte (regroupement par jour, liste reconstruite,
     * cellule recyclée) était rejetée en silence : le glisser
     * restait sur la seule photo de l'appui long. Ici, l'uri fait
     * foi : index porté s'il correspond, sinon recherche de l'uri
     * dans le contexte, -1 seulement si la photo n'y est plus.
     */
    public static int resolveTagIndex(List<MediaItem> context,
                                      int tagIndex, String uri) {
        if (tagMatchesContext(context, tagIndex, uri)) return tagIndex;
        return indexOfUri(context, uri);
    }

    /**
     * Cellule la plus proche du doigt quand il est sur un en-tête de
     * jour ou un interstice (0.7.10) : distance verticale d'abord
     * (rangée), horizontale ensuite (colonne). Égalité = garder la
     * première trouvée, pour un choix stable d'un événement à
     * l'autre.
     */
    public static boolean isCloserCell(int dy, int dx,
                                       int bestDy, int bestDx) {
        if (bestDy < 0) return true;
        if (dy != bestDy) return dy < bestDy;
        return dx < bestDx;
    }

    private static int clamp(int index, int size) {
        if (index < 0) return 0;
        if (index >= size) return size - 1;
        return index;
    }
}
