# iPhone release checklist

## Validation status

Version 1.0.1 (26) waits for OK before requesting sharing unless the user skips the guide. The warning can report whether a feed was detected, the app’s controls disappeared, the stream ended, frames stalled or the time limit was reached. YouTube recognition can use partial icon rows and local English or Dutch navigation labels. Automatic support invitations are retired.

The revised detector also compares the Home and video icons and confirms the selected tab against stationary player controls. After identifying YouTube Home it can wait up to eight seconds for a hidden toolbar to return.

The [Apple Vision replay](https://expo.dev/accounts/trueblueinteractive/projects/black-white-phone-ios/workflows/01a29e14-4bff-7c7b-bd7a-b4ba5af25eb6) tested ten Galaxy recordings on a Mac and an iOS 27.2 simulator. Both runs detected all six Shorts and Reels cases and kept all four Home scrolling sessions active. Opening or reopening the tab triggered detection within a second of the tap. One already-playing Reels sequence needed four seconds for the controls to settle. These replays used Android interface layouts and tested the detector decision only.

The [signed iPhone build](https://expo.dev/accounts/trueblueinteractive/projects/black-white-phone-ios/builds/736e9dfa-439c-4cda-8fb8-30e24acd5b29) passed the Release device compile, all seven iOS 27.2 simulator tests with no skips and six widget checks. The local suite passed all 190 simulated session and shield checks. All six development signatures verified offline, and the profiles match build 25. The Expo installer manifest lists 1.0 but delivers the exact verified IPA. All six bundles report 1.0.1 (26). Verify live sharing, Home scrolling, Reels and Shorts entry, and the Screen Time shield on the registered iPhone.

Version 1.0.1 (25) requires a heading and stationary video controls to confirm a feed. It tolerates partial navigation and brief toolbar transitions while scrolling. The Screen Time extension requests a dark material, black background and fully opaque white text. Physical verification is still needed for the system-rendered shield and live scrolling.

The [signed iPhone build](https://expo.dev/accounts/trueblueinteractive/projects/black-white-phone-ios/builds/1d6c350a-903b-46c2-a2f0-9eb1be0c0157) passed all seven iOS 27.2 simulator tests with no skips, six widget checks and 171 local session and shield checks. Replaying 14 synthetic scenarios for Instagram and YouTube against both versions showed that all ten ordinary scrolling cases continued in build 25. Both feed cases blocked and both sustained exits stopped sharing. The installer returned the exact signed archive, all six signatures verified offline and all six development profiles matched build 24.

Version 1.0.1 (24) explains local processing on the Screen Time prompt and while iOS asks for screen access. A protected launch preserves the current screen and waits for an active window after approval. All 157 simulated session and shield checks passed locally, including delayed approval, interrupted launches, cancellation and repeated callbacks.

The [signed iPhone build](https://expo.dev/accounts/trueblueinteractive/projects/black-white-phone-ios/builds/b610fdf3-ad47-437d-a068-da148c2ca974) passed all seven iOS 27.2 simulator tests with no skips and all six widget checks. The simulator opened the guide from an Instagram favorite and verified that cancelling returned to Home. The QR installer delivered the same IPA as the build archive. All six signatures and entitlements verified offline and the development profiles matched the previous install. Expo’s install manifest lists 1.0. The signed app and extensions all report 1.0.1 (24). Verify the system panel and actual feed detection on the registered iPhone.

Version 1.0.1 (23) removes training and the timed shield. The local suite passed all 137 simulated session and shield checks. The [Expo development build](https://expo.dev/accounts/trueblueinteractive/projects/black-white-phone-ios/builds/2b74c7a2-88fd-46cd-8f29-3ce1b016833d) passed seven iOS 27.2 simulator tests with no skips and all six widget checks. The installer returned the same signed IPA as the build archive. Offline checks verified all six signatures, entitlements and development profiles for the test iPhone. Test the changes on a physical iPhone before distribution.

Apple Vision read four synthetic headings on the Mac builder. A separate local geometry check used cropped public App Store images from [Instagram](https://apps.apple.com/us/app/instagram/id389801252), [YouTube](https://apps.apple.com/us/app/youtube/id544007664), [Snapchat](https://apps.apple.com/us/app/snapchat/id447188370) and [TikTok](https://apps.apple.com/us/app/tiktok-videos-shop-live/id835599320). For this check the expected title was supplied separately, so it only tests the control and navigation shapes. The higher-resolution Instagram example matched at seven widths from 360 to 430 points. A smaller compressed example missed. Real feed recognition, handoff and battery use need device testing.

The visual reference is the [Galaxy S23 recording of Android 1.0.13 (16)](../docs/android-validation.md#android-1013-16-accessibility-demo--21-december-2026). Compare first launch and goal selection in the first 18 seconds, and Settings at 1:12. On iPhone, setup finishes at Home. Users can stop protection immediately and open Support from Settings.

## Release gates

- [x] Compile the unsigned Release device app and review the simulator tests, screenshots and widget layouts. The [Xcode workflow](../.github/workflows/ios.yml) and [Expo profile](README.md#verification) run these checks.
- [ ] Check the build number against App Store Connect. Update the app and five extension plists together for each upload. Confirm the final app name and team.
- [ ] Verify the [Family Controls distribution capability](https://developer.apple.com/documentation/familycontrols/requesting-the-family-controls-entitlement) for the five IDs below. Check the profiles for the app and each extension, including the widget’s App Group. See [build instructions](README.md).
- [ ] Publish the [iPhone privacy policy](BlackWhitePhone/Privacy.md) and enter its public URL in App Store Connect. The [current website policy](https://trueblueinteractive.com/black-white-phone/privacy.html) covered Android only on 21 December 2026. Update the public product page before using it as an iPhone share destination.
- [ ] Confirm support and review contact details, privacy disclosures, age rating and screenshots. Create the optional consumables `tip_small`, `tip_medium` and `tip_large` in App Store Connect. Test with the sandbox and include products for review if offered at launch.
- [ ] Complete the device checks below on the actual release candidate. Record the OS, model, build, results and any failures before TestFlight or release.

## Physical iPhone checks

| Scenario | Expected result |
| --- | --- |
| Clean install, denial and skip | No automatic first-use permission alert. A declined Screen Time request leaves the estimate and goals usable. Favorites work independently. Reopening resumes pending goals. |
| Favorites and widget | Add an installed app link, a website and a named shortcut. Test, reorder, edit, hide, delete and relaunch. Check both widget sizes and long names. An outdated widget must never launch a changed destination. |
| Opening pause | Try the app, search and widget. Opening needs a deliberate tap after the deadline. Close, cancel and background each prevent a delayed launch. |
| Feed setup on iOS 27 | Follow [the test steps](README.md#try-the-native-apps-on-ios-27). Reject multiple apps and categories, confirm a single app and cancel permission. Check that the capture indicator clears. Verify that enabling protection requires no training or screen sharing until launch. Repeat for Instagram, YouTube, Snapchat and TikTok. Check different appearances and tab positions. |
| Feed exit | Leave for a neutral screen and check for a prompt end to the capture indicator. Open the target again and verify its prompt returned. Try a hidden bar, switching between protected apps, rotation, screen lock, revoking access, interruption and stopping from the iOS indicator. Check for early stops in messages. |
| Feed entry | Launch each native app from Favorites and its widget with and without a configured opening pause. Leave the guide visible for ten seconds. Confirm sharing waits for OK. Expand How it works, then try Skip this guide and re-enable it from feed settings. From the original icon, test Continue after a cold launch and a warm return. Cancel to leave the gate in place and verify the original screen remains visible. Check that Focus, whole-app locks and active limits take precedence and never get cleared. |
| Sharing panel | Allow sharing and leave the panel open for five seconds if possible. Tap outside it and confirm the chosen app opens exactly once without a second prompt or a trip through Settings. Repeat with a quick approval, a cancelled request and a switch to the Home Screen before launch. Verify that only a completed handoff permits detection. |
| Detection | Enter a feed and check that screen sharing stops and Screen Time covers the app. Verify Close works immediately, Continue requests fresh access and the shield has no timer. Check normal videos, messages, an unchanged screen, hidden headers and battery use. Verify global and per-app switches. |
| Scrolling and contrast | Scroll through Instagram Home and YouTube Home immediately after opening each app. Pass a Shorts shelf, pause on a regular post, then scroll back up. Check that sharing continues until entering Reels or Shorts. If the warning returns early, inspect the last session message under the app’s feed settings. Verify the warning text and both buttons against bright and dark content in both iOS appearances. |
| Upgrade | Update an install that used the old Instagram sign-in. Check that ordinary favorites and armed protections survive, and saved icon samples are removed. Old filtered favorites must disappear and stale widgets must never redirect to another app. Clear old sign-in data from Privacy and help, then check the action disappears. |
| Optional app lock | Open Permissions. Select only Instagram, confirm the lock and check that it takes precedence over opening the app from a favorite. Unlock again. Repeat during Focus and a Detox schedule, then revoke Screen Time access. Verify only the intended lock changes. |
| Onboarding | Check the measured report and the four estimate options. Verify the count-up and Reduce Motion. Select multiple goals in different orders. Limits come last. Completing or skipping the goals should return to Home without a donation, sharing or feedback request. |
| Support | Test a device with products and one without. Confirm tip, sharing and feedback appear in order when available. Skip and Back should require no purchase. Test verifying a tip, cancelling a share and opening a feedback draft. Upgrade with reminders previously enabled and confirm no Support screen appears after setup or a blocked feed. |
| Search | Type, dictate, clear and dismiss without opening a browser. Search web passes only the submitted query. Check plus signs, accents and ampersands. |
| Focus | Allow access, choose individual apps, a category and a site, then tap Start Focus. Verify blocking immediately. Confirm Close on the shield, editing, a cold launch, Shortcuts, both widget placements, the Focus Filter and Control Center on supported iOS versions. |
| Limits | Exceed a small allowance before creating it. Verify prior time counts and the daily threshold resets at local midnight. Test a custom limit, a preset and a shared selection. Change a reached limit in both directions. |
| Schedules | Test an overnight weekend window and an every-day window. Toggle, edit and delete. Verify overlapping limits, manual Focus and other schedules remain independent. Check recovery after a reboot and a time-zone change. |
| Reports | Compare with Screen Time for this device. Check today, complete and incomplete weeks, zero usage, a single app and a multi-item selection. Verify the app can create a limit from that selection. |
| Permissions | Revoke Screen Time during editing, then restore it. Blocking must stop, rules must remain recoverable, and invalid selections must be chosen again. Test Photos denial and retry. Confirm a saved wallpaper is solid black and grayscale status updates on return. |
| Support and accessibility | Test unavailable products, cancellation, pending approval, a completed and a repeated tip. No features require a purchase. Check VoiceOver, largest Dynamic Type, Reduce Motion, landscape, a small phone and a large phone. |

## Listing draft

**Name** Black&White Phone

**Subtitle** Simple Home Screen and Focus

Put the apps you want to use on a quiet, black Home Screen widget. Give them names, arrange them in your own order and add a short pause before opening a distraction.

Turn on Focus to block selected apps, categories or websites. Set daily allowances or a recurring schedule. See today’s Screen Time and compare two weeks of usage privately on your iPhone.

Save a black wallpaper and follow the built-in guide to simplify your icons and switch on grayscale.

Free and open source. No account, ads or subscription. Optional tips support development and unlock nothing.

Requires iOS 17.4 or later. Screen Time controls require permission. Control Center requires iOS 18 or later. Favorites use app links or named shortcuts and open through Black&White Phone.

## App Review notes

The app is for adult device owners managing their own use. No account is needed. Skip setup to go straight to Home. Tap the gear at the bottom right, then Home screen → Favorites. Save a website or an installed app’s link. Add the Favorites widget to the iPhone Home Screen to test launching.

Open Settings → Home screen → Focus switch, allow individual Screen Time access, choose an app in Apple’s picker, then tap Start Focus. Open the selected app to see the shield. Enable Show on Home screen to toggle the block there. Detox provides independent daily limits, recurring schedules and usage reports. Settings → Black & white everything requests add-only Photos access only when saving a black wallpaper. The privacy policy is available offline under Settings → Privacy and help.

On iOS 27, open Settings → Block infinite feeds and follow the steps for one installed app. Select a single app and tap Enable. Tap Add to favorites. Open that favorite from Home or the widget. From the original icon, tap Continue on the shield first. Tap OK on the guide, accept iOS screen sharing and tap outside the panel. Leave sharing on for this visit.

The app checks the title, navigation and video controls on the iPhone. iOS delivers full frames. When switching, another app may briefly occupy these areas. No screen content is saved or uploaded. A detected feed ends sharing and restores the app’s Screen Time shield. Close is available immediately.

Only Settings → Support this project opens tips, sharing and feedback. Tips appear only when the App Store supplies products. The share sheet currently links to the project repository. Add the published numeric AppStoreID to the main Info.plist and verify the review URL before enabling the review action.

## Family Controls distribution request

The Apple Developer Account Holder requests [distribution approval](https://developer.apple.com/contact/request/family-controls-distribution) for each of these App IDs. The development team recorded for this project is Abraham Wisman (Individual), team ID `387V64AW7C`.

| App ID | Purpose |
| --- | --- |
| `dev.blackwhite.phone` | Requests individual access, presents Apple’s picker, saves tokenized selections and applies manual Focus shields. |
| `dev.blackwhite.phone.ScreenTimeMonitor` | Applies and clears rule shields for schedule intervals and daily usage thresholds. |
| `dev.blackwhite.phone.UsageReport` | Calculates and displays Screen Time summaries within the report extension. |
| `dev.blackwhite.phone.ShieldConfiguration` | Explains why the selected app or site is blocked. |
| `dev.blackwhite.phone.ShieldAction` | Handles Close and opens the parent app when the user chooses Continue. |

The separate FavoritesWidget target uses App Groups. The main app performs Focus changes. Users can edit or remove rules and revoke Screen Time permission in Settings.
