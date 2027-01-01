# Dépendances du sticker (ML Kit depuis la 0.6.0, U²-Netp embarqué depuis la 0.6.5)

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

## Ensemble retenu (34 artefacts depuis la 0.7.0)

Fermeture transitive des POM, élaguée de ce qui n'est référencé par
aucune classe des bibliothèques retenues (vérifié par inspection des
classes) :

- ML Kit : `play-services-mlkit-subject-segmentation` 16.0.0-beta1,
  `vision-common` 17.3.0, `vision-interfaces` 16.3.0, `common`
  18.10.0, `odml/image` 1.0.0-beta1.
- OCR des captures (0.7.0) : `play-services-mlkit-text-recognition`
  18.0.2 + `play-services-mlkit-text-recognition-common` 18.0.0
  (Latin non embarqué : modèle téléchargé une fois par Google Play
  services, reconnaissance sur l'appareil, ~260 Ko d'APK par
  architecture contre ~4 Mo pour la variante embarquée ;
  méta-donnée `DEPENDENCIES` = `subject_segment,ocr`, registrar
  TextRegistrar fusionné à la main). Leurs POM ne demandent que des
  artefacts déjà retenus (base/basement 18.1.0, tasks, DataTransport,
  Firebase, vision-common/interfaces plus anciens que les nôtres).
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

## Moteur de secours embarqué U²-Netp + ONNX Runtime (0.6.5)

Retour terrain 0.6.4 : ML Kit Subject (beta1) crashé en natif
pendant `process()` sur photo d'objet, deux fois, processus
`:sticker` isolé (application épargnée, journal renseigné).
Diagnostic : notre appel combinait masque premier plan +
masques multi-sujets à 1600 px, combinaison qu'aucun exemple
officiel n'utilise (`android/androidify` : bitmap premier plan
seul ; `googlesamples/mlkit` : multi-sujets seul). La 0.6.5
simplifie ML Kit façon Androidify (bitmap premier plan seul,
image 1024 px copiée ARGB_8888) ET ajoute un secours
automatique généraliste, car un moteur personnes-uniquement
(selfie) ne détourerait pas les objets.

- Modèle : **U²-Netp** (objet saillant : personnes, animaux,
  objets), Xuebin Qin et al., **Apache License 2.0**
  (https://github.com/xuebinqin/U-2-Net). Fichier source :
  `u2netp.onnx` de la release v0.0.0 de rembg
  (https://github.com/danielgatis/rembg, MIT), 4 574 861
  octets, SHA-256
  `309c8469258dda742793dce0ebea8e6dd393174f89934733ecc8b14c76f4ddd8`.
  Converti localement au format ORT mobile (ONNX Runtime
  1.17.3, `convert_onnx_models_to_ort`, style Runtime) :
  `app/src/main/assets/u2netp.ort`, 4 836 224 octets, SHA-256
  `fbe995caa468f3ec0a9d9833607d177a1ee6bc850f7056b732985ff09f6c2df2`.
  Sortie vérifiée identique à l'ONNX d'origine sur image test.
  Entrée 320×320, pré-traitement ImageNet comme rembg, sortie
  sigmoïde d0 normalisée min-max. Qualité inférieure à ML Kit
  (entrée 320, bords plus doux, un seul sujet saillant, pas de
  sélecteur multi-sujets) mais hors ligne et sans Play services.
- Runtime : `com.microsoft.onnxruntime:onnxruntime-mobile`
  1.17.3 (Maven Central, **MIT**, télémétrie désactivée dans le
  code), épinglé SHA-256 dans `deps.txt` comme les autres.
  Bibliothèques natives arm64-v8a, armeabi-v7a et x86_64
  copiées dans l'APK par `build.sh` (x86 32 bits écarté).
  Coût total : APK 1,73 Mo (0.6.4) → ~11,2 Mo (0.6.5).
- Alternatives écartées : ML Kit Selfie bundled et MediaPipe
  selfie_segmenter (personnes uniquement, photo de test =
  objet) ; ISNet/BiRefNet (90–200 Mo, trop lourds) ; U²-Net
  complet (176 Mo) ; ONNX Runtime complet (28 Mo d'AAR contre
  7,2 Mo pour le mobile).

## Données de lieux GeoNames (0.7.6)

- Base : **GeoNames cities5000** (villes > 5 000 habitants ou
  capitales administratives), https://download.geonames.org/export/dump/cities5000.zip,
  licence **Creative Commons Attribution 4.0**
  (https://creativecommons.org/licenses/by/4.0/), attribution
  aussi dans l'application (Réglages > À propos > Données de lieux).
- Asset embarqué : `app/src/main/assets/cities5000.tsv.gz`
  (70 272 villes, nom/latitude/longitude/code pays triés par
  latitude, ~1,0 Mo), généré par `tools/build-cities-asset.py`.
  Chargement paresseux, plus proche voisin haversine hors ligne,
  aucune coordonnée envoyée, aucune permission nouvelle.
