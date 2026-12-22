# Connected smoke checks

Run the real instrumentation suite with an unlocked, authorized device and the normal Android Gradle task:

```sh
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.blackwhite.phone.LauncherSmokeTest
```

The project sets `android.injected.androidTest.leaveApksInstalledAfterRun=true` in `gradle.properties` to request APK retention after connected tests and prevent UTP teardown from uninstalling the tested app. Settings-restoration descriptions below refer to each test's cleanup; they do not establish data preservation if the runner uninstalls the app. Runtime installation/data retention needs separate verification in the [validation record](../../../docs/android-validation.md).

`LauncherSmokeTest` launches the real `MainActivity`, asserts readable accessible text and a nonblank grayscale screenshot, recreates the Activity, and checks rendering during per-Activity portrait/landscape requests. The debug application ID is `dev.blackwhite.phone.debug`, separate from the signed production app. No synthetic UI is rendered.

`OnboardingUiTest` checks per-step Not now, persistence across Activity recreation, targeted lost-access recovery and dismissal without granting consent. It renders each real setup composable and captures the Accessibility step with 200% Activity-local text. Native grants and feed consent stay unchanged; original app settings and configuration are restored. Existing page tests explicitly mark setup handled with the currently observed grants, so setup cannot obscure their intended routes. These fixtures never grant native access.

`AccessibilityTutorialTest` uses the packaged recording with Accessibility disconnected. It checks playback, pause, resume, replay and returning to app blocking, feed blocking and Permissions. A monitor intercepts unexpected Accessibility settings requests. The tests verify that watching the example leaves consent and native grants unchanged.

`PermissionRevocationTest` changes real Accessibility, Usage and DND grants only for the debug package on an emulator, refusing existing active Focus/Android modes and existing owned rules. It checks live Focus revocation, off/regrant/release, paused schedule editing, current permission statuses and consent with existing native access, then restores grants/settings and removes its new rule. Run it only on a disposable AVD and select the serial explicitly; no screenshots or audio are captured:

```sh
ANDROID_SERIAL=emulator-5556 ./gradlew :test-target:installDebug :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.blackwhite.phone.PermissionRevocationTest
```

`PermissionLinksTest`, `ContextSheetTest` and the recovery methods in `OnboardingUiTest`, `FocusSwitchUiTest` and `VoiceSearchTest` provide non-capture coverage. Whole OnboardingUiTest/VoiceSearchTest classes also contain screenshot methods; select only non-capture methods when screenshots are disabled.

`LauncherFlowsTest` has six functional cases using only the app and the native `Focus QA target` fixture: search/favorites and duplicate launch identities, independent app controls and an overnight schedule under Detox → Schedules, compact-window pages and explicit opening-pause choices, cancellation with fresh retry delays, a daily-limit override with an opening pause while Usage access is already off, and an unavailable usage recheck after a completed pause. The recheck case changes only the fixture's QA rule while the pause is open; it verifies that the warning is reachable and the completed pause is not repeated. Neither override case changes permissions; run those two cases only when Usage access is already off. Install the controlled fixture and run this class through standard Gradle:

```sh
./gradlew :test-target:installDebug :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.blackwhite.phone.LauncherFlowsTest
```

Flow navigation follows Home → All apps → Settings → Detox → Progress and verifies each destination landmark. Home opens the app drawer through its public Open apps accessibility action. The favorites case checks that Home hides Detox, Progress, Settings and overflow controls, and that app rows launch directly. Exact app identities remain available through accessibility descriptions, and a long press opens contextual app options. An All apps → Settings → Apps round trip retains the search value. Settings → Home screen → Favorites opens the favorites editor; cancelling returns to Settings. All limits, schedules, opening pauses, progress and favorites remain accessible through their explicit feature routes. These source updates have not been run on a device or visually inspected.

Flow tests snapshot and restore QA settings in `finally`, retain the tracked selection, and temporarily neutralize only the fixture's controls. They capture five pages in a real 360 dp Activity window with a temporary app-resource `fontScale=2` and dispatched configuration. The initial owned test window temporarily keeps the screen on; its original flag is restored in finally, and no wake/unlock action is performed. Configuration, display metrics, and Activity window width/gravity are restored; system font size and display resolution are not changed. This checks the app's configuration response, not a global accessibility-settings change. Home cancellation uses an explicit Home intent to our own Activity, leaving the user's actual default launcher alone. Only the fixture is ever opened; its foreground content is synthetic test content, while every launcher capture is the real running UI.

