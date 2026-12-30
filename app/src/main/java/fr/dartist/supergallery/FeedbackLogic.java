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
        if (m.endsWith("…") || m.endsWith("...")) return false;
        String[] important = {
                "échec", "impossible", "indisponible", "incorrect", "refus",
                "aucun", "aucune", "vide", "n'est pas", "non copié",
                "sélectionnez", "touchez la photo", "tout est trié",
                "déjà tout trié", "restauration non disponible"
        };
        for (String keyword : important) {
            if (m.contains(keyword)) return true;
        }
        return false;
    }
}
