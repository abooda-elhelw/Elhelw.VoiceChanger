#!/bin/sh
set -e
JH=${JH:-/tmp/tc/jdk-17.0.21.1+2}
BT=${BT:-/tmp/sdk/build-tools/34.0.0}
D8BT=${D8BT:-/tmp/sdk/build-tools/35.0.0}
PLAT=${PLAT:-/tmp/sdk/platforms/android-34/android.jar}
KEYS=${KEYS:-/workspace/keys}
KC=${KC:-/tmp/tools_dl/kotlinc/bin/kotlinc}
VC=${VC:-5}
VN=${VN:-1.4}
HERE=$(cd "$(dirname "$0")" && pwd)
OUT=$HERE/build
APK=${APK:-$HERE/Elhelw.VoiceChanger-v$VN.apk}
export JAVA_HOME=$JH
export PATH=$JH/bin:$PATH

rm -rf "$OUT"; mkdir -p "$OUT/classes" "$OUT/gen" "$OUT/pc"

# resources
"$BT/aapt2" compile --dir "$HERE/res" -o "$OUT/res.zip"
"$BT/aapt2" link -o "$OUT/base.apk" -I "$PLAT" \
  --manifest "$HERE/AndroidManifest.xml" \
  --min-sdk-version 26 --target-sdk-version 34 \
  --version-code "$VC" --version-name "$VN" \
  -A "$HERE/assets" \
  "$OUT/res.zip" --java "$OUT/gen"

# java interface first (the kotlin adapter implements it)
"$JH/bin/javac" -encoding UTF-8 -source 8 -target 8 -nowarn -d "$OUT/pc" \
  "$HERE/src/com/elhelw/voicechanger/Progress.java"

# kotlin adapter over the RVC pipeline
"$KC" -classpath "$HERE/libs/onnxruntime.jar:$HERE/libs/micmask-core.jar:$OUT/pc" \
  -d "$OUT/adapter.jar" -nowarn -J-Xmx1300m \
  $(find "$HERE/kotlin" -name '*.kt')

# app sources
"$JH/bin/javac" -encoding UTF-8 -source 8 -target 8 -nowarn \
  -bootclasspath "$PLAT" \
  -classpath "$PLAT:$HERE/libs/onnxruntime.jar:$HERE/libs/micmask-core.jar:$OUT/adapter.jar:$OUT/pc" \
  -d "$OUT/classes" \
  $(find "$HERE/src" "$OUT/gen" -name '*.java')

# dex everything
"$D8BT/d8" --release --min-api 26 --lib "$PLAT" --output "$OUT" \
  "$OUT/adapter.jar" "$HERE/libs/onnxruntime.jar" "$HERE/libs/micmask-core.jar" "$HERE/libs/kotlin-stdlib.jar" \
  $(find "$OUT/classes" -name '*.class')

cp "$OUT/base.apk" "$OUT/unsigned.apk"
(cd "$OUT" && zip -q -j unsigned.apk classes.dex)
(cd "$HERE" && zip -q -r "$OUT/unsigned.apk" lib)
"$BT/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

"$BT/apksigner" sign --ks "$KEYS/voicechanger.jks" \
  --ks-pass "pass:voicechanger2026" --key-pass "pass:voicechanger2026" \
  --out "$APK" "$OUT/aligned.apk"

"$BT/apksigner" verify --print-certs "$APK" | head -2
ls -l "$APK"
