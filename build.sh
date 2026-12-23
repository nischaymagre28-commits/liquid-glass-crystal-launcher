#!/usr/bin/env bash
set -euo pipefail

ROOT="/home/antigravity/LiquidGlassLauncher"
APP="$ROOT/app/src/main"
OUT="$ROOT/build"
SDK="/opt/android-sdk"
BT="$SDK/build-tools/35.0.0"
PLATFORM="$SDK/platforms/android-35/android.jar"
KEYSTORE="$ROOT/liquidglass.jks"
APK_UNSIGNED="$OUT/LiquidGlassLauncher-unsigned.apk"
APK_ALIGNED="$OUT/LiquidGlassLauncher-aligned.apk"
APK_FINAL="$OUT/LiquidGlassLauncher-v4.0.apk"

rm -rf "$OUT"
mkdir -p "$OUT/compiled_res" "$OUT/gen" "$OUT/classes" "$OUT/dex"

echo "[1/6] Compiling resources with aapt2..."
"$BT/aapt2" compile --dir "$APP/res" -o "$OUT/compiled_res/res.zip"

echo "[2/6] Linking resources and generating R.java..."
"$BT/aapt2" link \
  -I "$PLATFORM" \
  --manifest "$APP/AndroidManifest.xml" \
  --java "$OUT/gen" \
  --min-sdk-version 26 \
  --target-sdk-version 35 \
  --auto-add-overlay \
  -o "$APK_UNSIGNED" \
  "$OUT/compiled_res/res.zip"

echo "[3/6] Compiling Java sources..."
find "$APP/java" "$OUT/gen" -name "*.java" > "$OUT/sources.txt"
javac --release 11 -encoding UTF-8 \
  -cp "$PLATFORM" \
  -d "$OUT/classes" \
  @"$OUT/sources.txt"

echo "[4/6] Dexing bytecode with d8..."
find "$OUT/classes" -name "*.class" > "$OUT/classes.txt"
"$BT/d8" --lib "$PLATFORM" --min-api 26 --release --output "$OUT/dex" $(cat "$OUT/classes.txt")

echo "[5/6] Packaging classes.dex & aligning APK..."
(cd "$OUT/dex" && zip -qj "$APK_UNSIGNED" classes.dex)
"$BT/zipalign" -f -p 4 "$APK_UNSIGNED" "$APK_ALIGNED"

KS_PASS="${LG_KS_PASS:-android}"
KEY_PASS="${LG_KEY_PASS:-$KS_PASS}"

if [ ! -f "$KEYSTORE" ]; then
  echo "Generating local signing keystore at $KEYSTORE (set LG_KS_PASS for custom password)..."
  keytool -genkeypair -v \
    -keystore "$KEYSTORE" \
    -storepass "$KS_PASS" \
    -keypass "$KEY_PASS" \
    -alias liquidglass \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Liquid Glass Launcher, O=LiquidGlass, C=IN"
fi

echo "[6/6] Signing APK (v2 + v3) & verifying..."
"$BT/apksigner" sign \
  --ks "$KEYSTORE" \
  --ks-pass "pass:$KS_PASS" \
  --key-pass "pass:$KEY_PASS" \
  --ks-key-alias liquidglass \
  --v1-signing-enabled true \
  --v2-signing-enabled true \
  --v3-signing-enabled true \
  --out "$APK_FINAL" \
  "$APK_ALIGNED"

"$BT/apksigner" verify --verbose --print-certs "$APK_FINAL"
"$BT/aapt2" dump badging "$APK_FINAL" | head -n 25
ls -lh "$APK_FINAL"
echo "BUILD SUCCESS: $APK_FINAL"
