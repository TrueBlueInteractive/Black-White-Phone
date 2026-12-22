# Feed blocking

Block infinite feeds uses local Accessibility metadata to recognise specific short-video screens. It leaves a recognised page without changing the app's files or removing the destination's navigation button. The normal exits are listed below. A user who accepts the updated disclosure may occasionally see an optional Support page on exit.

## Recognition

Resource identifiers below are exact and scoped to their owning package. Only visible matching controls count.

| App | Required screen evidence | Normal exit |
| --- | --- | --- |
| YouTube (`com.google.android.youtube`) | Both `reel_player_page_container` and `reel_watch_player` | Back, or Home if Android rejects Back |
| Instagram (`com.instagram.android`) | `clips_viewer_view_pager` or `root_clips_layout` | Back, or Home if Android rejects Back |
| Snapchat (`com.snapchat.android`) | `spotlight_container` | Back, or Home if Android rejects Back |
| TikTok (`com.zhiliaoapp.musically`) | Confirmed `com.ss.android.ugc.aweme.main.MainActivity` in the same window; all of `a5u`, `a5z`, `a65`; neither `vma` nor `vmb` | Home |

Snapchat's persistent `ngs_spotlight_icon_container`, preview thumbnails, Stories and ordinary snap views do not identify Spotlight. TikTok needs the complete sampled combination: one matching control, the package name alone or an unknown Activity/window cannot trigger blocking. Its five candidate IDs include the two exclusion IDs, so they must also be queried. An unavailable lookup cannot prove that an exclusion is absent. A fresh active-package/window check precedes the navigation action. TikTok uses Home because its root feed may consume Back instead of leaving.

The TikTok Activity/window association is kept only in memory. It is cleared on unknown/different windows, another app, consent changes, screen-off and service disconnect. Same-window view-class events do not establish a new Activity. No screen text, accessibility labels, messages, notifications, screenshots, videos or browser URLs are inspected or stored.

## Evidence and limits

- Snapchat's exact content-container signal and the persistent-tab exclusion come from [ORBIS's pinned detector](https://github.com/manthanvs/ORBIS/blob/72cbdb77c064ca0bd5e310433520451b9a2f86cf/app/src/main/java/com/orbis/app/surface/SurfaceDetector.kt) and its [negative cases](https://github.com/manthanvs/ORBIS/blob/72cbdb77c064ca0bd5e310433520451b9a2f86cf/app/src/test/java/com/orbis/app/surface/SurfaceDetectorTest.kt). Its author reports a device measurement, without a Snapchat version.
- TikTok's exact conjunction comes from the [bundled short-video rule](https://github.com/Snownamida/touch-grass/blob/53f009865e26df8fd36a3ab2b391b656660b6a5c/app/src/main/assets/default_rules.json), its [matching engine](https://github.com/Snownamida/touch-grass/blob/53f009865e26df8fd36a3ab2b391b656660b6a5c/app/src/main/java/com/snownamida/touchgrass/rules/RuleEngine.kt) and the [11 July 2026 introduction](https://github.com/Snownamida/touch-grass/commit/caae9d2c52d0073dd1090a3507c0697f9e76dff1), which describes rules exported from the author's testing. No TikTok version, locale or original samples are supplied.
- Earlier YouTube/Instagram evidence remains [ORBIS](https://github.com/manthanvs/ORBIS/blob/72cbdb77c064ca0bd5e310433520451b9a2f86cf/app/src/main/java/com/orbis/app/surface/SurfaceDetector.kt), with the [YouTube leftover-view caution](https://github.com/JVSCHANDRADITHYA/NoShorts/blob/main/app/src/main/java/com/noshorts/blocker/ShortsSignals.kt).

These are source-backed signatures, not verified support for every current app version. Missing required identifiers leave the app usable; reused identifiers in a later version could cause false matches. The regional TikTok package, Lite clients, cloned packages, browsers and other feed layouts have no rule. Do not add guessed resource names or copy the global signature to another package without measurement.

On 21 December 2026 the [Galaxy S23 demo](android-validation.md) confirmed that opening Shorts in YouTube 21.50.522 returned to YouTube Home. Other clients, alternate entry points and the multi-day Support redirect still need separate device checks.

## Consent and the optional Support page

Feed inspection requires the enabled setting, a connected Accessibility service and version 2 feed consent. Version 1 preferences remain saved but need renewed consent for inspection. Limit enforcement alone never permits inspection.

The updated feed disclosure explains that a blocked feed may occasionally open Support. Accepting it sets `feedSupportAllowed`. Earlier version 2 consent keeps normal blocking working with the usual exits. Reconnecting Accessibility alone does not grant permission for Support. A returning user can choose **Stop Reels and Shorts** again in setup or the goals list to read and accept the revised disclosure.

After the setup invitation, the app waits for three distinct active days in a rolling seven-day window. The starting day is excluded. With updated consent, blocking enabled and the service connected, a device unlock (`ACTION_USER_PRESENT`) or a recognised feed attempt can count the local date once. **Only a recognised blocked feed can trigger a follow-up.** Returning Home never counts a day or opens Support. Unlocking alone, Settings and Detox cannot trigger a follow-up.

The service must recognise and recheck the viewer using the rules above. If eligible, it can open Black&White Phone’s dismissible Support page instead of the normal exit. A failed launch falls back to the normal exit. If Android silently ignores the launch, the service rechecks the viewer before trying the normal exit. No notification or additional permission is needed.

After a follow-up, manual Support visit or [native review request](android-build.md#testing-google-play-reviews), the next invitation requires at least five days and three new active days within a week. Dismissing an invitation also starts this waiting period. A feed block never requests the Play review card.

Automatic invitations skip tips after a confirmed purchase, sharing after Android reports a destination selection and feedback after a listing or email handoff or the one-time Play review request. They stop when no steps remain. The app cannot verify whether anyone actually sent or posted anything. The [local support history](../app/src/main/java/dev/blackwhite/phone/data/SupportHistory.kt) stores the start and most recent prompt days, up to three recent active day numbers and flags, without app, window, feed, payment or recipient identifiers. **Settings → Support this project** remains available with the full flow.

## Turning off feed blocking

In Settings, tap the enabled **Block infinite feeds** switch. One popup asks you to type a continuous 99-word passage about scrolling habits. Matching letters turn green as you type. Incorrect letters appear in red with an underline. Tap **Find** to select the first typo or move the cursor to a missing letter. After correcting it, **Resume** returns to the end of the draft. Capitalisation and punctuation are optional. The field rejects a paste of the entire passage.

Completing the passage enables **Turn off blocking**. Tap it to confirm. **Keep blocking** and Back discard the draft and leave blocking enabled. You can always revoke Accessibility in Android settings or uninstall without typing.

## Validation

Check recognition and exclusions, foreground changes, consent upgrades, the normal exit fallback, invitation timing and both ways to stop enforcement. Follow the [declaration and recording script](release/accessibility-declaration.md) for a real-device demonstration. Record results in [Android validation](android-validation.md).
