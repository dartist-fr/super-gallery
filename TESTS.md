# Test complet Pixelle (anciennement Super Gallery) — 0.4.4, position conservée 0.4.5, glisser pour fermer 0.4.6, cinq vagues 0.5.0, correction visuelle 0.5.1, vidéos swipe & clean 0.5.2, nouveau nom et logo 0.5.3, sticker appui long 0.6.0, correction crash détourage/journal 0.6.1, sticker réparé 0.6.2

Test demandé après le retour appareil : « quand j'enlève un favori, il
ne s'enleve pas du fichier favori, teste l'entièreté de l'App et
corrige les potentiels bugs ».

Méthode : relecture systématique du code de chaque écran et action
(Photos pagination/tri/pincement/sélection/cercle de jour/plage,
Albums, Recherche IA, Réglages, Super Delete session/vérification/
doublons/similaires, visionneuse pager/zoom/vidéo/menu/infos,
éditeur photo, éditeur vidéo, coffre PIN/empreinte, encadrés, retour
arrière, rotation, arrière-plan, permissions, bibliothèque vide,
média disparu), en trois périmètres parallèles, puis correction des
bugs **prouvés par le code** et tests JVM de régression (250
vérifications). Aucun test sur l'appareil côté développement : le
geste réel, le rendu et les dialogues système restent à confirmer
sur le Pixel.

## Bug favori — cause et correction

Chaque activité créait son propre `Store` avec son **propre cache
mémoire** des favoris. Retirer un favori dans la visionneuse mettait
à jour les préférences et le cache de la visionneuse, mais l'écran
principal relisait son ancienne copie : la liste Favoris affichait
encore le média retiré, et une bascule ultérieure depuis l'écran
principal pouvait le ressusciter. Les caches favoris et albums
épinglés sont désormais **statiques et verrouillés** (partagés par
toutes les instances du processus), mutations via `FavoritesLogic`
testée. Ajout symétrique, sélection multiple, cœur Super Delete et
compteur passent par le même chemin.

## Bugs prouvés corrigés en 0.4.4

- **Retour caméra/visionneuse/éditeur** : aucune relecture
  MediaStore, nouvelle photo/copie/renommage/suppression externe
  invisibles jusqu'au redémarrage. Relecture en arrière-plan au
  retour (affichage courant conservé pendant ce temps).
- **Demandes de chargement perdues** pendant une page ou le
  chargement complet (albums partiels, média supprimé encore
  affiché) : drapeaux honorés dans tous les callbacks.
- **Double ouverture visionneuse sur le mauvais média** : le garde
  anti-double-tap est testé avant d'écrire la liste affichée
  (Photos, groupes, coffre).
- **Annuler le dialogue système de corbeille** effaçait quand même
  la sélection : elle est maintenant gardée.
- **Sélection en double** si une URI était dans deux listes :
  déduplication par URI. **Déplacer vers le même album** créait un
  doublon : refus explicite. **Choix d'album** : liste capturée à
  l'ouverture du dialogue.
- **Super Delete** : annuler/sortir/vérifier pendant l'animation de
  décision pouvait appliquer la décision au mauvais média ;
  médias épargnés en vérification non marqués triés (ils
  revenaient à trier) : corrigés.
- **Visionneuse** : pause pendant l'accrochage vers une vidéo =
  écran incohérent au retour ; position vidéo sauvegardée sur le
  mauvais média après saut lointain ; retrait du mauvais média
  après copie coffre/déplacement asynchrone (le callback retire
  maintenant le média visé) ; poster vidéo figé après pause en
  plein glissement ; animation de dégel retirant le poster d'une
  autre vidéo.
- **Éditeur vidéo depuis le coffre/corbeille** : l'export
  réapparaissait dans la galerie en contournant le coffre. Mêmes
  gardes que l'éditeur photo. **Orientation fausse** si on
  enregistrait avant l'arrivée des métadonnées : orientation
  publiée avant les miniatures et enregistrement bloqué tant
  qu'elle n'est pas connue. Double extraction d'image, minuteur
  d'aperçu en pause, durée périmée : corrigés.
- **Éditeur photo** : les préréglages n'appliquaient pas leurs
  effets spatiaux (grain, vignette, netteté, clarté) ; « Remplacer
  l'original » réduisait silencieusement les photos > 8000 px ou
  > 16 MP (maintenant copie proposée, jamais de réduction
  irréversible silencieuse) ; message faux pour les formats
  non-JPEG ; réinitialisation incomplète ; ratio de recadrage hors
  annuler/refaire.
- **Coffre** : verrou partagé entre instances (copies concurrentes
  se marchaient sur l'index) ; une lecture d'index ratée pouvait
  réécrire un index vide et rendre tout le coffre invisible
  (maintenant abandon sans écrire) ; synchronisation disque de
  l'index et du fichier copié ; restauration Android 8/9 sans
  crash.
- **PIN** : hash vide acceptant n'importe quel PIN (fail-open),
  itérations non bornées, persistance `apply()` : corrigés
  (rejet, bornes, `commit()`).
- **IA locale** : purge de l'index sur snapshot partiel (première
  page) effaçant l'analyse du reste ; catégories périmées après
  édition/renommage ; index écrasé par une lecture partielle.
- **Retours silencieux** : « Trop d'essais » (verrouillage PIN),
  « Restaurez d'abord… », erreurs en « … » étaient avalés sans
  encadré.
