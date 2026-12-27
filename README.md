<p align="center"><strong>English</strong> · <a href="README.zh-CN.md">简体中文</a></p>

![ThumbNav on a tablet with a wraparound controller](docs/images/thumbnav-hero.png)

# ThumbNav

**Swipe from wherever your thumb rests.** ThumbNav puts a movable navigation button inside the screen, where you can reach it even when a controller grip covers the edge of your tablet.

[**Download v0.2.1 for Android 16+**](https://github.com/seigann/ThumbNav/releases/download/v0.2.1/ThumbNav-0.2.1-release.apk) · [Release notes and checksums](https://github.com/seigann/ThumbNav/releases/tag/v0.2.1) · [Build from source](#build-from-source)

Tested on a Lenovo Legion Y700 with a G9 controller. The app appears as **小白点** in Android. Its settings are currently in Simplified Chinese.

## Get started

1. Install the [signed APK](https://github.com/seigann/ThumbNav/releases/download/v0.2.1/ThumbNav-0.2.1-release.apk) and open **小白点**.
2. Tap **打开无障碍设置** (Open accessibility settings). Select **小白点** and enable its accessibility service.
3. Return to the app and make sure **显示小白点** (Show button) is on. Hold the button still for half a second, drag it under your thumb and release.

Try it in a photo viewer. Swipe left from the button to go back to the album. Swipe up to go home, or swipe down to find another app.

## Gestures

![Default shortcuts. Swipe left for Back, up for Home, down for app search, or double-tap for Recents.](docs/images/gestures.svg)

Swipes take effect when you lift your finger. Slide back to the starting point to cancel, or change direction before you release. A right swipe is free for your own shortcut.

| Gesture | Default action |
| --- | --- |
| Tap | Open the quick menu |
| Double-tap | Show recent apps |
| Swipe left / up | Back / Home |
| Swipe down | Open the launcher's app search or app list |
| Swipe right | Unassigned |
| Hold for 500 ms, then drag | Move the button |

You can bind each swipe, the double-tap and each menu slot independently to a system action or an installed app. Clear a menu slot to hide it. If you don't need double-tap, clear its binding to open the menu immediately on release.

## A button that fits your grip

![Tap to open the menu, use the pin to change docking, or hold and drag to move the button.](docs/images/menu.svg)

- **Tap the pin** in the top-left of the menu to switch between staying in place and sliding aside. The menu's bottom shortcut opens Quick Settings. Tap × or outside the menu to close it.
- **Landscape** starts pinned. The button fades in place while idle. **Portrait** starts with auto-hide. After 2.4 seconds, the button tucks partly off the nearest side. You can also tuck it against a custom inset.
- **Swipe straight from the tucked button.** It returns to the saved position and accepts the same gesture. Each orientation remembers its own position, margins, pin and edge preference.
- **Adjust the target separately from the artwork.** Make the button easier to hit without making it larger on screen. You can also change idle opacity and haptic feedback.

Add the **小白点** Quick Settings tile to show or hide the button without changing the accessibility setting. On the lock screen the button is display-only.

## Compatibility and privacy

**Android 16 (API 36) or later is required.** On the Y700, swiping down opens Lenovo's native search panel. Tap its search box to show the keyboard. Other launchers may open the app drawer or report that the action is unavailable. The launcher controls search results and their order.

ThumbNav uses Android's accessibility service to draw the button and request system actions. It does not subscribe to accessibility events or request window contents. The app has no internet or usage-access permission. It lists launchable apps for the shortcut picker, stores preferences and selected package names locally, and excludes them from Android backup. [Manifest](app/src/main/AndroidManifest.xml) · [Service configuration](app/src/main/res/xml/thumbnav_accessibility_service.xml)

### If the button disappears after an update

Open **小白点**. If it says **系统已开启小白点，服务尚未连接。**, Android has kept the switch on but the service hasn't connected. In **打开无障碍设置**, switch just **小白点** off and on once. Then check **显示小白点**.

Updates require the same signing certificate. If you have a development build, the public APK may not install over it. Uninstalling clears local settings.

## Build from source

Use JDK 17, Android SDK Platform 36 and Build Tools 36.0.0. Point `JAVA_HOME` and `ANDROID_HOME` at your installations. The project includes the Gradle wrapper.

```sh
./gradlew :app:testDebugUnitTest :app:lintRelease :app:assembleDebug
```

The installable debug build is in `app/build/outputs/apk/debug/app-debug.apk`. Run `./gradlew :app:assembleRelease` to produce an unsigned release APK. The signing key is kept outside the repository.

[Verification checklist](docs/verification.md) · [Report an issue](https://github.com/seigann/ThumbNav/issues/new)
