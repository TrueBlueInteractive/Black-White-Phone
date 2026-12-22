# Android validation and performance

## Native Google Play reviews — 21 December 2026

The working tree adds the [Google Play in-app review flow](android-build.md#testing-google-play-reviews) after the 1.0.13 submission below. Debug and instrumentation APKs compiled. All 223 debug unit tests passed. Four new tests cover incomplete setup, calendar boundaries, exclusion after a feedback handoff, the one-time reservation across recreation, the Support cooldown and cleanup. Debug lint reported 0 errors and 19 warnings.

The merged debug manifest and the packaged debug APK inspected with `aapt2 dump permissions` both omit `android.permission.INTERNET`. The Play dialog wrapper is non-exported. The runtime notices list 78 binary dependencies. The unsigned optimized release APK built with all 223 release unit tests passing, zero lint errors and 19 warnings. R8 needed a rule specific to the missing NoNullnessRewrite parameter annotation in Play Review KTX. The optimized APK also omits INTERNET. No review was submitted and no new release was uploaded. An [eligible internal test install](https://developer.android.com/guide/playcore/in-app-review/test) is still needed for the real card.

## Android 1.0.13 (16) Accessibility demo — 21 December 2026

Recorded the [Play demonstration](release/accessibility-declaration.md#what-the-recording-shows) on a Galaxy S23 (SM-S911B, Android 17). An isolated install used `dev.blackwhite.phone.review` and a service label ending in “(demo)”. Its `classes.dex` and the signed release APK’s `classes.dex` had the same SHA-256 digest, `598d104c99c58b91ff79e7a5424eeda37cd2949c0cc25cf98561a371e6a40742`. Package identity and Play offer availability differ.

With the original service paused, the demo service returned YouTube 21.50.522 from Shorts to YouTube Home and blocked a Calculator launch under Focus. The recording includes declining and reopening the feed disclosure, the Android grant, dismissing setup Support, cancelling the typing popup and revoking the service in Android. The demo did not exercise a multi-day Support redirect, a real payment or other feed apps.

Removed the demo package and device recordings, restored YouTube to disabled and verified the original Accessibility service was bound again. The existing app data and launcher were preserved. The captioned MP4 and checksum are retained locally under `releases/candidates/1.0.13/review/`.

## Feed blocking confirmation popup — 21 December 2026

All 219 debug unit tests passed, including eight checks for the continuous passage, per-letter feedback, corrections and bulk edits. The targeted Android 16 test passed twice after the test was updated to wait for the popup before sending Back and to check a real replacement keystroke. It verified cancellation, Find, Resume, the completed passage, explicit confirmation and re-enabling.

On a 360 × 800 dp emulator with the keyboard open, matching letters appeared green and the deliberate typo appeared red and underlined in both the reference and the draft. Find selected the typo after it scrolled off screen. Resume returned to the end of the draft. After all 99 words matched, Keep blocking left the saved switch on. The S23 installation and production bundle predate this change.

## Feed permission page — 21 December 2026

The Android debug build passed 215 unit tests and five targeted Android 16 emulator tests. The checks covered the GitHub destination without granting consent, decline and recovery, tutorial playback, typed confirmation, queued goals, and new and existing feed consent with Accessibility connected. The test intercepted the GitHub intent. It did not load the website.

At 360 × 800 dp the full disclosure fit above both actions at default text size. At 135% text size the body scrolled independently and both actions stayed visible. The previously signed 1.0.12 bundle and the S23 test installation predate this change.

## Android 1.0.12 (14) follow-ups on blocked feeds only — 20 December 2026

Only a recognized feed block can trigger a follow-up after the updated disclosure is accepted. Production still requires three active days within a week after the setup invitation. A follow-up or manual Support visit starts a five-day pause and requires three fresh active days. Returning Home neither opens Support nor counts as activity.

All 215 production unit tests passed in both debug and release. Release lint reported 14 warnings and no errors. Bundletool validated the signed AAB. All 140 signed entries matched the upload certificate. The embedded mapping, APK and AAB compiled code, tutorial, permissions and absence of the device-specific timing were verified. AAB SHA-256 is `0cb37a4b45923f92aa3b48543695994b4cbeee67e9428673ec18363db2dc8811`.

The Android 16 emulator timed out starting the first instrumentation run under memory pressure. All 13 tests passed on rerun, including the three typed passages, cancellation, tutorial and support actions. Two additional tests with Accessibility connected passed on the separate device test build. They covered fresh consent and renewed consent with existing feed protection.

Both builds stayed on Home across repeated returns even with an eligible follow-up. An offline test activity simulated a viewer and an ordinary page. Only the viewer triggered the redirect. Completed actions were skipped. Earlier consent and fully completed flows kept normal blocking. The separate device build opened Support on the third recognized attempt, with ordinary blocking on attempts one, two and four. A unit test checked its 72-hour boundary. The installed test APK hash matched on the S23 and the first onboarding question was visible.

Live social feeds and Play payments were not exercised. Update the [Accessibility declaration and demonstration](release/accessibility-declaration.md) before submitting to Play.

## Android 1.0.11 (13) support follow-ups and feed confirmation — 20 December 2026

All 215 unit tests passed in both debug and release, including all eight combinations of completed support actions, date windows, recovery of delayed purchases, earlier consent and typing validation. Release lint reported zero errors and 14 warnings. Bundletool validated the signed AAB. All 140 signed content entries matched the upload certificate. The embedded R8 mapping matched the archive and the APK and AAB had identical compiled code. The receiver for the Android share chooser is private. The manifest contains neither notification nor Internet permission. AAB SHA-256 is `52b9aa6a0c5556e86114c73034cf6a4c04a04f45235e3a84544b04471d60721c`.

On the disposable Android 16 emulator, 13 instrumentation checks passed without Accessibility and three passed with the service connected. They covered the consent and typing flow, including cancellation, bulk paste rejection, all three passages and re-enabling, chooser callbacks, setup goals, support actions, donation rows and tutorial playback.

The follow-up checks used simulated days and local completion flags. A temporary offline activity exposed a matching viewer ID or an ordinary screen. The ordinary screen stayed open. A matching viewer led a donor directly to sharing, or to feedback after sharing. The next match exited normally. Earlier consent and fully completed support steps kept normal blocking. As default Home, the launcher offered just sharing when that was the remaining step and returned to Home normally on the next visit. The emulator's previous launcher and Accessibility settings were restored.

No real social feed, live Play payment, public review, email or social post was used. The changed Accessibility use still needs an updated [declaration and demonstration](release/accessibility-declaration.md) for Play review.

## Android 1.0.10 (12) production bundle — 20 December 2026

The signed AAB includes the **Donate?** heading, the single sentence about helping people scroll less, all three tip IDs and the Accessibility tutorial. The compiled Android code matches the revised 1.0.9 APK installed on the Galaxy S23. The 1.0.10 APK differs from that APK only in the manifest version name and code among the packaged files.

All 201 release unit tests passed. Release lint reported zero errors and 14 warnings. Bundletool validated the AAB, all 140 signed content entries matched the upload certificate and the embedded R8 mapping matched the archived file. The AAB SHA-256 is `79d52024c9b4cb866e2abf060b1fc809914a6b06951cfdea4c7b5e8dc0ffc0a1`. No Play upload or live purchase was performed.

## Android 1.0.9 (11) and the Donate page — 20 December 2026

Setup now goes directly to Donate after at least one successful goal and all selected goals have been attempted. Back and Not now end the prompt. Settings → Support this project retains the share and review steps.

All 201 unit tests passed in both debug and release. Seventeen instrumentation checks passed on a disposable Android 16 emulator. They covered all four setup goals, cancellation, recreation, the goal queue, the two donation entry points, external support actions, Internet permission and tutorial playback. The Focus and feed checks ran with the debug Accessibility service connected. The emulator’s original Accessibility settings were restored. The donation checks used local €1, €5 and €10 offers. A live Play purchase was not tested.

On a fresh installation of the signed APK without prices, saving the first favorite led directly to the project description and share action. Not now opened the Home swipe guide without a review prompt.

Release lint reported zero errors and 14 warnings. Bundletool validated the AAB and all 140 signed content entries matched the upload certificate. The embedded R8 mapping matched the archive. The signed APK and AAB both contain the same 669,071-byte Accessibility tutorial and the new open-source project description. The AAB SHA-256 is `000cc95edd6daf50911a141fdf0e225960594c9448895959efc612dbdf2b493c`.

## Android 1.0.8 (10) and the Accessibility tutorial — 20 December 2026

The app includes an eight-second, silent Samsung example prepared from the supplied recording. The edit removes other installed app names, highlights the three controls and leaves Android’s request visible. The same 669,071-byte video is present in the signed APK and AAB.

All 201 debug and release unit tests passed. Eight checks passed on a disposable Android 16 emulator, covering the recording, consent, recovery, permission links, setup goals and the absence of Internet access. Both playback tests also passed in landscape. The signed app played the tutorial from the feed disclosure. An in-place installation of the final signed APK retained setup, played the tutorial from Settings → Permissions and returned there with Done. These checks did not enable Accessibility.

Release lint reported zero errors and 14 warnings. Bundletool validated the AAB, all 140 entries matched the upload certificate and the embedded R8 mapping matched the archive. The AAB SHA-256 is `ac20584db71cb247fc37e4988433a8e6a0ab9ad6b45db027af2b456fedfb2928`.

## Android 1.0.7 (9) and optional tips — 20 December 2026

All 201 tests passed in both debug and release. `TipCheckoutTest` covers duplicate taps, cancellation, launch failure, pending and completed payments, overlapping Play callbacks, retry after failed consumption and ignoring unrelated purchases. `SettingsStoreTest` checks that the invitation flag survives a restart and older settings load without it.

Twelve checks passed on a fresh Android 16 emulator using the debug and test APKs with AndroidJUnitRunner. Four `SupportInvitationTest` cases covered saving or cancelling favorites, accepting or dismissing the invitation, recreation, multiple goals and setting an opening pause through the app menu. Three `OnboardingUiTest` cases checked first run, skipping permissions, going back and completing the goal queue. `DonationScreenTest` exercised three sample offers, selection, the disabled state during checkout, cancellation, skip and Back. The three `SupportActionsIntentTest` cases checked support navigation and intercepted external actions. `WebSearchTest.launcherCannotMakeAutocompleteNetworkRequests` confirmed that the installed app still lacks Internet permission.

Two additional `SupportInvitationTest` cases passed with the emulator’s debug Accessibility service connected, bringing the total to 14. The invitation waited for active Focus blocking and for feed consent. After dismissing it for feed blocking, setting up favorites did not show it again. The emulator’s original Accessibility settings were restored.

Release lint reported 14 warnings and no errors. Bundletool validated the signed bundle. All 139 entries matched the upload certificate. The embedded mapping matched the archived R8 mapping. The manifest targets API 36, includes Play Billing and omits Internet permission. The archive contains the three tip IDs and the confirmation for each goal. The AAB SHA-256 is `78083a0262103d664ae16aee1bdb1478d68646cd644d89fcac05f249eec08383`.

Play Console listed one active purchase option each for `tip_small`, `tip_medium` and `tip_large` after activation. Before saving, all 33 EUR rows for each product were checked against €1, €5 and €10 respectively. The emulator used local fixtures and intercepted intents. The [Play license tester checks](android-build.md#testing-tips) for in-app prices, payment and repurchase remain open.

## Permission recovery and signed 1.0.4 — 29 October 2026

Settings → More → Permissions opens a dedicated page with live Android grant/connection states and five direct settings links. Back restores Settings with More expanded. Saved schedules stay visible, editable and switchable while access is unavailable, showing paused status and app-blocking setup. Accessibility recovery preserves saved consent and distinguishes missing access from a disconnected service. Existing connected access uses I agree · Continue when app-blocking consent is still needed, without reopening Android settings. Microphone denial, a revoked-access exception or the recognizer's permission error opens Open app permissions / Keep typing, preserves the draft and waits for another explicit voice tap after settings.

Feed blocking uses the full-page permission layout with separate consent and consistent recovery even with remembered consent. Its saved enabled choice remains visible and can be switched off without restoring access. Completed onboarding no longer replaces the current page after permission loss. Focus exposes unavailable controls, remains switchable off, and retains pending native ownership until release succeeds after regrant. Configuring app blocks also offers recovery for an allowed-but-disconnected service.

The app-menu regression reproduced content moving through 8 vertical positions on the API 36 emulator and 11 on Samsung SM-S911B while the keyboard closed. Removing keyboard padding from the shared contextual sheet keeps its content at one position. Editable forms retain their keyboard handling; favorites selection logic is unchanged.

All **191 release unit tests** pass. Release lint has **zero errors and 21 warnings**. **25 distinct non-capture instrumentation checks** pass on the API 36 emulator across the scoped runs, including the four initially failing recovery regressions, voice cancellation/denial/retry, first-run and contextual setup, feed consent, Focus, navigation/layout and menu stability. The same final build passes **six targeted checks on Samsung SM-S911B / Android 16**: current Permissions links/statuses, paused schedule editing, reconnect copy, microphone recovery, Focus recovery and menu placement.

`PermissionRevocationTest` uses real Android Accessibility, Usage and DND grants on an isolated read-only AVD. It enables Focus, revokes native access while the app is running, turns Focus off, regrants access, releases retained ownership, verifies current permission rows and paused schedules, and enables/releases Focus again. It also checks explicit app-blocking consent with already-connected native access. The test restores grants, service selections and QA preferences and removes its new owned mode. It is guarded to the debug package on an emulator with no existing active Focus/Android mode or app-owned rule. Physical-phone permission grants were not changed. Harness corrections included the schedule's actual Save schedule label, waiting for drawer focus after Back, installing the existing QA fixture and letting Android own the global Accessibility-enabled flag.

The final signed **1.0.4/code 5** APK/AAB uses the existing publisher certificate. APK signing, 16 KB ZIP alignment, production package/version, nondebuggable status, absence of INTERNET permission, runtime notices, all 88 AAB signed content entries and the matching embedded R8 mapping were verified. The signed APK was installed over the existing production app and cold-launched on both Samsung SM-S911B and the emulator. A further optimized-release smoke on the emulator passes first-run skipping, Home-to-Apps navigation, the Permissions page/status rows, Back/Schedules and declineable feed setup. Artifacts, hashes, certificate, reports and the initial/final test evidence are retained in [the 1.0.4 candidate](../releases/candidates/1.0.4/README.md); `app/release/app-release.aab` matches that bundle.

No screenshots or audio recordings were taken. Actual microphone revocation/provider behavior, OEM-wide native revocation coverage, full visual/TalkBack/large-text acceptance and a complete optimized-release behavior/performance suite remain unverified. AndroidX native libraries ship stripped, so their missing native symbols cannot be produced; the Kotlin/Java R8 mapping is retained. Existing design-sidecar drift remains unmodified. No Play upload or publication was performed.

## Direct permission-management links — 29 October 2026

Settings → More → Permissions now provides direct links to Android Accessibility, Usage access, Do Not Disturb access, this app's App info page for Microphone permissions, and default Home settings. All links remain available without previously granted access. They use the existing guarded native helpers, bypass permission onboarding and never record consent or change settings themselves. The expandable group and rows reuse the current settings components; no design tokens changed.

`PermissionLinksTest` passed on Samsung SM-S911B / Android 16: one case verifies all five handoffs in both appearances, enabled/clickable controls, 48dp target bounds, correct app/service targeting, resolvable native destinations, unchanged preferences/consent and unchanged Usage/Accessibility/DND/Home access. Native launches were intercepted, so no permission was granted or revoked and the Android pages themselves were not visually inspected. Screenshots remain disabled at the user's request. Independent finish review and documentation comparison returned **ship at source/semantics scope**; existing design-sidecar drift remains unmodified.

`:app:lintRelease :app:assembleRelease :app:bundleRelease` passed; lint has zero errors and 21 existing warnings. The signed APK verifies against the publisher certificate, was installed over the production app and cold-launched successfully. Version remains 1.0.3/code 4; APK SHA-256 is `361c5e39361faedbf535a077045c5b55809e1c0707bb85eadec863db2caca99d`. The temporary debug installation was removed with data retained. Domain tests were not rerun for this UI-only addition. Actual permission revocation, OEM-specific settings presentation and full visual acceptance remain outside this check.

## Accessibility setup and Home return — 29 October 2026

Enabling **Block selected apps**, or saving a nonempty Focus selection while consent or Android Accessibility access is missing, now opens the existing disclosure immediately. Declining preserves the configuration without activating Focus or granting access; the activation guard remains in place. The blocking explanation's **Return home** action now opens Android's selected launcher. Disclosure text distinguishes that launcher from Black&White's block explanation. Feed consent now includes **Not now** and explicitly explains local identifier processing without transmission. No feed-detection rule or toast behavior changed.

The Focus configuration regression failed on the old code because the disclosure did not appear. The final connected run passed **8 tests**, with zero failures/errors/skips, on Samsung SM-S911B / Android 16: both FocusSwitchUiTest cases, all four AppManagementIntentTest cases, and OnboardingUiTest's `initialSetupCanBeSkippedWithoutGrantingConsent` and `feedDisclosureCanBeDeclinedAndReopenedBeforeExplicitConsent`. The shared Home action opened the selected Samsung launcher without changing that selection. Consent checks restored app settings and changed no Android permission grants; the feed test intercepted its native-settings handoff. No screenshots were taken.

All **191 release unit tests** passed. `:app:lintRelease :app:assembleRelease :app:bundleRelease` passed; release lint reports zero errors and 21 existing warnings. The APK verifies against the existing publisher certificate. The current `app/build/outputs/apk/release/app-release.apk` has SHA-256 `7aa8da120adeb4de5573bd73bc87643676f4d2a8652c9838daa2f9735ca87cd4` and retains version 1.0.3/code 4. It was installed on the phone and cold-launched successfully. The archived 28 October candidate was not replaced. Temporary debug and fixture installations created for these tests were removed with their data retained.

Live third-party feed detection, the complete native blocking suite and full optimized-release UI coverage were not rerun. No Play Console upload or approval is claimed.

## Signed 1.0.3/code 4 build and phone installation — 28 October 2026

Bumped the production version from 1.0.2/code 3 to **1.0.3/code 4**. The signed `:app:testReleaseUnitTest :app:lintRelease :app:assembleRelease :app:bundleRelease` run passed. All **191 release unit tests** passed with zero failures/errors/skips; release lint reports zero errors and 21 warnings. The extra warning relative to the latest debug lint is the release adaptive icon's missing monochrome tag. The build includes the current search-app preference, speech consent, donation removal and Play review/share behavior.

The APK signature and all **88 AAB content entries** match the retained public upload certificate. Artifact checks confirm `dev.blackwhite.phone`, version 1.0.3/code 4, minimum API 29, target API 36, a nondebuggable APK, no INTERNET permission, APK ZIP alignment for 16 KB pages and an embedded R8 mapping identical to the archived mapping. The AAB, APK, mapping, public certificate, SHA-256 hashes, raw release test/lint results and signature reports are retained in [the 1.0.3 candidate directory](../releases/candidates/1.0.3/README.md). Previous release artifacts remain preserved. AndroidX's already-stripped native libraries still produce no separate symbol file.

`adb install -r` succeeded on Samsung SM-S911B / Android 16. Package inspection confirms 1.0.3/code 4 with no DEBUGGABLE flag; `am start -W` reported Status: ok for a cold launch of MainActivity. This is an installation/startup check, not a full release UI, gesture, focus-enforcement, accessibility or performance acceptance run. No screenshots, runtime permission grants or default-Home changes were performed. The release is installed; no Play Console upload or publication was performed.

## Native-symbol warning for version code 3 — 28 October 2026

The retained release AAB contains only `libandroidx.graphics.path.so` as native code, across arm64-v8a, armeabi-v7a, x86 and x86_64. Each binary matches the original `androidx.graphics:graphics-path:1.0.1` AAR byte-for-byte. ELF inspection of all four originals confirms no `.symtab` or `.debug_info`; the dependency already ships stripped. The AAB does include `BUNDLE-METADATA/com.android.tools.build.obfuscation/proguard.map` for Kotlin/Java crash deobfuscation, which is separate from native symbols.

Configured release `ndk.debugSymbolLevel = "FULL"` for automatic inclusion when symbols are available. `./gradlew :app:mergeReleaseNativeDebugMetadata --info --console=plain` passed and explicitly reported already-stripped metadata for all four libraries; the merge task finished NO-SOURCE and no uploadable symbols ZIP was produced. This confirms that the setting cannot recover this dependency's missing symbols. No release bundle, version code, signing identity, device installation or Play Console upload was changed. The existing version-code-3 AAB was preserved. See [native build guidance](android-build.md#native-crash-symbols).

## Donation removal and Google Play support links — 28 October 2026

Removed the donation row, chooser, destinations, state, handlers and dedicated chooser test. Leave a review now opens `https://play.google.com/store/apps/details?id=dev.blackwhite.phone` in Google Play, falling back to the same HTTPS URL in a browser if Play cannot open. Recommend to a friend is enabled and opens Android’s share sheet with only the public app name and that listing URL. Both use the production package in debug builds too. This follows Android’s documented [store-link format](https://developer.android.com/distribute/marketing-tools/linking-to-google-play) and [text-sharing flow](https://developer.android.com/develop/ui/compose/sharing/send). The listing must be published before the link can show the app. The user still chooses whether to send a recommendation or post a review.

Removed the unused Play Review SDK, its installer gating and asynchronous review flow. The resolved debug runtime classpath contains no Google Play/Play Services SDK modules; corresponding notices were removed and the notice index now contains 61 dependencies. Current help, product, design, privacy/accessibility and test documentation were updated. Historical evidence below still describes the removed donation and SDK implementations.

The three SupportActionsIntentTest methods and DetoxUiTest’s `dailyLimitCellsExplainMissingPermissionWithoutChangingRules` passed on Samsung SM-S911B / Android 16: **4 tests, zero failures/errors/skips**. They cover public-only intent payloads, production package URLs, controlled missing/blocked-Play browser fallback, safe failure with no receiver, removal of the donation row and enabled Review/Recommend handoffs from More. External activities were intercepted; no recipient was selected, message sent or review posted. Original settings were restored. Debug/instrumentation assembly and lint passed; lint reports zero errors and 20 existing warnings. A final `:app:installDebug` installed the build with the corrected notices on the phone.

No screenshots were taken. Live store listing availability, review submission, recipient selection and actual message delivery were not tested; no signed release or hosted-policy publication was performed. Host tests were not rerun for these external-action and UI changes.

## Search app choice and missing-Google handling — 28 October 2026

Settings → Home screen → Search app now lists Automatic and installed compatible search apps/browsers, with one row per package. The preference persists across recreation/restart; old installations default to Automatic. Automatic first tries native Google search, then a default or sole compatible search app or browser. Ambiguous or unavailable routing opens the in-app chooser and keeps the query. A selected app receives native web search when supported, otherwise a Google search URL in that same browser. If it is removed or disabled, no different app receives the query. Selecting or dismissing a choice does not submit the draft. Search web replaces the Google-specific action label, and local privacy/help copy explains the receiving app/provider and browser fallback. Existing focus restrictions, pauses and foreground/window-focus checks still apply.

All **191 host tests** passed with zero failures/errors/skips. Debug and instrumentation assembly passed. Final lint reports zero errors and **20 existing warnings**. This focused run passed **9 tests** on Samsung SM-S911B / Android 16, with zero failures/errors/skips:

```sh
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.blackwhite.phone.WebSearchTest,dev.blackwhite.phone.SearchPrivacyTest,dev.blackwhite.phone.VoiceSearchTest#liveSpeechUpdatesTheFieldWithoutActingUntilTheFinalResult,dev.blackwhite.phone.VoiceSearchTest#unmatchedSpeechWaitsForSubmissionUnlessAutomaticWebSearchWasEnabled :app:lintDebug --console=plain
```

The six WebSearchTest methods cover installed INTERNET-permission absence, local-only typing, explicit row/keyboard submission, exact query encoding, Automatic resolution and a saved non-Google app. The UI check recreates the activity, submits to the chosen package, restores Automatic and verifies an unavailable saved package preserves the query without a handoff. Controlled resolver cases exercise missing Google, native-search/browser alternatives and no available handlers; Google was not disabled on the user's phone. SearchPrivacyTest checks consent/revocation in both appearances, and the two voice regressions cover live text and default-local versus opted-in unmatched speech. External launches were intercepted, no microphone was recorded and tests restored the original settings. The updated debug APK remains installed.

The fresh finish review returned **ship**, limited to source inspection, with no material fixes. The feature reuses the existing TextRow, ContextSheet and Action controls without a visual-system change. No screenshots were taken at the user's request. Live search-provider results, TalkBack traversal, large-text/tablet layout and a new signed release remain unverified. Local product, release/privacy and test documentation were synchronized; no hosted policy was published. Earlier validation below describes its respective revision.

## First-use speech disclosure — 28 October 2026

Voice search now explains possible online processing by Android's selected speech provider before requesting microphone access or starting recognition. Continue must be saved first; Not now, Close, Back and backgrounding do not start recording. This applies to manual and swipe-up voice search, including existing microphone grants and existing installations. Saved acceptance survives recreation; a missing or malformed saved choice defaults to no acceptance. Cloud-capable recognition and the separate automatic Google-search choice remain available.

All **190 host tests** passed, with zero failures/errors/skips. Debug and instrumentation APK assembly passed; final lint reports zero errors and 20 warnings. The scoped `VoiceSearchTest`, `SearchPrivacyTest` and `WebSearchTest` run covered 17 methods on Samsung SM-S911B / Android 16. Its first run exposed the keyboard consuming Back while the disclosure opened; clearing the search field's focus fixed that and the first-use regression passed. The next broad run passed 16 methods; the remaining swipe test clicked before the resumed window regained focus. After adding an explicit focus wait to the test, that method passed separately in both appearances. All 17 selected methods therefore have passing results, across those runs.

The new checks cover refusal, Close/Back, saved acceptance before microphone access, permission denial/retry, recreation, existing grants, background cancellation and later swipe openings. Fake speech and permission components captured no audio and changed no real microphone permission; tests restored the original launcher settings. The Dutch disclosure captures were visually checked in dark and light appearance. The updated debug APK remains installed.

Real speech-provider/cloud processing, native microphone-permission UI, child accounts, large-text/TalkBack behavior for the new sheet and a new signed release were not tested. This disclosure is not evidence of legal compliance for minors or Play approval. Local privacy/help and release documentation were updated; hosted policy content was not published.

## Digital wellbeing donation chooser — 28 October 2026

Settings → More → Donate to digital wellbeing shows Choose an organisation and opens the existing ContextSheet with the same title and “Read about their work and donate on their website.” Two ordinary TextRow actions offer [Reboot & Recover](https://rebootandrecover.org/about-us/) (“Treatment for technology overuse and addiction.”) and [ScreenStrong](https://screenstrong.org/donate/) (“Screen-use education and support for families.”). Their official about, treatment and donation pages were checked. No default recipient or donation preference is saved. A selected row opens its organisation's website in an external browser, closes the sheet on successful handoff and retains it with a toast on failure. Dismissal opens nothing. The launcher collects no donation/payment information and attaches no search queries, usage records or app data.

`./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug --console=plain` passed; lint reports zero errors and 20 existing warnings. The following run passed **2 tests** on Samsung SM-S911B / Android 16, with zero failures/errors/skips:

```sh
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.blackwhite.phone.SupportActionsIntentTest,dev.blackwhite.phone.DonationChooserTest --console=plain
```

SupportActionsIntentTest checks exact allowlisted HTTPS destinations with no extras or clip data. DonationChooserTest checks both appearances, enabled accessible non-checkable rows with minimum 48dp targets, no handoff on opening/Close/recreation and both chosen URLs, with four external-browser handoffs intercepted. It restores the original settings. Results are recorded in [the connected-test XML](../app/build/outputs/androidTest-results/connected/debug/TEST-SM-S911B%20-%2016-_app-.xml); the debug APK remains installed on the device.

The source/behavior review found no required fixes. This is an extension of the existing monochrome ContextSheet/TextRow design; no tokens or sidecar changed. No screenshots were taken, following the user's request in [PRODUCT.md](../PRODUCT.md#evidence-on-hand), so visual layout acceptance is unverified. Hardware Back, right-swipe, outside dismissal and failure-toast paths were not executed by this test selection. Real browser checkout/payment and signed release were not checked; no donor/payment details were submitted. JVM tests were not rerun because no domain logic changed. Existing design-sidecar drift remains outside this change.

## Per-app usage availability — 28 October 2026

Reproduced the reported mismatch on Samsung SM-S911B / Android 16: Android supplied positive daily totals for 21 apps and readable weekly history, but the repository returned no app-row totals. A read-only probe isolated the same session events per app: 18 apps had reliable positive totals and only one had uncertain records. The reducer's day-wide uncertainty flag was suppressing every app.

Uncertainty is now tracked per package and date, including duplicate Activity classes, unmatched pauses and missing shutdowns. The repository retains reliable today/recent totals and daily-limit readings for other apps; the affected app's daily-limit reading remains null and its row remains unavailable. Weekly history is unchanged. Two host regressions failed before the fix and pass afterward, covering all three incomplete-session cases and overlapping uncertain apps across midnight.

All **189 host tests** passed with zero failures/errors/skips. `:app:lintDebug` passed with zero errors and 20 warnings. The original native probe and both `DetoxUiTest` cases passed on the phone (**3 checks**), including a valid overall graph and app total alongside an app with incomplete sessions. The temporary probe was removed after verification. The updated debug APK remains installed. No screenshots were taken; device tests restored settings and native permission grants. Actual app blocking and the signed release were not retested.

## Search privacy changes — 28 October 2026

Removed the unofficial autocomplete endpoint, its loader/parser/tests and the launcher's INTERNET permission at the publisher's request, avoiding a paid replacement or backend. Typed drafts stay local. Search Google and keyboard Search explicitly submit through the existing Google app/browser handoff. Automatic voice web search is a separate persisted opt-in, off for new/legacy installs; its disclosure explains final unmatched speech, possible misheard/hidden-app names, Google recipients, withdrawal and Cancel's limits. Declining/dismissing never enables it. Cancel retains a draft without subsequent automatic search, including after editing, and rejects late callbacks even when automatic voice web search is enabled. The app-limit disclosure now names Android Accessibility, local foreground app/window identifiers and returning Home, with limits/schedules independent of Focus.

All **187 host tests** passed (zero failures/errors/skips). Final `:app:lintDebug` passed with **zero errors and 20 warnings**. The final connected selection passed **17 tests** on Samsung SM-S911B / Android 16, with zero failures/errors/skips and **no screenshot capture**: WebSearchTest (4), SearchPrivacyTest (1), the three non-capture OnboardingUiTest methods, and all nine non-capture VoiceSearchTest methods. The installed-permissions assertion and merged debug manifest both confirm no INTERNET permission. Settings were restored; no microphone was recorded and no native permission was granted. The debug APK installed by testing remains on the phone.

The earlier combined run passed 18 of 19 tests. Its onboarding screenshot case failed because the image labelled light Home showed the preceding dark Do Not Disturb preview. Waiting for a committed frame did not resolve the mismatch. The user requested no more screenshots; the next capture run was interrupted during compilation and all exploratory capture changes were removed. The final behavior run excludes the two remaining capture methods. This does not establish a fully passing screenshot suite, large-text/tablet visual acceptance, real speech-provider behavior, signed-release readiness or Play approval.

The local website policy and release/privacy/accessibility drafts were synchronized. Contact/address details follow the publisher's existing policy and confirmed email. No website deployment was performed. The existing policies do not identify actual hosting/email providers or meaningful retention/transfer arrangements; publication prerequisites remain explicit in the release privacy draft. No provider contract, log setting or mailbox deletion behavior was invented.

Impeccable reports stale design sidecar metadata and an unset website build preference. They remain outside this change; `impeccable document` can refresh the sidecar separately. Native screens continue using the existing design system.

## Privacy URL and enforcement-access follow-up — 27 October 2026

Settings → More → Privacy and help now includes Privacy policy, opening https://trueblueinteractive.com/black-white-phone/privacy.html through the existing guarded external-action helper. The same URL is recorded in the release docs. SupportActionsIntentTest passed on Samsung SM-S911B / Android 16 with one test and zero failures/errors/skips; it verifies the destination without opening a browser or sending app data.

Detox now distinguishes missing enforcement consent/Accessibility access from a granted but disconnected service. The latter announces Not connected and offers connection recovery; its stale setup popup closes when the service connects. Every enforcement setup/recovery route shows the existing onboarding explanation before Android Accessibility settings. An explicit explanation remains visible even when Android already grants access, and that state is no longer described as revoked access.

The controlled grant/connection regression failed before the fix: expected Not connected, observed Permission required. Afterward it passed on the phone, together with the existing initial-setup skip and lost-access/recreation checks (three passes in a four-method run). The existing dailyLimitCellsExplainMissingPermissionWithoutChangingRules case repeatedly timed out at its first navigation, before reaching the controls; a temporary diagnostic observed Android System UI as the foreground accessibility window. That case remains an unresolved device-check limitation. The first attempt also encountered a sleeping phone; no wake/unlock action was automated. Temporary diagnostics were removed. The new test simulates grant/connection states and preserves real native grants.

All 184 host tests pass. Debug and instrumentation APK assembly passed; lint reports zero errors and 20 warnings. No More permission manager was added: the [source-cited policy review](android-access-management-research.md) found no requirement for that panel or placement. Hosted policy content, actual native enforcement grant/revocation and Play approval were not established by these checks.

## Review regression fixes — 27 October 2026

Delayed stop events from older instances of the same Activity class no longer close the current foreground session. Host regressions cover active/completed sessions, repeated replacements, screen/keyguard boundaries, stopped-only records and reboot cleanup. Weekly averages again validate Android's fixed elapsed-time intervals; the earlier local-calendar assumption was incorrect. The replacement regression checks native seven-day periods across both clock changes and still rejects incomplete periods.

Legacy Android-control release now requests missing policy access before retrying, including color-only ownership with DND deselected. Recreating an Activity no longer replays its original Android mode-settings request; new requests still open Focus settings.

`./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest --console=plain` passed: all 184 host tests, zero failures/errors/skips; lint has zero errors and 20 warnings. The new usage and native-week regressions failed before their respective fixes.

The following scoped run passed two tests on Samsung SM-S911B / Android 16, with zero failures/errors/skips:

```sh
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.blackwhite.phone.FocusSwitchUiTest#legacyColorReleaseRequestsMissingAccessBeforeRetrying,dev.blackwhite.phone.ModeNavigationTest --console=plain
```

The release test uses synthetic permission/ownership state and callback counters; it neither grants access nor changes a native mode. The navigation test uses the real app entry intent, preserves an editor draft across recreation and checks a fresh request. QA settings were restored; native DND/access remained unchanged in both checks, and the navigation check also verified unchanged audio/ringer state. The updated debug APK remains installed. Actual native color recovery and daily-limit enforcement were not exercised by this selection; no new signed release is claimed.

## Earlier live speech transcription — 26 October 2026

The recognizer now requests EXTRA_PARTIAL_RESULTS, and guarded onPartialResults updates the visible query with nonblank interim text. Interim exact app names and no-app queries do not launch anything; only the final callback queues an app/Google action. Blank updates leave the draft intact, cancellation retains its displayed words and stale callbacks remain rejected. This differs from a final partial-name app match, which still waits for manual selection. Android permits providers to return no interim updates; live-word timing depends on the service. [RecognitionListener contract](https://developer.android.com/reference/android/speech/RecognitionListener#onPartialResults(android.os.Bundle)).

The new fake-engine regression first failed at “first live words appear,” then passed after the partial-results request/query-update fix. The native intent contract also passed its partial-results flag assertion. The initial seven-method VoiceSearchTest run passed six methods, including the new regression, while the existing lifecycle/background-query assertion failed intermittently. That lifecycle method passed a targeted retry without product-source changes. This is six of seven in the initial run plus one passing retry, not a single seven-method pass; intermittent harness/query observation remains a limitation. Temporary test diagnostics were removed. The final targeted command and lint completed successfully; lint reports zero errors/18 warnings. The tested APK remains installed on Samsung SM-S911B / API 36. Host tests were not rerun; the 174-host result below remains historical.

The [live-transcription dark-phone capture](../.impeccable/review/inline-mic-live-transcription-dark.png) shows synthetic “weather tomorrow” in the production field beside the active ring, without overlays. The [finish review](../.impeccable/critique/live-speech-text-finish.md) records **ship** for this narrow local/source delta, with no material fixes or product changes after capture. Layout, style, assets, permissions and design tokens are unchanged. The fake-engine checks do not establish actual provider interim delivery/timing, real audio, permission UI or broader accessibility; the capture does not prove pulse smoothness.

## Earlier inline speech recognition — 26 October 2026

Voice search now uses Android SpeechRecognizer inside the Apps drawer, with runtime RECORD_AUDIO permission and a RecognitionService manifest query. It no longer launches a recognition Activity. The idle microphone remains transparent with a 48dp target; Listening pulses and Processing speech holds a steady ring. The active button announces Cancel voice search and its state. Final results keep the exact-app/no-match-Google/manual-ambiguous behavior. Second tap, typing, leaving, focus loss, ON_STOP or disposal cancels/destroys the recognizer and queued action; generation checks reject late callbacks. The provider may process audio remotely and the app saves no audio.

The main build and all 174 host tests passed; final lint reports zero errors and 18 warnings. Six VoiceSearchTest methods passed on Samsung SM-S911B / Android 16 (API 36), with zero failures/errors/skips; the state-only recapture also passed. Tests inject fake VoiceInput callbacks and cover exact/partial/unmatched/duplicate actions, queued cancellation, both appearances, Listening/Processing/cancel semantics, once-per-opening/recreation, lifecycle/focus-loss cancellation, late results and safe error/retry including a simulated SecurityException. The final focus-loss guard also discards queued results; a native-owned synthetic Dialog exercises that loss. Only availability/permission reads use the real speech platform; no microphone permission was granted and no native recognizer was started.

WebSearchTest’s three methods and WebSuggestionsTest’s two methods passed in an earlier combined run of this inline revision. The web and final voice results come from separate runs. Preferences were restored and the updated debug APK installed by connected testing remains on the phone. Test readiness/snapshot corrections resolved asynchronous input/focus waits and a fixture composition-lint error; final lint remained zero errors/18 warnings.

The four [dark listening](../.impeccable/review/inline-mic-listening-dark.png), [light listening](../.impeccable/review/inline-mic-listening-light.png), [dark idle](../.impeccable/review/inline-mic-idle-dark.png) and [light idle](../.impeccable/review/inline-mic-idle-light.png) captures show the controlled 360dp portrait production fixture at font scale 1. Final recapture waited out a previous fixture error toast; no product UI changed after capture. The [finish review](../.impeccable/critique/inline-speech-finish.md) records **ship**, preserves the incumbent palette/type/field/48dp target and accepts the existing native-toast feedback pattern, with no material fixes. Actual SpeechRecognizer service binding, spoken audio/provider results and first-use permission UI acceptance remain untested, as do tablet, enlarged text, TalkBack traversal, reduced motion and per-frame performance. No new signed release is claimed.

The immediately preceding transparent-microphone correction passed one UI check and its [narrow finish review](../.impeccable/critique/microphone-background-finish.md). Earlier Google-search evidence below uses the former intercepted recognition Activity and does not validate this service-based revision.

## Earlier Google suggestions and speech actions — 26 October 2026

The Apps drawer now requests Google suggestions only after the visible app filter has no matches, catalog loading has completed and the active drawer has window focus. Requests wait 300ms, accept trimmed 2–200-character queries and show at most six unique suggestions in existing TextRow actions. Recognition and queued speech actions suppress suggestions. App-only pickers stay local with their own empty-state copy; no separate Search the web row or No apps match prompt was restored.

Suggestion selection and keyboard Search target Google directly: native Google ACTION_WEB_SEARCH first, otherwise a fixed HTTPS google.com/search URL in an explicit resolved browser, with deterministic browser fallback rather than a chooser. The selected target retains ordinary package blocks, pauses and foreground/focus safeguards. A returned speech result waits for the catalog and window focus, is consumed once, opens a unique exact case-insensitive visible app-name match, or searches Google immediately with zero visible matches. Partial/duplicate matches remain for selection. Cancellation preserves the prior query/actions; typing cancels a queued speech action. The upward-Apps voice preference remains off by default.

INTERNET is now declared for HTTPS suggestions; RECORD_AUDIO is absent. Suggestions send the query and language to Google and remain in memory, without app-owned search history, cookies, API keys or analytics; app lists, usage records and focus settings are not attached. Network or parsing failure leaves manual input and keyboard Search usable. The endpoint is unofficial: [Google warns that unsupported autocomplete APIs may stop being available](https://developers.google.com/search/blog/2015/07/update-on-autocomplete-api). This is an availability limit, not a supported Google API integration claim.

`./gradlew :app:testDebugUnitTest` passed all 174 host tests with zero failures/errors/skips; debug/instrumentation assembly passed and lint reports zero errors/18 warnings. Eight selected methods passed on Samsung SM-S911B / Android 16 (API 36): WebSearchTest (3), WebSuggestionsTest (2) and VoiceSearchTest (3). Coverage includes a live sample weather request to Google, controlled suggestion selection/stale-response/offline behavior, synthetic speech exact-name/cancel/partial/no-match/duplicate cases and Google target resolution. A subsequent three-method WebSearchTest rerun also passed after strengthening the real AppCatalog.launch interception to assert an explicit Google component; no private Google/search UI was opened.

A final source-only speech safeguard prevents dispatch while another recognition is in flight and clears previously queued text when replacement recognition starts. All three VoiceSearchTest methods passed again, including a catalog-loading/replacement-recording cancellation regression; lint remained zero errors/18 warnings. Settings were restored and the debug APK installed by connected testing remains on the same phone. Recognition was intercepted without real microphone capture.

The [controlled 360dp dark-phone capture](../.impeccable/review/google-suggestions-dark.png) shows synthetic suggestion rows in the production AppsScreen. The [finish review](../.impeccable/critique/google-search-finish.md) records **ship**, including the source-only safety follow-up, with no material findings or visual change after capture. This review is limited to that dark-phone state and source inspection: no actual speech/provider recognition, new light/tablet/font-scale capture, TalkBack traversal or Google-app-missing browser fallback execution is claimed. The unofficial endpoint remains an availability risk. Earlier 172-host/six-phone evidence below remains historical; no new signed release is claimed.

## Earlier Focus and voice-only search revision — 26 October 2026

Focus now supports selected Do Not Disturb and app-blocking actions. The earlier device diagnostic found a grayscale request in the app rule/consolidated effects while color_display saturation/daltonizer were inactive; this did not establish a cause. The user chose removal instead of an alternate setup; its selection and activation path are gone. The retained controller is release-only recovery for an exact previously acquired colors mode, with saved ownership preserved until release succeeds. Global color settings remain outside app control. Existing DND modes and independent app limits/schedules/pauses retain their behavior.

The Apps drawer now has a plain visible Search field and Voice search microphone, without the visible Search the web action or No apps match message. App-only pickers retain empty states. Keyboard Search still explicitly hands a nonblank query to Android's web-search handler; no live Google suggestion integration exists. Voice search opens Android's recognition activity, returns text to the existing query and leaves cancellation unchanged. The opt-in Voice search on swipe up setting defaults off and starts recognition once only on an upward Apps gesture after opening, without restarting on return or recreation. No RECORD_AUDIO or INTERNET permission was added; the external recognizer owns speech capture and processing.

Three VoiceSearchTest methods, two WebSearchTest methods and GrayscaleNativeTest legacy release passed on Samsung SM-S911B / Android 16 (API 36): six tests, zero failures/errors/skips. Recognition activities were intercepted without microphone capture. Coverage includes recognized-text trimming/insertion, cancellation preserving the query, no automatic app/web submission, upward gesture starting recognition once, recreation and opt-out, absent web-search/no-match prompts and actual InputConnection IME_ACTION_SEARCH submission. The cleanup test covers release of previously owned legacy colors state while preserving other controls; it never creates or activates a colors mode.

`./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug` completed successfully: 172 host tests, zero failures/errors/skips; lint has zero errors and 18 warnings. The latest debug APK installed successfully with replacement on the same Samsung phone. The targeted connected run also completed successfully. Earlier harness attempts encountered unsupported accessibility IME_ENTER dispatch and premature theme capture; the tests now use the actual focused editable InputConnection for IME submission and wait for the rendered state. Those changes are confined to the test harness; the final six-test run passed.

The [light drawer](../.impeccable/review/voice-search-unmatched-light.png), [dark drawer](../.impeccable/review/voice-search-unmatched-dark.png) and [light Home settings](../.impeccable/review/voice-search-home-settings-light.png) captures show the final search treatment. The [finish review](../.impeccable/critique/voice-search-finish.md) records disposition **ship** for these three phone captures and source inspection, with no material fixes. It confirms the incumbent monochrome ground, sans typography, field geometry, 48dp named microphone target and shared settings-row rhythm. Tablet, enlarged text, TalkBack traversal and actual spoken audio are explicitly excluded from that review. No actual speech/provider recognition, tablet/large-text check, full Focus enforcement or DND/caller-delivery result is claimed by this selection. No new signed release or store approval is claimed. Historical evidence below remains limited to its own revision.

## Earlier Focus extension — 26 October 2026

Home's control now runs a saved Focus program with independently selected Do Not Disturb, selected-app blocking and Android 15+ grayscale. It starts off with DND selected. Holding it or Settings → Focus switch opens configuration; editing waits until Focus is off and acquired Android controls have been released. Checked state reports the saved program, rather than global DND. Missing access opens the appropriate disclosed setup before activation; no first-use introduction remains. App blocks use package selections in launcher and Accessibility enforcement, with calling/Settings/recovery exclusions and independent daily limits, schedules and pauses.

Native ownership is persisted before effects, rollback runs on failure and Release Android controls retries incomplete release. Existing active DND or the existing owned colors mode are retained. Grayscale uses a separate exact-owned, non-silencing rule with interruptions allowed; global color settings are neither read nor changed. Its observed rule state is evidence of Android's mode request, not display pixels. Permission disclosures now cover Focus app blocks and DND/grayscale. No VPN or network control was added.

`./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug` passed. All 170 host tests report zero failures/errors/skips; lint reports zero errors and 18 warnings, matching the preceding warning count. FocusSwitchUiTest and GrayscaleNativeTest compile but have not executed. The latter requires existing user-granted policy access, adopts no shell identity and cleans up only its newly created colors rule. Native rule configuration/activation checks cannot establish actual grayscale display output.

No installation or device run was performed for this extension. The connected phone is USB unauthorized and no usable emulator is available. Native captures, permission grant/revocation, DND/other-mode interaction, actual display colors, app blocking/release and compact/large-text layouts still need matching-device checks. The finish review requires recapture because native captures are missing; it is not visual or native approval. Earlier signed releases, installations and device results below remain historical.

## Earlier debug UI — 22 October 2026

### Combined app and web search

The drawer keeps local app matches and adds a provider-neutral web-search action for the same text. The keyboard Search action submits it too. Android’s real resolved web-search handler is preferred; ambiguous handlers appear in Search with, with no saved provider preference or forced Google fallback. The actual handler is identified before launch so existing package rules, pauses and foreground/window-focus guards apply. Blank queries do nothing; typing alone sends nothing. Only the submitted query is passed to the receiving app, without usage records or installed-app data. App-only editors and Detox retain their original search behavior.

All 159 host tests pass. Debug lint has zero errors and 18 warnings; debug and instrumentation APKs assemble. WebSearchTest adds provider-neutral intent and isolated production-UI coverage, and existing launcher-field callers have updated labels; these device tests compiled but did not run because ADB reports no connected tablet. The same debug APK was subsequently installed successfully with adb install -r on the Samsung SM-S911B at the user’s request; the updated package was verified present. Live provider/default resolution, IME action, paused web handoff and visual inspection remain untested for this revision. No emulator was started. Implementation follows [Android’s web-search contract](https://developer.android.com/guide/components/intents-common#Search); [search-engine settings vary by device and browser](https://support.google.com/android/answer/14661350?hl=en).

### Shorter onboarding with distinct illustrations

Replaced the shared phone image with four distinct everyday scenes: an essentials tray, an hourglass, hands closing a book and a resting bird. Each step now leads with a short benefit and brief permission instructions: A simpler Home, See where your time goes, Time for other things and A little quiet. Accessibility still discloses app identification, enforcement beyond launcher taps, local processing, separate feed-inspection consent and revocation. Not now, observed grants and targeted permission-loss recovery retain their behavior. Each step starts its explanation at the top. Images display in grayscale and invert for light appearance, preserving transparency. [Saved assets and exact generation prompts](assets/onboarding-illustration.md).

Debug and instrumentation APKs assemble; lint has zero errors and 18 warnings. The renamed labels are updated in onboarding, native access, Home-role and enforcement test callers. Generated artwork was visually inspected, but this revision has no new rendered-screen or connected-test evidence: ADB reported no device, and no emulator was started. The preceding six tablet checks and 159 host-test results below belong to the earlier copy/artwork. This revision was not installed on the disconnected tablet.

### Initial permission onboarding and targeted recovery

First setup explains default Home, Usage access, Accessibility for limits and Do Not Disturb access in four monochrome screens with an original generated illustration. Each has Not now, with remembered skips and advancement based on observed grants. A previously granted permission lost later reopens only its screen; dismissing that loss prevents repeated prompts until access is granted again. Existing rules and favorites survive. Service reconnection alone is not treated as revoked Accessibility access. Limit consent is saved only by explicit agreement; feed consent stays separate. Native settings own the actual grants.

All 159 host tests pass with zero failures/errors/skips, covering step selection, loss/regrant, persistence, migration and damaged setup records. Lint reports zero errors and 18 warnings; debug and instrumentation APKs assemble. Six selected connected checks pass on the supplied Samsung SM-X200 tablet / Android 14, with zero failures/errors/skips: four onboarding methods, DetoxUiTest and AccessSettingsUiTest. They cover the complete skip sequence, Activity recreation, targeted recovery/dismissal, unchanged native grants/feed consent, Detox gating and all three DND access routes through the explanation into real native Settings. All original app preferences are restored. Native access navigation also verifies unchanged DND, ringer and audio levels.

Nine real-tablet captures were visually inspected: all four setup screens in dark/light appearance, plus Accessibility with 200% Activity-local text. Labels and fixed actions remain readable and reachable. The visual test renders the production setup composable; separate tests exercise its real launcher integration. The updated debug app remains installed. No emulator was started. Actual native grants/revocations, live limit expiry, phone-size/landscape layouts and other Android versions were not replayed; recovery checks use app-owned grant history without changing permissions. No Play approval or new signed release is claimed. [Build, test records and captures](../app/build/qa-current/permission-onboarding/verification.json).

### Enforced limits only

Removed the permanent Usage access/status, separate enforcement and global pause-enforcement rows. A single Enable app limits action handles missing setup. Daily-limit controls require consent, Usage access and a connected Accessibility service; schedules require consent and that connection. Opening pauses remain independent. Saved rules are retained after access loss, while launcher-side checks no longer apply daily limits or schedules without active enforcement. Daily-limit editing rechecks access before saving.

All 151 host tests pass with zero failures/errors/skips. Lint reports zero errors and 18 warnings; debug and instrumentation APKs assemble. The focused DetoxUiTest passes on Samsung SM-S911B / Android 16, verifying the sole setup action, absent inactive daily-limit/schedule controls, retained opening pauses, unchanged native grants and restoration of the complete original settings. The debug update is installed and retained. Actual time-limit blocking, full gesture routes, large text, tablet and light appearance were not rerun. [Build and device record](../app/build/qa-current/enforced-limits-only/verification.json).

### Chosen apps for Home swipes

All four directions now offer Open app with a searchable full-page picker. Selection saves the exact launcher component independently of favorites and other directions. Back cancels without saving; choosing a built-in action clears only that direction’s selected app. Home settings shows the app name; missing targets report an actionable failure. Touch, keyboard and direction-specific accessibility actions use the existing launch path with schedules, daily limits and opening pauses.

All 150 host tests pass with zero failures/errors/skips, including independent assignments, reload, legacy defaults and malformed-setting recovery. Lint reports zero errors and 18 warnings; debug and instrumentation APKs assemble. The new UI method checks picker cancellation, all four exact targets, recreation and reaching the opening-pause gate. It has compiled but has not run on a device. This build has not been installed; the separate Detox review captured the previously installed debug revision.

### App management and readable app-controls search

Long pressing an app on Home or in search now offers App info and Uninstall. Both target the selected package; uninstall requests Android's confirmation and falls back to that package's app-info page if no uninstall handler exists. The existing launcher-uninstall action keeps its own package as the default. No installed app is removed by these checks.

App controls now opens with the readable app name and an exact initial package selection, replacing any previous Detox search. Editing the search restores the full catalog. Package aliases still share controls, and the selection/query survive Activity recreation. Added instrumentation covers management intents, fallback/denied starts, menu availability and the readable-search route. All 147 host tests pass with zero failures/errors/skips. Debug and instrumentation APKs assemble; lint reports zero errors and 18 warnings. No phone is connected, so the new instrumentation checks have only compiled; no native screen, uninstall, visual check or installation was performed.

### Preceding Dutch mental-health donation bundle

The donation button now opens [GoodShift's Dutch mental-health bundle](https://goodshift.nl/goede-doelen/mentale-hulp-bundel), whose actual listed recipients are MIND (Netherlands), De Luisterlijn and 113 Fonds. [CBF's donation-platform register](https://cbf.nl/register-erkende-donatieplatformen) lists GoodShift. This is a bundled donation through a Dutch page offering iDEAL/Wero, rather than an open project directory. No allocation, effectiveness or completed-payment claim is made by the launcher. The row, URL, failure notice, intent assertions and current documentation match that scope. [Build and installation evidence](../app/build/qa-current/focused-mental-health-bundle/verification.json) records this URL/copy-only change. The JVM suite was not repeated; native intent checks compile without a phone-flow run.

### Preceding donation directory

Donate to mental health now opens [GlobalGiving's mental-health directory](https://www.globalgiving.org/themes/mental-health/) and names the platform in the row. Users choose an organisation or project on that external page; the launcher no longer picks a single recipient. Official category and sample project/donation pages were checked without submitting personal or payment details. [Build and installation evidence](../app/build/qa-current/mental-health-directory/verification.json) records this URL/copy-only change. The JVM suite was not repeated, and the updated native intent test compiles without a phone-flow run.

### Preceding single-charity donation destination

Donate to mental health now names Mind and opens its [official donation page](https://www.mind.org.uk/donate/), which identifies the registered charity and offers direct donations. The row label, failure toast, intent expectation and current documentation use that recipient. No donation is made by the launcher. [Build and installation evidence](../app/build/qa-current/mind-donation/verification.json) records the URL/copy-only change; the JVM suite was not repeated, and native intent checks compile without a phone run.

### Preceding More support, donation and review actions

More now includes a feedback draft to contact@trueblueinteractive.com, an external [StrongMinds donation link](https://strongminds.org/donate/), Leave a review and Recommend to a friend. Recommendation stays disabled with an availability label until a public Play listing exists, as requested. Feedback attaches only the public app-name subject. No email, donation, review or uninstall is automatically submitted.

Review uses Google's Play Review SDK 2.0.2 only for the production package installed through Play. Current debug/sideload builds report unavailability. Duplicate requests are guarded and pending callbacks are invalidated on pause/destruction. Only errors fall back to the production store listing; successful completion never proves a prompt or submission. [Google's review guidance](https://developer.android.com/guide/playcore/in-app-review) notes quotas may silently suppress the card and recommends a store link for explicit review buttons; this implementation follows the requested SDK approach. [Play testing requirements](https://developer.android.com/guide/playcore/in-app-review/test) remain unfulfilled by this sideloaded build.

All 147 JVM tests pass with zero failures/errors/skips; lint reports zero errors and 18 warnings, and both APKs assemble. Updated UI checks cover all More entries and disabled recommendation. The new intent test inspects the real email/donation builders without opening another app. These instrumentation checks compile but have not run. The merged manifest retains no Internet permission and the SDK dialog Activity is not exported. Packaged notices cover all 65 resolved runtime modules, including the Play libraries and their terms. [Build evidence](../app/build/qa-current/settings-more/verification.json) records this revision. No screenshots or phone-flow tests were performed.

### Preceding Detox permission controls and uninstall entry

Usage access and Enforce Detox limits now live in Detox below the usage graph, with the existing grant/connection status and separate disclosures. Both are available before rules are configured. Pause limit enforcement moves alongside them and remains conditional on consent. The graph appears only with Usage access; redundant setup links are removed. Settings → More now includes Uninstall, opening Android's confirmation for this app with app-details fallback. It does not confirm removal or change preferences, protection or Home role first.

All 147 JVM tests pass with zero failures/errors/skips; lint reports zero errors and 18 warnings. Debug and instrumentation APKs assemble. The updated Detox UI test checks placement, duplicate removal, conditional pause, Uninstall presence without invoking it, and unchanged grants/consent. Enforcement tests follow the new Detox route. These instrumentation changes are compiled, not device-verified; no uninstall confirmation was opened or accepted, and no permission or visual checks were performed. ADB installed the update successfully with replacement enabled, and the MainActivity launch request was delivered to the running instance. [Build results and APK hash](../app/build/qa-current/detox-controls-uninstall/verification.json) record this revision.

### Preceding Home favorite-name retention

Home retains its last visible favorite components, packages and labels in Android saved screen state while the catalog is rebuilt. Current selection, hidden identities and personal order still apply. An authoritative catalog immediately replaces saved rows, including renamed, removed or all-removed apps. Known favorites and known empty lists no longer show loading copy during refresh; first discovery without saved state retains its loading/error handling. Removal actions still require a completed live refresh, and launching a restored row refreshes essential-package protection before rule evaluation.

The six host regressions exercise the production Saver and presentation helpers. Four assertions failed with the former row/notice decisions, then all six passed after the fix. All 147 JVM tests pass with zero failures/errors/skips; lint reports zero errors and 18 warnings. Debug and instrumentation APKs assemble. [Saved red/green results and APK hash](../app/build/qa-current/home-favorites-retention/verification.json) record this revision.

The user subsequently requested installation: ADB installed the updated debug APK successfully with replacement enabled, and the explicit MainActivity launch request succeeded on the connected phone. No phone tests or visual inspection were performed. These host checks do not reproduce an actual unlock or measure frame behavior. Fresh launches without restored screen state can still require initial discovery; the prior device checks and pending cleanup below remain separate.

### Preceding Snapchat and TikTok feed expansion

Feed blocking now includes exact Snapchat Spotlight content-container recognition and a sampled global TikTok video-feed signature alongside Shorts and Reels. TikTok requires confirmed MainActivity provenance for the same active window, all three required control IDs and neither exclusion; it returns Home directly. Other platforms retain Back/Home fallback. Candidate queries include the exclusions, unavailable results abort, and the active package/window is rechecked before navigation. Expanded consent version 2 is required; saved version 1 and all other preferences remain intact without silently authorizing the new scope. [Matching rules, evidence and limitations](feed-blocking.md).

All 141 JVM tests pass with zero failures/errors/skips, including six feed-detector tests, four Activity/window-provenance tests and complete preference round trips for both consent versions. Lint reports zero errors and 18 warnings; debug and instrumentation APKs assemble. The source layout scan reports no findings. [Curated host results and APK hash](../app/build/qa-current/feed-expansion/verification.json) record this build.

No phone checks or installation were attempted for this extension after the user explicitly chose to continue without phone testing. No screenshots, visual inspection, live Snapchat/TikTok interaction or permission changes were performed. Source review and host tests do not establish compatibility with current app versions. The preceding disconnected-phone picker/cancellation reruns and fixture cleanup below remain pending.

### Preceding switch default and opening cancellation

The Home Do Not Disturb control now defaults to the physical left edge, at the same 22% height; existing saved positions remain unchanged. Opening pauses can cancel only the pending opening through Cancel opening, Close, Back, outside taps, right swipe, loss of window focus or backgrounding. The saved pause stays intact and another attempt starts the full wait again. Focus/serial guards also protect asynchronous usage checks and native shortcut resolution, using the actual initiating Activity or Dialog view. Shared sheets retain their bounded vertical scroller; a new real-finger overflow check distinguishes scrolling from selecting.

All 134 JVM tests pass with zero failures/errors/skips. Lint reports zero errors and 18 warnings; both APKs assemble, and the debug update was installed before the phone disconnected. The compact pause/progress phone method passed. The first picker check failed its existing right-swipe Back assertion before reaching vertical scrolling; the cancellation method passed Cancel, the fresh-delay assertion and Back, then timed out starting the next attempt. Their readiness checks now await actual window focus and use real touch, but those changes still need a connected-phone rerun. The Clock method reports success, but its short run does not establish the native pause/intent branch. Two additional usage-warning methods failed their prerequisite because Usage access is already granted; no permission was changed. Curated XML is under [opening cancellation and picker checks](../app/build/qa-current/opening-cancellation-picker-scroll/).

The first attempt stopped at a locked-phone preflight. The later run lost its ADB connection during teardown; final fixture removal and reopening are pending reconnection. In-test preference restoration remains in place, and UTP retains installed APKs. No screenshots, visual inspection, personal-app launch, DND change or native permission mutation was performed. The preparation guards were reviewed in source; their suspended lookups were not artificially delayed for a race test.

### Preceding canonical Do Not Disturb naming

The control is now named Do Not Disturb across Home accessibility, Settings, the first-use sheet and localized confirmation. On requests Android priority DND; Off releases the app's mode. Home, Settings and toast follow the observed global DND state, including other active modes and unknown state. Legacy volume recovery now runs before turning DND Off. Visibility, position, native exception links and saved settings retain their existing behavior.

All 134 JVM tests pass with zero failures/errors/skips. Lint reports zero errors and 18 warnings; both APKs assemble and the source layout scan is clear. Four scoped phone methods pass on Samsung SM-S911B / Android 16 with zero failures/errors/skips: the shared Back/layout method, nonmutating Home DND/settings/recreation method, Dutch/English feedback method, and `LauncherFlowsTest#compactPagesAndOpeningPauseRequireAnExplicitChoice`. The latter now verifies the native progress range decreasing to zero, seconds-left/Ready state, Back/outside/swipe protection before and after readiness, and explicit-only fixture launch. One earlier attempt was interrupted by a physical touch cancelling injected input; the unchanged test passed on rerun. XML is under [canonical DND checks](../app/build/qa-current/canonical-do-not-disturb/).

The temporary fixture is removed and the final debug build is installed and opened. App preferences, audio levels, DND and access are restored by test cleanup; UTP retains the installed app. No screenshots, visual inspection or real DND activation/exception-delivery test was performed. The existing native mutation test source is updated for the canonical direction but was not selected. Earlier locked-phone progress checks are superseded by the passing pause method above.

### Preceding Interruptions toast wording

The confirmation now describes Interruptions itself, matching the switch: observed interruptions allowed → Interruptions on / Onderbrekingen aan, suppressed → Interruptions off / Onderbrekingen uit. Unknown-state confirmation is unchanged. The focused Dutch/English observed-state instrumentation method passes with zero failures/errors/skips, including contradictory owned/global states. Lint reports zero errors and 18 warnings; the app and test APK compile. The JVM suite was not repeated for this wording/mapping correction. XML is under [Interruptions toast wording](../app/build/qa-current/interruptions-toast-wording/). The debug update is installed; no visual inspection or actual DND switching is claimed.

### Preceding picker gestures, pause progress and localized feedback

Dismissible contextual sheets now share the pages' right-swipe Back recognizer. It consumes horizontal drags so swiping across a choice does not select it; mandatory pauses consume the drag without dismissing or activating Open. The pause displays a deadline-bound emptying bar and seconds left, then Ready, while its existing timer still controls the explicit Open action. Progress label, range and time-left state share one accessibility node. Successful Interruptions changes show observed-state confirmation through Android string resources: Dutch and English, with English fallback for other locales.

All 133 JVM tests pass with zero failures/errors/skips. Lint reports zero errors and 18 warnings; both APKs assemble and the source layout scan reports no findings. `ChoiceSwipeTest#choiceDialogRightSwipeReturnsWithoutSelecting` reproduced the original missing-dialog-gesture failure, then passed after the shared handler was added, including unchanged selection, normal taps and parent-page right swipe. `LocalizedInterruptionsNoticeTest#feedbackUsesTheRequestedLocaleAndObservedStateWithoutChangingPhoneSettings` passes for Dutch/English strings and observed global states without changing DND or locale. The first pause check found a description-only accessibility child; the component now clears descendant semantics and exposes a single progress node. The final rerun of the touch checks stopped at the locked-phone preflight, so the latest progress-node and mandatory-swipe assertions still need an unlocked-phone run. The locale test passes in that rerun. Curated XML is under [choice, pause and locale checks](../app/build/qa-current/choice-swipe-pause-progress/).

The final debug APK is installed and its launch request succeeds. No screenshots, visual inspection, actual DND switching or global-language changes were performed. This is not a live-toggle toast or animation-performance pass. Existing tests restore local settings; UTP retains the installed app and its data. Other grayscale/feed/DND-delivery limitations below still apply.

### Preceding Home settings and visibility revision

Home screen settings now has its own page under Settings, with the existing favorites, hidden-app, default-home and four swipe controls. The shared toolbar, content gutters and compact rows remain; there is no repeated visible page title. Back from Favorites or Hidden apps returns to Home settings, then Back returns to Settings. Interruptions adds Show on Home screen after Enabled. This visibility preference defaults on, persists independently, and ignores the obsolete unused `showQuietOnHome` key on upgrade. Hiding the control leaves Android DND, saved calibration and settings access intact.

All 132 debug JVM tests pass with zero failures/errors/skips. Lint reports zero errors and 18 warnings; both APKs assemble, and the source layout detector reports no findings. Two updated nonvisual phone methods pass on Samsung SM-S911B / Android 16 with zero failures/errors/skips: `BackNavigationLayoutTest#allBackButtonsShareTheSameSafeViewportPositionAndTarget` checks the new page, both child returns, shared geometry and the additional visibility row; `QuietModeTest#homeControlAndSettingsSurviveRecreationWithoutChangingDoNotDisturb` hides the switch, verifies absence after recreation, restores it through Settings and verifies its saved position. Complete local settings and owned Activity configuration are restored; audio, DND and access remain unchanged. Curated XML is under [Home settings and visibility checks](../app/build/qa-current/home-settings-visibility/). The debug app is installed and opened. No screenshots, visual inspection or new performance/native-DND activation check was performed.

### Preceding Detox and phone-control revision

Detox now starts with an Android usage graph and a searchable app table with independent Opening pause and Daily limit cells. The separate Progress page, measurement selection, stored usage history and pause counters are removed. Native closed weekly periods supply daily averages; missing or invalid periods do not become zero or an improvement. Home has no Add favorites prompt, all four swipe directions are configurable, and down defaults to Notifications. Opening pauses have no Cancel/Close action and ignore Back/outside taps. Settings adds separately consented YouTube Shorts/Instagram Reels detection and native phone-color/black lock-wallpaper options.

All 131 debug JVM tests pass with zero failures/errors/skips. Debug lint reports zero errors and 18 warnings; debug and instrumentation APKs assemble. The source layout detector reports no findings. Six scoped device methods pass on Samsung SM-S911B / Android 16:

- `NotificationPanelTest#notificationActionOpensNativeShadeUnderTheAppIdentity`: the actual production helper expands the native shade under the app UID without changing access; Back closes it. The check observes only SystemUI root package/bounds, not notification text or descendants. This verifies expansion, not injected Home-swipe input.
- `BackNavigationLayoutTest#allBackButtonsShareTheSameSafeViewportPositionAndTarget`: shared geometry/spacing, four Home gesture settings, the Detox table and independent cells, plus the black lock-screen confirmation. The check dismisses the preview without applying it or opening native color settings.
- `FavoritesLayoutTest#favoritesShareSearchRowsAndCenterInTheWholeHomeViewport`: shared row bounds, group centering and compact/large-text reachability.
- `QuietModeTest#homeControlAndSettingsSurviveRecreationWithoutChangingDoNotDisturb`: Interruptions settings, calibration, recreation and compact/large-text reachability without changing DND/audio.
- `LauncherFlowsTest#appAndOvernightScheduleEditorsRejectInvalidInput`: validation, independent pause/limit updates and disabling, plus the overnight schedule editor.
- `LauncherFlowsTest#compactPagesAndOpeningPauseRequireAnExplicitChoice`: compact/large-text page reachability, a mandatory pause before and after readiness, Home cancellation safety and explicit handoff only to the data-free fixture.

`DetoxUiTest#usageSetupIsAtTheTopWithoutProgressOrMeasurementRoutes` skips honestly because Usage access is already granted; the test does not revoke it. Curated XML results are under [current nonvisual checks](../app/build/qa-current/detox-home-monochrome/). In-test cleanup restores app settings and owned Activity configuration; audio, DND and permission state remain unchanged. UTP retains the installed app, and the temporary fixture is removed after testing. The final debug APK is installed and opened successfully. No screenshots or visual inspection were performed.

The current feed-ID predicates have host coverage but have not been exercised against personal apps/current upstream versions. Android native history has not been cross-checked against its own settings display. Native grayscale setup, actual wallpaper application and ordinary-user DND activation/exception delivery remain untested; no wallpaper, phone-color setting or permission is changed by these checks. Applying the black lock wallpaper replaces the previous image without saving it. No new signed release or performance result is claimed.

### Preceding shared subpage spacing checks

The broader subpage update moves compact spacing into the shared page, full-page editor, section and disclosure layouts. Body content owns 8dp padding instead of extra parent gaps; field/chip internals remain intact. Switch calibration is left-aligned below its measured toolbar, with 56dp clearance around its draggable edge preview. All 126 JVM tests pass with zero failures/errors/skips; lint has zero errors, 21 warnings and one hint, and the app and instrumentation APKs compile. The three selected phone methods initially stopped waiting for Home: the Activity briefly resumed then was hidden while lock-screen updates were logged. This is not a device pass; a confirmed unlocked-phone rerun is pending. No screenshots or visual inspection were performed.

A test-lifecycle problem was also identified: earlier AGP/UTP runs uninstalled the debug app without keeping its data after each test run. In-test settings-restoration assertions did not cover that later uninstall, so prior statements about preservation apply only inside the instrumentation run. Earlier debug-app local data was cleared and has not been recovered. `android.injected.androidTest.leaveApksInstalledAfterRun=true` is now set; Gradle reports it true, and the new UTP log omits both uninstall flags (protobuf false) and contains no cleanup uninstall commands. The app remains installed after testing. This correction prevents that cleanup behavior in the current toolchain; verify it when upgrading AGP.

### Preceding main-settings spacing checks

The vertical-spacing update also passed `BackNavigationLayoutTest#allBackButtonsShareTheSameSafeViewportPositionAndTarget` on Samsung SM-S911B / Android 16 (one method, zero failures/errors/skips). Plain settings rows, switches and disclosure headers match the measured app-row height; collapsed and expanded settings items are contiguous, including the boundary after the final expanded child. Interruptions rows follow the same rhythm. Shared controls use a 48dp minimum target with 8dp padding, and wrapped labels or details grow naturally. All existing horizontal alignment and Back checks still pass; local settings, audio and DND remain unchanged. All 126 JVM tests pass with no failures/errors/skips, and lint has zero errors, 21 warnings and one hint. The updated debug build was installed and opened; no visual inspection or screenshots were performed. Unrelated form and paragraph spacing remains unchanged.

The settings-alignment update uses one shared content-margin modifier for Home, app search, pages and full-page editors: centered 600dp maximum width and 24dp outer gutters. Switches, disclosure headers, field labels and unframed settings/editor copy align with the app rows' additional 8dp inset. Full-page editors now use the same 12dp gap below the toolbar as search and settings; control interiors and Back targets are preserved.

All 126 JVM tests pass with zero failures, errors or skips; debug lint reports zero errors, 21 warnings and one hint. Two device methods passed on Samsung SM-S911B / Android 16: `FavoritesLayoutTest#favoritesShareSearchRowsAndCenterInTheWholeHomeViewport` and the extended `BackNavigationLayoutTest#allBackButtonsShareTheSameSafeViewportPositionAndTarget`. The latter compares app rows against main settings rows, switches, disclosures, expanded children, Interruptions copy and a Favorites heading, including toolbar spacing and all seven existing Back routes. Favorites retains its compact/large-text coverage; compact Settings scrolling was not separately exercised. Settings, audio levels, ringer mode and DND remain unchanged. The debug APK was installed and opened. No screenshots or visual inspection were performed.

### Preceding layout and access checks

The Home control is now Interruptions: On releases this app's quiet mode, and Off requests Android priority Do Not Disturb, including notification vibration and native allowed exceptions. Its state reflects actual global DND, so other modes can keep interruptions blocked. Android 15+ uses the app-associated implicit mode, initialized through the [public notification-policy API](https://developer.android.com/reference/android/app/NotificationManager#setNotificationPolicy(android.app.NotificationManager.Policy)) to preserve the complete existing policy. Allowed interruptions opens the native settings link for the returned mode, with Android priority/sound settings fallbacks. Normal use leaves sliders unchanged; saved levels from the preceding implementation retain guarded recovery.

All 126 debug JVM tests pass with no failures, errors or skips. Debug lint reports zero errors, 21 warnings and one hint; debug and instrumentation APKs compile. Five targeted instrumentation methods pass on Samsung SM-S911B / Android 16:

- `FavoritesLayoutTest#favoritesShareSearchRowsAndCenterInTheWholeHomeViewport` verifies the saved favorite order, exact shared Home/search row bounds, contiguous touch targets and complete-group centering in the safe Home viewport. A 360dp-high Activity with 200% text verifies clock and favorite reachability without changing global display settings.
- `BackNavigationLayoutTest#allBackButtonsShareTheSameSafeViewportPositionAndTarget` verifies identical 48dp back targets at the safe viewport's top/start across the drawer, pages and editors. It also checks the shared accessible role and enabled click action.
- `ExtraFeaturesTest#returningHomeRestoresClockPositionAfterSearchKeyboardCloses` verifies unchanged clock geometry after returning from search and its keyboard.
- `QuietModeTest#homeControlAndSettingsSurviveRecreationWithoutChangingDoNotDisturb` verifies the missing-access control as a non-checkable access action, its named long-click action, a real held touch opening Interruptions settings before first use, position save/recreation and compact/large-text reachability. This run had no Android policy-access grant; the granted-access first-use introduction branch was not exercised in this revision.
- `AccessSettingsUiTest#allowAccessTargetsTheAppAndShowsItsNativeRowWithoutTestScrolling` verifies that a real short tap on the missing-access Home control opens native Android access settings directly, without acknowledging the introduction. Real short taps on the dimmed Enabled row in Interruptions settings and the existing Allow access action also open the same page, exactly once per action, with the same installed-package highlight arguments. The unique native app row is enabled, clickable and fully onscreen without any native test scrolling or permission interaction.

These methods restore local settings and owned Activity configuration; audio levels, ringer mode, DND and policy access remain unchanged. Compose exposes the permission action's Button role on a same-bounds semantic descendant while its owning click target is a generic View; assertions verify the actual role and actionable state together. No screenshots or visual inspection were performed. The debug update was installed and opened successfully.

Android's [Settings adapter](https://raw.githubusercontent.com/aosp-mirror/platform_packages_apps_settings/android16-release/src/com/android/settings/widget/HighlightablePreferenceGroupAdapter.java) owns the scroll/focus/highlight animation; its transient color was not visually verified, and OEMs can ignore these implementation-specific extras. Actual implicit-mode activation and native exception-link tests require the user's real Android access grant and remain pending; no privileged identity is used for those mutations. These geometry checks do not establish visual acceptance, per-frame animation quality, current performance or behavior on other phones.

### Preceding volume-slider revision

That revision corrected slider activation on Samsung SM-S911B / Android 16. A real-device reproduction failed because setting alarm volume to zero returned one, causing the all-zero verification to roll back every change. Immediate and 250ms readings both returned one; `getStreamMinVolume(STREAM_ALARM)` confirmed that minimum. The retained recovery controller uses each [public slider minimum](https://developer.android.com/reference/android/media/AudioManager#getStreamMinVolume(int)), preserves already-lower muted streams and verifies the exact target. Alarms may still sound.

All 122 debug JVM tests pass with no failures, errors or skips, including the Samsung minimum regression observed failing before the fix. Debug lint reports zero errors, 21 warnings and one hint. `VolumeSilenceNativeTest#switchLowersAndRestoresActualAudioSliders` passed under normal app permissions: the starting ring/notification/system levels were zero, media nine and alarm ten, with vibrate ringer mode and no notification-policy access. Enabling reaches zero for ring/notification/media/system and one for alarms; disabling restores the exact starting levels and ringer mode. DND and policy access remain unchanged. Cleanup uses the controller's route-guarded restoration and retains recovery data if it cannot restore. The debug build was installed and opened successfully. No screenshots or visual inspection were performed; other Android versions/routes, physical alignment, performance and broader accessibility acceptance remain unverified.

Immediately before the audio fix, both position-revision device methods passed: `ExtraFeaturesTest#returningHomeRestoresClockPositionAfterSearchKeyboardCloses` and `QuietModeTest#homeControlAndSettingsSurviveRecreationWithoutChangingDoNotDisturb`. The latter covers edge/height geometry, an uncommitted draft, saved position and recreation persistence; settings and audio state are preserved. These two methods were not repeated for the audio-only correction.

### Preceding clock-aligned switch revision

All 119 debug JVM tests passed with no failures, errors or skips. Debug lint reported zero errors, 21 warnings and one hint; debug and instrumentation APKs assembled. That debug APK was installed and opened on Samsung SM-S911B / Android 16. These results do not verify the latest position editor or update the older signed candidate below.

Two non-mutating device methods pass: `ExtraFeaturesTest#returningHomeRestoresClockPositionAfterSearchKeyboardCloses` verifies identical clock geometry after search/IME return; `QuietModeTest#homeControlAndSettingsSurviveRecreationWithoutChangingDoNotDisturb` verifies the edge switch, centered clock, non-overlap, first-tap explanation and saved acknowledgment, Settings route, recreation, and 360dp / 200% text reachability. The original Home regression shifted the clock 293px; corrected baseline and final bounds match. This is geometry evidence, not per-frame animation or visual acceptance.

The phone runs preserved all settings and left five audio stream levels, ringer mode, DND filter and policy access unchanged. No screenshots or visual inspection were performed. Actual volume mutations and restoration were tested only through a fake backend, including failed persistence, clamping/rollback, route changes, restart restoration and explicit forgetting. Hardware audio changes, additional Android versions/routes, performance and broader accessibility acceptance remain unverified. Android 10–12 refuses external outputs whose active route cannot be verified; route checking and volume writes cannot be atomic with ordinary public APIs.

Raw geometry and read-only control reports are under `app/build/outputs/connected_android_test_additional_output/debugAndroidTest/connected/SM-S911B - 16/`. Earlier records below describe older source or retained signed artifacts.

## Earlier UI redesign — 20 October 2026

Current source replaces the text-only Home with ordered icon-and-label essentials, direct Focus and focused app search, contextual app options, dedicated favorites/measurement pickers, grouped boundaries and native time picking. The optional `favoriteOrder` field preserves existing records and makes reorder-only changes observable and persistent. The updated product direction is documented in the [brief](product-brief.md).

The current debug build passed all 83 JVM tests with no failures, errors or skips, debug lint, APK assembly and Android-test Kotlin compilation. No UI was launched, rendered, captured or visually inspected for this redesign. Device behavior, layout, accessibility and performance remain unverified; the retained signed candidate below predates these source changes.

## Display-name update

Current source and the rebuilt debug APK use Black&White Phone. Debug assembly and debug/release/benchmark main-manifest processing passed. No device check or new signed release build was performed for this branding change. The retained signed artifacts and source fingerprint below predate the rename.

## Retained signed 1.0.2 candidate — 19 October 2026

Version 1.0.2/code 3 adds app hiding, swipe-up search and practical shortcuts alongside Quiet and the complete launcher/focus scope. Default Home remains time, date, favorites, All apps and Settings in a narrow column; the Quiet shortcut stays hidden until enabled. Feature configuration remains behind Settings, including the Home screen disclosure. The signed release build, host tests, lint, artifact checks and instrumentation compilation have passed, with no current device available. APK v2 and all 81 App Bundle content signatures match the expected public certificate.

| Stage | Actual evidence |
| --- | --- |
| Host checks | [Raw release JUnit XML](../releases/candidates/1.0.2/verification/junit-release/) confirms 75 tests, zero failures/errors/skips. [Release lint XML](../releases/candidates/1.0.2/verification/lint-results-release.xml) reports zero errors, 21 warnings and one hint. Android test APK compilation passed. |
| Phone UI/gesture/keyboard/shortcuts | No 1.0.2 device checks have run. The prior UI attempt encountered confirmed keyguard/device lock and the phone later disconnected; USB reconnection/unlock is pending. |
| Native Quiet controller | A scoped real-device pass exists for prior 1.0.1 under adopted `MANAGE_NOTIFICATIONS`. It is historical for current source and does not verify the new features or ordinary consent/exception delivery. |
| 1.0.2 signed candidate | Signed Gradle build, R8/resource shrinking, artifact structure, 16 KB alignment, mapping and 54-dependency notices passed. APK v2 and all 81 App Bundle content signatures match the expected public certificate. The [candidate](../releases/candidates/1.0.2/README.md) is separate from the unchanged stable 1.0.0 delivery; it has not been installed or run on a device. |

Compilation, old passes and an interrupted/locked-device attempt must not count as a current device pass. Gesture/keyboard/shortcut behavior, native consent/exception editing, actual caller delivery and current performance remain unverified.

## Visibility, search and shortcut contracts

`hiddenApps` is an additive v1 settings field containing exact launcher component identities; old records default to an empty set. `swipeUpSearch` is an optional strict boolean, default true. Invalid array members/types must trigger recoverable settings handling rather than coercion. Hiding must preserve favorites, rules, schedules, counters and other settings; the existing focus-consent safety reset still applies when recovering corrupt storage.

Home and normal search filter hidden components, preserving order and distinguishing same-label targets/aliases within a package. Settings → Home screen → Hidden apps restores a target without rebuilding its saved favorite. Hiding is not a restriction on other launch routes. The passing host regressions cover exact identities, migration, round trips, malformed values, failed commits, recovery and preserving unrelated data.

Swipe up requests search with keyboard focus, with an opt-out and visible All apps alternative. Phone/Camera setup resolves native launcher targets and adds/unhides their favorite entries. Tapping the clock requests native Alarms; that intent must survive the normal focus/usage check and any opening pause rather than bypassing them. Gesture conflicts, keyboard focus, missing handlers, actual destinations, accessibility and cancellation still need device checks.

The previous signed 1.0.1/code 2 candidate passed 65 release tests, lint with zero errors/19 warnings/one hint, artifact/signature/alignment/bundle/mapping/notices verification and installation. It is historical for this revision. The current candidate was produced from 59 source files, fingerprint `6760163aed0f68cad9258150dc7b632f5202bd5db78505b11a992df87a78bc15`.

| Signed 1.0.2 artifact | Bytes | SHA-256 |
| --- | ---: | --- |
| [APK](../releases/candidates/1.0.2/black-white-phone-1.0.2.apk) | 2,244,845 | `080da5c32b4019599249f5d3fbe9a1efc6474d18670f34d413f75b02bc073448` |
| [App Bundle](../releases/candidates/1.0.2/black-white-phone-1.0.2.aab) | 3,016,798 | `62718b4c987a4a04968d442c3deb4b1099eff3c129462dde1939a16731d05a1d` |

The candidate keeps matching [mapping](../releases/candidates/1.0.2/mapping.txt), [checksums](../releases/candidates/1.0.2/SHA256SUMS) and [verification](../releases/candidates/1.0.2/verification/) alongside the binaries. The [content-signature record](../releases/candidates/1.0.2/verification/bundle-content-verification.json) confirms all 81 AAB entries; full JAR verifier warnings for the self-signed chain, missing timestamp, POSIX attributes and late-manifest `JarInputStream` behavior are retained. The stable [release files](../releases/README.md) remain unchanged at 1.0.0. No current device evidence is included as a pass.

## Historical Quiet contract (superseded by Focus above)

`Show Quiet on Home` is a local display preference, false by default. Changing it must neither grant policy access, create/activate a DND rule nor disable an active mode. Quiet remains accessible in Settings when the shortcut is hidden; reading state must not create a rule. Persistence/recovery must not turn an OS mode off merely because the display preference changes.

Quiet requires optional Android notification-policy access, separate from Usage/Accessibility access. The app requests no notification-listener, contact or call-log access and does not read notification content or maintain a custom number allowlist.

Global Android DND and the app's owned Quiet mode are separate states. `QuietSnapshot.switchOn` follows known owned state when access is granted: only `ACTIVE` is on; `MISSING`, `DISABLED` and `INACTIVE` are off, even if combined DND remains on. Without access it is off and offers setup, not a claim that global DND is off. Disabling Quiet changes only our mode and can leave another mode/native manual DND active.

For owned `UNKNOWN`, Home offers an actionable status row instead of a switch. Quiet settings explains combined-state uncertainty and provides explicit Turn Quiet on/off actions. Android 10–14 cannot report owned activation, so combined DND is not proof of our rule's activation. API command acceptance is not observed state. Legacy native-manual-off/re-enable behavior has a host regression and still needs device verification.

Native exception capabilities vary:

- Modern supported Modes devices can expose an editor for this app's owned rule.
- Android 10–14 uses shared Android DND exceptions. App/channel and contact/starred-caller choices depend on the device.
- Modern Android without a usable owned-rule editor can only open general DND settings as a fallback; those settings may not alter this mode. Live inheritance/equivalent app allowlisting is not promised.
- Specific callers use Android's available contact exceptions, sometimes requiring a saved/starred contact. Arbitrary unsaved-number exceptions are not implemented or advertised.

These are implementation boundaries, not proof of exception delivery. See the [current Focus contract](product-brief.md#android-focus-switch) and [test scopes](../app/src/androidTest/README.md).

## Historical 1.0.1 native controller evidence

The [curated native report](../app/build/qa-history/pre-extras/candidate-1.0.1/verification/device-quiet-native/) records one passing controller test. Public `UiAutomation` adopted only `android.permission.MANAGE_NOTIFICATIONS`; that satisfied the unchanged production controller access gate on this device. The user's real policy access was false before adoption and false after dropping identity. No native access grant/revocation or settings screen was used.

The [safe state record](../app/build/qa-history/pre-extras/candidate-1.0.1/verification/device-quiet-native/quiet-native/controller.json) confirms:

- No matching pre-existing owned Quiet rule was overwritten; prepare created a disabled rule.
- Owned `ACTIVE` and global `PRIORITY` were observed 17 ms after enabling.
- Owned `DISABLED` and the original global `ALL` filter were observed 31 ms after disabling.
- The created rule was removed, adopted identity dropped and the original global filter/policy access restored.
- One existing readable rule's identity/configuration/activation was preserved. Other rule data was compared only in memory; no names, URIs, contacts, policies or serials were exported.

Timings are observations, not response-time guarantees. This proved the prior controller's OS integration under the test identity. It does not prove ordinary user consent, native exception-editor behavior, allowed app/caller delivery, older Android behavior or current UI acceptance. Home selection, Usage/Accessibility access and production permissions were not changed.

`QuietModeTest` separately exercises shortcut visibility, the accessible Switch, recreation and settings restoration without pressing actual DND. The current compiled UI selection has 11 methods: two smoke, five launcher-flow, one unavailable-tracked-app recovery, one Quiet and two extra-feature methods. It adds hiding/search/shortcut coverage and the pause-to-unavailable-usage-data regression. None has run for 1.0.2; no current passing report exists.

## Historical 1.0.0 checkpoint

The pre-Quiet candidate, proof and raw reports are retained in [pre-Quiet history](../app/build/qa-history/pre-quiet/). Its [release record](../app/build/qa-history/pre-quiet/public-release/release-manifest.json) records 45 release JVM passes, lint with zero errors/17 warnings/one hint, R8/resource shrinking, APK/App Bundle creation, installation, alignment/native structure and signature verification. All 82 AAB content entries were verified with the expected signing certificate. The preserved jarsigner warnings cover late manifest ordering for JarInputStream, POSIX attributes, the self-signed/untrusted chain and no trusted timestamp.

Seven phone UI methods passed for 1.0.0 with twelve actual monochrome PNG/JSON pairs, including a quiet Home, portrait/landscape, all pages at temporary app font scale 2.0, the usage-override/pause regression and unavailable tracked-app recovery. System bars/cutouts/IME were excluded from palette checks; antialiasing gray was allowed. Those results do not verify the current Quiet, hidden-app, gesture or shortcut flows.

Historical optimized phone measurements are [retained with that checkpoint](../app/build/qa-history/pre-quiet/public-release/verification/device-performance/):

| Historical workload | Actual observations |
| --- | --- |
| Touch navigation, 40 visible-route transitions | 548 frames; p50 5.66 ms, p95 24.63 ms, p99 37.85 ms, max 54.49 ms; 43/548 deadline misses (7.85%). |
| Accessibility navigation, same route count | 507 frames; p50 5.78 ms, p95 30.04 ms, max 74.65 ms; 29/507 deadline misses (5.72%). |
| Stopped Activity, native Home visible | 52 ms process CPU over 120,002 ms, equivalent to 0.0433% of one core. |

The phone was USB-powered/charging with protection off; instrumentation and input/semantics overhead were included. These establish neither finished smoothness nor energy/battery drain. An older CPU harness used AndroidX's empty helper, consistent with the earlier blank test pause; the final 1.0.0 CPU test used normal Home and did not capture its private contents. None of these measurements is a fresh 1.0.2 result.

Older Samsung SM-X200 focus and Home-role passes are in [pre-redesign history](../app/build/qa-history/pre-minimal-redesign/). They covered active daily expiry, alias/actual Recents entry, future schedule boundaries and both Home configurations with restoration. Their layouts/routes also predate the current feature.

## Remaining acceptance and release work

Keep these distinct from the scoped native controller pass:

- Broader device acceptance still needs checks against matching source; the scoped nonvisual debug results above do not validate the retained signed candidate.
- Hide/unhide with duplicate labels/aliases, saved-favorite restoration and unchanged rules; swipe enabled/disabled and keyboard focus; Phone/Camera setup and native Alarms through pauses/blocks, including missing-handler/cancellation recovery.
- Focus visibility/recreation and configuration at large text and short landscape sizes; DND access grant/decline/revocation, native manual overrides, other active modes, exception editing/delivery, selected-app enforcement/release and any legacy colors-mode release on devices; voice recognition/cancellation, opt-in upward gesture gating and final simplified search UI.
- Android 10–14 legacy behavior and additional OS/manufacturers; native Home/recovery and full global-focus enforcement through current routes.
- TalkBack, keyboard navigation, split-screen/resizing, system font/animation settings, package changes, launch failures, process death/reboot and essential recovery.
- Overnight/overlapping rules, disabled/edited rules, clock/time-zone/DST transitions, permission loss, notification/IME/shade/lock transitions, and delayed-read cancellation around opening pauses.
- Native usage totals against actual OS records, comparable weekly intervals and accessible graph output; current app code has no separate Progress page or clear-history flow.
- Fresh 1.0.2 frame/CPU observations, cold startup/large catalogs, protection/Quiet on-off overhead, unplugged energy/Doze and longer OEM background behavior. Event-driven source design is not a battery measurement.

Missing permission, unavailable data or incomplete history must remain unavailable rather than zero usage or a passing result. Do not claim native exception support from the presence of an Android intent handler alone.

## Cleanup and publication

The 1.0.0 phone test packages were removed and that cleanup record is historical. Standard AGP removal of the three temporary 1.0.1 QA/fixture/test packages failed with `No connected devices`: the phone disconnected after successful candidate installation. The [historical 1.0.1 cleanup record](../app/build/qa-history/pre-extras/candidate-1.0.1/verification/device-cleanup.json) leaves removal pending until USB reconnection. The earlier signed 1.0.1 production-package candidate remains installed; 1.0.2 has not been installed. Before disconnect, the native Quiet test had already removed only its created rule and restored original DND/policy access. The disconnected tablet's earlier Home/permissions were restored and its QA/fixture inactive, but package removal also remains pending. Production app data and other accessibility services must be preserved.

No version has been publicly released. Publisher ownership/backup of signing keys, real public privacy/support URLs, final naming, Play Accessibility declaration/demo/review and remaining device gates are release dependencies. The free download includes all agreed Android features. Hiding, swipe-up search, practical shortcuts and their settings disclosure are now authorized 1.0.2 work, not claims of completed device acceptance. The future iPhone build is separate.
