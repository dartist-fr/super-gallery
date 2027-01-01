package fr.dartist.supergallery;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

/**
 * Souvenirs et lieux : logique pure, aucune dépendance Android,
 * testable sur JVM ordinaire (comme MediaLogic / CleanLogic).
 * Compatible Java 8 (build.sh compile en -source 8).
 *
 * Souvenirs : même jour calendaire il y a 1, 2 et 3 ans, avec une
 * fenêtre de ±3 jours par défaut. La fenêtre est dite dans le
 * libellé (« autour du … »), jamais présentée comme le jour exact.
 * 29 février : l'anniversaire les années non bissextiles est le
 * 28 février (dernier jour du mois), et la fenêtre couvre le 29
 * quand il existe dans l'année visée.
 *
 * Lieux : regroupement de coordonnées EXIF déjà lues (cette classe
 * ne lit rien) par distance à une ancre : un point rejoint le lieu
 * dont l'ancre — le média le plus ancien du lieu — est la plus
 * proche, à DEFAULT_RADIUS_METERS près. Comparer à l'ancre plutôt
 * qu'au centre évite l'effet de chaîne (un lieu qui dérive de
 * proche en proche à travers une ville) et borne le diamètre d'un
 * lieu à environ 2 × le rayon. Le nom affiché vient de la ville
 * GeoNames embarquée la plus proche (hors ligne, voir CityNames) ;
 * les coordonnées arrondies restent en secondaire.
 */
public final class MemoriesLogic {

    private MemoriesLogic() {
    }

    public static final int DEFAULT_YEARS_BACK = 3;
    /** Fenêtre souvenir par défaut : jour anniversaire ± 3 jours. */
    public static final int DEFAULT_WINDOW_DAYS = 3;
    public static final int MAX_WINDOW_DAYS = 15;
    /** Rayon d'un lieu par défaut : 1 km autour de son ancre. */
    public static final double DEFAULT_RADIUS_METERS = 1000.0;

    private static final double EARTH_RADIUS_METERS = 6371008.8;

    // Textes d'honnêteté prêts à afficher tels quels dans l'écran
    // Recherche (même esprit que le texte Nature/animaux existant).
    public static final String MEMORIES_HONESTY =
            "Souvenirs d'après la date enregistrée de chaque média "
                    + "(date de prise de vue quand elle existe, sinon date "
                    + "de modification) : un fichier reçu ou retouché peut "
                    + "donc apparaître à une date qui n'est pas celle de "
                    + "la prise de vue.";
    public static final String PLACES_HONESTY =
            "Lieux d'après les coordonnées GPS enregistrées dans les "
                    + "photos, regroupées à 1 km près sur ce téléphone. "
                    + "Le nom est celui de la ville GeoNames embarquée "
                    + "la plus proche (base hors ligne, aucun service "
                    + "de cartographie interrogé, rien ne quitte "
                    + "l'appareil). Les "
                    + "photos sans GPS et les vidéos n'ont pas de lieu.";
    public static final String OCR_HONESTY =
            "Le texte des captures d'écran est recherchable depuis "
                    + "Captures éphémères (OCR ML Kit sur l'appareil, "
                    + "modèle téléchargé une fois par Google Play "
                    + "services, rien n'est envoyé). Pour les autres "
                    + "photos, la recherche couvre le nom, l'album, la "
                    + "date et les catégories locales ; Google Lens "
                    + "reste disponible depuis la visionneuse, à "
                    + "votre demande.";

    // ---- Souvenirs -------------------------------------------------------

    public static final class MemoryGroup {
        public final int yearsAgo;
        /** Début du jour anniversaire (fuseau de l'appelant). */
        public final long targetDayStartMillis;
        public final int windowDays;
        /** Triés : jour exact d'abord, puis écart croissant, puis récents. */
        public final List<MediaItem> items;
        /** Nombre d'éléments pris le jour anniversaire même. */
        public final int exactCount;
        /** Photo du jour exact si possible, sinon premier élément. */
        public final String coverUri;

