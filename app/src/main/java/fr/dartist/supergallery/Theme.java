package fr.dartist.supergallery;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;

/** Thème clair/sombre et 12 couleurs d'accent, appliqués en code. */
public final class Theme {

    // 12 couleurs, dans l'ordre des pastilles des réglages.
    public static final String[] ACCENT_NAMES = {
            "Violet", "Magenta", "Rose", "Bordeaux", "Rouge", "Orange",
            "Ambre", "Vert", "Turquoise", "Bleu", "Bleu nuit", "Gris"
    };

    public static final int[] ACCENTS = {
            0xFF7C4DFF, 0xFFC218F0, 0xFFF5007E, 0xFFB71C3C,
            0xFFFF2D2D, 0xFFFF6D00, 0xFFC49000, 0xFF00A651,
            0xFF0097A7, 0xFF2979FF, 0xFF3949AB, 0xFF78909C
    };

    public final boolean dark;
    public final int accent;
    public final int background;
    public final int surface;
    public final int text;
    public final int muted;
    public final int onAccent;
    public final int card;      // cartes et boutons secondaires
    public final int nav;       // pilule de navigation flottante
    public final int divider;

    private Theme(boolean dark, int accent) {
        this.dark = dark;
        this.accent = accent;
        if (dark) {
            // Noir profond et cartes gris très foncé, comme les captures.
            background = 0xFF000000;
            surface = 0xFF17171C;
            card = 0xFF1D1D24;
            nav = 0xE61C1C22;
            divider = 0xFF2A2A33;
            text = 0xFFF5F5F7;
            muted = 0xFF9A9AA6;
        } else {
            background = 0xFFF5F5F7;
            surface = 0xFFFFFFFF;
            card = 0xFFFFFFFF;
            nav = 0xF2FFFFFF;
            divider = 0xFFE2E2E8;
            text = 0xFF141418;
            muted = 0xFF64646E;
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
