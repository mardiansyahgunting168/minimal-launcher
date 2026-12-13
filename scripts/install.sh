#!/usr/bin/env bash
# Installs dist/MinimalLauncher.apk on a device over adb and makes it the default Home app.
# Usage: scripts/install.sh [device-serial]
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
APK="$ROOT/dist/MinimalLauncher.apk"
PKG="com.local.minimal"

[ -f "$APK" ] || { echo "Run ./build.sh first: $APK not found" >&2; exit 1; }

ADB=(adb)
if [ $# -ge 1 ]; then
    ADB=(adb -s "$1")
elif [ "$(adb devices | awk 'NR>1 && $2=="device"' | wc -l)" -gt 1 ]; then
    echo "Several devices are connected: pass the serial (see 'adb devices')." >&2
    exit 1
fi

"${ADB[@]}" install -r "$APK"
"${ADB[@]}" shell cmd role add-role-holder android.app.role.HOME "$PKG" 0
"${ADB[@]}" shell appops set "$PKG" GET_USAGE_STATS allow
# Calendar events, and "Display over other apps" for the lock screen (turned on in
# Launcher settings). The always-on clock becomes the screen saver while charging.
"${ADB[@]}" shell pm grant "$PKG" android.permission.READ_CALENDAR || true
"${ADB[@]}" shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow
"${ADB[@]}" shell settings put secure screensaver_components "${PKG}/.ClockDream"
"${ADB[@]}" shell settings put secure screensaver_enabled 1
"${ADB[@]}" shell settings put secure screensaver_activate_on_sleep 1
"${ADB[@]}" shell input keyevent KEYCODE_HOME
echo "Installed and set as Home: $PKG"
