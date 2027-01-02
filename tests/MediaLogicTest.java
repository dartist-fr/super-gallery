import fr.dartist.supergallery.CleanLogic;
import fr.dartist.supergallery.FavoritesLogic;
import fr.dartist.supergallery.CrashLogic;
import fr.dartist.supergallery.LightCraftLogic;
import fr.dartist.supergallery.VideoEditLogic;
import fr.dartist.supergallery.EditLogic;
import fr.dartist.supergallery.MediaItem;
import fr.dartist.supergallery.SwipeSession;
import fr.dartist.supergallery.MediaLogic;
import fr.dartist.supergallery.FeedbackLogic;
import fr.dartist.supergallery.PagerLogic;
import fr.dartist.supergallery.SelectionLogic;
import fr.dartist.supergallery.PerfLogic;
import fr.dartist.supergallery.UpdateLogic;
import fr.dartist.supergallery.ScrollLogic;
import fr.dartist.supergallery.DismissLogic;
import fr.dartist.supergallery.SmartCleanLogic;
import fr.dartist.supergallery.VaultCryptoLogic;
import fr.dartist.supergallery.MemoriesLogic;
import fr.dartist.supergallery.CollageLogic;
import fr.dartist.supergallery.BrushMaskLogic;
import fr.dartist.supergallery.TransitionLogic;
import fr.dartist.supergallery.VideoCropLogic;
import fr.dartist.supergallery.SwipeVideoLogic;
import fr.dartist.supergallery.StickerLogic;
import fr.dartist.supergallery.VaultLogic;
import fr.dartist.supergallery.EphemeralLogic;
import fr.dartist.supergallery.AppLockLogic;
import fr.dartist.supergallery.ThemeLogic;
import fr.dartist.supergallery.GreetingLogic;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Tests de la logique pure (tri, recherche, formats), exécutables sur JVM :
 *   javac -encoding UTF-8 -d /tmp/sg-test app/src/main/java/fr/dartist/supergallery/MediaItem.java \
 *       app/src/main/java/fr/dartist/supergallery/MediaLogic.java \
 *       app/src/main/java/fr/dartist/supergallery/CleanLogic.java \
 *       app/src/main/java/fr/dartist/supergallery/SwipeSession.java \
 *       app/src/main/java/fr/dartist/supergallery/UpdateLogic.java \
 *       app/src/main/java/fr/dartist/supergallery/EditLogic.java \
 *       app/src/main/java/fr/dartist/supergallery/PerfLogic.java \
 *       app/src/main/java/fr/dartist/supergallery/PagerLogic.java \
 *       app/src/main/java/fr/dartist/supergallery/SelectionLogic.java \
 *       app/src/main/java/fr/dartist/supergallery/FeedbackLogic.java \
 *       app/src/main/java/fr/dartist/supergallery/CrashLogic.java \
 *       app/src/main/java/fr/dartist/supergallery/LightCraftLogic.java \
 *       app/src/main/java/fr/dartist/supergallery/VideoEditLogic.java \
 *       app/src/main/java/fr/dartist/supergallery/FavoritesLogic.java \
 *       app/src/main/java/fr/dartist/supergallery/ScrollLogic.java \
 *       app/src/main/java/fr/dartist/supergallery/DismissLogic.java \
 *       app/src/main/java/fr/dartist/supergallery/SmartCleanLogic.java tests/MediaLogicTest.java
 *   java -cp /tmp/sg-test MediaLogicTest
 */
