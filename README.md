# Pixelle

*(anciennement Super Gallery, renommée en 0.5.3)*

Galerie photo et vidéo pour Android, **sans publicité, sans compte et
sans fonction bloquée** : tout est inclus. La galerie fonctionne hors
ligne ; Internet sert à la mise à jour directe depuis GitHub et, pour
le sticker, au téléchargement unique du modèle de détourage ML Kit par
Google Play services (voir plus bas). Aucune photo n'est jamais envoyée.

Application écrite de zéro en Java avec le framework Android, plus
ML Kit Subject Segmentation et un moteur U²-Netp embarqué pour le
détourage du sticker (dépendances épinglées et vérifiées, voir
`libs/README.md`). Interface en français.
Package : `fr.dartist.supergallery` — Android 8.0 (API 26) et plus.

## Version 0.7.12 — Liste 2.1 vérifiée point par point

Audit de la capture « Super Gallery 2.1 » contre le code 0.7.11 :
la quasi-totalité était déjà présente et débloquée (Super Delete
gauche/droite/haut favori + vérification, doublons exacts
SHA-256, similaires côte à côte, coffre masquable/renommable,
12 couleurs clair/sombre, pincement, éditeur 30 filtres +
19 curseurs + annoter, coffre empreinte et masquage en masse,
albums IA + visages + interrupteur, albums recherche/tri/
épingler/copier-déplacer en masse, reprise et répétition vidéo,
IA incrémentale nouvelles photos seulement, Retour efface la
sélection, rotation sauvée, son coupé entre vidéos, plein écran,
verrou au retour). Manques prouvés et corrigés : vitesse
(0,5×/1×/1,5×/2×) et muet dans le lecteur vidéo, mémorisés ;
texte OCR des captures cherchable depuis la recherche
principale ; suppression définitive demandée une seule fois
(la demande système suffit sur Android 11+) ; écran partagé
déclaré (resizeableActivity, configChanges étendus, pause
vidéo et position conservée) ; photos éditées/pivotées en
JPEG 98 au lieu de 95 ; cache vidé en arrière-plan sans
bloquer l'écran. Tests 581/581.

## Version 0.7.11 — Sélection en glissant captée à l'activité

Retour sur la 0.7.10 : « quand je reste appuyé sur une photo, ça
la sélectionne et que je glisse mon doigt, je peux aussi
sélectionner d'autres photos. Une seule sélectionnée, je dois
faire un clic par photo touchée, ce qui n'était pas le cas
avant. » Le chemin 0.7.10 dépendait de la cellule d'origine
restant la cible tactile du geste et de l'AbsListView
n'interceptant pas les MOVE : une interception envoie un CANCEL
à la cellule, qui terminait le glisser, et plus aucun MOVE ne
sélectionnait. En plus, une cellule dont l'index porté ne
désignait plus la même uri dans le contexte était rejetée en
silence, et les coordonnées des cellules étaient décalées si la
grille n'était pas à 0,0 dans son parent. Correction par
construction : le geste actif est capté dans
`dispatchTouchEvent` à l'activité, avant toute vue, donc aucune
interception ni aucun CANCEL de parent ne peut le couper ;
cellule et ancre résolues par uri (`SelectionLogic.
resolveTagIndex`, testée) ; offset de racine corrigé. Hors
glisser, tap, appui long, défilement et pincement inchangés ;
auto-défilement aux bords, panneau et pagination conservés.
Surfaces : Photos, album ouvert, Favoris, Vidéos, Corbeille,
Recherche, Coffre.

## Version 0.7.10 — Sélection en glissant réparée, sticker sans bandes blanches

Retour de l'utilisateur sur la 0.7.9 : « Ça ne marche quasiment
pas. Revérifie dans l'intégralité et trouve la cause. » Causes
prouvées dans le code : (1) seul le listener de la grille recevait
les MOVE, après interception par l'AbsListView qui n'intercepte que
sur déplacement vertical — un glisser surtout horizontal ne
sélectionnait rien ; (2) la zone de bord basse (76 dp) était
mesurée au bas physique de la grille, entièrement cachée sous le
panneau de sélection flottant : doigt au bas visible = vitesse
nulle ; (3) chaque cellule traversée reconstruisait tout le panneau
de sélection et `collageSelection()` balayait toute la bibliothèque
par élément sélectionné, plus notification des trois adaptateurs et
rechargement des miniatures visibles ; (4) la pagination reconstruit
`displayedPhotos`, les cellules visibles portaient l'ancienne liste
et étaient rejetées par comparaison d'identité, et le ré-ancrage de
position luttait contre le geste ; (5) doigt sur un en-tête de jour
= sélection calée. Correction : la cellule d'origine transmet
MOVE/UP dès l'appui long (interception bloquée pendant le geste),
zone de bord mesurée au-dessus du panneau (84 dp), tenue du doigt au
bord suffisante dès l'appui long, cellule la plus proche sur
en-tête/interstice, panneau mis à jour en place, table uri en cache,
seul l'adaptateur du geste notifié, rebind léger des cellules
inchangées, contexte adopté seulement si l'ancre est stable,
cellules validées par uri à l'index, pas de ré-ancrage pendant le
geste, pincement nourri de tous les événements. Surfaces : Photos,
album ouvert, Favoris, Vidéos, Corbeille, Recherche, Coffre.

Sticker, demande du même jour : « Lorsque j'enregistre un sticker,
je veux uniquement la photo détourée, pas les bandes blanches
autour. » Le contour blanc dilaté est retiré à la composition :
aperçu, enregistrement (album Stickers inchangé) et partage
contiennent uniquement le sujet sur transparence, bord antialiasé
par l'alpha du masque, quel que soit le moteur (ML Kit ou U²-Netp).
L'ombre de soulèvement reste un effet d'écran, jamais dans le
fichier.

## Version 0.7.9 — Salutation alternée et sélection qui défile

Demandes de l'utilisateur : « alterne avec un peu de tout » pour la
pilule Bonjour/Bonsoir, et défilement automatique pendant la
sélection par glisser, vidéo à l'appui. Pilule d'ouverture en
rotation sans répétition : salut selon l'heure (Bonjour, Bel
après-midi, Bonsoir, Bonne nuit), souvenirs du jour (±3 jours,
fenêtre dite), lieu récent (« Bonsoir depuis Cannes », lieux
activés et base des villes déjà chargée seulement), nombre de
souvenirs, phrases courtes. Que des données déjà en mémoire ou en
cache : première page pour le lieu, cache rempli lors d'un
chargement complet précédent pour total et souvenirs (jour et
lendemain datés), variante sans donnée sautée, aucun scan ni
retard d'ouverture, animation inchangée. Sélection par glisser :
doigt dans les 76 dp du bord bas/haut de la grille = défilement
automatique proportionnel à la proximité du bord, sélection qui
suit les cellules traversées (dernière cellule visible si le doigt
dépasse), compteur à jour, arrêt net au centre, au relâcher, au
pincement et au changement d'écran ; pagination Photos demandée
pendant l'auto-défilement et contexte rattaché à la liste
reconstruite. Même mécanisme sur Photos, album ouvert, Favoris,
Vidéos, Corbeille, Recherche et Coffre ; captures éphémères non
concernées (grille manuelle reconstruite à chaque bascule, pas le
même mécanisme).

## Version 0.7.8 — Transitions fluides galerie ↔ photo

