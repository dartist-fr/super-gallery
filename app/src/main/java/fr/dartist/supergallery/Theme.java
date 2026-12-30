package fr.dartist.supergallery;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;

/** Thème clair/sombre et 12 couleurs d'accent, appliqués en code. */
public final class Theme {

    public static final String[] ACCENT_NAMES = {
            "Violet", "Bleu", "Cyan", "Turquoise", "Vert", "Citron",
            "Orange", "Rouge", "Rose", "Magenta", "Marron", "Gris"
    };

    public static final int[] ACCENTS = {
            0xFF7C4DFF, 0xFF2979FF, 0xFF00B0FF, 0xFF00BFA5,
            0xFF00C853, 0xFFAEEA00, 0xFFFF9100, 0xFFFF1744,
            0xFFF50057, 0xFFD500F9, 0xFF8D6E63, 0xFF78909C
    };

    public final boolean dark;
    public final int accent;
    public final int background;
    public final int surface;
    public final int text;
    public final int muted;
    public final int onAccent;

    private Theme(boolean dark, int accent) {
        this.dark = dark;
        this.accent = accent;
        if (dark) {
            background = 0xFF101418;
            surface = 0xFF1C222B;
            text = 0xFFF2F5F9;
            muted = 0xFF9AA7B4;
        } else {
            background = 0xFFF6F8FA;
            surface = 0xFFFFFFFF;
            text = 0xFF141A20;
            muted = 0xFF5B6B7A;
        }
        onAccent = Color.WHITE;
    }

    public static Theme from(Context context, Store store) {
        int mode = store.themeMode();
        boolean dark;
        if (mode == 1) {
            dark = false;
        } else if (mode == 2) {
            dark = true;
        } else {
            int night = context.getResources().getConfiguration().uiMode
                    & Configuration.UI_MODE_NIGHT_MASK;
            dark = night == Configuration.UI_MODE_NIGHT_YES;
        }
        int index = store.accentIndex();
        if (index < 0 || index >= ACCENTS.length) index = 0;
        return new Theme(dark, ACCENTS[index]);
    }
}
