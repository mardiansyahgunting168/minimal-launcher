#!/usr/bin/env bash
# Builds and signs dist/MinimalLauncher.apk with the Android SDK command-line tools.
# No Gradle: aapt2 -> javac -> d8 -> zipalign -> apksigner.
#
# Signing, in order of preference:
#   1. KEYSTORE_PATH / KEYSTORE_PASSWORD / KEY_ALIAS environment variables (CI);
#   2. release.keystore + keystore.properties in the repository root (local, not committed);
#   3. a throwaway debug keystore in build/, created on first use.
# An APK signed with a different key cannot update an installed copy: keep the same key.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
BUILD_TOOLS_VERSION="${BUILD_TOOLS_VERSION:-35.0.0}"
PLATFORM="${PLATFORM:-android-34}"
BT="$SDK/build-tools/$BUILD_TOOLS_VERSION"
JAR="$SDK/platforms/$PLATFORM/android.jar"
APP="$ROOT/app"
OUT="$ROOT/build"
DIST="$ROOT/dist"
APK="$DIST/MinimalLauncher.apk"

for tool in "$BT/aapt2" "$BT/d8" "$BT/zipalign" "$BT/apksigner" "$JAR"; do
    [ -e "$tool" ] || { echo "Missing $tool (set ANDROID_HOME, BUILD_TOOLS_VERSION, PLATFORM)" >&2; exit 1; }
done
command -v javac >/dev/null || { echo "javac not found: install JDK 17" >&2; exit 1; }

rm -rf "$OUT" && mkdir -p "$OUT/classes" "$OUT/dex" "$DIST"

echo "==> Resources"
"$BT/aapt2" compile --dir "$APP/res" -o "$OUT/res.zip"
"$BT/aapt2" link -o "$OUT/unsigned.apk" -I "$JAR" \
    --manifest "$APP/AndroidManifest.xml" "$OUT/res.zip" \
    --min-sdk-version 26 --target-sdk-version 34

echo "==> Java"
# shellcheck disable=SC2046
javac --release 11 -Xlint:-deprecation -Xlint:-options -cp "$JAR" -d "$OUT/classes" \
    $(find "$APP/src" -name '*.java')

echo "==> Dex"
# shellcheck disable=SC2046
"$BT/d8" --release --min-api 26 --lib "$JAR" --output "$OUT/dex" \
    $(find "$OUT/classes" -name '*.class')
(cd "$OUT/dex" && zip -q "$OUT/unsigned.apk" classes.dex)
"$BT/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

echo "==> Sign"
if [ -n "${KEYSTORE_PATH:-}" ]; then
    KS="$KEYSTORE_PATH"; KS_PASS="${KEYSTORE_PASSWORD:?KEYSTORE_PASSWORD not set}"; ALIAS="${KEY_ALIAS:-minimal}"
elif [ -f "$ROOT/release.keystore" ] && [ -f "$ROOT/keystore.properties" ]; then
    KS="$ROOT/release.keystore"
    KS_PASS="$(sed -n 's/^storePassword=//p' "$ROOT/keystore.properties")"
    ALIAS="$(sed -n 's/^keyAlias=//p' "$ROOT/keystore.properties")"
else
    echo "    no release key: signing with a debug key"
    KS="$OUT/debug.keystore"; KS_PASS="android"; ALIAS="debug"
    keytool -genkeypair -keystore "$KS" -storepass "$KS_PASS" -keypass "$KS_PASS" \
        -alias "$ALIAS" -keyalg RSA -keysize 2048 -validity 10000 \
        -dname "CN=Minimal Launcher Debug" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks "$KS" --ks-pass "pass:$KS_PASS" --ks-key-alias "$ALIAS" \
    --out "$APK" "$OUT/aligned.apk"
"$BT/apksigner" verify "$APK"
rm -f "$APK.idsig"

echo "Built $APK"
