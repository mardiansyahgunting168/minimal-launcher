#!/usr/bin/env bash
# One-step setup of a phone or tablet over adb:
#   1. installs Minimal Launcher, makes it the Home app and turns on its screen time;
#   2. installs F-Droid and FUTO Keyboard from their official sources, after checking
#      each APK's signing certificate (and checksum or PGP signature);
#   3. opens Brave in the Play Store, waits for you to tap Install, then makes it the
#      default browser. Brave publishes no stable APK outside the store.
# Apps already installed are left as they are.
#
# Usage: scripts/setup-device.sh [device-serial]
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
APKSIGNER="$SDK/build-tools/${BUILD_TOOLS_VERSION:-35.0.0}/apksigner"
LAUNCHER_APK="$ROOT/dist/MinimalLauncher.apk"
LAUNCHER_PKG="com.local.minimal"

# Signing certificates (SHA-256) of the official releases.
FDROID_CERT="43238d512c1e5eb2d6569f4a3afbf5523418b82e0a3ed1552770abb9a9c9ccab"
FDROID_PGP_KEY="37D2C98789D8311948394E3E41E7044E1DBA2E89"
FUTO_CERT="743fad5864abc426500b2dc2c47c8ad324cbcd16033f8016994841356374f995"

ADB=(adb)
if [ $# -ge 1 ]; then
    ADB=(adb -s "$1")
elif [ "$(adb devices | awk 'NR>1 && $2=="device"' | wc -l)" -ne 1 ]; then
    echo "Connect exactly one device, or pass its serial (see 'adb devices')." >&2
    exit 1
fi

TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

step() { printf '\n==> %s\n' "$*"; }
installed() { "${ADB[@]}" shell pm path "$1" >/dev/null 2>&1; }

# Fails unless the APK is signed by the expected certificate.
check_cert() {
    local apk="$1" want="$2" got
    got="$("$APKSIGNER" verify --print-certs "$apk" | sed -n 's/^Signer #1 certificate SHA-256 digest: //p')"
    if [ "$got" != "$want" ]; then
        echo "Signing certificate mismatch for $(basename "$apk"): $got" >&2
        exit 1
    fi
}

step "Minimal Launcher"
[ -f "$LAUNCHER_APK" ] || "$ROOT/build.sh"
"${ADB[@]}" install -r "$LAUNCHER_APK"
"${ADB[@]}" shell cmd role add-role-holder android.app.role.HOME "$LAUNCHER_PKG" 0
"${ADB[@]}" shell appops set "$LAUNCHER_PKG" GET_USAGE_STATS allow
# Calendar events, and "Display over other apps" for the lock screen (turned on in
# Launcher settings). The always-on clock becomes the screen saver while charging.
"${ADB[@]}" shell pm grant "$LAUNCHER_PKG" android.permission.READ_CALENDAR || true
"${ADB[@]}" shell appops set "$LAUNCHER_PKG" SYSTEM_ALERT_WINDOW allow
"${ADB[@]}" shell settings put secure screensaver_components "${LAUNCHER_PKG}/.ClockDream"
"${ADB[@]}" shell settings put secure screensaver_enabled 1
"${ADB[@]}" shell settings put secure screensaver_activate_on_sleep 1
echo "Set as Home app; screen time, calendar and always-on clock on."

step "F-Droid"
if installed org.fdroid.fdroid; then
    echo "Already installed."
else
    curl -fsSL -o "$TMP/F-Droid.apk" https://f-droid.org/F-Droid.apk
    check_cert "$TMP/F-Droid.apk" "$FDROID_CERT"
    if command -v gpg >/dev/null; then
        curl -fsSL -o "$TMP/F-Droid.apk.asc" https://f-droid.org/F-Droid.apk.asc
        export GNUPGHOME="$TMP/gnupg"; mkdir -m 700 "$GNUPGHOME"
        gpg -q --keyserver hkps://keys.openpgp.org --recv-keys "$FDROID_PGP_KEY"
        gpg -q --verify "$TMP/F-Droid.apk.asc" "$TMP/F-Droid.apk"
        echo "PGP signature verified."
    fi
    "${ADB[@]}" install "$TMP/F-Droid.apk"
fi

step "FUTO Keyboard"
if installed org.futo.inputmethod.latin; then
    echo "Already installed."
else
    read -r FUTO_URL FUTO_SHA < <(curl -fsSL https://api.github.com/repos/futo-org/android-keyboard/releases/latest |
        python3 -c 'import json,sys
r=json.load(sys.stdin)
a=next(a for a in r["assets"] if a["name"].endswith(".apk"))
print(a["browser_download_url"], (a.get("digest") or "").removeprefix("sha256:"))')
    curl -fsSL -o "$TMP/futo.apk" "$FUTO_URL"
    if [ -n "$FUTO_SHA" ]; then
        echo "$FUTO_SHA  $TMP/futo.apk" | shasum -a 256 -c -
    fi
    check_cert "$TMP/futo.apk" "$FUTO_CERT"
    "${ADB[@]}" install "$TMP/futo.apk"
fi
IME="$("${ADB[@]}" shell ime list -a -s | tr -d '\r' | grep '^org.futo.inputmethod.latin/' | head -1)"
"${ADB[@]}" shell ime enable "$IME" >/dev/null
"${ADB[@]}" shell ime set "$IME" >/dev/null
echo "Default keyboard: $IME"

step "Brave"
if ! installed com.brave.browser; then
    "${ADB[@]}" shell am start -a android.intent.action.VIEW \
        -d "market://details?id=com.brave.browser" >/dev/null
    echo "Tap Install in the Play Store on the device. Waiting up to 5 minutes..."
    for _ in $(seq 1 60); do installed com.brave.browser && break; sleep 5; done
fi
if installed com.brave.browser; then
    "${ADB[@]}" shell cmd role add-role-holder android.app.role.BROWSER com.brave.browser 0
    echo "Default browser: Brave"
else
    echo "Brave was not installed; install it later and pick it under Default apps." >&2
fi

"${ADB[@]}" shell input keyevent KEYCODE_HOME
step "Done"
