package fr.dartist.supergallery;

/**
 * Pilule de salutation d'ouverture (0.7.9) : alternance à chaque
 * ouverture entre salut selon l'heure, souvenirs du jour, lieu
 * récent, nombre de souvenirs et phrase courte. Logique pure,
 * testée sur JVM. Aucune donnée inventée : une variante dont la
 * donnée est absente est simplement indisponible et la rotation
 * la saute ; le message retombe sur le salut simple.
 */
public final class GreetingLogic {
    public static final int TIME = 0;
    public static final int MEMORIES = 1;
    public static final int PLACE = 2;
    public static final int COUNT = 3;
    public static final int SHORT = 4;
    public static final int VARIANT_COUNT = 5;

    private GreetingLogic() {
    }

    /** Salut fin selon l'heure : nuit tardive, matin, après-midi, soir. */
    public static String salute(int hour) {
        int h = ((hour % 24) + 24) % 24;
        if (h < 5 || h >= 23) return "Bonne nuit";
        if (h < 12) return "Bonjour";
        if (h < 18) return "Bel après-midi";
        return "Bonsoir";
    }

    /** Phrase courte selon l'heure. */
    public static String shortPhrase(int hour) {
        int h = ((hour % 24) + 24) % 24;
        if (h < 5 || h >= 23) return "Bonne nuit !";
        if (h < 12) return "Belle journée !";
        if (h < 18) return "Salut !";
        return "Bonne soirée !";
    }

    /**
     * Rotation : prochaine variante disponible après la précédente,
     * en bouclant. Jamais deux fois la même de suite quand au moins
     * deux variantes sont disponibles ; les indisponibles sont
     * sautées. Aucune disponible : salut simple (TIME).
     */
    public static int choose(int lastVariant, boolean[] available) {
        if (available == null || available.length == 0) return TIME;
        int count = Math.min(available.length, VARIANT_COUNT);
        int last = lastVariant >= 0 && lastVariant < count
                ? lastVariant : -1;
        for (int step = 1; step <= count; step++) {
            int candidate = (last + step) % count;
            if (available[candidate]) return candidate;
        }
        return TIME;
    }

    /**
     * Message de la variante choisie. Donnée absente ou invalide :
     * repli sur le salut simple, jamais de chiffre inventé.
     * memoriesCount suit la fenêtre souvenirs existante (±3 jours),
     * dite dans le message. place est un nom de lieu déjà propre
     * (ville ou nom personnalisé, voir cleanPlaceLabel).
     */
    public static String message(int variant, int hour,
                                 int memoriesCount, String place,
                                 long totalCount) {
        String salute = salute(hour);
        switch (variant) {
            case MEMORIES:
                if (memoriesCount > 0) {
                    return salute + " — " + formatCount(memoriesCount)
                            + (memoriesCount > 1
                                    ? " souvenirs (±3 jours)"
                                    : " souvenir (±3 jours)");
                }
                return salute;
            case PLACE:
                String clean = cleanPlaceLabel(place);
                if (clean != null) return salute + " depuis " + clean;
                return salute;
            case COUNT:
                if (totalCount > 0) {
                    return salute + ", " + formatCount(totalCount)
                            + (totalCount > 1
                                    ? " souvenirs t'attendent"
                                    : " souvenir t'attend");
                }
                return salute;
            case SHORT:
                return shortPhrase(hour);
            case TIME:
            default:
                return salute;
        }
    }

    /**
     * Nom de lieu affichable après « depuis » : retire le préfixe
     * « Près de/d' » des libellés d'album par lieu, rejette les
     * coordonnées brutes (« Lieu 43,33° N… ») et le vide.
     */
    public static String cleanPlaceLabel(String label) {
        if (label == null) return null;
        String clean = label.trim();
        if (clean.startsWith("Près de ")) {
            clean = clean.substring("Près de ".length()).trim();
        } else if (clean.startsWith("Près d'")) {
            clean = clean.substring("Près d'".length()).trim();
        }
        if (clean.isEmpty() || clean.startsWith("Lieu ")
                || clean.indexOf('°') >= 0) {
            return null;
        }
        return clean;
    }

    /** Compteur groupé par milliers, espaces simples : « 11 048 ». */
    public static String formatCount(long count) {
        String digits = String.valueOf(Math.abs(count));
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < digits.length(); i++) {
            if (i > 0 && (digits.length() - i) % 3 == 0) out.append(' ');
            out.append(digits.charAt(i));
        }
        return (count < 0 ? "-" : "") + out;
    }
}