- **Journal de crash** : URI/chemins retirés des piles, écriture
  atomique sous verrou. **Mise à jour** : crash Android 8/8.1 sur
  `getLongVersionCode`. **Zoom** : saut de geste après pincement.
  **Réglages** : libellés tri/filtre/grille périmés après choix.
  **Libellé** favoris vide (« étoile » → cœur). **CI** : fichier de
  test manquant. **build.sh** : `classes*.dex`.

## Suspects restants (non prouvés, non « corrigés » au hasard)

- Écrans ouverts avant la fin du chargement complet présentés
  comme complets (compteurs partiels, session/scan sur un
  sous-ensemble) ; pagination OFFSET instable si la bibliothèque
  bouge entre pages ; anciennes données cliquables pendant un
  rechargement ; exception MediaStore = bibliothèque tronquée
  présentée complète.
- Actions de sélection sans garde anti-double-tap complète
  (double chooser/album/coffre possibles) ; actions
  Partager/Copier/Déplacer/Favori proposées dans la corbeille ;
  copie perdant la date de prise de vue, vidéos copiées vers
  `Pictures/` ; sélection résiduelle entre écrans.
- État vide opaque masquant recherche/en-têtes ; permission d'un
  seul type de média silencieuse ; recherche sans état vide ;
  couverture d'album périmée sans repli.
- Super Delete : compteurs incluant les déjà-triés, liste de
  vérification partagée session/groupes, libellés « copies » pour
  les similaires, progression de scan, suppression directe sur le
  fil UI avant Android 11.
- Mort du processus : opérations coffre/déplacement en attente,
  session et édition perdues (pas de persistance des URI en
  attente ni de l'état d'édition) ; désactivation des protections
  sans authentification ; retour arrière sans mémoire d'origine ;
  thème système périmé sans recréation.