        MemoryGroup(int yearsAgo, long targetDayStartMillis, int windowDays,
                    List<MediaItem> items, int exactCount, String coverUri) {
            this.yearsAgo = yearsAgo;
            this.targetDayStartMillis = targetDayStartMillis;
            this.windowDays = windowDays;
            this.items = items;
            this.exactCount = exactCount;
            this.coverUri = coverUri;
        }

        /** « Il y a 1 an », « Il y a 2 ans »… */
        public String label() {
            return yearsAgo == 1 ? "Il y a 1 an" : "Il y a " + yearsAgo + " ans";
        }

        /** « 1er janvier 2026 » (jour anniversaire). */
        public String dateLabel(TimeZone timeZone) {
            Calendar cal = Calendar.getInstance(timeZone);
            cal.setTimeInMillis(targetDayStartMillis);
            int day = cal.get(Calendar.DAY_OF_MONTH);
            return (day == 1 ? "1er" : String.valueOf(day)) + " "
                    + CleanLogic.MONTHS_FR[cal.get(Calendar.MONTH)] + " "
                    + cal.get(Calendar.YEAR);
        }

        /**
         * « 12 éléments · 1er janvier 2026 » si tout est du jour même,
         * sinon « 12 éléments · autour du 1er janvier 2026
         * (±3 jours, dont 4 le jour même) ».
         */
        public String subtitle(TimeZone timeZone) {
            String count = items.size() + (items.size() > 1
                    ? " éléments" : " élément");
            if (windowDays == 0 || exactCount == items.size()) {
                return count + " · " + dateLabel(timeZone);
            }
            // Libellé court (0.7.1) : l'ancien « autour du … (±3
            // jours, dont N le jour même) » débordait des cartes.
            String exact = exactCount == 0
                    ? ", aucun le jour même"
                    : exactCount == 1 ? ", 1 le jour même"
                    : ", " + exactCount + " le jour même";
            return count + " · ±" + windowDays + " jours autour du "
                    + dateLabel(timeZone) + exact;
        }
    }

    public static List<MemoryGroup> memories(List<MediaItem> items, long nowMillis) {
        return memories(items, nowMillis, TimeZone.getDefault(),
                DEFAULT_YEARS_BACK, DEFAULT_WINDOW_DAYS);
    }

    /**
     * Groupes de souvenirs non vides, de 1 an à yearsBack ans.
     * Ignore corbeille, dates invalides (<= 0) et doublons d'URI.
     * L'appelant filtre avant s'il veut exclure les captures d'écran
     * (CleanLogic.isScreenshot) ou appliquer le filtre photo/vidéo.
     */
    public static List<MemoryGroup> memories(List<MediaItem> items, long nowMillis,
                                             TimeZone timeZone, int yearsBack,
                                             int windowDays) {
        List<MemoryGroup> out = new ArrayList<>();
        if (items == null || yearsBack <= 0) return out;
        int window = Math.max(0, Math.min(MAX_WINDOW_DAYS, windowDays));
        List<MediaItem> clean = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (MediaItem item : items) {
            if (item == null || item.isTrashed || item.dateMillis <= 0) continue;
            if (seen.add(item.uri)) clean.add(item);
        }
        for (int yearsAgo = 1; yearsAgo <= yearsBack; yearsAgo++) {
            long target = anniversaryDayStart(nowMillis, yearsAgo, timeZone);
            Calendar cal = Calendar.getInstance(timeZone);
            cal.setTimeInMillis(target);
            cal.add(Calendar.DAY_OF_MONTH, -window);
            long start = cal.getTimeInMillis();
            cal.setTimeInMillis(target);
            cal.add(Calendar.DAY_OF_MONTH, window + 1);
            long endExclusive = cal.getTimeInMillis();

            List<MediaItem> group = new ArrayList<>();
            final Map<String, Integer> offsetByUri = new HashMap<>();
            int exact = 0;
            for (MediaItem item : clean) {
                if (item.dateMillis < start || item.dateMillis >= endExclusive) {
                    continue;
                }
                int offset = dayOffset(item.dateMillis, target, timeZone);
                offsetByUri.put(item.uri, offset);
                if (offset == 0) exact++;
                group.add(item);
            }
            if (group.isEmpty()) continue;
            Collections.sort(group, new Comparator<MediaItem>() {
                @Override
                public int compare(MediaItem a, MediaItem b) {
                    int byOffset = Integer.compare(
                            Math.abs(offsetByUri.get(a.uri)),
                            Math.abs(offsetByUri.get(b.uri)));
                    if (byOffset != 0) return byOffset;
                    int byDate = Long.compare(b.dateMillis, a.dateMillis);
                    return byDate != 0 ? byDate : a.uri.compareTo(b.uri);
                }
            });
            out.add(new MemoryGroup(yearsAgo, target, window, group, exact,
                    coverOf(group, offsetByUri)));
        }
        return out;
    }

