package fr.dartist.supergallery;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Préférences persistées de l'application : favoris, albums épinglés,
 * couvertures d'album choisies, thème, colonnes de la grille,
 * positions de reprise vidéo. Tout reste sur l'appareil.
 */
public final class Store {
    private static final String PREFS = "super_gallery";

    private final SharedPreferences prefs;
    // Caches mémoire : isFavorite() est appelé pour chaque cellule de la
    // grille, il ne doit pas recopier l'ensemble à chaque fois.
    private Set<String> favoritesCache = null;
    private Set<String> pinnedCache = null;

    public Store(Context context) {
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ---- Favoris -------------------------------------------------------
    public Set<String> favorites() {
        if (favoritesCache == null) {
            favoritesCache = new HashSet<>(
                    prefs.getStringSet("favorites", new HashSet<String>()));
        }
        return new HashSet<>(favoritesCache);
    }

    public boolean isFavorite(String uri) {
        if (favoritesCache == null) favorites();
        return favoritesCache.contains(uri);
    }

    /** Bascule le favori, retourne le nouvel état. */
    public boolean toggleFavorite(String uri) {
        Set<String> favs = favorites();
        boolean now;
        if (favs.contains(uri)) {
            favs.remove(uri);
            now = false;
        } else {
            favs.add(uri);
            now = true;
        }
        favoritesCache = new HashSet<>(favs);
        prefs.edit().putStringSet("favorites", favs).apply();
        return now;
    }

    public void setFavorites(Set<String> uris, boolean favorite) {
        Set<String> favs = favorites();
        if (favorite) favs.addAll(uris);
        else favs.removeAll(uris);
        favoritesCache = new HashSet<>(favs);
        prefs.edit().putStringSet("favorites", favs).apply();
    }

    public Set<String> pinnedAlbums() {
        if (pinnedCache == null) {
            pinnedCache = new HashSet<>(
                    prefs.getStringSet("pinned_albums", new HashSet<String>()));
        }
        return new HashSet<>(pinnedCache);
    }

    public boolean isPinned(String bucketId) {
        if (pinnedCache == null) pinnedAlbums();
        return pinnedCache.contains(bucketId);
    }

    public boolean togglePinned(String bucketId) {
        Set<String> pinned = pinnedAlbums();
        boolean now;
        if (pinned.contains(bucketId)) {
            pinned.remove(bucketId);
            now = false;
        } else {
            pinned.add(bucketId);
            now = true;
        }
        pinnedCache = new HashSet<>(pinned);
        prefs.edit().putStringSet("pinned_albums", pinned).apply();
        return now;
    }

    // ---- Couvertures d'album choisies (bucketId -> uri) ----------------
    public Map<String, String> albumCovers() {
        Map<String, String> map = new HashMap<>();
        String raw = prefs.getString("album_covers", "");
        if (raw != null && !raw.isEmpty()) {
            for (String line : raw.split("\n")) {
                int tab = line.indexOf('\t');
                if (tab > 0) map.put(line.substring(0, tab), line.substring(tab + 1));
            }
        }
        return map;
    }

    public void setAlbumCover(String bucketId, String uri) {
        Map<String, String> map = albumCovers();
        if (uri == null) map.remove(bucketId);
        else map.put(bucketId, uri);
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : map.entrySet()) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(e.getKey()).append('\t').append(e.getValue());
        }
        prefs.edit().putString("album_covers", sb.toString()).apply();
    }

    // ---- Apparence ------------------------------------------------------
    /** 0 = système, 1 = clair, 2 = sombre. */
    public int themeMode() {
        return prefs.getInt("theme_mode", 2); // sombre par défaut (0.2.0)
    }

    public void setThemeMode(int mode) {
        prefs.edit().putInt("theme_mode", mode).apply();
    }

    public int accentIndex() {
        return prefs.getInt("accent_index", 0);
    }

    public void setAccentIndex(int index) {
        prefs.edit().putInt("accent_index", index).apply();
    }

    public int gridColumns() {
        int cols = prefs.getInt("grid_columns", 3);
        return Math.max(2, Math.min(6, cols));
    }

    public void setGridColumns(int cols) {
        prefs.edit().putInt("grid_columns", Math.max(2, Math.min(6, cols))).apply();
    }

    public int sortMode() {
        return prefs.getInt("sort_mode", MediaLogic.SORT_DATE);
    }

    public void setSortMode(int mode) {
        prefs.edit().putInt("sort_mode", mode).apply();
    }

    /** Luminosité maximale pendant le visionnage. */
    public boolean maxBrightness() {
        return prefs.getBoolean("max_brightness", false);
    }

    public void setMaxBrightness(boolean enabled) {
        prefs.edit().putBoolean("max_brightness", enabled).apply();
    }

    /** Motif SimpleDateFormat pour les dates affichées. */
    public String datePattern() {
        return prefs.getString("date_pattern", "d MMM yyyy");
    }

    public void setDatePattern(String pattern) {
        prefs.edit().putString("date_pattern", pattern).apply();
    }

    // ---- Lecture vidéo ---------------------------------------------------
    public boolean resumeVideo() {
        return prefs.getBoolean("resume_video", true);
    }

    public void setResumeVideo(boolean enabled) {
        prefs.edit().putBoolean("resume_video", enabled).apply();
    }

    public boolean autoplayVideo() {
        return prefs.getBoolean("autoplay_video", true);
    }

    public void setAutoplayVideo(boolean enabled) {
        prefs.edit().putBoolean("autoplay_video", enabled).apply();
    }

    public boolean repeatVideo() {
        return prefs.getBoolean("repeat_video", false);
    }

    public void setRepeatVideo(boolean enabled) {
        prefs.edit().putBoolean("repeat_video", enabled).apply();
    }

    // ---- Albums et filtre --------------------------------------------------
    /** 0 = nom, 1 = nombre d'éléments, 2 = récents d'abord. */
    public int albumSort() {
        return prefs.getInt("album_sort", 2);
    }

    public void setAlbumSort(int mode) {
        prefs.edit().putInt("album_sort", mode).apply();
    }

    public int albumColumns() {
        int cols = prefs.getInt("album_columns", 3);
        return Math.max(2, Math.min(4, cols));
    }

    public void setAlbumColumns(int cols) {
        prefs.edit().putInt("album_columns", Math.max(2, Math.min(4, cols))).apply();
    }

    /** 0 = tout, 1 = photos seulement, 2 = vidéos seulement. */
    public int mediaFilter() {
        return prefs.getInt("media_filter", 0);
    }

    public void setMediaFilter(int filter) {
        prefs.edit().putInt("media_filter", filter).apply();
    }

    // ---- Super Delete : médias déjà triés ----------------------------------
    public Set<String> cleanDone() {
        return new HashSet<>(prefs.getStringSet("clean_done", new HashSet<String>()));
    }

    public void setCleanDone(Set<String> uris, boolean done) {
        Set<String> all = cleanDone();
        if (done) all.addAll(uris);
        else all.removeAll(uris);
        prefs.edit().putStringSet("clean_done", all).apply();
    }

    public void clearCleanDone() {
        prefs.edit().remove("clean_done").apply();
    }

    // ---- Reprise de position vidéo --------------------------------------
    public long videoPosition(String uri) {
        return prefs.getLong("vpos_" + uri.hashCode(), 0L);
    }

    public void setVideoPosition(String uri, long positionMs) {
        if (positionMs <= 0) {
            prefs.edit().remove("vpos_" + uri.hashCode()).apply();
        } else {
            prefs.edit().putLong("vpos_" + uri.hashCode(), positionMs).apply();
        }
    }

    // ---- Coffre privé et verrouillage --------------------------------------
    public String vaultName() {
        String name = prefs.getString("vault_name", "Coffre");
        return name == null || name.trim().isEmpty() ? "Coffre" : name;
    }

    public void setVaultName(String name) {
        prefs.edit().putString("vault_name", name).apply();
    }

    public boolean hideVaultButton() {
        return prefs.getBoolean("vault_hide_button", false);
    }

    public void setHideVaultButton(boolean hide) {
        prefs.edit().putBoolean("vault_hide_button", hide).apply();
    }

    public boolean vaultBiometric() {
        return prefs.getBoolean("vault_biometric", true);
    }

    public void setVaultBiometric(boolean enabled) {
        prefs.edit().putBoolean("vault_biometric", enabled).apply();
    }

    public boolean appLock() {
        return prefs.getBoolean("app_lock", false);
    }

    public void setAppLock(boolean enabled) {
        prefs.edit().putBoolean("app_lock", enabled).apply();
    }

    public boolean hideInRecents() {
        return prefs.getBoolean("hide_recents", false);
    }

    public void setHideInRecents(boolean hide) {
        prefs.edit().putBoolean("hide_recents", hide).apply();
    }

    /** PIN stocké en empreinte salée SHA-256, jamais en clair. */
    public boolean hasPin() {
        return prefs.contains("pin_hash");
    }

    public void setPin(String pin) {
        String salt = String.valueOf(System.nanoTime())
                + android.os.Build.FINGERPRINT.hashCode();
        prefs.edit()
                .putString("pin_salt", salt)
                .putString("pin_hash", hashPin(salt, pin))
                .apply();
    }

    public boolean checkPin(String pin) {
        String salt = prefs.getString("pin_salt", "");
        String expected = prefs.getString("pin_hash", "");
        return !expected.isEmpty() && expected.equals(hashPin(salt, pin));
    }

    private static String hashPin(String salt, String pin) {
        try {
            java.security.MessageDigest digest =
                    java.security.MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest((salt + ":" + pin)
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : bytes) {
                sb.append(String.format(java.util.Locale.FRENCH, "%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    // ---- Analyse locale (IA) -------------------------------------------------
    public boolean aiEnabled() {
        return prefs.getBoolean("ai_enabled", false);
    }

    public void setAiEnabled(boolean enabled) {
        prefs.edit().putBoolean("ai_enabled", enabled).apply();
    }
}
