#!/usr/bin/env bash
# Buduje vider-tv.apk bez Gradle: aapt2 -> javac -> d8 -> zipalign -> apksigner.
# Wymaga zmiennych: JAVA_HOME (JDK 17), BUILD_TOOLS (katalog build-tools), ANDROID_JAR (platforma android.jar).
set -euo pipefail
cd "$(dirname "$0")"
: "${JAVA_HOME:?}" "${BUILD_TOOLS:?}" "${ANDROID_JAR:?}"
VERSION_CODE=3
VERSION_NAME=1.2
OUT=build
rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

"$BUILD_TOOLS/aapt2" compile --dir res -o "$OUT/res.zip"
"$BUILD_TOOLS/aapt2" link -o "$OUT/base.apk" -I "$ANDROID_JAR" --manifest AndroidManifest.xml \
    --java "$OUT/gen" --min-sdk-version 21 --target-sdk-version 34 \
    --version-code $VERSION_CODE --version-name $VERSION_NAME "$OUT/res.zip"

find src "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
"$JAVA_HOME/bin/javac" -encoding UTF-8 -source 8 -target 8 -Xlint:-options \
    -bootclasspath "$ANDROID_JAR" -d "$OUT/classes" @"$OUT/sources.txt"

find "$OUT/classes" -name '*.class' > "$OUT/classes.txt"
"$JAVA_HOME/bin/java" -cp "$BUILD_TOOLS/lib/d8.jar" com.android.tools.r8.D8 --release \
    --min-api 21 --lib "$ANDROID_JAR" --output "$OUT/dex" @"$OUT/classes.txt"

cp "$OUT/base.apk" "$OUT/unaligned.apk"
"$JAVA_HOME/bin/jar" uf "$OUT/unaligned.apk" -C "$OUT/dex" classes.dex
"$BUILD_TOOLS/zipalign" -f 4 "$OUT/unaligned.apk" "$OUT/aligned.apk"

# Klucz do podpisu — tworzony raz; trzymaj go, bo aktualizacje muszą być podpisane tym samym.
KS=signing.keystore
if [ ! -f "$KS" ]; then
    "$JAVA_HOME/bin/keytool" -genkeypair -keystore "$KS" -storepass android -keypass android \
        -alias vidertv -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Vider TV nieoficjalny"
fi
"$JAVA_HOME/bin/java" -jar "$BUILD_TOOLS/lib/apksigner.jar" sign --ks "$KS" --ks-pass pass:android \
    --key-pass pass:android --out vider-tv.apk "$OUT/aligned.apk"
"$JAVA_HOME/bin/java" -jar "$BUILD_TOOLS/lib/apksigner.jar" verify --verbose vider-tv.apk | head -6
ls -l vider-tv.apk
