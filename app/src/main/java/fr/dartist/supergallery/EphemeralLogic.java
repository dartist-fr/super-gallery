package fr.dartist.supergallery;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Logique pure des « Captures éphémères » (0.7.0) : délais de
 * suppression programmée, encodage persistant des programmations et
 * des collections, compte à rebours, statistiques, recherche.
 * Aucune dépendance Android : testée dans tests/.
 *
 * Réimplémentation originale d'après le comportement visible de
 * l'application de référence : aucun code ni texte repris, toutes
 * les durées débloquées, aucun abonnement.
 */
public final class EphemeralLogic {

    private EphemeralLogic() {
    }

    // Durées par défaut des trois choix de la fenêtre après capture.
    public static final long DEFAULT_DELAY_1_MIN = 45L;          // 45 minutes
    public static final long DEFAULT_DELAY_2_MIN = 2L * 60;      // 2 heures
    public static final long DEFAULT_DELAY_3_MIN = 3L * 24 * 60; // 3 jours
    public static final long DEFAULT_SHARE_DELAY_MIN = 60L;      // 1 heure
    public static final long DEFAULT_SILENT_DELAY_MIN = 24L * 60; // 1 jour
    public static final int DEFAULT_WINDOW_DELAY_SEC = 4;

    public static final long MIN_DELAY_MIN = 1L;
    public static final long MAX_DELAY_MIN = 365L * 24 * 60;

    // Fermeture de la fenêtre sans choix.
    public static final int CLOSE_KEEP = 0;
    public static final int CLOSE_DEFAULT_DELAY = 1;

    // États d'une programmation.
    public static final int STATE_PENDING = 0;
    public static final int STATE_NEEDS_ACTION = 1; // dossier/accord manquant
    public static final int STATE_GONE = 2;         // déjà supprimée ailleurs

    public static long clampDelayMinutes(long minutes) {
        return Math.max(MIN_DELAY_MIN, Math.min(MAX_DELAY_MIN, minutes));
    }

    /** « 45 minutes », « 2 heures », « 3 jours », « 1 jour », « 90 minutes ». */
    public static String delayLabel(long minutes) {
        long m = clampDelayMinutes(minutes);
        if (m % (24 * 60) == 0) {
            long days = m / (24 * 60);
            return days + (days > 1 ? " jours" : " jour");
        }
        if (m % 60 == 0) {
            long hours = m / 60;
            return hours + (hours > 1 ? " heures" : " heure");
        }
        return m + (m > 1 ? " minutes" : " minute");
    }

    /** Nombre + unité séparés, pour les grandes cartes de durée. */
    public static String[] delayParts(long minutes) {
        long m = clampDelayMinutes(minutes);
        if (m % (24 * 60) == 0) {
            long days = m / (24 * 60);
            return new String[]{String.valueOf(days), days > 1 ? "jours" : "jour"};
        }
        if (m % 60 == 0) {
            long hours = m / 60;
            return new String[]{String.valueOf(hours),
                    hours > 1 ? "heures" : "heure"};
        }
        return new String[]{String.valueOf(m), m > 1 ? "minutes" : "minute"};
    }

    /** Échéance d'une suppression programmée maintenant + délai. */
    public static long dueAt(long nowMillis, long delayMinutes) {
        return nowMillis + clampDelayMinutes(delayMinutes) * 60_000L;
    }

    /** « dans 44 min », « dans 1 h 59 », « dans 2 j 3 h », « échéance atteinte ». */
    public static String countdownLabel(long dueMillis, long nowMillis) {
        long remaining = dueMillis - nowMillis;
        if (remaining <= 0) return "échéance atteinte";
        long minutes = (remaining + 59_999L) / 60_000L;
        if (minutes < 60) return "dans " + minutes + " min";
        long hours = minutes / 60;
        long restMin = minutes % 60;
        if (hours < 24) {
            return restMin == 0 ? "dans " + hours + " h"
                    : "dans " + hours + " h " + restMin + " min";
        }
        long days = hours / 24;
        long restHours = hours % 24;
        return restHours == 0 ? "dans " + days + " j"
                : "dans " + days + " j " + restHours + " h";
    }

    /** Une programmation de suppression. */
    public static final class Scheduled {
        public final String uri;
        public final String name;
        public final long sizeBytes;
        public final long createdMillis;
        public long dueMillis;
        public int state;

        public Scheduled(String uri, String name, long sizeBytes,
                         long createdMillis, long dueMillis, int state) {
            this.uri = uri == null ? "" : uri;
            this.name = name == null ? "" : name;
            this.sizeBytes = Math.max(0, sizeBytes);
            this.createdMillis = createdMillis;
            this.dueMillis = dueMillis;
            this.state = state;
        }

