# Feuille de route Pixelle

État au 1er janvier 2027 : **0.1.0** vague 1, **0.1.1** mise à jour
directe depuis GitHub, **0.2.0** interface refaite et Super Delete,
**0.3.0** cartes de tri nettes à fond flouté, visionneuse et éditeur
complets, coffre privé réel, IA locale v1, écrans de scan et
vérification de suppression comme la vidéo de référence, **0.3.1**
fluidité/stabilité (chargement paginé au défilement, caches
miniatures, visionneuse fenêtrée, journal de crash local), **0.3.2**
jolis encadrés maison à la place de tous les dialogues système gris
et suppression de tous les encarts flottants en bas de l'écran,
**0.4.0** audit complet (voir AUDIT.md) : animations de la référence,
barre du bas centrée, fidélité renforcée, copies et doublons vérifiés
par empreinte complète, PIN PBKDF2 limité, caches bornés, **0.4.1**
balayage animé suivi au doigt dans la visionneuse (pager, accrochage
ou retour élastique, vidéos comprises), **0.4.2** éditeur vidéo (coupe/pivoter/son/vitesse/extraction,
copie même album sans réencodage), retouche photo en panneaux
inspirée LightCraft (courbe, mixeur 8 couleurs, étalonnage, masques
radial/linéaire, préréglages) et anti-crash visionneuse, **0.4.3**
sélection multiple comme la capture (cercle de jour, voile + coche
blanche, panneau bas flottant, glisser en plage), **0.4.4**
favori retiré corrigé (cache partagé) et test complet avec
corrections (voir TESTS.md), **0.4.5** position de défilement
conservée après toute action sur tous les écrans (ancrage par
élément visible, voisin si l'élément disparaît), **0.4.6** glisser
vers le bas dans la visionneuse pour retourner à la galerie (photo
et vidéo, fond éclairci, retour élastique sous le seuil), **0.5.0**
les cinq vagues (nettoyage intelligent, coffre chiffré + schéma +
export, souvenirs et lieux, recadrage vidéo/pinceau/collages,
transition miniature/verre dépoli/police Nunito), **0.5.1**
correction visuelle urgente (verre dépoli retiré : il gonflait
la barre de navigation à tout l'écran et floutait la galerie,
capture Pixel ; pilule opaque nette centrée en bas), **0.5.2**
vidéos lisibles dans le swipe & clean (poster net, lecture
muette en boucle dans la carte, tap pause/lecture, posters
corrigés vérification/groupes/coffre), **0.5.3** renommage en **Pixelle** et nouveau logo
moulinet 4 pétales dégradés sur fond blanc (adaptatif zone
sûre, legacy, monochrome, logo dans les Réglages ; package
et données inchangés), **0.6.0** sticker en appui long
(détourage ML Kit sur l'appareil, contour blanc, choix du
sujet, PNG transparent album Stickers, partage ; modèle
téléchargé une fois par Play services), **0.6.1**
correction du crash de détourage (processus isolé :sticker,
marqueur persisté converti en entrée de journal, journal
installé au démarrage du processus). Tout est
débloqué, sans publicité ni badge « Pro ».

## Fait en 0.7.1

- Flèches de défilement rapide haut/bas (appui = un écran, appui
  long = extrémités) sur Photos, Albums, dossier ouvert,
  Recherche, Coffre, vérification, Super Delete, captures
  éphémères, Réglages, groupes. Cause : la languette Photos
  changeait la taille de grille au lieu de défiler.
- Icônes : jeu verre complet rejeté par l'utilisateur, retour aux
  glyphes 0.7.0 + 12 icônes verre fournies par lui (actions
  principales, variantes sombre/claire, assets PNG transparents).
- Lot 1 bugs : verrou applicatif (ActivityLifecycleCallbacks,
  éditeurs/collage/sticker fermés si expiré ou session jamais
  déverrouillée), timeline même ordre pagination/affichage.
- Lot 2 visuel : nav opaque + voile, halo supprimé, flèches
  pendant défilement + bulle mois/année, bouton jour partiel,
  albums ellipse/repli/dégradé, Recherche padding + loupe,
  souvenirs raccourcis, thème 3 choix, switchs gris, section
  Lecture, filtres Super Delete, restants, contraste accents.
  Lieux ville hors ligne : proposé alors, codé en 0.7.6.

## Fait en 0.7.0

- Captures éphémères (intégration Mark, réimplémentation originale,
  tout débloqué) : fenêtre après capture avec délais
  personnalisables, Conserver, Partager et supprimer, modifier,
  rappel, Capturer plus ; accueil durées/attente/statistiques ;
  Programmées ; grille par jour, filtres, sélection ; collections
  illimitées ; tri en glissant ; recherche OCR sur l'appareil
  (ML Kit Latin non embarqué) ; mode silencieux, rappel mensuel,
  fenêtre retardée, fermeture sans choix. Service de premier plan
  opt-in, overlay ou notification de repli, alarmes + reprise au
  redémarrage, suppression SAF dossier accordé ou corbeille système
  avec accord. Étiquettes auto et widgets absents, dits. Tests 471.
  À tester : activer, capture, 45 min, Programmées, partage,
  silencieux.

## Fait en 0.6.6

- Stickers enchaînables après fermeture et balayage.

- Swipe & clean : périmètre Photos / Captures d'écran / Vidéos /
  Tout confondu en haut de Super Delete, mémorisé, appliqué aux
  sessions et compteurs ; détection captures par dossier, nom et
  dimensions écran prudentes ; catégories intrinsèques expliquées.

## Fait en 0.6.5

- Sticker crash natif ML Kit (0.6.4, photo d'objet, journal
  « processus de détourage interrompu » ×2) : combinaison
  masque premier plan + multi-sujets à 1600 px, absente des
  exemples officiels. Échelle de moteurs : ML Kit simplifié
  façon Androidify (bitmap premier plan seul, 1024 px ARGB),
  secours automatique U²-Netp embarqué (généraliste
  objet/animal/personne, Apache 2.0, ORT mobile MIT,
  hors ligne) sur échec/aucun sujet/timeout/mort native.
  Selfie personnes-uniquement écarté (photo test = objet),
  ISNet/BiRefNet trop lourds. Sélecteur multi-sujets
  abandonné, APK ~11,2 Mo, tests 443. À tester : même photo
  d'objet en appui long (sticker attendu, par l'un ou l'autre
  moteur), puis personne et animal, Enregistrer album
  Stickers ; si échec, capture + journal.