Retour de l'utilisateur, vidéo d'écran à l'appui : « Ce n'est pas très
fluide, regarde, il y a des latences et des mises en forme qui sont
vraiment pas bien faites. » Causes : l'animation miniature modifiait
les LayoutParams à chaque image (relayout complet de la racine, chrome
et bande de 81 miniatures compris), l'overlay était posé après le
premier dessin par-dessus la photo déjà pleine et l'interface visible
(double image, en-tête superposé), la bande de miniatures et le
préchargement des voisins concurrençaient la transition dans
`onCreate`, et le retour reconstruisait la grille pendant la
transition. Correction : overlay plein écran en place dès `onCreate`
avec la miniature déjà en cache, une seule vue redessinée par image
(rectangles source/destination interpolés, recadrage sans
déformation, coins arrondis interpolés), fond noir en fondu depuis/vers
la galerie translucide (aucun flash), photo et interface masquées
pendant l'animation puis révélées en fondu, bande de miniatures et
voisins différés après la transition, relecture MediaStore au retour
différée de 700 ms. Glisser-bas, pager et position conservée inchangés,
animations système désactivées respectées.

## Version 0.7.7 — Son et lecteur vidéo dans le swipe & clean

Demande de l'utilisateur : « Quand je suis sur le swipe and clean et
qu'une vidéo passe, je ne peux pas écouter le son de celle-ci. Et
j'aimerais bien aussi avoir un lecteur pour avancer la vidéo. »
Carte vidéo courante : bouton haut-parleur haut-droit (icônes verre
`volume`/`volume-off` sombre/clair créées dans le style, glyphe de
repli), état mémorisé (`swipe_video_sound`, coupé par défaut),
volume système respecté, focus audio transitoire demandé seulement
son actif + lecture, abandonné à la coupure, à la décision, à la
sortie de session et en arrière-plan ; carte suivante préchargée
sans lecteur ni son. Barre de lecture bas de carte : glissable
(seek), temps écoulé/total, suit la lecture (tick 250 ms), pause
pendant le scrub puis reprise selon l'état, boucle conservée,
touches consommées par les contrôles donc aucun conflit avec le
swipe ni le tap pause. Même carte pour Glisser et trier captures.
Visionneuse vidéo déjà complète (barre + son système), inchangée.

## Version 0.7.6 — Noms de villes et sélection des doublons

Retour de l'utilisateur, capture Recherche à l'appui : « il ne dit
pas quels lieux mais leur position ». Les albums par lieu affichent
maintenant un nom de ville (« Cannes », « Près de Carry-le-Rouet »,
« Près d'Embrun ») au lieu des seules coordonnées, grâce à la base
**GeoNames cities5000 embarquée** (70 272 villes, asset compact gzip
~1,0 Mo, licence CC BY 4.0, attribution dans Réglages > À propos et
`libs/README.md`), chargée paresseusement, plus proche voisin
haversine hors ligne, aucun réseau ni permission nouvelle.
Coordonnées en secondaire, nom personnalisé toujours prioritaire,
recherche par nom de ville, lieu dans la bulle de défilement rapide
et dans les infos photo (si les lieux sont activés).


Retour de l'utilisateur, captures à l'appui : « il n'y a pas de truc
qui dit que j'ai déjà sélectionné un doublon ». Dans Doublons,
Similaires et Rafales, une copie sélectionnée pour suppression porte
maintenant un voile rouge, une bordure, un badge « À supprimer » et
une croix ; le bouton du groupe passe en rouge « ✓ Sélectionné pour
suppression » (état partiel chiffré). Retoucher la copie ou le bouton
désélectionne, sans encadré « Déjà dans la vérification » ; toucher
une copie la sélectionne ou la retire, appui long pour l'ouvrir,
copies favorites gardées et dites, compteur du bas cohérent, position
dans la liste conservée.

## Version 0.7.5 — Le rouge et le vert du swipe & clean

Retour de l'utilisateur, vidéo d'écran à l'appui : « il n'y a pas le
rouge et le vert ». Cause prouvée : la clé d'icône du rond central
était écrite dans l'étiquette du rond, écrasant son étiquette de
recherche ; dès le premier mouvement, le rond devenait introuvable
et chaque mise à jour du voile abandonnait — voile et rond figés à
l'opacité quasi nulle du premier mouvement. Correction : la clé vit
sur l'icône enfant, l'étiquette du rond ne change jamais ; voile
plein carte ramené au-dessus de la photo et de la vidéo, rond blanc
au-dessus du voile, opacité proportionnelle jusqu'à pleine au seuil
(vert à droite, rouge à gauche, rose en haut), fondu au retour
élastique. Session normale et Glisser et trier, même carte.

## Version 0.7.4 — Vidéos droites dans le swipe & clean

Retour de l'utilisateur : « les vidéos se lancent sur le côté au
swipe and clean ». Cause : `MediaPlayer` applique déjà la rotation
métadonnée quand il rend vers une Surface (et rapporte les
dimensions déjà pivotées), et la carte re-pivotait la `TextureView`
par-dessus — double rotation, vidéo portrait sur le côté dès la
première image alors que le poster était droit. Correction :
`SwipeVideoLogic.textureFit` compare les dimensions rapportées par
le lecteur aux dimensions codées/d'affichage et ne pivote que si le
lecteur ne l'a pas fait ; en pratique on cadre seulement le rapport
d'affichage dans la carte, sans déformation, pour les rotations
0/90/180/270. Vérifié ailleurs : visionneuse et éditeur vidéo
(`VideoView`, rotation plateforme), posters et miniatures
(`getFrameAtTime` pivote déjà), extraction d'image (rotation
ajoutée seulement), coffre et Glisser et trier (mêmes chemins).

Même version, visuel de la session d'après captures et vidéo de
référence : le voile dégradé derrière la barre de navigation
restait affiché par-dessus la session (voile noir sur les boutons
Supprimer/Garder) — il suit désormais la visibilité de la barre.
« Supprimer » tient sur une ligne. Au glissement, voile plein
proportionnel comme la vidéo : vert à droite, rouge à gauche,
rose en haut, rond blanc central avec coche verte, corbeille
rouge ou cœur/horloge ; retour élastique en fondu.

## Version 0.7.3 — Collage compact et zoom par case

L'écran Collage est refait d'après le retour de l'utilisateur
(capture du 2027-01-01) : l'aperçu occupait presque tout l'écran et
l'en-tête chevauchait l'heure. Aperçu à **hauteur bornée** (40 % de
la hauteur en portrait, 62 % en paysage, collage centré au ratio
choisi), contrôles Grille/Format/Couleur/Épaisseur sur le reste de
l'écran, **insets système** comme les éditeurs et le sticker.
**Zoom par case** : pincement pour zoomer dans la case (jusqu'à 5x,
centré sur les doigts), glisser pour déplacer la photo dans sa
case, double tap pour zoomer (2,5x) ou revenir plein cadre, bornes
sans vide dans la case. L'échange par deux touches est conservé
(tap simple différé de 280 ms pour distinguer le double tap). Le
zoom suit la photo quand on échange les cases, et l'export
2400 px reflète exactement le zoom/déplacement de chaque case
(même logique pure `CollageLogic`, testée).

## Version 0.7.2 — Poignée glissable et icônes verre complètes

