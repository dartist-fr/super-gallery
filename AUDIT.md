# Audit complet Pixelle (anciennement Super Gallery) — 0.4.0, pager 0.4.1, anti-crash 0.4.2, sélection 0.4.3, test complet 0.4.4, position conservée 0.4.5, glisser pour fermer 0.4.6, cinq vagues 0.5.0, correction visuelle 0.5.1, vidéos swipe & clean 0.5.2, nouveau nom et logo 0.5.3, sticker appui long 0.6.0, correction crash détourage/journal 0.6.1, sticker réparé 0.6.2

Audit réalisé le 30 décembre 2026 sur la version 0.3.2, à partir des
captures et des deux vidéos de l'application de référence, puis
corrections appliquées en 0.4.0, puis balayage animé de la visionneuse
en 0.4.1 (retour utilisateur : aucune animation de droite à gauche sur
une photo), puis durcissement anti-crash en 0.4.2 (retour appareil :
crashs encore à l'ouverture de photos et de vidéos), puis sélection
multiple refaite en 0.4.3 d'après une capture de la référence
(cercle de jour, voile + coche, panneau bas flottant), puis test
complet en 0.4.4 après le bug du favori retiré restant affiché
(cause : cache favoris par écran ; rapport dans TESTS.md). Code et assets
originaux, interface en
français, tout débloqué sans publicité ni écran « Pro ».

**Ce n'est pas « 100 % pareil », et ce document dit exactement où.**
Aucun test sur l'appareil de l'utilisateur n'a été fait côté
développement : la conformité ci-dessous est une comparaison
code ↔ captures/vidéos, plus compilation et tests JVM.

## Conformité écran par écran

Légende : **conforme** = disposition, libellés et comportement au plus
près de la référence ; **écart** = différence assumée ou restante.

| Écran | État 0.4.0 | Écarts restants |
|---|---|---|
| Ouverture / chargement | Conforme : fleur violette qui tourne + « Chargement… », photos dès la première page | Pas de flash blanc ni de logo plein écran prolongé (volontaire, non bloquant) |
| Barre du bas | Conforme : groupe pilule + corbeille **centré comme un ensemble**, halo violet, salutation selon l'heure qui se morphose en navigation, pastille active qui glisse, transitions d'écran douces, corbeille violette pleine sur Super Delete | Salutation en français, aucun « Unlock Gallery Pro » (volontaire) ; pilule opaque, pas de flou d'arrière-plan temps réel |
| Photos | Conforme : titre + ⋮, jours avec compteur, languette grille bord droit, pincement 2–6 | Pas de bouton « Go Pro » (volontaire) ; police système au lieu de la police arrondie de la référence |
| Albums | Conforme : cartes portrait 3 colonnes, nom + compteur en bas, recherche + boutons ronds, tri par nombre par défaut | Carte « Récents » = photo plein cadre (référence : pile de miniatures) ; pas de pastille « nouveau » ni d'icône caméra sur Camera ; album vide impossible (MediaStore) |
| Recherche / IA désactivée | Conforme : 6 boutons 2 colonnes sans compteurs, carte « L'IA est désactivée » + bouton violet, chips dynamiques (mois/année courants) | — |
| Recherche / IA activée | Conforme : anneau de progression autour d'une photo ronde, « N sur M », %, catégories à miniatures rondes chevauchées | Catégories nature/animaux/nourriture **absentes** (aucun modèle local fiable, dit dans l'écran) ; pas d'étiquettes type ciel/bâtiment/nourriture |
| Réglages | Conforme : grandes cartes arrondies, titres de section dans la carte, pastilles couleur carrées arrondies 2×6, interrupteurs violets, son de suppression, ajout d'empreinte | Pas de bandeau Pro, badges Pro, « Noter », contact ni « Plus d'applications » (volontaire) ; lignes utiles en plus (mise à jour, journal de crash, cache) |
| Super Delete | Conforme : navigation visible, badge % festonné violet, « N restant à trier / taille », bouton violet plein, 3 cartes, sélections rapides et mois à miniatures rondes chevauchées | Compteurs des sélections rapides approximatifs (seuils devinés : grosses vidéos ≥ 25 Mo ; définitions captures/WhatsApp inconnues) ; bouton « Réinitialiser la progression » en plus (utile) |
| Session de tri | Conforme : ✕/titre/annuler, barre de progression, carte fond flouté + photo nette, voiles rouge/vert/rose, rond central, pastille date/taille, boutons Supprimer/Garder/cœur, flick rapide reconnu, son de suppression réglable | Carte en « fit » net sur fond flouté plutôt que plein cadre recadré (choix anti-flou assumé) |
| Vérification suppression | Conforme : « Supprimer ces N ? », toucher pour garder, ✕ discret, « Tout garder » / « Supprimer · taille » | Résumé de session en plus |
| Scans doublons/similaires | Conforme : plein écran, photo ronde, anneau épais violet avec point lumineux, %, titre, Annuler | Doublons = empreinte SHA-256 **complète** (plus lent que l'échantillon, mais exact) ; similaires = rafales métadonnées, pas de similarité visuelle |
| Visionneuse | Conforme : date + jour/heure, infos, plein écran, ⋮, miniatures fenêtrées, pilule cœur/crayon/œil/partage/corbeille, tap masque l'interface, icône pause vidéo, Retour ferme d'abord les surcouches ; **pager suivi au doigt depuis 0.4.1** (voisine qui glisse, accrochage/retour élastique, vidéos comprises) | Menu ⋮ plus long (copier/déplacer/luminosité en plus) ; chrome visible à l'ouverture |
| Menu ⋮ / infos EXIF | Conforme : carte sombre, icônes violettes en carrés teintés, feuille infos nom/dossier/taille/pixels/MP/appareil/pastilles EXIF | Taille « 2,8 Mo » plutôt que « 2.76 MB » ; pas de localisation GPS affichée |
| Éditeur | Conforme : ✕, annuler/refaire grisés quand indisponibles, comparer, Enregistrer pilule sombre, dimensions, cadre tiers, ratios, règle d'angle, 4 onglets (icônes inactives grisées), curseurs teintés accent | Panneaux Ajuster/Filtres/Annoter sans référence visuelle (jamais ouverts dans les vidéos) ; pas de zoom pincement sur le canvas ; enregistrement demande copie/remplacer |
| Coffre | Fonctionnel : empreinte/PIN, copie vérifiée, restauration vérifiée, bouton masquable, verrouillage auto et de l'application | Intérieur jamais montré par la référence (paywall) : fidélité invérifiable ; **pas de schéma** de déverrouillage ; fichiers en espace privé non chiffrés AES (miniatures mémoire seule depuis 0.4.0) |
| Encadrés | Conforme à la demande : encadrés arrondis partout, aucun encart flottant après une action | Dialogues Android incompressibles : corbeille système, empreinte, partage, permissions, installation |

Écrans sans référence visuelle (non auditables en fidélité) : intérieur
du coffre, résultats doublons/similaires, panneaux Ajuster/Filtres/
Annoter, sélection multiple, détail d'album, listes Favoris/Vidéos/
Corbeille, lecteur vidéo, thème clair.

## Bugs et risques corrigés en 0.4.0

### Perte de données (critique)

- **Remplacer l'original** ne tronque plus le fichier directement :
  JPEG écrit et vérifié dans un temporaire privé, relu et décodé, puis
  copié, puis relu avec empreinte SHA-256 comparée. Refusé pour les
  formats non-JPEG (PNG/HEIC/GIF ne sont plus convertis en silence).
  Orientation EXIF normalisée. GPS retiré des EXIF recopiés.
- **Copie/déplacement** : chaque copie est relue (taille + SHA-256)
  avant publication ; le déplacement ne met à la corbeille que les
  originaux à copie vérifiée. Un échec de corbeille système ne devient
  plus jamais une suppression définitive silencieuse.
- **Coffre** : échec d'écriture de l'index = copie annulée, original
  intact ; index réécrit atomiquement (temporaire + renommage) ;
  restauration vérifiée par empreinte avant retrait du coffre ;
  anti-traversée de chemin ; miniatures du coffre en mémoire seule
  (plus de JPEG en clair dans le cache disque) ; partage/Lens/fond
  d'écran/ouverture/rotation/édition bloqués dans le coffre avec
  explication (pas de sortie silencieuse vers la galerie) ; édition
  d'un média à la corbeille bloquée.
- **Doublons exacts** : empreinte SHA-256 complète du fichier (avant :
  3 blocs échantillonnés), cache d'empreintes atomique.

### Sécurité

- PIN en **PBKDF2-HMAC-SHA256** (60 000 itérations, sel SecureRandom,
  comparaison à temps constant, migration de l'ancien format) avec
  **limite d'essais** persistante (délais progressifs).
- Reverrouillage de l'application après 30 s en arrière-plan, y
  compris visionneuse et éditeur.
- Mise à jour : URL restreinte au dépôt GitHub attendu, version
  validée par regex, téléchargement borné à 100 Mo, SHA-256 toujours
  vérifié avant installation.
- Permissions inchangées et minimales ; aucun réseau hors mise à jour
  GitHub ; `allowBackup=false` ; aucun prénom dans le dépôt.

### Robustesse

- Chargement : demande de bibliothèque complète mémorisée pendant la
  première page (plus de compteurs partiels figés) ; permission
  partielle/asymétrique mieux représentée.
- IA : reprise automatique quand la bibliothèque complète arrive,
  index purgé des médias disparus, sauvegarde atomique moins
  fréquente, bitmaps intermédiaires libérés.
- Retours d'action : erreurs PIN, « déjà dans l'album », éditeur sur
  vidéo, annulations, etc. ouvrent un encadré au lieu d'être avalés ;
  version et journal copié répondent visiblement.
- Format de date enfin appliqué (visionneuse, infos, carte de tri) ;
  tailles « 90 Go / 209 ko » comme la référence.
- Visionneuse : icône pause, Retour par couches, renommage validé et
  reflété, invalidation du cache après édition/rotation.
- Modes transitoires (nouvel album, couverture) annulés à la
  navigation par la barre du bas ; nom d'album assaini.
- Session de tri : garde anti-double-décision, flick à la vélocité.

### Performance et mémoire (acquis 0.3.1 préservés)

Pagination 240, caches mémoire/disque, décodages échantillonnés et
bande de miniatures fenêtrée sont inchangés. En plus :

- Plafond plein écran en **octets** (≤ 16 Mo) : panoramas et captures
  longues bornés.
- Éditeur : anciens aperçus libérés, transformations identité sans
  copie plein cadre, convolution sans allocation par pixel, grain
  borné, enregistrement avec repli mémoire au lieu d'un crash,
  vignettes de filtres bornées dans les deux dimensions.
- Miniatures : déduplication des décodages en cours, file prioritaire
  pour l'image nette, cache disque borné (~150 Mo, purge des plus
  anciennes), écriture atomique, invalidation après édition,
  `onTrimMemory`.
- Recherche sans recherche quadratique, mois du Super Delete en un
  seul passage, jours fusionnés même si la liste est imparfaitement
  triée, feedback de swipe sans recréation de vue par événement.
- Tests JVM exécutés en CI ; commande de test corrigée
  (`-encoding UTF-8`).

## Animations reproduites (2e vidéo)

1. Chargement : fleur violette qui tourne + « Chargement… », titre et
   grille déjà là, non bloquant.
2. Salutation : grande pilule violette « Bonjour / Bonsoir… » avec
   halo, puis morphose/rétraction révélant les 4 icônes + corbeille.
   Aucun texte « Pro ».
3. Pastille active violette qui glisse d'une icône à l'autre.
4. Transitions d'écran douces (fondu + glissement) entre Photos,
   Albums, Recherche, Réglages et Super Delete.
5. Bouton corbeille violet plein quand Super Delete est actif, barre
   visible sur cet écran.
6. Respect du réglage Android « animations désactivées ».

## Fermé en 0.4.1 : balayage animé de la visionneuse

Retour sur l'appareil après la 0.4.0 : « il n'y a pas d'animations
quand je passe de droite à gauche sur une photo » — c'était l'écart
« pas de pager suivi au doigt » ci-dessus. Corrigé : la photo suit le
doigt, la voisine entre en glissant avec un espace noir, accrochage
doux au quart d'écran ou au lancer rapide, retour élastique sinon,
rejet au lancer inverse, résistance aux extrémités. Zoomée, le
panoramique passe d'abord et le balayage prend le relais au bord.
Vidéos balayables avec pause/reprise propres et poster de la voisine.
Transitions d'ouverture/retour, éditeur, menu, infos et interface
adoucies au passage. Règles testées sur JVM (PagerLogic) ; geste réel,
zoom + balayage et vidéo restent à confirmer sur l'appareil.

## Ajouté en 0.4.2 : éditeur vidéo et retouche type LightCraft

Le crayon sur une vidéo ouvre un éditeur vidéo réel (coupe sur
timeline, pivoter, son, vitesse, extraction d'image, copie même
album sans réencodage ; limites image-clé/son/recadrage dites dans
l'écran). L'onglet Ajuster devient une retouche en panneaux inspirée
des concepts LightCraft — réimplémentation originale, aucun code ni
asset repris, accueil/bibliothèque inchangés : Lumière, Couleur,
courbe des tons, mixeur 8 couleurs, étalonnage 3 zones, Effets,
Détail, masque radial/linéaire, préréglages à intensité. Masque
pinceau, effacer/corriger et réduction de bruit restent à faire.

## Durci en 0.4.2 : crashs à l'ouverture photo/vidéo

Sans journal récupéré, audit du chemin d'ouverture et correction des
causes prouvables par le code : décodages plein écran parallèles avec
copies de rotation EXIF (pic mémoire), voisine de pager en pleine
netteté cumulée à la courante et au poster, tâche de décodage jetée
laissant sa clé bloquée, pivoter 12 MP + copie ≈ 96 Mo sans repli,
écouteurs vidéo installés après l'ouverture du fichier, rappels
vidéo périmés, animation de pager terminée de force en pause
(reconstruction d'écran + redémarrage vidéo). Correctifs : plafonds
12 Mo courante / 4 Mo voisine-posters, dimension ≤ 4096, un seul fil
de décodage net priorisé, replis résolution inférieure partout,
miniature plateforme pour formats non décodables, vidéo erreur =
poster + encadré, libération systématique, gardes index/URI,
journal des 3 derniers crashs avec contexte (sans nom de fichier)
copiable et partageable. Reste à confirmer sur l'appareil ; si un
crash subsiste, le journal dira l'écran, le média et la pile.

## Ajouté en 0.4.3 : sélection multiple comme la capture

Capture de référence envoyée par l'utilisateur : grille Photos par
jour en sélection, cercle de jour gris vide ou violet plein à coche
blanche à droite de l'en-tête, voile violet + rond blanc à coche sur
les cellules, panneau bas flottant « Selected 3 » avec six actions.
Reproduit en français (« Sélectionnés N », Partager, Masquer,
Favori, Copier, Déplacer, Supprimer), réimplémentation originale :
cercle de jour sur les médias chargés/affichés uniquement (en
pagination partielle, les pages non chargées ne sont pas
sélectionnées en secret ; un jour qui continue sur la page suivante
redevient partiel, donc cercle vide, après chargement), partiel =
cercle vide comme la capture, panneau remplaçant la navigation,
même panneau dans albums ouverts/favoris/vidéos/recherche, actions
adaptées corbeille (Restaurer + suppression définitive) et coffre
(Restaurer/Supprimer), appui long + glisser en plage, retour arrière
et ✕, animations douces respectant le réglage Android. Logique
SelectionLogic testée sur JVM. Reste à confirmer sur l'appareil :
rendu exact du panneau, geste de glisser en plage au doigt, cercle
de jour sur un jour à cheval sur deux pages.

## Limites restantes assumées

- Catégories IA nature/animaux/nourriture et étiquettes d'objets :
  absentes sans modèle local fiable et léger.
- Schéma de déverrouillage du coffre : absent (PIN + empreinte).
- Coffre non chiffré AES : espace privé Android + PIN/empreinte ;
  un accès root ou une extraction complète de l'appareil le lirait.
- Similaires = rafales par métadonnées ; seuils des sélections
  rapides approximatifs ; compteurs captures/WhatsApp possiblement
  différents de la référence.
- Police système au lieu de la police arrondie de la référence ;
  pilule de navigation opaque sans flou temps réel.
- Pas de zoom pincement dans l'éditeur, album vide impossible (MediaStore),
  création d'album par copie (doublons de stockage).
- PIN oublié : pas de récupération (le dire avant de l'activer).
- Aucun test sur l'appareil de l'utilisateur côté développement :
  fluidité réelle, animations et centrage restent à confirmer sur
  l'appareil.


## 0.4.5 — position conservée après chaque action

Retour appareil : « certaines pages me revoie directement en haut
de celle ci après une action ». Cause prouvée par le code : les
écrans dynamiques (Recherche, Réglages, Super Delete, vérification,
groupes, coffre) étaient reconstruits à chaque affichage avec des
vues défilantes neuves à 0 ; les grilles persistantes
(Photos/Albums/Liste) recevaient un adaptateur recalculé sans
ré-ancrage par identité ; l'éditeur reconstruisait son panneau à
chaque action ; la visionneuse recentrait sa bande de miniatures à
chaque rafraîchissement et reconstruisait la photo à chaque reprise.

Correction : ScrollKeeper (capture continue par clé d'écran,
restauration après layout, sauvegarde dans l'état d'instance) +
ScrollLogic (ancrage sur le premier élément visible, voisin à la
même place si l'élément disparaît, décalage borné). Écrans couverts :
Photos, Albums, album ouvert, Favoris, Vidéos, Corbeille, Recherche
(corps, résultats, chips), Réglages, Super Delete, vérification,
groupes et leurs miniatures, Coffre, visionneuse (zoom + bande),
éditeur photo (ratios, retouche, chips, filtres, outils), éditeur
vidéo, longues listes des encadrés. Retour en haut uniquement si la
liste devient vide ou si le changement est volontaire (tri, filtre,
nouvelle recherche, nouvel album/liste, nouvelle vérification).

Limites honnêtes : section de retouche repliée/dépliée = position Y
conservée et bornée, pas d'ancrage par titre de section ; menu ⋮ et
feuille d'infos de la visionneuse ne défilent toujours pas (paysage
à vérifier sur l'appareil) ; mort du processus = positions des
écrans principaux et des éditeurs sauvegardées, état d'édition
complet non restauré. Aucun test sur l'appareil côté développement.

## 0.4.6 — glisser vers le bas pour retourner à la galerie

Ajout demandé sur l'appareil, photo et vidéo : descente suivie au
doigt, fond noir éclairci révélant la galerie à sa position
conservée (fenêtre visionneuse translucide, contenu plein écran au
repos), léger rétrécissement, seuil ~120 dp (quart de hauteur max)
ou lancer rapide, retour élastique sinon, rejet au lancer vers le
haut. Axe dominant verrouillé contre le pager, zoomée =
panoramique d'abord puis dépassement au haut de l'image,
pincement annulant, contrôles et chrome hors geste, vidéo pausée
position sauvée comme Retour. DismissLogic pure testée (305
vérifications JVM au total).

Limites honnêtes : aucun test sur l'appareil côté développement
(sensation, seuil, translucidité réelle, vidéo glissée, paysage) ;
la galerie derrière n'est révélée que pendant le geste, pas de
miniature cible animée vers la cellule d'origine.

## 0.5.0 — les cinq vagues (audit des limites)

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

## 0.6.6 — swipe & clean : périmètre par type de média

Sticker enchaînable : écouteur appui long sur toutes les
pages photo + StickerLogic.canOpenSticker (page courante,
hors vidéo/coffre/corbeille) ; demande pendant un détourage
= erreur journalisée au lieu d'un abandon muet.

Choix Photos / Captures d'écran / Vidéos / Tout confondu
(défaut historique), mémorisé (`clean_scope`). Filtre pur testé
dans `CleanLogic` appliqué aux sessions (commencer, aléatoire,
mois, sélection rapide, doublons, similaires, rafales), aux
compteurs/pourcentage/taille et aux scans. Détection captures :
dossier Screenshots, nom Screenshot_*, dimensions écran exactes
seulement hors dossier/nom d'appareil (une photo d'appareil aux
dimensions de l'écran reste une photo). Limite honnête : pas
d'EXIF lu dans la liste, une capture renommée et déplacée hors
dossier Screenshots aux dimensions différentes de l'écran peut
rester classée photo. Photos floues refusé hors Photos/Tout,
similaires/rafales refusés en Vidéos, encadré explicatif.
Session vide : encadré honnête, jamais d'écran blanc.

## 0.6.5 — sticker : crash natif ML Kit, échelle de moteurs

Retour terrain 0.6.4 (journal partagé, 18:19:05 et 18:19:15) :
« processus de détourage interrompu — crash natif du modèle
ML Kit probable, l'application n'a pas crashé », sur une photo
d'objet. Init et disponibilité du modèle étaient donc OK ; la
mort survient pendant `process()` dans `:sticker`. Même crash
probable en 0.6.0 en processus principal (journal vide alors).

Diagnostic par comparaison (lecture seule, aucun code copié) :
`android/androidify` n'active que `enableForegroundBitmap()` ;
`googlesamples/mlkit` n'active que les masques multi-sujets.
Notre 0.6.4 combinait masque premier plan + masques
multi-sujets, image 1600 px au format d'origine — combinaison
non couverte par les exemples, sur une API beta1. Impossible
de prouver hors appareil que la combinaison seule tue le
natif ; la réponse n'est donc pas un correctif unique mais une
échelle : ML Kit simplifié façon Androidify (bitmap premier
plan seul, 1024 px, copie ARGB_8888 logicielle), puis secours
automatique U²-Netp embarqué (généraliste
personnes/animaux/objets, Apache 2.0, ONNX Runtime mobile
MIT, télémétrie désactivée, hors ligne) sur échec, aucun
sujet, timeout ou mort du processus. Le sélecteur
multi-sujets est abandonné (un sujet combiné) : perte
assumée contre la fiabilité.

Voies écartées : ML Kit en processus principal (crash 0.6.0) ;
ML Kit Selfie bundled (~4,5 Mo) et MediaPipe selfie_segmenter
(~0,25 Mo + runtime ~5,8 Mo) — personnes uniquement, la photo
de test est un objet ; ISNet/BiRefNet lite (90–200 Mo) ;
U²-Net complet (176 Mo) ; ONNX Runtime complet (AAR 28 Mo
contre 7,2 Mo mobile). U²-Netp : entrée 320, bords plus doux
que ML Kit, un seul sujet saillant, groupes fusionnés.
Conversion ONNX officiel rembg → ORT vérifiée à sortie
identique sur image test ; provenance et SHA-256 dans
`libs/README.md`. APK 1,73 → ~11,2 Mo, aucune permission
nouvelle, tests JVM 443, build propre prouvé. Reste à
confirmer sur l'appareil : même photo d'objet (sticker par
l'un ou l'autre moteur), personne, animal, durée du secours.

## 0.7.0 — Captures éphémères (intégration Mark)

Réimplémentation originale en boîte noire d'après la capture et la
vidéo fournies et la fiche publique de « Mark - Auto Screenshot
deleter » : aucun code, asset ni texte repris, aucun contournement
de leur Premium, tout débloqué sans abonnement ni publicité.

Couvert : fenêtre après capture (aperçu, 3 délais personnalisables
tous débloqués, Conserver, Partager et supprimer délai réglable,
modifier via l'éditeur Pixelle, rappel au délai par défaut,
Capturer plus, fermeture sans choix réglable), accueil (durées
modifiables, N en attente, statistiques supprimées/Mo libérés/Mo en
corbeille, accès Programmées/Collections/Plus de fonctionnalités),
Programmées (miniature, compte à rebours, annuler/conserver,
supprimer maintenant, états déjà supprimée / dossier à choisir /
accord requis), grille captures par jour (compteur, filtres
toutes/programmées/conservées, sélection appui long avec programmer/
collection/supprimer, tri en glissant supprimer/programmer/
conserver avec progression et annulation), collections illimitées,
recherche nom/date/collection + texte OCR, réglages (service,
fenêtre retardée 4 s, corbeille, rappel mensuel, silencieux, délai
partage).

OCR : ML Kit Text Recognition Latin **non embarqué**
(`play-services-mlkit-text-recognition` 18.0.2 +
`-common` 18.0.0, épinglés SHA-256, conditions ML Kit) : modèle
téléchargé une fois par Google Play services (~260 Ko d'APK par
architecture contre ~4 Mo embarqué), reconnaissance sur l'appareil,
index local borné effaçable, rien n'est envoyé. Étiquettes auto
(Vehicle/Sport/Chats de la référence) : absentes, aucun modèle
local fiable sans bibliothèque d'étiquetage supplémentaire.
Widgets d'écran d'accueil : absents.

Mécanique : service de premier plan opt-in (notification
permanente, type specialUse) + ContentObserver MediaStore +
détection CleanLogic, repère persistant anti-anciennes captures.
Fenêtre flottante si SYSTEM_ALERT_WINDOW accordée, sinon
notification avec délais. Programmations persistantes (encodage
testé, lignes corrompues ignorées), AlarmManager exact si autorisé
sinon approché, reprise BOOT_COMPLETED/MY_PACKAGE_REPLACED.
Suppression : dossier Screenshots accordé une fois (SAF, arbre
persisté, document retrouvé par nom) = définitive sans dialogue ;
sinon corbeille MediaStore avec accord utilisateur groupé, état
« action requise » + notification. Android interdit la suppression
silencieuse d'un média d'une autre application : limite dite dans
l'interface. Jamais de suppression sans délai choisi ou silencieux
explicite ; annulation jusqu'à l'échéance ; corbeille récupérable
30 jours ; statistiques cohérentes (définitif = libéré, corbeille =
en corbeille).

Permissions nouvelles (demandées à l'activation, refus = dégradé
honnête) : SYSTEM_ALERT_WINDOW, POST_NOTIFICATIONS,
FOREGROUND_SERVICE, FOREGROUND_SERVICE_SPECIAL_USE,
RECEIVE_BOOT_COMPLETED, SCHEDULE_EXACT_ALARM. Non prouvable hors
appareil : fenêtre flottante sur le Pixel, détection en arrière-plan
prolongé (batterie), suppression SAF sur le vrai dossier, qualité
OCR et téléchargement du modèle.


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
puis passées en verre dépoli à la demande de l'utilisateur
(tuile translucide dégradée, bordure claire, reflet haut,
ombre douce, teintes pastel par famille, violet dominant,
actif plus lumineux), dessinées dans IconView sans
RenderEffect ni redraw du contenu — performance inchangée,
piège 0.5.0 évité. 7 nouvelles, glyphes emoji remplacés,
planche verre sombre/clair + situations. Tests 474.


## 0.7.1 lots 1 et 2 (2027-01-01)

Vérifiés vrais : verrou armé à chaque onPause (édition > 30 s =
PIN + visionneuse fermée), éditeurs sans contrôle, timeline
pagination DATE_MODIFIED vs affichage datetaken, nav translucide +
halo rectangulaire, bouton jour vide, pilule flèches permanente sans
bulle, noms d'albums rognés/sans repli, texte albums sur clair,
tuiles Recherche collées en haut, thème 2 contrôles, switchs
violets éteints, vidéo dans Apparence, filtres Super Delete noirs,
« restant », contraste Orange/Ambre/Vert.
Faux/absents dans le code : couvertures albums coins carrés (clip
arrondi présent, invalidateOutline ajouté par défense), emoji loupe
(aucun, loupe vectorielle ajoutée aux champs).
Lieux : coordonnées renommables assumées ; ville hors ligne
faisable via asset GeoNames CC-BY + plus proche voisin, proposé
avant codage, non codé.
Icônes : jeu verre complet rejeté, glyphes 0.7.0 restaurés + 12
icônes verre fournies par l'utilisateur (sombre/clair).
Non testé sur appareil : tout ce lot (voir rapport de livraison).


## 0.7.2 — Poignée glissable et icônes verre complètes

Défilement rapide : réimplémentation originale du comportement
montré en vidéo (poignée glissée proportionnellement, rail avec
années, bulle mois/articles/lieu + miniature), aucun code ni asset
repris. Écarts assumés : le lieu de la bulle n'apparaît que si
l'utilisateur a nommé le lieu (pas de noms de ville hors ligne
pour l'instant, les coordonnées brutes ne sont pas affichées) ;
l'en-tête de période reste l'en-tête de jour existant de la liste,
la bulle donne le mois pendant le geste ; pendant un glissement
lointain avant l'arrivée des métadonnées complètes, le compteur
d'articles est suffixé « (chargement…) ».

Icônes : 72 icônes générées dans le style des 12 fournies,
découpées et déclinées en clair par dérivation (glyphe violet
foncé, tuile éclaircie en gardant la teinte). Ce n'est pas un
jeu dessiné à la main : quelques glyphes sont approximatifs
(floutage en gouttes, retournement avec micro-taches de
génération), lisibles en miniature.

## 0.7.3 — Collage compact et zoom par case

Capture utilisateur : aperçu énorme, en-tête sous la barre de statut. Causes : aperçu en poids 1 écrasant les contrôles (300 dp fixes), aucun inset sur CollageActivity (éditeurs photo/vidéo et sticker les avaient déjà, vérifié). Corrections : hauteur d'aperçu bornée par logique pure testée, contrôles en poids 1, insets racine + decorFitsSystemWindows(false) Android 11+. Zoom par case : état {zoom, centre normalisé} par photo, rectangle source cover/zoom borné dans la photo (aucun vide), pincement centré sur le focal, pan au doigt, double tap 2,5x/retour, tap simple différé 280 ms pour l'échange. Aperçu et export partagent transformedSourceRect : fidélité prouvée par test normalisé. Non testé sur appareil.

## 0.7.4 — Vidéos sur le côté dans le swipe & clean

Retour appareil : vidéos lancées sur le côté dans la session de tri. Cause prouvée par le code et le comportement plateforme : MediaPlayer applique la rotation métadonnée au rendu Surface (depuis Android 6, minSdk 26) et rapporte les dimensions d'affichage ; fitSwipeTexture re-pivotait la TextureView de la rotation métadonnée avec une empreinte échangée, donc double rotation. Le poster, lui, était droit (miniature plateforme / getFrameAtTime pivotent déjà). Correction : SwipeVideoLogic.textureFit (pure, testée) compare dimensions lecteur vs codées vs affichage, aucune rotation si le lecteur a pivoté, rotation manuelle seulement s'il rapporte les dimensions codées, cadrage fit sans déformation. Même cause cherchée ailleurs : visionneuse/éditeur/coffre en VideoView (plateforme), posters/miniatures/extraction déjà droits, Glisser et trier passe par la même carte corrigée. Non testé sur appareil.

Visuel session (captures + vidéo de référence) : voile noir en bas = navVeil, dégradé 132 dp ajouté à la racine par-dessus les écrans en 0.7.1, toujours visible alors que la barre de navigation est masquée en session ; il suit maintenant la visibilité de la barre (corrige aussi le panneau de sélection, même cause). « Supprimer » coupé : padding horizontal 18 dp x2 + poids égaux trop étroits ; une ligne forcée, padding 6 dp, poids 1,3 contre 1, hauteur 60 dp commune. Voiles : opacité plafonnée à 0,55 et force sur 150 dp, peu visibles ; force pleine au seuil de décision (100 dp horizontal, 105 dp haut), opacité 0,88 proportionnelle (logique pure testée), rond blanc avec glyphe coloré forcé (IconView.setGlyphOnly, pas la tuile verre), corbeille rouge / coche verte / cœur rose ou horloge en Glisser et trier, fondu 260 ms au retour élastique au lieu d'une disparition nette. Non testé sur appareil.

## 0.7.5 — « Il n'y a pas le rouge et le vert »

Vidéo d'écran 0.7.4 : boutons corrigés, mais aucun voile au glissement. Cause prouvée par le code : setCardFeedback écrivait la clé d'icône dans badge.setTag(...), écrasant « swipeBadge » ; findViewWithTag rendait ensuite null et la fonction abandonnait avant de mettre à jour voile et rond, figés à l'opacité du premier ACTION_MOVE (quasi nulle). L'ordre des vues et la taille du voile étaient corrects (plein carte, au-dessus de la photo et de la TextureView). Correction : clé sur l'icône enfant (SwipeVideoLogic.badgeKey, testée), étiquette du rond immuable, bringToFront voile puis rond à chaque mise à jour, animations annulées au repos. Session normale et Glisser et trier partagent la même carte. Non testé sur appareil.

## 0.7.6 — « Il n'y a pas de truc qui dit que j'ai déjà sélectionné un doublon »

Captures 0.7.5 : groupes Doublons sans aucun état sur la copie déjà ajoutée à la vérification ni sur le bouton du groupe ; retoucher affichait l'encadré « Déjà dans la vérification ». Cause : buildGroupsScreen ne lisait jamais reviewItems pour le rendu, et le bouton ne faisait qu'ajouter. Correction : état lu depuis reviewItems à chaque construction (voile rouge, bordure, badge « À supprimer », croix sur la copie ; bouton rouge plein si tout le groupe est sélectionné, teinté chiffré si partiel), bascule copie et bouton via CleanLogic.toggleOne/toggleGroup (pures, testées), aucun encadré, compteur bas inchangé et cohérent, reconstruction même écran donc position ScrollKeeper conservée. Même écran pour Similaires et Rafales ; Photos floues passe par la session swipe (décision par carte, pas de groupe). Copies favorites : jamais sélectionnées, badge « Favori gardé » désormais. Non testé sur appareil.

## 0.7.6 — « Il ne dit pas quels lieux mais leur position »

Capture Recherche : lieux en coordonnées brutes (« Lieu 43,33° N,
5,13° E »). Correction : base GeoNames cities5000 embarquée en
asset compact gzip (70 272 villes, ~1,0 Mo, nom/lat/lon/pays triés
par latitude, licence CC BY 4.0, attribution Réglages > À propos
et libs/README.md, génération reproductible par
tools/build-cities-asset.py), chargement paresseux unique,
préchargement en arrière-plan si les lieux sont activés, plus
proche voisin haversine par expansion en latitude (logique pure
MemoriesLogic.nearestCity testée), cache par coordonnée arrondie.
Libellé : nom personnalisé prioritaire, sinon ville si < 5 km,
« Près de/d'Ville » au-delà, coordonnées en secondaire. Appliqué :
carte Souvenirs et lieux, titre de l'album par lieu, renommage,
bulle de défilement rapide Photos, recherche par nom de ville
(résultats), infos photo si lieux activés. Exemples d'après la
capture : 43,33/5,13 = Près de Carry-le-Rouet (1,8 km, pas
Marseille), 43,55/7,02 = Cannes, 44,66/6,65 = Près d'Embrun,
38,11/13,37 = Palermo (nom local GeoNames). Aucun réseau, aucune
permission nouvelle, aucun Geocoder. Non testé sur appareil.

## 0.7.7 — Son et lecteur vidéo du swipe & clean

Demande utilisateur : écouter le son des vidéos du swipe & clean et
pouvoir avancer la vidéo. Avant : lecture muette forcée
(`setVolume(0,0)`), badge « sans son », aucun seek. Correction :
état son mémorisé coupé par défaut, bouton haut-parleur verre
sombre/clair, `AudioAttributes` média/film, focus audio transitoire
demandé seulement son actif + lecture et abandonné coupure/
décision/sortie/arrière-plan (perte de focus = volume 0, gain =
réapplication), barre de progression enfant cliquable de la carte
(touches consommées, aucun conflit swipe/tap), seek borné par
logique pure SwipeVideoLogic testée, pause pendant scrub puis
reprise si lecture avant, tick 250 ms arrêté à la libération.
Carte suivante : poster seul, aucun lecteur. Glisser et trier :
même carte. Visionneuse déjà complète, vérifiée, inchangée.
Non testé sur appareil.

## 0.7.8 — Fluidité des transitions miniature

Vidéo d'écran de l'utilisateur : ouverture/retour saccadés, miniature incrustée, déformations, double image, flashs, en-tête superposé, bande et pilule brutales. Causes prouvées dans le code : `animateTransition` modifiait `LayoutParams.width/height` à chaque image (relayout racine complet à chaque frame), overlay ajouté via `root.post` après le premier dessin par-dessus contenu et chrome visibles, `buildFilmstrip` (81 vues + chargements) et `preloadNeighbors` dans `onCreate` pendant la transition, `loadMedia` immédiat au `onResume` reconstruisant la grille pendant le retour. Correction : état de transition décidé avant le premier dessin, overlay plein écran taille fixe redessiné seul (source recadrée au ratio du rectangle interpolé, `TransitionLogic.cropRect` testée), miniature synchrone du cache (`ThumbLoader.cachedPlaceholder`), fond noir en fondu, contenu/chrome alpha 0 pendant l'animation puis révélation en fondu, filmstrip/voisins différés, relecture différée 700 ms. Éditeurs vérifiés : fond de fenêtre sombre `#101418` déjà, aucun flash blanc. Non testé sur appareil : fluidité réelle à valider sur le Pixel.

## 0.7.9 — Salutation alternée, auto-défilement de sélection

Pilule : rotation persistée (`greeting_last_variant`) sur 5
variantes, indisponibles sautées, jamais de répétition si au moins
deux disponibles, repli salut simple, aucun chiffre inventé.
Souvenirs et total viennent d'un cache daté rempli uniquement
quand la bibliothèque complète est déjà chargée (arrière-plan des
chargements, captures exclues comme la carte Souvenirs, fenêtre
±3 jours dite dans le message) ; lieu majoritaire des 60 médias
récents déjà en mémoire, seulement lieux activés et base GeoNames
déjà chargée (`CityNames.isReady`, sinon sauté plutôt qu'attendre),
coordonnées brutes rejetées, regroupement non relancé sur
bibliothèque complète sans cache. Animation et durée inchangées,
texte réduit si long, rotation avancée seulement si la pilule est
réellement montrée (animations désactivées = pas d'avance).
Sélection : `SelectionLogic.autoScrollVelocity` pure testée
(centre 0, proportionnelle, bornée, dimensions invalides 0),
tick 16 ms `scrollListBy`, sélection réappliquée sous le doigt à
chaque tick (cellule extrême visible si doigt au-delà du bord),
arrêt centre/relâcher/pincement/changement d'écran/pause,
pagination Photos anticipée et contexte rattaché après
reconstruction, position capturée en fin de geste. Surfaces au
même mécanisme : Photos, liste (album/Favoris/Vidéos/Corbeille),
Recherche, Coffre. Captures éphémères exclues : grille manuelle en
ScrollView reconstruite à chaque bascule, pas de glisser de
sélection existant. Non testé sur appareil.

## 0.7.10 — Sélection en glissant cassée, sticker sans bandes blanches

Retour 0.7.9 « ça ne marche quasiment pas ». Relecture intégrale du
chemin : appui long cellule, interception AbsListView (verticale
seulement, donc glisser horizontal perdu), listener de grille,
panneau flottant couvrant la zone de bord basse mesurée au bas de la
grille, reconstruction du panneau + balayage bibliothèque complet
par élément à chaque cellule (collageSelection O(sélection x
bibliothèque)), notification de trois adaptateurs + rechargement
miniatures à chaque index, identité de liste cassée par la
pagination (cellules rejetées en silence), ré-ancrage ScrollKeeper
pendant le geste, en-têtes de jour sans cellule, pincement jamais
nourri du DOWN. Signe scrollListBy vérifié dans le code source
Android (positif = éléments suivants) : il était correct, pas
touché. Correction par construction sur chaque cause (voir README
0.7.10), logique pure SelectionLogic étendue et testée
(effectiveViewportHeight, edgeDirection, tagMatchesContext,
canAdoptContext, isCloserCell).

Sticker : contour blanc = dilatation du masque dans composeSticker,
commun aperçu/enregistrement/partage et aux deux moteurs. Retiré :
StickerLogic.composeSubjectPixels (pure, testée) ne garde que le
sujet, alpha du masque, fond transparent même si le fond d'origine
est blanc. Ombre écran inchangée, album Stickers inchangé. Non
testé sur appareil.

## 0.7.11 — Sélection en glissant, régression 0.7.10

Retour terrain : une seule photo sélectionnée après appui long +
glisser. Faiblesses prouvées du chemin 0.7.10 : (1) livraison
des MOVE dépendante de la cellule cible et de la non-
interception par l'AbsListView, un CANCEL d'interception
terminant le glisser via le listener de cellule ; (2) rejet
silencieux des cellules dont l'index porté ne désignait plus la
même uri dans le contexte (tagMatchesContext strict) ; (3)
coordonnées cellules décalées du left/top de la grille racine.
Correction : capture du geste actif dans dispatchTouchEvent
(avant toute vue, MOVE consommés, UP appliqué puis CANCEL de
politesse vers la cible d'origine, pincement/nouveau geste
terminent le glisser et suivent le chemin normal), résolution
par uri pure et testée, offset racine annulé. Demandes récentes
revérifiées présentes : auto-défilement bords 0.7.9/0.7.10,
sticker sujet seul 0.7.10, salutations 0.7.9, son/lecteur
swipe 0.7.7, transitions 0.7.8. Non testé sur appareil.

## 0.7.12 — Audit liste Super Gallery 2.1

Présents prouvés dans le code 0.7.11 : Super Delete 3 directions + vérification, doublons SHA-256, similaires, coffre masquable/renommable/empreinte/masse, 12 couleurs, pincement, éditeur 30 filtres/19 curseurs/annoter, IA catégories/visages/interrupteur/incrémentale, recherche nom/album/mois, albums recherche/tri/épingler/masse, reprise/répétition vidéo, Retour sélection, rotation sauvée, son entre vidéos coupé (stopPlayback), plein écran immersif, verrou retour (AppLockLogic). Absents/partiels corrigés : vitesse et muet lecteur (PlaybackParams + setVolume, Store), OCR hors recherche principale (ocrIndexMap en une passe), double demande suppression définitive (encadré + système), écran partagé non déclaré, JPEG 95, cache vidé sur le fil UI. Étiquettes IA nature/animaux/nourriture toujours absentes et dites, pas de fausses étiquettes.
