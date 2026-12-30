package fr.dartist.supergallery;

import java.util.Locale;

/**
 * Retours d'action sans encart flottant (0.3.2) : logique pure testable.
 * Un succès se voit dans l'écran (cœur rempli, badge, état du bouton),
 * une progression aussi ; seuls les erreurs et les résultats que
 * l'écran ne montre pas méritent un encadré.
 */
public final class FeedbackLogic {

    private FeedbackLogic() {
    }

    public static boolean isImportant(String message) {
        if (message == null) return false;
        String m = message.toLowerCase(Locale.FRENCH);
        String[] important = {
                "échec", "impossible", "indisponible", "incorrect", "refus",
                "aucun", "aucune", "vide", "n'est pas", "non copié",
                "sélectionnez", "touchez la photo", "tout est trié",
                "déjà tout trié", "restauration non disponible",
                "ne correspondent pas", "4 à 8 chiffres", "rien à",
                "déjà dans", "concerne les photos", "n'ont pas pu",
                "0 élément", "annulé", "annulée", "ne peut pas",
                "mémoire insuffisante", "corrompu", "trop d'essais", "désactivé",
                "restaurez d'abord", "concerne les vidéos"
        };
        for (String keyword : important) {
            if (m.contains(keyword)) return true;
        }
        // Progression (« Copie en cours… ») : silencieuse, sauf erreur
        // déjà captée par les mots-clés ci-dessus.
        return false;
    }
}
