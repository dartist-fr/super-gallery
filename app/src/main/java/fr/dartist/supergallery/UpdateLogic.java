package fr.dartist.supergallery;

/**
 * Logique pure de la mise à jour directe depuis GitHub : analyse du fichier
 * update.json publié dans le dépôt et décision de proposer ou non la mise à
 * jour. Aucune dépendance Android, testable sur JVM (tests/MediaLogicTest).
 *
 * Format attendu de update.json :
 * {
 *   "version": "0.1.1",
 *   "versionCode": 2,
 *   "apkUrl": "https://github.com/dartist-fr/super-gallery/releases/download/v0.1.1/Super-Gallery-0_1_1.apk",
 *   "sha256": "<64 caractères hexadécimaux>",
 *   "notes": "Texte affiché dans la proposition de mise à jour."
 * }
 */
public final class UpdateLogic {

    /** Adresse du fichier de version, lu en brut sur GitHub (pas d'API). */
    public static final String UPDATE_JSON_URL =
            "https://raw.githubusercontent.com/dartist-fr/super-gallery/main/update.json";

    private UpdateLogic() {
    }

    /** Informations de la dernière version publiée, lues dans update.json. */
    public static final class Info {
        public final String version;
        public final int versionCode;
        public final String apkUrl;
        public final String sha256;
        public final String notes;

        public Info(String version, int versionCode, String apkUrl,
                    String sha256, String notes) {
            this.version = version;
            this.versionCode = versionCode;
            this.apkUrl = apkUrl;
            this.sha256 = sha256;
            this.notes = notes == null ? "" : notes;
        }
    }

    /**
     * Analyse update.json. Lève IllegalArgumentException si le contenu est
     * invalide ou incomplet : l'appelant traite cela comme un échec de
     * vérification, jamais comme « à jour ».
     */
    public static Info parse(String json) {
        if (json == null) throw new IllegalArgumentException("update.json vide");
        String version = stringField(json, "version");
        String apkUrl = stringField(json, "apkUrl");
        String sha256 = stringField(json, "sha256");
        String notes = stringField(json, "notes");
        int versionCode = intField(json, "versionCode");

        if (version == null || version.trim().isEmpty()) {
            throw new IllegalArgumentException("version manquante");
        }
        if (versionCode <= 0) {
            throw new IllegalArgumentException("versionCode invalide");
        }
        if (!version.trim().matches("[0-9]+(\\.[0-9]+){1,3}")) {
            throw new IllegalArgumentException("version invalide");
        }
        if (apkUrl == null || !apkUrl.startsWith(
                "https://github.com/dartist-fr/super-gallery/releases/download/")) {
            throw new IllegalArgumentException("apkUrl invalide");
        }
        if (sha256 == null || !isSha256(sha256.trim())) {
            throw new IllegalArgumentException("sha256 invalide");
        }
        return new Info(version.trim(), versionCode, apkUrl.trim(),
                sha256.trim().toLowerCase(), notes);
    }

    /** Vrai seulement si la version distante est strictement plus récente. */
    public static boolean isUpdateAvailable(int installedVersionCode, Info info) {
        return info != null && info.versionCode > installedVersionCode;
    }

    public static boolean isSha256(String value) {
        if (value == null || value.length() != 64) return false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            boolean hex = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f')
                    || (c >= 'A' && c <= 'F');
            if (!hex) return false;
        }
        return true;
    }

    // ---- Analyse JSON minimale (chaînes et entier, échappements usuels) ----

    private static int fieldValueStart(String json, String field) {
        String key = "\"" + field + "\"";
        int keyAt = json.indexOf(key);
        if (keyAt < 0) return -1;
        int colon = json.indexOf(':', keyAt + key.length());
        if (colon < 0) return -1;
        int i = colon + 1;
        while (i < json.length() && Character.isWhitespace(json.charAt(i))) i++;
        return i;
    }

    private static String stringField(String json, String field) {
        int i = fieldValueStart(json, field);
        if (i < 0 || i >= json.length() || json.charAt(i) != '"') return null;
        StringBuilder out = new StringBuilder();
        i++;
        while (i < json.length()) {
            char c = json.charAt(i++);
            if (c == '"') return out.toString();
            if (c == '\\' && i < json.length()) {
                char esc = json.charAt(i++);
                switch (esc) {
                    case 'n': out.append('\n'); break;
                    case 't': out.append('\t'); break;
                    case 'r': out.append('\r'); break;
                    case 'b': out.append('\b'); break;
                    case 'f': out.append('\f'); break;
                    case 'u':
                        if (i + 4 <= json.length()) {
                            try {
                                out.append((char) Integer.parseInt(
                                        json.substring(i, i + 4), 16));
                            } catch (NumberFormatException ignored) {
                                // Échappement invalide : caractère ignoré.
                            }
                            i += 4;
                        }
                        break;
                    default: out.append(esc); break;
                }
            } else {
                out.append(c);
            }
        }
        return null; // Chaîne non terminée.
    }

    private static int intField(String json, String field) {
        int i = fieldValueStart(json, field);
        if (i < 0) return -1;
        int start = i;
        if (i < json.length() && json.charAt(i) == '-') i++;
        while (i < json.length() && Character.isDigit(json.charAt(i))) i++;
        if (i == start) return -1;
        try {
            return Integer.parseInt(json.substring(start, i));
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