## Fait en 0.6.4

- Sticker « already initialized » 0.6.2 : `MlKit.initialize()`
  non idempotent (bytecode prouvé) appelé deux fois dans
  `:sticker`. Garde statique une fois par processus, cas déjà
  initialisé = succès (`StickerLogic` testé). Comparaison
  `android/androidify` + `googlesamples/mlkit` : même flux
  ModuleInstall/process, segmenter unique ; initialisation
  manuelle seulement due à notre processus isolé. Tests 433.
  À tester : appui long même photo, téléchargement modèle une
  fois puis sticker ; sinon rapporter le « Détail technique ».
- Coffre suppression dernier élément visionneuse : récursion
  filmstrip vide (StackOverflow, retour accueil, élément déjà
  supprimé, index cohérent). Corrigé + réanalyse complète :
  index d'abord, import tout-ou-rien, export pré-contrôlé,
  threads journalisés. Tests 435. À tester : supprimer la
  seule photo du coffre depuis la visionneuse et depuis la
  liste, retour coffre vide attendu.

## Fait en 0.6.3

- Coffre : miniature visible mais tap sans effet. Listeners de
  cellule GridView remplacés par l'item click/long click de la
  grille (cellules non cliquables), glisser de sélection hérité
  oublié sur nouveau ACTION_DOWN et réinitialisé au changement
  d'écran / effacement / arrière-plan / sortie du coffre
  (`VaultLogic` testé). Ouverture coffre : échec = encadré +
  journal, jamais silence. Format chiffré inchangé. Tests 429.
  À tester : tap miniature (visionneuse), appui long (menu),
  restaurer.

