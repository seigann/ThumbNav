[ThumbNav](../README.md) · [Simplified Chinese](verification.zh-CN.md)

# Verify ThumbNav

## Check the published APK

Download `ThumbNav-0.2.1-release.apk` and `SHA256SUMS` from [release 0.2.1](https://github.com/seigann/ThumbNav/releases/tag/v0.2.1). Save them in the same directory. Run these commands there using Android SDK Build Tools 36.0.0.

```sh
shasum -a 256 -c SHA256SUMS
"$ANDROID_HOME/build-tools/36.0.0/apksigner" verify --verbose --print-certs ThumbNav-0.2.1-release.apk
```

Look for `OK` on the APK line and a successful signature check. Match the **signer certificate** digest below. If either check fails, stop before installing.

| Published build | Expected value |
| --- | --- |
| Application ID | `dev.thumbnav.app` |
| Version and code | `0.2.1` (9) |
| Minimum Android API | 36 |
| APK SHA-256 | `d8cd097713ec18d61309a7d56463eaa61718e56ed14e282f5b330be28f258e45` |
| Signer certificate SHA-256 | `e1820394d47490652e4c42156cde53b194f18467b75b34768105cc0d5495dec0` |

## Check a source build

Use JDK 17, Android SDK Platform 36 and Build Tools 36.0.0. Set `JAVA_HOME` and `ANDROID_HOME`. From the repository root, run the following commands.

```sh
./gradlew :app:testDebugUnitTest :app:lintRelease :app:assembleDebug :app:assembleRelease
./gradlew :app:dependencies --configuration releaseRuntimeClasspath
```

Check the test results, lint report and resolved runtime dependencies. The wrapper produces a debug APK and an **unsigned** release APK in `app/build/outputs/apk/`. The digests above apply only to the signed download. To inspect the matching source, use the [release tag](https://github.com/seigann/ThumbNav/tree/v0.2.1).

## Check language support on main

The 0.2.1 download has a Simplified Chinese interface. For this check, install a build from `main` on a test device with a compatible signing certificate.

1. Choose English in Android’s app language settings for ThumbNav. Check the app label, accessibility description, settings, menu and Quick Settings tile. Check that the bottom menu label fits.
2. Change to Simplified Chinese. Reopen the same screens, including the shortcut picker. Verify that the saved position shows both percentages and that bindings and positions are unchanged.
3. Switch back to the system default. Verify that a device using an unsupported language gets the English fallback.

## Check navigation on a device

Use default bindings unless a row specifies a change. Record the device model, Android version, launcher and what appeared on screen. Omit device IDs, private app lists and search terms from reports.

| Try this | Expected result |
| --- | --- |
| Tap, close the menu, then double-tap. | One tap opens the menu. A double-tap shows Recents without a menu flash. |
| Hold for 300 ms, then lift. Next, start a second tap within 250 ms of the first press and lift after the deadline. | The longer single tap opens the menu on release. The second attempt only triggers Recents. |
| Swipe up, wait one second, slide back to the starting point and lift. Then try changing from left to up. | The first attempt does nothing. The second goes Home once. |
| Swipe down in another app. Compare with the bottom menu shortcut. | On the Y700, a swipe opens native app search. Tap the field to type. The menu requests Quick Settings. Record the actual result on other launchers. |
| Hold, drag a long way on one side, release and tap the new position. Repeat across the screen. | The menu opens at the visible button. No navigation occurs during the move. |
| Toggle the pin in the menu, check settings, then rotate and restart the app. | The menu stays open when pinning. Each orientation keeps its own pin state, position and margins. |
| Unpin and wait 2.4 seconds. Swipe from the tucked button. | The first swipe works and restores the saved operating position. |
| Lock with the menu open, wake the display, then unlock. | The button ignores touches while locked and responds to fresh input after unlock. No pending action fires. |
| Toggle the Quick Settings tile twice. | The button hides and returns with its shortcuts intact. |