    /** Début du jour anniversaire, 29 février ramené au 28 si besoin. */
    public static long anniversaryDayStart(long nowMillis, int yearsAgo,
                                           TimeZone timeZone) {
        Calendar cal = Calendar.getInstance(timeZone);
        cal.setTimeInMillis(nowMillis);
        int month = cal.get(Calendar.MONTH);
        int day = cal.get(Calendar.DAY_OF_MONTH);
        int year = cal.get(Calendar.YEAR) - yearsAgo;
        cal.clear();
        cal.set(year, month, 1);
        int clampedDay = Math.min(day, cal.getActualMaximum(Calendar.DAY_OF_MONTH));
        cal.set(Calendar.DAY_OF_MONTH, clampedDay);
        return cal.getTimeInMillis();
    }

    /** Écart en jours calendaires entre un média et le jour visé. */
    public static int dayOffset(long dateMillis, long targetDayStartMillis,
                                TimeZone timeZone) {
        long itemDay = dayStart(dateMillis, timeZone);
        // Arrondi : un jour de changement d'heure dure 23 ou 25 h.
        return (int) Math.round((itemDay - targetDayStartMillis) / 86400000.0);
    }

    private static long dayStart(long millis, TimeZone timeZone) {
        Calendar cal = Calendar.getInstance(timeZone);
        cal.setTimeInMillis(millis);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    private static String coverOf(List<MediaItem> sorted,
                                  Map<String, Integer> offsetByUri) {
        // Photo du jour exact d'abord, sinon photo la plus proche du
        // jour, sinon premier élément (vidéo) : jamais de couverture
        // qui prétend être du jour même si elle ne l'est pas, le
        // sous-titre donne l'écart réel.
        MediaItem bestPhoto = null;
        for (MediaItem item : sorted) {
            if (item.isVideo) continue;
            if (offsetByUri.get(item.uri) == 0) return item.uri;
            if (bestPhoto == null) bestPhoto = item;
        }
        return bestPhoto != null ? bestPhoto.uri : sorted.get(0).uri;
    }

    public static int totalMemories(List<MemoryGroup> groups) {
        int total = 0;
        for (MemoryGroup group : groups) total += group.items.size();
        return total;
    }

    /** Recherche « souvenir », « il y a 1 an », « 1 an »… */
    public static boolean matchesMemoryQuery(MemoryGroup group, String query) {
        String q = MediaLogic.normalize(query == null ? "" : query.trim());
        if (q.isEmpty()) return false;
        if (q.contains("souvenir")) return true;
        return MediaLogic.normalize(group.label()).contains(q)
                || q.equals(group.yearsAgo + " an")
                || q.equals(group.yearsAgo + " ans");
    }

    // ---- Lieux -----------------------------------------------------------

    /** Un média et ses coordonnées EXIF déjà lues par l'appelant. */
    public static final class LocatedMedia {
        public final MediaItem item;
        public final double latitude;
        public final double longitude;

        public LocatedMedia(MediaItem item, double latitude, double longitude) {
            this.item = item;
            this.latitude = latitude;
            this.longitude = longitude;
        }

        public boolean hasValidGps() {
            return isValidCoordinate(latitude, longitude);
        }
    }

    public static final class PlaceGroup {
        /**
         * Identité stable tant que le média ancre (le plus ancien)
         * existe : « lieu:48.8566,2.3522 » (ancre arrondie à 4
         * décimales). Sert de clé de liste et de nom personnalisé.
         */
        public final String key;
        /** Centre moyen du lieu (affichage, libellé arrondi). */
        public final double centerLatitude;
        public final double centerLongitude;
        /** Coordonnées de l'ancre (média le plus ancien). */
        public final double anchorLatitude;
        public final double anchorLongitude;
        /** Triés par date décroissante, comme le reste de la galerie. */
        public final List<MediaItem> items;
        /** Plus grande distance d'un membre au centre, en mètres. */
        public final double radiusFromCenterMeters;
        public final long firstDateMillis;
        public final long lastDateMillis;
        /** Photo la plus récente, sinon élément le plus récent. */
        public final String coverUri;

        PlaceGroup(String key, double centerLatitude, double centerLongitude,
                   double anchorLatitude, double anchorLongitude,
                   List<MediaItem> items, double radiusFromCenterMeters,
                   long firstDateMillis, long lastDateMillis, String coverUri) {
            this.key = key;
            this.centerLatitude = centerLatitude;
            this.centerLongitude = centerLongitude;
            this.anchorLatitude = anchorLatitude;
            this.anchorLongitude = anchorLongitude;
            this.items = items;
            this.radiusFromCenterMeters = radiusFromCenterMeters;
            this.firstDateMillis = firstDateMillis;
            this.lastDateMillis = lastDateMillis;
            this.coverUri = coverUri;
        }

        /** Nom personnalisé s'il existe, sinon coordonnée honnête. */
        public String label(String customName) {
            return placeLabel(customName, centerLatitude, centerLongitude);
        }

        /** Nom personnalisé prioritaire, sinon ville la plus proche. */
        public String label(String customName, City nearest) {
            return placeLabel(customName, nearest,
                    centerLatitude, centerLongitude);
        }

        /** « 128 éléments · juin 2024 – décembre 2026 ». */
        public String subtitle(TimeZone timeZone) {
            String count = items.size() + (items.size() > 1
                    ? " éléments" : " élément");
            return count + " · " + periodLabel(timeZone);
        }

        public String periodLabel(TimeZone timeZone) {
            Calendar first = Calendar.getInstance(timeZone);
            first.setTimeInMillis(firstDateMillis);
            Calendar last = Calendar.getInstance(timeZone);
            last.setTimeInMillis(lastDateMillis);
            String firstLabel = CleanLogic.MONTHS_FR[first.get(Calendar.MONTH)]
                    + " " + first.get(Calendar.YEAR);
            String lastLabel = CleanLogic.MONTHS_FR[last.get(Calendar.MONTH)]
                    + " " + last.get(Calendar.YEAR);
            return firstLabel.equals(lastLabel)
                    ? firstLabel : firstLabel + " – " + lastLabel;
        }
    }

    /**
     * Coordonnée exploitable. (0, 0) est rejeté : c'est la valeur
     * des GPS masqués par Android 10+ sans ACCESS_MEDIA_LOCATION
     * (et un point en plein golfe de Guinée, jamais une photo).
     */
    public static boolean isValidCoordinate(double latitude, double longitude) {
        if (Double.isNaN(latitude) || Double.isNaN(longitude)
                || Double.isInfinite(latitude) || Double.isInfinite(longitude)) {
            return false;
        }
        if (latitude < -90.0 || latitude > 90.0
                || longitude < -180.0 || longitude > 180.0) return false;
        return latitude != 0.0 || longitude != 0.0;
    }

    /** Distance haversine, antimeridien géré (179,9 / -179,9 proches). */
    public static double distanceMeters(double lat1, double lon1,
                                        double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(normalizeLongitude(lon2 - lon1));
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * EARTH_RADIUS_METERS * Math.asin(Math.min(1.0, Math.sqrt(a)));
    }

    private static double normalizeLongitude(double longitude) {
        double lon = longitude;
        while (lon > 180.0) lon -= 360.0;
        while (lon <= -180.0) lon += 360.0;
        return lon;
    }

    /** Clé de cellule arrondie : « 48.86,2.35 » (2 décimales ≈ 1,1 km). */
    public static String roundedKey(double latitude, double longitude,
                                    int decimals) {
        int d = Math.max(0, Math.min(6, decimals));
        return formatRounded(latitude, d) + "," + formatRounded(longitude, d);
    }

    private static String formatRounded(double value, int decimals) {
        double factor = Math.pow(10, decimals);
        double rounded = Math.round(value * factor) / factor;
        if (rounded == 0.0) rounded = 0.0; // pas de « -0.00 »
        return String.format(Locale.US, "%." + decimals + "f", rounded);
    }

    /** « 48,85° N, 2,35° E » — précision ~1 km, comme le regroupement. */
    public static String coordinateLabel(double latitude, double longitude) {
        return String.format(Locale.FRENCH, "%.2f° %s, %.2f° %s",
                Math.abs(latitude), latitude < 0 ? "S" : "N",
                Math.abs(longitude), longitude < 0 ? "O" : "E");
    }

    public static String placeLabel(String customName, double latitude,
                                    double longitude) {
        return placeLabel(customName, null, latitude, longitude);
    }

    /**
     * Libellé d'un lieu : nom personnalisé d'abord, sinon ville la
     * plus proche (« Cannes » à moins de 5 km, « Près de
     * Carry-le-Rouet » au-delà), sinon coordonnée arrondie.
     */
    public static String placeLabel(String customName, City nearest,
                                    double latitude, double longitude) {
        if (customName != null && !customName.trim().isEmpty()) {
            return customName.trim();
        }
        if (nearest != null && nearest.name != null
                && !nearest.name.trim().isEmpty()) {
            String city = nearest.name.trim();
            double distance = distanceMeters(latitude, longitude,
                    nearest.latitude, nearest.longitude);
            if (distance <= 5000.0) return city;
            return startsWithVowel(city) ? "Près d'" + city
                    : "Près de " + city;
        }
        return "Lieu " + coordinateLabel(latitude, longitude);
    }

    private static boolean startsWithVowel(String name) {
        if (name.isEmpty()) return false;
        char c = Character.toLowerCase(name.charAt(0));
        return "aeiouyàâäéèêëîïôöùûüÿh".indexOf(c) >= 0;
    }

    /** Une ville de la base GeoNames embarquée (cities5000). */
    public static final class City {
        public final String name;
        public final double latitude;
        public final double longitude;
        public final String countryCode;

        public City(String name, double latitude, double longitude,
                    String countryCode) {
            this.name = name;
            this.latitude = latitude;
            this.longitude = longitude;
            this.countryCode = countryCode == null ? "" : countryCode;
        }
    }

    /** Ligne de l'asset compact « nom\tlat\tlon\tpays », ou null. */
    public static City parseCityLine(String line) {
        if (line == null) return null;
        String[] parts = line.split("\t", -1);
        if (parts.length < 3 || parts[0].trim().isEmpty()) return null;
        try {
            double lat = Double.parseDouble(parts[1]);
            double lon = Double.parseDouble(parts[2]);
            if (!isValidCoordinate(lat, lon)) return null;
            return new City(parts[0].trim(), lat, lon,
                    parts.length > 3 ? parts[3].trim() : "");
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Ville la plus proche (haversine). La liste doit être triée
     * par latitude croissante (asset généré ainsi) : recherche
     * dichotomique puis expansion jusqu'à ce que l'écart de
     * latitude seul dépasse la meilleure distance trouvée.
     */
    public static City nearestCity(List<City> citiesByLatitude,
                                   double latitude, double longitude) {
        if (citiesByLatitude == null || citiesByLatitude.isEmpty()
                || !isValidCoordinate(latitude, longitude)) return null;
        int lo = 0;
        int hi = citiesByLatitude.size();
        while (lo < hi) {
            int mid = (lo + hi) / 2;
            if (citiesByLatitude.get(mid).latitude < latitude) lo = mid + 1;
            else hi = mid;
        }
        City best = null;
        double bestDistance = Double.MAX_VALUE;
        int left = lo - 1;
        int right = lo;
        while (left >= 0 || right < citiesByLatitude.size()) {
            double leftGap = left >= 0
                    ? Math.abs(latitude - citiesByLatitude.get(left).latitude)
                    : Double.MAX_VALUE;
            double rightGap = right < citiesByLatitude.size()
                    ? Math.abs(citiesByLatitude.get(right).latitude - latitude)
                    : Double.MAX_VALUE;
            // 110 574 m par degré de latitude au minimum : au-delà,
            // aucune ville plus loin en latitude ne peut gagner.
            if (best != null && Math.min(leftGap, rightGap)
                    > bestDistance / 110574.0) break;
            City candidate = leftGap <= rightGap
                    ? citiesByLatitude.get(left--)
                    : citiesByLatitude.get(right++);
            double distance = distanceMeters(latitude, longitude,
                    candidate.latitude, candidate.longitude);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = candidate;
            }
        }
        return best;
    }

    /** Recherche « lieu », nom personnalisé ou coordonnée (48,85 / 48.85). */
    public static boolean matchesPlaceQuery(PlaceGroup group, String customName,
                                            String query) {
        return matchesPlaceQuery(group, customName, null, query);
    }

    /** Idem, plus le nom de la ville la plus proche. */
    public static boolean matchesPlaceQuery(PlaceGroup group, String customName,
                                            City nearest, String query) {
        String q = MediaLogic.normalize(query == null ? "" : query.trim());
        if (q.isEmpty()) return false;
        if (q.equals("lieu") || q.equals("lieux")) return true;
        String haystack = MediaLogic.normalize(
                group.label(customName, nearest) + " "
                        + (nearest == null ? "" : nearest.name + " ")
                        + coordinateLabel(group.centerLatitude,
                                group.centerLongitude));
        return haystack.contains(q) || haystack.contains(q.replace('.', ','));
    }

    public static int locatedCount(List<LocatedMedia> points) {
        int count = 0;
        for (LocatedMedia point : validUnique(points)) count++;
        return count;
    }

    public static int withoutGpsCount(List<LocatedMedia> points) {
        if (points == null) return 0;
        Set<String> seen = new HashSet<>();
        int count = 0;
        for (LocatedMedia point : points) {
            if (point == null || point.item == null) continue;
            if (seen.add(point.item.uri) && !point.hasValidGps()) count++;
        }
        return count;
    }

    private static List<LocatedMedia> validUnique(List<LocatedMedia> points) {
        List<LocatedMedia> out = new ArrayList<>();
        if (points == null) return out;
        Set<String> seen = new HashSet<>();
        for (LocatedMedia point : points) {
            if (point == null || point.item == null || point.item.isTrashed) {
                continue;
            }
            if (point.hasValidGps() && seen.add(point.item.uri)) out.add(point);
        }
        // Plus ancien d'abord : l'ancre d'un lieu ne bouge pas quand
        // de nouvelles photos arrivent, les lieux existants sont stables.
        Collections.sort(out, new Comparator<LocatedMedia>() {
            @Override
            public int compare(LocatedMedia a, LocatedMedia b) {
                int byDate = Long.compare(a.item.dateMillis, b.item.dateMillis);
                return byDate != 0 ? byDate : a.item.uri.compareTo(b.item.uri);
            }
        });
        return out;
    }

    private static final class PlaceBuilder {
        final double anchorLatitude;
        final double anchorLongitude;
        final List<LocatedMedia> members = new ArrayList<>();
        double sumLatitude;
        double sumSinLongitude;
        double sumCosLongitude;

        PlaceBuilder(LocatedMedia first) {
            anchorLatitude = first.latitude;
            anchorLongitude = first.longitude;
            add(first);
        }

        void add(LocatedMedia point) {
            members.add(point);
            sumLatitude += point.latitude;
            double lonRad = Math.toRadians(point.longitude);
            sumSinLongitude += Math.sin(lonRad);
            sumCosLongitude += Math.cos(lonRad);
        }

        PlaceGroup build() {
            int n = members.size();
            double centerLat = sumLatitude / n;
            // Moyenne circulaire : correcte de part et d'autre de
            // l'antimeridien, contrairement à la moyenne arithmétique.
            double centerLon = (sumSinLongitude == 0.0 && sumCosLongitude == 0.0)
                    ? anchorLongitude
                    : normalizeLongitude(Math.toDegrees(
                            Math.atan2(sumSinLongitude / n, sumCosLongitude / n)));
            List<MediaItem> items = new ArrayList<>();
            long first = Long.MAX_VALUE;
            long last = Long.MIN_VALUE;
            double radius = 0;
            for (LocatedMedia member : members) {
                items.add(member.item);
                first = Math.min(first, member.item.dateMillis);
                last = Math.max(last, member.item.dateMillis);
                radius = Math.max(radius, distanceMeters(centerLat, centerLon,
                        member.latitude, member.longitude));
            }
            Collections.sort(items, new Comparator<MediaItem>() {
                @Override
                public int compare(MediaItem a, MediaItem b) {
                    int byDate = Long.compare(b.dateMillis, a.dateMillis);
                    return byDate != 0 ? byDate : a.uri.compareTo(b.uri);
                }
            });
            String cover = items.get(0).uri;
            for (MediaItem item : items) {
                if (!item.isVideo) {
                    cover = item.uri;
                    break;
                }
            }
            return new PlaceGroup(
                    "lieu:" + roundedKey(anchorLatitude, anchorLongitude, 4),
                    centerLat, centerLon, anchorLatitude, anchorLongitude,
                    items, radius, first, last, cover);
        }
    }

    /** Distance à l'ancre, ou -1 si hors rayon (rejet rapide d'abord). */
    private static double distanceIfWithin(LocatedMedia point,
                                           PlaceBuilder builder, double radius) {
        if (Math.abs(point.latitude - builder.anchorLatitude)
                > radius / 110574.0) return -1;
        double d = distanceMeters(point.latitude, point.longitude,
                builder.anchorLatitude, builder.anchorLongitude);
        return d <= radius ? d : -1;
    }

    private static List<PlaceGroup> finishPlaces(List<PlaceBuilder> builders) {
        List<PlaceGroup> out = new ArrayList<>();
        for (PlaceBuilder builder : builders) out.add(builder.build());
        Collections.sort(out, new Comparator<PlaceGroup>() {
            @Override
            public int compare(PlaceGroup a, PlaceGroup b) {
                int byCount = Integer.compare(b.items.size(), a.items.size());
                if (byCount != 0) return byCount;
                int byDate = Long.compare(b.lastDateMillis, a.lastDateMillis);
                return byDate != 0 ? byDate : a.key.compareTo(b.key);
            }
        });
        return out;
    }

    /**
     * Regroupement par distance à l'ancre (voir en-tête de classe).
     * Index en grille pour rester rapide à 11 000 points : seules les
     * ancres des cellules voisines sont comparées.
     * Tri final : plus grand lieu d'abord, puis plus récent.
     */
    public static List<PlaceGroup> clusterPlaces(List<LocatedMedia> points,
                                                 double radiusMeters) {
        double radius = radiusMeters > 0 ? radiusMeters : DEFAULT_RADIUS_METERS;
        List<PlaceBuilder> builders = new ArrayList<>();
        // Cellule >= rayon en latitude (110 574 m par degré au minimum).
        double cellDegrees = radius / 110574.0;
        int totalLonCells = (int) Math.ceil(360.0 / cellDegrees);
        Map<String, List<PlaceBuilder>> grid = new HashMap<>();

        for (LocatedMedia point : validUnique(points)) {
            PlaceBuilder best = null;
            double bestDistance = Double.MAX_VALUE;
            double cosLat = Math.cos(Math.toRadians(point.latitude));
            int lonCells = cosLat < 0.09
                    ? Integer.MAX_VALUE
                    : (int) Math.ceil(1.0 / cosLat);
            if (lonCells > 36) {
                // Près des pôles, les longitudes se resserrent trop
                // pour la grille : comparaison directe (cas rare).
                for (PlaceBuilder builder : builders) {
                    double d = distanceIfWithin(point, builder, radius);
                    if (d >= 0 && d < bestDistance) {
                        best = builder;
                        bestDistance = d;
                    }
                }
            } else {
                int latCell = (int) Math.floor((point.latitude + 90.0) / cellDegrees);
                int lonCell = (int) Math.floor(
                        (normalizeLongitude(point.longitude) + 180.0) / cellDegrees);
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -lonCells; dx <= lonCells; dx++) {
                        int wrappedLon = ((lonCell + dx) % totalLonCells
                                + totalLonCells) % totalLonCells;
                        List<PlaceBuilder> cell = grid.get(
                                (latCell + dy) + ":" + wrappedLon);
                        if (cell == null) continue;
                        for (PlaceBuilder builder : cell) {
                            double d = distanceIfWithin(point, builder, radius);
                            if (d >= 0 && d < bestDistance) {
                                best = builder;
                                bestDistance = d;
                            }
                        }
                    }
                }
            }
            if (best != null) {
                best.add(point);
            } else {
                PlaceBuilder created = new PlaceBuilder(point);
                builders.add(created);
                int latCell = (int) Math.floor((point.latitude + 90.0) / cellDegrees);
                int lonCell = (int) Math.floor(
                        (normalizeLongitude(point.longitude) + 180.0) / cellDegrees)
                        % totalLonCells;
                String cellKey = latCell + ":" + lonCell;
                List<PlaceBuilder> cell = grid.get(cellKey);
                if (cell == null) {
                    cell = new ArrayList<>();
                    grid.put(cellKey, cell);
                }
                cell.add(created);
            }
        }
        return finishPlaces(builders);
    }

    /**
     * Variante simple par coordonnées arrondies (2 décimales ≈ 1,1 km) :
     * deux photos à 20 m de part et d'autre d'une frontière de cellule
     * tombent dans deux lieux — préférer clusterPlaces pour l'écran,
     * garder celle-ci pour les tests et les clés rapides.
     */
    public static List<PlaceGroup> groupByRoundedCoordinates(
            List<LocatedMedia> points, int decimals) {
        Map<String, PlaceBuilder> byKey = new LinkedHashMap<>();
        for (LocatedMedia point : validUnique(points)) {
            String key = roundedKey(point.latitude, point.longitude, decimals);
            PlaceBuilder builder = byKey.get(key);
            if (builder == null) {
                byKey.put(key, new PlaceBuilder(point));
            } else {
                builder.add(point);
            }
        }
        return finishPlaces(new ArrayList<>(byKey.values()));
    }
}
