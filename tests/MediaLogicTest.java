import fr.dartist.supergallery.MediaItem;
import fr.dartist.supergallery.MediaLogic;
import fr.dartist.supergallery.UpdateLogic;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * Tests de la logique pure (tri, recherche, formats), exécutables sur JVM :
 *   javac -d /tmp/sg-test app/src/main/java/fr/dartist/supergallery/MediaItem.java \
 *       app/src/main/java/fr/dartist/supergallery/MediaLogic.java \
 *       app/src/main/java/fr/dartist/supergallery/UpdateLogic.java tests/MediaLogicTest.java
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
                + "/releases/download/v0.1.1/Super-Gallery-0_1_1.apk\", "
                + "\"sha256\": \"" + sha + "\", "
                + "\"notes\": \"Mise à jour directe.\\nDeuxième ligne.\"}";
        UpdateLogic.Info info = UpdateLogic.parse(json);
        check("0.1.1".equals(info.version), "update.json : version");
        check(info.versionCode == 2, "update.json : versionCode");
        check(info.apkUrl.endsWith("Super-Gallery-0_1_1.apk"), "update.json : apkUrl");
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

        System.out.println("OK — " + checks + " vérifications réussies");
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
