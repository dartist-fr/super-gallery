package fr.dartist.supergallery;

/** Logique pure de contraste (0.7.1, lot 2), testable sur JVM. */
public final class ThemeLogic {

    private ThemeLogic() { }

    public static double relativeLuminance(int color) {
        double r = channel((color >> 16) & 0xFF);
        double g = channel((color >> 8) & 0xFF);
        double b = channel(color & 0xFF);
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    private static double channel(int value) {
        double c = value / 255.0;
        return c <= 0.03928 ? c / 12.92
                : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    public static double contrastRatio(int a, int b) {
        double la = relativeLuminance(a);
        double lb = relativeLuminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    /** Blanc si contraste >= 4,5:1 sur l'accent, sinon quasi-noir. */
    public static int onAccentFor(int accent) {
        return contrastRatio(accent, 0xFFFFFFFF) >= 4.5
                ? 0xFFFFFFFF : 0xFF141418;
    }
}
