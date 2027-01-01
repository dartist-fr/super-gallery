#!/usr/bin/env bash
# Récupère les dépendances ML Kit épinglées dans libs/deps.txt vers
# libs/cache/ (non versionné : ~3,6 Mo de binaires Google/AndroidX ne
# sont pas commités dans le dépôt). Chaque fichier est vérifié par
# SHA-256 avant usage ; un fichier déjà présent et conforme n'est pas
# retéléchargé, donc les compilations suivantes fonctionnent hors ligne.
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p libs/cache

sha256_of() {
  if command -v sha256sum >/dev/null 2>&1; then
    sha256sum "$1" | awk '{print $1}'
  else
    shasum -a 256 "$1" | awk '{print $1}'
  fi
}

while read -r group artifact version type repo expected; do
  case "$group" in ''|'#'*) continue ;; esac
  file="libs/cache/$artifact-$version.$type"
  if [ -f "$file" ] && [ "$(sha256_of "$file")" = "$expected" ]; then
    continue
  fi
  group_path="$(echo "$group" | tr . /)"
  if [ "$repo" = "central" ]; then
    url="https://repo.maven.apache.org/maven2/$group_path/$artifact/$version/$artifact-$version.$type"
  else
    url="https://dl.google.com/dl/android/maven2/$group_path/$artifact/$version/$artifact-$version.$type"
  fi
  echo "Téléchargement $artifact $version"
  tmp="$file.tmp"
  if command -v curl >/dev/null 2>&1; then
    curl -fsSL --max-time 120 -o "$tmp" "$url"
  else
    wget -q -O "$tmp" "$url"
  fi
  actual="$(sha256_of "$tmp")"
  if [ "$actual" != "$expected" ]; then
    rm -f "$tmp"
    echo "ERREUR : SHA-256 inattendu pour $artifact $version" >&2
    echo "  attendu : $expected" >&2
    echo "  obtenu  : $actual" >&2
    exit 1
  fi
  mv "$tmp" "$file"
done < libs/deps.txt
echo "Dépendances ML Kit prêtes dans libs/cache/"