## Fait en 0.6.2

- « Détourage indisponible » 0.6.1 : cause prouvée,
  `MlKitInitProvider` processus principal seulement, ML Kit
  non initialisé dans `:sticker`, `getClient()` levait
  « MlKitContext has not been initialized ». Correction
  `MlKit.initialize()` dans le service, isolation conservée.
  Codes d'erreur exacts journalisés + affichés en petit dans
  l'encadré. Insets système écran sticker. Tests JVM 419.
  À tester : même photo, le modèle doit se télécharger puis
  détourer ; sinon rapporter le « Détail technique » affiché.

## Fait en 0.6.1

- Crash détourage 0.6.0 + journal vide : analyse statique de
  l'APK (classes/méthodes/manifeste/POM) — pas une classe
  manquante de l'élagage, mort native ML Kit probable, invisible
  pour le handler Java alors installé seulement dans les
  activités. Détourage déplacé dans `StickerService` processus
  `:sticker` : crash natif = encadré Réessayer + entrée journal,
  application vivante. Marqueur « détourage commencé » persisté
  avant l'appel, effacé au succès, converti en entrée de journal
  au lancement suivant si l'appli entière meurt. Journal installé
  dans `PixelleApplication` (deux processus, avant les écrans),
  écriture synchronisée, `Throwable` rattrapé partout sur le
  chemin sticker. `<queries>` Play services, customview 1.0.0
  ajouté (seule référence manquante trouvée), image bornée
  1600 px. Tests JVM 414. À tester sur l'appareil : même photo
  qu'en 0.6.0, écran vivant + journal rempli si ça replante.

## Fait en 0.6.0

- Appui long photo non zoomée dans la visionneuse → écran
  sticker : détourage ML Kit Subject Segmentation sur
  l'appareil, sujet soulevé contour blanc + ombre sur fond
  flouté/assombri, sélecteur si plusieurs sujets (8 max),
  Enregistrer PNG transparent `Pictures/Stickers`, Partager
  via provider maison, Fermer. Coffre refusé proprement,
  vidéos sans effet, gestes existants préservés.
- Modèle : disponibilité vérifiée et téléchargement explicite
  via ModuleInstallClient, encadré d'attente/progression,
  échec = message honnête + Réessayer ; aucun sujet = encadré.
