# Feed blocking

Block infinite feeds uses local Accessibility metadata to recognise specific short-video screens. It does not remove the destination's page or navigation button. It leaves a recognised page without changing the app's files.

## Recognition

Resource identifiers below are exact and scoped to their owning package. Only visible matching controls count.

| App | Required screen evidence | Action |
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

The user requested implementation without phone testing. Live detection, Snapchat's return destination, TikTok's Home response and preservation of other screens still need real-app checks before claiming device coverage. The earlier disconnected-phone picker/cancellation checks remain a separate pending validation task.

## Consent and validation

The existing setting now requires separate consent version 2 for its expanded app scope. Version 1 preferences still parse and retain the complete saved setup; they do not authorize the expanded inspection. After updating, enable Block infinite feeds and accept the updated disclosure. Limit-enforcement consent does not authorize feed inspection, and ordinary app launching needs neither.

Unit coverage checks exact package boundaries, Snapchat navigation/Stories negatives, every missing TikTok required ID, each exclusion ID, Activity/window provenance and reset, old-consent rejection, and complete preference round trips for both consent versions. Host build and lint results belong in [Android validation](android-validation.md); no phone pass is implied by these tests.
