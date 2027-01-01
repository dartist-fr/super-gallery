package fr.dartist.supergallery;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Logique pure de la refonte 0.2.0 : regroupement par jour, mois,
 * sélections rapides du Super Delete, candidats doublons et similaires.
 * Aucune dépendance Android : testée dans tests/.
 */
public final class CleanLogic {

    private CleanLogic() {
    }

    public static final String[] WEEKDAYS_FR = {
            "dimanche", "lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi"
    };
    public static final String[] MONTHS_FR = {
            "janvier", "février", "mars", "avril", "mai", "juin",
            "juillet", "août", "septembre", "octobre", "novembre", "décembre"
    };

    // Seuils des sélections rapides (affichés tels quels, compteurs réels).
    public static final long BIG_VIDEO_BYTES = 25L * 1024 * 1024;
    public static final long BIG_PHOTO_BYTES = 8L * 1024 * 1024;

    // ---- Regroupement par jour -------------------------------------------
    public static final class DayGroup {
        public final String title;    // « Aujourd'hui », « Hier », « 28 décembre 2026 »
        public final String weekday;  // « mercredi »
        public final List<MediaItem> items = new ArrayList<>();

        DayGroup(String title, String weekday) {
            this.title = title;
            this.weekday = weekday;
        }
    }

    private static Calendar calOf(long millis) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(millis);
        return cal;
    }

    private static long dayStart(long millis) {
        Calendar cal = calOf(millis);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    /** Titre d'en-tête de jour, comme « Aujourd'hui mercredi ». */
    public static DayGroup headerFor(long dateMillis, long nowMillis) {
        Calendar cal = calOf(dateMillis);
        String weekday = WEEKDAYS_FR[cal.get(Calendar.DAY_OF_WEEK) - 1];
        long day = dayStart(dateMillis);
        long today = dayStart(nowMillis);
        String title;
        if (day == today) {
            title = "Aujourd'hui";
        } else if (day == dayStart(today - 12L * 3600 * 1000)) {
            title = "Hier";
        } else {
            title = cal.get(Calendar.DAY_OF_MONTH) + " "
                    + MONTHS_FR[cal.get(Calendar.MONTH)] + " "
                    + cal.get(Calendar.YEAR);
        }
        return new DayGroup(title, weekday);
    }

    /** Regroupe une liste déjà triée par date décroissante, par jour. */
    public static List<DayGroup> groupByDay(List<MediaItem> items, long nowMillis) {
        List<DayGroup> groups = new ArrayList<>();
        // Fusion par jour même si la liste n'est pas parfaitement triée
        // (date de prise de vue vs date de modification MediaStore) :
        // jamais deux en-têtes pour le même jour.
        Map<Long, DayGroup> byDay = new LinkedHashMap<>();
        DayGroup current = null;
        long currentDay = Long.MIN_VALUE;
        long nextDay = Long.MIN_VALUE;
        for (MediaItem item : items) {
            if (current == null || item.dateMillis < currentDay
                    || item.dateMillis >= nextDay) {
                currentDay = dayStart(item.dateMillis);
                Calendar cal = calOf(currentDay);
                cal.add(Calendar.DAY_OF_MONTH, 1);
                nextDay = cal.getTimeInMillis();
                current = byDay.get(currentDay);
                if (current == null) {
                    current = headerFor(item.dateMillis, nowMillis);
                    byDay.put(currentDay, current);
                    groups.add(current);
                }
            }
            current.items.add(item);
        }
        return groups;
    }

    // ---- Mois (Super Delete) ----------------------------------------------
    public static final class MonthGroup {
        public final int year;
        public final int month; // 0-11
        public final String label; // « décembre » ou « décembre 2025 »
        public int count;
        public long totalBytes;
        public String coverUri;
        /** Médias du mois, remplis en un seul passage par monthsOf(). */
        public final List<MediaItem> items = new ArrayList<>();

        MonthGroup(int year, int month, String label) {
            this.year = year;
            this.month = month;
            this.label = label;
        }
    }

    /** Mois présents dans la galerie, du plus récent au plus ancien. */
    public static List<MonthGroup> monthsOf(List<MediaItem> items, long nowMillis) {
        int currentYear = calOf(nowMillis).get(Calendar.YEAR);
        Map<String, MonthGroup> map = new LinkedHashMap<>();
        List<MediaItem> sorted = new ArrayList<>(items);
        Collections.sort(sorted, (a, b) -> Long.compare(b.dateMillis, a.dateMillis));
        for (MediaItem item : sorted) {
            Calendar cal = calOf(item.dateMillis);
            int year = cal.get(Calendar.YEAR);
            int month = cal.get(Calendar.MONTH);
            String key = year + "-" + month;
            MonthGroup group = map.get(key);
            if (group == null) {
                String label = MONTHS_FR[month]
                        + (year == currentYear ? "" : " " + year);
                group = new MonthGroup(year, month, label);
                group.coverUri = item.uri;
                map.put(key, group);
            }
            group.count++;
            group.totalBytes += Math.max(0, item.sizeBytes);
            group.items.add(item);
        }
        return new ArrayList<>(map.values());
    }

    public static List<MediaItem> itemsOfMonth(List<MediaItem> items, int year, int month) {
        // Bornes du mois calculées une fois, comparaison d'entiers ensuite.
        Calendar cal = Calendar.getInstance();
        cal.clear();
        cal.set(year, month, 1);
        long start = cal.getTimeInMillis();
        cal.add(Calendar.MONTH, 1);
        long end = cal.getTimeInMillis();
        List<MediaItem> out = new ArrayList<>();
        for (MediaItem item : items) {
            if (item.dateMillis >= start && item.dateMillis < end) {
                out.add(item);
            }
        }
        Collections.sort(out, (a, b) -> Long.compare(b.dateMillis, a.dateMillis));
        return out;
    }

    // ---- Sélections rapides -------------------------------------------------
    public static final int PICK_LAST7 = 0;
    public static final int PICK_SCREENSHOTS = 1;
    public static final int PICK_BIG_VIDEOS = 2;
    public static final int PICK_WHATSAPP = 3;
    public static final int PICK_BIG_PHOTOS = 4;

    // ---- Périmètre du swipe & clean (0.6.6) -------------------------------
    public static final int SCOPE_ALL = 0;
    public static final int SCOPE_PHOTOS = 1;
    public static final int SCOPE_SCREENSHOTS = 2;
    public static final int SCOPE_VIDEOS = 3;

    public static int normalizeScope(int scope) {
        return scope < SCOPE_ALL || scope > SCOPE_VIDEOS ? SCOPE_ALL : scope;
    }

    public static String scopeLabel(int scope) {
        switch (normalizeScope(scope)) {
            case SCOPE_PHOTOS: return "Photos";
            case SCOPE_SCREENSHOTS: return "Captures d'écran";
            case SCOPE_VIDEOS: return "Vidéos";
            default: return "Tout confondu";
        }
    }

    public static String scopeEmptyMessage(int scope) {
        switch (normalizeScope(scope)) {
            case SCOPE_PHOTOS: return "Aucune photo à trier dans ce périmètre.";
            case SCOPE_SCREENSHOTS:
                return "Aucune capture d'écran à trier dans ce périmètre.";
            case SCOPE_VIDEOS: return "Aucune vidéo à trier dans ce périmètre.";
            default: return "Tout est trié, bravo !";
        }
    }

    /**
     * Capture d'écran : dossier/album Screenshots (Pictures/Screenshots,
     * DCIM/Screenshots), nom Screenshot_* / Capture*, ou — en complément
     * prudent — dimensions exactes de l'écran du téléphone pour une image
     * qui ne vient pas de l'appareil photo (ni dossier Camera, ni nom
     * IMG_/PXL_/DSC_ d'appareil). Une photo d'appareil aux dimensions de
     * l'écran n'est donc pas une capture.
     */
    public static boolean isScreenshot(MediaItem item, int screenW, int screenH) {
        if (item.isVideo) return false;
        String path = MediaLogic.normalize(
                (item.relativePath == null ? "" : item.relativePath)
                        + " " + item.bucketName);
        String name = MediaLogic.normalize(item.name);
        if (path.contains("screenshot") || path.contains("captures d ecran")
                || path.contains("captures")) return true;
        if (name.startsWith("screenshot") || name.startsWith("capture")
                || name.contains("screenshot_")
                || name.contains("screenshot-")) return true;
        boolean cameraLike = path.contains("dcim/camera")
                || path.contains("dcim") && path.contains("camera")
                || name.startsWith("img_") || name.startsWith("img-")
                || name.startsWith("pxl_") || name.startsWith("dsc_")
                || name.startsWith("dscn") || name.startsWith("mvimg");
        if (cameraLike) return false;
        return screenW > 0 && screenH > 0
                && ((item.width == screenW && item.height == screenH)
                        || (item.width == screenH && item.height == screenW));
    }

    public static boolean isScreenshot(MediaItem item) {
        return isScreenshot(item, 0, 0);
    }

    public static boolean inScope(MediaItem item, int scope,
                                  int screenW, int screenH) {
        switch (normalizeScope(scope)) {
            case SCOPE_PHOTOS:
                return !item.isVideo && !isScreenshot(item, screenW, screenH);
            case SCOPE_SCREENSHOTS:
                return isScreenshot(item, screenW, screenH);
            case SCOPE_VIDEOS:
                return item.isVideo;
            default:
                return true;
        }
    }

    public static List<MediaItem> filterScope(List<MediaItem> items, int scope,
                                              int screenW, int screenH) {
        List<MediaItem> out = new ArrayList<>();
        for (MediaItem item : items) {
            if (inScope(item, scope, screenW, screenH)) out.add(item);
        }
        return out;
    }

    /** Catégories intrinsèquement images : pas de session vidéos. */
    public static boolean scopeAllowsImages(int scope) {
        return normalizeScope(scope) != SCOPE_VIDEOS;
    }

    /** Photos floues : photos hors captures uniquement. */
    public static boolean scopeAllowsBlur(int scope) {
        int s = normalizeScope(scope);
        return s == SCOPE_ALL || s == SCOPE_PHOTOS;
    }

    public static boolean isWhatsApp(MediaItem item) {
        String hay = MediaLogic.normalize(item.bucketName + " "
                + (item.relativePath == null ? "" : item.relativePath));
        return hay.contains("whatsapp");
    }

    public static List<MediaItem> quickPick(List<MediaItem> items, int pick,
                                            long nowMillis) {
        return quickPick(items, pick, nowMillis, 0, 0);
    }

    public static List<MediaItem> quickPick(List<MediaItem> items, int pick,
                                            long nowMillis,
                                            int screenW, int screenH) {
        List<MediaItem> out = new ArrayList<>();
        long weekAgo = nowMillis - 7L * 24 * 3600 * 1000;
        for (MediaItem item : items) {
            boolean match;
            switch (pick) {
                case PICK_LAST7:
                    match = item.dateMillis >= weekAgo;
                    break;
                case PICK_SCREENSHOTS:
                    match = isScreenshot(item, screenW, screenH);
                    break;
                case PICK_BIG_VIDEOS:
                    match = item.isVideo && item.sizeBytes >= BIG_VIDEO_BYTES;
                    break;
                case PICK_WHATSAPP:
                    match = isWhatsApp(item);
                    break;
                case PICK_BIG_PHOTOS:
                    match = !item.isVideo && !isScreenshot(item, screenW, screenH)
                        && item.sizeBytes >= BIG_PHOTO_BYTES;
                    break;
                default:
                    match = false;
            }
            if (match) out.add(item);
        }
        Collections.sort(out, (a, b) -> Long.compare(b.dateMillis, a.dateMillis));
        return out;
    }

    public static long totalBytes(List<MediaItem> items) {
        long total = 0;
        for (MediaItem item : items) total += Math.max(0, item.sizeBytes);
        return total;
    }

    /** « 11 048 » avec espaces fines, comme sur les captures. */
    public static String formatCount(long count) {
        return String.format(Locale.FRENCH, "%,d", count)
                .replace('\u202f', ' ').replace('\u00a0', ' ');
    }

    // ---- Doublons exacts -----------------------------------------------------
    /**
     * Candidats doublons : même taille exacte (et taille > 0). L'empreinte
     * est ensuite calculée seulement sur ces candidats, jamais sur toute
     * la galerie.
     */
    public static List<List<MediaItem>> duplicateCandidates(List<MediaItem> items) {
        Map<Long, List<MediaItem>> bySize = new LinkedHashMap<>();
        for (MediaItem item : items) {
            if (item.sizeBytes <= 0) continue;
            List<MediaItem> group = bySize.get(item.sizeBytes);
            if (group == null) {
                group = new ArrayList<>();
                bySize.put(item.sizeBytes, group);
            }
            group.add(item);
        }
        List<List<MediaItem>> out = new ArrayList<>();
        for (List<MediaItem> group : bySize.values()) {
            if (group.size() > 1) out.add(group);
        }
        Collections.sort(out, (a, b) -> Long.compare(
                b.get(0).sizeBytes * (b.size() - 1),
                a.get(0).sizeBytes * (a.size() - 1)));
        return out;
    }

    public interface HashFunction {
        /** Empreinte du média, ou null si illisible. */
        String hashOf(MediaItem item);
    }

    /** Regroupe par empreinte ; ne garde que les groupes de 2 et plus. */
    public static List<List<MediaItem>> groupByHash(List<MediaItem> candidates,
                                                    HashFunction hashFunction) {
        Map<String, List<MediaItem>> byHash = new LinkedHashMap<>();
        for (MediaItem item : candidates) {
            String hash = hashFunction.hashOf(item);
            if (hash == null) continue;
            List<MediaItem> group = byHash.get(hash);
            if (group == null) {
                group = new ArrayList<>();
                byHash.put(hash, group);
            }
            group.add(item);
        }
        List<List<MediaItem>> out = new ArrayList<>();
        for (List<MediaItem> group : byHash.values()) {
            if (group.size() > 1) {
                Collections.sort(group,
                        (a, b) -> Long.compare(a.dateMillis, b.dateMillis));
                out.add(group);
            }
        }
        Collections.sort(out, (a, b) -> Long.compare(
                b.get(0).sizeBytes * (b.size() - 1),
                a.get(0).sizeBytes * (a.size() - 1)));
        return out;
    }

    // ---- Similaires (rafales) --------------------------------------------------
    /**
     * Photos similaires au sens simple et honnête : mêmes dimensions,
     * prises à moins d'une minute d'écart (rafales), tailles proches.
     * Aucune analyse d'image : c'est dit dans l'interface.
     */
    public static List<List<MediaItem>> similarGroups(List<MediaItem> items) {
        List<MediaItem> photos = new ArrayList<>();
        for (MediaItem item : items) {
            if (!item.isVideo && item.width > 0 && item.height > 0) photos.add(item);
        }
        Collections.sort(photos, Comparator.comparingLong(a -> a.dateMillis));
        List<List<MediaItem>> out = new ArrayList<>();
        List<MediaItem> chain = new ArrayList<>();
        for (MediaItem item : photos) {
            if (!chain.isEmpty()) {
                MediaItem prev = chain.get(chain.size() - 1);
                boolean sameDims = prev.width == item.width && prev.height == item.height;
                boolean closeTime = item.dateMillis - prev.dateMillis <= 60_000L;
                boolean closeSize = prev.sizeBytes > 0 && item.sizeBytes > 0
                        && Math.max(prev.sizeBytes, item.sizeBytes)
                        <= Math.min(prev.sizeBytes, item.sizeBytes) * 8 / 5;
                if (!(sameDims && closeTime && closeSize)) {
                    if (chain.size() > 1) out.add(chain);
                    chain = new ArrayList<>();
                }
            }
            chain.add(item);
        }
        if (chain.size() > 1) out.add(chain);
        Collections.sort(out, (a, b) -> Long.compare(
                b.get(b.size() - 1).dateMillis, a.get(a.size() - 1).dateMillis));
        return out;
    }

    // ---- Sélection des copies en trop (0.7.6) ------------------------------
    public static final int GROUP_NONE = 0;
    public static final int GROUP_PARTIAL = 1;
    public static final int GROUP_ALL = 2;

    /** État visible d'un groupe : rien, une partie, ou tout sélectionné. */
    public static int groupSelectionState(int selected, int eligible) {
        if (eligible <= 0 || selected <= 0) return GROUP_NONE;
        return selected >= eligible ? GROUP_ALL : GROUP_PARTIAL;
    }

    /** Bascule une copie : retourne true si elle est maintenant sélectionnée. */
    public static boolean toggleOne(Set<String> reviewUris, String uri) {
        if (reviewUris.contains(uri)) {
            reviewUris.remove(uri);
            return false;
        }
        reviewUris.add(uri);
        return true;
    }

    /**
     * Bascule tout un groupe : si toutes les copies éligibles sont déjà
     * sélectionnées, les retire toutes ; sinon ajoute celles qui manquent.
     * Retourne true si le groupe est maintenant entièrement sélectionné.
     */
    public static boolean toggleGroup(Set<String> reviewUris,
                                      List<String> eligibleUris) {
        int selected = 0;
        for (String uri : eligibleUris) {
            if (reviewUris.contains(uri)) selected++;
        }
        if (groupSelectionState(selected, eligibleUris.size()) == GROUP_ALL) {
            reviewUris.removeAll(eligibleUris);
            return false;
        }
        reviewUris.addAll(eligibleUris);
        return !eligibleUris.isEmpty();
    }
}
