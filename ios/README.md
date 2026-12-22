# Black&White Phone for iPhone

Native SwiftUI app for iPhone running iOS 17.4 or later. Open `ios/BlackWhitePhone.xcodeproj` with Xcode 27 or later and choose the shared BlackWhitePhone scheme.

## What carries over from Android

| Feature | iPhone behavior |
| --- | --- |
| First run | Use Screen Time or pick a daily estimate. See the yearly total in 16-hour waking days, then choose goals. Limits come last. Skip setup is always available. To start over, open Settings → Privacy and help → Repeat setup. |
| Home | Centered time and date, plain favorites and an optional vertical Focus switch. Find Focus switch and Dark mode in Settings → Home screen. Tap the gear or swipe down for Settings. Tap Search or swipe up to find apps. Long lists scroll instead. Add the medium or large Favorites widget to the actual iPhone Home Screen. iOS keeps the system launcher. |
| Favorites | Choose a catalog link, website or named shortcut. Drag to reorder, tap the pencil to edit, uncheck to keep a name off Home, or long-press to delete. Save the list to apply changes. |
| Opening pauses | The app and widget resolve the saved favorite, wait, then require a tap to open. Leaving cancels the pause. Launching directly from another app or the iOS Home Screen bypasses it. |
| Search | The magnifying glass searches saved names, including those off Home. Only tapping Search web hands the query to Google. Use iOS dictation for voice entry and Spotlight for other installed apps. |
| Focus | Choose apps, categories and websites with Apple’s picker. Toggle from the app, widgets, Shortcuts or Control Center (iOS 18+). A Focus Filter can follow an iPhone Focus. The app doesn’t switch Do Not Disturb itself. |
| Detox | Shared daily allowances from 1 to 1,439 minutes, including earlier activity today, and schedules of at least 15 minutes, including overnight windows. Every-day schedules use one monitor. Other schedules use one per start day. |
| Usage | Today and two weeks of completed days on this device. Filter by app, category or website. Missing days stay missing. Preset allowances show remaining time. Custom allowances show time used today. The report extension alone sees measured usage. |
| Monochrome | Save an optional black wallpaper with add-only Photos access, see grayscale status and follow the iOS instructions. |
| Block infinite feeds | iOS 27 can show a Screen Time prompt for Instagram, YouTube, Snapchat and TikTok. The independent whole-app lock is under Settings → Permissions. |

The widget sends an opaque identifier to the main app. An edited, hidden or deleted favorite can’t be launched from a stale widget. A tapped favorite can briefly show Black&White Phone, and an Open App shortcut can also show Shortcuts. Catalog entries are suggestions. Test each destination you use.