Défilement rapide refait d'après la vidéo de l'utilisateur : la
poignée au bord droit se **glisse verticalement** pour parcourir
toute la timeline proportionnellement (fini les flèches appui/appui
long de la 0.7.1). Pendant le geste, un rail fin avec graduations
et années (2026, 2025, 2024…) apparaît à droite et une bulle
flottante près de la poignée indique le mois et l'année, le nombre
d'articles du mois, le lieu si vous l'avez nommé, avec une
miniature du mois. Relâcher reste à l'endroit ; la poignée
s'efface après le défilement et réapparaît dès que la liste bouge.
Surfaces : Photos, Albums (bulle nom d'album + compteur), dossier
ouvert, Recherche (corps et résultats), Coffre, vérification
Super Delete, Super Delete, captures éphémères, groupes, Réglages
(bulle mois/année si daté, sinon pourcentage).

Pagination Photos : un glissement lointain demande les
métadonnées complètes (légères, ~11 000 lignes, aucun bitmap,
mécanisme existant) dès la saisie de la poignée ; la fraction
visée est réappliquée quand elles arrivent. Les miniatures restent
chargées au fur et à mesure du défilement, jamais toutes d'un coup.

Icônes verre complètes : les 12 actions principales fournies par
l'utilisateur plus 72 icônes générées dans le même style (tuile
verre dégradée, glyphe blanc épais), découpées des planches,
variante claire dérivée (tuile pâle, glyphe violet foncé
#2E1065), PNG transparents 192×192 optimisés palette dans
`app/src/main/assets/icons/dark|light/` (84 par thème). Tous les
types d'icônes ont un asset ; repli glyphe dessiné si un asset est
absent. Nouveaux concepts branchés : Super Delete, doublons,
photos floues, rafales, programmées, collections, captures,
lieux, empreinte, schéma, outils d'annotation de l'éditeur
(pinceau, texte, formes, emoji, flouter).

## Version 0.7.1 — Flèches de défilement et icônes refaites

Les 2 flèches au bord droit de l'écran Photos défilent vraiment :
appui = saut d'environ un écran, appui long = tout en haut / tout
en bas. Même pilule sur Albums, dossier ouvert (favoris, vidéos,
corbeille, album), résultats de Recherche, Coffre, vérification
Super Delete, et écrans défilants (Super Delete, captures
éphémères, Réglages, groupes, corps Recherche). Avant, la
languette de l'écran principal changeait la taille de la grille
(elle reste réglable par pincement, menu et Réglages).

Nouvelles icônes verre pour les 12 actions principales (Photos,
Albums, Recherche, Réglages, favori, partage, corbeille, supprimer,
copier, déplacer, informations, crayon), fournies par l'utilisateur,
variante sombre/claire selon le thème, PNG transparents dans
`app/src/main/assets/icons/`. Les autres icônes restent les glyphes
0.7.0 ; le jeu verre complet essayé en 0.7.1 a été rejeté.

Correctifs lots 1 et 2 : verrou d'application détecté au niveau
application (éditer > 30 s ne redemande plus le PIN, éditeurs fermés
après vrai arrière-plan), timeline paginée et affichée dans le même
ordre (datetaken sinon modification), barre de navigation opaque
avec voile dégradé et sans halo, flèches visibles seulement pendant
le défilement + bulle mois/année, bouton de jour avec état partiel,
albums ellipsés/nommés/lisibles, tuiles Recherche non rognées,
souvenirs raccourcis, thème Clair/Sombre/Système, interrupteurs
éteints gris, section Lecture, filtres Super Delete secondaires,
« restants à trier », contraste texte sur accents clairs.
Lieux : coordonnées renommables conservées ; noms de ville hors
ligne proposés alors (asset GeoNames CC-BY + plus proche voisin),
codés en 0.7.6 après validation par l'utilisateur.

## Version 0.7.0 — Captures éphémères

Intégration de l'application de référence « Mark - Auto Screenshot
deleter » en réimplémentation originale (boîte noire d'après capture,
vidéo et fiche publique ; aucun code/asset/texte repris, aucun
contournement de leur Premium : tout est débloqué, sans abonnement).

Nouvelle section **Captures éphémères** (Super Delete, Recherche,
Réglages) : fenêtre flottante après chaque capture (aperçu,
« Supprimer cette capture dans » 45 minutes / 2 heures / 3 jours,
durées personnalisables, Conserver, Partager et supprimer avec délai
réglable, modifier dans l'éditeur Pixelle, rappel, Capturer plus),
accueil avec durées modifiables, « N en attente » et statistiques
(supprimées, Mo libérés, Mo en corbeille), **Programmées** (compte à
rebours, annuler/conserver, supprimer maintenant, états honnêtes),
grille des captures groupée par jour avec filtres et sélection appui
long, collections illimitées, tri « Glisser et trier » (supprimer /
programmer / conserver, progression, annuler), recherche par le
**texte des captures** (OCR ML Kit Latin non embarqué, modèle
téléchargé une fois par Google Play services, reconnaissance sur
l'appareil, rien n'est envoyé ; étiquettes auto type véhicule/sport
absentes, aucun modèle local fiable), réglages complets (service,
fenêtre retardée 4 s réglable, fermeture sans choix, corbeille,
rappel mensuel, suppression automatique silencieuse, délai
partage-suppression ; widgets d'écran d'accueil absents, dit).

Mécanique honnête : service de premier plan opt-in avec
ContentObserver MediaStore, fenêtre flottante si l'autorisation
« afficher par-dessus » est accordée, sinon notification avec les
mêmes délais. Programmations persistantes + alarmes, reprise au
redémarrage. Suppression sans dialogue seulement via le dossier
Screenshots accordé une fois (SAF) ; sinon corbeille système
MediaStore avec accord Android groupé — Android interdit la
suppression silencieuse d'un média d'une autre application. Jamais
de suppression sans délai choisi ou mode silencieux explicite.
Permissions nouvelles demandées à l'activation : fenêtre flottante,
notifications, service de premier plan, redémarrage, alarmes
exactes (repli approché). Tests JVM 471.

## Version 0.6.6 — swipe & clean : choix du périmètre

Stickers enchaînables : appui long posé sur toutes les pages
photo, garde-fou page courante (retour terrain 0.6.5 : la page
voisine promue par le pager n'avait pas l'écouteur). Service
occupé : erreur explicite journalisée, jamais de silence.

En haut de Super Delete, choix **Photos**, **Captures d'écran**,
**Vidéos** ou **Tout confondu** (défaut, comportement historique),
mémorisé pour la fois suivante. Le périmètre s'applique à toutes
les sessions (Commencer, Aléatoire 30, mois, sélection rapide,
doublons, similaires, rafales) et aux compteurs, pourcentage et
taille affichés. Captures détectées par dossier Screenshots
(Pictures/DCIM), nom Screenshot_* et, en complément prudent,
dimensions exactes de l'écran hors dossier/nom d'appareil photo.
Photos = images hors captures. Photos floues reste réservé aux
photos hors captures ; similaires et rafales sont refusés en
périmètre Vidéos, avec un encadré qui l'explique au lieu d'une
session vide. Tests JVM 459.

## Version 0.6.5 — sticker : ML Kit simplifié + secours U²-Netp embarqué

Retour terrain 0.6.4 : crash natif ML Kit pendant le détourage
d'une photo d'objet, deux fois (journal : « processus de
détourage interrompu », application épargnée par l'isolation
`:sticker`). Diagnostic : combinaison masque premier plan +
masques multi-sujets à 1600 px, utilisée par aucun exemple
officiel (Androidify : bitmap premier plan seul ;
googlesamples : multi seul). Correction en échelle : ML Kit
façon Androidify (bitmap premier plan seul, 1024 px, copie
ARGB_8888), et si ML Kit échoue, ne trouve rien, expire ou
meurt, bascule automatique sur **U²-Netp embarqué**
(généraliste personnes/animaux/objets, Apache 2.0, ONNX
Runtime mobile MIT, hors ligne, aucun Play services).
Un moteur selfie personnes-uniquement a été écarté : la photo
de test est un objet. Pertes assumées : sélecteur
multi-sujets abandonné (un sujet combiné), qualité du secours
inférieure (entrée 320), APK 1,73 → ~11,2 Mo. Tests JVM 443.
Provenance et empreintes du modèle : `libs/README.md`.

## Version 0.6.4 — sticker (init ML Kit une fois) + coffre (suppression sans crash)

Retour terrain 0.6.2 avec détail technique exact :
`IllegalStateException : MlKitContext is already initialized`.
Cause prouvée (code + bytecode `common-18.10.0`) :
`MlKit.initialize()` n'est pas idempotent, et la 0.6.2
l'appelait deux fois dans le processus `:sticker` (démarrage du
service puis création du segmenter) ; le 2e appel bloquait tout
avant la vérification du modèle. Comparaison avec
`android/androidify` et `googlesamples/mlkit` (lecture seule,
aucun code copié) : même flux disponibilité →
`installModules` → `process`, segmenter unique réutilisé ;
eux tournent en processus principal sans initialisation
manuelle, notre isolation `:sticker` l'impose, exactement une
fois. Correction : garde statique par processus, cas « already
initialized » = succès. Coffre : supprimer le dernier élément
depuis la visionneuse bouclait sur la bande miniatures vide
(StackOverflow, retour accueil) ; corrigé, réanalyse complète
du coffre (index d'abord à la suppression, import
tout-ou-rien, export pré-contrôlé). Tests JVM 435.

## Version 0.6.3 — coffre réparé (miniature qui ne répondait pas)

Retour terrain : écran Coffre déverrouillé, miniature visible
(déchiffrement OK), mais toucher la miniature ne faisait
« rien du tout ». Faiblesses prouvées dans le code 0.6.2 :
listeners posés sur chaque cellule d'une `GridView` (à la merci
de l'interception des gestes par l'AbsListView, appui long
compris), et état « glisser de sélection » pouvant survivre au
geste qui l'avait créé (`ACTION_UP` consommé par la cellule,
jamais reçu par le listener tactile de la grille ; aucun reset
au changement d'écran, à l'effacement de la sélection ni à la
sortie du coffre) — le listener tactile consommait alors les
gestes suivants en silence.

