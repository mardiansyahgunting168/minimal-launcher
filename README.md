# Minimal Launcher

A small, distraction-free Android home screen: a clock, the date and a few
pinned apps on black. Swipe up and the keyboard is already open: type a few
letters and press Enter to start an app.

No ads, no tracking, no network access, no dependencies. About 25 KB.

<p align="center">
  <img src="docs/screenshots/home-color.png" width="240" alt="Home screen with coloured icons">
  <img src="docs/screenshots/drawer-search.png" width="240" alt="App list with the keyboard open">
  <img src="docs/screenshots/home-mono.png" width="240" alt="Home screen with black-and-white icons">
</p>

## Features

- **Home screen**: large clock, date, and up to 8 pinned apps.
- **App list**: swipe up for every app A–Z. The search field is focused and the
  keyboard opens at once; Enter starts the first match. Scrolling hides the keyboard.
- **Two icon styles**: the apps' own colours in a uniform circle, or flat white
  glyphs in a thin ring. Long-press the clock to switch.
- **Gestures**: swipe up for apps, swipe down for notifications, swipe down at
  the top of the list (or press Back) to close it.
- **App menu**: long-press any app to pin or unpin it, open App info, or uninstall.
- Updates itself when apps are installed, updated or removed.

| Action | Result |
| --- | --- |
| Swipe up / tap the hint | Open the app list with the keyboard |
| Type + Enter | Start the first matching app |
| Swipe down on Home | Open notifications |
| Tap the clock | Open the Clock app |
| Long-press the clock | Choose the icon style |
| Long-press an app | Pin to Home, App info, Uninstall |

## Requirements

- Android 8.0 (API 26) or newer. Monochrome icons use the themed-icon layer on
  Android 13+ and fall back to an outline built from the icon on older versions.
- To build: JDK 17 and the Android SDK command-line tools with
  `build-tools;35.0.0` and `platforms;android-34`. Gradle is not needed.

## Build

```bash
./build.sh                # writes dist/MinimalLauncher.apk
```

`build.sh` runs `aapt2`, `javac`, `d8`, `zipalign` and `apksigner` directly. It
finds the SDK through `ANDROID_HOME` (default `~/Library/Android/sdk`); override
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

Both files are ignored by git. Android only installs an update signed with the
same key as the installed copy, so keep the release key safe.

## Install

```bash
scripts/install.sh            # one device connected
scripts/install.sh <serial>   # pick a device from `adb devices`
```

The script installs the APK and makes it the default Home app. To do it by hand,
install the APK and choose **Minimal** under
*Settings → Apps → Default apps → Home app*.

On some Xiaomi/HyperOS builds, full-screen gesture navigation is only offered with
the system launcher; with a third-party launcher the three navigation buttons are used.

## Project layout

```
app/
  AndroidManifest.xml
  res/drawable/ic_launcher.xml        app icon (vector)
  src/com/local/minimal/
    MainActivity.java                 home screen, app list, gestures, pins
    IconRenderer.java                 coloured and black-and-white icons
build.sh                              build and sign without Gradle
scripts/install.sh                    install over adb and set as Home
.github/workflows/build.yml           CI build; APK attached to v* tag releases
```

## Continuous integration

Every push and pull request builds the APK and uploads it as a workflow artifact.
Pushing a tag such as `v1.2.0` also publishes a GitHub release with the APK.
To sign CI builds with the release key, add these repository secrets:

| Secret | Value |
| --- | --- |
| `KEYSTORE_BASE64` | `base64 -i release.keystore` |
| `KEYSTORE_PASSWORD` | the keystore password |
| `KEY_ALIAS` | the key alias |

Without them CI signs with a throwaway debug key.

## Privacy

The launcher requests a single permission, `EXPAND_STATUS_BAR`, to open the
notification shade. It has no internet permission and collects nothing. Pinned
apps and the icon style are stored in the app's private preferences.

## License

[MIT](LICENSE)