The launcher-flow classes restore favorites, rules, onboarding, and consent in `finally`. The smoke classes also restore their full original setup/settings snapshot. They never change global rotation, choose a default launcher, grant focus/Usage access, clear history, or suppress existing accessibility services. Normal app startup may refresh its own local usage records.

`ProgressRecoveryTest` verifies that a tracked-only app which is no longer installed remains reachable through Progress → Choose apps, is visibly labelled unavailable, and can be removed by clearing its Progress selection. It restores the complete QA settings snapshot, including comparison coverage, and changes no permissions or Home selection.

`WebSearchTest` verifies the installed app does not request INTERNET, local filtering without automatic handoffs, explicit Search web and keyboard submission, Automatic resolution and encoded query preservation. Controlled resolver cases cover missing Google, native-search/browser alternatives, an unavailable selected package and no handlers. The UI test saves a real non-Google app, retains it across recreation, routes an explicit search to that package, restores Automatic and checks that a missing preference retains the draft without sending it elsewhere. External activities are intercepted; no live provider results are opened and installed Google is not disabled. SettingsStoreTest covers persisted, legacy, cleared and invalid search-app preferences. The removed WebSuggestionsTest and parser tests belong to the deleted autocomplete integration.

`VoiceSearchTest` injects a fake VoiceInput engine and microphone-permission registry; no audio is captured, native recognizer started or real permission changed. It checks first-use disclosure before microphone access, refusal/Close/Back, background cancellation, persisted acceptance, retry after permission denial, and swipe-up disclosure, including with microphone access already granted. It covers interim/final text, exact/partial/duplicate matches, default-local unmatched speech, opted-in automatic web search, revocation, cancelled drafts and later edits, lifecycle/focus loss, late callbacks, once-per-opening/recreation and errors. Cancellation is checked with automatic voice web search enabled. `SearchPrivacyTest` walks the real Home settings disclosure, refusal, dismissal, acceptance, recreation and disabling, restoring the original settings afterward. `OnboardingUiTest` checks the Accessibility/local-processing/Home-action disclosure before consent and captures the scrollable permission screens, including enlarged text. Execution evidence and limits are recorded in [Android validation](../../../docs/android-validation.md).

## Home rows and back-button geometry

`FavoritesLayoutTest` measures three installed favorites in a temporary saved order, without opening them. It checks contiguous 48dp-minimum targets, the complete group's vertical center against the full safe Home viewport, clearance below the clock, and matching row bounds/heights in search. It then uses a temporary **360dp-high** Activity window with 200% text and scrolls only the owned launcher to check that the clock and each favorite are fully reachable without activating them. It restores Activity configuration/window state and the complete settings snapshot. No screenshots are captured.

`BackNavigationLayoutTest` compares accessible Back targets across the drawer, Settings, Home settings, Focus switch, switch calibration, Favorites, Hidden apps, Detox and Black & white everything, including returns from editors. Each must remain an enabled, non-checkable button at the safe viewport's top edge, with a 48dp target and 12dp start gutter, respecting RTL. It checks the centered 600dp maximum content frame, 24dp outer gutters, additional 8dp text inset and shared toolbar gap. Plain Settings, Home settings and the first three Focus switch rows must match app-row height without extra vertical gaps. Favorites search shares the app-search alignment; Detox's independent table cells retain 48dp touch targets and leave app rules unchanged. The lock-screen confirmation is dismissed without applying it. This case uses the normal viewport; separate Favorites and Quiet cases cover 360dp-high windows with 200% text. Cleanup restores local settings and checks unchanged audio levels, ringer mode and global DND. It opens no native settings and captures no screenshots. These are source coverage descriptions; execution evidence belongs in the [validation record](../../../docs/android-validation.md).

