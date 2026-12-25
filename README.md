# Targum

Personal Android app (9+) that draws English translations over Hebrew text on the screen.
Plain Java, no ads. ML Kit (on-device translation) is the only library. Sideload only.

## Build

    ./gradlew installDebug        # needs JDK 17+ and Android SDK 34
    ./gradlew test
    tools/build-offline.sh        # code check without Gradle; its APK lacks the on-device translator

## Translators

- **On-device (ML Kit):** used when no key is saved. Free, about 30 MB download, no image scan.
- **Google Cloud:** used as soon as a key is saved. The two caches are kept apart.

## Google Cloud key

1. Create a project with billing and enable Cloud Translation API and, for image scans, Cloud Vision API.
2. Create an API key and restrict it to those two APIs.
3. Set a daily quota on both APIs. The limits inside the app only count this app's own use.

## Use

- Tap the floating button: translate the screen once. Tap again: clear.
- Hold it: live mode for the current app, image scan, settings.
- Quick Settings tile: starts and stops Targum. Stopped means no button, no translations and no live mode;
  the accessibility permission stays on. Add the tile with the pencil icon in the swipe-down panel.
- Live mode only ever runs in apps where you turned it on.

## Code

| File | Job |
|---|---|
| TranslatorService | Events, scan jobs, floating button, menu |
| TargumTile | Quick Settings button that starts and stops Targum |
| ScreenReader | Hebrew text and positions from accessibility nodes |
| ServiceScreenshot | Screenshot on Android 11+ |
| ProjectionScreenshot, CaptureActivity | Screenshot on Android 9 |
| OverlayView | Fits and draws the labels |
| GoogleClient | Translation v2 and Vision REST calls |
| Store | Cache, monthly counters, settings |
| NumberTemplate | Reuses a translation when only numbers changed |
| OnDevice | ML Kit translator |
| KeyVault | API key encryption with the Android Keystore |

`tools/debug.keystore` has a public password. Replace it before giving the app to anyone else.
It is not in the repository. After a fresh clone, copy it into `tools/` before building; a build signed with a
different key will not install over the app already on the phone.

Image scan is not available on Android 10, which needs a foreground capture service.