- Première dépendance externe : 31 AAR/JAR épinglés SHA-256
  (`libs/deps.txt`, `tools/fetch-deps.sh`, cache non versionné),
  fusion manuelle aapt2/javac/d8 sans Gradle, ensemble élagué
  (pas d'AppCompat), licences documentées. APK ~1,7 Mo.
  Tests JVM 405. Non testé sur l'appareil côté développement :
  téléchargement modèle, qualité détourage, gestes.

## Fait en 0.5.3

- Renommage Super Gallery → **Pixelle** : nom affiché partout
  (lanceur, À propos, Nouveautés, textes), APK
  `Pixelle-0_5_3.apk`, package/données/coffre inchangés.
- Nouveau logo moulinet 4 pétales dégradés sur fond blanc :
  coins noirs retirés, icône adaptative + monochrome, legacy
  mdpi à xxxhdpi, logo dans la carte Nouveautés. Aperçu des
  masques vérifié visuellement (aucun pétale coupé).

## Fait en 0.5.2

- Carte swipe-and-clean vidéo : poster net borné à ~1 s,
  lecture muette en boucle (TextureView + MediaPlayer, un seul
  lecteur), tap pause/lecture, badge durée, gestes inchangés,
  libération à chaque décision/annulation/sortie/arrière-plan.
- Poster vidéo de repli retriever (miniature plateforme en
  échec, vidéos du coffre), badge durée vérification/groupes.
  Tests JVM 383. Non testé sur l'appareil côté développement.

## Fait en 0.5.1

- Cause prouvée du « gros problème de visuel » 0.5.0 : couche
  verre dépoli MATCH_PARENT dans pilule wrap_content -> barre
  pleine hauteur, icônes au centre, screensBox redessiné flouté
  par-dessus tout l'écran. Mécanisme supprimé, pilule opaque
  0.4.6, halo largeur fixe 322 dp, aucun redraw de contenu.
  Seul flou restant : fond de carte de tri, clippé à la carte.

## Fait en 0.5.0

- Vague 1 nettoyage intelligent : similaires visuels dHash+pHash
  (cache incrémental, favori gardé), photos floues (laplacien,
  vérification), rafales, récupérable réel, scans annulables.
- Vague 2 coffre renforcé : AES-256-GCM + Keystore, migration
  vérifiée reprenable, vidéo en accès aléatoire sans clair disque,
  schéma 3x3, export/import de secours chiffré vérifié.
- Vague 3 souvenirs 1/2/3 ans, lieux EXIF opt-in sans réseau ni
  Geocoder, OCR impossible localement dit dans l'écran (Lens).
- Vague 4 recadrage vidéo H.264, masque pinceau, collages 2-9.
- Vague 5 transition miniature, pilule verre dépoli API 31+
  (retirée en 0.5.1),
  police Nunito OFL. Tests JVM 374. Non testé sur l'appareil.

## Fait en 0.4.6

- Visionneuse photo et vidéo : glisser vers le bas suit le doigt
  (descente, fond noir éclairci sur la galerie derrière via fenêtre
  translucide, léger rétrécissement), seuil ~120 dp plafonné au
  quart de la hauteur ou lancer rapide = fermeture animée vers la
  galerie à la position conservée, sinon retour élastique ; lancer
  vers le haut rejette ; animations désactivées respectées.
- Axe dominant verrouillé (pager vs fermeture, pas de diagonale
  cassée) ; zoomée = panoramique d'abord, fermeture au haut de
  l'image atteint ; pincement annule ; tap/double tap inchangés ;
  miniatures, pilule, en-tête, contrôles vidéo hors geste.
- Vidéo : poster figé pendant le geste, pause + position sauvée à
  la fermeture, reprise si retour élastique. Suivi en coordonnées
  brutes écran. DismissLogic testée, tests JVM 305 vérifications.
- Workflow GitHub : compilation manuelle uniquement (inchangé),
  DismissLogic ajoutée à la liste des tests CI.

## Fait en 0.4.5

- Position conservée partout après action : ScrollKeeper
  (capture continue + restauration après layout) et ScrollLogic
  (ancrage par identité, voisin si disparition, bornes).
- Écrans : Photos (favori, sélection, panneau, retour
  visionneuse/éditeur, pincement, pagination, rechargement),
  Albums (épinglage, couverture, recherche, tri), album ouvert,
  Favoris, Vidéos, Corbeille, Recherche + résultats + chips,
  Réglages (interrupteurs, thème/couleur avec recréation, date,
  cache, journal), Super Delete, vérification, groupes + miniatures,
  Coffre (sélection, restauration, suppression).
- Visionneuse : bande de miniatures recentrée seulement si le média
  change, zoom conservé, rechargement seulement au retour éditeur.
- Éditeur photo : ratios, retouche + chips, filtres, outils,
  annuler/refaire, sections, préréglages ; même onglet = aucun
  rebuild. Éditeur vidéo : scroll conservé. Encadrés : longues
  listes retrouvées à leur position, élément coché visible.
- Retour en haut seulement si liste vide ou changement volontaire
  (tri, filtre, recherche, nouvel album/liste, nouvelle session).
- Tests JVM 267 vérifications.

## Fait en 0.4.4

- Favori : caches partagés/verrouillés entre écrans, retrait
  immédiat de la liste Favoris, FavoritesLogic testée.
- Test complet (TESTS.md) : bugs prouvés corrigés dans Photos,
  sélection, Super Delete, visionneuse, éditeurs photo/vidéo,
  coffre, PIN, IA, retours, journal de crash, mise à jour.
  Suspects non prouvés listés sans correction au hasard.
- Tests JVM 250 vérifications.

## Fait en 0.4.3

- Sélection multiple refaite d'après la capture de référence, en
  français : cercle de jour gris vide / violet plein à coche blanche
  (partiel = vide), sélection du jour chargé uniquement en
  pagination partielle, voile violet + rond blanc à coche violette.
- Panneau bas flottant « Sélectionnés N » + ✕, actions icône +
  libellé Partager/Masquer/Favori/Copier/Déplacer/Supprimer,
  navigation basse masquée pendant la sélection, apparition
  montée + fondu. Même panneau albums ouverts/favoris/vidéos/
  recherche ; corbeille et coffre en actions adaptées
  (Restaurer/Supprimer), création d'album par sélection conservée.
- Appui long + taps, appui long + glisser en plage
  (sélection/désélection selon la première cellule), retour arrière
  et ✕ sortent de la sélection, compteur exact, logique
  SelectionLogic testée sur JVM.

## Fait en 0.4.2

- Éditeur vidéo réel (crayon) : timeline miniatures, coupe début/fin
  aperçu en boucle, pivoter, son coupé, vitesse 0,5-2×, extraction
  d'image, copie même album MediaExtractor/MediaMuxer sans
  réencodage, progression/annulation ; limites dites (image-clé,
  son hors 1×, recadrage vague suivante).
- Retouche panneaux inspirée LightCraft (originale, aucun code
  repris) : Lumière, Couleur, courbe glissable, mixeur 8 bandes,
  étalonnage 3 zones, Effets, Détail, masque radial/linéaire,
  préréglages + intensité ; pinceau/effacer/bruit en vague suivante.
- Anti-crash ouverture photo/vidéo : courante ≤ 12 Mo, voisine et
  posters ≤ 4 Mo, dimension ≤ 4096, décodages plein écran sérialisés
  et priorisés, replis OOM partout, formats non décodables en
  miniature plateforme, cache réduit avant visionneuse, largeHeap.
- Vidéo : écouteurs avant ouverture, erreur = poster + encadré,
  libération systématique, rappels périmés ignorés, seek borné.
- Pivoter/éditeur : plafonds et replis, plus d'OOM non rattrapé.
- Journal : 3 derniers crashs avec contexte sans nom de fichier,
  copier + partager (Réglages > À propos).

## Fait en 0.4.1

- Pager visionneuse suivi au doigt (PagerLogic testé sur JVM) :
  voisine qui entre en glissant, espace noir, seuil quart d'écran ou
  lancer rapide, rejet au lancer inverse, résistance aux extrémités,
  accrochage 160-320 ms en décélération, animations désactivées
  respectées.
- Zoom/panoramique d'abord, balayage au bord de l'image zoomée ;
  pincement et tap conservés, double tap zoomé animé.
- Vidéos : pause pendant le geste, reprise si retour, poster de la
  voisine, lecteur + reprise après accrochage ; contrôles intacts.
- Transitions ouverture/retour visionneuse, éditeur, menu, infos,
  interface masquée/affichée, miniatures voisines/lointaines.
- Bande de miniatures, en-tête et actions synchronisés dès
  l'accrochage ; performance 0.3.1/0.4.0 préservée.

## Fait en 0.4.0

- Audit complet fidélité/bugs/performance/sécurité, rapport AUDIT.md
  avec conformité écran par écran et écarts restants assumés.
- Animations : chargement fleur, salutation morphose, halo, pastille
  glissante, transitions, barre centrée, navigation sur Super Delete.
- Données : copies vérifiées SHA-256 avant retrait, remplacement via
  temporaire vérifié, doublons empreinte complète, coffre atomique,
  miniatures coffre mémoire seule, PIN PBKDF2 + limite d'essais,
  reverrouillage arrière-plan, mise à jour bornée/restreinte.
- Performance : plafond octets plein écran, éditeur économe, cache
  disque borné/atomique, image nette prioritaire, tests JVM en CI.

## Fait en 0.3.2

- Composant d'encadré maison (coins 28 dp, fond #1C1C22 / blanc,
  icône teintée accent, boutons pilules, destructeur rouge) pour les
  49 dialogues de l'application + progression éditeur ; champs et
  listes de choix intégrés au même style, thèmes clair/sombre et
  12 accents respectés.
