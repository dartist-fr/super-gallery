#!/usr/bin/env python3
"""Génère l'asset villes embarqué depuis GeoNames cities5000.

Usage :
  curl -O https://download.geonames.org/export/dump/cities5000.zip
  unzip cities5000.zip
  python3 tools/build-cities-asset.py cities5000.txt

Produit app/src/main/assets/cities5000.tsv.gz : nom, latitude,
longitude, code pays, trié par latitude croissante (recherche du
plus proche voisin par expansion dans MemoriesLogic.nearestCity).
Données GeoNames, licence CC BY 4.0 (https://www.geonames.org).
"""
import gzip
import sys
from pathlib import Path

source = Path(sys.argv[1] if len(sys.argv) > 1 else "cities5000.txt")
rows = []
for line in source.read_text(encoding="utf-8").splitlines():
    parts = line.split("\t")
    if len(parts) < 15:
        continue
    rows.append((float(parts[4]), parts[1], float(parts[5]), parts[8]))
rows.sort()
out = Path(__file__).resolve().parent.parent / "app/src/main/assets/cities5000.tsv.gz"
with gzip.open(out, "wt", encoding="utf-8", compresslevel=9) as f:
    for lat, name, lon, country in rows:
        f.write(f"{name}\t{lat:.5f}\t{lon:.5f}\t{country}\n")
print(f"{len(rows)} villes -> {out} ({out.stat().st_size} octets)")
