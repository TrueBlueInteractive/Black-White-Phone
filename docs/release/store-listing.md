# Android store listing

Google Play received the following en-US name, short and full descriptions, app icon and feature graphic for review alongside Android 1.0.13 (16) on 21 December 2026.

## Name

Black&White Phone: Block Reels

## Short description

Block Reels and Shorts. Open source, with no ads or subscriptions.

## Full description

Black&White Phone is free and open source. No ads, no subscription and no account. All features work without paying. Google Play lists in-app purchases because you can leave an optional tip.

Open Instagram to reply to a friend. Watch the YouTube video you came for. Black&White Phone can close Reels and Shorts while leaving the rest of the app available. You can use the blocker on its own and keep your current Home screen.

Block infinite feeds
• Choose Stop Reels and Shorts during setup. A short video shows you how to enable Android Accessibility.
• The blocker recognizes Instagram Reels, YouTube Shorts, Snapchat Spotlight and supported TikTok feeds. It uses Back or Home to leave the feed. App updates can affect detection.
• To turn blocking off in the app, type one 99-word passage about scrolling habits. Correct letters turn green and mistakes are underlined in red. You can also turn off Accessibility directly in Android settings at any time.

Set screen time limits
• Give individual apps a daily limit or block them on a schedule.
• Add a short pause before opening an app from the launcher.
• Use the Focus switch to silence interruptions, block selected apps or do both.
• See weekly screen time using Android’s usage records.

Try a minimalist launcher
Arrange favorite apps in a text-only list. Hide distractions, search by name or voice and customize four swipe shortcuts. You can also find your phone’s grayscale settings and set a black lock screen wallpaper.

How permissions work
With your permission, Android’s AccessibilityService API checks app and window IDs to enforce blocks and can open the notification panel when you swipe. Feed blocking asks separately to check visible control IDs. These checks stay on your phone. The service never reads messages, typed text, videos or notification contents.

Usage access is needed for daily limits and screen time reports. Your speech provider may process voice searches online. Web searches open in your chosen app or browser.

Support is optional
After setup you can tip, share the app, write a review or suggest a feature. With your consent, a blocked feed can occasionally open this invitation after three active days. You can skip it. Completed steps stay hidden.

Anyone can inspect the code or contribute on GitHub.
https://github.com/TrueBlueInteractive/Black-White-Phone

## Release notes

• Look for the new crossed-out video icon. All features are still free, with no ads or subscriptions.
• A short tutorial shows how to turn on Reels and Shorts blocking and explains what stays on your phone.
• To switch blocking off in the app, type one passage in a popup with live feedback.
• You can tip, share or send feedback after setup. With your consent, a blocked feed can occasionally open Support. Skip it anytime. Completed steps stay hidden.

## Artwork

- [Store icon](../../branding/black-white-phone-512.png) and [SVG](../../branding/black-white-phone.svg). The Android adaptive icon and its monochrome layer use the same path in a 108 dp viewport. The store artwork uses the center 72 dp.
- [Feature graphic](../../branding/play-feature-1024x500.png) and [SVG](../../branding/play-feature.svg). The source uses Fira Sans Medium.
- The seven existing Play screenshots remain unchanged. The earlier feed disclosure screenshot predates the setup tutorial and the new in-app switch-off flow.

## Internal reference for feature and permission checks

The following details are for reviewers and future updates. They are separate from the listing copy.

Choose and arrange the apps that belong on Home through Settings. Find the rest with local Search or its voice microphone and manage boundaries in Detox. Search web or keyboard Search opens your chosen search app or browser. Choose it in Home settings; Automatic works with compatible alternatives when the Google app is unavailable. Speech opens a unique exact app-name match and leaves partial/duplicate matches for selection. Unmatched speech waits for submission unless you separately enable Automatic voice web search after its disclosure. This and Voice search on swipe up are separate options, both off by default in Home settings. The launcher uses white text on black, with system text sizing and screen-reader support.

Hide an app from Home/search without losing its favorite or rules, and restore it in Home screen settings. Configure all four Home swipes: defaults open Camera, Phone, Apps and Notifications. Each can instead open Settings or Detox, or do nothing. The clock opens native Alarms where available through the normal limit/pause checks. Hiding changes this launcher, not other routes into an app.

Set Opening pause and Daily limit independently in Detox's searchable app table, or create recurring schedules. Opening pauses require the wait and explicit Open app, without an in-app cancel control. Android Home/backgrounding can abort the pending handoff safely. Calling, system settings and launcher recovery remain accessible.

See Android's existing usage graph at the top of Detox. It shows average daily usage across up to four closed native weekly periods, with comparisons only when adjacent valid periods exist. Missing data stays unavailable. These are Android-recorded app totals, not guaranteed time savings; the app keeps no separate usage history or pause counters.

