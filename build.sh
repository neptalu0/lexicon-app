#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
BUILD="$ROOT/build"
ANDROID_JAR="$ROOT/deps/android.jar"
KEYSTORE="$ROOT/debug.keystore"
OUT_APK="$ROOT/LexiconLens.apk"

rm -rf "$BUILD"
mkdir -p "$BUILD/gen" "$BUILD/classes" "$BUILD/dex" "$BUILD/res_compiled"

echo "[1/6] Compiling resources with aapt2..."
aapt2 compile --dir "$ROOT/res" -o "$BUILD/res_compiled/resources.zip"

echo "[2/6] Linking resources and generating R.java..."
aapt2 link \
    -o "$BUILD/unsigned.apk" \
    -I "$ANDROID_JAR" \
    --manifest "$ROOT/AndroidManifest.xml" \
    --java "$BUILD/gen" \
    --auto-add-overlay \
    -A "$ROOT/assets" \
    -0 gz \
    "$BUILD/res_compiled/resources.zip"

echo "[3/6] Compiling Java sources with javac..."
find "$ROOT/src" "$BUILD/gen" -name "*.java" > "$BUILD/sources.txt"
javac -source 11 -target 11 -cp "$ANDROID_JAR" \
    -d "$BUILD/classes" @"$BUILD/sources.txt"

echo "[4/6] Converting bytecode to classes.dex with d8..."
find "$BUILD/classes" -name "*.class" > "$BUILD/classes.txt"
d8 --lib "$ANDROID_JAR" --min-api 26 --output "$BUILD/dex" $(cat "$BUILD/classes.txt")

echo "[5/6] Adding classes.dex to APK..."
(cd "$BUILD/dex" && zip -q -0 "$BUILD/unsigned.apk" classes.dex)

if [ ! -f "$KEYSTORE" ]; then
    echo "Generating debug keystore..."
    keytool -genkeypair \
        -keystore "$KEYSTORE" \
        -storepass android \
        -keypass android \
        -alias androiddebugkey \
        -keyalg RSA \
        -keysize 2048 \
        -validity 10000 \
        -dname "CN=LexiconLens,O=Debug,C=US"
fi

echo "[6/6] Signing APK with apksigner..."
apksigner sign \
    --ks "$KEYSTORE" \
    --ks-pass pass:android \
    --ks-key-alias androiddebugkey \
    --key-pass pass:android \
    --out "$OUT_APK" \
    "$BUILD/unsigned.apk"

apksigner verify --print-certs "$OUT_APK"
echo "Done: $OUT_APK ($(du -h "$OUT_APK" | cut -f1))"