Correction : tap et appui long au niveau de la grille
(`setOnItemClickListener` / `setOnItemLongClickListener`,
cellules et enfants non cliquables), décisions pures testées
(`VaultLogic`), un nouveau `ACTION_DOWN` n'est jamais consommé
par un glisser hérité (oublié au passage), reset du glisser au
changement d'écran / effacement de sélection / arrière-plan /
sortie du coffre. Ouverture coffre journalisée : échec =
encadré honnête avec détail technique + entrée au journal
(type seul, ni nom ni URI), jamais silence ni crash ; même
journalisation pour restauration/suppression incomplètes et
élément introuvable en visionneuse. Format chiffré et index
inchangés : le contenu existant reste lisible. Tests JVM 429.

## Version 0.6.2 — sticker réparé (initialisation ML Kit du processus isolé)

Retour terrain 0.6.1 : plus de crash, mais encadré
« Détourage indisponible — Les services Google nécessaires au
détourage ne répondent pas sur cet appareil. » Cause prouvée
dans le code et le bytecode des AAR : `MlKitInitProvider` est
déclaré sans `android:process`, il ne tourne donc que dans le
processus principal. Dans le processus `:sticker` ajouté en
0.6.1, ML Kit n'était jamais initialisé et
`SubjectSegmentation.getClient()` levait « MlKitContext has
not been initialized », rattrapé en encadré générique.
La valeur `subject_segment` de la méta-donnée
`com.google.mlkit.vision.DEPENDENCIES` est bien celle de la
documentation officielle.

Correction : `MlKit.initialize(context)` dans
`StickerService.onCreate` et avant la création du segmenter,
isolation `:sticker` conservée. (Rectifié en 0.6.4 : cette API
n'est pas idempotente, le double appel bloquait le détourage.)
Codes d'erreur exacts (`ApiException` statusCode,
`MlKitException` errorCode, état ModuleInstall) journalisés
et affichés en petit « Détail technique » dans l'encadré,
sans nom de photo ni URI. Insets système appliqués à
l'écran sticker (titre et bouton fermer sous la barre de
statut). Tests JVM 419.

## Version 0.6.1 — correction du crash de détourage et du journal

Retour terrain 0.6.0 : l'application crashait pendant
« Détourage du sujet… » et le journal des crashs disait
« Aucun crash enregistré ». Analyse statique de l'APK 0.6.0 :
fermeture des classes quasi complète (aucune référence
AppCompat/Kotlin/coroutines ; seul `androidx.customview`
manquait, via viewpager, sans rapport avec le sticker — ajouté),
manifeste fusionné complet, versions conformes aux POM. Le
crash n'est donc pas une classe manquante de l'élagage : tout
indique une mort native du modèle ML Kit (beta, code natif
MediaPipe chargé depuis Play services), qu'aucun
`try/catch` ni handler Java ne voit — d'où le journal vide,
le handler n'étant en plus installé que dans les activités.

Correction : le détourage tourne maintenant dans un processus
séparé (`StickerService`, processus `:sticker`). Si le modèle
crash en natif, seul ce processus meurt : l'écran sticker reste
ouvert, affiche un encadré honnête avec Réessayer et inscrit
l'interruption au journal. Avant l'appel ML Kit, un marqueur
« détourage commencé » est persisté et effacé en cas de succès :
si l'application entière meurt quand même, le prochain
lancement convertit le marqueur en entrée de journal (date,
écran, type, dimensions — jamais nom ni URI). Le journal est
installé dès le démarrage du processus (`PixelleApplication`,
avant providers et écrans, dans les deux processus), écriture
forcée sur disque, et toutes les erreurs du chemin sticker
sont rattrapées (`Throwable`) en encadré, jamais en crash.
Ajouts : visibilité du package Play services (`<queries>`),
dépendance `androidx.customview` 1.0.0 épinglée, image de
détourage bornée à 1600 px (2048 en 0.6.0). Tests JVM 414.
Non testé sur l'appareil côté développement : si le modèle
crash encore sur la même photo, l'écran doit rester ouvert
avec l'encadré et le journal doit contenir l'interruption —
c'est le test à faire en premier.

## Version 0.6.0 — sticker en appui long

