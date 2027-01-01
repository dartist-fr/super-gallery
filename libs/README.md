# Dépendances ML Kit (sticker, depuis la 0.6.0)

Le détourage du sujet en appui long utilise **ML Kit Subject
Segmentation** (`play-services-mlkit-subject-segmentation`
16.0.0-beta1, variante « unbundled » : le modèle est téléchargé une
fois par Google Play services sur l'appareil, puis le détourage tourne
entièrement sur l'appareil, photo jamais envoyée).

La compilation de Pixelle reste manuelle (aapt2/javac/d8, sans
Gradle) : les AAR/JAR nécessaires sont donc listés dans `deps.txt`
(versions épinglées + SHA-256), récupérés par `tools/fetch-deps.sh`
dans `libs/cache/` (non versionné, ~3,6 Mo) et fusionnés par
`build.sh` : ressources des AAR compilées par aapt2, classes dans
javac/d8, entrées de manifeste fusionnées à la main dans
`app/src/main/AndroidManifest.xml` (provider d'initialisation ML Kit,
service de découverte de composants, activité GoogleApiActivity,
méta-données du modèle et de la version Play services, services
DataTransport).

## Ensemble retenu (32 artefacts depuis la 0.6.1)

Fermeture transitive des POM, élaguée de ce qui n'est référencé par
aucune classe des bibliothèques retenues (vérifié par inspection des
classes) :

- ML Kit : `play-services-mlkit-subject-segmentation` 16.0.0-beta1,
  `vision-common` 17.3.0, `vision-interfaces` 16.3.0, `common`
  18.10.0, `odml/image` 1.0.0-beta1.
- Play services : `play-services-base`/`-basement` 18.1.0,
  `play-services-tasks` 18.0.2.
- Firebase/DataTransport (initialisation et journalisation ML Kit) :
  `firebase-components` 16.1.0, `firebase-encoders` 16.1.0,
  `firebase-encoders-json` 17.1.0, `firebase-annotations` 16.0.0,
  `transport-api` 2.2.1, `transport-backend-cct` 2.3.3,
  `transport-runtime` 2.2.6, `javax.inject` 1.
- AndroidX : `annotation` 1.1.0, `collection` 1.0.0, `core` 1.2.0,
  `fragment` 1.0.0, `exifinterface` 1.0.0, `lifecycle-common` /
  `-runtime` / `-livedata` / `-livedata-core` / `-viewmodel` 2.0.0,
  `loader` 1.0.0, `viewpager` 1.0.0, `customview` 1.0.0
  (ajouté en 0.6.1 : seule référence manquante trouvée par
  l'analyse statique de l'APK 0.6.0, super-classe de
  ViewPager.SavedState déclarée par le POM viewpager),
  `versionedparcelable` 1.1.0,
  `arch.core:core-common` / `core-runtime` 2.0.0.

Élagué volontairement : `androidx.appcompat` (déclaré par
`mlkit:common` mais aucune classe retenue ne le référence) et tout
son sous-arbre (emoji2, drawerlayout, coordinatorlayout, Kotlin,
coroutines…), ainsi que les bibliothèques legacy UI que
`fragment` 1.0.0 déclarait sans les référencer. Sans R8/shrink, ces
bibliothèques auraient gonflé l'APK de plusieurs Mo pour rien.

## Licences

- ML Kit : conditions d'utilisation ML Kit
  (https://developers.google.com/ml-kit/terms) ; les AAR Google
  embarquent leurs `third_party_licenses.txt`.
- Play services, Firebase, DataTransport, AndroidX, javax.inject :
  Apache License 2.0 (texte complet dans `LICENSE-APACHE-2.0.txt` à la
  racine du dépôt).
