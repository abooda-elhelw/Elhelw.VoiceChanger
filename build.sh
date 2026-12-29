#!/bin/sh
set -e
JH=${JH:-/tmp/tc/jdk-17.0.21.1+2}
BT=${BT:-/tmp/sdk/build-tools/34.0.0}
PLAT=${PLAT:-/tmp/sdk/platforms/android-34/android.jar}
KEYS=${KEYS:-/workspace/keys}
VC=${VC:-2}
VN=${VN:-1.1}
HERE=$(cd "$(dirname "$0")" && pwd)
OUT=$HERE/build
APK=${APK:-$HERE/Elhelw.VoiceChanger-v$VN.apk}

rm -rf "$OUT"; mkdir -p "$OUT/classes" "$OUT/gen"

"$BT/aapt2" compile --dir "$HERE/res" -o "$OUT/res.zip"
"$BT/aapt2" link -o "$OUT/base.apk" -I "$PLAT" \
  --manifest "$HERE/AndroidManifest.xml" \
  --min-sdk-version 26 --target-sdk-version 34 \
  --version-code "$VC" --version-name "$VN" \
  -A "$HERE/assets" \
  "$OUT/res.zip" --java "$OUT/gen"

"$JH/bin/javac" -encoding UTF-8 -source 8 -target 8 -nowarn \
  -bootclasspath "$PLAT" -classpath "$PLAT" \
  -d "$OUT/classes" \
  $(find "$HERE/src" "$OUT/gen" -name '*.java')

"$BT/d8" --release --min-api 26 --lib "$PLAT" --output "$OUT" \
  $(find "$OUT/classes" -name '*.class')

cp "$OUT/base.apk" "$OUT/unsigned.apk"
(cd "$OUT" && zip -q -j unsigned.apk classes.dex)
"$BT/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

"$BT/apksigner" sign --ks "$KEYS/voicechanger.jks" \
  --ks-pass "pass:voicechanger2026" --key-pass "pass:voicechanger2026" \
  --out "$APK" "$OUT/aligned.apk"

"$BT/apksigner" verify --print-certs "$APK" | head -3
ls -l "$APK"