Sur une photo ouverte dans la visionneuse, **appui long** (photo non
zoomée) : le sujet est détouré sur l'appareil avec ML Kit Subject
Segmentation, se soulève sur la photo assombrie/floutée avec un
contour blanc façon sticker et une ombre douce. Boutons
**Enregistrer** (PNG à fond transparent dans l'album « Stickers »,
`Pictures/Stickers`, visible ensuite dans la galerie), **Partager**
(PNG temporaire servi par un provider maison non exporté) et
**Fermer**. S'il y a plusieurs sujets, un sélecteur en miniatures
permet de choisir (le plus grand d'abord, 8 maximum). Image bornée
à 2048 px de grand côté pour ne pas saturer la mémoire.

Première utilisation : le modèle de détourage est téléchargé une
seule fois par Google Play services (état d'attente dans un encadré
aux couleurs de l'appli, progression si fournie, échec hors ligne =
message honnête et bouton Réessayer) ; ensuite le détourage tourne
hors ligne et la photo n'est jamais envoyée. Aucun sujet détecté ou
photo inadaptée : encadré honnête, retour propre à la photo. Coffre :
sticker refusé (un sticker enregistré/partagé sortirait du coffre en
clair), comme le partage et Lens. Vidéos : pas de sticker, appui
long sans effet. Gestes existants inchangés (tap, double tap zoom,
pager suivi au doigt, glisser bas) : l'appui long ne se déclenche
que photo non zoomée et sans geste en cours.

Technique : première dépendance externe de l'appli. Les AAR/JAR ML
Kit, Play services, Firebase/DataTransport et AndroidX nécessaires
(31 artefacts, ~3,6 Mo) sont épinglés avec SHA-256 dans
`libs/deps.txt`, récupérés par `tools/fetch-deps.sh` dans
`libs/cache/` (non versionné) et fusionnés par `build.sh` sans
Gradle (ressources aapt2, classes javac/d8, manifeste fusionné à la
main). Ensemble élagué de ce qu'aucune classe ne référence
(AppCompat et son sous-arbre notamment) ; détail et licences dans
`libs/README.md` et `LICENSE-APACHE-2.0.txt`. L'APK passe d'environ
0,5 Mo à environ 1,7 Mo (pas de R8/shrink dans la chaîne manuelle).
Limite honnête : ML Kit journalise des métriques d'usage via
DataTransport (envoyées à Google par la bibliothèque, jamais les
photos) ; qualité du détourage et téléchargement du modèle non
testés sur l'appareil côté développement.

## Version 0.5.3 — Pixelle : nouveau nom, nouveau logo

L'application change de nom : **Pixelle** (entre pixel et
galerie), nom affiché partout (lanceur, Réglages, textes) ;
le package `fr.dartist.supergallery`, les données et le
coffre sont inchangés, l'installation se fait par-dessus.
Nouveau logo fourni par l'utilisateur : moulinet aux quatre
pétales dégradés (jaune-orange/rouge, violet/rose, bleu,
vert) sur fond blanc, remplaçant l'ancien « Moulinet violet ».
Coins noirs de l'image source retirés, pétales extraits sur
transparence, icône adaptative (fond blanc, pétales dans la
zone sûre : aucun pétale coupé en masque rond, squircle ou
carré arrondi), icônes legacy toutes densités, variante
monochrome pour les icônes thématiques, logo aussi affiché
dans la carte Nouveautés des Réglages.

## Version 0.5.2 — vidéos lisibles dans le swipe & clean

Signalé sur l'appareil : impossible de voir les vidéos pendant
le tri swipe-and-clean. Cause : la carte ne contenait que deux
ImageView, aucun lecteur — au mieux un poster figé (souvent la
première image, noire), au pire une carte noire quand la
miniature plateforme pleine taille échouait. Corrigé : poster
net immédiat (borné, pris à ~1 s), lecture muette en boucle
dans la carte courante (TextureView : suit le geste et le clip
arrondi), tap = pause/lecture, badge durée, gestes
garder/supprimer/favori inchangés, carte suivante en poster
préchargé seulement, lecteur libéré à chaque décision/sortie.
Même cause corrigée ailleurs : poster vidéo de repli par
retriever quand la miniature plateforme échoue (vérification,
groupes similaires/doublons/floues, cellules du coffre qui
étaient noires), badge durée ajouté en vérification et groupes.
À valider sur l'appareil : lecture, tap, swipe pendant lecture.

## Version 0.5.1 — correction visuelle urgente

La 0.5.0 affichait tout l'écran Photos flouté, icônes de
navigation au milieu : la couche « verre dépoli » redessinait le
contenu de la galerie dans une vue MATCH_PARENT placée dans une
pilule wrap_content, ce qui gonflait la barre de navigation à
tout l'écran et repeignait la galerie floutée par-dessus.
Corrigé : mécanisme retiré entièrement, retour à la pilule
opaque nette centrée en bas de la 0.4.6, halo à largeur fixe,
aucun redraw de contenu, aucun flou hors fond de carte de tri
Super Delete (clippé à la carte, voulu). Le reste des cinq
vagues 0.5.0 est inchangé. À revalider sur le Pixel.

## Version 0.5.0 — les cinq vagues

1. **Nettoyage intelligent** : similaires visuels par empreintes
   perceptuelles dHash + pHash sur miniatures (double seuil prudent,
   cache incrémental, meilleure copie gardée, favori toujours gardé),
   catégorie Super Delete « Photos floues » (variance du laplacien,
   verdicts prudents, captures exclues, vérification avant toute
   suppression, rien de pré-coché), rafales conservées, espace
   récupérable réel affiché. Scans en arrière-plan avec progression
   et annulation. Limite : seuils non calibrés sur la vraie galerie,
   premier scan de ~11 000 photos non mesuré sur l'appareil.
2. **Coffre renforcé** : fichiers chiffrés AES-256-GCM (clé DEK
   emballée par Android Keystore, index chiffré), migration des
   anciens éléments en clair élément par élément, vérifiée par
   déchiffrement complet avant suppression du clair, reprenable,
   échec = original intact. Vidéos lues en accès aléatoire déchiffré
   sans clair sur disque. Schéma 3x3 en plus de l'empreinte et du
   code PIN (hash salé PBKDF2, limite d'essais partagée, PIN maître).
   Export de secours en fichier unique chiffré protégé par mot de
   passe (12 caractères min.), import vérifié tout-ou-rien,
   doublons ignorés. Limites honnêtes : empreinte/PIN/schéma sont la
   barrière d'accès dans l'appli, la clé Keystore n'est pas liée à
   l'empreinte (pour ne pas détruire le coffre si les empreintes
   changent) ; si la clé Keystore devient illisible, les données
   restent intactes mais seul l'import d'un export de secours
   récupère le contenu — faites un export.
