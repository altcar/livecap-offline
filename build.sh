#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
TOOLS=/home/over/reels/tmp/opencode/tools
SDK="$TOOLS/android-sdk"
BT="$SDK/build-tools/35.0.0"
JAR="$SDK/platforms/android-35/android.jar"
SHERPA_JAR="$ROOT/native/classes.jar"
KOTLIN_JAR="$ROOT/native/kotlin-stdlib.jar"
export JAVA_HOME="$TOOLS/jdk17"
export PATH="$JAVA_HOME/bin:$PATH"
BUILD="$ROOT/build"
OUT="$ROOT/dist"

rm -rf "$BUILD/res" "$BUILD/gen" "$BUILD/classes" "$BUILD/dex"
mkdir -p "$BUILD/res" "$BUILD/gen" "$BUILD/classes" "$BUILD/dex" "$OUT"
cp -a "$ROOT/res/." "$BUILD/res/"

echo "[1/6] Compiling resources"
"$BT/aapt2" compile --dir "$BUILD/res" -o "$BUILD/res.zip"
"$BT/aapt2" link -o "$BUILD/base.apk" -I "$JAR" \
    --auto-add-overlay \
    --manifest "$ROOT/AndroidManifest.xml" \
    --java "$BUILD/gen" -R "$BUILD/res.zip" \
    --min-sdk-version 26 --target-sdk-version 35 \
    --version-code 1 --version-name 1.0

echo "[2/6] Compiling Java"
find "$ROOT/src" -name '*.java' -print > "$BUILD/sources.txt"
"$JAVA_HOME/bin/javac" -source 8 -target 8 -nowarn -bootclasspath "$JAR" \
    -classpath "$JAR:$SHERPA_JAR" -d "$BUILD/classes" \
    @"$BUILD/sources.txt" "$BUILD/gen/com/example/livecap/R.java"

echo "[3/6] Dexing"
rm -rf "$BUILD/sherpa_classes" && mkdir -p "$BUILD/sherpa_classes"
( cd "$BUILD/sherpa_classes" && unzip -q -o "$SHERPA_JAR" )
mkdir -p "$BUILD/sherpa_classes/kotlin"
( cd "$BUILD/sherpa_classes" && unzip -q -o "$KOTLIN_JAR" )
mapfile -t CLASSES < <(find "$BUILD/classes" "$BUILD/sherpa_classes" -name '*.class' \
    ! -name 'module-info.class' ! -path '*/META-INF/*' -print)
"$BT/d8" --lib "$JAR" --classpath "$SHERPA_JAR" --min-api 26 --output "$BUILD/dex" "${CLASSES[@]}"

echo "[4/6] Packaging DEX and native libraries"
( cd "$BUILD/dex" && zip -q -X -u "$BUILD/base.apk" classes.dex )
( cd "$ROOT/native" && zip -q -X -r "$BUILD/base.apk" lib )

echo "[5/6] Aligning"
"$BT/zipalign" -f 4 "$BUILD/base.apk" "$BUILD/aligned.apk"

echo "[6/6] Signing"
KS_PASS="${LIVECAP_KEYSTORE_PASS:-livecap123}"
if [ ! -f "$ROOT/keystore/livecap.jks" ]; then
    "$JAVA_HOME/bin/keytool" -genkeypair \
        -keystore "$ROOT/keystore/livecap.jks" \
        -storepass "$KS_PASS" -keypass "$KS_PASS" -alias livecap \
        -dname "CN=LiveCap, OU=Local, O=Local, C=US" \
        -validity 10000 -keyalg RSA -keysize 2048 -noprompt >/dev/null 2>&1
fi
"$BT/apksigner" sign \
    --ks "$ROOT/keystore/livecap.jks" \
    --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" \
    --out "$OUT/livecap.apk" "$BUILD/aligned.apk"
"$BT/apksigner" verify "$OUT/livecap.apk"

ls -lh "$OUT/livecap.apk"
sha256sum "$OUT/livecap.apk"
echo BUILD_OK
