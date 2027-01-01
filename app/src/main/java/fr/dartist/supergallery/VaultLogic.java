package fr.dartist.supergallery;

/**
 * Décisions pures de l'écran coffre (0.6.3), testables sur JVM.
 *
 * Retour terrain : toucher la miniature du coffre ne faisait
 * « rien du tout ». Deux faiblesses prouvées dans le code 0.6.2 :
 * les listeners étaient posés sur chaque cellule d'une GridView
 * (l'AbsListView intercepte les gestes, appui long compris), et
 * l'état « glisser de sélection » pouvait survivre au geste qui
 * l'avait créé (ACTION_UP consommé par la cellule, jamais reçu
 * par le listener tactile de la grille ; aucun reset au changement
 * d'écran ni à l'effacement de la sélection) — le listener tactile
 * consommait alors les gestes suivants en silence.
 *
 * Ici : tap/appui long décidés explicitement, et un nouveau
 * ACTION_DOWN ne peut jamais être consommé par un glisser hérité.
 */
public final class VaultLogic {

    public static final int TAP_OPEN = 0;
    public static final int TAP_TOGGLE_SELECTION = 1;
    public static final int TAP_IGNORE_OPENING = 2;
    public static final int TAP_ERROR = 3;

    public static final int LONG_MENU = 0;
    public static final int LONG_DRAG_SELECTION = 1;
    public static final int LONG_ERROR = 2;

    // Valeurs MotionEvent, recopiées pour rester pur JVM.
    public static final int ACTION_DOWN = 0;
    public static final int ACTION_UP = 1;
    public static final int ACTION_MOVE = 2;
    public static final int ACTION_CANCEL = 3;

    private VaultLogic() { }

    public static boolean validIndex(int index, int size) {
        return index >= 0 && index < size;
    }

    /** Tap sur une miniature du coffre. */
    public static int tapAction(boolean selectionEmpty,
                                boolean openingViewer,
                                int index, int size) {
        if (!validIndex(index, size)) return TAP_ERROR;
        if (!selectionEmpty) return TAP_TOGGLE_SELECTION;
        if (openingViewer) return TAP_IGNORE_OPENING;
        return TAP_OPEN;
    }

    /** Appui long sur une miniature du coffre. */
    public static int longAction(boolean selectionEmpty,
                                 int index, int size) {
        if (!validIndex(index, size)) return LONG_ERROR;
        return selectionEmpty ? LONG_MENU : LONG_DRAG_SELECTION;
    }

    /**
     * Le listener tactile de glisser-sélection ne consomme que les
     * MOVE/UP/CANCEL d'un glisser en cours. Un ACTION_DOWN appartient
     * toujours au nouveau geste (tap, appui long, défilement) : s'il
     * arrive alors qu'un glisser est encore « actif », c'est que le
     * geste précédent s'est terminé sans que son UP nous parvienne —
     * l'appelant doit oublier ce glisser hérité, pas avaler le tap.
     */
    public static boolean dragTouchConsumes(int actionMasked,
                                            boolean dragActive) {
        if (!dragActive) return false;
        return actionMasked == ACTION_MOVE
                || actionMasked == ACTION_UP
                || actionMasked == ACTION_CANCEL;
    }

    /** Un DOWN pendant un glisser = glisser hérité à oublier. */
    public static boolean dragIsStale(int actionMasked,
                                      boolean dragActive) {
        return dragActive && actionMasked == ACTION_DOWN;
    }
}