3. **Souvenirs et recherche** : carte « Souvenirs et lieux » dans
   Recherche, souvenirs du même jour il y a 1/2/3 ans (fenêtre
   ±3 jours dite dans l'écran), albums par lieu regroupés depuis
   les coordonnées EXIF déjà présentes dans les photos, en option
   seulement (permission « position des médias » demandée à
   l'activation, jamais au lancement), libellés en coordonnées
   arrondies renommables localement, aucun envoi réseau, aucun
   Geocoder (il peut passer par le réseau), aucune adresse inventée.
   Recherche du texte dans les photos : impossible localement sans
   modèle externe — limite écrite dans l'écran, Google Lens par
   photo reste la porte de sortie à la demande. Pas de faux OCR.
4. **Éditeur** : recadrage vidéo réel par réencodage H.264
   (formats centrés, coupe à l'image près, rotation intégrée, son
   AAC copié quand conservé, progression/annulation, copie même
   album ; grand côté 1920 px max, vidéos HDR possiblement moins
   éclatantes, « Original » garde la copie sans réencodage),
   masque pinceau dans la retouche (peindre/effacer, taille, plume,
   exposition locale, voile rouge, annuler le trait), collages de
   2 à 9 photos (grilles, formats, bordures, échange par deux
   touches, enregistrement dans l'album de la première photo).
5. **Finition** : la photo grandit depuis sa cellule de galerie et
   y retourne au Retour (position conservée, animations désactivées
   respectées, repli fondu si la cellule est inconnue), pilule de
   navigation en verre dépoli (retiré en 0.5.1, voir ci-dessus :
   pilule opaque nette), police arrondie Nunito intégrée (SIL OFL
   1.1, licence dans le dépôt).

Tests JVM : 374 vérifications. Aucune de ces nouveautés n'a été
testée sur l'appareil côté développement : premier scan nettoyage
et lieux à ~11 000 photos, migration du coffre réel, lecture vidéo
du coffre, export/import, recadrage vidéo selon codec, sensation des transitions restent à valider sur le
Pixel.

## Version 0.4.6 — glisser vers le bas pour retourner à la galerie

Sur une photo ou une vidéo, glisser vers le bas suit le doigt : la
photo descend, le fond noir s'éclaircit sur la galerie derrière
(fenêtre visionneuse translucide), léger rétrécissement. Relâcher
au-delà d'environ 120 dp (plafonné au quart de la hauteur) ou lancer
rapidement vers le bas ferme vers la galerie à la position conservée
(0.4.5) ; en dessous, retour élastique en place. Lancer vers le haut
rejette la fermeture. Animations Android désactivées respectées.

Conflits gérés : l'axe dominant verrouille le geste (horizontal =
pager, vertical descendant = fermeture, diagonale sans axe tant
qu'aucun ne domine) ; zoomée, panoramique d'abord, fermeture
seulement quand le haut de l'image est atteint et qu'on continue
vers le bas ; pincement annule proprement ; double tap et tap
simple (interface) inchangés ; bande de miniatures, pilule
d'actions, en-tête et contrôles vidéo (lecture, curseur) ne
déclenchent pas la fermeture. Vidéo en lecture : poster figé
pendant le geste, pause et position sauvée à la fermeture comme
avec Retour, reprise si retour élastique. Coordonnées brutes écran
pour le suivi (la vue bouge sous le doigt). Logique DismissLogic
testée sur JVM : 305 vérifications.

## Version 0.4.5 — position conservée après chaque action

Retour appareil : certaines pages renvoyaient en haut après une
action. La position de défilement est maintenant conservée partout :
Photos, Albums et album ouvert, Recherche et résultats, Favoris,
Vidéos, Corbeille, Coffre, Réglages, Super Delete (retour session,
vérification, groupes), visionneuse (zoom et bande de miniatures),
éditeur photo (ratios, retouche, filtres, outils) et éditeur vidéo.
Les listes se ré-ancrent sur le même élément visible (ou le voisin
qui prend sa place si l'élément a disparu : suppression, retrait de
favori), jamais de retour en haut sauf liste vide ou changement
volontaire d'écran, de tri ou de recherche. Retour visionneuse/
éditeur, changement d'onglet, rotation, arrière-plan et
rechargement en arrière-plan ne font plus sauter l'écran.
Logique ScrollLogic testée sur JVM : 267 vérifications.

## Version 0.4.4 — favori corrigé, test complet

Retour appareil : un favori retiré restait dans la liste Favoris.
Cause : chaque écran avait sa propre copie mémoire des favoris.
Caches désormais partagés et verrouillés, retrait immédiat partout
(visionneuse, sélection, Super Delete, compteur).

Test complet de l'application (voir TESTS.md) et correction des
bugs prouvés par le code : relecture MediaStore au retour
caméra/visionneuse/éditeur, demandes de chargement perdues, double
ouverture sur le mauvais média, annulation de corbeille gardant la
sélection, décision Super Delete au mauvais média, médias épargnés
marqués triés, visionneuse (pause pendant accrochage, position
vidéo, retrait du média visé après copie coffre), éditeur vidéo
bloqué depuis coffre/corbeille et orientation juste, éditeur photo
(préréglages spatiaux appliqués, remplacement sans réduction
silencieuse), coffre (verrou partagé, index jamais effacé sur
lecture ratée, synchronisation disque), PIN sans fail-open, IA
sans purge sur snapshot partiel, erreurs importantes plus jamais
silencieuses, journal de crash assaini. Suspects restants listés
honnêtement dans TESTS.md. Tests JVM : 250 vérifications.

## Version 0.4.3 — sélection multiple comme la capture

Retour sur l'appareil avec capture de la référence : la sélection
multiple est refaite à l'identique, en français, réimplémentation
originale.

- **Cercle de jour** : à droite de chaque en-tête de jour de Photos,
  un grand cercle gris vide ; toucher sélectionne tout le jour
  chargé/affiché, le cercle devient violet plein à coche blanche,
  retoucher désélectionne tout le jour. Jour partiellement
  sélectionné = cercle vide, comme la capture. En pagination
  partielle, seuls les médias déjà chargés du jour sont touchés —
  rien n'est sélectionné en secret dans les pages non chargées.
- **Cellules** : voile violet translucide sur toute la miniature et
  rond blanc à coche violette en haut à droite ; rien sur les
  cellules non sélectionnées. Fondu doux au changement d'état.
- **Panneau bas flottant** : grande carte sombre très arrondie
  au-dessus de la barre gestuelle, « Sélectionnés N » et ✕ en haut,
  puis Partager, Masquer (coffre), Favori, Copier, Déplacer,
  Supprimer en icône + libellé. Il remplace la navigation basse
  pendant la sélection et apparaît en montée + fondu. Même panneau
  dans les albums ouverts, les favoris, les vidéos, la recherche et
  le coffre (Restaurer / Supprimer) ; la corbeille garde Partager,
  Restaurer, Favori, Copier, Déplacer, Supprimer définitivement.
  La création d'album par sélection garde son bouton « Créer ».
- **Gestes** : appui long puis taps, appui long puis glisser pour
  sélectionner/désélectionner toute une plage, retour arrière ou ✕
  pour sortir. Compteur toujours égal au nombre réellement
  sélectionné. Animations désactivées Android respectées.

## Version 0.4.2 — éditeur vidéo, retouche type LightCraft, anti-crash

Retours sur l'appareil : crashs signalés à l'ouverture (puis
« c'est bon en fait » — l'encadré vu était le refus d'éditer une
vidéo), demande d'un éditeur vidéo et d'un éditeur photo inspiré de
LightCraft (éditeur uniquement, pas l'accueil). Réimplémentation
originale en boîte noire : aucun code ni asset repris de LightCraft,
seuls les concepts de panneaux sont repris.

- **Éditeur vidéo** (crayon sur une vidéo) : timeline à miniatures,
  coupe début/fin avec aperçu en boucle dans la zone, pivoter
  0/90/180/270°, couper le son, vitesse 0,5/1/1,5/2×, extraction de
  l'image actuelle en photo. Enregistrement en **copie dans le même
  album** via MediaExtractor/MediaMuxer sans réencodage, progression
  et annulation, original jamais écrasé, échec = message clair et
  nettoyage. Limites dites dans l'écran : début réel à l'image-clé
  précédente, son retiré si vitesse ≠ 1×, recadrage vidéo en vague
  suivante (rien de simulé).
- **Retouche photo en panneaux** (onglet Ajuster) : Lumière
  (exposition, contraste, hautes lumières, ombres, blancs, noirs…),
  Couleur (température, teinte, vibrance, saturation…), **courbe des
  tons** à points glissables (LUT monotone), **mixeur 8 couleurs**
  (teinte/saturation/luminance par bande), **étalonnage** ombres/
  moyens/hautes lumières, Effets (clarté, vignette, grain, flou),
  Détail (netteté), **masque local** radial/linéaire (exposition
  locale, taille/position, plume, angle), **préréglages** nommés
  avec intensité. Avant/après maintenu, annuler/refaire, enregistrement
  copie/remplacement vérifié inchangés. Restent pour une vague
  suivante : masque pinceau, effacer/corriger, réduction de bruit,
  texture/déhaze dédiés.
- **Anti-crash** (durcissement conservé) :

- **Mémoire visionneuse plafonnée** : photo affichée ≤ 12 Mo décodés,
  voisine de pager et posters ≤ 4 Mo (promue en nette après
  accrochage), dimension maximale 4096 px (panoramas et captures
  longues), décodages plein écran **un par un** (avant : deux en
  parallèle, chacun avec sa copie de rotation EXIF), cache réduit
  avant l'ouverture, repli automatique en résolution inférieure sur
  manque de mémoire, miniature plateforme en repli des formats non
  décodables (HEIC/RAW/corrompu selon l'appareil).
- **Vidéo** : écouteurs installés avant l'ouverture du fichier,
  erreur de codec/fichier = poster conservé + encadré (jamais de
  crash ni d'écran noir), lecteur libéré systématiquement, rappels
  périmés ignorés lors des changements rapides photo↔vidéo et du
  retour arrière pendant la préparation, positions bornées.
- **Pivoter** : plafonds décroissants 32/16/8 Mo avec repli (avant :
  photo 12 MP + copie pivotée ≈ 96 Mo, manque de mémoire non
  rattrapé). Gardes index/URI partout, éditeur protégé de même.
- **Journal de crash amélioré** : 3 derniers crashs (date, version,
  Android, écran, type/dimensions/taille du média — jamais de nom de
  fichier), copiable **et partageable** depuis Réglages > À propos.
  Si un crash subsiste, c'est ce journal qu'il faut envoyer.

## Version 0.4.1 — balayage animé dans la visionneuse

- **Pager suivi au doigt** : la photo suit le doigt horizontalement,
  la voisine entre en glissant à côté (espace noir entre les deux),
  accrochage doux (~160-320 ms, décélération) si le quart de l'écran
  ou un lancer rapide est atteint, sinon retour élastique. Aux
  extrémités, résistance élastique sans voisine fantôme.
- **Gestes** : zoomée, la photo se déplace d'abord au doigt ; au bord,
  continuer de pousser change de photo. Pincement, double tap zoomé
  animé et tap (interface) conservés. Vidéos balayables : pause
  propre pendant le geste, reprise si retour, poster net de la
  voisine puis lecteur avec reprise après accrochage.
- **Transitions** : ouverture/retour visionneuse en fondu, éditeur en
  fondu puis glissement retour, menu en fondu, feuille d'infos
  montante/descendante, interface qui s'efface en douceur, miniatures
  voisines accrochées en pager et lointaines en fondu-glissement.
- Performance préservée : courante + voisine seulement comme vues,
  voisines ±1 préchargées échantillonnées écran, aucun redécodage
  pendant le geste. Animations désactivées Android respectées.

## Version 0.4.0 — audit complet, animations et sécurité des données

Audit complet contre les captures et vidéos de référence : détail
écran par écran, écarts restants et limites dans [AUDIT.md](AUDIT.md).
Ce n'est pas « 100 % pareil » : catégories IA nature/animaux/nourriture
absentes, pas de schéma de coffre, dialogues Android incompressibles.

- **Animations de la référence** : chargement fleur violette +
  « Chargement… », salutation selon l'heure qui se morphose en
  navigation (sans message « Pro »), halo violet, pastille active qui
  glisse, transitions d'écran douces, barre du bas **centrée comme un
  ensemble** (pilule + corbeille), navigation visible sur Super Delete
  avec corbeille violette pleine. Respect des animations désactivées.
- **Fidélité** : languette grille bord droit, cartes albums portrait,
  tri albums par nombre, boutons Recherche sans compteurs, anneau IA
  autour d'une photo ronde, miniatures rondes chevauchées (Recherche,
  Super Delete), badge % festonné, pastilles couleur carrées arrondies,
  titres de réglages dans les cartes, interrupteurs/curseurs violets,
  icônes de navigation pleines, son de suppression réglable.
- **Aucune perte de fichier** : copies relues et vérifiées par
  SHA-256 avant tout retrait d'original, remplacement d'original via
  temporaire vérifié (jamais de troncature directe, formats non-JPEG
  refusés), doublons à empreinte complète, coffre à index atomique et
  restauration vérifiée, miniatures du coffre en mémoire seule.
- **Sécurité** : PIN PBKDF2 avec limite d'essais, reverrouillage après
  30 s en arrière-plan, mise à jour restreinte au dépôt GitHub et
  bornée en taille.
- **Performance** : plafond mémoire plein écran en octets, éditeur
  économe (libérations, identité sans copie, repli mémoire), cache
  miniatures borné et atomique, image nette prioritaire, recherche et
  mois en un passage. Pagination 240 et acquis 0.3.1 inchangés.

## Version 0.3.2 — jolis encadrés, plus d'encarts flottants

- **Tous les dialogues de l'application** (confirmation coffre,
  suppressions, renommer, code PIN, choix de tri, éditeur, mise à
  jour…) sont des **encadrés maison** : coins très arrondis, fond
  sombre `#1C1C22` (blanc en thème clair), bordure fine, icône dans
  un carré arrondi teinté de la couleur d'accent, boutons pilules
  (principal à l'accent, secondaire discret, destructeur rouge),
  fond assombri et entrée douce. Plus aucun petit écran gris carré
  du système dans l'application.
- **Plus aucun encart flottant en bas de l'écran** après une action :
  le résultat se voit dans l'écran (cœur favori rempli et animé,
  badge, état du bouton, progression). Seules les erreurs et les
  résultats que l'écran ne montre pas ouvrent un encadré clair.
- Restent dessinés par Android, donc non restylables : confirmation
  corbeille/suppression système, empreinte, feuille de partage,
  demandes de permission et installation de la mise à jour.

## Version 0.3.1 — fluidité et stabilité

- **Chargement au fur et à mesure** : première page de 240 médias
  affichée tout de suite, pages suivantes chargées en approchant du
  bas du défilement (une page d'avance maximum). Les métadonnées
  complètes ne sont chargées qu'à la demande (albums, recherche,
  Super Delete, tris nom/taille) — jamais les bitmaps hors écran.
- **Miniatures** : cache mémoire + cache disque persistant, décodage à
  la taille de la cellule, tâches abandonnées dès qu'une cellule sort
  de l'écran, file bornée. Principes inspirés de ReFra (galerie
  Android open source, Apache-2.0), réimplémentés en Java framework.
- **Visionneuse durcie** : bande de miniatures fenêtrée (81 vues
  maximum au lieu d'une par média), photo plein écran échantillonnée
  pour l'écran (12 Mo au lieu de 48 Mo pour du 12 MP), voisins
  immédiats seulement, repli automatique si la mémoire manque.
- **Journal du dernier crash** local, consultable et copiable dans
  Réglages > À propos, aucun envoi automatique.

## Version 0.3.0 — visionneuse, éditeur, coffre et IA locale

- **Cartes de tri nettes** : fond flouté de la même image et photo nette
  au centre, décodée à la résolution de l'écran (plus de miniature de
  grille étirée, cause du flou des captures d'écran en 0.2.0).
  Préchargement des 2 prochaines cartes, poster vidéo net.
- **Visionneuse** comme les captures : fond noir, date et heure locale,
  bande de miniatures défilante, pilule cœur / crayon / œil barré /
  partage / corbeille, tap pour masquer l'interface, plein écran
  immersif. Menu ⋮ : Google Lens (si présent), Pivoter, Renommer, Fond
  d'écran ou contact, Ouvrir avec, Copier/Déplacer, luminosité.
  Feuille d'infos : nom et dossier, taille, pixels, mégapixels, appareil
  et pastilles EXIF (ouverture, vitesse, ISO) quand elles existent.
- **Éditeur** complet, tout débloqué : Recadrer (cadre grille des tiers,
  15 ratios défilants, règle de redressement, retournements, rotations),
  Ajuster (**19 curseurs**), Filtres (**30 filtres** originaux à
  intensité réglable, aperçus sur la photo), Annoter (dessin, néon,
  texte, formes, emoji, floutage/pixelisation au doigt), annuler/refaire,
  comparer en maintenant, enregistrement en copie ou remplacement
  explicite, JPEG qualité élevée, EXIF de base préservé.
- **Coffre privé réel** : copie vérifiée par empreinte SHA-256 dans
  l'espace privé de l'application, originaux à la corbeille Android avec
  confirmation système, restauration vers l'album d'origine. Ouverture
  par empreinte ou code PIN (empreinte salée, jamais en clair), nom
  personnalisable, bouton masquable (réouverture : appui long sur le
  titre « Recherche »), verrouillage automatique à la sortie,
  verrouillage de toute l'application en option, masquage dans les
  applications récentes en option. Albums entiers et sélection multiple
  déplaçables au coffre. Pas de schéma de déverrouillage.
- **IA locale v1, honnête** : interrupteur (désactivée = aucune analyse,
  aucune batterie), indexation incrémentale en arrière-plan avec
  progression, annulable, reprise par cache sans tout réanalyser.
  Catégories calculées sur l'appareil : Personnes et visages (détection
  de visages Android), Portraits et selfies (visage occupant une grande
  part de l'image), Captures d'écran, Documents (heuristique prudente),
  Vidéos. Nature, animaux et nourriture ne sont **pas** affichés : sans
  modèle externe, rien de fiable ne les distingue sur l'appareil.
  Recherche par mot-clé sur les catégories, le nom, l'album et le mois.
  Aucun envoi réseau.
- **Super Delete comme la vidéo** : vérification « Supprimer ces N ?
  Touche une photo pour la garder » avec ✕ sur chaque vignette et
  boutons « Tout garder » / « Supprimer · taille », écrans de scan
  plein écran pour Doublons et Similaires (anneau violet, pourcentage,
  photo qui change, Annuler effectif), session « Aléatoire, 1 sur 30 ».
- Sauvegarde Android désactivée (`allowBackup=false`) pour que le coffre
  reste dans l'espace privé de l'appareil.

## Version 0.2.0 — nouvelle interface et Super Delete

- **Interface refaite** d'après les captures de référence : thème sombre
  par défaut (fond noir, accent violet, cartes gris très foncé), navigation
  basse flottante en pilule (Photos, Albums, Recherche, Réglages) plus
  bouton rond Super Delete, aucun bouton « Pro » : tout est débloqué.
- **Photos** groupées par jour (« Aujourd'hui mercredi », « Hier mardi »,
  « 28 décembre 2026 lundi » + compteur), grille 3 colonnes par défaut,
  pincement 2 à 6 colonnes.
- **Albums** en cartes pleine image (nom + compteur en surimpression),
  album « Récents » en premier, recherche, création d'album (nom puis
  choix des photos), colonnes et tri réglables, épinglage et couverture
  au choix (appui long).
- **Recherche** : champ nom/album/mois, accès Favoris, Vidéos,
  Similaires, Corbeille ; Coffre et IA livrés en 0.3.0.
- **Réglages** en sections : Apparence (mode sombre, 12 couleurs,
  format de date, luminosité, reprise/lecture auto/répétition vidéo),
  Confidentialité et sécurité, Fonctions, À propos (version, mise à jour,
  cache).
- **Super Delete** : progression du tri, sélections rapides (7 derniers
  jours, captures, grosses vidéos, WhatsApp, grosses photos) et mois,
  avec compteurs et tailles réels. **Session swipe-and-clean** : carte
  plein écran qui suit le doigt avec inclinaison, gauche = supprimer
  (voile rouge), droite = garder (voile vert), haut ou cœur = favori
  (voile rose), annuler, badge des suppressions en attente, écran de
  vérification avec espace à libérer, puis corbeille MediaStore.
- **Doublons** : candidats par taille exacte, empreinte échantillonnée
  (début/milieu/fin) calculée en arrière-plan avec progression, annulable
  et mise en cache — jamais de lecture des 90 Go d'une galerie entière.
  **Similaires** : rafales (mêmes dimensions, moins d'une minute d'écart),
  présenté comme tel, sans analyse d'image.
- **Icône** « Moulinet violet » : 4 cercles colorés décalés et étincelle
  blanche sur fond violet foncé (vectoriel original).
- Corrections : plus aucun texte sous la barre de statut (insets système
  sur tous les écrans), contrastes corrects dans les deux thèmes, plus de
  titre/version en en-tête (version dans Réglages > À propos).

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
   (asset de la release, nom exact `Pixelle-X_Y_Z.apk`), `sha256`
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

- La copie/déplacement vise les albums existants ou un nouvel album
  nommé (dossier `Pictures/<nom>/` créé par la copie, depuis la 0.2.0).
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
# -> build/Pixelle-0_6_4.apk
```

Le script compile avec `aapt2`, `javac`, `d8`, `zipalign` et `apksigner`
(sans Gradle) ; il récupère d'abord les dépendances ML Kit épinglées
(`tools/fetch-deps.sh`, SHA-256 vérifiés, cache `libs/cache/` ensuite
utilisable hors ligne). La clé de signature stable vit **hors du dépôt**
(`SUPER_GALLERY_KEYSTORE`, sinon `~/workspace/toolchains/super-gallery.keystore`
s'il existe) pour que chaque version s'installe par-dessus la précédente ;
à défaut, une clé de développement est générée dans `build/`.
Le workflow GitHub Actions compile l'APK en déclenchement manuel
uniquement (et sur pull requests) et le publie en artefact
(signature de développement, différente de l'APK de release).

Tests de la logique pure (tri, recherche, formats, mise à jour) :

```bash
javac -encoding UTF-8 -d /tmp/sg-test \
  app/src/main/java/fr/dartist/supergallery/MediaItem.java \
  app/src/main/java/fr/dartist/supergallery/MediaLogic.java \
  app/src/main/java/fr/dartist/supergallery/CleanLogic.java \
  app/src/main/java/fr/dartist/supergallery/SwipeSession.java \
  app/src/main/java/fr/dartist/supergallery/UpdateLogic.java \
  app/src/main/java/fr/dartist/supergallery/EditLogic.java \
  app/src/main/java/fr/dartist/supergallery/PerfLogic.java \
  app/src/main/java/fr/dartist/supergallery/PagerLogic.java \
  app/src/main/java/fr/dartist/supergallery/FeedbackLogic.java \
  app/src/main/java/fr/dartist/supergallery/CrashLogic.java \
  app/src/main/java/fr/dartist/supergallery/LightCraftLogic.java \
  app/src/main/java/fr/dartist/supergallery/VideoEditLogic.java \
  tests/MediaLogicTest.java
java -cp /tmp/sg-test MediaLogicTest
```

## Suite

Coffre, éditeur et IA locale v1 sont livrés en 0.3.0. Restent décrits
dans [ROADMAP.md](ROADMAP.md) : schéma de déverrouillage, catégories
nature/animaux/nourriture (modèle local fiable à trouver), diaporama.

## Licence

MIT — voir [LICENSE](LICENSE).
