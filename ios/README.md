# Black&White Phone for iPhone

Onboarding (`Onboarding.swift`) is three screens: the daily phone time, a count-up of what that time adds up to in waking days a year (16 waking hours a day), then what the person wants (tick all that apply). The first screen offers to read the time from Screen Time, which shows the individual Screen Time prompt, or to guess. With access, the report extension draws the result from last week’s daily average (`YearSumScene`), because only it may read Screen Time; with a guess the app draws the same view (`YearSum`) from the answer. Continue, the only button on the last screen, opens the feature for the goal picked first: Block Reels & Shorts, the Focus switch (which asks for Screen Time access, opens Apple’s picker and blocks the chosen apps on Save), Detox, or Favorites followed by the Home Screen checklist. Each other goal picked opens in turn as soon as the person is back on the main list. The first goal also decides whether the blocking rows or the Home Screen rows lead the main list. Apart from that first screen, Screen Time access is only requested by the feature that needs it.

iOS has no default Home app, so the iPhone version works on the real Home Screen instead of replacing it. The app is a setup companion. Set up Home Screen is a checklist grouped by where each step happens: favorites in the app; the Favorites widget on a page of its own, hidden pages, Phone and Camera in the Dock and large icons on the Home Screen; then a black wallpaper and App Library Only for new apps in Settings. Grayscale (Color Filters) is optional. Progress is saved. Favorites, the placed widget (`WidgetCenter.getCurrentConfigurations`) and grayscale tick themselves the first time iOS confirms them. After that the person's own tick or untick wins, because WidgetKit can't tell a Home Screen widget from one in Today View. Button names that changed between iOS versions (Edit, Done, the Dark mode page) follow the running version. The widget comes in medium and large, plus full-page on iOS 27. Widget rows open their app through the app’s own link; only apps without a dependable link use an Open App shortcut. A favorite with an opening pause routes through the app first.

Screen Time provides daily app limits, recurring blocking schedules, reports and the Focus switch. An iPhone Focus can switch the Focus switch through its Focus filter, so Control Center’s Focus toggle works as the physical switch. The app targets iOS 17.4 and later. New or edited daily limits count usage from earlier that day.

Block Reels & Shorts opens Instagram and YouTube’s websites in the app’s own web view (`FeedsScreen.swift`). iOS doesn’t let an app change another app, so this replaces Android’s Accessibility feed blocking. CSS hides Reels and Shorts links and shelves, and the web view leaves any `/reels/` or `/shorts/` address: Instagram goes Home and a Short plays as an ordinary video (`Shared/FeedSite.swift`). A shared single reel (`/reel/<id>/`) stays open. Lock the apps shields the real Instagram and YouTube apps through its own Managed Settings store, and favorites can open either site directly with `blackwhitephone://feed/instagram` or `…/youtube`.

## Build for the App Store