Home's Focus switch runs your chosen Do Not Disturb and selected-app blocking actions. Hold it or open Settings → Home screen → Focus switch to choose actions while Focus is off. Blocked selections remain restricted until Focus is off, with calling, system Settings and launcher recovery available; other limits and schedules retain their own rules. Do Not Disturb uses Android's priority mode and native allowed exceptions. Focus releases only the control it acquired, so other modes can continue suppressing interruptions. Position the control to match your phone's volume-button location, or hide it with Show on Home screen without changing its active state. Grayscale is not a Focus action; phone color correction remains in Android settings.

With your permission, **Block infinite feeds** uses Android Accessibility to leave recognized YouTube Shorts, Instagram Reels, Snapchat Spotlight and some global TikTok screens. Usually TikTok goes Home and other viewers go Back, with Home as a fallback. If you agree to the updated disclosure, a blocked feed can occasionally open a dismissible Support page instead. Earlier consent keeps the usual exits. Choose **Stop Reels and Shorts** again from setup or the goals list to review this option. Detection can change with app updates. See [the exact scope](../feed-blocking.md).

To turn off feed blocking in the app, type one 99-word passage about scrolling habits in a popup. Matching letters turn green and mistakes appear in red with an underline. Capitals and punctuation are optional. Choose **Turn off blocking** to confirm or cancel with **Keep blocking** or Back. You can always disable Accessibility directly in Android settings or uninstall without typing.

Black & white everything opens native phone-color settings and a separate black lock-screen wallpaper action. Applying black wallpaper requires confirmation; the old image is not read, saved or promised restorable.

Launcher settings and focus processing stay on your device. There are no online suggestions; typed drafts stay local until submission. Web searches use your chosen app and its search provider; browsers without native search support open Google results. Inline voice input uses Android’s speech-recognition service, under its provider’s policies. No app list, usage records or focus rules are attached to queries. The recognition provider handles microphone capture and may process speech over its network; first use explains online processing before requesting microphone access, and the app saves no audio. Listening pulses around the microphone and Processing speech holds a steady ring; tap again to cancel further actions while keeping your draft. Cancel cannot undo audio already processed by the provider. The launcher does not request Internet permission and has no account, advertising or remote analytics. Free and open source, with every feature included and no subscription. Tips through Google Play are optional.

After setup, you may see a support invitation. Only a recognized blocked feed can trigger a follow-up, after three active days within a week. With the updated consent and feed protection active, an unlock or a recognized feed attempt can count a day. Returning Home never counts a day or opens Support. Further invitations require at least five days and another three active days within a week. You can skip any step. The app remembers completion on this phone and stops asking once you have tipped, chosen a sharing destination, and opened the review page or feedback draft. **Settings → Support this project** remains available.

### Optional permissions

Usage access reads Android records for the first-launch total, daily allowances and the Detox graph without storing an app-owned history. Enable app limits sets up Accessibility enforcement using app/window identifiers; daily limits also require Usage access. Feed blocking separately requires its enabled flag and consent version 2 to inspect app, Activity, window and control identifiers; ordinary limit consent does not enable that inspection. Saved version-1 consent and other preferences remain intact, but inspection requires renewed version-2 consent without automatic enablement. Screen text, labels, typed text, messages, videos, screenshots and notification contents are not read or stored by that inspection. A configured notification gesture can use the connected service to open Android's panel without reading it. The launcher remains usable without these permissions, which can be revoked.

Do Not Disturb requires Android notification-policy access and reads no notification content, contacts or call logs. Native exception editors vary by Android version/phone. Color correction is configured in Android; setting black lock wallpaper uses its separate normal wallpaper permission. The app cannot restyle Android's lock-screen clock or widgets.

Opening pauses affect this launcher's entry flow. Daily limits and schedules require the focus service to be connected; daily limits also require Usage access. Android can affect timing or stop the service, and unavailable controls return to setup without deleting saved rules.

## Screenshots to capture from the tested release build

Home with real favorites; search and hidden-app restoration; Detox with actual native usage data or unavailable state and independent pause/limit controls; schedules; Focus actions with actual permission state; voice-search preference and gesture mappings; separate feed consent, occasional Support exit and typing confirmation; native-color and black-wallpaper confirmation routes; supported tablet/large-text/light layouts. These remain future publication assets: use authentic verified screens without fabricated improvements or unsupported compatibility claims.

## Submission preparation

- Privacy policy URL: https://trueblueinteractive.com/black-white-phone/privacy.html
- Supply the publisher's real support contact.
- Set the app's price to free. Google Play does not let a free app become paid later.
- Verify the three [one-time tip products](../android-build.md#testing-tips) have active Buy options and declare in-app purchases on the listing. When offers are unavailable, verify that completed steps stay hidden in follow-ups. Manual Support should still offer sharing and review or feedback.
- Link the public source repository in the listing.
- Check Data safety and content rating against the final build. The [Accessibility declaration and Galaxy S23 video](accessibility-declaration.md) were saved in Play Console on 21 December 2026. The video shows the setup Support prompt and explains the later trigger in captions.
- Finish connected validation and use the publisher-controlled signing identity.

See [Google's Accessibility policy](https://support.google.com/googleplay/android-developer/answer/10964491?hl=en) when preparing future submissions.
