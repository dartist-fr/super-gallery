package fr.dartist.supergallery;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

/**
 * Persistance des « Captures éphémères » (0.7.0) : réglages,
 * suppressions programmées, collections, statistiques, dernière
 * capture vue, dossier Screenshots accordé (SAF), texte OCR indexé.
 * Tout reste sur l'appareil, aucun envoi réseau.
 */
public final class EphemeralStore {

    private static final String PREFS = "pixelle_ephemeral";

    private final SharedPreferences prefs;

    public EphemeralStore(Context context) {
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ---- Service ---------------------------------------------------------
    public boolean enabled() {
        return prefs.getBoolean("enabled", false);
    }

    public void setEnabled(boolean enabled) {
        prefs.edit().putBoolean("enabled", enabled).commit();
    }

    /** Fenêtre affichée avec ce retard après la capture (secondes). */
    public int windowDelaySec() {
        return Math.max(0, Math.min(30,
                prefs.getInt("window_delay_sec",
                        EphemeralLogic.DEFAULT_WINDOW_DELAY_SEC)));
    }

    public void setWindowDelaySec(int seconds) {
        prefs.edit().putInt("window_delay_sec",
                Math.max(0, Math.min(30, seconds))).apply();
    }

    /** Fermeture de la fenêtre sans choix : conserver ou délai par défaut. */
    public int closeBehavior() {
        int value = prefs.getInt("close_behavior", EphemeralLogic.CLOSE_KEEP);
        return value == EphemeralLogic.CLOSE_DEFAULT_DELAY
                ? value : EphemeralLogic.CLOSE_KEEP;
    }

    public void setCloseBehavior(int behavior) {
        prefs.edit().putInt("close_behavior", behavior).apply();
    }

    // ---- Durées (toutes débloquées, personnalisables) ---------------------
    public long delayMinutes(int slot) {
        long fallback = slot == 0 ? EphemeralLogic.DEFAULT_DELAY_1_MIN
                : slot == 1 ? EphemeralLogic.DEFAULT_DELAY_2_MIN
                : EphemeralLogic.DEFAULT_DELAY_3_MIN;
        return EphemeralLogic.clampDelayMinutes(
                prefs.getLong("delay_" + slot, fallback));
    }

    public void setDelayMinutes(int slot, long minutes) {
        prefs.edit().putLong("delay_" + slot,
                EphemeralLogic.clampDelayMinutes(minutes)).apply();
    }

    /** Délai appliqué quand la fenêtre est fermée sans choix. */
    public long defaultDelayMinutes() {
        return delayMinutes(0);
    }

    // ---- Suppression automatique silencieuse --------------------------------
    public boolean silentEnabled() {
        return prefs.getBoolean("silent_enabled", false);
    }

    public void setSilentEnabled(boolean enabled) {
        prefs.edit().putBoolean("silent_enabled", enabled).commit();
    }

    public long silentDelayMinutes() {
        return EphemeralLogic.clampDelayMinutes(prefs.getLong("silent_delay",
                EphemeralLogic.DEFAULT_SILENT_DELAY_MIN));
    }

    public void setSilentDelayMinutes(long minutes) {
        prefs.edit().putLong("silent_delay",
                EphemeralLogic.clampDelayMinutes(minutes)).apply();
    }

    // ---- Partager et supprimer ---------------------------------------------
    public long shareDelayMinutes() {
        return EphemeralLogic.clampDelayMinutes(prefs.getLong("share_delay",
                EphemeralLogic.DEFAULT_SHARE_DELAY_MIN));
    }

    public void setShareDelayMinutes(long minutes) {
        prefs.edit().putLong("share_delay",
                EphemeralLogic.clampDelayMinutes(minutes)).apply();
    }

    // ---- Rappel mensuel -------------------------------------------------------
    public boolean monthlyReminder() {
        return prefs.getBoolean("monthly_reminder", false);
    }

    public void setMonthlyReminder(boolean enabled) {
        prefs.edit().putBoolean("monthly_reminder", enabled).commit();
    }

    // ---- Programmations ---------------------------------------------------------
    public synchronized List<EphemeralLogic.Scheduled> scheduled() {
        return EphemeralLogic.decodeScheduled(prefs.getString("scheduled", ""));
    }

    public synchronized void saveScheduled(List<EphemeralLogic.Scheduled> items) {
        prefs.edit().putString("scheduled",
                EphemeralLogic.encodeScheduled(items)).commit();
    }

    public synchronized void schedule(EphemeralLogic.Scheduled item) {
        saveScheduled(EphemeralLogic.upsert(scheduled(), item));
    }

    public synchronized void unschedule(String uri) {
        saveScheduled(EphemeralLogic.remove(scheduled(), uri));
    }

    // ---- Collections --------------------------------------------------------------
    public synchronized List<EphemeralLogic.Collection> collections() {
        return EphemeralLogic.decodeCollections(
                prefs.getString("collections", ""));
    }

    public synchronized void saveCollections(
            List<EphemeralLogic.Collection> collections) {
        prefs.edit().putString("collections",
                EphemeralLogic.encodeCollections(collections)).commit();
    }

    // ---- Statistiques ----------------------------------------------------------------
    public long deletedCount() {
        return prefs.getLong("stat_deleted", 0L);
    }

    public long freedBytes() {
        return prefs.getLong("stat_freed", 0L);
    }

    public long trashBytes() {
        return prefs.getLong("stat_trash", 0L);
    }

    /** Suppression définitive réussie (dossier SAF) : espace libéré. */
    public synchronized void recordDeleted(long sizeBytes) {
        prefs.edit()
                .putLong("stat_deleted", deletedCount() + 1)
                .putLong("stat_freed", freedBytes() + Math.max(0, sizeBytes))
                .commit();
    }

    /** Mise en corbeille système réussie : récupérable 30 jours. */
    public synchronized void recordTrashed(long sizeBytes) {
        prefs.edit()
                .putLong("stat_deleted", deletedCount() + 1)
                .putLong("stat_trash", trashBytes() + Math.max(0, sizeBytes))
                .commit();
    }

    // ---- Détection des nouvelles captures ----------------------------------------------
    /** Date (ms) de la dernière capture déjà traitée ; 0 = jamais. */
    public long lastSeenMillis() {
        return prefs.getLong("last_seen_ms", 0L);
    }

    public String lastSeenUri() {
        return prefs.getString("last_seen_uri", "");
    }

    public void setLastSeen(String uri, long dateMillis) {
        prefs.edit().putString("last_seen_uri", uri == null ? "" : uri)
                .putLong("last_seen_ms", dateMillis).commit();
    }

    // ---- Dossier Screenshots accordé (SAF) ------------------------------------------------
    /** Uri d'arbre du dossier choisi par l'utilisateur, ou "". */
    public String folderUri() {
        return prefs.getString("folder_uri", "");
    }

    public void setFolderUri(String uri) {
        prefs.edit().putString("folder_uri", uri == null ? "" : uri).commit();
    }

    // ---- Texte OCR indexé sur l'appareil -----------------------------------------------------
    // Une ligne par capture : uri TAB texte (retours ligne aplatis).
    public synchronized String ocrText(String uri) {
        String raw = prefs.getString("ocr_index", "");
        if (raw == null || raw.isEmpty()) return null;
        for (String line : raw.split("\n")) {
            int tab = line.indexOf('\t');
            if (tab > 0 && line.substring(0, tab).equals(uri)) {
                return line.substring(tab + 1);
            }
        }
        return null;
    }

    /** Index OCR complet en une passe (recherche principale, 0.7.12). */
    public synchronized java.util.Map<String, String> ocrIndexMap() {
        java.util.Map<String, String> out = new java.util.HashMap<>();
        String raw = prefs.getString("ocr_index", "");
        if (raw == null || raw.isEmpty()) return out;
        for (String line : raw.split("\n")) {
            int tab = line.indexOf('\t');
            if (tab > 0) out.put(line.substring(0, tab),
                    line.substring(tab + 1));
        }
        return out;
    }

    public synchronized boolean hasOcr(String uri) {
        return ocrText(uri) != null;
    }

    public synchronized int ocrCount() {
        String raw = prefs.getString("ocr_index", "");
        if (raw == null || raw.isEmpty()) return 0;
        int count = 0;
        for (String line : raw.split("\n")) {
            if (line.indexOf('\t') > 0) count++;
        }
        return count;
    }

    public synchronized void putOcrText(String uri, String text) {
        List<String> lines = new ArrayList<>();
        String raw = prefs.getString("ocr_index", "");
        if (raw != null && !raw.isEmpty()) {
            for (String line : raw.split("\n")) {
                int tab = line.indexOf('\t');
                if (tab > 0 && !line.substring(0, tab).equals(uri)) {
                    lines.add(line);
                }
            }
        }
        String flat = text == null ? "" : text.replace('\t', ' ')
                .replace('\n', ' ').replace('\r', ' ').trim();
        if (flat.length() > 4000) flat = flat.substring(0, 4000);
        lines.add(uri + "\t" + flat);
        // Index borné : les plus anciennes entrées sortent d'abord.
        while (lines.size() > 2000) lines.remove(0);
        StringBuilder sb = new StringBuilder();
        for (String line : lines) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(line);
        }
        prefs.edit().putString("ocr_index", sb.toString()).commit();
    }

    public synchronized void clearOcrIndex() {
        prefs.edit().remove("ocr_index").commit();
    }
}