Use the linked [Expo project](https://expo.dev/accounts/trueblueinteractive/projects/black-white-phone-ios) from the repository root. Expo runs Xcode in the cloud. The Apple Developer Program Account Holder needs to enable the App IDs and obtain Family Controls distribution approval before an installable ad hoc or App Store build can include Screen Time.

| Target | Bundle ID | Capabilities |
| --- | --- | --- |
| BlackWhitePhone | `dev.blackwhite.phone` | App Groups, Family Controls |
| FavoritesWidget | `dev.blackwhite.phone.FavoritesWidget` | App Groups |
| ScreenTimeMonitor | `dev.blackwhite.phone.ScreenTimeMonitor` | App Groups, Family Controls |
| UsageReport | `dev.blackwhite.phone.UsageReport` | Family Controls |
| ShieldConfiguration | `dev.blackwhite.phone.ShieldConfiguration` | App Groups, Family Controls |
| ShieldAction | `dev.blackwhite.phone.ShieldAction` | Family Controls |

Use `group.dev.blackwhite.phone` for every target that uses App Groups. Request [Family Controls distribution](https://developer.apple.com/documentation/familycontrols/requesting-the-family-controls-entitlement) for the main app and each of the four Screen Time extensions. Each target has its own provisioning profile.

For testing on a registered iPhone, sign into the publisher’s Expo account if prompted. Open the device registration page on the test iPhone when the CLI supplies its link, then run the preview build command.

```sh
npx eas-cli@latest device:create
npx eas-cli@latest build --platform ios --profile preview
```

Before distribution approval, the registered development iPhone can run the full Release configuration with Apple Development signing. The local `device-development` profile uses the target profiles and identity referenced by the ignored `credentials.json`. The signing files are kept under the ignored `.release/ios-development/` directory.

```sh
npx eas-cli@latest build --platform ios --profile device-development
```

For TestFlight and App Store Connect, create the app record, build with the same Apple team, and select the finished production build when running the submission command.

```sh
npx eas-cli@latest build --platform ios --profile production
npx eas-cli@latest submit --platform ios
```

Build numbers and versions are local. Before the next upload, set the same `CFBundleVersion` and `CFBundleShortVersionString` in the app and all five extension plists. Expo runs the Swift checks before archiving. Run `npm test` locally when a Swift toolchain is installed. On an Apple silicon Mac, `npm run test:widget` also renders the fitting layout with different heights, font sizes, and names. The optional `simulator` profile archives the Release configuration and retains those layout images as build artifacts.

## Tips

Settings → Support this project (`SupportScreen` in `SettingsExtras.swift`) asks Donate? and lists three consumable In-App Purchases, `tip_small`, `tip_medium` and `tip_large`, with the names and prices set in App Store Connect. A tip unlocks nothing and is finished as soon as it is paid. Paying or choosing Maybe next time leads to Help others detox?, where Share on social media opens the share sheet. Not now leads to Request a feature?, which opens an email draft. There is no review step until the app has an App Store link. Until the products exist the page opens on that second question.

## App links

The catalog in `Shared/FavoriteCatalog.swift` stores each app’s link (`whatsapp://`, `music://`). Camera, Clock, Phone, Safari, Settings and Weather have no dependable public link, so they use an Open App shortcut that the user creates and names. Shortcuts shows briefly when they open, so setup keeps Phone and Camera in the Dock instead. Apple doesn’t document whether a widget link to another app opens that app directly or passes through Black&White Phone, so the app forwards a saved favorite’s link if iOS hands it over.

## Check on a physical iPhone

- With the three tip products created and a sandbox account, open Settings → Support this project. Check the three prices, pay one, check that Thank you appears above Help others detox?, and that the same tip can be paid again on the next visit. Check that Maybe next time leads there too.
- Run onboarding once for each of the four goals (delete the app in between). Each should reach its first action within a minute: Reels opens the Block Reels & Shorts page; Block apps shows the Screen Time prompt, then Apple’s picker, then shields the chosen apps on Save; Limit opens Detox; Home Screen opens Favorites and returns to the checklist. Check the count-up, the same screen with Reduce Motion on, and what VoiceOver reads. Run it once with Show my real number: allow Screen Time and check that the result shows last week’s average, or the no-full-week line on a phone without one; decline once and check that the guess rows follow. Then run it once with several goals picked: the first one picked starts, and going back to the main list opens the next. Check that short pages sit centered and that long ones scroll at the largest text size.
- From onboarding with the Home Screen goal, follow the Set up Home Screen checklist on iOS 17.4, 18, 26 and 27. Check every path and label: Edit or + for widgets, dragging the widget onto a new page, the page dots, the large icon size, the Color wallpaper and Newly Downloaded Apps. Check that favorites, the widget and grayscale tick themselves on return, and that hand ticks survive a relaunch. Record whether tapping a widget row opens the app directly or briefly shows Black&White Phone first.
- On iOS 27, add the full-page Favorites widget. Check that it fills the page and fits more rows than the large one.
- Tap each catalog app with **Test launch**. Record the result in the [release record](release.md) and remove links that fail. Check a Shortcut favorite, a missing Shortcut and a cold app launch from the widget.
- Turn on Grayscale with the Black & white everything steps and the triple-click Accessibility Shortcut.
- In Block Reels & Shorts, sign in to Instagram and YouTube (Google may refuse sign-in in an in-app browser; YouTube still works signed out). Confirm Reels and Shorts tabs and shelves are hidden, the Reels feed and Shorts links leave the viewer, DMs, posts, Stories, a shared reel and photo upload with the camera work, and sign-in survives a relaunch. Turn on Lock the apps and check the shield text when opening the real apps.
- Add the Black&White Phone filter to an iPhone Focus with Block selected apps on. Turn that Focus on and off from Control Center and confirm the Focus switch follows both ways.
- Verify the black app and widget, large text, VoiceOver and widget refresh. Confirm a favorite’s pause expires without opening until **Open** is tapped. Try canceling, dismissing the sheet and leaving the app mid-countdown.
- Deny and revoke Screen Time access. Confirm Favorites stays usable and Focus shows access as unavailable. Reauthorize and reselect protected apps. Verify that Phone, Settings and the companion app can still be reached.
- Create or edit a limit after using a selected app. Check that prior same-day usage counts. Verify threshold shielding during active use, via the system Home Screen, and through a favorite. Check the next local-day reset.
- Exercise overnight start-day attribution, overlapping schedules and limits, ending one rule while another still shields, reboot, clock/time-zone changes, and day rollover. Screen Time callbacks depend on device use and iOS scheduling.
- Compare the Screen Time report with the corresponding on-device Screen Time periods. Missing days and ambiguous device data should report unavailable. Check the daily used and remaining readout for a saved limit.
- Capture the App Store screenshots from the working release candidate once the corresponding flows pass. Use the [listing draft and review instructions](release.md).
