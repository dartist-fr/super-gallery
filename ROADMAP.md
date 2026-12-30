# Feuille de route Super Gallery

État au 30 décembre 2026 : **0.1.0** vague 1, **0.1.1** mise à jour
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
par empreinte complète, PIN PBKDF2 limité, caches bornés. Tout est
débloqué, sans publicité ni badge « Pro ».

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