`DetoxUiTest` runs with the phone's existing permissions, including without Usage access. With local consent temporarily off, daily-limit controls remain visible and announce Permission required. Tapping a cell opens the contextual permission sheet; closing it returns to the table without changing rules or grants. The separate Enable app limits action stays absent, and opening pauses remain available. Controlled snapshots verify today’s usage subtitles, hidden zero-usage subtitles and unavailable data, including a valid overall graph and app total beside another app with incomplete sessions. Tapping an app name fills the usage search; long press opens the shared app menu, dismissed without taking an action. The column headings remain visible across repeated app-list scrolls. The Usage section is absent without its grant, and duplicate setup shortcuts are absent. Settings has none of those Detox controls and exposes Support this project and Privacy and help as enabled actions; Privacy and help exposes Uninstall; when the app is the default Home app, Uninstall first offers Yes, switch launcher only and No, uninstall, and the test closes that choice without invoking either. The test checks those rows without invoking them. The test changes only local setup for inspection; native grants stay unchanged and cleanup restores the complete original settings. No native permission page, app launch or screenshot is used.

`SupportActionsIntentTest` checks the fixed support recipient, public app-name subject, privacy destination, production Play listing and plain-text share payload without private data. Controlled Activity failures verify Play-first routing for **Review on Google Play**, browser fallback for missing/blocked Play, and safe failure when no receiving app can open. A native UI check opens Settings → Support this project, skips any available tips, then intercepts the share-sheet, review listing and email-draft intents. No external app, recipient selection, message or review submission is executed. The original settings are restored.