public class MediaLogicTest {
    private static int checks = 0;

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) {
            throw new AssertionError("Échec : " + label);
        }
    }

    private static MediaItem item(String name, String album, int year, int month,
                                  long size, boolean video) {
        Calendar cal = Calendar.getInstance();
        cal.set(year, month, 15, 12, 0, 0);
        return new MediaItem("content://media/" + name, name, "bucket-" + album, album,
                "DCIM/" + album + "/", video ? "video/mp4" : "image/jpeg",
                cal.getTimeInMillis(), size, 4000, 3000, video ? 83000 : 0, video, false);
    }

    public static void main(String[] args) {
        MediaItem plage = item("IMG_plage.jpg", "Camera", 2026, Calendar.JUNE, 2_000_000, false);
        MediaItem foret = item("Forêt.png", "Téléchargements", 2026, Calendar.JANUARY, 500_000, false);
        MediaItem video = item("VID_0001.mp4", "Camera", 2025, Calendar.DECEMBER, 50_000_000, true);

        // Recherche par nom, album, mois, année, accents ignorés.
        check(MediaLogic.matches(plage, "plage"), "recherche par nom");
        check(MediaLogic.matches(plage, "camera"), "recherche par album");
        check(MediaLogic.matches(plage, "juin"), "recherche par mois");
        check(MediaLogic.matches(plage, "juin 2026"), "recherche mois + année");
        check(MediaLogic.matches(plage, "06/2026"), "recherche MM/AAAA");
        check(MediaLogic.matches(foret, "foret"), "accents ignorés");
        check(MediaLogic.matches(foret, "telechargements"), "album sans accents");
        check(MediaLogic.matches(video, "2025"), "recherche par année");
        check(!MediaLogic.matches(plage, "neige"), "pas de faux positif");
        check(MediaLogic.matches(plage, ""), "requête vide = tout");

        // Tris.
        List<MediaItem> byDate = new ArrayList<>();
        byDate.add(video);
        byDate.add(plage);
        byDate.add(foret);
        MediaLogic.sort(byDate, MediaLogic.SORT_DATE);
        check(byDate.get(0) == plage && byDate.get(2) == video, "tri date décroissante");

        List<MediaItem> byName = new ArrayList<>(byDate);
        MediaLogic.sort(byName, MediaLogic.SORT_NAME);
        check(byName.get(0) == foret, "tri nom alphabétique");

        List<MediaItem> bySize = new ArrayList<>(byDate);
        MediaLogic.sort(bySize, MediaLogic.SORT_SIZE);
        check(bySize.get(0) == video && bySize.get(2) == foret, "tri taille décroissante");

        // Formats.
        check("1:23".equals(MediaLogic.formatDuration(83_000)), "durée 1:23");
        check("1:02:03".equals(MediaLogic.formatDuration(3_723_000)), "durée 1:02:03");
        check(MediaLogic.formatSize(500).equals("500 o"), "taille octets");
        check(MediaLogic.formatSize(1_500_000).contains("Mo"), "taille Mo");

        // Mise à jour directe : analyse d'update.json et décision.
        String sha = "0123456789abcdef0123456789abcdef"
                + "0123456789abcdef0123456789abcdef";
        String json = "{\"version\": \"0.1.1\", \"versionCode\": 2, "
                + "\"apkUrl\": \"https://github.com/dartist-fr/super-gallery"
                + "/releases/download/v0.5.3/Pixelle-0_6_0.apk\", "
                + "\"sha256\": \"" + sha + "\", "
                + "\"notes\": \"Mise à jour directe.\\nDeuxième ligne.\"}";
        UpdateLogic.Info info = UpdateLogic.parse(json);
        check("0.1.1".equals(info.version), "update.json : version");
        check(info.versionCode == 2, "update.json : versionCode");
        check(info.apkUrl.endsWith("Pixelle-0_6_0.apk"), "update.json : apkUrl Pixelle");
        check(sha.equals(info.sha256), "update.json : sha256");
        check(info.notes.contains("\n"), "update.json : notes multilignes");
        check(UpdateLogic.isUpdateAvailable(1, info),
                "version supérieure = proposition");
        check(!UpdateLogic.isUpdateAvailable(2, info),
                "version égale = pas de proposition");
        check(!UpdateLogic.isUpdateAvailable(3, info),
                "version installée plus récente = pas de proposition");
        check(!UpdateLogic.isUpdateAvailable(1, null), "info absente = pas de proposition");
        check(UpdateLogic.isSha256(sha), "sha256 valide reconnu");
        check(!UpdateLogic.isSha256("xyz"), "sha256 invalide rejeté");

        // JSON invalide ou incomplet = échec propre (exception), jamais « à jour ».
        check(parseFails("pas du json"), "JSON invalide rejeté");
        check(parseFails("{}"), "JSON vide rejeté");
        check(parseFails("{\"version\": \"0.2.0\", \"versionCode\": 3}"),
                "apkUrl/sha256 manquants rejetés");
        check(parseFails(json.replace("https://", "http://")),
                "apkUrl non HTTPS rejetée");
        check(parseFails(json.replace(sha, "abcd")), "sha256 trop court rejeté");
        check(parseFails(json.replace("\"versionCode\": 2", "\"versionCode\": 0")),
                "versionCode 0 rejeté");
        check(parseFails(null), "contenu null rejeté");

        // ---- Refonte 0.2.0 : regroupement par jour ----
        Calendar now = Calendar.getInstance();
        now.set(2026, Calendar.DECEMBER, 30, 14, 0, 0);
        now.set(Calendar.MILLISECOND, 0);
        long nowMs = now.getTimeInMillis();
        MediaItem today = at("today.jpg", 2026, Calendar.DECEMBER, 30, 9, 1000, false);
        MediaItem yesterday = at("yesterday.jpg", 2026, Calendar.DECEMBER, 29, 9, 1000, false);
        MediaItem older = at("older.jpg", 2026, Calendar.DECEMBER, 28, 9, 1000, false);
        List<MediaItem> byDay = new ArrayList<>();
        byDay.add(today);
        byDay.add(yesterday);
        byDay.add(older);
        List<CleanLogic.DayGroup> dayGroups = CleanLogic.groupByDay(byDay, nowMs);
        check(dayGroups.size() == 3, "3 groupes de jours");
        check("Aujourd'hui".equals(dayGroups.get(0).title), "en-tête Aujourd'hui");
        check("mercredi".equals(dayGroups.get(0).weekday), "30 déc. 2026 = mercredi");
        check("Hier".equals(dayGroups.get(1).title), "en-tête Hier");
        check("28 décembre 2026".equals(dayGroups.get(2).title), "en-tête date complète");
        check("lundi".equals(dayGroups.get(2).weekday), "28 déc. 2026 = lundi");

        // ---- Mois du Super Delete ----
        List<MediaItem> monthItems = new ArrayList<>();
        monthItems.add(at("a.jpg", 2026, Calendar.DECEMBER, 2, 9, 2_000_000, false));
        monthItems.add(at("b.jpg", 2026, Calendar.DECEMBER, 20, 9, 3_000_000, false));
        monthItems.add(at("c.jpg", 2026, Calendar.NOVEMBER, 5, 9, 1_000_000, false));
        monthItems.add(at("d.jpg", 2025, Calendar.DECEMBER, 5, 9, 1_000_000, false));
        List<CleanLogic.MonthGroup> months = CleanLogic.monthsOf(monthItems, nowMs);
        check(months.size() == 3, "3 mois");
        check("décembre".equals(months.get(0).label), "mois courant sans année");
        check(months.get(0).count == 2
                && months.get(0).totalBytes == 5_000_000, "compteur et taille du mois");
        check("novembre".equals(months.get(1).label), "novembre ensuite");
        check("décembre 2025".equals(months.get(2).label), "année passée affichée");
        check(CleanLogic.itemsOfMonth(monthItems, 2026, Calendar.DECEMBER).size() == 2,
                "médias du mois");

        // ---- Sélections rapides ----
        List<MediaItem> picks = new ArrayList<>();
        picks.add(at("recent.jpg", 2026, Calendar.DECEMBER, 28, 9, 1000, false));
        picks.add(at("old.jpg", 2026, Calendar.NOVEMBER, 1, 9, 1000, false));
        picks.add(new MediaItem("content://x/shot", "Screenshot_1.png", "b1",
                "Screenshots", "Pictures/Screenshots/", "image/png", nowMs,
                500_000, 1080, 2400, 0, false, false));
        picks.add(at("big.mp4", 2026, Calendar.DECEMBER, 1, 9,
                60L * 1024 * 1024, true));
        picks.add(at("small.mp4", 2026, Calendar.DECEMBER, 1, 9,
                5L * 1024 * 1024, true));
        picks.add(new MediaItem("content://x/wa", "IMG-wa.jpg", "b2",
                "WhatsApp Images", "WhatsApp/Media/WhatsApp Images/",
                "image/jpeg", nowMs, 300_000, 1600, 1200, 0, false, false));
        picks.add(at("huge.jpg", 2026, Calendar.DECEMBER, 1, 9,
                12L * 1024 * 1024, false));
        check(CleanLogic.quickPick(picks, CleanLogic.PICK_LAST7, nowMs).size() == 3,
                "7 derniers jours");
        check(CleanLogic.quickPick(picks, CleanLogic.PICK_SCREENSHOTS, nowMs).size() == 1,
                "captures d'écran");
        check(CleanLogic.quickPick(picks, CleanLogic.PICK_BIG_VIDEOS, nowMs).size() == 1,
                "grosses vidéos seulement");
        check(CleanLogic.quickPick(picks, CleanLogic.PICK_WHATSAPP, nowMs).size() == 1,
                "WhatsApp");
        check(CleanLogic.quickPick(picks, CleanLogic.PICK_BIG_PHOTOS, nowMs).size() == 1,
                "grosses photos seulement");
        check("11 048".equals(CleanLogic.formatCount(11048)), "compteur formaté");

        // ---- Périmètre swipe & clean (0.6.6) ----
        MediaItem photo = new MediaItem("content://x/p", "PXL_1.jpg", "b",
                "Camera", "DCIM/Camera/", "image/jpeg", nowMs, 1000,
                1080, 2400, 0, false, false);
        MediaItem shotPath = new MediaItem("content://x/s1", "image.png", "b",
                "Screenshots", "Pictures/Screenshots/", "image/png", nowMs,
                1000, 1080, 2400, 0, false, false);
        MediaItem shotName = new MediaItem("content://x/s2",
                "Screenshot_20270101.png", "b", "Download", "Download/",
                "image/png", nowMs, 1000, 800, 600, 0, false, false);
        MediaItem shotDims = new MediaItem("content://x/s3", "recu.png", "b",
                "Download", "Download/", "image/png", nowMs, 1000,
                1080, 2400, 0, false, false);
        MediaItem scopeVideo = new MediaItem("content://x/v", "VID_1.mp4", "b",
                "Camera", "DCIM/Camera/", "video/mp4", nowMs, 1000,
                1080, 2400, 5000, true, false);
        check(!CleanLogic.isScreenshot(photo, 1080, 2400),
                "photo appareil aux dimensions écran : pas une capture");
        check(CleanLogic.isScreenshot(shotPath, 1080, 2400),
                "capture par dossier Screenshots");
        check(CleanLogic.isScreenshot(shotName, 1080, 2400),
                "capture par nom Screenshot_");
        check(CleanLogic.isScreenshot(shotDims, 1080, 2400),
                "capture par dimensions écran hors appareil");
        check(!CleanLogic.isScreenshot(scopeVideo, 1080, 2400),
                "vidéo jamais capture");
        List<MediaItem> scopeItems = java.util.Arrays.asList(
                photo, shotPath, shotName, shotDims, scopeVideo);
        check(CleanLogic.filterScope(scopeItems, CleanLogic.SCOPE_ALL,
                1080, 2400).size() == 5, "périmètre tout confondu");
        check(CleanLogic.filterScope(scopeItems, CleanLogic.SCOPE_PHOTOS,
                1080, 2400).size() == 1, "périmètre photos hors captures");
        check(CleanLogic.filterScope(scopeItems, CleanLogic.SCOPE_SCREENSHOTS,
                1080, 2400).size() == 3, "périmètre captures");
        check(CleanLogic.filterScope(scopeItems, CleanLogic.SCOPE_VIDEOS,
                1080, 2400).size() == 1, "périmètre vidéos");
        check(CleanLogic.normalizeScope(99) == CleanLogic.SCOPE_ALL,
                "périmètre inconnu retombe sur tout");
        check(!CleanLogic.scopeAllowsImages(CleanLogic.SCOPE_VIDEOS)
                && CleanLogic.scopeAllowsImages(CleanLogic.SCOPE_SCREENSHOTS),
                "similaires/rafales refusés en vidéos");
        check(!CleanLogic.scopeAllowsBlur(CleanLogic.SCOPE_SCREENSHOTS)
                && !CleanLogic.scopeAllowsBlur(CleanLogic.SCOPE_VIDEOS)
                && CleanLogic.scopeAllowsBlur(CleanLogic.SCOPE_PHOTOS),
                "photos floues hors captures et vidéos");
        check(CleanLogic.scopeEmptyMessage(CleanLogic.SCOPE_SCREENSHOTS)
                .contains("capture"), "message session vide captures");
        check(StickerLogic.canOpenSticker(true, false, false, false),
                "sticker photo courante autorisé");
        check(!StickerLogic.canOpenSticker(false, false, false, false),
                "sticker page voisine refusé");
        check(!StickerLogic.canOpenSticker(true, true, false, false)
                && !StickerLogic.canOpenSticker(true, false, true, false)
                && !StickerLogic.canOpenSticker(true, false, false, true),
                "sticker refusé vidéo/coffre/corbeille");

        // ---- Doublons : candidats par taille, puis empreinte ----
        List<MediaItem> dupItems = new ArrayList<>();
        dupItems.add(at("d1.jpg", 2026, Calendar.DECEMBER, 1, 9, 1000, false));
        dupItems.add(at("d2.jpg", 2026, Calendar.DECEMBER, 2, 9, 1000, false));
        dupItems.add(at("d3.jpg", 2026, Calendar.DECEMBER, 3, 9, 1000, false));
        dupItems.add(at("unique.jpg", 2026, Calendar.DECEMBER, 4, 9, 2000, false));
        dupItems.add(at("zero.jpg", 2026, Calendar.DECEMBER, 5, 9, 0, false));
        List<List<MediaItem>> candidates = CleanLogic.duplicateCandidates(dupItems);
        check(candidates.size() == 1 && candidates.get(0).size() == 3,
                "candidats doublons par taille");
        List<List<MediaItem>> dupGroups = CleanLogic.groupByHash(candidates.get(0),
                item -> item.name.equals("d3.jpg") ? "autre" : "meme");
        check(dupGroups.size() == 1 && dupGroups.get(0).size() == 2,
                "doublons confirmés par empreinte");

        // ---- Similaires : rafales ----
        List<MediaItem> burst = new ArrayList<>();
        burst.add(atSecond("burst1.jpg", nowMs, 1000));
        burst.add(atSecond("burst2.jpg", nowMs + 5_000, 1100));
        burst.add(atSecond("burst3.jpg", nowMs + 9_000, 1050));
        burst.add(atSecond("loin.jpg", nowMs + 3_600_000, 1000));
        List<List<MediaItem>> similar = CleanLogic.similarGroups(burst);
        check(similar.size() == 1 && similar.get(0).size() == 3,
                "rafale de 3 similaires");

        // ---- Session swipe-and-clean ----
        List<MediaItem> sessionItems = new ArrayList<>();
        sessionItems.add(at("s1.jpg", 2026, Calendar.DECEMBER, 1, 9, 1000, false));
        sessionItems.add(at("s2.jpg", 2026, Calendar.DECEMBER, 2, 9, 2000, false));
        sessionItems.add(at("s3.jpg", 2026, Calendar.DECEMBER, 3, 9, 3000, false));
        SwipeSession swipe = new SwipeSession(sessionItems);
        check(swipe.position() == 1 && swipe.total() == 3, "session : position");
        swipe.decide(SwipeSession.Decision.DELETE);
        swipe.decide(SwipeSession.Decision.FAVORITE);
        check(swipe.pendingDeleteCount() == 1, "session : 1 suppression en attente");
        check(swipe.pendingDeleteBytes() == 1000, "session : espace à libérer");
        check(swipe.position() == 3, "session : 3 sur 3");
        Object[] undone = swipe.undo();
        check(undone != null
                && undone[1] == SwipeSession.Decision.FAVORITE, "session : annuler");
        check(swipe.position() == 2, "session : retour à la carte précédente");
        swipe.decide(SwipeSession.Decision.KEEP);
        swipe.decide(SwipeSession.Decision.DELETE);
        check(swipe.isFinished(), "session : terminée");
        check(swipe.pendingDeleteCount() == 2, "session : 2 suppressions");
        check(swipe.unmarkDelete(sessionItems.get(0).uri), "vérification : garder");
        check(swipe.pendingDeleteCount() == 1, "vérification : compteur à jour");
        check(swipe.remarkDelete(sessionItems.get(0).uri),
                "vérification : re-marquer à supprimer");
        check(swipe.pendingDeleteCount() == 2, "vérification : compteur restauré");
        swipe.keepAllPending();
        check(swipe.pendingDeleteCount() == 0, "vérification : tout garder");


        // ---- Netteté cartes swipe / visionneuse (0.3.0) ----
        check(EditLogic.sampleSizeFor(3000, 4000, 1080, 2400) == 1,
                "carte nette : pas de sous-échantillonnage sous l'écran");
        check(EditLogic.sampleSizeFor(6000, 8000, 1080, 2400) == 2,
                "carte nette : division seulement si cible couverte");
        check(EditLogic.sampleSizeFor(1080, 1920, 1080, 2400) == 1,
                "capture d'écran : résolution d'origine gardée");
        check(EditLogic.sampleSizeToFit(4000, 3000, 1440) == 2,
                "aperçu éditeur échantillonné");
        check(swipe.upcoming(3).isEmpty(), "session terminée : rien à précharger");
        SwipeSession preload = new SwipeSession(sessionItems);
        check(preload.upcoming(2).size() == 2
                && preload.upcoming(2).get(0) == sessionItems.get(1),
                "préchargement des prochaines cartes");

        // ---- Recadrage : ratios vidéo complets ----
        check(EditLogic.CROP_LABELS.length == 15, "15 ratios de recadrage");
        check(Math.abs(EditLogic.resolveRatio(4, 0.75f, 0.46f) - 1f) < 0.001f,
                "ratio 1:1");
        check(Math.abs(EditLogic.resolveRatio(2, 0.75f, 0.46f) - 0.75f) < 0.001f,
                "ratio Original");
        check(Math.abs(EditLogic.resolveRatio(3, 0.75f, 0.46f) - 0.46f) < 0.001f,
                "ratio Écran");
        check(EditLogic.resolveRatio(0, 0.75f, 0.46f) == 0f, "ratio libre");
        float[] square = EditLogic.centeredCrop(1f, 3000, 4000);
        check(Math.abs((square[2] - square[0]) - 1f) < 0.001f
                && Math.abs((square[3] - square[1]) - 0.75f) < 0.001f,
                "recadrage carré centré");
        float[] clamped = EditLogic.clampCrop(
                new float[]{-0.5f, 0.9f, 1.5f, 0.95f}, 0.1f);
        check(clamped[0] >= 0f && clamped[2] <= 1f
                && clamped[3] - clamped[1] >= 0.099f,
                "recadrage borné dans l'image");

        // ---- Ajustements et filtres ----
        check(EditLogic.ADJUST_LABELS.length == 19, "19 curseurs d'ajustement");
        check(EditLogic.FILTER_NAMES.length == 31, "30 filtres + Aucun");
        float[] neutral = new float[19];
        check(EditLogic.isNeutral(neutral), "ajustements neutres détectés");
        float[] neutralMatrix = EditLogic.adjustMatrix(neutral);
        float[] identity = EditLogic.identity();
        boolean neutralIsIdentity = true;
        for (int i = 0; i < 20; i++) {
            if (Math.abs(neutralMatrix[i] - identity[i]) > 0.001f) {
                neutralIsIdentity = false;
            }
        }
        check(neutralIsIdentity, "ajustements neutres = identité");
        float[] noFilter = EditLogic.filterMatrix(0);
        boolean noFilterIsIdentity = true;
        for (int i = 0; i < 20; i++) {
            if (Math.abs(noFilter[i] - identity[i]) > 0.001f) {
                noFilterIsIdentity = false;
            }
        }
        check(noFilterIsIdentity, "filtre Aucun = original");
        float[] half = EditLogic.blendWithIdentity(
                EditLogic.filterMatrix(3), 0.5f);
        check(Math.abs(half[0] - (identity[0] + EditLogic.filterMatrix(3)[0]) / 2f)
                < 0.001f, "intensité de filtre à 50 %");
        float[] bright = new float[19];
        bright[EditLogic.ADJ_BRIGHTNESS] = 1f;
        check(EditLogic.adjustMatrix(bright)[4] > 0f,
                "luminosité positive éclaircit");

        // ---- Infos EXIF / noms ----
        check("12,0".equals(EditLogic.megapixels(3000, 4000)), "12,0 MP");
        check(EditLogic.megapixels(0, 4000) == null, "MP inconnus omis");
        check("f/1.7".equals(EditLogic.formatAperture(1.7)), "ouverture f/1.7");
        check(EditLogic.formatAperture(0) == null, "ouverture absente omise");
        check("1/60 s".equals(EditLogic.formatExposure(1.0 / 60)), "vitesse 1/60 s");
        check("2 s".equals(EditLogic.formatExposure(2.0)), "pose longue 2 s");
        check(EditLogic.formatExposure(0) == null, "vitesse absente omise");
        check("photo (modifié).jpg".equals(EditLogic.editedName("photo.jpg")),
                "nom de copie éditée");
        check("photo (pivoté).jpg".equals(EditLogic.rotatedName("photo.png")),
                "nom de copie pivotée");

        // Chargement paresseux (0.3.1).
        check(PerfLogic.PAGE_SIZE == 240, "page de 240 médias");
        check(PerfLogic.shouldLoadNextPage(90, 100, false, true),
                "page suivante à l'approche du bas");
        check(!PerfLogic.shouldLoadNextPage(10, 100, false, true),
                "pas de page suivante en haut");
        check(!PerfLogic.shouldLoadNextPage(99, 100, true, true),
                "pas de doublon pendant un chargement");
        check(!PerfLogic.shouldLoadNextPage(99, 100, false, false),
                "plus de page à charger");
        int[] window = PerfLogic.filmstripWindow(5000, 11056);
        check(window[1] - window[0] == 81, "bande miniatures fenêtrée à 81");
        check(PerfLogic.filmstripWindow(0, 11056)[0] == 0, "fenêtre début");
        check(PerfLogic.filmstripWindow(11055, 11056)[1] == 11056,
                "fenêtre fin");
        check(PerfLogic.filmstripCovers(4960, 5041, 5000, 11056),
                "fenêtre couvre avec marge");
        check(!PerfLogic.filmstripCovers(4960, 5041, 5038, 11056),
                "recentrage près du bord");
        // 0.6.4 : dernier élément du coffre supprimé depuis la
        // visionneuse — la fenêtre vide couvre le vide, sinon
        // buildFilmstrip/updateFilmstripSelection se rappelaient
        // en boucle (StackOverflow, retour écran d'accueil).
        check(PerfLogic.filmstripWindow(0, 0)[0] == 0
                        && PerfLogic.filmstripWindow(0, 0)[1] == 0,
                "0.6.4 : fenêtre miniatures vide");
        check(PerfLogic.filmstripCovers(0, 0, 0, 0),
                "0.6.4 : fenêtre vide couvre la liste vide, pas de récursion");
        int sharp = PerfLogic.sharpSampleSize(3000, 4000, 1080, 2400);
        check(sharp == 2, "12 MP plein écran échantillonné x2");
        check(PerfLogic.decodedBytes(3000, 4000, sharp) == 12_000_000L,
                "12 Mo décodés au lieu de 48");
        check(PerfLogic.decodedBytes(3000, 4000, 1) == 48_000_000L,
                "pleine résolution 48 Mo (avant)");
        check(PerfLogic.sharpSampleSize(1080, 2400, 1080, 2400) == 1,
                "capture d'écran à taille écran non réduite");

        // Retours d'action sans encart flottant (0.3.2) : les succès se
        // voient dans l'écran, seules les erreurs ouvrent un encadré.
        check(!FeedbackLogic.isImportant("Retiré des favoris"),
                "favori : pas d'encart, le cœur le montre");
        check(!FeedbackLogic.isImportant("Ajouté aux favoris"),
                "favori ajouté : pas d'encart");
        check(!FeedbackLogic.isImportant("Copie en cours…"),
                "progression : pas d'encart");
        check(!FeedbackLogic.isImportant("3 copié(s) dans Camera"),
                "succès copie : pas d'encart");
        check(FeedbackLogic.isImportant("Suppression annulée, rien n'a été effacé"),
                "annulation : encadré, pas un faux succès");
        check(FeedbackLogic.isImportant("Échec de la copie : l'original est intact"),
                "échec : encadré");
        check(FeedbackLogic.isImportant("Code PIN incorrect"),
                "PIN incorrect : encadré");
        check(FeedbackLogic.isImportant("Aucun doublon : aucune taille en double"),
                "résultat de scan : encadré");
        check(FeedbackLogic.isImportant("Nom d'album vide"),
                "saisie vide : encadré");
        check(!FeedbackLogic.isImportant(null), "message nul sans encadré");

        // ---- Audit 0.4.0 ----
        check(MediaLogic.formatSize(90L * 1024 * 1024 * 1024).equals("90 Go"),
                "taille sans ,0 : 90 Go");
        check(MediaLogic.formatSize(209L * 1024).equals("209 ko"),
                "taille ko minuscule");
        check(MediaLogic.formatSize(0).equals("0 o"), "taille zéro");
        check(MediaLogic.formatSize(-5).equals("0 o"), "taille négative bornée");
        check(FeedbackLogic.isImportant("Les deux codes ne correspondent pas"),
                "PIN non concordant : encadré");
        check(FeedbackLogic.isImportant("Code PIN : 4 à 8 chiffres"),
                "PIN invalide : encadré");
        check(FeedbackLogic.isImportant("L'éditeur concerne les photos"),
                "éditeur vidéo : encadré");
        check(FeedbackLogic.isImportant("Déjà dans cet album"),
                "déjà dans l'album : encadré");
        // Plafond mémoire plein écran en octets, panoramas compris.
        int[][] extremes = {{8000, 1000}, {1080, 10000}, {20000, 500},
                {12000, 9000}, {3000, 4000}};
        for (int[] dim : extremes) {
            int sample = PerfLogic.sharpSampleSize(dim[0], dim[1], 1080, 2400);
            check(PerfLogic.decodedBytes(dim[0], dim[1], sample) <= PerfLogic.SHARP_MAX_BYTES,
                    "plafond courante " + dim[0] + "x" + dim[1]);
        }
        // Jours fusionnés même si la liste est imparfaitement triée.
        List<MediaItem> unsorted = new ArrayList<>();
        unsorted.add(at("u1.jpg", 2026, Calendar.DECEMBER, 30, 9, 1000, false));
        unsorted.add(at("u2.jpg", 2026, Calendar.DECEMBER, 28, 9, 1000, false));
        unsorted.add(at("u3.jpg", 2026, Calendar.DECEMBER, 30, 18, 1000, false));
        List<CleanLogic.DayGroup> merged = CleanLogic.groupByDay(unsorted, nowMs);
        check(merged.size() == 2, "jours fusionnés sans doublon d'en-tête");
        check(merged.get(0).items.size() == 2, "même jour regroupé");
        // Mois : items remplis en un passage.
        check(months.get(0).items.size() == 2, "mois : items en un passage");
        // Recherche filtrée en un passage, accents.
        check(MediaLogic.filter(monthItems, "a.jpg").size() == 1,
                "filtre recherche par nom");
        check(MediaLogic.normalize(null).isEmpty(), "normalize null sûr");
        // Mise à jour : hôte et version stricts.
        check(parseFails(json.replace("github.com/dartist-fr/super-gallery",
                "example.com/x")), "apkUrl hors dépôt rejetée");
        check(parseFails(json.replace("\"0.1.1\"", "\"../0.1.1\"")),
                "version avec traversée rejetée");

        // Pager visionneuse (0.4.1) : directions et voisines.
        check(PagerLogic.directionForOffset(-10) == 1, "glisser gauche = suivant");
        check(PagerLogic.directionForOffset(10) == -1, "glisser droite = précédent");
        check(PagerLogic.directionForOffset(0) == 0, "aucun déplacement = aucune direction");
        check(PagerLogic.hasNeighbor(0, 5, 1), "voisine suivante depuis la première");
        check(!PagerLogic.hasNeighbor(0, 5, -1), "pas de précédente avant la première");
        check(!PagerLogic.hasNeighbor(4, 5, 1), "pas de suivante après la dernière");
        check(PagerLogic.hasNeighbor(4, 5, -1), "voisine précédente depuis la dernière");
        check(!PagerLogic.hasNeighbor(0, 1, 1), "média unique sans voisine");
        check(!PagerLogic.hasNeighbor(0, 0, 1), "bibliothèque vide sans voisine");
        // Suivi 1:1 avec voisine, résistance plafonnée aux extrémités.
        check(PagerLogic.resistedOffset(-300, 1080, true) == -300f,
                "suivi 1:1 avec voisine");
        check(PagerLogic.resistedOffset(-2000, 1080, true) == -1080f,
                "suivi plafonné à la largeur");
        check(Math.abs(PagerLogic.resistedOffset(-400, 1080, false) + 140f) < 0.01f,
                "résistance élastique aux extrémités");
        check(Math.abs(PagerLogic.resistedOffset(-2000, 1080, false) + 270f) < 0.01f,
                "résistance plafonnée au quart de l'écran");
        check(PagerLogic.resistedOffset(100, 0, true) == 0f,
                "largeur nulle sans déplacement");
        // Accrochage : distance, lancer, rejet, extrémités.
        check(PagerLogic.shouldSettle(-270, 0, 1080, true),
                "quart de largeur = accrochage");
        check(!PagerLogic.shouldSettle(-269, 0, 1080, true),
                "sous le quart = retour élastique");
        check(PagerLogic.shouldSettle(300, 0, 1080, true),
                "accrochage vers la précédente");
        check(PagerLogic.shouldSettle(-40, -1200, 1080, true),
                "lancer rapide = accrochage");
        check(!PagerLogic.shouldSettle(-10, -1200, 1080, true),
                "lancer sans déplacement minimal = retour");
        check(!PagerLogic.shouldSettle(-40, -800, 1080, true),
                "lancer trop lent = retour");
        check(!PagerLogic.shouldSettle(-500, 1500, 1080, true),
                "lancer inverse rejette la page");
        check(!PagerLogic.shouldSettle(-500, -1500, 1080, false),
                "jamais d'accrochage sans voisine");
        check(!PagerLogic.shouldSettle(0, -2000, 1080, true),
                "aucun déplacement = pas d'accrochage");
        // Cibles et positions de la voisine (espace noir entre les deux).
        check(PagerLogic.settleTarget(-300, 1080, 48, true) == -1128f,
                "cible suivante hors écran avec espace");
        check(PagerLogic.settleTarget(300, 1080, 48, true) == 1128f,
                "cible précédente hors écran avec espace");
        check(PagerLogic.settleTarget(-300, 1080, 48, false) == 0f,
                "retour élastique à zéro");
        check(PagerLogic.neighborOffset(-300, 1080, 48, 1) == 828f,
                "voisine suivante entre par la droite");
        check(PagerLogic.neighborOffset(300, 1080, 48, -1) == -828f,
                "voisine précédente entre par la gauche");
        check(PagerLogic.neighborOffset(-1128, 1080, 48, 1) == 0f,
                "voisine accrochée exactement à zéro");
        // Durées naturelles bornées, animations désactivées respectées.
        long full = PagerLogic.settleDuration(0, -1128, 1080, true);
        check(full >= 160 && full <= 320, "durée accrochage bornée");
        check(PagerLogic.settleDuration(-1000, -1128, 1080, true) == 160,
                "petite distance restante = durée minimale");
        check(PagerLogic.settleDuration(0, -1128, 1080, false) == 0,
                "animations désactivées = accrochage immédiat");
        check(PagerLogic.settleDuration(-1128, -1128, 1080, true) == 0,
                "déjà à la cible = aucune animation");

        // Glisser vers le bas pour fermer (0.4.6) : axe dominant.
        check(DismissLogic.axisFor(10, 200, 24)
                == DismissLogic.AXIS_VERTICAL, "bas dominant = fermeture");
        check(DismissLogic.axisFor(-200, 10, 24)
                == DismissLogic.AXIS_HORIZONTAL, "gauche dominant = pager");
        check(DismissLogic.axisFor(200, 150, 24)
                == DismissLogic.AXIS_HORIZONTAL, "diagonale à dominante horizontale");
        check(DismissLogic.axisFor(150, 200, 24)
                == DismissLogic.AXIS_VERTICAL, "diagonale à dominante verticale");
        check(DismissLogic.axisFor(100, 100, 24)
                == DismissLogic.AXIS_NONE, "diagonale franche sans axe");
        check(DismissLogic.axisFor(10, 20, 24)
                == DismissLogic.AXIS_NONE, "sous le seuil tactile sans axe");
        check(DismissLogic.axisFor(10, -200, 24)
                == DismissLogic.AXIS_NONE, "glisser vers le haut ne ferme pas");
        check(DismissLogic.axisFor(0, 25, 24)
                == DismissLogic.AXIS_VERTICAL, "bas juste au-delà du seuil");
        // Seuil : 120 dp plafonné au quart de la hauteur.
        check(DismissLogic.thresholdPx(2400, 360) == 360f,
                "seuil 120 dp en portrait");
        check(DismissLogic.thresholdPx(1080, 360) == 270f,
                "seuil plafonné au quart en paysage");
        check(DismissLogic.thresholdPx(0, 360) == 360f,
                "hauteur inconnue seuil dp");
        // Fermeture : distance, lancer, rejet vers le haut.
        check(DismissLogic.shouldDismiss(360, 0, 360),
                "seuil atteint = fermeture");
        check(!DismissLogic.shouldDismiss(359, 0, 360),
                "sous le seuil = retour élastique");
        check(DismissLogic.shouldDismiss(40, 1200, 360),
                "lancer rapide vers le bas = fermeture");
        check(!DismissLogic.shouldDismiss(10, 1200, 360),
                "lancer sans déplacement minimal = retour");
        check(!DismissLogic.shouldDismiss(40, 800, 360),
                "lancer trop lent = retour");
        check(!DismissLogic.shouldDismiss(500, -1500, 360),
                "lancer vers le haut rejette la fermeture");
        check(!DismissLogic.shouldDismiss(0, 2000, 360),
                "aucun déplacement = pas de fermeture");
        check(!DismissLogic.shouldDismiss(-100, 2000, 360),
                "déplacement vers le haut = pas de fermeture");
        // Visuel : fond qui s'éclaircit, léger rétrécissement, bornes.
        check(DismissLogic.visualOffset(-50) == 0f,
                "jamais au-dessus du repos");
        check(DismissLogic.backgroundAlpha(0, 2400) == 1f,
                "fond opaque au repos");
        check(DismissLogic.backgroundAlpha(600, 2400)
                < DismissLogic.backgroundAlpha(200, 2400),
                "fond plus clair en glissant");
        check(DismissLogic.backgroundAlpha(10000, 2400)
                == DismissLogic.MIN_BACKGROUND_ALPHA,
                "fond borné en bas de course");
        check(DismissLogic.scaleFor(0, 2400) == 1f,
                "échelle 1 au repos");
        check(DismissLogic.scaleFor(10000, 2400)
                == 1f - DismissLogic.MAX_SHRINK,
                "rétrécissement borné");
        // Zoomée : fermeture seulement haut de l'image atteint.
        check(DismissLogic.canDismissFromZoom(3000, 2400, 0),
                "haut atteint = fermeture possible");
        check(!DismissLogic.canDismissFromZoom(3000, 2400, -400),
                "milieu de l'image zoomée = panoramique");
        check(DismissLogic.canDismissFromZoom(1200, 2400, 600),
                "image zoomée tenant en hauteur = fermeture possible");
        check(!DismissLogic.canDismissFromZoom(3000, 0, 0),
                "hauteur nulle sans fermeture");
        // Dépassement au bord : seuil et dominance entre axes.
        check(DismissLogic.overscrollReady(100, 0, 24),
                "dépassement franc démarre le geste");
        check(!DismissLogic.overscrollReady(24, 0, 24),
                "dépassement au seuil ne démarre pas");
        check(!DismissLogic.overscrollReady(100, 100, 24),
                "dépassements égaux sans geste");
        check(DismissLogic.overscrollReady(130, 100, 24),
                "dépassement dominant démarre");
        check(!DismissLogic.overscrollReady(100, -130, 24),
                "autre axe dominant bloque");
        // Durées bornées, animations désactivées respectées.
        long dismissFull = DismissLogic.settleDuration(0, 2400, 2400, true);
        check(dismissFull >= 160 && dismissFull <= 320,
                "durée fermeture bornée");
        check(DismissLogic.settleDuration(2300, 2400, 2400, true) == 160,
                "petite distance restante fermeture = durée minimale");
        check(DismissLogic.settleDuration(0, 2400, 2400, false) == 0,
                "animations désactivées = fermeture immédiate");
        check(DismissLogic.settleDuration(0, 0, 2400, true) == 0,
                "déjà au repos = aucune animation fermeture");


        // ---- Anti-crash visionneuse (0.4.2) ----
        // Plafonds courante / voisine et dimension texture.
        int neighbor = PerfLogic.sharpSampleSize(3000, 4000, 1080, 2400,
                PerfLogic.NEIGHBOR_MAX_BYTES);
        check(PerfLogic.decodedBytes(3000, 4000, neighbor)
                <= PerfLogic.NEIGHBOR_MAX_BYTES, "voisine plafonnée 4 Mo");
        check(neighbor > PerfLogic.sharpSampleSize(3000, 4000, 1080, 2400),
                "voisine plus légère que la courante");
        int pano = PerfLogic.sharpSampleSize(20000, 500, 1080, 2400);
        check(20000 / pano <= PerfLogic.MAX_BITMAP_DIMENSION,
                "panorama sous la limite texture");
        int longShot = PerfLogic.sharpSampleSize(1080, 30000, 1080, 2400);
        check(30000 / longShot <= PerfLogic.MAX_BITMAP_DIMENSION,
                "capture longue sous la limite texture");
        check(PerfLogic.sampleSizeForCap(0, 0, 1, 1000, 100) == 1,
                "dimensions nulles sans boucle");
        check(PerfLogic.sampleSizeForCap(100000, 100000, 1, 1, 1) <= 65536,
                "plafond extrême borné");
        check(PerfLogic.retrySampleSize(2, 1) == 4, "repli OOM moitié");
        check(PerfLogic.retrySampleSize(2, 3) == 16, "replis OOM successifs");
        check(PerfLogic.retrySampleSize(0, 0) == 1, "repli échantillon nul borné");
        // Gardes index / position vidéo.
        check(PerfLogic.clampIndex(5, 3) == 2, "index trop grand borné");
        check(PerfLogic.clampIndex(-2, 3) == 0, "index négatif borné");
        check(PerfLogic.clampIndex(0, 0) == -1, "liste vide sans index");
        check(PerfLogic.clampSeek(5000, 3000) == 3000, "seek borné à la durée");
        check(PerfLogic.clampSeek(-100, 3000) == 0, "seek négatif borné");
        check(PerfLogic.clampSeek(100, 0) == 0, "durée inconnue seek zéro");
        // Journal de crash : 3 derniers, borné, sans nom de fichier.
        String journal = "";
        for (int i = 1; i <= 5; i++) {
            journal = CrashLogic.appendEntry(journal, "crash " + i);
        }
        check(CrashLogic.splitEntries(journal).size() == 3,
                "journal garde 3 crashs");
        check(journal.contains("crash 5") && !journal.contains("crash 2"),
                "journal garde les plus récents");
        check(CrashLogic.boundEntry("x".repeat(30000)).length()
                < 21000, "entrée journal bornée");
        String ctx = CrashLogic.contextLine("visionneuse", true,
                3840, 2160, 123456, "video/mp4");
        check(ctx.contains("vidéo") && ctx.contains("3840x2160"),
                "contexte crash type et dimensions");
        check(!ctx.contains("content://") && !ctx.contains(".mp4 "),
                "contexte crash sans URI ni nom");
        check(CrashLogic.splitEntries(null).isEmpty(),
                "journal absent sans crash");
        check(FeedbackLogic.isImportant("Impossible de lire cette vidéo"),
                "erreur vidéo : encadré, pas de crash");
        check(FeedbackLogic.isImportant("Impossible d'ouvrir ce média"),
                "ouverture impossible : encadré");


        // ---- Éditeur vidéo (0.4.2) ----
        long[] trim = VideoEditLogic.clampTrim(70_000, 10_000, 45_000);
        check(trim[0] == 10_000 && trim[1] == 45_000, "coupe vidéo bornée");
        check(VideoEditLogic.clampTrim(70_000, 69_900, 70_000)[1]
                - VideoEditLogic.clampTrim(70_000, 69_900, 70_000)[0] >= 500,
                "coupe vidéo minimum 0,5 s");
        check(VideoEditLogic.clampStart(70_000, 50_000, 45_000) == 44_500,
                "début vidéo avant la fin");
        check(VideoEditLogic.clampEnd(70_000, 10_000, 5_000) == 10_500,
                "fin vidéo après le début");
        check(VideoEditLogic.outputDurationMs(10_000, 40_000, 2.0) == 15_000,
                "vitesse 2x divise la durée");
        check(VideoEditLogic.outputDurationMs(10_000, 40_000, 0.5) == 60_000,
                "vitesse 0,5x double la durée");
        check(VideoEditLogic.scaleTimestampUs(20_000_000L, 10_000_000L, 2.0)
                == 5_000_000L, "timestamps vidéo à l'échelle");
        check(VideoEditLogic.audioKept(false, 1.0), "son gardé à vitesse 1");
        check(!VideoEditLogic.audioKept(false, 1.5), "son retiré hors vitesse 1");
        check(!VideoEditLogic.audioKept(true, 1.0), "son coupé demandé");
        check(VideoEditLogic.combineRotation(90, 90) == 180, "rotation vidéo cumulée");
        check(VideoEditLogic.editedVideoName("clip.mp4").contains("modifié"),
                "nom copie vidéo");
        check(VideoEditLogic.validate(70_000, 10_000, 45_000, 1.0, 0) == null,
                "coupe vidéo valide");
        check(VideoEditLogic.frameTimes(70_000, 8).length == 8,
                "miniatures timeline vidéo");

        // ---- Retouche type LightCraft (0.4.2, originale) ----
        int[] identityLut = LightCraftLogic.curveLut(
                LightCraftLogic.identityCurvePoints());
        check(identityLut[0] == 0 && identityLut[128] == 128
                && identityLut[255] == 255, "courbe identité");
        int[] liftedLut = LightCraftLogic.curveLut(new float[][]{
                {0f, 0.1f}, {0.25f, 0.4f}, {0.5f, 0.6f},
                {0.75f, 0.8f}, {1f, 1f}});
        boolean monotone = true;
        for (int i = 1; i < 256; i++) {
            if (liftedLut[i] < liftedLut[i - 1]) monotone = false;
        }
        check(monotone, "courbe des tons monotone");
        check(liftedLut[64] > 64, "courbe relève les ombres");
        int[] neutralPixel = LightCraftLogic.applyAllPixel(120, 80, 40,
                identityLut, LightCraftLogic.neutralMixer(),
                LightCraftLogic.neutralGrading());
        check(neutralPixel[0] == 120 && neutralPixel[1] == 80
                && neutralPixel[2] == 40, "mixeur/étalonnage neutres = identité");
        float[][] mixer = LightCraftLogic.neutralMixer();
        mixer[LightCraftLogic.BAND_RED][LightCraftLogic.MIX_SATURATION] = -1f;
        int[] desatRed = LightCraftLogic.applyMixerPixel(220, 40, 40, mixer);
        check(desatRed[1] > 40 && desatRed[0] - desatRed[1] < 180,
                "mixeur désature les rouges");
        float[][] grading = LightCraftLogic.neutralGrading();
        grading[LightCraftLogic.ZONE_SHADOWS][LightCraftLogic.GRADE_HUE] = 220f;
        grading[LightCraftLogic.ZONE_SHADOWS][LightCraftLogic.GRADE_STRENGTH] = 0.8f;
        int[] graded = LightCraftLogic.applyGradingPixel(30, 30, 30, grading);
        check(graded[2] > graded[0], "étalonnage ombres bleutées");
        check(LightCraftLogic.PRESET_NAMES.length >= 6, "préréglages nommés");
        float[] presetZero = LightCraftLogic.blendPreset(0, 0f);
        boolean allZero = true;
        for (float v : presetZero) if (v != 0f) allZero = false;
        check(allZero, "préréglage intensité 0 = neutre");
        check(LightCraftLogic.radialMaskWeight(0.5f, 0.5f, 0.5f, 0.5f,
                0.45f, 0.35f) == 1f, "masque radial plein au centre");
        check(LightCraftLogic.radialMaskWeight(0f, 0f, 0.5f, 0.5f,
                0.45f, 0.35f) == 0f, "masque radial nul au coin");
        check(LightCraftLogic.linearMaskWeight(0.1f, 0.5f, 0f, 0.5f, 0.4f)
                > LightCraftLogic.linearMaskWeight(0.9f, 0.5f, 0f, 0.5f, 0.4f),
                "masque linéaire dégradé");
        int[] exposed = LightCraftLogic.applyLocalExposurePixel(
                100, 100, 100, 1f, 1f);
        check(exposed[0] == 200, "exposition locale +1 diaphragme");

        // ---- Sélection multiple (0.4.3) ----
        check("Sélectionnés 3".equals(SelectionLogic.label(3)),
                "compteur panneau sélection");
        check("Sélectionnés 0".equals(SelectionLogic.label(-2)),
                "compteur sélection borné");
        List<MediaItem> day = new ArrayList<>();
        day.add(at("jour1.jpg", 2026, Calendar.DECEMBER, 28, 9, 1000, false));
        day.add(at("jour2.jpg", 2026, Calendar.DECEMBER, 28, 10, 1000, false));
        day.add(at("jour3.jpg", 2026, Calendar.DECEMBER, 28, 11, 1000, false));
        Set<String> sel = new LinkedHashSet<>();
        check(!SelectionLogic.isGroupFullySelected(sel, day),
                "jour vide non sélectionné");
        check(SelectionLogic.selectedCount(sel, day) == 0,
                "jour vide compteur 0");
        sel.add(day.get(0).uri);
        check(!SelectionLogic.isGroupFullySelected(sel, day),
                "jour partiel = cercle vide");
        check(SelectionLogic.selectedCount(sel, day) == 1,
                "jour partiel compteur 1");
        check(SelectionLogic.toggleGroup(sel, day),
                "toucher cercle partiel sélectionne tout le jour");
        check(sel.size() == 3 && SelectionLogic.isGroupFullySelected(sel, day),
                "jour entier sélectionné");
        check(!SelectionLogic.toggleGroup(sel, day) && sel.isEmpty(),
                "toucher cercle plein désélectionne tout le jour");
        sel.add("content://media/autre.jpg");
        SelectionLogic.toggleGroup(sel, day);
        SelectionLogic.toggleGroup(sel, day);
        check(sel.size() == 1 && sel.contains("content://media/autre.jpg"),
                "jour ne touche pas aux autres sélections");
        check(!SelectionLogic.toggleGroup(sel, new ArrayList<>()),
                "groupe vide sans effet");
        List<MediaItem> range = new ArrayList<>(day);
        range.add(at("jour4.jpg", 2026, Calendar.DECEMBER, 28, 12, 1000, false));
        range.add(at("jour5.jpg", 2026, Calendar.DECEMBER, 28, 13, 1000, false));
        Set<String> drag = new LinkedHashSet<>();
        check(SelectionLogic.applyRange(drag, range, 1, 3, true) == 3
                && drag.size() == 3, "glisser sélectionne la plage");
        check(SelectionLogic.applyRange(drag, range, 3, 1, false) == 3
                && drag.isEmpty(), "glisser inverse désélectionne la plage");
        SelectionLogic.applyRange(drag, range, -5, 99, true);
        check(drag.size() == 5, "plage bornée à la liste");
        SelectionLogic.applyRange(drag, range, 2, 2, false);
        check(drag.size() == 4 && !drag.contains(range.get(2).uri),
                "plage d'une cellule");

        // Favoris (régression 0.4.4) : retirer doit vider la liste,
        // ajouter doit la remplir, sans doublon ni résurrection.
        Set<String> favs = new LinkedHashSet<>();
        check(FavoritesLogic.toggle(favs, "content://media/a.jpg")
                && favs.size() == 1, "favori ajouté");
        check(!FavoritesLogic.toggle(favs, "content://media/a.jpg")
                && favs.isEmpty(), "favori retiré = liste vide");
        FavoritesLogic.apply(favs, new LinkedHashSet<>(java.util.Arrays.asList(
                "content://media/a.jpg", "content://media/b.jpg")), true);
        FavoritesLogic.apply(favs, new LinkedHashSet<>(java.util.Arrays.asList(
                "content://media/a.jpg")), true);
        check(favs.size() == 2, "favori en lot sans doublon");
        FavoritesLogic.apply(favs, new LinkedHashSet<>(java.util.Arrays.asList(
                "content://media/a.jpg", "content://media/b.jpg")), false);
        check(favs.isEmpty(), "favoris en lot retirés");
        Set<String> favCopy = FavoritesLogic.copy(favs);
        favCopy.add("content://media/x.jpg");
        check(favs.isEmpty(), "copie favoris indépendante");
        check(FavoritesLogic.copy(null).isEmpty(), "copie favoris null = vide");

        // Retours importants jamais silencieux (0.4.4).
        check(FeedbackLogic.isImportant("Trop d'essais : réessayez dans 15 s"),
                "verrouillage PIN visible");
        check(FeedbackLogic.isImportant(
                "Restaurez d'abord ce média pour le modifier"),
                "restaurez d'abord visible");
        check(FeedbackLogic.isImportant("Échec de la copie…"),
                "échec avec points de suspension visible");
        check(!FeedbackLogic.isImportant("Copie en cours…"),
                "progression silencieuse");
        check(PerfLogic.decodedBytes(8193, 100, 2) == 4097L * 50L * 4L,
                "décodage dimensions impaires en plafond");

        // Position conservée après action (0.4.5) : ancre retrouvée,
        // ancre disparue = voisin à la même place, jamais retour en
        // haut sauf liste vide.
        List<String> keys = java.util.Arrays.asList("a", "b", "c", "d", "e");
        check(ScrollLogic.restoreIndex(2, "c", keys) == 2,
                "ancre retrouvée au même index");
        check(ScrollLogic.restoreIndex(0, "e", keys) == 4,
                "ancre retrouvée après déplacement dans la liste");
        check(ScrollLogic.restoreIndex(2, "disparu", keys) == 2,
                "ancre supprimée : voisin prend sa place");
        check(ScrollLogic.restoreIndex(4, "disparu",
                java.util.Arrays.asList("a", "b")) == 1,
                "liste rétrécie : borné au dernier élément");
        check(ScrollLogic.restoreIndex(3, "c",
                new ArrayList<>()) == -1, "liste vide : aucun index");
        check(ScrollLogic.restoreIndex(-1, null, keys) == 0,
                "index négatif borné");
        check(ScrollLogic.restoreIndex(2, null, keys) == 2,
                "sans ancre : même index");
        check(ScrollLogic.restoreTop(-40, 120) == -40,
                "décalage haut conservé");
        check(ScrollLogic.restoreTop(-500, 120) == -119,
                "décalage haut borné à la rangée");
        check(ScrollLogic.restoreTop(30, 120) == 0,
                "décalage positif ramené à zéro");
        check(ScrollLogic.clampScroll(800, 2000, 600) == 800,
                "scrollY conservé dans le contenu");
        check(ScrollLogic.clampScroll(5000, 2000, 600) == 1400,
                "scrollY borné au contenu défilable");
        check(ScrollLogic.clampScroll(300, 500, 600) == 0,
                "contenu plus petit que l'écran : haut");
        check(ScrollLogic.clampScroll(-10, 2000, 600) == 0,
                "scrollY négatif borné");
        check(ScrollLogic.restoreRowForItem(10, 3, 4, 20) == 2,
                "changement de colonnes : rangée de l'ancre");
        check(ScrollLogic.restoreRowForItem(-1, 3, 4, 20) == 3,
                "ancre disparue : même rangée");
        check(ScrollLogic.restoreRowForItem(10, 3, 4, 0) == -1,
                "aucune rangée : aucun index");

        // Défilement rapide glissable (0.7.2) : fraction du rail
        // proportionnelle à la position dans la liste.
        check(ScrollLogic.indexForFraction(0, 11000) == 0,
                "poignée en haut : premier élément");
        check(ScrollLogic.indexForFraction(1, 11000) == 10999,
                "poignée en bas : dernier élément");
        check(ScrollLogic.indexForFraction(0.5, 11000) == 5500,
                "poignée au milieu : élément médian (arrondi)");
        check(ScrollLogic.indexForFraction(-0.3, 100) == 0,
                "fraction négative bornée");
        check(ScrollLogic.indexForFraction(1.4, 100) == 99,
                "fraction > 1 bornée");
        check(ScrollLogic.indexForFraction(Double.NaN, 100) == 0,
                "fraction NaN traitée comme 0");
        check(ScrollLogic.indexForFraction(0.5, 0) == -1,
                "liste vide : aucun index");
        check(ScrollLogic.indexForFraction(0.5, 1) == 0,
                "un seul élément : index 0");
        check(Math.abs(ScrollLogic.fractionForIndex(0, 11000)) < 1e-9,
                "premier élément : fraction 0");
        check(Math.abs(ScrollLogic.fractionForIndex(10999, 11000) - 1)
                < 1e-9, "dernier élément : fraction 1");
        check(ScrollLogic.indexForFraction(
                ScrollLogic.fractionForIndex(4321, 11000), 11000) == 4321,
                "aller-retour index/fraction stable");
        check(ScrollLogic.fractionForIndex(5, 1) == 0,
                "un seul élément : fraction 0");
        check(ScrollLogic.scrollForFraction(0.25, 4000) == 1000,
                "ScrollView : quart du contenu");
        check(ScrollLogic.scrollForFraction(1, 4000) == 4000,
                "ScrollView : bas du contenu");
        check(Math.abs(ScrollLogic.fractionForScroll(1000, 4000) - 0.25)
                < 1e-9, "ScrollView : fraction du scrollY");
        check(ScrollLogic.fractionForScroll(100, 0) == 0,
                "ScrollView non défilable : fraction 0");

        // Bulle mois + articles : plage du mois dans la timeline
        // décroissante et graduations d'années du rail.
        java.util.Calendar cal = java.util.Calendar.getInstance();
        long[] dates = new long[7];
        int[][] ymd = {{2026, 11, 30}, {2026, 11, 15}, {2026, 11, 2},
                {2026, 10, 20}, {2025, 11, 5}, {2025, 0, 10},
                {2024, 5, 1}};
        for (int i = 0; i < ymd.length; i++) {
            cal.clear();
            cal.set(ymd[i][0], ymd[i][1], ymd[i][2], 12, 0, 0);
            dates[i] = cal.getTimeInMillis();
        }
        int[] dec = ScrollLogic.monthRange(dates, 1);
        check(dec != null && dec[0] == 0 && dec[1] == 3
                && dec[2] == 2026 && dec[3] == 11,
                "décembre 2026 : 3 articles, plage 0-3");
        int[] nov = ScrollLogic.monthRange(dates, 3);
        check(nov != null && nov[0] == 3 && nov[1] == 4
                && nov[3] == 10, "novembre 2026 : 1 article");
        int[] dec25 = ScrollLogic.monthRange(dates, 4);
        check(dec25 != null && dec25[2] == 2025 && dec25[3] == 11
                && dec25[1] - dec25[0] == 1,
                "même mois autre année : pas de fusion");
        check(ScrollLogic.monthRange(dates, 99)[0] == 6,
                "index hors liste borné au dernier mois");
        check(ScrollLogic.monthRange(new long[0], 0) == null,
                "timeline vide : pas de mois");
        List<int[]> ticks = ScrollLogic.yearTicks(dates);
        check(ticks.size() == 3 && ticks.get(0)[0] == 2026
                && ticks.get(0)[1] == 0 && ticks.get(1)[0] == 2025
                && ticks.get(1)[1] == 4 && ticks.get(2)[0] == 2024
                && ticks.get(2)[1] == 6,
                "années du rail : 2026, 2025, 2024 à leur premier index");
        check(ScrollLogic.yearTicks(new long[0]).isEmpty(),
                "timeline vide : aucune année");


        // ---- 0.5.0 vague 1 : nettoyage intelligent -------------------------
        int[] checker = new int[64 * 64];
        int[] uniform = new int[64 * 64];
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 64; x++) {
                checker[y * 64 + x] = ((x / 4 + y / 4) % 2 == 0) ? 230 : 25;
                uniform[y * 64 + x] = 128;
            }
        }
        check(SmartCleanLogic.laplacianVariance(checker, 64, 64)
                > SmartCleanLogic.laplacianVariance(uniform, 64, 64),
                "netteté : damier plus net qu'un fond uni");
        check(SmartCleanLogic.blurVerdict(
                SmartCleanLogic.analyzeGray(uniform, 64, 64))
                == SmartCleanLogic.BlurVerdict.INDETERMINATE_LOW_TEXTURE,
                "fond uni indéterminé, jamais flou");
        SmartCleanLogic.Candidate simA = new SmartCleanLogic.Candidate(
                "content://a", 3000, 4000, 3000, 1000, 0L, 0L, 500,
                SmartCleanLogic.BlurVerdict.SHARP, false);
        SmartCleanLogic.Candidate simB = new SmartCleanLogic.Candidate(
                "content://b", 2000, 2000, 1500, 2000, 3L, 7L, 400,
                SmartCleanLogic.BlurVerdict.SHARP, false);
        SmartCleanLogic.Candidate simFav = new SmartCleanLogic.Candidate(
                "content://c", 1000, 1000, 750, 3000, 1L, 1L, 100,
                SmartCleanLogic.BlurVerdict.SHARP, true);
        SmartCleanLogic.Candidate different = new SmartCleanLogic.Candidate(
                "content://d", 2000, 4000, 3000, 4000, -1L, -1L, 500,
                SmartCleanLogic.BlurVerdict.SHARP, false);
        check(SmartCleanLogic.areSimilar(simA, simB), "similaires visuels proches");
        check(!SmartCleanLogic.areSimilar(simA, different),
                "empreintes opposées non similaires");
        java.util.List<SmartCleanLogic.SimilarGroup> simGroups =
                SmartCleanLogic.groupSimilar(java.util.Arrays.asList(
                        simA, simB, simFav, different));
        check(simGroups.size() == 1 && simGroups.get(0).members.size() == 3,
                "groupe de similaires de 3");
        check(SmartCleanLogic.bestOf(simGroups.get(0).members) == simFav,
                "le favori est toujours la copie gardée");
        check(SmartCleanLogic.parseCacheLine(
                SmartCleanLogic.encodeCacheLine(simA)) != null,
                "cache nettoyage aller-retour");

        // ---- 0.5.0 vague 2 : coffre chiffré --------------------------------
        try {
            javax.crypto.SecretKey dek = VaultCryptoLogic.dekFromBytes(
                    VaultCryptoLogic.generateDek());
            byte[] plain = "photo secrète du coffre".getBytes("UTF-8");
            java.io.ByteArrayOutputStream encrypted =
                    new java.io.ByteArrayOutputStream();
            VaultCryptoLogic.StreamResult encResult = VaultCryptoLogic.encryptStream(
                    new java.io.ByteArrayInputStream(plain), encrypted, dek,
                    plain.length);
            java.io.ByteArrayOutputStream decrypted =
                    new java.io.ByteArrayOutputStream();
            VaultCryptoLogic.StreamResult decResult = VaultCryptoLogic.decryptStream(
                    new java.io.ByteArrayInputStream(encrypted.toByteArray()),
                    decrypted, dek, VaultCryptoLogic.MAGIC_VAULT_FILE);
            check(java.util.Arrays.equals(plain, decrypted.toByteArray()),
                    "coffre : chiffrement aller-retour");
            check(encResult.plainSha256Hex.equals(decResult.plainSha256Hex),
                    "coffre : empreinte du clair stable");
            byte[] blob = VaultCryptoLogic.encryptSmallBlob(dek, "index-v2", plain);
            check(java.util.Arrays.equals(plain,
                    VaultCryptoLogic.decryptSmallBlob(dek, "index-v2", blob)),
                    "coffre : index chiffré aller-retour");
            boolean tamperRejected = false;
            byte[] tampered = encrypted.toByteArray();
            tampered[tampered.length - 20] ^= 1;
            try {
                VaultCryptoLogic.decryptStream(
                        new java.io.ByteArrayInputStream(tampered),
                        new java.io.ByteArrayOutputStream(), dek,
                        VaultCryptoLogic.MAGIC_VAULT_FILE);
            } catch (Exception e) {
                tamperRejected = true;
            }
            check(tamperRejected, "coffre : altération détectée (GCM)");
            java.util.List<Integer> pattern = VaultCryptoLogic.normalizePattern(
                    java.util.Arrays.asList(0, 2, 8, 6));
            check(pattern != null && pattern.size() >= 4
                    && VaultCryptoLogic.isValidPattern(pattern),
                    "schéma : points intermédiaires insérés");
            byte[] salt = VaultCryptoLogic.randomBytes(16);
            String patternHash = VaultCryptoLogic.hashPattern(pattern, salt);
            check(patternHash != null && VaultCryptoLogic.verifyPattern(pattern,
                    VaultCryptoLogic.toHex(salt), patternHash),
                    "schéma : hash salé vérifiable");
            VaultCryptoLogic.ExportPreamble preamble =
                    VaultCryptoLogic.parseExportPreamble(
                            VaultCryptoLogic.encodeExportPreamble(
                                    VaultCryptoLogic.EXPORT_ITERATIONS, salt));
            check(preamble.iterations == VaultCryptoLogic.EXPORT_ITERATIONS,
                    "export coffre : préambule aller-retour");
            check(VaultCryptoLogic.isSafeExportEntryName("files/abc.jpg")
                    && !VaultCryptoLogic.isSafeExportEntryName("../abc.jpg"),
                    "export coffre : anti zip-slip");
        } catch (Exception e) {
            throw new AssertionError("coffre : " + e);
        }

        // ---- 0.5.0 vague 3 : souvenirs et lieux ----------------------------
        long souvenirNow = at("now.jpg", 2027, Calendar.JANUARY, 1, 12, 1, false)
                .dateMillis;
        MediaItem souvenir = at("souvenir.jpg", 2026, Calendar.JANUARY, 1, 12,
                1, false);
        MediaItem recent = at("recent.jpg", 2026, Calendar.DECEMBER, 30, 12,
                1, false);
        java.util.List<MemoriesLogic.MemoryGroup> memories =
                MemoriesLogic.memories(java.util.Arrays.asList(souvenir, recent),
                        souvenirNow);
        check(memories.size() == 1 && memories.get(0).yearsAgo == 1
                && memories.get(0).items.contains(souvenir),
                "souvenir il y a un an");
        check(!MemoriesLogic.isValidCoordinate(0, 0)
                && MemoriesLogic.isValidCoordinate(48.85, 2.35),
                "coordonnées : (0,0) rejeté");
        java.util.List<MemoriesLogic.PlaceGroup> places =
                MemoriesLogic.clusterPlaces(java.util.Arrays.asList(
                        new MemoriesLogic.LocatedMedia(souvenir, 48.850, 2.350),
                        new MemoriesLogic.LocatedMedia(recent, 48.851, 2.351),
                        new MemoriesLogic.LocatedMedia(plage, 43.300, 5.400)),
                        MemoriesLogic.DEFAULT_RADIUS_METERS);
        check(places.size() == 2, "lieux regroupés par proximité");
        check(MemoriesLogic.OCR_HONESTY.contains("Lens")
                || MemoriesLogic.OCR_HONESTY.length() > 20,
                "OCR : limite honnête écrite");

        // ---- 0.5.0 vague 4 : collages, pinceau, recadrage vidéo ------------
        for (int count = 2; count <= 9; count++) {
            for (CollageLogic.Layout layout : CollageLogic.layoutsFor(count)) {
                int[][] rects = CollageLogic.cellRects(layout, 1200, 900, 12);
                check(rects.length == count,
                        "collage " + count + " : cellules " + layout.id);
            }
        }
        check(CollageLogic.isValidCount(9) && !CollageLogic.isValidCount(10),
                "collage borné à 9 photos");
        int[] export = CollageLogic.exportSize(1f, 2400);
        check(export[0] == 2400 && export[1] == 2400, "collage export carré");
        java.util.List<BrushMaskLogic.Stroke> strokes = java.util.Arrays.asList(
                new BrushMaskLogic.Stroke(
                        BrushMaskLogic.stampsAlongSegment(0.2f, 0.5f, 0.8f, 0.5f,
                                0.08f, 0.5f, 1000, 750), false, 1f));
        check(BrushMaskLogic.weightAt(0.5f, 0.5f, strokes, 1000, 750) > 0.5f,
                "pinceau : poids au centre du trait");
        check(BrushMaskLogic.weightAt(0.5f, 0.05f, strokes, 1000, 750) == 0f,
                "pinceau : aucun poids loin du trait");
        check(BrushMaskLogic.exposureFactor(0f, 2f) == 1f,
                "pinceau : exposition identité hors masque");
        int[] crop = VideoCropLogic.cropRect(1920, 1080, 9f / 16f);
        check(crop != null && crop[2] % 2 == 0 && crop[3] == 1080,
                "recadrage vidéo 9:16 pair et centré");
        int[] coded = VideoCropLogic.displayToCoded(0, 0, 1080, 1920,
                1920, 1080, 90);
        check(coded[0] == 0 && coded[1] == 1079,
                "recadrage vidéo : rotation 90");
        check(VideoCropLogic.outputPtsUs(3_000_000, 1_000_000, 2.0) == 1_000_000,
                "recadrage vidéo : PTS vitesse 2x");

        // ---- 0.5.0 vague 5 : transition miniature --------------------------
        float[] fit = TransitionLogic.fitRect(4000, 3000, 1080, 2400);
        check(fit != null && Math.round(fit[2]) == 1080
                && Math.round(fit[3]) == 810, "transition : image contenue");
        float[] mid = TransitionLogic.lerpRect(new float[]{0, 0, 100, 100},
                new float[]{100, 200, 300, 300}, 0.5f);
        check(mid[0] == 50 && mid[2] == 200, "transition : interpolation");
        check(TransitionLogic.easeOut(0f) == 0f
                && TransitionLogic.easeOut(1f) == 1f, "transition : adoucissement");
        // 0.7.8 : recadrage sans déformation cellule -> photo entière.
        float[] cropSquare = TransitionLogic.cropRect(4000, 3000, 1f);
        check(cropSquare != null && Math.round(cropSquare[2]) == 3000
                && Math.round(cropSquare[0]) == 500
                && Math.round(cropSquare[3]) == 3000,
                "transition 0.7.8 : recadrage carré centré");
        float[] cropFull = TransitionLogic.cropRect(4000, 3000, 4f / 3f);
        check(cropFull != null && Math.round(cropFull[0]) == 0
                && Math.round(cropFull[2]) == 4000,
                "transition 0.7.8 : ratio natif sans recadrage");
        float[] cropPortrait = TransitionLogic.cropRect(3000, 4000, 1f);
        check(cropPortrait != null && Math.round(cropPortrait[1]) == 500
                && Math.round(cropPortrait[3]) == 3000,
                "transition 0.7.8 : portrait recadré centré");
        check(TransitionLogic.cropRect(0, 3000, 1f) == null
                && TransitionLogic.aspectOf(null) == 0f
                && Math.abs(TransitionLogic.aspectOf(
                        new float[]{0, 0, 200, 100}) - 2f) < 0.001f,
                "transition 0.7.8 : bornes recadrage");

        // ---- 0.5.2 : vidéo dans la carte swipe-and-clean -------------------
        check(SwipeVideoLogic.posterTimeUs(60_000) == 1_000_000L,
                "poster vidéo : 1 s sur longue vidéo");
        check(SwipeVideoLogic.posterTimeUs(3_000) == 300_000L,
                "poster vidéo : 10 % sur courte vidéo");
        check(SwipeVideoLogic.posterTimeUs(500) == 100_000L,
                "poster vidéo : plancher très courte vidéo");
        check(SwipeVideoLogic.posterTimeUs(0) == 1_000_000L,
                "poster vidéo : durée inconnue");
        check(SwipeVideoLogic.posterTimeUs(150) == 50_000L,
                "poster vidéo : jamais après la fin");
        check(SwipeVideoLogic.isTap(3f, -4f, 120L, 36f),
                "tap vidéo : petit geste bref");
        check(!SwipeVideoLogic.isTap(120f, 0f, 120L, 36f),
                "tap vidéo : swipe horizontal pas un tap");
        check(!SwipeVideoLogic.isTap(0f, -200f, 120L, 36f),
                "tap vidéo : swipe haut pas un tap");
        check(!SwipeVideoLogic.isTap(2f, 2f, 900L, 36f),
                "tap vidéo : appui long pas un tap");

        // ---- 0.7.12 : vitesses du lecteur vidéo -------------------------
        check(SwipeVideoLogic.speedAt(1) == 1f
                && SwipeVideoLogic.speedAt(0) == 0.5f
                && SwipeVideoLogic.speedAt(3) == 2f
                && SwipeVideoLogic.speedAt(4) == 0.5f
                && SwipeVideoLogic.speedAt(-1) == 2f,
                "vitesse vidéo : cycle borné 0,5/1/1,5/2");
        check(SwipeVideoLogic.nextSpeedIndex(1) == 2
                && SwipeVideoLogic.nextSpeedIndex(3) == 0
                && SwipeVideoLogic.nextSpeedIndex(-1) == 0,
                "vitesse vidéo : index suivant cyclique");
        check("0,5×".equals(SwipeVideoLogic.speedLabel(0.5f))
                && "1×".equals(SwipeVideoLogic.speedLabel(1f))
                && "1,5×".equals(SwipeVideoLogic.speedLabel(1.5f))
                && "2×".equals(SwipeVideoLogic.speedLabel(2f)),
                "vitesse vidéo : libellés français");

        // ---- 0.7.4 : rotation vidéo swipe-and-clean ----------------------
        // MediaPlayer applique déjà la rotation métadonnée et
        // rapporte les dimensions pivotées : aucune re-rotation.
        // Carte portrait 1000x1800 dans tous les cas ci-dessous.
        float[] fit90 = SwipeVideoLogic.textureFit(1000, 1800,
                1080, 1920, 1920, 1080, 90);
        check(fit90[2] == 0f,
                "vidéo swipe : portrait 90 déjà pivotée, pas de double rotation");
        check(Math.abs(fit90[0] - 1f) < 0.001f
                && Math.abs(fit90[1] - 0.9877f) < 0.001f,
                "vidéo swipe : portrait 90 cadrée 1000x1778 dans la carte");
        float[] fit270 = SwipeVideoLogic.textureFit(1000, 1800,
                1080, 1920, 1920, 1080, 270);
        check(fit270[2] == 0f && Math.abs(fit270[0] - fit90[0]) < 0.001f
                && Math.abs(fit270[1] - fit90[1]) < 0.001f,
                "vidéo swipe : portrait 270 déjà pivotée, même cadrage");
        float[] fit0 = SwipeVideoLogic.textureFit(1000, 1800,
                1920, 1080, 1920, 1080, 0);
        check(fit0[2] == 0f && Math.abs(fit0[0] - 1f) < 0.001f
                && Math.abs(fit0[1] - 0.3125f) < 0.001f,
                "vidéo swipe : paysage 0 cadrée 1000x562");
        float[] fit180 = SwipeVideoLogic.textureFit(1000, 1800,
                1920, 1080, 1920, 1080, 180);
        check(fit180[2] == 0f && Math.abs(fit180[0] - fit0[0]) < 0.001f
                && Math.abs(fit180[1] - fit0[1]) < 0.001f,
                "vidéo swipe : 180 appliquée par le lecteur, pas re-pivotée");
        // Vidéo codée portrait pivotée 90 : affichage paysage.
        float[] fitCodedPortrait = SwipeVideoLogic.textureFit(1000, 1800,
                1920, 1080, 1080, 1920, 90);
        check(fitCodedPortrait[2] == 0f
                && Math.abs(fitCodedPortrait[0] - 1f) < 0.001f
                && Math.abs(fitCodedPortrait[1] - 0.3125f) < 0.001f,
                "vidéo swipe : codée portrait 90, affichage paysage cadré");
        // Décodeur qui n'aurait pas pivoté : lecteur = dimensions
        // codées, on pivote nous-mêmes, empreinte bornée.
        float[] fitManual = SwipeVideoLogic.textureFit(1000, 1800,
                1920, 1080, 1920, 1080, 90);
        check(fitManual[2] == 90f,
                "vidéo swipe : lecteur non pivoté, rotation manuelle 90");
        check(Math.abs(1800f * fitManual[1] - 1000f) < 1f
                && Math.abs(1000f * fitManual[0] - 1777.8f) < 1f,
                "vidéo swipe : rotation manuelle, empreinte 1000x1778");
        float[] fitManual270 = SwipeVideoLogic.textureFit(1000, 1800,
                1920, 1080, 1920, 1080, 270);
        check(fitManual270[2] == 270f,
                "vidéo swipe : lecteur non pivoté, rotation manuelle 270");
        // Dimensions codées inconnues : confiance au lecteur.
        float[] fitUnknown = SwipeVideoLogic.textureFit(1000, 1800,
                1080, 1920, 0, 0, 90);
        check(fitUnknown[2] == 0f
                && Math.abs(fitUnknown[0] - fit90[0]) < 0.001f,
                "vidéo swipe : codées inconnues, cadrage lecteur sans rotation");
        check(SwipeVideoLogic.normalizeRotation(-90) == 270
                && SwipeVideoLogic.normalizeRotation(450) == 90,
                "vidéo swipe : rotation normalisée");

        // ---- 0.7.4 : voiles colorés du swipe & clean ----------------------
        check(SwipeVideoLogic.veilStrength(0f, 300f) == 0f,
                "voile swipe : repos = aucun voile");
        check(Math.abs(SwipeVideoLogic.veilStrength(150f, 300f) - 0.5f) < 0.001f
                && Math.abs(SwipeVideoLogic.veilStrength(-150f, 300f) - 0.5f) < 0.001f,
                "voile swipe : proportionnel, gauche comme droite");
        check(SwipeVideoLogic.veilStrength(300f, 300f) == 1f
                && SwipeVideoLogic.veilStrength(900f, 300f) == 1f,
                "voile swipe : plein au seuil et au-delà");
        check(SwipeVideoLogic.veilStrength(100f, 0f) == 0f,
                "voile swipe : seuil nul sans voile");
        check(SwipeVideoLogic.veilAlpha(0f) == 0f
                && Math.abs(SwipeVideoLogic.veilAlpha(1f) - 0.88f) < 0.001f
                && Math.abs(SwipeVideoLogic.veilAlpha(0.5f) - 0.44f) < 0.001f
                && SwipeVideoLogic.veilAlpha(2f) == SwipeVideoLogic.veilAlpha(1f),
                "voile swipe : opacité proportionnelle jusqu'à pleine");

        // ---- 0.7.5 : clé du rond central du swipe -------------------------
        check(SwipeVideoLogic.badgeKey("KEEP", false).equals("KEEP")
                && SwipeVideoLogic.badgeKey("DELETE", false).equals("DELETE")
                && SwipeVideoLogic.badgeKey("FAVORITE", false)
                        .equals("FAVORITE"),
                "rond swipe : clé par décision en session normale");
        check(SwipeVideoLogic.badgeKey("FAVORITE", true)
                        .equals("FAVORITE-ephemeral")
                && !SwipeVideoLogic.badgeKey("FAVORITE", true)
                        .equals(SwipeVideoLogic.badgeKey("FAVORITE", false)),
                "rond swipe : horloge captures distincte du cœur");
        check(!SwipeVideoLogic.badgeKey("KEEP", false)
                        .equals(SwipeVideoLogic.badgeKey("DELETE", false)),
                "rond swipe : droite et gauche ont des clés distinctes");

        // ---- 0.7.7 : lecteur vidéo swipe (son + barre) -------------------
        check(SwipeVideoLogic.seekFraction(10f, 210f, 10f) == 0f
                && SwipeVideoLogic.seekFraction(105f, 210f, 10f) == 0.5f
                && SwipeVideoLogic.seekFraction(210f, 210f, 10f) == 1f,
                "barre vidéo : fraction début/milieu/fin");
        check(SwipeVideoLogic.seekFraction(-50f, 210f, 10f) == 0f
                && SwipeVideoLogic.seekFraction(999f, 210f, 10f) == 1f
                && SwipeVideoLogic.seekFraction(50f, 15f, 10f) == 0f,
                "barre vidéo : fraction bornée, largeur inutilisable");
        check(SwipeVideoLogic.seekPositionMs(0f, 60_000) == 0
                && SwipeVideoLogic.seekPositionMs(0.5f, 60_000) == 30_000
                && SwipeVideoLogic.seekPositionMs(1f, 60_000) == 60_000
                && SwipeVideoLogic.seekPositionMs(2f, 60_000) == 60_000
                && SwipeVideoLogic.seekPositionMs(0.5f, 0) == 0,
                "barre vidéo : position seek bornée");
        check(SwipeVideoLogic.playedFraction(0, 60_000) == 0f
                && SwipeVideoLogic.playedFraction(30_000, 60_000) == 0.5f
                && SwipeVideoLogic.playedFraction(90_000, 60_000) == 1f
                && SwipeVideoLogic.playedFraction(1_000, 0) == 0f,
                "barre vidéo : fraction écoulée bornée");

        // ---- 0.7.6 : sélection visible des copies en trop ------------------
        check(CleanLogic.groupSelectionState(0, 2) == CleanLogic.GROUP_NONE
                && CleanLogic.groupSelectionState(1, 2)
                        == CleanLogic.GROUP_PARTIAL
                && CleanLogic.groupSelectionState(2, 2)
                        == CleanLogic.GROUP_ALL
                && CleanLogic.groupSelectionState(0, 0)
                        == CleanLogic.GROUP_NONE,
                "groupes : état rien/partiel/tout");
        java.util.Set<String> review = new LinkedHashSet<>();
        check(CleanLogic.toggleOne(review, "a") && review.contains("a"),
                "groupes : toucher une copie la sélectionne");
        check(!CleanLogic.toggleOne(review, "a") && review.isEmpty(),
                "groupes : retoucher la copie la désélectionne");
        review.add("autre-groupe");
        check(CleanLogic.toggleGroup(review,
                        java.util.Arrays.asList("a", "b"))
                && review.contains("a") && review.contains("b")
                && review.contains("autre-groupe"),
                "groupes : bouton sélectionne tout le groupe");
        check(!CleanLogic.toggleGroup(review,
                        java.util.Arrays.asList("a", "b"))
                && !review.contains("a") && !review.contains("b")
                && review.contains("autre-groupe"),
                "groupes : rebouton désélectionne le groupe seul");
        review.add("a");
        check(CleanLogic.toggleGroup(review,
                        java.util.Arrays.asList("a", "b"))
                && review.contains("a") && review.contains("b"),
                "groupes : partiel, bouton complète la sélection");
        check(!CleanLogic.toggleGroup(review, new ArrayList<>()),
                "groupes : aucune copie éligible, rien à basculer");

        // ---- 0.6.0 : sticker en appui long --------------------------------
        check(StickerLogic.alphaForConfidence(0f) == 0,
                "sticker : confiance nulle = transparent");
        check(StickerLogic.alphaForConfidence(1f) == 255,
                "sticker : confiance pleine = opaque");
        int midAlpha = StickerLogic.alphaForConfidence(0.5f);
        check(midAlpha > 100 && midAlpha < 155,
                "sticker : bord doux à mi-confiance");
        // 0.7.10 : sticker = sujet seul, aucune bande blanche.
        // Fond blanc hors sujet -> transparent ; bord partiel ->
        // couleur d'origine, alpha partiel, aucun mélange de blanc.
        int[] stickerSource = new int[81];
        java.util.Arrays.fill(stickerSource, 0xFFFFFFFF);
        stickerSource[4 * 9 + 4] = 0xFF204060;
        stickerSource[4 * 9 + 5] = 0xFF204060;
        int[] stickerAlpha = new int[81];
        stickerAlpha[4 * 9 + 4] = 255;
        stickerAlpha[4 * 9 + 5] = 128;
        int[] bounds = StickerLogic.bounds(stickerAlpha, 9, 9, 1);
        check(bounds != null && bounds[0] == 3 && bounds[1] == 3
                && bounds[2] == 7 && bounds[3] == 6,
                "0.7.10 : bornes du sujet seul + marge");
        int[] composed = StickerLogic.composeSubjectPixels(
                stickerSource, stickerAlpha, 9, 9, bounds);
        check(composed.length == 12
                && composed[1 * 4 + 1] == 0xFF204060
                && composed[1 * 4 + 2] == 0x80204060,
                "0.7.10 : sujet et bord antialiasé sans blanc ajouté");
        boolean onlySubject = true;
        for (int px : composed) {
            if (px != 0 && px != 0xFF204060 && px != 0x80204060) {
                onlySubject = false;
            }
        }
        check(onlySubject,
                "0.7.10 : fond blanc devenu transparent, zéro bande");
        check(StickerLogic.composeSubjectPixels(null, stickerAlpha,
                        9, 9, bounds).length == 0
                && StickerLogic.composeSubjectPixels(stickerSource,
                        null, 9, 9, bounds).length == 0
                && StickerLogic.composeSubjectPixels(stickerSource,
                        stickerAlpha, 9, 9, null).length == 0
                && StickerLogic.composeSubjectPixels(stickerSource,
                        stickerAlpha, 0, 9, bounds).length == 0,
                "0.7.10 : composition invalide = vide, pas de crash");
        check(StickerLogic.bounds(new int[9], 3, 3, 0) == null,
                "sticker : masque vide sans bornes");
        float[] halfMask = new float[100];
        for (int i = 0; i < 50; i++) halfMask[i] = 0.9f;
        check(Math.abs(StickerLogic.subjectFraction(halfMask) - 0.5f) < 0.001f,
                "sticker : fraction sujet");
        check(StickerLogic.isUsableSubject(0.5f), "sticker : sujet usable");
        check(!StickerLogic.isUsableSubject(0.0001f),
                "sticker : sujet minuscule refusé");
        check(!StickerLogic.isUsableSubject(0.999f),
                "sticker : image entière refusée");
        int[] fitSticker = StickerLogic.fitDimensions(4000, 3000);
        check(fitSticker[0] == 1600 && fitSticker[1] == 1200,
                "sticker : image bornée à 1600 depuis 0.6.1");
        int[] fitSmall = StickerLogic.fitDimensions(800, 600);
        check(fitSmall[0] == 800 && fitSmall[1] == 600,
                "sticker : petite image inchangée");
        String stickerName = StickerLogic.fileName(0L);
        check(stickerName.startsWith("Sticker_")
                && stickerName.endsWith(".png")
                && stickerName.length() == 27,
                "sticker : nom de fichier daté");
        check(StickerLogic.largestSubject(
                new int[]{10, 50, 30}, new int[]{10, 20, 30}) == 1,
                "sticker : plus grand sujet en premier");
        check(StickerLogic.largestSubject(new int[0], new int[0]) == -1,
                "sticker : aucun sujet");

        // ---- 0.6.1 : processus isolé + journal anti-crash natif ----------
        try {
            java.util.List<float[]> masks = new ArrayList<>();
            masks.add(new float[]{0f, 0.5f, 1f, 0.25f});
            masks.add(new float[]{1f, 1f, 0f, 0f});
            byte[] encoded = StickerLogic.encodeMasks(2, 2, masks);
            StickerLogic.MaskSet decoded = StickerLogic.decodeMasks(encoded);
            check(decoded != null && decoded.width == 2
                    && decoded.height == 2 && decoded.masks.size() == 2
                    && decoded.masks.get(0)[2] == 1f
                    && decoded.masks.get(1)[0] == 1f,
                    "0.6.1 : masques aller-retour entre processus");
            check(StickerLogic.decodeMasks(new byte[4]) == null,
                    "0.6.1 : masques tronqués refusés");
            byte[] corrupt = encoded.clone();
            corrupt[0] = 0;
            check(StickerLogic.decodeMasks(corrupt) == null,
                    "0.6.1 : masques corrompus refusés");
            byte[] truncated = java.util.Arrays.copyOf(encoded,
                    encoded.length - 4);
            check(StickerLogic.decodeMasks(truncated) == null,
                    "0.6.1 : masque incomplet refusé");
        } catch (java.io.IOException e) {
            check(false, "0.6.1 : encodage masques sans exception");
        }
        String marker = CrashLogic.stickerMarker(123456L, 1600, 1200);
        int[] markerDims = CrashLogic.parseStickerMarker(marker);
        check(markerDims != null && markerDims[0] == 1600
                && markerDims[1] == 1200,
                "0.6.1 : marqueur détourage relu");
        check(CrashLogic.parseStickerMarker("nimporte quoi") == null,
                "0.6.1 : marqueur illisible refusé");
        check(CrashLogic.parseStickerMarker(null) == null,
                "0.6.1 : marqueur absent refusé");
        // 0.6.2 : codes d'erreur exacts journalisés/affichés.
        check(StickerLogic.errorDetail("ApiException", 17, "API unavailable")
                        .equals("ApiException (code 17) : API unavailable"),
                "0.6.2 : détail ApiException avec code");
        check(StickerLogic.errorDetail("MlKitException", 14, null)
                        .equals("MlKitException (code 14)"),
                "0.6.2 : détail MlKitException sans message");
        check(StickerLogic.errorDetail(null, null, "  ")
                        .equals("Erreur inconnue"),
                "0.6.2 : détail vide honnête");
        check(StickerLogic.errorDetail("IllegalStateException", null,
                        "MlKitContext has not been initialized")
                        .contains("has not been initialized"),
                "0.6.2 : cause init ML Kit lisible");
        check(StickerLogic.installStateName(5).equals("STATE_COMPLETED")
                        && StickerLogic.installStateName(6)
                                .equals("STATE_FAILED")
                        && StickerLogic.installStateName(99)
                                .equals("STATE_99"),
                "0.6.2 : états ModuleInstall nommés");
        String interruption = CrashLogic.interruptionEntry(
                "2027-01-01 17:43:00", "0.6.1 (19)", "sticker",
                "processus de détourage interrompu",
                "crash natif content://media/123 /storage/emulated/0/x.jpg");
        check(interruption.contains("sticker")
                && interruption.contains("processus de détourage")
                && !interruption.contains("content://media/123")
                && !interruption.contains("/storage/emulated"),
                "0.6.1 : interruption journal sans URI ni chemin");
        String journal061 = CrashLogic.appendEntry("", interruption);
        check(CrashLogic.splitEntries(journal061).size() == 1,
                "0.6.1 : interruption dans le journal");

        // 0.6.3 : interaction coffre (tap miniature sans effet).
        check(VaultLogic.tapAction(true, false, 0, 1) == VaultLogic.TAP_OPEN,
                "0.6.3 : tap coffre élément unique ouvre");
        check(VaultLogic.tapAction(false, false, 0, 3)
                        == VaultLogic.TAP_TOGGLE_SELECTION,
                "0.6.3 : tap coffre en sélection bascule");
        check(VaultLogic.tapAction(true, true, 0, 1)
                        == VaultLogic.TAP_IGNORE_OPENING,
                "0.6.3 : double tap coffre ignoré");
        check(VaultLogic.tapAction(true, false, 1, 1) == VaultLogic.TAP_ERROR
                        && VaultLogic.tapAction(true, false, 0, 0)
                        == VaultLogic.TAP_ERROR,
                "0.6.3 : tap coffre position invalide = erreur dite");
        check(VaultLogic.longAction(true, 0, 1) == VaultLogic.LONG_MENU,
                "0.6.3 : appui long coffre ouvre le menu");
        check(VaultLogic.longAction(false, 0, 3)
                        == VaultLogic.LONG_DRAG_SELECTION,
                "0.6.3 : appui long coffre en sélection glisse");
        check(VaultLogic.longAction(true, -1, 1) == VaultLogic.LONG_ERROR,
                "0.6.3 : appui long coffre invalide = erreur dite");
        check(!VaultLogic.dragTouchConsumes(VaultLogic.ACTION_DOWN, true)
                        && VaultLogic.dragIsStale(VaultLogic.ACTION_DOWN, true),
                "0.6.3 : DOWN jamais avalé par un glisser hérité");
        check(VaultLogic.dragTouchConsumes(VaultLogic.ACTION_MOVE, true)
                        && VaultLogic.dragTouchConsumes(VaultLogic.ACTION_UP, true)
                        && VaultLogic.dragTouchConsumes(
                                VaultLogic.ACTION_CANCEL, true),
                "0.6.3 : glisser en cours consomme MOVE/UP/CANCEL");
        check(!VaultLogic.dragTouchConsumes(VaultLogic.ACTION_MOVE, false)
                        && !VaultLogic.dragIsStale(VaultLogic.ACTION_DOWN, false),
                "0.6.3 : sans glisser, rien n'est consommé");

        // 0.6.4 : initialisation ML Kit exactement une fois.
        check(StickerLogic.isAlreadyInitialized("IllegalStateException",
                        "MlKitContext is already initialized"),
                "0.6.4 : already initialized = succès, pas encadré");
        check(!StickerLogic.isAlreadyInitialized("IllegalStateException",
                        "MlKitContext has not been initialized"),
                "0.6.4 : not initialized reste une erreur");
        check(!StickerLogic.isAlreadyInitialized("ApiException",
                        "already initialized")
                        && !StickerLogic.isAlreadyInitialized(
                                "IllegalStateException", null)
                        && !StickerLogic.isAlreadyInitialized(null,
                                "already initialized"),
                "0.6.4 : cas bénin strictement borné");
        check(StickerLogic.shouldInitialize(false)
                        && !StickerLogic.shouldInitialize(true),
                "0.6.4 : garde init une fois par processus");


        // 0.6.5 : échelle des moteurs sticker (ML Kit -> U²-Netp).
        check(StickerLogic.nextEngine(StickerLogic.ENGINE_MLKIT)
                        == StickerLogic.ENGINE_U2NET
                        && StickerLogic.nextEngine(
                                StickerLogic.ENGINE_U2NET) == -1,
                "0.6.5 : échelle ML Kit puis U²-Netp, puis épuisée");
        check(StickerLogic.shouldFallback(StickerLogic.ENGINE_MLKIT, true)
                        && !StickerLogic.shouldFallback(
                                StickerLogic.ENGINE_MLKIT, false)
                        && !StickerLogic.shouldFallback(
                                StickerLogic.ENGINE_U2NET, true),
                "0.6.5 : bascule seulement si éligible et moteur restant");
        int[] fitMlkit = StickerLogic.fitDimensions(1600, 1200,
                StickerLogic.MLKIT_MAX_DIMENSION);
        check(fitMlkit[0] == 1024 && fitMlkit[1] == 768
                        && StickerLogic.fitDimensions(800, 600,
                                StickerLogic.MLKIT_MAX_DIMENSION)[0] == 800,
                "0.6.5 : image ML Kit bornée à 1024, petites intactes");
        check(Math.abs(StickerLogic.u2netNormalize(0, 255)
                        - (1f - 0.485f) / 0.229f) < 1e-6f
                        && Math.abs(StickerLogic.u2netNormalize(1, 0)
                                - (0f - 0.456f) / 0.224f) < 1e-6f
                        && StickerLogic.u2netNormalize(9, 128)
                                == StickerLogic.u2netNormalize(2, 128),
                "0.6.5 : normalisation U²-Netp ImageNet, canal borné");
        float[] normalized = StickerLogic.normalizeMask(
                new float[]{0.2f, 0.6f, 1.0f});
        check(normalized[0] == 0f && Math.abs(normalized[1] - 0.5f) < 1e-6f
                        && normalized[2] == 1f,
                "0.6.5 : masque U²-Netp normalisé min-max");
        float[] flat = StickerLogic.normalizeMask(new float[]{0.7f, 0.7f});
        check(flat[0] == 0.7f && flat[1] == 0.7f
                        && StickerLogic.normalizeMask(null).length == 0,
                "0.6.5 : masque plat sans division par zéro");
        float[] resized = StickerLogic.resizeMask(
                new float[]{0f, 1f, 1f, 0f}, 2, 2, 3, 3);
        check(resized.length == 9 && resized[0] == 0f && resized[2] == 1f
                        && Math.abs(resized[4] - 0.5f) < 1e-6f
                        && resized[8] == 0f,
                "0.6.5 : masque redimensionné en bilinéaire, coins alignés");
        float[] sameSize = StickerLogic.resizeMask(
                new float[]{0.1f, 0.9f}, 2, 1, 2, 1);
        check(sameSize[0] == 0.1f && sameSize[1] == 0.9f
                        && StickerLogic.resizeMask(null, 2, 2, 3, 3)
                                .length == 0
                        && StickerLogic.resizeMask(new float[]{1f},
                                2, 2, 3, 3).length == 0,
                "0.6.5 : masque même taille copié, entrées invalides vides");


        // 0.7.0 : Captures éphémères (délais, programmation, collections).
        check(EphemeralLogic.delayLabel(45).equals("45 minutes")
                        && EphemeralLogic.delayLabel(120).equals("2 heures")
                        && EphemeralLogic.delayLabel(4320).equals("3 jours")
                        && EphemeralLogic.delayLabel(1440).equals("1 jour")
                        && EphemeralLogic.delayLabel(60).equals("1 heure")
                        && EphemeralLogic.delayLabel(0).equals("1 minute")
                        && EphemeralLogic.delayLabel(90).equals("90 minutes"),
                "0.7.0 : libellés de délais");
        check(EphemeralLogic.delayParts(45)[0].equals("45")
                        && EphemeralLogic.delayParts(4320)[1].equals("jours")
                        && EphemeralLogic.clampDelayMinutes(999999999L)
                                == EphemeralLogic.MAX_DELAY_MIN,
                "0.7.0 : parties de délai et bornes");
        check(EphemeralLogic.dueAt(1000L, 45) == 1000L + 45L * 60000L
                        && EphemeralLogic.countdownLabel(
                                1000L + 44L * 60000L, 1000L)
                                .equals("dans 44 min")
                        && EphemeralLogic.countdownLabel(
                                1000L + 119L * 60000L, 1000L)
                                .contains("1 h")
                        && EphemeralLogic.countdownLabel(500L, 1000L)
                                .equals("échéance atteinte"),
                "0.7.0 : échéance et compte à rebours");
        java.util.List<EphemeralLogic.Scheduled> sched =
                new java.util.ArrayList<>();
        sched = EphemeralLogic.upsert(sched, new EphemeralLogic.Scheduled(
                "content://media/1", "Screenshot_a.png", 1000, 100, 5000, 0));
        sched = EphemeralLogic.upsert(sched, new EphemeralLogic.Scheduled(
                "content://media/2", "Screenshot_b.png", 2000, 100, 3000, 0));
        sched = EphemeralLogic.upsert(sched, new EphemeralLogic.Scheduled(
                "content://media/1", "Screenshot_a.png", 1000, 100, 9000, 0));
        check(sched.size() == 2 && sched.get(0).dueMillis == 3000
                        && EphemeralLogic.nextDue(sched) == 3000
                        && EphemeralLogic.pendingCount(sched) == 2
                        && EphemeralLogic.pendingBytes(sched) == 3000,
                "0.7.0 : programmation unique par capture, triée");
        check(EphemeralLogic.dueItems(sched, 4000).size() == 1
                        && EphemeralLogic.dueItems(sched, 10000).size() == 2
                        && EphemeralLogic.remove(sched,
                                "content://media/2").size() == 1,
                "0.7.0 : échéances atteintes et annulation");
        String encoded = EphemeralLogic.encodeScheduled(sched);
        java.util.List<EphemeralLogic.Scheduled> decoded =
                EphemeralLogic.decodeScheduled(encoded + "\nligne\tcassée");
        check(decoded.size() == 2
                        && decoded.get(1).name.equals("Screenshot_a.png")
                        && EphemeralLogic.decodeScheduled("").isEmpty()
                        && EphemeralLogic.decodeScheduled(null).isEmpty(),
                "0.7.0 : encodage programmations, lignes cassées ignorées");
        EphemeralLogic.Collection col =
                new EphemeralLogic.Collection("Jeux");
        check(EphemeralLogic.toggleInCollection(col, "content://media/1")
                        && !EphemeralLogic.toggleInCollection(col,
                                "content://media/1")
                        && col.uris.isEmpty(),
                "0.7.0 : bascule collection");
        col.uris.add("content://media/9");
        java.util.List<EphemeralLogic.Collection> cols =
                EphemeralLogic.decodeCollections(
                        EphemeralLogic.encodeCollections(
                                java.util.Collections.singletonList(col)));
        check(cols.size() == 1 && cols.get(0).name.equals("Jeux")
                        && cols.get(0).uris.contains("content://media/9")
                        && EphemeralLogic.findCollection(cols, "jeux") != null,
                "0.7.0 : encodage collections illimitées");
        MediaItem shot = new MediaItem("content://media/5",
                "Screenshot_20270101.png", "b", "Screenshots",
                "Pictures/Screenshots/", "image/png",
                1767225600000L, 5000, 1080, 2400, 0, false, false);
        check(EphemeralLogic.matchesSearch(shot, "screenshot", null, null)
                        && EphemeralLogic.matchesSearch(shot, "facture",
                                "Facture EDF 42 euros", null)
                        && !EphemeralLogic.matchesSearch(shot, "facture",
                                null, null)
                        && EphemeralLogic.matchesSearch(shot, "jeux", null,
                                java.util.Collections.singletonList("Jeux")),
                "0.7.0 : recherche nom, OCR, collection");
        check(EphemeralLogic.inFilter(shot, EphemeralLogic.FILTER_ALL, sched)
                        && !EphemeralLogic.inFilter(shot,
                                EphemeralLogic.FILTER_SCHEDULED, sched)
                        && EphemeralLogic.inFilter(shot,
                                EphemeralLogic.FILTER_KEPT, sched),
                "0.7.0 : filtres grille captures");
        long monthly = EphemeralLogic.nextMonthlyReminder(1767225600000L);
        check(monthly > 1767225600000L
                        && EphemeralLogic.statsLabel(308, 125000000L,
                                65000000L).contains("308")
                        && EphemeralLogic.looksLikeScreenshotsFolder(
                                "Screenshots")
                        && !EphemeralLogic.looksLikeScreenshotsFolder(
                                "Camera"),
                "0.7.0 : rappel mensuel, stats, dossier captures");
        check(MemoriesLogic.OCR_HONESTY.contains("Captures éphémères"),
                "0.7.0 : OCR captures annoncé honnêtement");

        // 0.7.1 flèches remplacées en 0.7.2 par la poignée
        // glissable : tests proportionnels plus haut.

        // 0.7.1 lot 1 : verrou d'application.
        check(!AppLockLogic.expired(true, true, 1000L, 1000L + 30_000L)
                        && AppLockLogic.expired(true, true, 1000L,
                                1000L + 30_001L)
                        && !AppLockLogic.expired(false, true, 1000L,
                                999_999L)
                        && !AppLockLogic.expired(true, false, 1000L,
                                999_999L)
                        && !AppLockLogic.expired(true, true, 0L, 999_999L),
                "0.7.1 : délai de grâce verrou 30 s");
        check(AppLockLogic.secondaryMustClose(true, true, false, 0L, 0L)
                        && !AppLockLogic.secondaryMustClose(true, true,
                                true, 1000L, 2000L)
                        && AppLockLogic.secondaryMustClose(true, true,
                                true, 1000L, 1000L + 31_000L)
                        && !AppLockLogic.secondaryMustClose(false, true,
                                false, 0L, 999_999L),
                "0.7.1 : éditeurs fermés si verrou expiré ou session "
                        + "jamais déverrouillée");

        // 0.7.1 lot 2 : contraste texte sur accent.
        check(ThemeLogic.onAccentFor(0xFFFF6D00) == 0xFF141418
                        && ThemeLogic.onAccentFor(0xFFC49000) == 0xFF141418
                        && ThemeLogic.onAccentFor(0xFF00A651) == 0xFF141418
                        && ThemeLogic.onAccentFor(0xFF7C4DFF) == 0xFFFFFFFF,
                "0.7.1 : texte noir sur Orange/Ambre/Vert, blanc sur Violet");
        check(ThemeLogic.contrastRatio(0xFFFF6D00, 0xFF141418) >= 4.5
                        && ThemeLogic.contrastRatio(0xFFC49000, 0xFF141418)
                                >= 4.5
                        && ThemeLogic.contrastRatio(0xFF00A651, 0xFF141418)
                                >= 4.5,
                "0.7.1 : contraste >= 4,5:1 sur les accents clairs");

        // 0.7.1 lot 2 : albums sans nom, sélection partielle du jour.
        check("Camera".equals(MediaLogic.albumDisplayName("Camera",
                        "DCIM/Camera/"))
                        && "Screenshots".equals(MediaLogic.albumDisplayName(
                                "", "Pictures/Screenshots/"))
                        && "Sans nom".equals(MediaLogic.albumDisplayName(
                                null, null))
                        && "Sans nom".equals(MediaLogic.albumDisplayName(
                                "  ", "/")),
                "0.7.1 : nom d'album de repli");
        java.util.Set<String> partialSel =
                new java.util.HashSet<String>();
        partialSel.add(plage.uri);
        java.util.List<MediaItem> dayGroup =
                new java.util.ArrayList<MediaItem>();
        dayGroup.add(plage);
        dayGroup.add(foret);
        check(SelectionLogic.isGroupPartiallySelected(partialSel, dayGroup)
                        && !SelectionLogic.isGroupPartiallySelected(
                                new java.util.HashSet<String>(), dayGroup),
                "0.7.1 : sélection partielle du jour détectée");


        // ---- 0.7.3 : collage compact, zoom par case -------------------
        check(CollageLogic.previewBoxHeightPx(1080, 2400) == 960,
                "0.7.3 : aperçu portrait borné à 40 %");
        check(CollageLogic.previewBoxHeightPx(2400, 1080) == 670,
                "0.7.3 : aperçu paysage borné à 62 %");
        int[] cover = CollageLogic.coverSourceRect(4000, 3000, 500, 500);
        int[] plain = CollageLogic.transformedSourceRect(
                4000, 3000, 500, 500, 1f, 0.5f, 0.5f);
        check(java.util.Arrays.equals(cover, plain),
                "0.7.3 : zoom 1 = cover centré");
        int[] zoomed = CollageLogic.transformedSourceRect(
                4000, 3000, 500, 500, 2f, 0.5f, 0.5f);
        check(zoomed[2] == cover[2] / 2 && zoomed[3] == cover[3] / 2
                        && zoomed[0] > cover[0] && zoomed[1] > cover[1],
                "0.7.3 : zoom 2 = recadrage moitié centré");
        int[] clampedRect = CollageLogic.transformedSourceRect(
                4000, 3000, 500, 500, 5f, 0f, 1f);
        check(clampedRect[0] == 0 && clampedRect[1] + clampedRect[3] == 3000
                        && clampedRect[0] + clampedRect[2] <= 4000,
                "0.7.3 : centre borné, aucun vide dans la case");
        check(CollageLogic.clampZoom(99f) == CollageLogic.MAX_CELL_ZOOM
                        && CollageLogic.clampZoom(Float.NaN) == 1f
                        && CollageLogic.clampZoom(0.5f) == 1f,
                "0.7.3 : zoom borné 1..5");
        float[] panned = CollageLogic.pannedCenter(
                4000, 3000, 500, 500, 2f, 0.5f, 0.5f, 100f, 0f);
        check(panned[0] < 0.5f && Math.abs(panned[1] - 0.5f) < 0.001f,
                "0.7.3 : glisser à droite déplace la photo à droite");
        float[] panLimit = CollageLogic.pannedCenter(
                4000, 3000, 500, 500, 2f, 0.5f, 0.5f, 100000f, 100000f);
        int[] panRect = CollageLogic.transformedSourceRect(
                4000, 3000, 500, 500, 2f, panLimit[0], panLimit[1]);
        check(panRect[0] == 0 && panRect[1] == 0,
                "0.7.3 : déplacement borné aux bords");
        float[] pinch = CollageLogic.pinchedTransform(
                4000, 3000, 500, 500, 1f, 0.5f, 0.5f, 2f, 250f, 250f);
        check(pinch[0] == 2f && Math.abs(pinch[1] - 0.5f) < 0.01f
                        && Math.abs(pinch[2] - 0.5f) < 0.01f,
                "0.7.3 : pincement centré garde le centre");
        float[] pinchCorner = CollageLogic.pinchedTransform(
                4000, 3000, 500, 500, 1f, 0.5f, 0.5f, 2f, 0f, 0f);
        check(pinchCorner[1] < 0.5f && pinchCorner[2] < 0.5f,
                "0.7.3 : pincement coin haut-gauche zoome sur le coin");
        float[] dt = CollageLogic.doubleTapTransform(
                4000, 3000, 500, 500, 1f, 250f, 250f);
        check(dt[0] == CollageLogic.DOUBLE_TAP_ZOOM,
                "0.7.3 : double tap zoome");
        float[] dtBack = CollageLogic.doubleTapTransform(
                4000, 3000, 500, 500, dt[0], 250f, 250f);
        check(dtBack[0] == 1f && dtBack[1] == 0.5f && dtBack[2] == 0.5f,
                "0.7.3 : double tap zoomé revient plein cadre");
        // Même transformation aperçu (petite source) et export (grande) :
        // le recadrage normalisé doit coïncider.
        int[] previewRect = CollageLogic.transformedSourceRect(
                1000, 750, 500, 500, 2f, 0.4f, 0.6f);
        int[] exportRect = CollageLogic.transformedSourceRect(
                4000, 3000, 1200, 1200, 2f, 0.4f, 0.6f);
        check(Math.abs(previewRect[0] / 1000f - exportRect[0] / 4000f) < 0.01f
                        && Math.abs(previewRect[2] / 1000f
                                - exportRect[2] / 4000f) < 0.01f,
                "0.7.3 : export fidèle au zoom de l'aperçu");

        // ---- 0.7.6 : noms de villes GeoNames hors ligne -------------------
        java.util.List<MemoriesLogic.City> cities = new ArrayList<>();
        cities.add(MemoriesLogic.parseCityLine(
                "Palermo\t38.11660\t13.36360\tIT"));
        cities.add(MemoriesLogic.parseCityLine(
                "Carry-le-Rouet\t43.33139\t5.15237\tFR"));
        cities.add(MemoriesLogic.parseCityLine(
                "Marseille\t43.29695\t5.38107\tFR"));
        cities.add(MemoriesLogic.parseCityLine(
                "Cannes\t43.55135\t7.01275\tFR"));
        cities.add(MemoriesLogic.parseCityLine(
                "Embrun\t44.56387\t6.49526\tFR"));
        java.util.Collections.sort(cities,
                (a, b) -> Double.compare(a.latitude, b.latitude));
        check(cities.size() == 5 && cities.get(0) != null
                && MemoriesLogic.parseCityLine("ligne invalide") == null,
                "0.7.6 : lignes GeoNames parsées, invalides rejetées");
        check("Carry-le-Rouet".equals(MemoriesLogic.nearestCity(
                cities, 43.33, 5.13).name),
                "0.7.6 : 43,33/5,13 = Carry-le-Rouet, pas Marseille");
        check("Cannes".equals(MemoriesLogic.nearestCity(
                cities, 43.55, 7.02).name),
                "0.7.6 : 43,55/7,02 = Cannes");
        check("Palermo".equals(MemoriesLogic.nearestCity(
                cities, 38.11, 13.37).name),
                "0.7.6 : 38,11/13,37 = Palermo");
        check("Marseille".equals(MemoriesLogic.nearestCity(
                cities, 43.30, 5.37).name),
                "0.7.6 : centre Marseille = Marseille");
        check("Cannes".equals(MemoriesLogic.placeLabel(null,
                MemoriesLogic.nearestCity(cities, 43.55, 7.02),
                43.55, 7.02)),
                "0.7.6 : ville proche sans « Près de »");
        check("Près d'Embrun".equals(MemoriesLogic.placeLabel(null,
                MemoriesLogic.nearestCity(cities, 44.66, 6.65),
                44.66, 6.65)),
                "0.7.6 : ville éloignée = Près d'Embrun");
        check("Maison".equals(MemoriesLogic.placeLabel("Maison",
                MemoriesLogic.nearestCity(cities, 43.55, 7.02),
                43.55, 7.02)),
                "0.7.6 : nom personnalisé prioritaire sur la ville");
        java.util.List<MemoriesLogic.PlaceGroup> cannesPlaces =
                MemoriesLogic.clusterPlaces(java.util.Arrays.asList(
                        new MemoriesLogic.LocatedMedia(
                                recent, 43.55, 7.02)),
                        MemoriesLogic.DEFAULT_RADIUS_METERS);
        check(MemoriesLogic.matchesPlaceQuery(cannesPlaces.get(0), null,
                MemoriesLogic.nearestCity(cities, 43.55, 7.02), "cannes")
                && !MemoriesLogic.matchesPlaceQuery(
                        cannesPlaces.get(0), null,
                        MemoriesLogic.nearestCity(cities, 43.55, 7.02),
                        "marseille"),
                "0.7.6 : recherche par nom de ville");

        // 0.7.9 : pilule de salutation en alternance.
        check("Bonne nuit".equals(GreetingLogic.salute(2))
                && "Bonne nuit".equals(GreetingLogic.salute(23))
                && "Bonjour".equals(GreetingLogic.salute(5))
                && "Bonjour".equals(GreetingLogic.salute(11))
                && "Bel après-midi".equals(GreetingLogic.salute(12))
                && "Bel après-midi".equals(GreetingLogic.salute(17))
                && "Bonsoir".equals(GreetingLogic.salute(18))
                && "Bonsoir".equals(GreetingLogic.salute(22)),
                "0.7.9 : salut fin selon l'heure, bornes comprises");
        check("Belle journée !".equals(GreetingLogic.shortPhrase(9))
                && "Salut !".equals(GreetingLogic.shortPhrase(15))
                && "Bonne soirée !".equals(GreetingLogic.shortPhrase(20))
                && "Bonne nuit !".equals(GreetingLogic.shortPhrase(1)),
                "0.7.9 : phrases courtes selon l'heure");
        boolean[] allVariants = {true, true, true, true, true};
        int variant = -1;
        int[] rotation = new int[6];
        for (int i = 0; i < rotation.length; i++) {
            variant = GreetingLogic.choose(variant, allVariants);
            rotation[i] = variant;
        }
        check(rotation[0] == GreetingLogic.TIME
                && rotation[1] == GreetingLogic.MEMORIES
                && rotation[2] == GreetingLogic.PLACE
                && rotation[3] == GreetingLogic.COUNT
                && rotation[4] == GreetingLogic.SHORT
                && rotation[5] == GreetingLogic.TIME,
                "0.7.9 : rotation complète sans répétition");
        boolean[] sparse = {true, false, false, false, true};
        check(GreetingLogic.choose(GreetingLogic.TIME, sparse)
                        == GreetingLogic.SHORT
                && GreetingLogic.choose(GreetingLogic.SHORT, sparse)
                        == GreetingLogic.TIME
                && GreetingLogic.choose(GreetingLogic.MEMORIES, sparse)
                        == GreetingLogic.SHORT,
                "0.7.9 : variantes sans donnée sautées");
        check(GreetingLogic.choose(GreetingLogic.TIME,
                        new boolean[]{false, false, false, false, false})
                        == GreetingLogic.TIME
                && GreetingLogic.choose(99, null) == GreetingLogic.TIME,
                "0.7.9 : aucune variante = salut simple");
        check("Bonjour — 12 souvenirs (±3 jours)".equals(
                        GreetingLogic.message(GreetingLogic.MEMORIES,
                                9, 12, null, 0))
                && "Bonsoir — 1 souvenir (±3 jours)".equals(
                        GreetingLogic.message(GreetingLogic.MEMORIES,
                                20, 1, null, 0)),
                "0.7.9 : souvenirs du jour, fenêtre ±3 jours dite");
        check("Bonsoir depuis Cannes".equals(
                        GreetingLogic.message(GreetingLogic.PLACE,
                                20, 0, "Cannes", 0))
                && "Bel après-midi depuis Embrun".equals(
                        GreetingLogic.message(GreetingLogic.PLACE,
                                15, 0, "Près d'Embrun", 0)),
                "0.7.9 : lieu récent, préfixe Près de retiré");
        check("Bonjour, 11 048 souvenirs t'attendent".equals(
                        GreetingLogic.message(GreetingLogic.COUNT,
                                9, 0, null, 11048))
                && "Bonjour, 1 souvenir t'attend".equals(
                        GreetingLogic.message(GreetingLogic.COUNT,
                                9, 0, null, 1)),
                "0.7.9 : nombre de souvenirs groupé par milliers");
        check("Bonjour".equals(GreetingLogic.message(
                        GreetingLogic.MEMORIES, 9, 0, null, 0))
                && "Bonjour".equals(GreetingLogic.message(
                        GreetingLogic.PLACE, 9, 0,
                        "Lieu 43,33° N, 5,13° E", 0))
                && "Bonjour".equals(GreetingLogic.message(
                        GreetingLogic.COUNT, 9, 0, null, 0))
                && GreetingLogic.cleanPlaceLabel("  ") == null
                && "Maison".equals(
                        GreetingLogic.cleanPlaceLabel(" Maison ")),
                "0.7.9 : donnée absente = repli salut, rien d'inventé");

        // 0.7.9 : défilement automatique pendant la sélection.
        check(SelectionLogic.autoScrollVelocity(400, 800, 100, 40) == 0
                && SelectionLogic.autoScrollVelocity(100, 800, 100, 40) == 0
                && SelectionLogic.autoScrollVelocity(700, 800, 100, 40) == 0,
                "0.7.9 : auto-défilement nul au centre et aux limites");
        check(SelectionLogic.autoScrollVelocity(50, 800, 100, 40) < 0
                && SelectionLogic.autoScrollVelocity(750, 800, 100, 40) > 0,
                "0.7.9 : bord haut remonte, bord bas descend");
        check(Math.abs(SelectionLogic.autoScrollVelocity(10, 800, 100, 40))
                        > Math.abs(SelectionLogic.autoScrollVelocity(
                                90, 800, 100, 40))
                && SelectionLogic.autoScrollVelocity(790, 800, 100, 40)
                        > SelectionLogic.autoScrollVelocity(710, 800, 100, 40),
                "0.7.9 : vitesse proportionnelle à la proximité du bord");
        check(SelectionLogic.autoScrollVelocity(-200, 800, 100, 40) == -40
                && SelectionLogic.autoScrollVelocity(1200, 800, 100, 40) == 40,
                "0.7.9 : vitesse bornée au-delà des bords");
        check(SelectionLogic.autoScrollVelocity(0, 0, 100, 40) == 0
                && SelectionLogic.autoScrollVelocity(0, 800, 0, 40) == 0
                && SelectionLogic.autoScrollVelocity(0, 800, 100, 0) == 0,
                "0.7.9 : dimensions invalides = pas de défilement");

        // 0.7.10 : zone visible au-dessus du panneau de sélection.
        // Grille 2000 px, panneau dont le haut est à 1700 px :
        // zone utile 1690 px, le bas visible (1600) est dans la
        // zone de bord alors qu'il était au centre avant.
        check(SelectionLogic.effectiveViewportHeight(2000, 1700, 10)
                        == 1690
                && SelectionLogic.autoScrollVelocity(1600, 1690, 252, 45)
                        > 0
                && SelectionLogic.autoScrollVelocity(1600, 2000, 252, 45)
                        == 0,
                "0.7.10 : bord bas mesuré au-dessus du panneau");
        check(SelectionLogic.effectiveViewportHeight(2000, -1, 10)
                        == 2000
                && SelectionLogic.effectiveViewportHeight(2000, 2000, 10)
                        == 2000
                && SelectionLogic.effectiveViewportHeight(2000, 2500, 10)
                        == 2000
                && SelectionLogic.effectiveViewportHeight(0, 100, 10) == 0
                && SelectionLogic.effectiveViewportHeight(-5, 100, 10)
                        == 0,
                "0.7.10 : sans panneau, hauteur pleine ; invalide = 0");
        check(SelectionLogic.effectiveViewportHeight(2000, 300, 10)
                        == 1000,
                "0.7.10 : panneau très haut, au moins moitié utile");
        check(SelectionLogic.edgeDirection(10, 800, 100) == -1
                && SelectionLogic.edgeDirection(790, 800, 100) == 1
                && SelectionLogic.edgeDirection(400, 800, 100) == 0
                && SelectionLogic.edgeDirection(100, 800, 100) == 0
                && SelectionLogic.edgeDirection(700, 800, 100) == 0
                && SelectionLogic.edgeDirection(10, 0, 100) == 0
                && SelectionLogic.edgeDirection(10, 800, 0) == 0,
                "0.7.10 : direction de bord, limites exclues");
        // Petit viewport : zone bornée à la moitié, pas de
        // chevauchement haut/bas.
        check(SelectionLogic.autoScrollVelocity(60, 120, 252, 45) == 0
                && SelectionLogic.autoScrollVelocity(119, 120, 252, 45)
                        > 0
                && SelectionLogic.autoScrollVelocity(1, 120, 252, 45) < 0,
                "0.7.10 : petit viewport, zones sans chevauchement");

        // 0.7.10 : cellule reconnue par uri à l'index, pas par
        // identité de liste (pagination pendant le geste).
        List<MediaItem> ctxOld = new ArrayList<>();
        ctxOld.add(item("a.jpg", "Camera", 2026, Calendar.JUNE, 1, false));
        ctxOld.add(item("b.jpg", "Camera", 2026, Calendar.JUNE, 1, false));
        List<MediaItem> ctxNew = new ArrayList<>(ctxOld);
        ctxNew.add(item("c.jpg", "Camera", 2026, Calendar.JUNE, 1, false));
        check(SelectionLogic.tagMatchesContext(ctxNew, 1,
                        ctxOld.get(1).uri)
                && !SelectionLogic.tagMatchesContext(ctxNew, 1,
                        ctxOld.get(0).uri)
                && !SelectionLogic.tagMatchesContext(ctxNew, 5,
                        ctxOld.get(0).uri)
                && !SelectionLogic.tagMatchesContext(ctxNew, -1,
                        ctxOld.get(0).uri)
                && !SelectionLogic.tagMatchesContext(null, 0, "x")
                && !SelectionLogic.tagMatchesContext(ctxNew, 0, null),
                "0.7.10 : cellule validée par uri à l'index");
        check(SelectionLogic.canAdoptContext(ctxOld, ctxNew, 0, 1)
                && SelectionLogic.canAdoptContext(ctxOld, ctxNew, 1, 1)
                && !SelectionLogic.canAdoptContext(ctxNew, ctxOld, 0, 1),
                "0.7.10 : adoption pagination si ancre stable");
        List<MediaItem> ctxShifted = new ArrayList<>();
        ctxShifted.add(item("z.jpg", "Camera", 2026, Calendar.JUNE, 1,
                false));
        ctxShifted.addAll(ctxOld);
        check(!SelectionLogic.canAdoptContext(ctxOld, ctxShifted, 0, 1)
                && !SelectionLogic.canAdoptContext(ctxOld, ctxNew, 9, 1)
                && !SelectionLogic.canAdoptContext(null, ctxNew, 0, 1)
                && !SelectionLogic.canAdoptContext(ctxOld, null, 0, 1),
                "0.7.10 : adoption refusée si indices décalés");
        // Plage étendue aux pages adoptées.
        Set<String> dragExtended = new LinkedHashSet<>();
        SelectionLogic.applyRange(dragExtended, ctxNew, 0, 2, true);
        check(dragExtended.size() == 3,
                "0.7.10 : plage étendue aux éléments paginés");

        // 0.7.10 : cellule la plus proche (en-tête de jour).
        check(SelectionLogic.isCloserCell(10, 0, -1, -1)
                && SelectionLogic.isCloserCell(5, 100, 10, 0)
                && !SelectionLogic.isCloserCell(10, 0, 5, 100)
                && SelectionLogic.isCloserCell(0, 3, 0, 9)
                && !SelectionLogic.isCloserCell(0, 9, 0, 9),
                "0.7.10 : plus proche, verticale puis horizontale");

        // 0.7.11 : cellule résolue par uri, index périmé toléré.
        // Cas du retour terrain : l'index porté ne désigne plus
        // la même photo (liste reconstruite/regroupée), la cellule
        // était rejetée et le glisser restait sur une seule photo.
        check(SelectionLogic.resolveTagIndex(ctxNew, 1,
                        ctxOld.get(1).uri) == 1
                && SelectionLogic.resolveTagIndex(ctxShifted, 0,
                        ctxOld.get(0).uri) == 1
                && SelectionLogic.resolveTagIndex(ctxShifted, 0,
                        ctxOld.get(1).uri) == 2
                && SelectionLogic.resolveTagIndex(ctxNew, 9,
                        ctxOld.get(0).uri) == 0,
                "0.7.11 : index réel retrouvé par uri");
        check(SelectionLogic.resolveTagIndex(ctxNew, 0, "absente")
                        == -1
                && SelectionLogic.resolveTagIndex(null, 0, "x") == -1
                && SelectionLogic.resolveTagIndex(ctxNew, 0, null)
                        == -1
                && SelectionLogic.indexOfUri(ctxNew, null) == -1,
                "0.7.11 : uri absente ou invalide = -1");
        // Plage continue depuis une ancre résolue par uri, dans
        // les deux sens, comme un glisser traversant une rangée.
        Set<String> dragRow = new LinkedHashSet<>();
        int anchorResolved = SelectionLogic.resolveTagIndex(
                ctxShifted, 0, ctxOld.get(1).uri);
        SelectionLogic.applyRange(dragRow, ctxShifted,
                anchorResolved, 0, true);
        check(dragRow.size() == 3,
                "0.7.11 : plage continue depuis ancre résolue");

        System.out.println("OK — " + checks + " vérifications réussies");
    }

    private static MediaItem at(String name, int year, int month, int day,
                                int hour, long size, boolean video) {
        Calendar cal = Calendar.getInstance();
        cal.set(year, month, day, hour, 0, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return new MediaItem("content://media/" + name, name, "bucket", "Camera",
                "DCIM/Camera/", video ? "video/mp4" : "image/jpeg",
                cal.getTimeInMillis(), size, 4000, 3000, video ? 83000 : 0,
                video, false);
    }

    private static MediaItem atSecond(String name, long millis, long size) {
        return new MediaItem("content://media/" + name, name, "bucket", "Camera",
                "DCIM/Camera/", "image/jpeg", millis, size, 4000, 3000, 0,
                false, false);
    }

    private static boolean parseFails(String json) {
        try {
            UpdateLogic.parse(json);
            return false;
        } catch (IllegalArgumentException e) {
            return true;
        }
    }
}
