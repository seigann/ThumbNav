# Working on ThumbNav

ThumbNav is a single-module Android app for navigating without reaching a screen edge. Start with the [user guide](README.md) and the [verification checklist](docs/verification.md).

## Find the right layer

Kotlin sources live in `app/src/main/java/dev/thumbnav/app/`. Tests mirror that package under `app/src/test/java/`.

- `gesture/GestureTracker.kt` handles timing, cancellation and mutually exclusive outcomes. `DockingLayout.kt` computes screen positions. Keep both independent of Android and test them with explicit times and coordinates.
- `platform/OverlayController.kt` connects touch events, timers and system actions. `BallWindowLayout.kt` and `OverlayWindows.kt` place the drawing and input windows. `OverlayWakeRecovery.kt` handles screen transitions.
- `model/Prefs.kt` defines defaults. `platform/PrefsStore.kt` persists choices and migrates old keys. Keep identifiers stable across languages and preserve explicit empty bindings.
- `ui/` contains the Compose button, menu and settings. `platform/SystemActions.kt` invokes Android actions. The launcher owns app search and ranking.

## Preserve the interaction

A touch commits at most one action. Start the 250 ms double-tap window on the first press. Commit swipes on release. A 500 ms stationary hold starts a move. Discard pending input when the interaction is cancelled, the screen rotates or the device locks.

Keep the drawing and touch windows aligned after dragging, tucking and rotation. Save the operating position separately from the tucked position. Lock-screen artwork must remain non-interactive. Keep the menu’s bottom shortcut independent of the down swipe.

## Language and documentation

- Write commit subjects and bodies, pull requests, repository metadata and release notes in English. Use concise, imperative commit subjects. Keep each commit focused on one change.
- Keep English as the default for guides. Put Simplified Chinese in the matching `.zh-CN.md` file and link the two versions. Update both when behavior changes. Identify differences between source builds and published APKs.
- Chinese is welcome in source and tests. Put user-facing text, including accessibility labels, in `app/src/main/res/values/strings.xml` and `app/src/main/res/values-b+zh+Hans/strings.xml`. Keep keys and positional arguments in sync. Use `stringResource` in Compose and `getString` in Android components.

## Verify changes

Use JDK 17, SDK Platform 36 and Build Tools 36.0.0. Use the checked-in wrapper and stable, pinned dependencies.

```sh
./gradlew :app:testDebugUnitTest :app:lintRelease :app:assembleDebug :app:assembleRelease
git diff --check
```

Add a regression test for changed behavior. Check related device scenarios in the verification guide. Report automated results and device observations separately. A successful system action request alone cannot establish which panel the launcher displayed.

## Protect users and release history

- Keep preferences local. Preserve the narrow launcher query and the accessibility service’s lack of window-content access and event subscriptions. Check the merged manifest for unexpected permissions.
- Exclude personal email addresses, device identifiers, logs, local paths, credentials, signing material and built APKs from Git. Review every outgoing commit, including deleted files and author and committer metadata. Use a GitHub no-reply address for public work.
- Preserve the development history. Keep experiments off the release branch. Push only reviewed refs. Keep released tags and signed assets intact. Publish a new release only when requested.