        public boolean isDue(long nowMillis) {
            return state == STATE_PENDING && dueMillis <= nowMillis;
        }
    }

    // Encodage persistant : une ligne par programmation, champs
    // séparés par tabulations, uri/nom échappés (jamais de tabulation
    // ni de retour ligne dans un nom de capture, mais on échappe
    // quand même : un nom hostile ne doit pas casser le fichier).
    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\t", "\\t")
                .replace("\n", "\\n").replace("\r", "\\r");
    }

    private static String unescape(String value) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\\' && i + 1 < value.length()) {
                char next = value.charAt(++i);
                out.append(next == 't' ? '\t' : next == 'n' ? '\n'
                        : next == 'r' ? '\r' : next);
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    public static String encodeScheduled(List<Scheduled> items) {
        StringBuilder sb = new StringBuilder();
        for (Scheduled item : items) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(escape(item.uri)).append('\t')
                    .append(escape(item.name)).append('\t')
                    .append(item.sizeBytes).append('\t')
                    .append(item.createdMillis).append('\t')
                    .append(item.dueMillis).append('\t')
                    .append(item.state);
        }
        return sb.toString();
    }

    /** Lignes illisibles ignorées : jamais de crash sur données abîmées. */
    public static List<Scheduled> decodeScheduled(String raw) {
        List<Scheduled> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return out;
        for (String line : raw.split("\n")) {
            String[] parts = line.split("\t", -1);
            if (parts.length != 6) continue;
            try {
                Scheduled item = new Scheduled(unescape(parts[0]),
                        unescape(parts[1]), Long.parseLong(parts[2]),
                        Long.parseLong(parts[3]), Long.parseLong(parts[4]),
                        Integer.parseInt(parts[5]));
                if (!item.uri.isEmpty()) out.add(item);
            } catch (NumberFormatException ignored) {
                // ligne corrompue : ignorée, les autres restent
            }
        }
        Collections.sort(out, Comparator.comparingLong(a -> a.dueMillis));
        return out;
    }

    /** Ajoute ou remplace la programmation d'une capture (une par uri). */
    public static List<Scheduled> upsert(List<Scheduled> items, Scheduled next) {
        List<Scheduled> out = new ArrayList<>();
        for (Scheduled item : items) {
            if (!item.uri.equals(next.uri)) out.add(item);
        }
        out.add(next);
        Collections.sort(out, Comparator.comparingLong(a -> a.dueMillis));
        return out;
    }

    public static List<Scheduled> remove(List<Scheduled> items, String uri) {
        List<Scheduled> out = new ArrayList<>();
        for (Scheduled item : items) {
            if (!item.uri.equals(uri)) out.add(item);
        }
        return out;
    }

    public static Scheduled find(List<Scheduled> items, String uri) {
        for (Scheduled item : items) {
            if (item.uri.equals(uri)) return item;
        }
        return null;
    }

    /** Programmations arrivées à échéance, plus anciennes d'abord. */
    public static List<Scheduled> dueItems(List<Scheduled> items, long nowMillis) {
        List<Scheduled> out = new ArrayList<>();
        for (Scheduled item : items) {
            if (item.isDue(nowMillis)) out.add(item);
        }
        Collections.sort(out, Comparator.comparingLong(a -> a.dueMillis));
        return out;
    }

    /** Prochaine échéance en attente, ou -1 si aucune. */
    public static long nextDue(List<Scheduled> items) {
        long best = -1;
        for (Scheduled item : items) {
            if (item.state == STATE_PENDING
                    && (best < 0 || item.dueMillis < best)) {
                best = item.dueMillis;
            }
        }
        return best;
    }

    public static int pendingCount(List<Scheduled> items) {
        int count = 0;
        for (Scheduled item : items) {
            if (item.state != STATE_GONE) count++;
        }
        return count;
    }

    public static long pendingBytes(List<Scheduled> items) {
        long total = 0;
        for (Scheduled item : items) {
            if (item.state != STATE_GONE) total += item.sizeBytes;
        }
        return total;
    }

    // ---- Collections (illimitées, tout est débloqué) ----------------------
    // Encodage : « nom<TAB>uri1<TAB>uri2… » par ligne.

    public static final class Collection {
        public final String name;
        public final List<String> uris = new ArrayList<>();

        public Collection(String name) {
            this.name = name == null ? "" : name.trim();
        }
    }

    public static String encodeCollections(List<Collection> collections) {
        StringBuilder sb = new StringBuilder();
        for (Collection collection : collections) {
            if (collection.name.isEmpty()) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(escape(collection.name));
            for (String uri : collection.uris) {
                sb.append('\t').append(escape(uri));
            }
        }
        return sb.toString();
    }

    public static List<Collection> decodeCollections(String raw) {
        List<Collection> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return out;
        for (String line : raw.split("\n")) {
            String[] parts = line.split("\t", -1);
            if (parts.length == 0) continue;
            Collection collection = new Collection(unescape(parts[0]));
            if (collection.name.isEmpty()) continue;
            for (int i = 1; i < parts.length; i++) {
                String uri = unescape(parts[i]);
                if (!uri.isEmpty() && !collection.uris.contains(uri)) {
                    collection.uris.add(uri);
                }
            }
            out.add(collection);
        }
        return out;
    }

    public static Collection findCollection(List<Collection> collections,
                                            String name) {
        for (Collection collection : collections) {
            if (collection.name.equalsIgnoreCase(name == null ? "" : name.trim())) {
                return collection;
            }
        }
        return null;
    }

    /** Bascule l'appartenance d'une capture à une collection. */
    public static boolean toggleInCollection(Collection collection, String uri) {
        if (collection.uris.contains(uri)) {
            collection.uris.remove(uri);
            return false;
        }
        collection.uris.add(uri);
        return true;
    }

    // ---- Recherche dans les captures ---------------------------------------
    /**
     * Correspondance recherche : nom, date (jour/mois/année en
     * français), collection, et texte OCR quand il a été indexé sur
     * l'appareil. Insensible à la casse et aux accents.
     */
    public static boolean matchesSearch(MediaItem item, String query,
                                        String ocrText,
                                        List<String> collectionNames) {
        String needle = MediaLogic.normalize(query == null ? "" : query.trim());
        if (needle.isEmpty()) return true;
        StringBuilder hay = new StringBuilder();
        hay.append(item.name).append(' ').append(item.bucketName).append(' ');
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.setTimeInMillis(item.dateMillis);
        hay.append(cal.get(java.util.Calendar.DAY_OF_MONTH)).append(' ')
                .append(CleanLogic.MONTHS_FR[cal.get(java.util.Calendar.MONTH)])
                .append(' ').append(cal.get(java.util.Calendar.YEAR)).append(' ');
        if (collectionNames != null) {
            for (String name : collectionNames) hay.append(name).append(' ');
        }
        if (ocrText != null) hay.append(ocrText);
        String normalized = MediaLogic.normalize(hay.toString());
        for (String word : needle.split("\\s+")) {
            if (!word.isEmpty() && !normalized.contains(word)) return false;
        }
        return true;
    }

    /** Filtres de la grille captures : tout, programmées, conservées. */
    public static final int FILTER_ALL = 0;
    public static final int FILTER_SCHEDULED = 1;
    public static final int FILTER_KEPT = 2;

    public static boolean inFilter(MediaItem item, int filter,
                                   List<Scheduled> scheduled) {
        boolean isScheduled = find(scheduled, item.uri) != null;
        switch (filter) {
            case FILTER_SCHEDULED: return isScheduled;
            case FILTER_KEPT: return !isScheduled;
            default: return true;
        }
    }

    /** Statistiques affichées sur l'accueil de la section. */
    public static String statsLabel(long deletedCount, long freedBytes,
                                    long trashBytes) {
        return CleanLogic.formatCount(deletedCount) + " supprimée(s) · "
                + MediaLogic.formatSize(freedBytes) + " libérés · "
                + MediaLogic.formatSize(trashBytes) + " en corbeille";
    }

    /** Rappel mensuel : prochain 1er du mois à 10 h, strictement après now. */
    public static long nextMonthlyReminder(long nowMillis) {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.setTimeInMillis(nowMillis);
        cal.set(java.util.Calendar.DAY_OF_MONTH, 1);
        cal.set(java.util.Calendar.HOUR_OF_DAY, 10);
        cal.set(java.util.Calendar.MINUTE, 0);
        cal.set(java.util.Calendar.SECOND, 0);
        cal.set(java.util.Calendar.MILLISECOND, 0);
        if (cal.getTimeInMillis() <= nowMillis) {
            cal.add(java.util.Calendar.MONTH, 1);
        }
        return cal.getTimeInMillis();
    }

    /** Nom de dossier Screenshots probable d'après le chemin relatif. */
    public static boolean looksLikeScreenshotsFolder(String displayName) {
        String name = MediaLogic.normalize(displayName == null ? "" : displayName);
        return name.contains("screenshot") || name.contains("captures");
    }

    public static String formatDueDate(long dueMillis) {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.setTimeInMillis(dueMillis);
        return String.format(Locale.FRENCH, "%d %s à %02d:%02d",
                cal.get(java.util.Calendar.DAY_OF_MONTH),
                CleanLogic.MONTHS_FR[cal.get(java.util.Calendar.MONTH)],
                cal.get(java.util.Calendar.HOUR_OF_DAY),
                cal.get(java.util.Calendar.MINUTE));
    }
}