- Zéro Toast : succès visibles dans l'écran, erreurs en encadré.
- Dialogues Android incompressibles : corbeille système, empreinte,
  partage, permissions, installation.

## Fait en 0.3.1

- Pagination MediaStore (240/page, LIMIT/OFFSET), miniatures
  visibles seulement, cache disque, file de décodage bornée.
- Bande de miniatures visionneuse fenêtrée (81 max), plein écran
  échantillonné, préchargement voisins immédiats / 2 cartes swipe.
- Journal du dernier crash local copiable depuis les réglages.

## Fait en 0.3.0

- **Visionneuse** : en-tête date/heure locale, miniatures défilantes,
  pilule d'actions, plein écran immersif, menu Google Lens / Pivoter /
  Renommer / Fond d'écran ou contact / Ouvrir avec, feuille d'infos
  EXIF (appareil, ouverture, vitesse, ISO quand présents).
- **Éditeur** : recadrage 15 ratios + redressement + retournements +
  rotations, 19 curseurs, 30 filtres à intensité, annoter (dessin,
  néon, texte, formes, emoji, flou/pixelisation), copie ou remplacement
  explicite.
- **Coffre** : espace privé de l'application, copie vérifiée SHA-256
  avant corbeille système des originaux, restauration, empreinte ou PIN
  salé, nom personnalisable, bouton masquable (appui long sur le titre
  « Recherche »), verrouillage auto et de l'application, masquage
  multitâche. Albums et sélection multiple déplaçables.