`SupportHistoryTest` covers the separate one-time review request, automatic follow-ups and the waiting periods. The [Play-hosted card](../../../docs/android-build.md#testing-google-play-reviews) requires a production-package installation from Play. Debug and benchmark packages cannot request it.

`SupportInvitationTest` checks that successful setup goes directly to **Donate?** or, without Play offers, the share action. It checks Back, Not now, recreation, cancellation, multiple goals and saving an opening pause through the app menu. The three connected cases cover Focus, new feed consent and the updated disclosure for people with feed blocking already enabled. They require an emulator with the debug Accessibility service connected, another default launcher and no Do Not Disturb access.

`ShareSelectionReceiverTest` verifies that the Android Sharesheet callback is private and that picking a destination sets a local flag. Dismissal, copying and editing do not mark a share. `OnboardingUiTest.feedDisclosureCanBeDeclinedAndReopenedBeforeExplicitConsent` checks the Accessibility request and privacy explanation, intercepts the GitHub link and verifies that reading the code grants no consent. For the single feed-blocking popup, check cancellation with **Keep blocking** and Back, rejection of a whole-passage paste, typing all 99 words as one continuous passage, explicit confirmation with **Turn off blocking** and re-enabling. Verify that matching letters turn green and incorrect letters appear in red with an underline as you type. Capitalization and punctuation are optional.

`DonationScreenTest` supplies three local offers and checks that each name and price belong to the same accessible button. The setup test checks the open-source explanation, all three amounts, Not now and Back. The Settings test selects an amount, verifies all amounts are disabled during checkout and available again on cancellation, and checks Maybe next time and Back. Neither test opens Google Play. See [testing tips](../../../docs/android-build.md#testing-tips) for store testing.

## Hiding, gestures and clock checks in 1.0.2

`ExtraFeaturesTest` adds two device cases; compilation is not proof that they passed:

```sh
./gradlew :test-target:installDebug :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.blackwhite.phone.ExtraFeaturesTest
```

The first hides one exact fixture component, preserves favorites/rules, recreates, restores it through Settings, checks Settings has no Dark mode switch and a legacy disabled swipe preference, and injects a real upward gesture only inside the owned launcher window. It verifies that the legacy disabled preference still opens focused app search with IME, and checks the equivalent accessible Open apps action. It never unlocks or wakes the device.

The clock case uses the resolved alarm target and real launch checks/pause. Public blocking ActivityMonitors record and intercept the attempted handoff, including a wrong-action fallback, so the user's Clock app is never opened. It checks cancellation, no automatic handoff when ready, and the original SHOW_ALARMS action/component after explicit Open. A missing handler is checked through the own-package native Toast accessibility event; essential recovery apps cannot be paused and that branch is skipped explicitly. Actual Clock UI/delivery still needs separate validation. Both cases restore the QA settings and owned Activity flags, finish their Activities, and remove monitors in finally. No DND, default Home or system permission changes are made. Reports use `extras/`; captures use the shared launcher path.

## Focus and native mode checks (existing test class names retained)

`AccessSettingsUiTest` covers three routes to native Do Not Disturb access: Home's Focus switch, Settings → Home screen → Focus switch → Enabled, and the explicit Allow Do Not Disturb access action. The Home control is a checkable Focus switch with the saved program state and a Focus switch settings long-click action. For each route, the test verifies one outgoing access intent with package/highlight arguments and observes the installed app's enabled native entry fully onscreen without test scrolling. It never clicks a native permission control and checks unchanged access, DND, audio and ringer state. Temporary settings are restored; an existing grant skips the test rather than being revoked. Select `-Pandroid.testInstrumentationRunnerArguments.class=dev.blackwhite.phone.AccessSettingsUiTest`.

Run the nonmutating Home and settings check separately:

```sh
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.blackwhite.phone.QuietModeTest
```

`ChoiceSwipeTest` uses real own-window drags to verify right-swipe Back from a choice dialog and its parent page. A temporary 360dp-high Dialog window with app-local 200% text forces overflow: upward finger drags must move the choices and reveal None without changing selection, then a real tap saves it. It waits for actual Dialog/Activity window focus and restores window size, configuration and preferences; system display settings remain unchanged. `LocalizedInterruptionsNoticeTest` checks Dutch/English strings and observed-state feedback using temporary configuration contexts without changing phone locale or DND. The screenshot-free `LauncherFlowsTest#compactPagesAndOpeningPauseRequireAnExplicitChoice` checks decreasing native progress range, seconds left, zero/Ready and explicit-only opening. `#cancellingOpeningPreservesPauseAndRequiresFreshDelay` checks Cancel opening, Close, Back, outside touch, right swipe, real owned-Dialog focus loss and synthetic-fixture backgrounding, with unchanged rules and a fresh full wait on retry. Those two methods need the data-free test-target fixture. These checks never capture screenshots or toggle native DND. Their execution status belongs in the validation record.

`QuietModeTest` retains its class name and checks Home's Focus switch, the Focus switch settings long-click action, saved edge/height adjustment, Activity recreation and Show on Home screen visibility. It checks a compact **360dp-high** window with 200% text, restores the complete local settings snapshot and compares audio levels, ringer mode, global DND and policy access throughout. It never activates native controls, grants access, opens exception settings, creates a mode or captures screenshots. Its read-only capability/geometry report remains `quiet-mode/capabilities.json`; the old introduction acknowledgment is preserved as a legacy preference.

`FocusSwitchUiTest#configurationPersistsAndTurningOffNeedsNoNativePermission` uses the installed fixture to check action programming, package selection, recreation, picker cancellation and app-only release without granting native access. It restores original settings and verifies unchanged native DND/access. It does not activate or validate Accessibility enforcement.

`GrayscaleNativeTest#releaseLegacyColorModeWithoutChangingOtherControls` is a cleanup-only Android 15+ check requiring existing user-granted policy access. If saved ownership exists, it releases that installation's legacy colors mode and waits for inactive state; it clears only the legacy ownership flag and verifies unchanged other settings, global DND filter and notification policy. It does not create or activate a colors rule. This cleanup changes saved legacy ownership intentionally. Select it explicitly only for that recovery scope:

```sh
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.blackwhite.phone.GrayscaleNativeTest
```

The previous grayscale activation test is superseded; its source or reports cannot establish a current selectable grayscale feature. The earlier voice-only selection passed three voice methods, two then-current web-search methods and legacy cleanup on Samsung SM-S911B / Android 16, with no failures/errors/skips; it predates Google suggestions and speech auto-actions. These passes do not cover the new revision, real speech recognition, broader Focus enforcement or DND delivery. See the [validation record](../../../docs/android-validation.md).

`QuietNativeTest` is a separate, explicitly authorized device integration test. Review its preflight and the read-only capability report before selecting it:

```sh
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.blackwhite.phone.QuietNativeTest
```

`QuietNativeTest` requires existing user-granted DND access and skips before mutation when access is absent. It never adopts a privileged identity for controller calls or mode mutations. Scoped `MANAGE_NOTIFICATIONS` adoption is used only to read all rule configurations and activation states, and is dropped before returning from each read. This distinction matters on Android 15+: privileged identity would bypass the ordinary app's implicit-mode behavior.

The native test skips if an implicit or legacy launcher mode already exists. It checks inactive creation, exact copying of Android's existing notification policy, the native exceptions-link intent, activation and restoration. API 35+ uses the app's implicit mode and observes its activation; older versions use the legacy owned rule. Cleanup deactivates and removes only the newly created mode, restores the original global filter and verifies policy access, the original policy and other readable modes remain unchanged. It opens no native settings screen.

The native report is `quiet-native/controller.json`, containing only app-owned state, safe counts/booleans, filter values, SDK and timings. Other rule names, URIs, contacts, exception policies, notification content and device serials must not be exported. These checks do not establish the user permission flow, native exception-editor interaction or actual caller/notification delivery. Record those separately in the [validation record](../../../docs/android-validation.md).

`InterruptionsUiTest` separately exercises the Home Focus callback with only DND selected: Focus on activates priority DND and checks the saved program; off releases owned DND and unchecks it. It requires real user-granted access, initially allowed interruptions, no existing launcher mode and no pending volume-recovery snapshot. Missing access or pending recovery skips before mutation; incompatible baselines fail before activation. It adopts no shell permissions. Guarded cleanup removes only its new mode and preserves existing readable modes, native exceptions, policy access, settings, audio/ringer and legacy recovery data.

```sh
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.blackwhite.phone.InterruptionsUiTest
```

`VolumeSilenceNativeTest` covers only the retained legacy slider implementation used for recovery. Select it explicitly for an authorized audio-mutation check; it lowers the five real sliders to each stream's minimum, then restores them. It requires the isolated debug app, no existing recovery snapshot and at least one level above minimum. Cleanup uses the controller's route-guarded restoration and verifies the original levels/ringer, DND and policy access. A minimum can be nonzero, so this is not proof of complete silence or the current Focus UI.

`FocusEnforcementTest` is a separate permission-changing integration test. After installing the fixture, run it explicitly on a controlled device:

```sh
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.blackwhite.phone.FocusEnforcementTest
```

It opens Usage access and Accessibility setup from Detox’s daily-limit permission popup through their onboarding explanations. It accepts the real in-app disclosure, changes only the uniquely identified QA app's Usage/Accessibility switches through native Settings, and restores its prior permissions and settings. It checks active-session allowance expiry, an external alias, Recents and a scheduled boundary against real usage records. Other accessibility services and the default Home selection must remain unchanged. It refuses restricted system confirmations. A recovery-only `restoreUsageAccess=false` runner argument restores a known original OFF state after an interrupted QA run; ordinary runs preserve their initial state. Use class filters: an unfiltered `connectedDebugAndroidTest` includes permission-changing focus, Home-role and native DND/legacy-color-cleanup tests, and requires the fixture and explicit authorization for their separate scopes.

`FocusEnforcementTest` also accepts optional runner arguments for short regressions. These modes still complete the real disclosure and native permission setup, then restore QA settings, permissions, other accessibility services, and the original Home component in `finally`.

| Argument | Coverage |
| --- | --- |
| `handoffOnly=true` | An immediately active fixture-only schedule ejects the fixture and leaves its exact explanation visible for at least one continuous second. This checks the asynchronous Home-to-explanation handoff without waiting for a daily limit or future boundary. |
| `recentsOnly=true` | The same immediate block, followed by reopening the fixture's actual Recents task card and checking that protection applies again. It excludes the suggested-app icon. |
| `asDefaultHome=true` | Selects QA as the default Home through the native role request after verifying that the original Home can be restored. Combine with either short mode, or run the full suite in that configuration. |
| `restoreUsageAccess=false` | Recovery only: restore a known original OFF state after an interrupted QA run. Omit this in ordinary runs to preserve the initial permission state. |

For example, check the Home handoff and actual Recents entry while QA holds the Home role:

```sh
./gradlew :test-target:installDebug :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=dev.blackwhite.phone.FocusEnforcementTest \
  -Pandroid.testInstrumentationRunnerArguments.recentsOnly=true \
  -Pandroid.testInstrumentationRunnerArguments.asDefaultHome=true
```

Run the class without short-mode arguments to verify active daily expiry, external alias entry, actual Recents entry, and a future schedule boundary. Short modes are narrower regressions and do not replace that full case. Native selectors support the observed English/Dutch Settings and role controls. The Recents selector is calibrated to the Samsung launcher: the exact fixture label must identify one visible, enabled `com.sec.android.app.launcher:id/taskView` task card advertising a click action. Other OEM Recents interfaces require separate selector calibration; an unsupported interface fails safely instead of choosing another app or a suggested icon. Recents previews and the user's original launcher are never captured. Screenshots show only the QA explanation and verified QA permission details.

`HomeRoleTest` separately tests cancelling the Home request, selecting the uniquely identified QA launcher through the native request, and using Android's real Home action. It first verifies that the original launcher has an unambiguous selectable restoration row, and restores that exact component and QA settings in `finally`. It never captures the original launcher's contents. Run it explicitly on a controlled device:

```sh
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.blackwhite.phone.HomeRoleTest
```

The pre-Quiet 1.0.0 checkpoint was exercised on the Samsung SM-S911B, Android 16/API 36, on 2026-10-19: two smoke methods, four launcher-flow methods, and the missing-tracked-app recovery method passed (7 tests, 0 failures/errors/skips), with twelve monochrome captures. That historical record is under `app/build/qa-history/pre-quiet/`; it does not verify 1.0.1 Quiet. Earlier tablet blocking/role checks concern a previous interface. Current execution status belongs in the [validation record](../../../docs/android-validation.md), rather than being inferred from source or old passes.

The page-wait helper first checks Android's keyguard and interactive state, so a locked or sleeping phone reports that precondition directly rather than a missing-page timeout. It never wakes or unlocks the phone.

The native harness traverses current accessibility nodes: this Compose version does not implement provider text search. On API 34+ it clears the automation cache before lookups. Control state belongs to the owning control rather than its text child; Compose exposes selected non-tab buttons through Android's checked state. Native Settings selectors are bounded to observed English/Dutch controls and refuse unidentified permission switches.

PNG screenshots and JSON metadata are written under `launcher-smoke/` in AGP's `additionalTestOutputDir` when provided; otherwise they remain in the QA app's scoped external files directory. Instrumentation reports each path. Metadata records actual window/crop dimensions, density-independent size, font scale, requested and observed orientation, and palette counts. System bars, cutouts, and a visible IME are excluded from palette analysis. Antialiasing grays and minor channel rounding are allowed; this is a smoke check, not proof of pixel-perfect layout.

Android may ignore Activity orientation requests, particularly on large API 36 windows. Use observed orientation/dimensions to determine actual coverage; passing palette checks alone does not establish that rotation occurred. The launcher opens directly to Home; other saved app state remains visible in captures.

Only a connected report showing the selected tests actually executed is device evidence. A no-source skip, compilation, no-device failure, or empty task is not a device pass. These classes do not validate TalkBack interaction, every layout, blocking, permission changes, process death, performance, or battery use. The separate enforcement/performance classes and [device validation plan](../../../docs/android-validation.md) cover additional work; report their results independently.

The harness uses standard [AndroidX instrumentation](https://developer.android.com/training/testing/instrumented-tests), [ActivityScenario](https://developer.android.com/guide/components/activities/testing), and [UiAutomation screenshots](https://developer.android.com/reference/android/app/UiAutomation). Dependency versions follow the [official AndroidX Test release notes](https://developer.android.com/jetpack/androidx/releases/test).

`AppManagementIntentTest` intercepts the platform helper’s activity starts to check App info, selected-package uninstall, the app-info fallback and denied-action failures. It never opens Android settings or uninstalls an app. `LauncherFlowsTest#appControlsShowTheNameAndAllowSearchingOtherApps` checks readable app-controls search, package-alias deduplication, recreation and searching another app. The existing favorite/search flow also checks that both management actions are accessible in app options.

`LauncherFlowsTest#swipeAppsCanBeChosenCancelledAndStillRequireTheOpeningPause` checks picker cancellation, exact independent targets in all four directions, recreation, and accessible Home actions reaching the existing pause gate. It cancels each opening without starting the fixture app and restores original settings. Host tests cover persistence, legacy defaults, changing one direction and malformed-target recovery.
