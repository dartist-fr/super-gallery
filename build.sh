#!/usr/bin/env bash
# Compilation de Pixelle avec les outils officiels du SDK Android
# (aapt2, javac, d8, zipalign, apksigner), sans Gradle.
#
# Depuis la 0.6.0, le sticker utilise ML Kit Subject Segmentation,
# et depuis la 0.6.5 un moteur de secours embarqué U²-Netp exécuté
# par ONNX Runtime mobile (modèle app/src/main/assets/u2netp.ort,
# provenance dans libs/README.md) : les AAR/JAR épinglés dans
# libs/deps.txt sont récupérés et vérifiés par tools/fetch-deps.sh
# dans libs/cache/ (non versionné), puis fusionnés ici à la main :
# ressources des AAR compilées par aapt2 et liées avec celles de
# l'application (classes R des bibliothèques via --extra-packages),
# classes.jar dans javac et d8, bibliothèques natives .so copiées
# dans lib/<abi>/, entrées de manifeste fusionnées dans
# app/src/main/AndroidManifest.xml.
# Voir libs/README.md pour l'ensemble retenu et les licences.
#
# Prérequis : JDK 17 (JAVA_HOME), SDK Android (ANDROID_HOME ou
# ANDROID_SDK_ROOT) avec une plateforme et des build-tools récents,
# et curl ou wget + unzip pour la première récupération des
# dépendances (ensuite libs/cache/ suffit, hors ligne).
# Produit : build/Pixelle-0_7_10.apk
#
# Signature : clé stable conservée HORS du dépôt pour que chaque version
# s'installe par-dessus la précédente. Emplacement choisi par
# SUPER_GALLERY_KEYSTORE ; à défaut ~/workspace/toolchains/super-gallery.keystore
# s'il existe, sinon une clé de développement est générée dans build/
# (cas de la CI : l'artefact CI n'a donc pas la même signature que l'APK
# de release signé localement).
set -euo pipefail
cd "$(dirname "$0")"

VERSION_NAME="0.7.10"
VERSION_CODE=35
MIN_SDK=26
TARGET_SDK=35
PACKAGE="fr.dartist.supergallery"
APK_NAME="Pixelle-0_7_10.apk"

JAVA_HOME="${JAVA_HOME:?Définis JAVA_HOME vers un JDK 17}"
export PATH="$JAVA_HOME/bin:$PATH"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:?Définis ANDROID_HOME vers le SDK Android}}"

# Plateforme et build-tools les plus récents installés.
PLATFORM="$(ls "$SDK/platforms" | sort -V | tail -1)"
BUILD_TOOLS="$(ls "$SDK/build-tools" | sort -V | tail -1)"
BT="$SDK/build-tools/$BUILD_TOOLS"
ANDROID_JAR="$SDK/platforms/$PLATFORM/android.jar"
echo "SDK : plateforme $PLATFORM, build-tools $BUILD_TOOLS"

# Dépendances ML Kit épinglées et vérifiées par SHA-256.
./tools/fetch-deps.sh

OUT=build
rm -rf "$OUT/gen" "$OUT/classes" "$OUT/dex" "$OUT/deps"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex" "$OUT/deps" "$OUT/native"

