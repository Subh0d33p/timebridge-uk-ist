#!/usr/bin/env bash
# Build the TimeBridge — UK <-> IST widget APK without Gradle/AndroidX:
# aapt2 -> javac -> d8 -> zipalign -> apksigner (debug key).
#
# Expects a toolchain at ~/workspace/android-toolchain containing:
#   jdk/                              (JDK 17)
#   sdk/platforms/android-35/android.jar
#   sdk/build-tools/35.0.0/{aapt2,d8,zipalign,apksigner}
# Override with ANDROID_TOOLCHAIN=/path/to/toolchain if yours lives elsewhere.
#
# Usage: ./build.sh [output.apk]
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "$0")" && pwd)"
TOOLCHAIN="${ANDROID_TOOLCHAIN:-$HOME/workspace/android-toolchain}"
JAVA_HOME="$TOOLCHAIN/jdk"
ANDROID_JAR="$TOOLCHAIN/sdk/platforms/android-35/android.jar"
BUILD_TOOLS="$TOOLCHAIN/sdk/build-tools/35.0.0"
OUT_APK="${1:-$HOME/workspace/your_files/timebridge-uk-ist.apk}"
BUILD_DIR="$PROJECT_DIR/build"
KEYSTORE="$PROJECT_DIR/debug.keystore"

export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"

for f in "$ANDROID_JAR" "$BUILD_TOOLS/aapt2" "$BUILD_TOOLS/d8" \
         "$BUILD_TOOLS/zipalign" "$BUILD_TOOLS/apksigner"; do
    if [ ! -e "$f" ]; then
        echo "Missing toolchain file: $f" >&2
        echo "See README.md for how the toolchain was set up." >&2
        exit 1
    fi
done

echo "== Running conversion tests =="
rm -rf "$BUILD_DIR/test-classes"
mkdir -p "$BUILD_DIR/test-classes"
javac -encoding UTF-8 -d "$BUILD_DIR/test-classes" \
    "$PROJECT_DIR/src/com/subhodeep/timebridge/TimeConv.java" \
    "$PROJECT_DIR/test/TimeConvTest.java"
java -cp "$BUILD_DIR/test-classes" TimeConvTest

echo "== Compiling resources =="
rm -rf "$BUILD_DIR/gen" "$BUILD_DIR/classes" "$BUILD_DIR/apk"
mkdir -p "$BUILD_DIR/gen" "$BUILD_DIR/classes" "$BUILD_DIR/apk" \
    "$(dirname "$OUT_APK")"
"$BUILD_TOOLS/aapt2" compile --dir "$PROJECT_DIR/res" \
    -o "$BUILD_DIR/res.zip"
"$BUILD_TOOLS/aapt2" link \
    -o "$BUILD_DIR/unsigned.apk" \
    -I "$ANDROID_JAR" \
    --manifest "$PROJECT_DIR/AndroidManifest.xml" \
    --java "$BUILD_DIR/gen" \
    --min-sdk-version 26 \
    --target-sdk-version 35 \
    "$BUILD_DIR/res.zip"

echo "== Compiling Java =="
# shellcheck disable=SC2046
javac -encoding UTF-8 -source 8 -target 8 \
    -bootclasspath "$ANDROID_JAR" -cp "$ANDROID_JAR" \
    -d "$BUILD_DIR/classes" \
    $(find "$PROJECT_DIR/src" "$BUILD_DIR/gen" -name '*.java')

echo "== Dexing =="
# shellcheck disable=SC2046
"$BUILD_TOOLS/d8" --lib "$ANDROID_JAR" --min-api 26 \
    --output "$BUILD_DIR/apk" \
    $(find "$BUILD_DIR/classes" -name '*.class')
(cd "$BUILD_DIR/apk" && zip -q "$BUILD_DIR/unsigned.apk" classes.dex)

echo "== Aligning and signing (debug key) =="
"$BUILD_TOOLS/zipalign" -f -p 4 \
    "$BUILD_DIR/unsigned.apk" "$BUILD_DIR/aligned.apk"
if [ ! -f "$KEYSTORE" ]; then
    keytool -genkeypair -keystore "$KEYSTORE" -storepass android \
        -keypass android -alias androiddebugkey -keyalg RSA -keysize 2048 \
        -validity 10000 -dname "CN=Android Debug,O=Personal,C=IN"
fi
"$BUILD_TOOLS/apksigner" sign \
    --ks "$KEYSTORE" --ks-pass pass:android --key-pass pass:android \
    --out "$OUT_APK" "$BUILD_DIR/aligned.apk"
"$BUILD_TOOLS/apksigner" verify --verbose "$OUT_APK"

echo "== Done =="
ls -lh "$OUT_APK"
