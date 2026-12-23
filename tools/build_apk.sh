#!/usr/bin/env bash
# بناء APK موقّع لتطبيق صراط من هذا الريبو.
# يبني APK لجهاز واحد (universal) من الموارد + الجافا + الويب.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
: "${ANDROID_JAR:?ضبط ANDROID_JAR على android.jar لأي API 36}"
: "${BUILD_TOOLS:?ضبط BUILD_TOOLS على مجلد build-tools فيه aapt2 و d8 و zipalign و apksigner}"
: "${KS:?ضبط KS على مسار مفتاح التوقيع — المفتاح مش في الريبو}"
: "${KS_PASS_FILE:?ضبط KS_PASS_FILE على ملف فيه كلمة سر المفتاح}"
KS_ALIAS="${KS_ALIAS:-ebad-site}"

OUT="$ROOT/build"; DIST="$ROOT/dist"
rm -rf "$OUT"; mkdir -p "$OUT" "$DIST"

echo "== 1) تجميع الموارد"
"$BUILD_TOOLS/aapt2" compile --dir "$ROOT/android/res" -o "$OUT/res.flata"

echo "== 2) ربط الموارد + المانيفست + الأصول"
STAGE="$OUT/assets"
mkdir -p "$STAGE"
cp -r "$ROOT/web/assets/." "$STAGE/"
cp "$ROOT/web/index.html" "$STAGE/index.html"
"$BUILD_TOOLS/aapt2" link -o "$OUT/base.apk" -I "$ANDROID_JAR" \
  --manifest "$ROOT/android/AndroidManifest.xml" -R "$OUT/res.flata" \
  -A "$STAGE" --java "$OUT/gen" --auto-add-overlay

echo "== 3) تصريف الجافا"
mkdir -p "$OUT/classes"
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$ANDROID_JAR" \
  -classpath "$ROOT/android/libs/sherpa.jar" \
  -d "$OUT/classes" $(find "$ROOT/android/java" "$OUT/gen" -name '*.java')

echo "== 4) dex"
mkdir -p "$OUT/dex"
"$BUILD_TOOLS/d8" --release --min-api 24 --lib "$ANDROID_JAR" --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class') "$ROOT/android/libs/sherpa.jar"

echo "== 5) ضمّ dex والمكتبات الأصلية"
cp "$OUT/base.apk" "$OUT/unsigned.apk"
(cd "$OUT/dex" && zip -q "$OUT/unsigned.apk" classes.dex)
(cd "$ROOT/android/jniLibs" && zip -q -r "$OUT/unsigned.apk" lib)

echo "== 6) محاذاة وتوقيع"
"$BUILD_TOOLS/zipalign" -p -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"
PASS="$(cat "$KS_PASS_FILE")"
"$BUILD_TOOLS/apksigner" sign --ks "$KS" --ks-pass "pass:$PASS" --key-pass "pass:$PASS" \
  --ks-key-alias "$KS_ALIAS" --out "$DIST/sirat-1.75.apk" "$OUT/aligned.apk"

echo "== 7) تحقّق"
"$BUILD_TOOLS/aapt2" dump badging "$DIST/sirat-1.75.apk" | head -2
"$BUILD_TOOLS/apksigner" verify --print-certs "$DIST/sirat-1.75.apk" | grep 'SHA-256 digest' | head -1
sha256sum "$DIST/sirat-1.75.apk"
stat -c '%s bytes' "$DIST/sirat-1.75.apk"