# Extraction des AAR, compilation de leurs ressources, liste des jars.
DEP_JARS=""
RES_ZIPS=""
while read -r group artifact version type repo expected; do
  case "$group" in ''|'#'*) continue ;; esac
  file="libs/cache/$artifact-$version.$type"
  if [ "$type" = "aar" ]; then
    dir="$OUT/deps/$artifact-$version"
    mkdir -p "$dir"
    unzip -qo "$file" -d "$dir"
    DEP_JARS="$DEP_JARS:$dir/classes.jar"
    if [ -d "$dir/res" ]; then
      "$BT/aapt2" compile --dir "$dir/res" -o "$dir/res.zip"
      RES_ZIPS="$RES_ZIPS $dir/res.zip"
    fi
    # Bibliothèques natives (ONNX Runtime, 0.6.5) : arm64, armv7
    # et x86_64 (émulateurs) ; x86 32 bits écarté, taille APK.
    if [ -d "$dir/jni" ]; then
      for abi in arm64-v8a armeabi-v7a x86_64; do
        if [ -d "$dir/jni/$abi" ]; then
          mkdir -p "$OUT/native/lib/$abi"
          cp "$dir/jni/$abi"/*.so "$OUT/native/lib/$abi/"
        fi
      done
    fi
  else
    DEP_JARS="$DEP_JARS:$file"
  fi
done < libs/deps.txt
DEP_JARS="${DEP_JARS#:}"

"$BT/aapt2" compile --dir app/src/main/res -o "$OUT/res.zip"
# shellcheck disable=SC2086
"$BT/aapt2" link -o "$OUT/unsigned.apk" -I "$ANDROID_JAR" \
  --manifest app/src/main/AndroidManifest.xml \
  -A app/src/main/assets \
  "$OUT/res.zip" $RES_ZIPS \
  --java "$OUT/gen" \
  --extra-packages androidx.core:androidx.fragment:androidx.loader:androidx.viewpager:com.google.android.gms.base:com.google.android.gms.common \
  --min-sdk-version "$MIN_SDK" --target-sdk-version "$TARGET_SDK" \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME"

find app/src/main/java "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
# -classpath plutôt que -bootclasspath : android.jar ne contient pas
# LambdaMetafactory, nécessaire à javac pour les lambdas Java 8
# (d8 les désucre ensuite pour Android).
"$JAVA_HOME/bin/javac" -encoding UTF-8 -source 8 -target 8 \
  -classpath "$ANDROID_JAR:$DEP_JARS" -d "$OUT/classes" @"$OUT/sources.txt"

# d8 : classes de l'application + classes des dépendances.
# shellcheck disable=SC2046,SC2086
"$BT/d8" --lib "$ANDROID_JAR" --min-api "$MIN_SDK" --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class') \
  $(echo "$DEP_JARS" | tr ':' ' ')
cp "$OUT/unsigned.apk" "$OUT/with-dex.apk"
(cd "$OUT/dex" && zip -q ../with-dex.apk classes*.dex)
if [ -d "$OUT/native/lib" ]; then
  (cd "$OUT/native" && zip -q -r ../with-dex.apk lib)
fi
"$BT/zipalign" -f -p 4 "$OUT/with-dex.apk" "$OUT/aligned.apk"

KEYSTORE="${SUPER_GALLERY_KEYSTORE:-}"
if [ -z "$KEYSTORE" ] && [ -f "$HOME/workspace/toolchains/super-gallery.keystore" ]; then
  KEYSTORE="$HOME/workspace/toolchains/super-gallery.keystore"
fi
if [ -z "$KEYSTORE" ]; then KEYSTORE="$OUT/dev.keystore"; fi
if [ ! -f "$KEYSTORE" ]; then
  echo "Génération d'une clé de signature : $KEYSTORE"
  "$JAVA_HOME/bin/keytool" -genkeypair -keystore "$KEYSTORE" \
    -storepass android -keypass android -alias supergallery \
    -dname "CN=Pixelle,O=dartist-fr,C=FR" -keyalg RSA -keysize 2048 \
    -validity 10000 >/dev/null 2>&1
fi
echo "Signature : $KEYSTORE"
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-pass pass:android \
  --key-pass pass:android --out "$OUT/$APK_NAME" "$OUT/aligned.apk"
"$BT/apksigner" verify --verbose "$OUT/$APK_NAME"
"$BT/aapt" dump badging "$OUT/$APK_NAME" | head -5 || true
echo "APK produit : $OUT/$APK_NAME (version $VERSION_NAME, package $PACKAGE)"