- **IA locale v1** : interrupteur, indexation incrémentale annulable
  avec progression et cache, catégories Personnes et visages,
  Portraits et selfies, Captures d'écran, Documents, Vidéos.
- **Super Delete** : fond flouté, vérification « Supprimer ces N ? »,
  scans plein écran annulables, « Aléatoire, 1 sur 30 ».

## Reste à faire / limites assumées

- Schéma de déverrouillage du coffre (PIN et empreinte seulement).
- Catégories Nature / Animaux / Nourriture : seulement avec un modèle
  local fiable et léger, sans envoi réseau ; pas affichées en attendant.
- Similaires = rafales par métadonnées (mêmes dimensions, moins d'une
  minute), pas une comparaison visuelle.
- Ombres / hautes lumières / noirs / blancs de l'éditeur : approximations
  gain + décalage (matrice couleur), pas de courbe sélective.
- Diaporama, informations EXIF encore plus détaillées, réglage de la
  qualité des miniatures.


## 0.7.2 (local, non publiée)

Poignée de défilement rapide glissable proportionnelle (rail +
années + bulle mois/articles/lieu/miniature) sur toutes les
surfaces défilantes, icônes verre complètes (84 par thème).
Reste : vérification du geste sur le Pixel (noms de ville hors
ligne codés en 0.7.6).

## 0.7.3 (local, non publiée)

Collage compact (aperçu borné 40 % portrait / 62 % paysage), insets système écran collage, zoom par pincement et déplacement au doigt dans chaque case, double tap zoom/plein cadre, export fidèle au zoom. Tests 513/513.

## 0.7.4 (local, non publiée)

