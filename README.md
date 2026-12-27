**English** · [Simplified Chinese](README.zh-CN.md)

![ThumbNav on a tablet with a wraparound controller](docs/images/thumbnav-hero.png)

# ThumbNav

**Navigate from where your thumb rests.** When a controller grip covers the edge of your tablet, put ThumbNav just inside it. Go back, switch apps or search for a game without changing your grip.

[**Download 0.2.1 for Android 16+**](https://github.com/seigann/ThumbNav/releases/download/v0.2.1/ThumbNav-0.2.1-release.apk) · [Verify the APK](docs/verification.md) · [Build from source](#build-from-source)

**Language support**

The published **0.2.1 APK** uses Simplified Chinese. The [Chinese setup guide](README.zh-CN.md) shows the exact labels. Builds from **main** follow the Android language setting and support English and Simplified Chinese.

## Try it in a minute

1. Install the APK and open ThumbNav. Use the accessibility settings button in the first section to enable the service for this app.
2. Return to the app and turn on the first switch to show the floating button. Hold it still for half a second, then drag it under your thumb.
3. Open a photo. Swipe left from the button to return to the album. Swipe up to go home or double-tap to switch apps.

## Gestures

![Swipe left for Back, up for Home, down for app search, or double-tap for Recents.](docs/images/gestures.svg)

| From the button | Default action |
| --- | --- |
| Tap | Open the quick menu |
| Double-tap | Show recent apps |
| Swipe left | Go back |
| Swipe up | Go home |
| Swipe down | Open the launcher’s app search or app list |
| Swipe right | Unassigned |
| Hold for 500 ms, then drag | Move the button |

**Changed your mind?** Slide back to your starting point before lifting your finger to cancel. You can also change direction in one gesture. Only the final swipe takes effect.

Choose shortcuts independently for each swipe, double-tap and menu slot. Pick a system action, open an installed app or leave a shortcut empty. Clearing double-tap makes a single tap open the menu immediately on release.

## Fit the button to your grip

![The menu pin keeps the button in place. A long press lets you drag it.](docs/images/menu.svg)

**Playing in landscape.** The button stays where you put it and fades while idle. Tap it to open the menu. The bottom shortcut opens Quick Settings. Tap the pin to change how the button rests, or tap the center cross or outside the menu to close it.

**Reading in portrait.** After 2.4 seconds the button slides partway off the nearest side. Swipe directly from the visible part to use it. You can also set an inset so it stays fully on screen. Each orientation remembers its own position, margins, pin and edge preference.

**Fine adjustments.** Enlarge the touch target without changing the button size. Adjust idle opacity and haptics in advanced settings. Add the Quick Settings tile to hide or show the button. While the device is locked the button cannot accept input.

## Launcher support and privacy

ThumbNav requires Android 16 (API 36) or later. On a Lenovo Legion Y700 with a G9 controller, a down swipe opened Lenovo’s app search. Tap the search field to show the keyboard. Other launchers may show the app drawer or decline the request. The launcher controls results and ranking.

The accessibility service draws the overlay and requests system actions. It does not subscribe to accessibility events or read window contents. ThumbNav lists launchable apps for shortcut selection. Preferences and chosen package names stay on your device and are excluded from backup. The app has no internet or usage-access permission.

[Android manifest](app/src/main/AndroidManifest.xml) · [Accessibility configuration](app/src/main/res/xml/thumbnav_accessibility_service.xml)

## Troubleshooting

- **No button after an update?** Check the service status in the app. If the switch is on but the service is waiting to connect, turn only this service off and back on once in Android accessibility settings. Check that the in-app display switch is on.
- **Android rejected an update?** The installed app and the update need matching signatures. Development builds may use a different certificate. Uninstalling erases your preferences.

## Build from source

Install JDK 17, Android SDK Platform 36 and Build Tools 36.0.0. Set `JAVA_HOME` and `ANDROID_HOME` and run the wrapper from the project root.

```sh
./gradlew :app:testDebugUnitTest :app:lintRelease :app:assembleDebug
```

The debug APK is at `app/build/outputs/apk/debug/app-debug.apk`. For the source of the published APK, use the [v0.2.1 tag](https://github.com/seigann/ThumbNav/tree/v0.2.1).

[Build and device checks](docs/verification.md) · [Development guidelines](AGENTS.md) · [Report an issue](https://github.com/seigann/ThumbNav/issues/new)
