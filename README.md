# GWay Android

Native Kotlin and Jetpack Compose client for GWay Remote. Use a trusted HTTPS endpoint. The client encrypts the bearer token with a per-install Android Keystore key.

## Development

From this repository root with Android SDK 35, Java 17 and Gradle 8.10.2, run the same checks as [CI](.github/workflows/ci.yml).

```sh
python3 -m unittest discover -s tests -v
gradle :app:testDebugUnitTest :app:assembleDebugAndroidTest :app:assembleRelease --no-daemon
```

The shell contracts read this checkout directly. Run the separate Compose workflow for emulator coverage.

## Release distribution

[Stable releases](https://github.com/arthexis/gway-android/releases/latest) are approved separately. CI builds an unsigned APK. Merging does not publish it. The [candidate workflow](.github/workflows/android-release-candidate.yml) requires a protected main revision with successful CI and builds without signing keys. Keep signing in the existing isolated service. Verify the approved artifact, signer and published digest against the receipt before declaring delivery complete.

Keep the [legacy bridge](https://github.com/arthexis/gway-remote/releases/tag/android-v0.2.820) available to older installations. See [cutover acceptance](https://github.com/arthexis/gway-remote/issues/1067).

## In-app updates

The app checks the latest stable GitHub Release on launch and from **gear → Check for updates**. Releases must include a signed `gway-remote.apk`, an asset `sha256:` digest supplied by GitHub, and a release-body line `Android-Version-Code: N` (the Android release workflow now writes this line). The app downloads only the fixed repository's HTTPS release APK, limits size to 100 MiB, verifies SHA-256, and hands the APK to Android's system installer using a private FileProvider URI. Android enforces the signing identity and asks the user to confirm installation. On first use, enable **Install unknown apps** for GWay Remote, then tap **Install downloaded update**. A previous APK installed with a different signing key cannot be upgraded in place.

The update mechanism requires a newly published signed release. PR artifacts and debug builds are not update candidates. Version codes must increase for every release; existing releases without metadata are not supported by the update checker.

## Manual LCD and sound controls

The app provides two separate printable ASCII input fields of at most 16 characters each. The server independently enforces both limits and publishes a 30-second event through the existing `gway-lcd-sound` LCD lockfile runner; normal rotation resumes afterward. The mobile API process must run as the same user as the LCD runner and have write access to `~/.local/state/lcd-lockfiles`. The sound selector offers the existing `ok`, `notice`, `attention`, `warning`, `error`, `busy`, and `critical` sounds via the installed `/usr/local/bin/sound` utility. There is no arbitrary shell execution.

## Composable command surface — UI-1 foundation

`OperationRegistry.kt` defines stable IDs, labels, icon identifiers, search keywords, optional backend command bindings and three execution policies: `AUTO_READ`, `EXPLICIT_INPUT` and `CONFIRM`. Only safe, parameterless read operations can execute when a future panel opens. Inputs require explicit Run and potentially disruptive operations require confirmation. UI-1 does not replace the current navigation, change backend contracts or expose Agent Ops issue execution. UI-2 will consume the registry through independent panel state.

## UI-2 panel manager

`OperationPanels.kt` defines immutable, independent panel state (`inputs`, `loading`, `output`, `error`), duplicate-free opening, newest-first placement, close/reorder operations, and palette filtering of unopened operations. Monotonic request revisions reject out-of-order responses even after a panel closes and reopens. Restoring panel IDs never runs commands. `PanelExecution.canRun` enforces UI-1 auto-read, explicit-input, and confirmation policies at the controller boundary. This is intentionally a pure model; UI-3 will connect it to the Compose screen, preserving all current commands until migration parity.

## UI-3 palette rollout

The Android screen now shows independently open, reorderable bordered operation panels above the legacy controls, followed by a compact searchable palette of unopened operations. Opening a safe read-only operation fetches it once; Refresh explicitly fetches again. Closing/reopening rejects earlier asynchronous results via UI-2 request IDs. Parameterized and mutating operations remain in the existing controls until UI-4 moves their inputs and execution with parity tests; opening their new panels **does not** execute them. The existing updater, settings, refresh, CSMS, LCD, sound and benchmark controls remain reachable during this bridge phase.


## Modular navigation — issue #643 (Draft PR #644)

The application launches into **app-owned Home**, showing installed version, update availability and the configured API host. A Material 3 hamburger drawer overlays the selected page, with every registered feature and app settings available as a separate destination.

`CompanionScreen.kt` owns **only** navigation, local settings and selected route. `MainActivity.kt` only installs the Android theme and lifecycle. Screens own their input and results: `BenchmarkModule.kt`, `AppUpdateController.kt`, `ModuleOperationViewModel.kt`, `OperationModulePage.kt` and existing dedicated Deployments, GitHub Health, MCP Access and Odoo Quotations composables. Navigating away closes the operation session and invalidates in-flight responses, instead of displaying or rearranging multiple panels.

`OperationPalette.kt`, `OperationPanelHost`, `PanelChrome` and their multipanel presentation host have been retired. Internal `OperationPanelState` and `OperationViewModel` remain as compatibility/test models only, **not** referenced by the new runtime screen. `OperationRequests` and `ExecutionPolicy` remain the sole allowlisted backend dispatch policy; a module selection never adds backend command authority. Notification operations still require explicit input, while only allowlisted safe reads can load on entry.

`ModuleRegistry` contains the installed native modules. The strictly bounded destination model supports future static HTTPS links and package-specific Android App Links without handing GWay's bearer or any request arguments to third-party applications. Dashboard and Porsche customer modules are not connected in this increment.

Validation gates: backend CI, Android JVM and instrumentation test compilation, Compose emulator testing where runner hardware permits, and physical acceptance **on an APK built from this exact HEAD** before merge or production APK publication. Successful PR APK builds are not themselves release or device acceptance.

## Package layout (Android modular shell, #643)

Kotlin source is grouped by responsibility rather than a flat activity-oriented package:

- `ui/shell`: navigation, drawer and Home/Settings/Update page chrome; no backend dispatch.
- `ui/components`: shared responsive page layout, section headings, progress and error/notice widgets.
- `features/operations`: System, CSMS, Notifications and AgentOps pages and their isolated controller.
- `features/benchmark`, `features/deployments`, `features/githubhealth`, `features/odoo`, `features/mcp`, `features/updates`: independent feature entrypoints.
- Root package: shared contracts, existing allowlisted requests, common API/secret-store clients and legacy unit-test compatibility. Moving a UI file does not enlarge its command policy.

New module pages should use the shared `ModulePage`, `ModuleHeader`, `ModuleLoading` and `ModuleNotice` composables, avoid redundant nested scrolling, preserve native Back behavior and keep all sensitive data within its owning module. The top app bar is the global module name; module header is the local page heading or explanatory context.
