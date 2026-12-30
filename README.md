# Super Gallery

Galerie photo et vidéo pour Android, **sans publicité, sans compte et
sans fonction bloquée** : tout est inclus. La galerie fonctionne hors
ligne ; Internet sert uniquement à la mise à jour directe depuis GitHub
(voir plus bas), aucune photo n'est jamais envoyée.

Application écrite de zéro en Java, uniquement avec le framework Android
(aucune dépendance externe). Interface en français.
Package : `fr.dartist.supergallery` — Android 8.0 (API 26) et plus.

## Version 0.1.1 — mise à jour directe depuis GitHub

- **Vérification à l'ouverture** : à chaque lancement, l'application lit
  [`update.json`](update.json) en brut sur GitHub (pas d'API GitHub, donc
  pas de limite de requêtes). Si une version plus récente existe, elle la
  propose d'entrée de jeu : « Mettre à jour » ou « Plus tard » (reproposé
  à la prochaine ouverture, pas deux fois dans la même session). Si
  l'application est à jour ou sans connexion, rien ne s'affiche.
- **Téléchargement vérifié** : l'APK est téléchargé depuis l'asset de la
  release GitHub, son empreinte **SHA-256 est comparée** à celle publiée
  dans `update.json`, et l'installation ne démarre que si elle correspond.
- **Bouton manuel** dans les réglages (« Rechercher une mise à jour »),
  avec la version installée affichée et une réponse explicite dans les
  trois cas : à jour, nouvelle version, ou vérification impossible.
- Permissions ajoutées pour cela : `INTERNET` et `ACCESS_NETWORK_STATE`
  (lecture de `update.json` et téléchargement de l'APK, rien d'autre) et
  `REQUEST_INSTALL_PACKAGES` (installer la mise à jour ; Android demande
  en plus l'autorisation « installer des applis inconnues » la première
  fois).

### Publier une nouvelle version

1. Monter `VERSION_NAME`/`VERSION_CODE` dans `build.sh` (et le nom d'APK
   dans `.github/workflows/build.yml`).
2. Compiler avec `./build.sh` en gardant **la même clé de signature**
   (hors dépôt), sinon Android refusera l'installation par-dessus.
3. Mettre à jour `update.json` : `version`, `versionCode`, `apkUrl`
   (asset de la release, nom exact `Super-Gallery-X_Y_Z.apk`), `sha256`
   de l'APK final, `notes` en français.
4. Pousser sur `main`, puis créer la release GitHub `vX.Y.Z` avec l'APK
   signé en asset, sous le nom exact indiqué dans `apkUrl`.

## Vague 1 : le cœur de la galerie (0.1.0)

- **Permissions photos/vidéos** gérées proprement, y compris l'accès
  partiel d'Android 14+ (choisir seulement certaines photos) et un écran
  d'état clair en cas de refus.
- **Galerie** photos + vidéos depuis MediaStore, grille réglable au
  pincement (2 à 6 colonnes, mémorisé).
- **Tri** par date, nom ou taille ; **recherche** par nom de fichier,
  album ou mois (« juin », « 06/2026 »…), accents ignorés.
- **Albums** : liste avec couverture et nombre d'éléments, album
  **épinglable**, **couverture au choix** (appui long sur un album),
  le tout persisté.
- **Visionneuse plein écran** : balayage entre médias, **zoom au
  pincement** et double tap sur les photos, **lecteur vidéo intégré**
  (lecture/pause, barre de progression, **reprise de position mémorisée**),
  **luminosité maximale** optionnelle pendant le visionnage.
- **Favoris** persistés et onglet Favoris.
- **Corbeille** via l'API MediaStore (Android 11+) : mise à la corbeille,
  restauration et suppression définitive depuis l'onglet Corbeille,
  avec la confirmation système d'Android. Avant Android 11, suppression
  directe avec confirmation dans l'application.
- **Sélection multiple** (appui long) : partager, favori, copier,
  déplacer, corbeille/restaurer/supprimer.
- **Partage** simple et multiple, **détails** du média (nom, album, date,
  taille, dimensions, durée, type).
- **Copie et déplacement entre albums** via MediaStore : la copie crée une
  nouvelle entrée dans le dossier de l'album cible ; le déplacement copie
  puis met l'original à la corbeille (confirmation système). Voir les
  limites ci-dessous.
- **Thèmes** clair, sombre ou système, et **12 couleurs d'accent**.
- **Format de date** réglable.

### Limites connues de la vague 1

- La copie/déplacement vise les albums existants (dossiers déjà connus de
  MediaStore) ; créer un nouvel album depuis l'application viendra plus tard.
- Sur Android 10 et moins, la copie peut échouer vers certains dossiers
  protégés ; l'échec est signalé, rien n'est simulé.
- La corbeille MediaStore n'existe qu'à partir d'Android 11 ; avant,
  la suppression est directe (avec confirmation).
- Le déplacement passe par la corbeille pour l'original : il reste
  récupérable 30 jours dans l'onglet Corbeille.

## Compiler

Prérequis : JDK 17 et SDK Android (plateforme + build-tools récents).

```bash
export JAVA_HOME=/chemin/vers/jdk17
export ANDROID_HOME=/chemin/vers/android-sdk
./build.sh
# -> build/Super-Gallery-0_1_1.apk
```

Le script compile avec `aapt2`, `javac`, `d8`, `zipalign` et `apksigner`
(sans Gradle). La clé de signature stable vit **hors du dépôt**
(`SUPER_GALLERY_KEYSTORE`, sinon `~/workspace/toolchains/super-gallery.keystore`
s'il existe) pour que chaque version s'installe par-dessus la précédente ;
à défaut, une clé de développement est générée dans `build/`.
Le workflow GitHub Actions compile l'APK à chaque push et le publie en
artefact (signature de développement, différente de l'APK de release).

Tests de la logique pure (tri, recherche, formats, mise à jour) :

```bash
javac -encoding UTF-8 -d /tmp/sg-test \
  app/src/main/java/fr/dartist/supergallery/MediaItem.java \
  app/src/main/java/fr/dartist/supergallery/MediaLogic.java \
  app/src/main/java/fr/dartist/supergallery/UpdateLogic.java \
  tests/MediaLogicTest.java
java -cp /tmp/sg-test MediaLogicTest
```

## Suite

Les vagues suivantes (coffre privé, nettoyage par swipe et doublons,
éditeur photo, recherche IA locale) sont décrites dans
[ROADMAP.md](ROADMAP.md). Elles ne sont **pas** encore faites.

## Licence

MIT — voir [LICENSE](LICENSE).