On iOS 27 the Focus widget uses [main-app intent execution](https://developer.apple.com/documentation/appintents/intentexecutiontargets). Earlier widgets and the Control Center toggle request foreground execution. Configure the selection in the app first. These actions need verification on a signed device.

## Block infinite feeds

### Try the native apps on iOS 27

1. Open **Settings → Block infinite feeds** and choose Instagram, YouTube, Snapchat or TikTok.
2. Allow Screen Time. In Apple’s picker select only that app. Check its name and tap **Enable**. If it already says **Protection is on**, skip this step. Turn off a whole-app lock under **Settings → Permissions** if needed.
3. Tap **Open** to try it or **Add to favorites** for next time.

### Open directly from Favorites

1. Tap a protected favorite on Home or in the widget. With the original icon, first tap **Continue** on Apple’s [Screen Time shield](https://developer.apple.com/documentation/managedsettings/shieldactionresponse/openparentalcontrolsapp).
2. The guide waits for **OK**. Expand **How it works** for privacy details or to skip the guide on future visits. Accept iOS screen sharing and tap outside the panel. Keep sharing on and use the app in portrait.
3. On detection, sharing stops and Screen Time covers the app. Tap **Close**. There is no countdown. Protection stays on for the next launch.

The [iOS sharing panel](https://developer.apple.com/documentation/screencapturekit/capturing-screen-content-on-ios) requires approval for each new session. The guide appears over your current screen. Cancelling leaves you there with protection on. If iOS keeps the app inactive after approval, it can resume the same request for up to 30 seconds. Leaving before the app opens cancels the request.

To stop sharing manually, tap the iOS capture indicator. Leaving the app normally stops it when the interface disappears. Tap the **Block infinite feeds** switch to suspend or restore all prompts. Tap the label to configure an individual app. **Clear selection** removes its token. Existing Focus and Detox rules operate independently.

### Limits and privacy

This experimental detector looks for Instagram Reels, YouTube Shorts, Snapchat Spotlight and TikTok’s Home feeds. For Reels and Shorts it compares the Home and player icons on the same row. The selected video tab can confirm the player even when its heading disappears. A selected Home tab rules out a matching shelf heading. Detection requires at least three right-side controls that stay in place across consecutive samples. A matching heading also works on layouts where the tab is unclear. If that heading immediately collapses, the second sample needs either the selected player or a familiar navigation bar and at least four controls.

Two familiar navigation icons can keep a visit active while you scroll. YouTube’s navigation labels or wordmark can also confirm the app when icons are unclear. After recognizing YouTube Home, the detector allows up to eight seconds for the hidden toolbar to return. A stable replacement bar still ends the visit promptly. Otherwise the usual two-second recovery window applies. Sustained loss of the interface stops sharing and restores the Screen Time prompt, even without a feed detection. The prompt can show the reason for 45 seconds. You can also check the last message in **Settings → Block infinite feeds → the app name**. Language settings and layout changes can cause missed detections or early stops. Screen Time can cover an app but cannot select another tab in it.

iOS provides full display frames during a session. Up to three times a second, the detector examines the title, right-side controls and bottom navigation locally. It uses Apple Vision for title recognition when controls are present. No screen content is saved or sent. Another app may briefly appear in these regions when switching. The detector ends a session after ten minutes or if frames stall. Unchanged-screen signals keep a healthy session running. Build 23 removes earlier icon data and the timed shield, retaining enabled protections.

Build 22 retires the embedded browser. Old filtered favorites disappear without redirecting their widget links. To remove an earlier sign-in, open **Settings → Privacy and help → Clear old Instagram sign-in**. This option appears on upgrades from earlier versions after setup. It removes only the old website data saved inside Black&White Phone.

## Support

**Settings → Support this project** is the only way to open the support flow. Setup and feed interruptions return directly to the app. Upgrades clear all earlier reminder preferences. Optional tips, sharing and feedback remain available in Settings.

## Verification

Run from the repository root with Node, Python 3 and Swift installed.

```sh
npm test
```

This checks the Xcode target graph, build settings, plists, entitlements, bundled privacy policy, icon and scheme. It parses Swift and runs the portable favorites, migration, support history, feed detection, usage and scheduling tests. Linux also tests feed launches, exits and the real rule stores with simulated Screen Time services. These checks do not compile Apple frameworks.

On an Apple silicon Mac, run the following for the unsigned device build, simulator and rendered widget tests. The [iPhone release workflow](../.github/workflows/ios.yml) runs them for iOS pull requests and manual dispatches. They use no distribution credentials.

```sh
npm run build:device
npm run test:ui
npm run test:widget
```

The simulator runner creates and removes a dedicated iPhone simulator. It captures screenshots and test results under `ios/build/`. Simulator builds allow inspection of the editors with enforcement disabled.

The EAS `device-checked` profile runs the same tests as `simulator-ui` and signs a device build using the local development credentials.

The EAS `simulator-ui` profile runs the Swift checks, UI tests, unsigned device compile and six widget layout checks before packaging the simulator app. The separate device compile covers code excluded from the simulator, including the Screen Time picker. To retrieve the build logs, screenshots and Xcode result bundle, use the build ID printed by EAS.

```sh
npx eas-cli@latest build --platform ios --profile simulator-ui
npx eas-cli@latest build:download --build-id "$BUILD_ID" --all-artifacts
```

## Build for the App Store

Use the linked [Expo project](https://expo.dev/accounts/trueblueinteractive/projects/black-white-phone-ios) from the repository root. Expo runs Xcode in the cloud. The Apple Developer Program Account Holder needs to enable the App IDs and obtain Family Controls distribution approval before an installable ad hoc or App Store build can include Screen Time.

| Target | Bundle ID | Capabilities |
| --- | --- | --- |
| BlackWhitePhone | `dev.blackwhite.phone` | App Groups, Family Controls |
| FavoritesWidget (Favorites, Focus Switch and Control) | `dev.blackwhite.phone.FavoritesWidget` | App Groups |
| ScreenTimeMonitor | `dev.blackwhite.phone.ScreenTimeMonitor` | App Groups, Family Controls |
| UsageReport | `dev.blackwhite.phone.UsageReport` | Family Controls |
| ShieldConfiguration | `dev.blackwhite.phone.ShieldConfiguration` | App Groups, Family Controls |
| ShieldAction | `dev.blackwhite.phone.ShieldAction` | Family Controls |

Use `group.dev.blackwhite.phone` for every target that uses App Groups. Request [Family Controls distribution](https://developer.apple.com/documentation/familycontrols/requesting-the-family-controls-entitlement) for the main app and the four Screen Time extensions. The widget routes Focus actions through the main app. Each target has its own provisioning profile.

For testing on a registered iPhone, sign into the publisher’s Expo account if prompted. Open the device registration page on the test iPhone when the CLI supplies its link, then run the preview build command.

```sh
npx eas-cli@latest device:create
npx eas-cli@latest build --platform ios --profile preview
```

Before distribution approval, the registered development iPhone can run the full Release configuration with Apple Development signing. The local `device-development` profile uses the target profiles and identity referenced by the ignored `credentials.json`. The signing files are kept under the ignored `.release/ios-development/` directory.

```sh
npx eas-cli@latest build --platform ios --profile device-checked
```

For TestFlight and App Store Connect, create the app record, build with the same Apple team, and select the finished production build when running the submission command.

```sh
npx eas-cli@latest build --platform ios --profile production
npx eas-cli@latest submit --platform ios
```

Build numbers and versions are local. Before the next upload, set the same `CFBundleVersion` and `CFBundleShortVersionString` in the app and all five extension plists. The app target includes `PrivacyInfo.xcprivacy` declaring `UserDefaults` (`CA92.1`). Expo runs `npm test` before archiving.

## Before distribution

Follow the [release checklist and physical iPhone test plan](release.md). The in-app [privacy policy](BlackWhitePhone/Privacy.md) must also be published at a public URL for App Store Connect. The app shares the public source repository. The review action needs a published numeric AppStoreID in the main Info.plist.
