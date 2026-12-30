# Feuille de route Super Gallery

État au 30 décembre 2026 : **vague 1 livrée (0.1.0)**, **0.1.1** : mise à jour directe
depuis GitHub. **0.2.0** : interface refaite d'après les captures
(navigation flottante, photos par jour, albums en cartes, recherche,
réglages en sections, icône « Moulinet violet ») et **Super Delete**
(session swipe-and-clean, sélections rapides, mois, doublons par
empreinte échantillonnée, similaires en rafales) — la vague 3 ci-dessous
est donc faite. Coffre, éditeur et IA restent à faire, affichés
« Bientôt » dans l'application.

## Vague 2 — Coffre privé et verrouillage

- Cacher photos, vidéos ou albums entiers hors de la galerie
  (stockage privé chiffré AES-GCM, clé Android Keystore).
- Ouverture par empreinte ou code PIN de secours.
- Coffre masquable : bouton disparu, triple tap pour entrer.
- Verrouillage de toute la galerie par empreinte, verrouillage automatique.
- Masquage dans l'écran des applications récentes.

## Vague 3 — Nettoyage par swipe et doublons ✅ faite en 0.2.0

- Balayage : gauche supprimer, droite garder, haut favori, annuler.
- Sessions par mois, sélections rapides, aléatoire 30.
- Doublons par taille + empreinte échantillonnée en arrière-plan
  (progression, annulable, cache) ; similaires en rafales.
- Vérification des choix avant suppression, espace libéré affiché,
  corbeille MediaStore.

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

- Diaporama, informations EXIF détaillées, réglage de la qualité des
  miniatures.
