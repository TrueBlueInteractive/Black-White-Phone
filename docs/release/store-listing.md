# Android store listing draft

Preparation draft for 1.0.2. Scoped debug search/voice checks pass on one Samsung phone; final signed-build, broader UI/gesture/shortcut and device checks remain pending. Verify every advertised behavior against the final signed build before publishing; this note is not listing copy.

## Name

Black&White Phone™

Working name; confirm store availability and trademark clearance before creating the public listing.

## Short description

A calm launcher with app limits, focus schedules, and private usage insights.

## Description

Give your everyday apps a quieter first screen. Black&White Phone™ brings your chosen essentials together as readable names without app icons, with compact consistent controls around distracting apps.

Choose and arrange the apps that belong on Home through Settings. Find the rest with local Search or its voice microphone and manage boundaries in Detox. Search web or keyboard Search opens your chosen search app or browser. Choose it in Home settings; Automatic works with compatible alternatives when the Google app is unavailable. Speech opens a unique exact app-name match and leaves partial/duplicate matches for selection. Unmatched speech waits for submission unless you separately enable Automatic voice web search after its disclosure. This and Voice search on swipe up are separate options, both off by default in Home settings. White on black throughout, with system text sizing and screen-reader support.

Hide an app from Home/search without losing its favorite or rules, and restore it in Home screen settings. Configure all four Home swipes: defaults open Camera, Phone, Apps and Notifications. Each can instead open Settings or Detox, or do nothing. The clock opens native Alarms where available through the normal limit/pause checks. Hiding changes this launcher, not other routes into an app.

Set Opening pause and Daily limit independently in Detox's searchable app table, or create recurring schedules. Opening pauses require the wait and explicit Open app, without an in-app cancel control. Android Home/backgrounding can abort the pending handoff safely. Calling, system settings and launcher recovery remain accessible.

See Android's existing usage graph at the top of Detox. It shows average daily usage across up to four closed native weekly periods, with comparisons only when adjacent valid periods exist. Missing data stays unavailable. These are Android-recorded app totals, not guaranteed time savings; the app keeps no separate usage history or pause counters.

Home's Focus switch runs your chosen Do Not Disturb and selected-app blocking actions. Hold it or open Settings → Home screen → Focus switch to choose actions while Focus is off. Blocked selections remain restricted until Focus is off, with calling, system Settings and launcher recovery available; other limits and schedules retain their own rules. Do Not Disturb uses Android's priority mode and native allowed exceptions. Focus releases only the control it acquired, so other modes can continue suppressing interruptions. Position the control to match your phone's volume-button location, or hide it with Show on Home screen without changing its active state. Grayscale is not a Focus action; phone color correction remains in Android settings.

Block infinite feeds optionally leaves recognized YouTube Shorts, Instagram Reels, Snapchat Spotlight viewers and limited screens in the global TikTok app after separate consent. TikTok returns Home directly; other recognized viewers use Back with Home as fallback. Other feeds are outside these rules, and app-version or locale compatibility is not guaranteed. See [the exact scope](../feed-blocking.md). Black & white everything opens native phone-color settings and a separate black lock-screen wallpaper action. Applying black wallpaper requires confirmation; the old image is not read, saved or promised restorable.

Launcher settings and focus processing stay on your device. There are no online suggestions; typed drafts stay local until submission. Web searches use your chosen app and its search provider; browsers without native search support open Google results. Inline voice input uses Android’s speech-recognition service, under its provider’s policies. No app list, usage records or focus rules are attached to queries. The recognition provider handles microphone capture and may process speech over its network; first use explains online processing before requesting microphone access, and the app saves no audio. Listening pulses around the microphone and Processing speech holds a steady ring; tap again to cancel further actions while keeping your draft. Cancel cannot undo audio already processed by the provider. The launcher does not request Internet permission and has no account, advertising or remote analytics. Free and open source, with every feature included and no subscription. An optional tip through Google Play supports development and unlocks nothing.

### Optional permissions

Usage access reads Android records for the first-launch total, daily allowances and the Detox graph without storing an app-owned history. Enable app limits sets up Accessibility enforcement using app/window identifiers; daily limits also require Usage access. Feed blocking separately requires its enabled flag and consent version 2 to inspect app, Activity, window and control identifiers; ordinary limit consent does not enable that inspection. Saved version-1 consent and other preferences remain intact, but inspection requires renewed version-2 consent without automatic enablement. Screen text, labels, typed text, messages, videos, screenshots and notification contents are not read or stored by that inspection. A configured notification gesture can use the connected service to open Android's panel without reading it. The launcher remains usable without these permissions, which can be revoked.

Do Not Disturb requires Android notification-policy access and reads no notification content, contacts or call logs. Native exception editors vary by Android version/phone. Color correction is configured in Android; setting black lock wallpaper uses its separate normal wallpaper permission. The app cannot restyle Android's lock-screen clock or widgets.

Opening pauses affect this launcher's entry flow. Daily limits and schedules require the focus service to be connected; daily limits also require Usage access. Android can affect timing or stop the service, and unavailable controls return to setup without deleting saved rules.

## Screenshots to capture from the tested release build

Home with real favorites; search and hidden-app restoration; Detox with actual native usage data or unavailable state and independent pause/limit controls; schedules; Focus actions with actual permission state; voice-search preference and gesture mappings; separate feed consent; native-color and black-wallpaper confirmation routes; supported tablet/large-text/light layouts. These remain future publication assets: use authentic verified screens without fabricated improvements or unsupported compatibility claims.

## Submission preparation

- Privacy policy URL: https://trueblueinteractive.com/black-white-phone/privacy.html
- Supply the publisher's real support contact.
- Set the app's price to free. Google Play does not let a free app become paid later.
- Create three one-time products for tips with the ids `tip_small`, `tip_medium` and `tip_large`, and declare in-app purchases on the listing. Until they exist, Support this project asks only whether to post about the app.
- Link the public source repository in the listing.
- Complete accurate Data safety, content rating, and Accessibility declaration information against the final build.
- Record the real review video using the [Accessibility declaration and recording script](accessibility-declaration.md), showing separate prominent disclosure, acceptance/decline, system enablement, and rule enforcement.
- Finish connected validation and use the publisher-controlled signing identity.

This draft does not establish Google Play approval. Review [Google's Accessibility policy](https://support.google.com/googleplay/android-developer/answer/10964491?hl=en) when preparing the submission.
