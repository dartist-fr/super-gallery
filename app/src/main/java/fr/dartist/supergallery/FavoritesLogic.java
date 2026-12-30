package fr.dartist.supergallery;

import java.util.HashSet;
import java.util.Set;

/**
 * Logique pure des favoris (testable sur JVM).
 *
 * Le bug corrigé en 0.4.4 : chaque activité créait son propre Store avec
 * son propre cache mémoire. Retirer un favori dans la visionneuse mettait
 * à jour les préférences et le cache de la visionneuse, mais l'écran
 * principal gardait son ancien cache : la liste Favoris affichait encore
 * le média retiré, et une bascule ultérieure depuis l'écran principal
 * pouvait même le ressusciter dans les préférences. Les caches sont
 * désormais statiques (partagés par toutes les instances du processus)
 * et toutes les mutations passent par ces fonctions.
 */
public final class FavoritesLogic {

    private FavoritesLogic() {
    }

    /** Bascule uri dans une copie de current, retourne le nouvel état. */
    public static boolean toggle(Set<String> current, String uri) {
        if (current.contains(uri)) {
            current.remove(uri);
            return false;
        }
        current.add(uri);
        return true;
    }

    /** Ajoute ou retire tout un lot, dans current (modifié sur place). */
    public static void apply(Set<String> current, Set<String> uris,
                             boolean favorite) {
        if (favorite) current.addAll(uris);
        else current.removeAll(uris);
    }

    /** Copie défensive, jamais null. */
    public static Set<String> copy(Set<String> set) {
        return set == null ? new HashSet<String>() : new HashSet<>(set);
    }
}
