package fr.dartist.supergallery;

import android.os.Bundle;
import android.view.View;
import android.widget.AbsListView;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Conserve la position de chaque vue défilante, par clé d'écran
 * (0.4.5). Les écrans reconstruits après une action (réglages,
 * recherche, Super Delete, coffre, panneaux d'éditeur…) retrouvent
 * l'endroit exact où l'utilisateur était, au lieu de repartir en haut.
 *
 * Position suivie en continu pendant le défilement ; restauration
 * après le layout, bornée au contenu. Pour les grilles/listView,
 * l'activité peut raffiner l'index par identité d'élément
 * (voir ScrollLogic) via {@link #setAbsPosition}.
 */
final class ScrollKeeper {
    /** clé -> {x ou index, y ou décalage haut}. */
    private final Map<String, int[]> positions = new HashMap<>();
    private final WeakHashMap<View, String> keys = new WeakHashMap<>();
    /** Vues enregistrées dont la restauration n'a pas encore eu lieu :
     *  ne jamais capturer leur position initiale (0) par-dessus la
     *  position sauvegardée. */
    private final WeakHashMap<View, Boolean> pendingRestore =
            new WeakHashMap<>();

    /**
     * Enregistre une vue défilante sous une clé stable et restaure sa
     * position sauvegardée si elle existe.
     *
     * @param installAbsListener faux si l'activité pose déjà son propre
     *        OnScrollListener sur cette AbsListView (elle appellera
     *        alors {@link #capture(View)} elle-même)
     */
    void register(final View view, final String key,
                  boolean installAbsListener) {
        // Une seule vue vivante par clé : l'ancienne, reconstruite,
        // ne doit plus jamais écraser la position.
        Iterator<Map.Entry<View, String>> it = keys.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<View, String> entry = it.next();
            if (entry.getValue().equals(key) && entry.getKey() != view) {
                pendingRestore.remove(entry.getKey());
                it.remove();
            }
        }
        keys.put(view, key);
        if (view instanceof AbsListView) {
            if (installAbsListener) {
                ((AbsListView) view).setOnScrollListener(
                        new AbsListView.OnScrollListener() {
                            @Override
                            public void onScrollStateChanged(
                                    AbsListView v, int state) {
                            }

                            @Override
                            public void onScroll(AbsListView v,
                                                 int first, int visible,
                                                 int total) {
                                capture(v);
                            }
                        });
            }
        } else if (view instanceof ScrollView
                || view instanceof HorizontalScrollView) {
            view.setOnScrollChangeListener(
                    (v, x, y, oldX, oldY) -> {
                        if (!pendingRestore.containsKey(v)) {
                            positions.put(key, new int[]{x, y});
                        }
                    });
        }
        if (positions.containsKey(key)) {
            pendingRestore.put(view, Boolean.TRUE);
            view.post(() -> restore(view));
        }
    }

    void register(View view, String key) {
        register(view, key, true);
    }

    /** Capture la position actuelle d'une vue enregistrée. */
    void capture(View view) {
        String key = keys.get(view);
        if (key == null || pendingRestore.containsKey(view)) return;
        if (view.getParent() == null) return; // vue reconstruite, morte
        if (view instanceof AbsListView) {
            AbsListView list = (AbsListView) view;
            View first = list.getChildAt(0);
            positions.put(key, new int[]{
                    list.getFirstVisiblePosition(),
                    first == null ? 0 : first.getTop()});
        } else {
            positions.put(key,
                    new int[]{view.getScrollX(), view.getScrollY()});
        }
    }

    void captureAll() {
        for (View view : keys.keySet()) capture(view);
    }

    /** Restaure la position sauvegardée d'une vue (après layout). */
    void restore(final View view) {
        final String key = keys.get(view);
        if (key == null) return;
        final int[] pos = positions.get(key);
        if (pos == null) {
            pendingRestore.remove(view);
            return;
        }
        // Pending jusqu'à la restauration effective : une capture
        // entre-temps ne doit pas écraser la position par le 0 initial.
        pendingRestore.put(view, Boolean.TRUE);
        view.post(() -> {
            pendingRestore.remove(view);
            // La vue a pu être reconstruite entre-temps.
            if (!key.equals(keys.get(view)) || view.getParent() == null) {
                return;
            }
            if (view instanceof AbsListView) {
                AbsListView list = (AbsListView) view;
                int count = list.getAdapter() == null
                        ? 0 : list.getAdapter().getCount();
                if (count <= 0) return;
                int index = Math.max(0, Math.min(pos[0], count - 1));
                list.setSelectionFromTop(index, pos[1]);
            } else if (view instanceof ScrollView) {
                ScrollView scroll = (ScrollView) view;
                View child = scroll.getChildCount() > 0
                        ? scroll.getChildAt(0) : null;
                int content = child == null ? 0 : child.getHeight()
                        + scroll.getPaddingTop()
                        + scroll.getPaddingBottom();
                scroll.scrollTo(0, ScrollLogic.clampScroll(
                        pos[1], content, scroll.getHeight()));
            } else if (view instanceof HorizontalScrollView) {
                HorizontalScrollView scroll = (HorizontalScrollView) view;
                View child = scroll.getChildCount() > 0
                        ? scroll.getChildAt(0) : null;
                int content = child == null ? 0 : child.getWidth()
                        + scroll.getPaddingLeft()
                        + scroll.getPaddingRight();
                scroll.scrollTo(ScrollLogic.clampScroll(
                        pos[0], content, scroll.getWidth()), 0);
            }
        });
    }

    void restoreAll() {
        for (View view : keys.keySet()) restore(view);
    }

    boolean has(String key) {
        return positions.containsKey(key);
    }

    void setScroll(String key, int x, int y) {
        positions.put(key, new int[]{x, y});
    }

    /** Position AbsListView sauvegardée {index, haut}, ou null. */
    int[] absPosition(String key) {
        int[] pos = positions.get(key);
        return pos == null ? null : new int[]{pos[0], pos[1]};
    }

    /** Raffine la position d'une grille (ancrage par identité). */
    void setAbsPosition(String key, int index, int top) {
        positions.put(key, new int[]{index, top});
    }

    /**
     * Oublie la position d'un écran : retour volontaire en haut
     * (nouveau tri, nouvelle recherche, nouvel album…).
     */
    void reset(String key) {
        positions.remove(key);
        for (Map.Entry<View, String> entry : keys.entrySet()) {
            if (entry.getValue().equals(key)) {
                View view = entry.getKey();
                pendingRestore.remove(view);
                view.post(() -> {
                    if (view instanceof AbsListView) {
                        ((AbsListView) view).setSelection(0);
                    } else {
                        view.scrollTo(0, 0);
                    }
                });
            }
        }
    }

    /** Sauvegarde dans l'état d'instance (recreate thème/couleur). */
    void saveTo(Bundle out, String bundleKey) {
        captureAll();
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, int[]> entry : positions.entrySet()) {
            // Clés avec séparateurs (miniatures de groupes, encadrés) :
            // mémoire seule, pas dans l'état d'instance.
            if (entry.getKey().indexOf(';') >= 0
                    || entry.getKey().indexOf('=') >= 0) continue;
            if (sb.length() > 0) sb.append(';');
            sb.append(entry.getKey()).append('=')
                    .append(entry.getValue()[0]).append(',')
                    .append(entry.getValue()[1]);
        }
        out.putString(bundleKey, sb.toString());
    }

    void restoreFrom(Bundle in, String bundleKey) {
        if (in == null) return;
        String raw = in.getString(bundleKey);
        if (raw == null || raw.isEmpty()) return;
        for (String part : raw.split(";")) {
            int eq = part.indexOf('=');
            int comma = part.indexOf(',', eq);
            if (eq <= 0 || comma < 0) continue;
            try {
                positions.put(part.substring(0, eq), new int[]{
                        Integer.parseInt(part.substring(eq + 1, comma)),
                        Integer.parseInt(part.substring(comma + 1))});
            } catch (NumberFormatException ignored) {
                // Entrée illisible : on repart de cette position seule.
            }
        }
    }
}
