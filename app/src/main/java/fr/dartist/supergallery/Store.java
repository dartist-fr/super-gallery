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
    // Caches mémoire PARTAGÉS par toutes les instances (statiques) :
    // isFavorite() est appelé pour chaque cellule de la grille, il ne
    // doit pas recopier l'ensemble à chaque fois. Surtout, un cache par
    // instance rendait la liste Favoris périmée quand la visionneuse
    // (autre instance) retirait un favori : l'écran principal relisait
    // son ancienne copie. Un seul processus, un seul cache, verrouillé.
    private static final Object CACHE_LOCK = new Object();
    private static Set<String> favoritesCache = null;
    private static Set<String> pinnedCache = null;

    public Store(Context context) {
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ---- Favoris -------------------------------------------------------
    public Set<String> favorites() {
        synchronized (CACHE_LOCK) {
            if (favoritesCache == null) {
                favoritesCache = new HashSet<>(
                        prefs.getStringSet("favorites", new HashSet<String>()));
            }
            return new HashSet<>(favoritesCache);
        }
    }

    public boolean isFavorite(String uri) {
        synchronized (CACHE_LOCK) {
            if (favoritesCache == null) favorites();
            return favoritesCache.contains(uri);
        }
    }

    /** Bascule le favori, retourne le nouvel état. */
    public boolean toggleFavorite(String uri) {
        synchronized (CACHE_LOCK) {
            Set<String> favs = favorites();
            boolean now = FavoritesLogic.toggle(favs, uri);
            favoritesCache = new HashSet<>(favs);
            prefs.edit().putStringSet("favorites", favs).apply();
            return now;
        }
    }

    public void setFavorites(Set<String> uris, boolean favorite) {
        synchronized (CACHE_LOCK) {
            Set<String> favs = favorites();
            FavoritesLogic.apply(favs, uris, favorite);
            favoritesCache = new HashSet<>(favs);
            prefs.edit().putStringSet("favorites", favs).apply();
        }
    }

    public Set<String> pinnedAlbums() {
        synchronized (CACHE_LOCK) {
            if (pinnedCache == null) {
                pinnedCache = new HashSet<>(
                        prefs.getStringSet("pinned_albums", new HashSet<String>()));
            }
            return new HashSet<>(pinnedCache);
        }
    }

    public boolean isPinned(String bucketId) {
        synchronized (CACHE_LOCK) {
            if (pinnedCache == null) pinnedAlbums();
            return pinnedCache.contains(bucketId);
        }
    }

    public boolean togglePinned(String bucketId) {
        synchronized (CACHE_LOCK) {
            Set<String> pinned = pinnedAlbums();
            boolean now = FavoritesLogic.toggle(pinned, bucketId);
            pinnedCache = new HashSet<>(pinned);
            prefs.edit().putStringSet("pinned_albums", pinned).apply();
            return now;
        }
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
        int index = prefs.getInt("accent_index", 0);
        return index < 0 || index >= 12 ? 0 : index;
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
        int mode = prefs.getInt("sort_mode", MediaLogic.SORT_DATE);
        return mode < 0 || mode > 2 ? MediaLogic.SORT_DATE : mode;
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

    /** Vitesse du lecteur vidéo (index du cycle, 0.7.12). */
    public int videoSpeedIndex() {
        return prefs.getInt("video_speed_index", 1);
    }

    public void setVideoSpeedIndex(int index) {
        prefs.edit().putInt("video_speed_index", index).apply();
    }

    /** Son coupé dans le lecteur vidéo (0.7.12). */
    public boolean muteVideo() {
        return prefs.getBoolean("mute_video", false);
    }

    public void setMuteVideo(boolean muted) {
        prefs.edit().putBoolean("mute_video", muted).apply();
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
        int mode = prefs.getInt("album_sort", 1); // nombre, comme la référence
        return mode < 0 || mode > 2 ? 1 : mode;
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
        int filter = prefs.getInt("media_filter", 0);
        return filter < 0 || filter > 2 ? 0 : filter;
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

    /** Périmètre swipe & clean mémorisé (0.6.6) : voir CleanLogic.SCOPE_*. */
    public int cleanScope() {
        return CleanLogic.normalizeScope(prefs.getInt("clean_scope", 0));
    }

    public void setCleanScope(int scope) {
        prefs.edit().putInt("clean_scope", CleanLogic.normalizeScope(scope)).apply();
    }

    // ---- Reprise de position vidéo --------------------------------------
    private static String videoKey(String uri) {
        // hashCode() seul entre en collision entre vidéos différentes.
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(uri.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder("vpos_");
            for (int i = 0; i < 12; i++) {
                sb.append(String.format(java.util.Locale.FRENCH, "%02x", digest[i]));
            }
            return sb.toString();
        } catch (Exception e) {
            return "vpos_" + uri.hashCode();
        }
    }

    public long videoPosition(String uri) {
        long pos = prefs.getLong(videoKey(uri), 0L);
        if (pos == 0L) pos = prefs.getLong("vpos_" + uri.hashCode(), 0L);
        return pos;
    }

    public void setVideoPosition(String uri, long positionMs) {
        if (positionMs <= 0) {
            prefs.edit().remove(videoKey(uri))
                    .remove("vpos_" + uri.hashCode()).apply();
        } else {
            prefs.edit().putLong(videoKey(uri), positionMs).apply();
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

    public boolean deleteSound() {
        return prefs.getBoolean("delete_sound", true);
    }

    public void setDeleteSound(boolean enabled) {
        prefs.edit().putBoolean("delete_sound", enabled).apply();
    }

    /** Son des vidéos du swipe & clean (0.7.7), coupé par défaut. */
    public boolean swipeVideoSound() {
        return prefs.getBoolean("swipe_video_sound", false);
    }

    public void setSwipeVideoSound(boolean enabled) {
        prefs.edit().putBoolean("swipe_video_sound", enabled).apply();
    }

    /**
     * Pilule de salutation (0.7.9) : dernière variante montrée, pour
     * alterner à chaque ouverture sans répéter la précédente.
     */
    public int greetingLastVariant() {
        return prefs.getInt("greeting_last_variant", -1);
    }

    public void setGreetingLastVariant(int variant) {
        prefs.edit().putInt("greeting_last_variant", variant).apply();
    }

    /**
     * Cache salutation, rempli uniquement quand la bibliothèque
     * complète est déjà chargée (aucun scan au démarrage) : nombre
     * total réel à ce moment-là et souvenirs du jour et du
     * lendemain (fenêtre ±3 jours), datés en yyyyMMdd pour ne
     * jamais afficher un compteur d'un autre jour.
     */
    public long greetingTotalCount() {
        return prefs.getLong("greeting_total_count", 0L);
    }

    public int greetingMemoriesCount(int dayStamp) {
        if (prefs.getInt("greeting_memories_day", 0) == dayStamp) {
            return prefs.getInt("greeting_memories_count", 0);
        }
        if (prefs.getInt("greeting_memories_next_day", 0) == dayStamp) {
            return prefs.getInt("greeting_memories_next_count", 0);
        }
        return 0;
    }

    public void setGreetingCache(long totalCount,
                                 int dayStamp, int memoriesCount,
                                 int nextDayStamp, int nextMemoriesCount) {
        prefs.edit()
                .putLong("greeting_total_count", Math.max(0L, totalCount))
                .putInt("greeting_memories_day", dayStamp)
                .putInt("greeting_memories_count",
                        Math.max(0, memoriesCount))
                .putInt("greeting_memories_next_day", nextDayStamp)
                .putInt("greeting_memories_next_count",
                        Math.max(0, nextMemoriesCount))
                .apply();
    }

    public long backgroundAt() {
        return prefs.getLong("background_at", 0L);
    }

    public void setBackgroundAt(long when) {
        prefs.edit().putLong("background_at", when).apply();
    }

    /** Délai restant avant nouvel essai PIN, 0 si libre. */
    public long pinLockRemainingMs() {
        return Math.max(0L, prefs.getLong("pin_locked_until", 0L)
                - System.currentTimeMillis());
    }

    public void recordPinFailure() {
        int failures = prefs.getInt("pin_failures", 0) + 1;
        long delay = failures >= 8 ? 300_000L
                : failures >= 5 ? 60_000L
                : failures >= 3 ? 15_000L : 0L;
        prefs.edit().putInt("pin_failures", failures)
                .putLong("pin_locked_until",
                        delay == 0 ? 0L : System.currentTimeMillis() + delay)
                .commit();
    }

    public void recordPinSuccess() {
        prefs.edit().remove("pin_failures").remove("pin_locked_until").commit();
    }

    public boolean hideInRecents() {
        return prefs.getBoolean("hide_recents", false);
    }

    public void setHideInRecents(boolean hide) {
        prefs.edit().putBoolean("hide_recents", hide).apply();
    }

    /**
     * PIN jamais en clair : PBKDF2-HMAC-SHA256 (60 000 itérations),
     * sel aléatoire SecureRandom. L'ancien format (SHA-256 salé simple)
     * reste vérifiable et est migré au premier déverrouillage réussi.
     */
    private static final int PIN_ITERATIONS = 60_000;

    public boolean hasPin() {
        return prefs.contains("pin_hash");
    }

    public void setPin(String pin) {
        byte[] salt = new byte[16];
        new java.security.SecureRandom().nextBytes(salt);
        String saltHex = toHex(salt);
        String hash = pbkdf2Hex(pin, salt, PIN_ITERATIONS);
        if (hash.length() != 64) return; // ne jamais stocker un hash vide
        prefs.edit()
                .putString("pin_salt", saltHex)
                .putString("pin_hash", "pbkdf2$" + PIN_ITERATIONS + "$" + hash)
                .commit();
    }

    public boolean checkPin(String pin) {
        if (pin == null) return false;
        String salt = prefs.getString("pin_salt", "");
        String expected = prefs.getString("pin_hash", "");
        if (expected.isEmpty()) return false;
        if (expected.startsWith("pbkdf2$")) {
            String[] parts = expected.split("\\$");
            if (parts.length != 3) return false;
            int iterations;
            try {
                iterations = Integer.parseInt(parts[1]);
            } catch (NumberFormatException e) {
                return false;
            }
            if (iterations < 10_000 || iterations > 1_000_000
                    || parts[2].length() != 64) return false;
            String actual = pbkdf2Hex(pin, fromHex(salt), iterations);
            return constantTimeEquals(parts[2], actual);
        }
        // Ancien format : vérification puis migration silencieuse.
        boolean ok = constantTimeEquals(expected, hashPin(salt, pin));
        if (ok) setPin(pin);
        return ok;
    }

    private static String pbkdf2Hex(String pin, byte[] salt, int iterations) {
        try {
            javax.crypto.spec.PBEKeySpec spec = new javax.crypto.spec.PBEKeySpec(
                    pin.toCharArray(), salt, iterations, 256);
            byte[] hash = javax.crypto.SecretKeyFactory
                    .getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec).getEncoded();
            spec.clearPassword();
            return toHex(hash);
        } catch (Exception e) {
            return "";
        }
    }

    private static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) return false;
        return java.security.MessageDigest.isEqual(
                a.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                b.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) {
            sb.append(String.format(java.util.Locale.FRENCH, "%02x", b));
        }
        return sb.toString();
    }

    private static byte[] fromHex(String hex) {
        if (hex == null || hex.length() % 2 != 0) return new byte[0];
        byte[] out = new byte[hex.length() / 2];
        for (int i = 0; i < out.length; i++) {
            int hi = Character.digit(hex.charAt(i * 2), 16);
            int lo = Character.digit(hex.charAt(i * 2 + 1), 16);
            if (hi < 0 || lo < 0) return new byte[0];
            out[i] = (byte) ((hi << 4) | lo);
        }
        return out;
    }

    private static String hashPin(String salt, String pin) {
        try {
            java.security.MessageDigest digest =
                    java.security.MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest((salt + ":" + pin)
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return toHex(bytes);
        } catch (Exception e) {
            return "";
        }
    }

    // ---- Schéma 3x3 du coffre (hash salé, jamais en clair) -------------
    public boolean hasPattern() { return prefs.contains("pattern_hash"); }
    public boolean setPattern(java.util.List<Integer> normalized) {
        byte[] salt = new byte[16];
        new java.security.SecureRandom().nextBytes(salt);
        String hash = VaultCryptoLogic.hashPattern(normalized, salt);
        if (hash == null) return false;
        prefs.edit().putString("pattern_salt", toHex(salt))
                .putString("pattern_hash", hash).commit();
        return true;
    }
    public boolean checkPattern(java.util.List<Integer> normalized) {
        return VaultCryptoLogic.verifyPattern(normalized,
                prefs.getString("pattern_salt", ""),
                prefs.getString("pattern_hash", ""));
    }
    public void clearPattern() {
        prefs.edit().remove("pattern_salt").remove("pattern_hash").apply();
    }

    // ---- Analyse locale (IA) -------------------------------------------------
    // ---- Lieux (0.5.0, opt-in) -----------------------------------------
    public boolean placesEnabled() {
        return prefs.getBoolean("places_enabled", false);
    }
    public void setPlacesEnabled(boolean enabled) {
        prefs.edit().putBoolean("places_enabled", enabled).apply();
    }
    public Map<String, String> placeNames() {
        Map<String, String> map = new HashMap<>();
        String raw = prefs.getString("place_names", "");
        if (raw != null && !raw.isEmpty()) {
            for (String line : raw.split("\n")) {
                int tab = line.indexOf('\t');
                if (tab > 0) map.put(line.substring(0, tab), line.substring(tab + 1));
            }
        }
        return map;
    }
    public void setPlaceName(String key, String name) {
        Map<String, String> map = placeNames();
        if (name == null || name.trim().isEmpty()) map.remove(key);
        else map.put(key, name.trim());
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : map.entrySet()) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(e.getKey()).append('\t').append(e.getValue());
        }
        prefs.edit().putString("place_names", sb.toString()).apply();
    }

    public boolean aiEnabled() {
        return prefs.getBoolean("ai_enabled", false);
    }

    public void setAiEnabled(boolean enabled) {
        prefs.edit().putBoolean("ai_enabled", enabled).apply();
    }
}
