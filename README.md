# Minimal Launcher

A calm Android home screen for phones and tablets, made to help you use your phone
less: the date, a large clock, a calendar, how much you have used your phone today or
this week, and a few pinned apps on black. Swipe up and the
keyboard is already open: type a few letters and press Enter to start an app.

No ads, no tracking, no network access, no dependencies. About 30 KB.

<p align="center">
  <img src="docs/screenshots/home.png" width="240" alt="Home screen with clock, screen time and pinned apps">
  <img src="docs/screenshots/screen-time-week.png" width="240" alt="Screen time for the last seven days">
  <img src="docs/screenshots/drawer-search.png" width="240" alt="App list with the keyboard open">
</p>
<p align="center">
  <img src="docs/screenshots/calendar.png" width="240" alt="Month calendar sheet">
  <img src="docs/screenshots/settings.png" width="240" alt="Launcher settings sheet">
  <img src="docs/screenshots/app-menu.png" width="240" alt="Long-press menu of an app">
</p>
<p align="center">
  <img src="docs/screenshots/tablet-landscape.png" width="496" alt="Tablet in landscape: clock and screen time left, apps right">
</p>

## Features

- **Home screen**: date, clock, calendar, screen time and up to 8 pinned apps.
- **Screen time, per day or per week**: switch between *Day* and *Week* on Home.
  The total is rated *Balanced* (under 2h a day), *Moderate* (2–4h) or *High* (4h+).
  The three most used apps are listed; an app used 1h+ a day is tagged **Heavy**,
  2h+ **Addictive**, so habit-forming apps stand out. Tap for every app.
- **Calendar**: this week on phones, the whole month on tablets. Tap it for a month
  view you can page through, with a shortcut to your calendar app.
- **App list**: swipe up for every app A–Z. The search field is focused and the
  keyboard opens at once; Enter starts the first match. Scrolling hides the keyboard.
- **Icons**: the apps' own colours in a uniform circle, or flat white glyphs.
- **Phones and tablets**: phones stay in portrait. Tablets rotate, keep text to a
  readable width, and in landscape put the clock and screen time beside the apps.
- **Essential apps**: shows whether Brave, F-Droid and FUTO Keyboard are installed and
  opens them, or their official download page.

| Action | Result |
| --- | --- |
| Swipe up / tap *Swipe up for apps* | App list with the keyboard open |
| Type + Enter | Start the first matching app |
| Swipe down on Home | Notifications |
| Swipe sideways | Nothing: only a tap opens an app |
| Tap the calendar | Month view |
| Tap *Day* / *Week* | Screen time for today or the last 7 days |
| Tap the clock | Clock app |
| Long-press the clock | Launcher settings |
| Tap screen time | Use of every app in the chosen period |
| Long-press an app | Add to / remove from Home, App info, Uninstall |

**Launcher settings**: icon style, screen time period, essential apps, screen time
access, default home app, about. Menus open as one consistent bottom sheet.

## Set up a device

With one phone or tablet connected over adb:

```bash
./build.sh
scripts/setup-device.sh            # or: scripts/setup-device.sh <serial>
```

`setup-device.sh`:

1. installs Minimal Launcher, makes it the Home app and grants it usage access for
   screen time;
2. downloads and installs **F-Droid** (signing certificate and PGP signature checked)
   and **FUTO Keyboard** (latest GitHub release; checksum and signing certificate
   checked), and makes FUTO the default keyboard;
3. opens **Brave** in the Play Store, waits while you tap *Install*, then makes it the
   default browser. Brave does not publish stable APKs outside app stores.

Apps that are already installed are left alone. Android does not let an app install
other apps silently, so this runs from a computer over adb rather than from the
launcher itself.

To install only the launcher: `scripts/install.sh [serial]`. Without adb, install
`dist/MinimalLauncher.apk`, choose **Minimal** under *Settings → Apps → Default apps →
Home app*, and allow it under *Settings → Usage access* for screen time.

On some Xiaomi/HyperOS builds, full-screen gestures are only offered with the system
launcher; with any other launcher the three navigation buttons are used.

## Build

Requirements: JDK 17 and the Android SDK with `build-tools;35.0.0` and
`platforms;android-34`. Gradle is not used.

```bash
./build.sh                # writes dist/MinimalLauncher.apk
```

`build.sh` runs `aapt2`, `javac`, `d8`, `zipalign` and `apksigner` directly. It finds
the SDK through `ANDROID_HOME` (default `~/Library/Android/sdk`); set
`BUILD_TOOLS_VERSION` or `PLATFORM` to use other installed versions.

### Signing

The APK is signed with the first of these that is available:

1. `KEYSTORE_PATH`, `KEYSTORE_PASSWORD` and `KEY_ALIAS` environment variables;
2. `release.keystore` and `keystore.properties` in the repository root;
3. a debug key generated in `build/`.

`keystore.properties` holds two lines:

```properties
storePassword=…
keyAlias=…
```

Both files are ignored by git. Android only installs an update signed with the same
key as the installed copy, so keep the release key safe.

## How screen time is measured

`ScreenTime.java` reads the system's usage events since midnight, the same source as
Digital Wellbeing. An app counts as in use from the moment one of its activities
resumes until all of them have paused or the screen turns off. Only apps that appear
in the app list are counted; the launcher itself is not. The week view adds up today
and the six days before it; the average next to today's total covers the previous
seven days that have any use.

This needs the *Usage access* special permission, which the setup script grants and
the Home screen asks for when it is missing. The data never leaves the device.

## Project layout

```
app/
  AndroidManifest.xml
  res/drawable/ic_launcher.xml        app icon (vector)
  src/com/local/minimal/
    MainActivity.java                 home screen, app list, gestures, settings
    ScreenTime.java                   usage events -> per-app time per day and week
    CalendarView.java                 week row and month grid
    Sheet.java                        the bottom sheet every menu uses
    Ui.java                           shared colours, type and sizes
    IconRenderer.java                 coloured and black-and-white icons
    Essentials.java                   Brave, F-Droid, FUTO Keyboard: status and links
build.sh                              build and sign without Gradle
scripts/install.sh                    install the launcher over adb
scripts/setup-device.sh               launcher + essential apps + defaults over adb
.github/workflows/build.yml           CI build; APK attached to v* tag releases
```

## Continuous integration

Every push and pull request builds the APK and uploads it as a workflow artifact.
Pushing a tag such as `v1.3.0` also publishes a GitHub release with the APK. To sign
CI builds with the release key, add these repository secrets:

| Secret | Value |
| --- | --- |
| `KEYSTORE_BASE64` | `base64 -i release.keystore` |
| `KEYSTORE_PASSWORD` | the keystore password |
| `KEY_ALIAS` | the key alias |

Without them CI signs with a throwaway debug key.

## Privacy

Permissions: `EXPAND_STATUS_BAR` to open notifications, and `PACKAGE_USAGE_STATS`
(granted by you) for screen time. No internet permission; nothing is collected or
sent. Pinned apps and settings live in the app's private storage.

## License

[MIT](LICENSE). Made by Mardiansyah Gunting.
