# App Store release materials

## Listing draft

**Name** Black&White Phone  
**Subtitle** Favorites and focus  
**Category** Productivity

Turn your iPhone Home Screen black and white. Keep the apps you reach for as plain names on a text-only widget, on a black wallpaper, with the rest tucked away in App Library. The app walks you through every step, including grayscale.

Tap a name to open the app. Phone and Camera stay in the Dock, and a few apps, such as Safari, open through an Open App shortcut you set up. Add an opening pause to a favorite when you want time to decide before continuing.

Use Apple’s Screen Time controls to set a daily allowance or a weekly blocking schedule for selected apps. Review reported activity for the last two complete seven-day periods when Screen Time has enough data.

Use Instagram and YouTube without Reels and Shorts. They open inside the app with the endless video feeds removed, while messages, posts and Stories keep working. Lock the real apps so you don’t slip back in.

Turn your Focus switch on from Control Center with an iPhone Focus. Requires iOS 17.4 or later. Screen Time controls require your permission. Free and open source, with no account and no subscription. An optional tip supports development and unlocks nothing.

## Review notes and entitlement description

Black&White Phone is a self-management utility for the individual who uses the device. The app requests individual Screen Time authorization when the user asks to see their real screen time at first launch, or enables app blocking. Open Detox to set a daily allowance. Choose the same individual app using Apple’s picker and save. Weekly schedules are under More, Schedules; manual app blocking is under Focus switch. An iPhone Focus can switch it through the Black&White Phone Focus filter. An active rule uses Managed Settings to place a system shield over the selected app. The user can change or remove their rules and revoke access in iOS settings.

The monitor receives schedule and threshold callbacks. The report extension processes and displays activity inside Apple’s report sandbox. The shield configuration explains the restriction. The shield action closes the shielded app. The app does not request access to untokenized usage data.

Block Reels & Shorts loads instagram.com and m.youtube.com in a WKWebView with CSS that hides Reels and Shorts, and leaves Reels and Shorts addresses. Signing in is optional for YouTube and needs the reviewer’s own Instagram account. Lock the apps uses the same Managed Settings shield for the apps the user picks.

To review Favorites, open Set up Home Screen, choose favorites from the catalog, use **Test launch**, and add a Favorites widget from the iPhone Home Screen. Tapping a widget row opens that app. For a Shortcut route, create a Shortcut with the **Open App** action and enter its exact name. No sign-in is needed.

## Family Controls distribution request

The current iPhone signing team is Abraham Wisman (Individual), team ID `387V64AW7C`. The Account Holder requests Family Controls distribution approval through [Apple’s request form](https://developer.apple.com/contact/request/family-controls-distribution) or the App ID’s Capability Requests tab. Submit for each of these App IDs.

- `dev.blackwhite.phone`
- `dev.blackwhite.phone.ScreenTimeMonitor`
- `dev.blackwhite.phone.UsageReport`
- `dev.blackwhite.phone.ShieldConfiguration`
- `dev.blackwhite.phone.ShieldAction`

Use the following description, with the corresponding extension’s purpose when the form asks for it.

> Black&White Phone helps the adult device owner manage their own iPhone use. The app requests individual Screen Time authorization when they enable Focus. They select apps with Apple’s Family Activity Picker, then configure daily allowances or recurring blocking schedules. Device Activity monitoring applies and removes Managed Settings shields. Usage reports are processed and displayed inside the Device Activity Report extension. The person can edit or delete rules and revoke authorization in iOS Settings.

The monitor handles schedule and threshold callbacks. The report displays private usage summaries. The shield configuration explains an active restriction. The shield action closes the selected app. After approval, verify that the assigned capability supports Ad Hoc and App Store distribution and regenerate the five distribution profiles. [Apple’s entitlement instructions](https://developer.apple.com/documentation/familycontrols/requesting-the-family-controls-entitlement)

## Launch-route compatibility record

Only add confirmed device results to the listing or screenshots. These are test cases for the first signed iPhone build.

| Destination | Route to check | Physical iPhone |
| --- | --- | --- |
| Widget row, no pause | Opens the app directly, or briefly shows Black&White Phone first | Pending |
| Apple apps in the catalog (Mail, Messages, Music, Notes, Photos…) | Catalog app link | Pending |
| Third-party apps in the catalog (WhatsApp, Spotify, YouTube…) | Catalog app link with the app installed | Pending |
| Camera, Phone | A user-created Open App Shortcut | Pending |
| Custom link | HTTPS link in the device’s browser | Pending |
| Instagram without Reels, YouTube without Shorts | Opens the in-app view from the widget | Pending |

## iOS privacy text for the publisher’s policy

Black&White Phone on iPhone stores your favorite names, links or Shortcut names, their order, opening pauses, appearance and the goals you pick at setup on the device. The hours you enter at setup are used once for the on-screen sum and are not saved. The widget reads your selected favorites from a shared container accessible to the app and its extensions. When you open a favorite, iOS receives its link or Shortcut name and hands it off to the destination. The destination app, browser or shortcut controls what happens after that handoff.

If you grant Screen Time access, Apple’s picker supplies privacy-preserving tokens for the apps you choose. The app stores those tokens with your daily allowances and schedules so the device can enforce your rules. Apple’s Screen Time reporting extension calculates and shows usage on the device. The publisher does not receive your favorites, app selections, rules, or Screen Time reports. The app does not have accounts, advertising or analytics. If you leave a tip, Apple’s In-App Purchase handles the payment and the publisher receives no payment details.

Block Reels & Shorts shows Instagram and YouTube’s websites inside the app. Your sign-in and browsing data stay in the app’s web storage on the device, and Instagram, YouTube and Google receive your activity as they would in Safari. The app checks only the page address to keep Reels and Shorts out. It doesn’t read, keep or send what you see or type. The camera and microphone are used only when you choose to take a photo or video to share there.

You can edit or delete your favorites and rules and revoke Screen Time access in iOS Settings. Apple controls its own Screen Time records. If you contact support by email, your email app shows the message before you send it. The publisher receives only the message and information you choose to include. Contact True Blue Interactive at contact@trueblueinteractive.com.

Before submission, publish the iOS privacy text at the policy URL linked in the app, confirm the support URL and review contact in App Store Connect, set the price to free, create three consumable In-App Purchases for tips with the ids `tip_small`, `tip_medium` and `tip_large`, and attach screenshots of the tested iPhone experience. [App privacy details](https://developer.apple.com/app-store/app-privacy-details/) · [Screenshot specifications](https://developer.apple.com/help/app-store-connect/reference/app-information/screenshot-specifications)
