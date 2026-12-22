# Android build and validation

## Toolchain

- JDK 17, Android SDK platform 36, Android Build Tools 36.0.0.
- Gradle 8.13, Android Gradle Plugin 8.12.0, Kotlin and Compose compiler 2.1.20.
- Compose 1.9.3, Activity 1.11.0, Lifecycle 2.9.4.
- Android 10 (API 29) or newer; target API 36. Phones, tablets, portrait and landscape are supported by the same app.

The wrapper distribution and wrapper JAR match the published [Gradle checksums](https://gradle.org/release-checksums/). The project does not need a backend, cloud credentials, Internet permission, ad SDK, or analytics service.

`app/src/main/assets/third-party-notices.txt` preserves runtime library licenses and attributions and is packaged in every APK and App Bundle. Update its module/version index and notices when changing dependencies. Test-only JUnit/JSON and build tools are not application dependencies.

The app source uses MPL 2.0. All Android variants include proprietary Google Play libraries for optional tips and in-app reviews. There is no separate build without Google libraries. Review 2.0.2, its Kotlin extensions and Core Common 2.0.4 use the [Play Core SDK terms](https://developer.android.com/guide/playcore/license). Billing also brings Play services, datatransport and Firebase encoder modules. The app manifest removes `INTERNET`, and `WebSearchTest` checks that it stays absent. `ACCESS_NETWORK_STATE` and `com.android.vending.BILLING` remain.

Set `ANDROID_HOME` to your SDK directory, or create an ignored `local.properties` with `sdk.dir=/absolute/path/to/Android/Sdk`. Open the repository root in Android Studio, or run from that directory:

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

The QA APK is `app/build/outputs/apk/debug/app-debug.apk`. The test reports are in `app/build/reports/tests/testDebugUnitTest/` and the lint report is `app/build/reports/lint-results-debug.html`.

## Testing Google Play reviews

The [native review card](https://developer.android.com/guide/playcore/in-app-review) is automatic. Only the production package installed by Google Play can request it. Wait at least seven local calendar days after the setup invitation and the most recent Support visit. Then complete a normal task outside setup. End Focus on Home, change and save a nonempty Favorites list, or save a new or changed enabled schedule. Stay on Home or Detox for a few seconds. Navigating away, starting another task or leaving the app should prevent a late card.

The app reserves one request per local installation before asking Play. It presents no preliminary question and never follows a failed or suppressed request with a store redirect. Play decides whether to display the card. The [completion callback](https://developer.android.com/guide/playcore/in-app-review/kotlin-java) reveals neither display nor submission. A previous feedback email or listing handoff suppresses the automatic request. A request skips the feedback step in later automatic Support visits and restarts the Support cooldown.

For the actual card use [Google’s internal track procedure](https://developer.android.com/guide/playcore/in-app-review/test) with an eligible primary tester account. No public release is needed. A debug or sideloaded APK cannot exercise that path. The explicit **Settings → Support this project → Feedback → Review on Google Play** link opens the listing immediately in all builds, even if the native quota was reached.

## Testing tips

In Play Console, open Black&White Phone → Monetize with Play → Products → One-time products. Each tip has one active, backward-compatible **Buy** option named `buy`. Checkout allows one tip at a time. The app reads names and local prices from Play.

| Product ID | Store name | Euro price |
| --- | --- | ---: |
| `tip_small` | Small tip | €1.00 |
| `tip_medium` | Medium tip | €5.00 |
| `tip_large` | Large tip | €10.00 |

When changing prices, check the final amount in each euro market. Play’s bulk conversion can change even euro prices through tax adjustments and rounding. Other currencies use Play’s regional conversions.

Use a [license tester](https://developer.android.com/google/play/billing/test/setup) and a build with package `dev.blackwhite.phone`, for example from the internal test track. The regular debug and benchmark builds have package suffixes and cannot fetch this catalog. `DonationScreenTest` uses test offers to exercise the page without opening checkout.

On first run, successfully configure a goal and finish any remaining goals. Check that **Donate?** shows the project description and local prices directly. Choose Not now and verify that setup ends without a share or review prompt. Reopen the app and check that **Donate?** stays closed.

Open Settings → Support this project. Check the names and local prices in ascending order. Cancel once, then use [Google Play test payment methods](https://developer.android.com/google/play/billing/test) to check approval, decline and pending payment. Verify the approved tip shows Thank you and the same amount can be selected again. A pending tip must not show Thank you. If it completes while the app is closed, reopening the app should finish the purchase even if Support stays closed.

## Publisher release

```sh
./gradlew :app:testReleaseUnitTest :app:lintRelease :app:assembleRelease :app:bundleRelease
```

Release builds enable R8 code optimization and resource shrinking. Without publisher signing settings, the release APK and app bundle remain unsigned. A debug signature is never used as the publisher signature.

For signing, keep the publisher keystore outside this repository and provide these environment variables privately before running the release command:

- `BWP_SIGNING_STORE_FILE`: absolute path to the keystore.
- `BWP_SIGNING_STORE_PASSWORD`: keystore password.
- `BWP_SIGNING_KEY_ALIAS`: upload key alias.
- `BWP_SIGNING_KEY_PASSWORD`: upload key password.

All four are required when a signing store is supplied. Do not commit a keystore, passwords, or populated signing configuration. Enroll in Google Play App Signing and protect/back up the upload key. The bundle is written to `app/build/outputs/bundle/release/app-release.aab`; retain the matching `app/build/outputs/mapping/release/mapping.txt` for release crash diagnosis.

For this workspace, a local upload identity was bootstrapped under ignored `.release/`, using an encrypted keystore and private file permissions, because this session can only write inside the workspace or temporary storage. It is separate from the debug identity. Keep that directory private and back up the upload identity and credentials securely outside the repository before public submission. The public certificate under `docs/release/` contains no private key. Signing a candidate does not replace store approval or device testing.

Publisher accounts, actual support/privacy URLs, and Google Play approval of the Accessibility use remain publication requirements. Source and a successful build alone are not store approval or device validation.

### Native crash symbols

Release builds request `ndk.debugSymbolLevel = "FULL"`, so AGP includes available native debug metadata in future App Bundles. This is separate from the R8 mapping for Kotlin/Java, which is already embedded in the retained version-code-3 bundle. See [Android's native-symbol guidance](https://developer.android.com/build/include-native-symbols).

The current native dependency, `androidx.graphics:graphics-path:1.0.1`, ships `libandroidx.graphics.path.so` already stripped for all four ABIs. The original cached AAR contains neither a full symbol table nor DWARF debug information; its native binaries match the retained release AAB byte-for-byte. Enabling symbol extraction cannot reconstruct that missing information, so Play's missing-native-symbols warning can remain. Symbolicating this library requires matching unstripped binaries or symbols from its provider; the Kotlin/Java mapping cannot supply them. Symbol files must match the exact native library build in the submitted bundle.

## Signed 1.0.3 candidate — 28 October 2026

Version 1.0.3/code 4 is available in [releases/candidates/1.0.3](../releases/candidates/1.0.3/README.md), including its signed APK, uploadable AAB, exact R8 mapping, public certificate, hashes and raw verification reports. The build used the existing private signing environment; APK and AAB signatures match the prior release identity. All 191 release unit tests passed with zero failures/errors/skips. Release lint passed with zero errors and 21 warnings. All 88 AAB content entries, the embedded mapping, production version/package, nondebuggable APK, absence of INTERNET permission and APK alignment for 16 KB pages were verified.

The signed APK was installed on Samsung SM-S911B / Android 16. Android confirms version 1.0.3/code 4 and a successful cold launch. No runtime permissions or Home role were changed during verification. Full device acceptance against this optimized release and Play Console publication remain outside this build; recent scoped debug-device checks are recorded in [Android validation](android-validation.md). The upstream native-symbol limitation above still applies. Older release artifacts remain preserved.

## Signed 1.0.2 candidate — 19 October 2026

Version 1.0.2/code 3 adds exact-component app hiding, optional swipe-up search, Phone/Camera favorite setup and clock-to-Alarms routing while retaining Quiet and the full focus scope. The [raw release JUnit reports](../releases/candidates/1.0.2/verification/junit-release/) confirm 75 tests with zero failures, errors or skips. [Release lint](../releases/candidates/1.0.2/verification/lint-results-release.xml) reports zero errors, 21 warnings and one informational hint.

The normal signed Gradle run passed R8/resource shrinking, APK/App Bundle creation and Android test APK compilation. Artifact verification confirms the manifest/version, bundle structure, APK/native-library 16 KB alignment, matching R8 mapping and notices for all 54 runtime dependencies. The same 59 source files have fingerprint `6760163aed0f68cad9258150dc7b632f5202bd5db78505b11a992df87a78bc15`. The APK verifies with Signature Scheme v2 against the expected [public certificate](../releases/candidates/1.0.2/upload-certificate.pem). Random-access `JarFile` verification confirmed all 81 App Bundle content entries are signed by that same certificate. The [JAR verifier output](../releases/candidates/1.0.2/verification/bundle-signature.txt) retains warnings for the self-signed chain, missing trusted timestamp, ignored POSIX attributes and late-manifest `JarInputStream` behavior; those warnings remain distinct from the successful content-signature check.

| Signed 1.0.2 candidate | Bytes | SHA-256 |
| --- | ---: | --- |
| [APK](../releases/candidates/1.0.2/black-white-phone-1.0.2.apk) | 2,244,845 | `080da5c32b4019599249f5d3fbe9a1efc6474d18670f34d413f75b02bc073448` |
| [App Bundle](../releases/candidates/1.0.2/black-white-phone-1.0.2.aab) | 3,016,798 | `62718b4c987a4a04968d442c3deb4b1099eff3c129462dde1939a16731d05a1d` |

Retain the matching [mapping](../releases/candidates/1.0.2/mapping.txt) and [verification](../releases/candidates/1.0.2/verification/). Eleven current UI methods are compiled: two smoke, five launcher-flow, one Progress recovery, one Quiet UI and two extra-feature methods. The new launcher-flow regression covers an opening pause followed by unavailable usage data. Compilation is not execution: no current device run or installation occurred, and gesture/keyboard/native-shortcut/focus/performance acceptance remains open. The stable `releases/` checkpoint remains 1.0.0; this candidate is stored separately.

## Quiet integration

Focus → Quiet mode can expose an optional Quiet on/off control on Home; Settings also reaches it through Focus. This display preference defaults to off and does not activate DND or grant access. Explicit setup can create one disabled, app-owned Android mode; the Home control subsequently activates or disables only that mode. No activation state is saved as an app preference, and no background service, polling, contact permission or notification-listener access is added. The new `ACCESS_NOTIFICATION_POLICY` declaration requires a separate user grant in Android's Do Not Disturb access settings; it does not read notification content.

The switch follows the owned mode when its state is known: active is checked; missing, disabled or inactive is unchecked even when another mode keeps global DND on. Without access the Home control leads to setup. When owned activation is unknown, Home offers a status row leading to Quiet settings rather than treating combined DND as our mode's activation. Quiet settings provides explicit Turn Quiet on/off actions. Actual global DND remains a separate observation.

In the current source, Home shows a clock/date header and a single scrolling list of personally ordered app names without app icons. Short windows move the smaller clock and optional Quiet control into the scroll; taller windows keep them outside it. All apps is the only footer navigation action. Its search drawer puts the toolbar, search field and text results in one scrolling list, so the heading can scroll away with a keyboard, short window or large text. The toolbar provides Edit/Done and Settings. Visiting Settings preserves the search and Edit mode; returning Home resets the All apps session. Edit reveals Arrange favorites and changes app rows to contextual options. Settings → Home screen also offers Favorites, while Settings → Focus leads to Progress and Quiet mode. Back follows the actual route used to open a section or editor. Small decisions use bottom sheets; substantial editors preserve the underlying page state. Larger type, generous spacing, rounded primary actions and softly filled fields establish hierarchy; sections and tertiary actions remain unframed. These are source behaviors, with current device and large-text validation gates pending; no rendered inspection or screenshot capture is claimed.

Allowed apps and callers are configured through Android's native exception screens. There is no in-app arbitrary app/phone-number whitelist: public caller policies offer anyone, contacts, starred contacts or nobody, while another app's notification-channel bypass settings remain under system/user control. Native People/Apps choices vary by device. See [caller audiences](https://developer.android.com/reference/android/service/notification/ZenPolicy.Builder), [notification-channel ownership](https://developer.android.com/reference/android/app/NotificationChannel#setBypassDnd(boolean)) and [Android's native exception controls](https://support.google.com/android/answer/9069335).

- Android 10–14 (API 29–34): the rule's unset policy follows the shared Android DND exceptions; configuration opens public `ACTION_ZEN_MODE_PRIORITY_SETTINGS`. Missing and disabled rules remain identifiable, but an enabled rule's activation is unknown because the public state-query API is unavailable. Disabling still disables the owned rule, and actual global DND is read separately.
- API 35+ with user-managed modes: configuration opens the exact owned mode with `ACTION_AUTOMATIC_ZEN_RULE_SETTINGS` and `EXTRA_AUTOMATIC_ZEN_RULE_ID`. This mode has its own policy; global DND exception edits are not promised to update it. Native policy edits are preserved.
- API 35+ without that native mode editor: the fallback is labeled Android DND settings. It does not promise those settings edit this app's mode or inherit live into it.

The API 35+ native-management capability and intent are documented by [NotificationManager](https://developer.android.com/reference/android/app/NotificationManager#areAutomaticZenRulesUserManaged()) and [Settings](https://developer.android.com/reference/android/provider/Settings#ACTION_AUTOMATIC_ZEN_RULE_SETTINGS). The policy distinction follows the platform implementations for [Android 14](https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/android14-release/services/core/java/com/android/server/notification/ZenModeHelper.java) and [Android 15](https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/android15-release/services/core/java/com/android/server/notification/ZenModeHelper.java).

Quiet Off cannot switch off another active DND mode. Android combines active restrictions, and system/user changes can override a rule. Command acceptance and observed state are separate: the UI reads actual global DND and owned-rule state where available, rather than assuming a requested change has completed. Legacy explicit On completes the owned condition's false/true cycle to clear a native manual-off snooze. No other mode or global policy is modified. See [Android 15 scoped DND behavior](https://developer.android.com/about/versions/15/behavior-changes-15#dnd-changes) and [rule-state updates](https://developer.android.com/reference/android/app/NotificationManager#setAutomaticZenRuleState(java.lang.String,%20android.service.notification.Condition)).

The 16 focused controller JVM tests pass, including unavailable access, mid-action revocation, independent global/owned switch state, lagging observations, disabled setup, concurrent reuse, preserving other modes and legacy snooze recovery. A historical 1.0.1 [native controller test](../app/build/qa-history/pre-extras/candidate-1.0.1/verification/device-quiet-native/) passed on the API 36 phone under a temporary, scoped instrumentation permission: the owned mode went from disabled to active and back to disabled, its created rule was removed, the original rule count/global DND baseline were restored, adopted identity was dropped and the original DND-access setting stayed off. This does not test native consent, exception selection, incoming calls or caller delivery.

## Historical signed 1.0.1 candidate

The signed 1.0.1 candidate, version code 2, passed all 65 release JVM tests with zero failures, errors or skips. Its release lint had zero errors, 19 warnings and one informational hint; its Android test APK compiled. APK/bundle signatures, bundle structure, R8 mapping, native-library 16 KB alignment and packaged dependency notices were verified against the same 57-file source fingerprint, `8e13ed4e2db5a6a2616020f11e61be9a1edcf9baa66bca86a3f20107ee427e72`. The [archived 1.0.1 verification](../app/build/qa-history/pre-extras/candidate-1.0.1/verification/verification.json) records these historical checks; this is not the current source fingerprint.

| Archived 1.0.1 candidate | Bytes | SHA-256 |
| --- | ---: | --- |
| [Signed APK](../app/build/qa-history/pre-extras/candidate-1.0.1/artifacts/app-release.apk) | 2,211,977 | `6840f63a2eb1adbe2eb27c9b7601e4658985ad6af768d9f305da2dcbabb9a276` |
| [Signed App Bundle](../app/build/qa-history/pre-extras/candidate-1.0.1/artifacts/app-release.aab) | 2,978,051 | `430e0978cfaad1a9b1dcb11f6bc4f2983fe09b35f3ccdf7bee9dce920f86244e` |

The signed candidate was successfully installed on the SM-S911B phone before it disconnected. Its eight-method UI suite was blocked by the locked device; the later cleanup attempt failed because no device was connected. Reconnect USB and unlock the phone to run the UI checks and remove the three remaining QA/test/fixture packages. No current UI or final cleanup pass is claimed; the [archived cleanup record](../app/build/qa-history/pre-extras/candidate-1.0.1/verification/device-cleanup.json) preserves that unresolved status. Native rule cleanup and DND restoration had already passed before disconnection. The temporary signing payload was removed; the private key and credentials remain private and require secure backup.

The public `releases/` files and proof remain the unchanged 1.0.0 checkpoint below. The signed 1.0.2 candidate is separate; current device and store-release gates remain open.

## Verified 1.0.0 checkpoint

The 1.0.0 checkpoint introduced the quiet interface redesign: Home contains time, date, favorite names, All apps and Settings. App management appears in Edit mode; Focus, Progress, permission setup and advanced controls are reached through Settings and contextual disclosures. The full app-limit, schedule, opening-pause and usage-summary feature scope remains available. There is no persistent navigation bar or dashboard on Home.

That source passed all 45 JVM tests and debug lint with zero errors, nine warnings and one informational hint. Seven connected methods passed on the Samsung SM-S911B phone, Android 16 / API 36, with zero failures, errors or skips. They covered startup/recreation, both appearances and orientation requests, compact pages and deliberate opening pauses, search/favorites/duplicate component identities, app and overnight-schedule validation, the missing-Usage-access opening flow, and editing/removing an unavailable tracking-only app. The [1.0.0 phone UI reports and scoped captures](../releases/verification/device-launcher/) include 12 monochrome PNG/JSON pairs; app content has zero colored pixels, allowing text antialiasing gray and excluding system bars/cutouts and the IME.

The 1.0.0 candidate passed the normal Gradle release tasks above with the configured Google/Maven repositories: all 45 release JVM tests passed, and official release lint reported zero errors, 17 warnings and one informational hint. R8/resource shrinking, signed APK/App Bundle assembly and production installation on the SM-S911B phone passed. Its [release export](../releases/README.md) contains the 2,179,133-byte APK, matching 2,940,653-byte App Bundle, R8 mapping, hashes, source fingerprint and verification from that canonical run. The [manifest](../releases/release-manifest.json) records those artifact identities and checks.

For this session's private local identity, a temporary signing-only Gradle init script read a permission-restricted JSON file under `.release/` and assigned the publisher signing configuration. It changed no source, repository, dependency, task implementation, or device command. The temporary signing payload was removed after verification; the private keystore and credentials still require secure publisher backup. The APK and bundle must be assembled together with the same signing configuration and R8 mapping. Normal publisher builds use the four environment variables above instead.

APK signature/alignment checks, bundle validation, native-library 16 KB alignment and matching R8 mapping checks passed. Both artifacts match the public upload certificate, and all 54 runtime dependencies are covered by the packaged notices. Random-access `JarFile` verification confirmed all 82 bundle content entries were signed. The retained JAR verifier output also reports a self-signed chain, no trusted timestamp, ignored POSIX attributes and a late-manifest `JarInputStream` warning. Those warnings do not replace the separate content-signature verification and are not evidence of Google Play approval.

Gradle is the supported build, install and connected-test path in this workspace. Its resolved runtime graph drives the packaged third-party notices. The standard runner has reached both the Samsung SM-X200 / Android 14 tablet and SM-S911B / Android 16 phone; standalone sandboxed ADB is not required.

Private historical tablet records passed the native Home-role case and full focus enforcement with Samsung Home and with QA as actual default Home. Both focus runs exercised active daily expiry, external alias entry, the actual Recents task card, a future schedule boundary, exact permission/settings/Home restoration and strict test-owned Activity destruction. These records predate the interface redesign. Enforcement service and domain logic are unchanged, but the redesigned native setup/recovery routes have not been rerun on the phone: its Home selection and system permissions have deliberately remained unchanged.

The 1.0.0 optimized phone observations used a nondebuggable `.benchmark` package with release R8/resource shrinking, with Usage access and focus protection off and the phone USB-powered. Each navigation run made 25 measured destination visits through 40 actual route transitions after warmup:

| Observation | Actual result |
| --- | --- |
| [Accessibility-click navigation](../releases/verification/device-performance/warm-navigation/performance-smoke/warm-navigation.json) | 507 frames; p95 30.036 ms; 29 frames at or beyond their reported deadline. |
| [Touchscreen navigation](../releases/verification/device-performance/warm-navigation-touch/performance-smoke/warm-navigation.json) | 548 frames; p95 24.628 ms, maximum 54.494 ms; 43 frames at or beyond their reported deadline. |
| [Stopped app, existing native Home visible](../releases/verification/device-performance/stopped-activity-cpu/performance-smoke/stopped-activity-cpu.json) | 52 ms process CPU over 120,002 ms wall time, equivalent to 0.0433% of one core; the screen was interactive before and after. |

The CPU harness leaves the normal Home usable instead of displaying AndroidX Test's blank helper Activity. These are instrumented observations, not a performance SLA, finished smoothness acceptance, battery-drain measurement or protection-overhead comparison. Deadline misses remain visible in the actual samples. Older measurements belong to the preceding interface and remain private historical evidence. Read the [validation record](android-validation.md) for conditions and remaining coverage; TalkBack and broader phone/manufacturer focus behavior still require validation.

## Attached tablet and launcher recovery

With the tablet unlocked and authorized, install QA using standard Gradle:

```sh
./gradlew :app:installDebug
```

Open the QA app from the tablet's app list. The debug build uses `dev.blackwhite.phone.debug`; it can coexist with production without replacing its settings or signature. The public 1.0.0 checkpoint is `releases/black-white-phone-1.0.0.apk`; the archived 1.0.1 candidate is linked above for historical identification. The signed 1.0.2 candidate is linked above and has not been installed on a device. All production versions use package `dev.blackwhite.phone`. A publisher-configured source build can be installed with `./gradlew :app:installRelease`. Choosing the default Home happens through Android's native role prompt after the user requests it.

To switch back, open Android Settings → Apps → Default apps → Home app and select the previous launcher. The app's Home recovery action also opens the native chooser.

Test the same APK on the attached tablet in portrait and landscape and on a phone-size device or emulator. A tablet passing a layout check does not establish phone compatibility. Check system text scaling up to 200%, TalkBack, keyboard focus, safe-area insets, gesture navigation, and light/dark appearance. Controls must stay reachable without truncating app names or hiding recovery actions.

For automated phone UI checks, install the data-free fixture. It contains no services, user data or network access. The following 11-method suite is compiled but unrun for 1.0.2. It includes Quiet visibility/persistence, hiding/search/shortcut regressions, the pause-to-unavailable-data regression and read-only DND capabilities; it leaves native permissions, actual DND mode and the default Home unchanged:

```sh
./gradlew :test-target:installDebug
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.blackwhite.phone.LauncherSmokeTest,dev.blackwhite.phone.LauncherFlowsTest,dev.blackwhite.phone.ProgressRecoveryTest,dev.blackwhite.phone.QuietModeTest,dev.blackwhite.phone.ExtraFeaturesTest
```

Run native permission/Home tests only on a controlled, unlocked test device where those temporary changes are intended. Do not include them in the daily-use phone UI suite:

```sh
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.blackwhite.phone.HomeRoleTest
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.blackwhite.phone.FocusEnforcementTest
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.blackwhite.phone.FocusEnforcementTest -Pandroid.testInstrumentationRunnerArguments.asDefaultHome=true
```

Run the optimized warm-navigation observation separately:

```sh
./gradlew -Pbwp.testBuildType=benchmark :app:connectedBenchmarkAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.blackwhite.phone.PerformanceSmokeTest#warmNavigationFrameDurations
```

Run the classes sequentially. QA tests preserve their initial app settings. The focus class accepts the real disclosure, changes only that QA app's Usage/Accessibility permissions through identified native UI, and restores them. Home-role tests verify that the original launcher can be restored before selecting QA, then restore the exact original Home component. Other accessibility services remain unchanged. Native cleanup finishes only test-owned Activities and waits for their actual destruction; it does not fake lifecycle callbacks or change another app's state. Restricted system confirmations are not bypassed. English/Dutch native controls and Samsung's actual Recents task card were calibrated on the tablet; other OEM selectors require separate validation.

The optimized benchmark variant is separately identified as `.benchmark`, inherits release optimization, is nondebuggable, and is signed with the QA key. Its instrumentation-only entry-point retention rules are documented in `app/src/androidTest/PERFORMANCE.md`; it is not the byte-identical publisher artifact.

See `app/src/androidTest/README.md` for short focus regression arguments and `app/src/androidTest/PERFORMANCE.md` for exact measurement scope and generated PNG/JSON locations. The separate two-minute CPU observation leaves the normal Home usable, stops only the benchmark Activity and changes no native permission or Home selection. It belongs in an intentional measurement session, not routine daily-phone interaction testing. Instrumentation keeps the process alive, and process CPU is not energy or battery percent per hour.

At the 1.0.0 checkpoint, standard AGP tasks removed all five temporary phone packages: QA, its test APK, fixture, benchmark and its test APK; the signed production app was retained. Tests did not choose or change its Home selection or native Usage/Accessibility permissions. The serial-free [cleanup record](../releases/verification/device-cleanup.json) records that result. The later 1.0.1 cleanup failed after device disconnection, and that unresolved status carries forward; final QA cleanup is not yet claimed. The tablet is disconnected: its earlier production build remains installed, and remaining inactive QA/fixture packages require removal when reconnected; the prior tests restored its original Home and focus permissions. Remove only temporary application and instrumentation packages through standard AGP tasks:

```sh
./gradlew :app:uninstallDebugAndroidTest :app:uninstallDebug :test-target:uninstallDebug
./gradlew -Pbwp.testBuildType=benchmark :app:uninstallBenchmarkAndroidTest :app:uninstallBenchmark
```

These package IDs are separate from production; do not clear or uninstall the signed production app during test cleanup. CPU milliseconds are not a battery percentage or energy measurement.

For focus validation, grant optional Usage access and then explicitly consent to the Accessibility disclosure before enabling its service. Test foreground time limits, an already-open app reaching its limit, weekday/overnight schedules, overlapping restrictions, restart, clock/time-zone changes, screen locking, revoked permissions, and attempts through notifications/Recents. Calling, Settings, other launchers, and this app's control screens must remain available.

Measure release-build startup, scrolling, paused/background CPU, and battery behavior with Android Studio Profiler or Perfetto. Check enforcement while the display is off and after manufacturer battery management intervenes. Do not claim a battery drain rate or reliable blocking on a manufacturer until it has been measured on that hardware.