Vidéos swipe & clean droites : suppression de la double rotation (MediaPlayer pivote déjà vers la Surface), cadrage par logique pure testée 0/90/180/270, tests 524/524, repli rotation manuelle si le lecteur rapporte les dimensions codées.
Visuel session : voile noir du bas supprimé (dégradé navigation lié à la barre), « Supprimer » une ligne, voiles rouge/vert/rose pleins proportionnels + rond blanc glyphe, fondu au retour élastique. Tests 529/529.

## 0.7.5 (local, non publiée)

Voiles rouge/vert du swipe & clean réparés : la clé d'icône écrasait l'étiquette de recherche du rond central, voile figé dès le premier mouvement ; clé déplacée sur l'icône enfant, voile plein carte au-dessus photo/vidéo, rond blanc au-dessus. Tests 532/532.

## 0.7.6 (local, non publiée)

Sélection visible dans Doublons/Similaires/Rafales (même écran groupes) : copie sélectionnée voile rouge + bordure + badge « À supprimer » + croix, bouton du groupe rouge « ✓ Sélectionné pour suppression », état partiel chiffré, bascule copie/bouton sans encadré « Déjà dans la vérification », appui long ouvre la copie, favoris gardés dits, position conservée. Logique pure CleanLogic testée.
Noms de lieux : base GeoNames cities5000 embarquée (70 272 villes, asset gzip ~1,0 Mo, CC BY 4.0), chargement paresseux, plus proche voisin haversine, « Ville » < 5 km sinon « Près de Ville », coordonnées secondaires, nom personnalisé prioritaire, recherche par ville, bulle défilement et infos photo. Aucun réseau, aucune permission nouvelle.

## 0.7.7 (local, non publiée)

Son + lecteur vidéo swipe & clean : bouton haut-parleur mémorisé,
focus audio transitoire, barre glissable seek temps écoulé/total,
pause pendant scrub puis reprise, boucle conservée, même carte
Glisser et trier. Icônes verre volume/volume-off (86 par thème).

## 0.7.8 (local, non publiée)

Transitions galerie ↔ visionneuse fluides : overlay plein écran dessiné en une passe (aucun relayout par image), miniature du cache dès la première image, recadrage interpolé sans déformation, fond noir en fondu, chrome/photo masqués pendant l'animation puis fondu, bande de miniatures et voisins différés, relecture au retour différée. Tests 556/556.

## 0.7.9 (local, non publiée)

Salutation d'ouverture en alternance (heure, souvenirs ±3 jours,
lieu récent, compteur, phrases courtes ; rotation persistée sans
répétition, données mémoire/cache seulement, cache total +
souvenirs jour/lendemain rempli aux chargements complets) +
défilement automatique de la sélection par glisser (bords 76 dp,
vitesse proportionnelle bornée, sélection suit, pagination Photos
pendant l'auto-défilement). Tests 570/570.

## 0.7.10 (local, non publiée)

Sélection en glissant réparée après retour « ça ne marche
quasiment pas » : cellule d'origine transmettant le geste dès
l'appui long, zone de bord au-dessus du panneau de sélection,
mises à jour légères (panneau en place, adaptateur du geste seul,
rebind léger), contexte pagination stable, cellule proche sur
en-tête. Sticker sans contour blanc : sujet seul sur transparence
aperçu/enregistrement/partage, deux moteurs. Tests 575/575.

## 0.7.11 (local, non publiée)

Sélection en glissant captée à l'activité (dispatchTouchEvent)
après retour « une seule sélectionnée » sur la 0.7.10 : le geste
ne dépend plus de la cellule cible ni de l'interception
AbsListView, cellule/ancre résolues par uri, offset de racine
corrigé. Auto-défilement bords, sticker sans bandes blanches,
salutations alternées, son/lecteur swipe et transitions
inchangés et revérifiés. Tests 578/578.

## 0.7.12 (local, à publier directement)

Liste 2.1 auditée point par point : présents prouvés conservés, manques corrigés (vitesse/muet lecteur vidéo, OCR dans la recherche principale, suppression définitive une seule demande, écran partagé, JPEG 98, cache en arrière-plan). Tests 581/581.
