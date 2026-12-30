package fr.dartist.supergallery;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * État d'une session de tri swipe-and-clean : décisions, annulation,
 * suppressions en attente et progression. Logique pure, testée.
 * Les suppressions ne sont appliquées qu'après l'écran de vérification.
 */
public final class SwipeSession {

    public enum Decision {KEEP, DELETE, FAVORITE}

    private final List<MediaItem> items;
    private final List<Decision> decisions = new ArrayList<>();
    private int index = 0;
    private final Set<String> unmarkedDeletes = new HashSet<>();

    public SwipeSession(List<MediaItem> items) {
        this.items = new ArrayList<>(items);
    }

    public int total() {
        return items.size();
    }

    /** Position affichée, 1-based, bornée au total. */
    public int position() {
        return Math.min(index + 1, Math.max(1, items.size()));
    }

    public int decidedCount() {
        return decisions.size();
    }

    public boolean isFinished() {
        return index >= items.size();
    }

    public MediaItem current() {
        return isFinished() ? null : items.get(index);
    }

    public MediaItem next() {
        return index + 1 < items.size() ? items.get(index + 1) : null;
    }

    /** Prochaines cartes à précharger (hors carte courante). */
    public List<MediaItem> upcoming(int count) {
        List<MediaItem> out = new ArrayList<>();
        for (int i = index + 1; i < items.size() && out.size() < count; i++) {
            out.add(items.get(i));
        }
        return out;
    }

    /** Enregistre la décision pour la carte courante et avance. */
    public MediaItem decide(Decision decision) {
        if (isFinished()) return null;
        MediaItem item = items.get(index);
        decisions.add(decision);
        index++;
        return item;
    }

    /**
     * Annule la dernière décision : retourne le média concerné et
     * sa décision, ou null s'il n'y a rien à annuler.
     */
    public Object[] undo() {
        if (decisions.isEmpty()) return null;
        Decision decision = decisions.remove(decisions.size() - 1);
        index--;
        return new Object[]{items.get(index), decision};
    }

    public boolean canUndo() {
        return !decisions.isEmpty();
    }

    public List<MediaItem> pendingDeletes() {
        List<MediaItem> out = new ArrayList<>();
        for (int i = 0; i < decisions.size(); i++) {
            if (decisions.get(i) == Decision.DELETE) out.add(items.get(i));
        }
        return out;
    }

    public int pendingDeleteCount() {
        int count = 0;
        for (Decision d : decisions) if (d == Decision.DELETE) count++;
        return count;
    }

    public long pendingDeleteBytes() {
        long total = 0;
        for (MediaItem item : pendingDeletes()) total += Math.max(0, item.sizeBytes);
        return total;
    }

    public int countOf(Decision decision) {
        int count = 0;
        for (Decision d : decisions) if (d == decision) count++;
        return count;
    }

    /**
     * Depuis l'écran de vérification : retire un média des suppressions
     * en attente (il devient « gardé »). Retourne vrai si trouvé.
     */
    public boolean unmarkDelete(String uri) {
        for (int i = 0; i < decisions.size(); i++) {
            if (decisions.get(i) == Decision.DELETE && items.get(i).uri.equals(uri)) {
                decisions.set(i, Decision.KEEP);
                unmarkedDeletes.add(uri);
                return true;
            }
        }
        return false;
    }

    /** Inverse d'unmarkDelete, depuis l'écran de vérification. */
    public boolean remarkDelete(String uri) {
        if (!unmarkedDeletes.contains(uri)) return false;
        for (int i = 0; i < decisions.size(); i++) {
            if (decisions.get(i) == Decision.KEEP && items.get(i).uri.equals(uri)) {
                decisions.set(i, Decision.DELETE);
                unmarkedDeletes.remove(uri);
                return true;
            }
        }
        return false;
    }

    /** « Tout garder » depuis la vérification. */
    public void keepAllPending() {
        for (int i = 0; i < decisions.size(); i++) {
            if (decisions.get(i) == Decision.DELETE) decisions.set(i, Decision.KEEP);
        }
        unmarkedDeletes.clear();
    }
}