- Visionneuse : photo corrompue = écran noir sans message ;
  miniature périmée après remplacement (course d'invalidation) ;
  tâches de décodage jetées = cellules blanches ; feuille d'infos
  non rafraîchie après renommage.
- Éditeur : fuites de bitmaps de vignettes, annuler « modifié »
  au simple toucher de curseur, dimensions affichées vs
  redressement, perte alpha/EXIF à l'export JPEG.
- Vidéo : timestamps forcés monotones avec B-frames (copie
  possiblement saccadée ; refuser casserait la plupart des
  vidéos, réencodage = vague suivante), résumé « son conservé »
  sans piste audio, annulation tardive ignorée.
- Coffre non chiffré AES et schéma de déverrouillage absent
  (déjà connus), catégories IA nature/animaux/nourriture
  absentes (déjà connu).

## Non testable sans l'appareil

Geste de balayage et de sélection en plage au doigt, fluidité sur
~11 000 médias, empreinte, dialogues système (corbeille, partage,
permissions, installation), export vidéo réel avec les codecs de
l'appareil, rendu exact vs captures, pincement de grille,
comportement en permission partielle.


## 0.4.5 — position conservée après chaque action

Retour appareil : retour en haut après une action sur certaines
pages. Inventaire des écrans défilants et actions reconstruisant la
vue fait dans le code ; correction à la racine par ScrollKeeper
(capture continue par écran, restauration après layout, état
d'instance) et ScrollLogic (ancrage par identité du premier élément
visible, voisin si l'élément disparaît).

Écrans corrigés par le code : Photos (favori, sélection et panneau,
retour visionneuse/éditeur, pincement/colonnes, pagination,
rechargement arrière-plan), Albums (épinglage, couverture,
recherche, tri, colonnes), album ouvert, Favoris (retrait de
favori = voisin à la même place), Vidéos, Corbeille (restaurer/
supprimer), Recherche (corps, résultats, chips, IA), Réglages
(chaque interrupteur, thème/couleur avec recréation, format de
date, cache, journal), Super Delete (retour session/vérification/
groupes), vérification (garder/re-marquer), groupes et miniatures
horizontales, Coffre (sélection, restauration, suppression),
visionneuse (zoom conservé, bande de miniatures recentrée seulement
si le média change, rechargement seulement au retour éditeur),
éditeur photo (ratios, retouche et chips, filtres, outils,
annuler/refaire, sections, préréglages, retour d'onglet), éditeur
vidéo, longues listes des encadrés (position retrouvée, élément
coché visible). Changement d'onglet puis retour, rotation et
arrière-plan/reprise couverts par capture/restauration.

Retour en haut volontaire uniquement : liste devenue vide, tri ou
filtre changé, nouvelle recherche, nouvel album/liste ouverte,
nouvelle session/vérification/groupes.

Tests JVM : 267 vérifications (17 nouvelles sur ScrollLogic :
ancre retrouvée, ancre supprimée = voisin, liste rétrécie/vide,
décalage et scrollY bornés, rangée après changement de colonnes).

Non testé sur l'appareil côté développement : rendu réel sans saut
visible, section de retouche repliée (Y borné, pas d'ancrage par
section), menu ⋮/infos visionneuse en paysage (ne défilent pas),
mort du processus pendant une édition (positions sauvegardées,
état d'édition non restauré).

## 0.4.6 — glisser vers le bas pour retourner à la galerie

Demande appareil : sur une photo, scroll vers le bas = retour au
menu de galerie. Implémenté photo et vidéo : suivi au doigt
(coordonnées brutes écran, la vue bouge sous le doigt), fond noir
éclairci sur la galerie derrière (thème visionneuse translucide),
léger rétrécissement, interface effacée avec le fond. Seuil
~120 dp plafonné au quart de la hauteur, lancer rapide vers le bas
(≥ 900 px/s, déplacement ≥ 24 px), lancer vers le haut = rejet,
retour élastique sinon, animations désactivées = immédiat.

Conflits vérifiés par le code : axe dominant verrouillé (facteur
1,2 ; diagonale franche sans geste), zoomée = panoramique puis
dépassement au bord (haut de l'image pour fermer, bord horizontal
pour le pager, dominance entre dépassements), pincement annule
pager et fermeture, double tap/tap simple inchangés, miniatures/
pilule/en-tête/contrôles vidéo consomment leurs touchers, vidéo en
lecture = poster figé + pause + position sauvée, reprise si retour
élastique, fermeture sans transition système par-dessus.

Tests JVM : 305 vérifications (38 nouvelles sur DismissLogic : axe
dominant et diagonales, haut jamais fermant, seuil portrait/
paysage, distance/lancer/rejet, fond et échelle bornés, zoom bord,
dépassement dominant, durées et animations désactivées).

Non testé sur l'appareil côté développement : sensation réelle du
geste (seuil, suivi, révélation de la galerie derrière la fenêtre
translucide), vidéo en lecture glissée, photo zoomée au bord,
paysage, animations désactivées sur l'appareil.

## 0.5.0 — les cinq vagues

Fait et compilé, tests JVM 374/374 (nouvelles logiques pures :
SmartClean, VaultCrypto, Memories, Collage, BrushMask, Transition,
VideoCrop). Limites assumées : seuils de similarité/flou non
calibrés sur la vraie galerie ; clé du coffre non liée à
l'empreinte (barrière UI empreinte/PIN/schéma, export de secours
recommandé) ; lieux en coordonnées renommables, pas de noms
d'adresse (aucun Geocoder réseau) ; OCR local impossible sans
modèle externe, dit dans l'écran ; recadrage vidéo plafonné
1920 px, HDR possiblement terni, codec selon appareil ; verre
dépoli Android 12+ seulement. Non testé sur l'appareil côté
développement : scans à ~11 000 photos, migration du coffre réel,
vidéo du coffre, export/import SAF, recadrage selon codec,
fluidité du flou, transitions, métriques Nunito.

## 0.5.1 — correction visuelle (capture Pixel 0.5.0)

Symptôme : écran Photos entièrement flouté avec halos,
miniatures floues, icônes de navigation vers 48 % de la
hauteur sans pilule visible, bouton corbeille à droite à la
même hauteur, barre du bas absente. Cause prouvée dans le
code : `GlassBackdrop` (MATCH_PARENT x MATCH_PARENT) ajouté à
`pillBox`, un FrameLayout wrap_content dans la rangée du bas ;
un enfant MATCH_PARENT dans un parent wrap_content est mesuré
à la taille disponible maximale, donc pilule, rangée et
`bottomBar` gonflaient à tout l'écran, le groupe centré
verticalement plaçait les icônes au milieu, et le backdrop
redessinait `screensBox` entier avec un flou RenderEffect
par-dessus la galerie. Correction : classe et redraw supprimés,
pilule opaque `theme.nav` comme en 0.4.6, halo passé de
MATCH_PARENT à 322 dp fixes centré. Vérification des autres
surfaces : le seul `setRenderEffect` restant est le fond de la
carte de tri Super Delete, dans une carte à taille explicite
et clippée en coins arrondis (voulu depuis la 0.3.0) ; aucun
autre redraw de contenu dans le code. Non testé sur l'appareil
côté développement : netteté et centrage à confirmer sur le
Pixel, le reste des vagues 0.5.0 inchangé.

## 0.5.2 — vidéos dans le swipe & clean (signalement appareil)

Symptôme : vidéos impossibles à voir pendant le tri. Cause
prouvée : `makeSwipeCard` ne créait que deux ImageView (fond
flouté + poster `loadSharp`), aucun lecteur ; poster demandé à
la pleine taille d'écran à `loadThumbnail` (lent, échec
possible -> repli première image souvent noire). Correction :
poster borné 1080 px pris à ~1 s, lecture muette en boucle
dans la carte courante via TextureView + MediaPlayer (suit
translation/rotation/clip du geste), tap pause/lecture
(`SwipeVideoLogic`, testée), badge durée + « sans son », carte
suivante poster préchargé sans lecteur, un seul lecteur libéré
à chaque décision/annulation/sortie/changement d'écran,
pause en arrière-plan et à la décision. Instances même cause
vérifiées et corrigées : `decodeThumbnail` retombe sur un
poster retriever quand la miniature plateforme échoue et pour
les vidéos du coffre (décodées comme des images avant, cellules
noires) ; badge durée ajouté en vérification Super Delete
(toujours masqué avant) et dans les groupes
similaires/doublons/floues/rafales ; le coffre avait déjà le
badge. Limites : lecture muette volontaire (décider sans
surprise sonore), codec illisible = poster + message, poster
retriever selon codec. Non testé sur l'appareil côté
développement : démarrage lecture, tap, swipe pendant lecture,
vidéo suivante, codec exotique, fluidité à ~11 000 médias.

## 0.5.3 — Pixelle : nouveau nom, nouveau logo

Renommage Super Gallery → Pixelle : label du lanceur, À propos,
Nouveautés et tous les textes in-app ; package
`fr.dartist.supergallery`, autorités de providers, fichiers de
données et clés de préférences inchangés (installation par-dessus,
coffre préservé). Asset de mise à jour `Pixelle-0_5_3.apk` sur le
même dépôt GitHub (dépôt non renommé) ; le validateur d'URL ne
verrouille que le préfixe du dépôt, il accepte le nouvel asset
(test JVM dédié). « Super Delete » (nom de la fonction de tri)
est conservé.

### Logo

Logo fourni par l'utilisateur (moulinet 4 pétales dégradés sur
fond blanc, coins noirs) intégré : extraction des pétales sur
transparence par saturation, fond blanc, icône adaptative
pétales dans la zone sûre (rayon max 29,5 % du canevas, sous
le cercle sûr 66/108), aperçu masques rond/squircle/carré
arrondi/monochrome vérifié visuellement sans pétale coupé,
legacy mdpi-xxxhdpi, monochrome thématique, logo dans la
carte Nouveautés des Réglages. Ancien « Moulinet violet »
retiré. Non testé sur l'appareil côté développement : rendu
sur le lanceur du Pixel à confirmer.

## 0.6.1 — crash détourage et journal vide : cause et correction

Retour terrain : crash pendant « Détourage du sujet… », journal
des crashs « aucun crash ». Vérification statique systématique
de l'APK 0.6.0 livré : 4230 classes définies, références de
types non résolues hors framework = 10, dont 7 annotations
(errorprone/checker/jspecify, sans effet à l'exécution),
`org.xmlpull` (fourni par Android) et
`androidx.customview.view.AbsSavedState` (super-classe de
ViewPager.SavedState, déclarée par le POM viewpager 1.0.0,
oubliée par l'élagage, aucun rapport avec le sticker — ajoutée
en 0.6.1). Aucune référence AppCompat/Kotlin/coroutines/
emoji2/coordinatorlayout. Références de méthodes/champs vers
des classes embarquées : seules `ContextCompat.registerReceiver`
(6 args) et `BuildCompat.isAtLeastU` sont introuvables (API
core plus récentes que core 1.2.0, chemins non sticker).
Manifeste de l'APK relu : provider ML Kit, découverte de
composants (3 registrars), GoogleApiActivity, DataTransport,
méta-données modèle/version présents ; versions des artefacts
conformes aux POM officiels. Conclusion : pas de
NoClassDefFoundError d'élagage sur le chemin sticker. Le crash
est une mort sans exception Java — crash natif du modèle
ML Kit beta (MediaPipe chargé en dynamite depuis Play
services, crashs natifs documentés sur cette API) ou kill du
processus — qu'un UncaughtExceptionHandler ne voit jamais.
Journal vide expliqué en plus par son installation tardive
(activités seulement, pas Application ni service) ; fichier
écrit et lu : le même (`files/dernier-crash.txt`), pas
d'effacement à la réouverture dans le code.

Correction 0.6.1 : détourage isolé dans `StickerService`
(processus `:sticker`, Messenger, masques par fichier privé
codec testé en JVM) ; mort du service constatée par
l'activité = encadré Réessayer/Fermer + entrée de journal
« processus de détourage interrompu », application vivante.
Marqueur « détourage commencé » persisté (fsync) avant l'appel
ML Kit, effacé au succès/échec propre ; resté en place au
démarrage du processus principal, il devient une entrée de
journal « interruption pendant le détourage » avec dimensions,
sans nom ni URI — diagnostic possible sans logcat même si tout
le processus meurt. Journal installé dans
`PixelleApplication.attachBaseContext` (les deux processus,
avant providers/écrans), `CrashLog.record` pour les
interruptions constatées, écriture forcée sur disque.
`catch Throwable` sur tout le chemin sticker (service,
callbacks Task, composition, enregistrement, partage),
délai d'inactivité 240 s, bitmap source gardé vivant jusqu'au
résultat, requêtes sérialisées par le service. `<queries>`
`com.google.android.gms` ajouté (visibilité Play services
Android 11+), customview 1.0.0 épinglé SHA-256, image bornée
1600 px. Aucune permission nouvelle. Tests JVM 414 (codec
masques, marqueur, entrée d'interruption). Limite honnête :
cause native non prouvable sans l'appareil/logcat ; si le
modèle crash encore, la 0.6.1 doit le montrer en encadré et
le journal doit le contenir — sinon le marqueur dira au moins
que le détourage avait commencé.

## 0.6.0 — sticker en appui long (ML Kit)

Demande : comme d'autres galeries, appui long sur une image =
sujet isolé en sticker. Réalisé avec ML Kit Subject Segmentation
16.0.0-beta1 (variante unbundled : modèle téléchargé une fois par
Google Play services via ModuleInstallClient, avec vérification de
disponibilité, écouteur de progression, échec honnête réessayable ;
méta-donnée `subject_segment` pour le pré-téléchargement Play).
Options : masque de confiance premier plan + multi-sujets (masque
par sujet) ; sujet replacé plein cadre, alpha adouci (seuil doux
0,35–0,65), contour blanc par dilatation du masque (transformée de
distance en chanfrein, fondu du bord), recadrage aux bornes,
image bornée 2048 px. Sujets triés par surface décroissante,
8 maximum, sélecteur miniatures ; repli masque premier plan si la
liste multi-sujets est vide ; sujet refusé si fraction < 0,2 % ou
> 98,5 % de l'image (« aucun sujet détecté » honnête).
Enregistrement PNG transparent dans `Pictures/Stickers`
(MediaStore, IS_PENDING), partage PNG temporaire cache/stickers
via StickerProvider non exporté (seuls les .png de ce dossier).
Coffre : refusé avec encadré (le sticker sortirait en clair),
cohérent partage/Lens/rotation. Vidéos : aucun effet. Appui long
uniquement photo courante non zoomée, sans pager/glisser-bas en
cours, retour haptique système, doigt restant neutralisé après
déclenchement.

### Intégration build (première dépendance externe)

Chaîne manuelle aapt2/javac/d8 conservée, sans Gradle : 31
artefacts épinglés SHA-256 dans `libs/deps.txt` (ML Kit, Play
services base/basement/tasks, Firebase, DataTransport, AndroidX
core/fragment/lifecycle/loader/viewpager/versionedparcelable/
exifinterface/annotation/collection, javax.inject ; ~3,6 Mo),
récupérés par `tools/fetch-deps.sh` dans `libs/cache/` non
versionné (vérification à chaque build, hors ligne ensuite),
ressources des AAR compilées et liées par aapt2 avec
`--extra-packages` pour les classes R des bibliothèques, classes
dans javac/d8 (multidex natif minSdk 26), manifeste fusionné à la
main (MlKitInitProvider, découverte de composants avec les trois
registrars, GoogleApiActivity, version Play services, services
DataTransport, appComponentFactory AndroidX Core). Élagage
prouvé par inspection des classes : AppCompat (déclaré par
mlkit:common, référencé par aucune classe retenue) et son
sous-arbre, legacy UI de fragment, Kotlin/coroutines exclus.
Licences : conditions ML Kit, Apache 2.0 pour le reste
(`libs/README.md`, `LICENSE-APACHE-2.0.txt`). Aucune permission
nouvelle (INTERNET/ACCESS_NETWORK_STATE déjà là). APK ~1,7 Mo
contre ~0,5 Mo en 0.5.3 (pas de R8/shrink). Limites honnêtes :
DataTransport journalise des métriques d'usage ML Kit envoyées à
Google (jamais les photos) ; modèle beta ; téléchargement du
modèle, qualité du détourage, gestes et rendu non testés sur
l'appareil côté développement. Tests JVM 405 (logique sticker :
alpha, dilatation, bornes, fraction, dimensions, nommage, choix).

## 0.6.2 — « Détourage indisponible » : cause prouvée et correction

Capture terrain 0.6.1 : encadré « Détourage indisponible —
Les services Google nécessaires au détourage ne répondent pas
sur cet appareil. » Ce texte exact ne vient que des `catch`
de `ensureModelThenSegment`/`downloadModel` de
`StickerService`, autour de `segmenter()` =
`SubjectSegmentation.getClient(options)`. Bytecode vérifié
(javap sur les AAR épinglés) : `getClient` appelle
`MlKitContext.getInstance()`, qui lève
`IllegalStateException: MlKitContext has not been
initialized` si le contexte n'a pas été initialisé.
L'initialisation automatique passe par `MlKitInitProvider`,
déclaré sans `android:process` dans le manifeste fusionné
(comme dans l'AAR common) : un ContentProvider ne tourne que
dans le processus principal, jamais dans `:sticker`. En
0.6.0 (processus principal) l'init avait lieu ; l'isolation
0.6.1 l'a cassée. Méta-donnée DEPENDENCIES vérifiée sur la
documentation officielle : `subject_segment` est la bonne
valeur. Registrars, GoogleApiActivity, version Play
services, `<queries>` déjà présents depuis 0.6.0/0.6.1.

Correction : `MlKit.initialize(this)` (API publique
`com.google.mlkit.common.MlKit`, idempotente) dans
`StickerService.onCreate` et avant `getClient`, isolation
`:sticker` et marqueur conservés. Codes exacts journalisés
et affichés en petit dans l'encadré (`ApiException`
statusCode, `MlKitException` errorCode, état ModuleInstall
nommé), logique pure testée (`StickerLogic.errorDetail`,
`installStateName`). Insets système écran sticker (titre
« Sticker » et bouton fermer chevauchaient la barre de
statut sur la capture). Tests JVM 419, build propre prouvé
(cache deps supprimé, retéléchargé, vérifié), aucune
permission nouvelle. Non testé sur l'appareil côté
développement : téléchargement du modèle via
ModuleInstallClient depuis `:sticker` et détourage réel
restent à confirmer sur le Pixel ; si échec, le « Détail
technique » affiché donne le code exact à rapporter.


## 0.6.3 — coffre : miniature qui ne répondait pas

Retour terrain : coffre déverrouillé, 1 élément, miniature
déchiffrée visible, tap « rien du tout » (ni écran noir ni
fermeture). Diagnostic code : listeners sur chaque cellule
d'une GridView (interception AbsListView) et état glisser de
sélection pouvant survivre à son geste (ACTION_UP consommé par
la cellule, listener tactile de la grille jamais prévenu ;
aucun reset showScreen/clearSelection/sortie coffre), le
listener tactile consommant ensuite les gestes en silence.
Correction : item click/long click de la grille, cellules et
enfants non cliquables, `VaultLogic` pur testé (tap/appui
long/glisser hérité), ACTION_DOWN jamais consommé, reset du
glisser partout où la sélection s'efface. Ouverture coffre
journalisée (encadré + journal, type seul), restauration et
suppression incomplètes journalisées, élément introuvable en
visionneuse journalisé. Aucun changement de format chiffré ni
d'index : contenu existant préservé. Tests JVM 429, build
propre prouvé, aucune permission nouvelle. Non testé Pixel :
tap miniature, appui long menu, restaurer.

## 0.6.4 — sticker : « already initialized »

Retour terrain 0.6.2, capture avec détail technique exact :
`IllegalStateException : MlKitContext is already initialized`.
Cause prouvée dans le code et le bytecode
(`common-18.10.0.aar`, `javap`) : `MlKit.initialize()` délègue
à `MlKitContext.zza()`, qui lève cette exception dès le 2e appel
dans le même processus — l'API publique n'est **pas**
idempotente (seul `initializeIfNeeded`, interne, l'est). En
0.6.2, `initialize()` était appelé dans `StickerService.onCreate`
puis avant `SubjectSegmentation.getClient()` : le 1er appel
réussissait dans `:sticker` (le provider, sans `android:process`,
ne tourne que dans le processus principal), le 2e levait
l'exception, rattrapée par le catch générique en encadré
« Détourage indisponible » avant même la vérification du modèle.

Comparaison demandée avec d'autres applis/repos open source
(lecture seule, aucun code copié, réimplémentation originale) :
`android/androidify` (`LocalSegmentationDataSource`, sticker
mode) et `googlesamples/mlkit` (vision-quickstart, Subject
Segmentation), plus la documentation officielle. Points
communs avec notre implémentation : aucun `MlKit.initialize()`
manuel chez eux (processus principal, provider automatique) —
c'est notre isolation `:sticker` qui impose l'appel manuel,
exactement une fois ; segmenter créé une fois et réutilisé
(lazy chez Androidify, champ chez nous, fermé à la destruction
du service) ; `areModulesAvailable(segmenter)` puis
`installModules(addApi + listener)` en attendant
`STATE_COMPLETED` / `STATE_FAILED` / `STATE_CANCELED` (pas
d'option « urgent » dans cette version de l'API :
`installModules` est la voie immédiate, `deferredInstall` la
voie différée) ; `process(InputImage.fromBitmap(bitmap, 0))`.
Différences assumées : options masques de confiance
multi-sujets chez nous (choix du sujet) contre
`enableForegroundBitmap()` seul chez Androidify ; progression
du téléchargement affichée chez nous ; listener
d'installation à usage unique désenregistré aux états
terminaux et avant chaque nouvelle tentative (aligné sur
Androidify, évite un refirement au Réessayer) ; échec de
`areModulesAvailable` converti en tentative de téléchargement
chez nous, propagé chez Androidify ; processus isolé chez nous
(crash natif 0.6.0), principal chez eux.

Correction : `ensureMlKitInitialized()` — garde statique par
processus + cas « already initialized » traité comme succès
(logique pure testée `StickerLogic.isAlreadyInitialized` /
`shouldInitialize`), jamais d'encadré pour ce cas. Réessayer,
2e sticker, retour puis nouvel appui long et service recréé
dans le même processus passent par la même garde ; processus
`:sticker` redémarré = garde et contexte repartent ensemble.
Tests JVM 435, build propre prouvé, aucune permission
nouvelle. Restent à confirmer sur l'appareil : téléchargement
ModuleInstall depuis `:sticker` (échec = encadré « Modèle non
téléchargé » + détail `ApiException (code …)` ou
`ModuleInstall STATE_FAILED`) et détourage natif (mort native =
encadré « Détourage interrompu », application vivante).

Coffre, retour terrain 0.6.3 : supprimer une photo du coffre
renvoyait sur l'écran d'accueil du téléphone, sans entrée au
journal (3 entrées sticker seulement, journal borné aux 3
dernières). Cause prouvée dans le code : supprimer le dernier
élément depuis la visionneuse vidait la liste, puis
`buildFilmstrip()` -> `updateFilmstripSelection()` ->
`filmstripCovers(0,0,0,0)` faux -> `buildFilmstrip()` en
récursion infinie, StackOverflowError, processus principal
mort. L'élément était déjà supprimé (fichier + index) avant le
crash, index cohérent, aucun fantôme. Même cause pour
restaurer/mettre à la corbeille le dernier élément affiché.
Correction : fenêtre vide couvre la liste vide
(`PerfLogic.filmstripCovers`, testé), gardes visionneuse,
retour liste propre sur dernier élément.

Réanalyse complète du coffre (déverrouillage empreinte/PIN/
schéma et limite d'essais partagée, ajout copie vérifiée puis
corbeille système, migration, liste/miniatures, visionneuse
photo/vidéo, menu, sélection, restaurer/supprimer un et
plusieurs liste et visionneuse, export/import, verrouillage
auto, bouton masqué, renommage, élément unique, coffre vide) :
bugs prouvés corrigés en plus — suppression fichier avant
index (perte si index illisible) inversée en index d'abord ;
import laissant des fichiers chiffrés orphelins sur échec
tardif, devenu tout-ou-rien ; export écrivant un fichier
partiel si un élément manquait, pré-contrôlé ; threads
restaurer/supprimer sans filet, erreurs journalisées ;
suppression visionneuse déplacée hors fil principal ; mot de
passe d'export effacé aussi à l'annulation. Suspects non
prouvés, sans correction au hasard : import sans ré-auth PIN
(ajoute sans lire), clair de migration non supprimable par le
système de fichiers (index déjà chiffré), DEK illisible =
lecture impossible hors export de secours (déjà dit).

## 0.6.6 — swipe & clean : périmètre

Sticker : 3 tests garde-fou appui long (459 au total) ; à
vérifier sur appareil : sticker, fermer, balayer, appui long
sur l'autre photo, enregistrer, fermer, recommencer.

13 tests ajoutés (456 au total) : détection captures par dossier,
nom, dimensions écran, photo d'appareil aux dimensions écran non
classée capture, vidéo jamais capture, quatre périmètres,
normalisation, refus similaires/rafales en vidéos et photos
floues hors photos, message de session vide. À vérifier sur
appareil : compteurs par périmètre, session captures seule,
session vidéos seule (lecture muette), choix conservé après
fermeture de l'appli.

## 0.6.5 — sticker : échelle ML Kit simplifié + U²-Netp

Tests JVM 443 (8 nouveaux : échelle des moteurs et bascule
bornée, image ML Kit 1024, normalisation U²-Netp ImageNet,
masque min-max et plat, redimensionnement bilinéaire du
masque, entrées invalides). Modèle U²-Netp converti ONNX →
ORT vérifié hors appareil : sortie identique à l'ONNX
d'origine sur image d'objet synthétique (fraction masque,
centre et coin identiques). Build propre prouvé (cache deps
et build/ supprimés), APK inspecté : modèle asset, .so
arm64/armeabi-v7a/x86_64, 10 permissions inchangées,
signature même clé. Non testable ici : crash natif ML Kit
réel, bascule sur mort de processus, qualité U²-Netp sur
photos réelles, durée sur Pixel — à confirmer sur l'appareil
(même photo d'objet, puis personne et animal).

## 0.7.0 — Captures éphémères

12 tests ajoutés (471 au total) : libellés et bornes de délais,
échéance et compte à rebours, programmation unique par capture
triée, échéances atteintes, annulation, encodage/décodage
programmations avec lignes corrompues ignorées, bascule et
encodage collections, recherche nom/OCR/collection, filtres
grille, rappel mensuel, statistiques, dossier Screenshots,
annonce OCR honnête. Build propre prouvé (cache deps et build/
supprimés, 34 dépendances retéléchargées et vérifiées), APK
inspecté : permissions, service, récepteur, signature même clé.
À vérifier sur appareil : activer la section (autorisations),
faire une capture (fenêtre ou notification), choisir 45 minutes,
vérifier Programmées et le compte à rebours, annuler/conserver,
partager et supprimer, mode silencieux, dossier Screenshots
accordé puis suppression à l'échéance sans dialogue, OCR
(téléchargement du modèle, lecture, recherche), redémarrage.


## 0.7.1 — Flèches et icônes

Flèches : la languette bord droit de l'écran Photos (icône double
chevron) changeait la taille de la grille au lieu de défiler,
d'où « les 2 flèches ne fonctionnent pas ». Remplacée par une
pilule haut/bas : appui = 85 % de la hauteur visible
(ScrollLogic.fastScrollOffset, testé), appui long = extrémités
(fastScrollTarget, testé), chargement complet puis saut en bas
sur Photos paginée. Surfaces auditées et équipées : Photos,
Albums, dossier ouvert, résultats Recherche, Coffre,
vérification Super Delete, Super Delete, captures éphémères,
Réglages, groupes, corps Recherche. Icônes : 54 redessinées
puis verre dépoli (tuile translucide dégradée, bordure
claire, reflet, ombre douce, sans RenderEffect ni redraw du
fond), 7 nouvelles, glyphes emoji remplacés, planche verre
sombre/clair + situations. Tests 474.


## 0.7.1 lots 1 et 2

Tests JVM ajoutés : délai de grâce verrou et fermeture éditeurs
(AppLockLogic), contraste accents (ThemeLogic), nom d'album de
repli, sélection partielle du jour. Le reste (nav, flèches/bulle,
albums, réglages, Super Delete, icônes verre) est visuel et n'est
pas couvert par les tests JVM : à vérifier sur le Pixel.


## 0.7.2 — Poignée glissable et icônes verre complètes

Tests JVM (500 vérifications) : logique proportionnelle de la
poignée (fraction du rail ↔ index, bornes, NaN, liste vide,
aller-retour stable, ScrollView), bulle mois + articles
(ScrollLogic.monthRange : plage du mois, même mois autre année
non fusionné, index borné) et graduations d'années du rail
(yearTicks). Les tests des anciennes flèches appui/appui long
(0.7.1) sont retirés avec la fonctionnalité.

Icônes : 72 planches découpées contrôlées une par une sur fond
noir et en miniature (28 px), variantes claires contrôlées sur
fond clair contre les 12 références ; palette libimagequant
256 couleurs (bandes invisibles à taille d'interface, quasi
identique à 192 px). Le geste réel de la poignée, le rail et la
bulle restent à vérifier sur le Pixel.

## 0.7.3 — Collage compact et zoom par case

13 nouveaux tests JVM (513/513) : hauteur aperçu portrait/paysage, zoom 1 = cover, zoom 2 moitié centrée, centre borné sans vide, zoom borné 1..5, pan sens et bornes, pincement centré et coin, double tap zoom/retour, fidélité export vs aperçu en coordonnées normalisées. Gestes réels (pincement, pan, double tap, échange) non testés sur appareil.

## 0.7.4 — Rotation vidéo swipe & clean

11 nouveaux tests JVM SwipeVideoLogic.textureFit (524/524) : portrait 90 et 270 déjà pivotées par le lecteur (aucune re-rotation, cadrage 1000x1778 dans une carte 1000x1800), paysage 0, 180 appliquée par le lecteur, codée portrait 90 vers affichage paysage, repli rotation manuelle 90/270 si le lecteur rapporte les dimensions codées, dimensions codées inconnues, rotation normalisée. Rendu réel sur le Pixel non testé côté développement.

Visuel session : 5 nouveaux tests JVM SwipeVideoLogic.veilStrength/veilAlpha (529/529) : repos nul, proportionnel gauche/droite, plein au seuil et au-delà, seuil nul, opacité 0 / 0,44 / 0,88 bornée. Voile noir, bouton une ligne et rendu des voiles non testés sur appareil.

## 0.7.5 — Voiles rouge/vert du swipe & clean

3 nouveaux tests JVM SwipeVideoLogic.badgeKey (532/532) : clé par décision, horloge captures distincte du cœur, droite/gauche distinctes. Le bug d'étiquette écrasée est un bug d'Android View, non reproductible en JVM ; correction par construction (clé sur l'enfant, étiquette immuable). Rendu réel du voile au doigt non testé sur appareil.

## 0.7.6 — Sélection des copies en trop

7 nouveaux tests JVM CleanLogic (539/539) (état rien/partiel/tout, bascule copie, bascule groupe sans toucher les autres groupes, partiel complété, aucune éligible). Rendu réel (voile, badge, bouton rouge, position conservée au doigt) non testé sur appareil.

## 0.7.6 — Noms de villes GeoNames

9 nouveaux tests JVM (548/548) : parsing lignes asset, plus proche
voisin sur les coordonnées de la capture (43,33/5,13 =
Carry-le-Rouet et non Marseille, 43,55/7,02 = Cannes,
38,11/13,37 = Palermo, centre Marseille = Marseille), libellés
ville proche / « Près d'Embrun », nom personnalisé prioritaire,
recherche par nom de ville. Chargement asset et rendu réel sur le
Pixel non testés côté développement.

## 0.7.7 — Lecteur vidéo swipe & clean

4 nouveaux tests JVM SwipeVideoLogic seek, 552/552 (fraction début/
milieu/fin, bornes, position seek, fraction écoulée). Son, focus audio,
scrub au doigt et reprise non testés sur appareil.

## 0.7.8 — Transitions miniature

4 nouveaux tests JVM TransitionLogic cropRect/aspectOf, 556/556 (recadrage carré centré paysage et portrait, ratio natif sans recadrage, bornes). Fluidité réelle, absence de flash et de double image au doigt non testées sur appareil.

## 0.7.9 — Salutation et auto-défilement de sélection

14 nouveaux tests JVM (9 GreetingLogic : salut et phrases aux
bornes d'heures, rotation complète, variantes sautées, repli,
souvenirs/lieu/compteur, coordonnées rejetées ; 5
SelectionLogic.autoScrollVelocity : centre, sens, proportion,
bornes, invalides), 570/570. Rendu réel de la pilule, rotation
d'une ouverture à l'autre, lieu récent, vitesse au doigt,
pagination pendant l'auto-défilement et arrêt net non testés sur
appareil.

## 0.7.10 — Sélection en glissant et sticker sans contour

14 nouveaux tests JVM, 9 anciens tests de dilatation retirés (575/575) : zone visible au-dessus du panneau
(bas visible dans la zone alors qu'il était au centre), sans
panneau/invalide/panneau très haut, direction de bord aux limites,
petit viewport sans chevauchement, cellule validée par uri à
l'index, adoption de contexte pagination (ancre stable, indices
décalés refusés), plage étendue aux pages adoptées, cellule la plus
proche ; sticker sujet seul (fond blanc transparent, bord partiel
sans mélange de blanc, bornes, entrées invalides), anciens tests de
dilatation retirés avec la fonctionnalité. Le chemin tactile
Android (interception, cellule cible, panneau) n'est pas
reproductible en JVM : correction par construction, geste réel,
vitesse au doigt et rendu sticker à valider sur le Pixel.

## 0.7.11 — Sélection en glissant résolue par uri

3 nouveaux tests JVM (578/578) : index réel retrouvé par uri
quand l'index porté est périmé ou hors bornes, uri absente/
invalide = -1, plage continue depuis une ancre résolue par uri
dans le sens inverse. Le chemin tactile Android n'est pas
reproductible en JVM : capture à l'activité par construction,
geste réel à valider sur le Pixel.

## 0.7.12 — Liste 2.1

Tests JVM 581/581 (3 nouveaux : cycle vitesses, index suivant, libellés). Build propre prouvé (libs/cache + build supprimés, dépendances retéléchargées vérifiées). Non testé sur appareil : vitesse/muet réels selon codec, OCR recherche principale à grande échelle, écran partagé, suppression une demande.
