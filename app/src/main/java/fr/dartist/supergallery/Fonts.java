package fr.dartist.supergallery;

import android.content.Context;
import android.graphics.Typeface;

/**
 * Police arrondie Nunito (SIL OFL 1.1, licence dans
 * res/raw/ofl_nunito.txt et LICENSE-NUNITO.txt), intégrée en
 * 400/700. Le thème l'applique partout ; ce helper sert aux
 * endroits qui forçaient le gras système.
 */
public final class Fonts {
    private static Typeface regular;
    private static Typeface bold;

    private Fonts() {
    }

    public static Typeface regular(Context context) {
        if (regular == null) {
            try {
                regular = context.getResources().getFont(R.font.nunito_regular);
            } catch (Exception e) {
                regular = Typeface.DEFAULT;
            }
        }
        return regular;
    }

    public static Typeface bold(Context context) {
        if (bold == null) {
            try {
                bold = context.getResources().getFont(R.font.nunito_bold);
            } catch (Exception e) {
                bold = Typeface.DEFAULT_BOLD;
            }
        }
        return bold;
    }
}
