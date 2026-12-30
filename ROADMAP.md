# Feuille de route Super Gallery

État au 30 décembre 2026 : **vague 1 livrée (0.1.0)**, **0.1.1** : mise à jour directe
depuis GitHub (proposition à l'ouverture, téléchargement vérifié par
SHA-256). Galerie, albums, visionneuse, favoris, corbeille, sélection
multiple, thèmes.
Les vagues ci-dessous ne sont **pas encore faites**.

## Vague 2 — Coffre privé et verrouillage

- Cacher photos, vidéos ou albums entiers hors de la galerie
  (stockage privé chiffré AES-GCM, clé Android Keystore).
- Ouverture par empreinte ou code PIN de secours.
- Coffre masquable : bouton disparu, triple tap pour entrer.
- Verrouillage de toute la galerie par empreinte, verrouillage automatique.
- Masquage dans l'écran des applications récentes.

## Vague 3 — Nettoyage par swipe et doublons

- Balayage : gauche supprimer, droite garder, haut favori.
- Sessions par mois, ou départ captures d'écran / grosses vidéos /
  grosses photos.
- Doublons exacts : en garder un ; photos similaires côte à côte.
- Vérification des choix avant suppression, espace libéré affiché.

## Vague 4 — Éditeur photo

- Filtres à intensité réglable (viser les 30 annoncés).
- Curseurs : luminosité, contraste, ombres, chaleur, etc. (viser 19).
- Recadrage, rotation, redressement, retournement.
- Texte, dessin, formes, emoji.
- Floutage / pixelisation (visages, numéros…).

## Vague 5 — Recherche IA locale

- Recherche par mot (« chien », « plage », « nourriture », un mois).
- Albums automatiques : personnes, selfies, animaux, nature, nourriture,
  documents, captures d'écran…
- Tout sur l'appareil, aucune photo envoyée ; indexation incrémentale
  en cache et interrupteur pour couper l'IA (pas de réanalyse complète
  à chaque fermeture).

## Améliorations repérées pour plus tard

- Créer un nouvel album depuis l'application (copie/déplacement vers un
  dossier nouveau).
- Diaporama, informations EXIF détaillées, réglage de la qualité des
  miniatures.
