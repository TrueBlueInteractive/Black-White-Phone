# Accessibility declaration and recording script

Google Play saved the updated declaration for `dev.blackwhite.phone` on 21 December 2026. Android 1.0.13 (16) was submitted for production review that day.

## Saved answers and supporting details

The updated form covers the optional Support request that can open when a recognized feed is blocked. Play asked for the purposes, a sensitive data answer, the video URL and confirmation of video coverage. The remaining explanations below document the implementation. See [Google Play’s AccessibilityService guidance](https://support.google.com/googleplay/android-developer/answer/10964491?hl=en).

| Field or explanation | Android 1.0.13 (16) |
| --- | --- |
| Accessibility-tool status | **No.** The app is a digital wellbeing launcher. Metadata sets `isAccessibilityTool=false`. |
| API purposes | **App functionality** covers blocking and opening the notification panel. **Developer communications** covers the optional Support message. **Advertising or marketing** covers prompting users to tip, recommend or review the app after a qualifying feed block. The app serves no ads. |
| Collection or sharing of personal or sensitive data through Accessibility | **No.** Accessibility identifiers stay on the device. External support actions receive none of those identifiers. |
| Core feature | Leave a restricted app and explain the active rule. Leave recognized short-video viewers with separate consent. A user who agrees to the updated feed disclosure may occasionally be directed to optional Support on a recognized viewer exit. A mapped Home action can open Android’s notification panel. |
| Why this API | Foreground-window events support enforcement beyond launcher taps. Visible control IDs distinguish supported feed viewers from ordinary app screens. A public global action opens notifications without reading them. Usage records, launching, pauses, colors and wallpaper use separate APIs. |
| Deterministic behavior | Fixed user settings and exact matching rules determine blocking. The disclosed feed exit can also depend on local active days and incomplete support steps. The app does not buy, share, review, send feedback or enter text on the user’s behalf. |
| User control | Decline or dismiss, change rules, and revoke the service directly in Android. Turning off the in-app feed switch requires typing one 99-word passage in a popup and tapping **Turn off blocking**. Revoking Accessibility, switching launchers and uninstalling in Android never require typing. Calling and system Settings remain available. |
| Video | An unlisted, captioned Galaxy S23 recording is linked in Play Console. The video confirmation is checked. The link is kept out of this public repository. |

## What the recording shows

The [device record](../android-validation.md) describes the isolated demo package, release code comparison and phone restoration. The video runs for about 2 minutes 44 seconds.

| Start | Evidence |
| --- | --- |
| 0:00 | First launch and goal selection without granting Usage access |
| 0:18 | Full feed disclosure, refusal, reopening and agreement |
| 0:46 | Android service selection and system permission confirmation |
| 1:02 | Dismissal of the setup Support prompt and explanation of later invitations |
| 1:22 | YouTube Shorts returning to YouTube Home at quarter speed, cropped to the navigation bar |
| 1:35 | In-app turn-off dialog and cancellation with **Keep blocking** |
| 1:42 | Calculator selection, separate Focus disclosure, enforced block and turning Focus off |
| 2:21 | Revocation in Android without typing and the app reporting **Not allowed** |

The separate package had no Play tip offers, so the first Support step shown is sharing. The captions explain the multi-day prompt and notification action. Neither was triggered during filming. The longer checklist below covers additional testing beyond this recording.

**Collection/sharing question:** accessibility-derived app/window/control identifiers and usage records remain local and are not attached to external searches. Autocomplete and INTERNET permission have been removed. Explicit searches use the selected search app or browser; automatic unmatched-speech handoffs require separate consent and default off. The external speech provider may process audio remotely. Absence of the launcher's own Internet permission does not make those external actions offline. Match the live declaration’s data scope and the Data safety responses to these actual flows and the [privacy draft](privacy-policy.md). Google’s definitions distinguish local processing from off-device collection and some on-device transfers. [Official definitions](https://support.google.com/googleplay/android-developer/answer/10787469?hl=en-en)

If categories are required, describe actual app-activity identifiers and processing; do not invent other access. Match the [privacy draft](privacy-policy.md) and [store listing](store-listing.md).

## Implementation facts for the reviewer

- Ordinary limit/schedule and Focus app-block enforcement use `TYPE_WINDOW_STATE_CHANGED` package/Activity identifiers and `GLOBAL_ACTION_HOME`, then open Black&White to explain the block. **Return home** opens the user's selected Android launcher without changing that selection. These routes do not retrieve screen nodes. Only `focusConsent` authorizes that enforcement. Focus app selections are package-based, last until Focus is off and retain the essential-app exclusions; ordinary rules remain independent.
- Metadata declares `canRetrieveWindowContent=true` for the optional feed feature and disables gesture injection. Node retrieval and view-ID reporting require **both** `blockInfiniteFeeds=true` and separate `feedBlockingConsentVersion=2`. Saved version-1 consent and other preferences remain intact, but renewed version-2 consent is required before inspection. Old limit consent does not authorize or automatically enable this access.
- With current feed consent, supported packages receive window-content/scroll events. YouTube Shorts requires the existing two distinct player IDs; Instagram Reels uses its viewer IDs. Snapchat requires the exact `spotlight_container` viewer ID; persistent navigation and Stories do not trigger it. Global TikTok is restricted to `com.zhiliaoapp.musically`, the sampled MainActivity identifier, three required control IDs and absence of two excluded IDs. Normally TikTok goes Home directly and other recognized viewers use Back with Home as fallback. Unknown identifier combinations fall through. The S23 recording verifies the ordinary exit on YouTube 21.50.522. Other versions, locales and clients may differ. Inspection uses only app, Activity, window and control identifiers, without reading event text, labels, typed text, messages, screenshots, feed text/videos or notification contents. See [exact matching rules and evidence](../feed-blocking.md).
- The updated feed disclosure covers a possible Support destination. Accepting it sets `feedSupportAllowed`. Existing version 2 feed consent supports blocking but does not permit this destination. Reconnecting with earlier consent does not add permission. Returning users can deliberately select **Stop Reels and Shorts** again in setup or the goals list and affirm the revised disclosure. The service uses the same viewer match and active-window recheck. If opening Support fails, normal blocking applies. A silent launch failure requires a fresh match before the normal exit.
- Only a recognized blocked feed can trigger an automatic follow-up. Three separate active days in a rolling week are required after the setup invitation, excluding the starting day. After a follow-up or a manual visit to Support, allow at least five days and three new active days within a week, even if the person skipped the prompt. With the revised consent, enabled feed blocking and a connected service, an unlock (`ACTION_USER_PRESENT`) or a recognized feed attempt counts the local date once. An unlock alone cannot display Support. Returning Home neither counts a day nor triggers a follow-up. No notification or additional permission is used.
- [Support history](../../app/src/main/java/dev/blackwhite/phone/data/SupportHistory.kt) stores the start day, latest prompt day, up to three recent local active day numbers and three completion flags. Completing all three steps clears the day numbers. It stores no app, window or feed identifiers, payment amounts, transaction tokens or chosen destination. Automatic prompts skip each completed step and stop when all three are complete. Manual Support remains available.
- Notification expansion uses `GLOBAL_ACTION_NOTIFICATIONS` only on an explicit mapped Home action. Opening its permission route changes neither limit consent nor feed consent. A guarded non-SDK status-bar fallback with the normal permission may be rejected by Android/OEM restrictions.
- Usage access separately reads Android's existing native weekly aggregates and recent events for the Detox graph and daily limits. The app stores no copy of Android’s app usage records, tracked-app list or pause counters. Search drafts stay local until submission and no autocomplete requests exist. No remote analytics, account or developer backend exists.
- Declining limit enforcement does not disable an independently consented feed feature or configured notification action. Each feature retains its own gate; revoking Android Accessibility access disables the service routes. The launcher remains usable and ordinary disabling/uninstalling remains available. Opening pauses cover launcher entry only and retain Android Home/background safety cancellation.
- Each support action requires user input. Google Play processes a tip. The payment flag requires a confirmed purchase, including a payment recovered later. Android’s chooser reports whether a sharing destination was selected. Opening the Play listing or an email draft to contact@trueblueinteractive.com completes the review or feedback step. The app cannot verify submission. The external actions receive no Accessibility identifiers, usage history or search queries.

Sources: [manifest](../../app/src/main/AndroidManifest.xml), [service metadata](../../app/src/main/res/xml/focus_accessibility.xml), [service implementation](../../app/src/main/java/dev/blackwhite/phone/platform/FocusAccessibilityService.kt), [usage repository](../../app/src/main/java/dev/blackwhite/phone/data/UsageRepository.kt), and [permission disclosure text](../../app/src/main/java/dev/blackwhite/phone/ui/OnboardingScreen.kt) and [consent actions](../../app/src/main/java/dev/blackwhite/phone/ui/LauncherApp.kt).

Google requires disclosed, scoped access and user control, including ordinary disabling/uninstalling. These facts do not establish acceptance. [Official sensitive-permission policy](https://support.google.com/googleplay/android-developer/answer/16558241?hl=en)

## Actual in-app disclosure

Limit enforcement has a dedicated **Time for other things** onboarding screen, also reachable from Detox.

> Stop distracting apps when your time is up.
>
> Uses Android Accessibility to read foreground app and window identifiers on this phone. These identifiers are processed locally and are not sent anywhere.
>
> When a daily limit, schedule or Focus app block applies, it leaves that app and opens Black&White with an explanation. Return home opens your chosen Android home app. Daily limits and schedules also work with Focus off.
>
> Screen content is not read for app limits. Feed blocking asks separately. You can turn Accessibility access off anytime.

Actions are **I agree · Open system settings** and **Not now**. Enabling **Block selected apps**, or saving a nonempty Focus app selection, opens this disclosure if enforcement consent or Android Accessibility access is missing. Declining preserves the configured selections and leaves Focus off; trying to activate Focus checks access again. Tapping an unavailable Daily limit cell in Detox offers Grant permission and opens the same setup flow. Daily-limit controls require consent, Usage access and the connected service; schedules and Focus app blocking require consent and the connected service. Opening pauses stay independent. Do Not Disturb uses separate notification-policy access; its setup explains that control and does not activate it. Grayscale activation has been removed; legacy mode release remains recovery only. Voice search uses Android’s SpeechRecognizer service with separate runtime microphone consent, without Accessibility inspection or a recognition Activity popup. The provider may process audio remotely; the app saves no audio. Separate enforcement and global pause rows have been removed. Notification setup separately explains opening the panel without reading contents. Usage access has its own **See where your time goes** screen.

The **Block infinite feeds** screen shown to new users reads as follows.

> We need Android Accessibility permission to close feeds for you.
>
> **Your privacy**
>
> We check app, window and control IDs to spot feeds. These IDs stay on your phone. We never read or save messages, feed text or videos.
>
> **Our app is open source**
>
> Anyone can see how we use this permission and improve the code on GitHub.
>
> **How blocking works**
>
> We use Back or Home to exit Reels, Shorts, Spotlight and supported TikTok feeds. App updates can affect detection.
>
> After three active days, a blocked feed may open Support instead. You can skip it. Completed steps stay hidden.
>
> To stop blocking, type one passage in the app or turn off Accessibility in Android settings.

The open-source row opens the public project on GitHub only when tapped. Viewing the code grants no consent. When Accessibility is already connected, the request reads “Android Accessibility is on. We need your permission to use it for feed blocking.”

First consent uses **I agree · Open system settings** or, when the service is already connected, **I agree · Enable feed blocking**. **Not now** and Back decline. When disconnected, the screen offers **Watch setup tutorial** with a Samsung example. Watching it grants nothing. For users with earlier version 2 consent, ordinary access recovery omits the Support paragraph. Choosing **Stop Reels and Shorts** again brings up the revised disclosure with that paragraph. The recovery action is **Open Accessibility settings** or **Enable feed blocking**. If Android has allowed access without connecting the service, an additional status message explains this.

## Extended device validation and recording script

Use the final signed build on a real device with controlled test apps. Record model, Android version, build, and starting permissions. Preserve the prior launcher. Start with protection disabled and rules off. Keep private messages out of view; never fabricate outcomes or elapsed time.

Show app opening, the entire disclosure, refusal and reopening, consent/system grant, and the feature. Scroll slowly and narrate non-obvious behavior. The system service description cannot substitute for in-app disclosure. [Official video requirements](https://support.google.com/googleplay/android-developer/answer/10964491?hl=en)

1. **Open and decline.** Add an unrestricted controlled favorite through Settings → Home screen → Favorites. With Usage access already granted, tap an unavailable Detox Daily limit cell → Grant permission, show the entire disclosure and choose Not now. Demonstrate Home/search remain usable.
2. **Reopen and accept.** Reopen that Daily limit cell → Grant permission, show its disclosure, choose I agree · Open system settings and enable Black&White Phone focus controls through Android's real confirmation. Return and show the daily-limit controls becoming available.
3. **Grant usage separately.** Without Usage access, choose **Detox → Allow Usage access**. Show **See where your time goes**, **Open usage access settings**, and Android's grant. Return and show the usage graph; Daily limit cells offer permission setup until Accessibility enforcement is ready. Resolve unreadable usage before demonstrating allowances.
4. **Active-session expiry.** Use Detox's independent Daily limit picker for a nonessential controlled app, choosing an allowance above actual recorded usage and leaving its pause off. Keep it open across the threshold. Capture the automatic exit to Black&White's **Daily limit reached** explanation. Show the wait or label cuts; do not press Home to imitate enforcement.
5. **Alternate entry.** Reopen the exhausted app through **Recents** and capture restriction. Also test a notification entry if available; claim only routes actually demonstrated.
6. **Scheduled boundary.** Disable that daily limit. Create a named schedule for today's weekday, starting shortly ahead. Keep the app open across its start and show the schedule explanation. Demonstrate restriction on reentry, then access after the end when no other rule blocks it. Show real time; do not promise exact-second cutoff.
7. **Separate feed consent.** Start with feed blocking off. Choose **Stop Reels and Shorts** in setup or **Settings → Block infinite feeds**. Show the entire disclosure, including the possible Support exit and the single passage required to turn off blocking in the app. Choose **Not now**, reopen it and show the affirmative action. Demonstrate the system grant if needed, a recognized viewer exit, and ordinary screens remaining available. Record the app versions used.
8. **Support destination.** Use a device with the updated consent and genuine qualifying days. Show a recognized viewer opening optional Support and dismiss it with Back without purchasing, posting or sending anything. Explain the three-day threshold, repeat timing and completed steps. Show the ordinary exit again. Demonstrate that earlier version 2 consent alone keeps the ordinary exit, then choose **Stop Reels and Shorts** again to show the revised consent option. Label time cuts. Show that neither unlocking nor returning Home triggers Support.
9. **Turning off feed blocking.** Tap the enabled switch and show the single popup. Demonstrate that **Keep blocking** and Back discard the draft. Reopen it and type the continuous 99-word passage. Show matching letters in green and an incorrect letter in red with an underline, then correct it. Explain that capitals and punctuation are optional. Show that blocking remains active until you tap **Turn off blocking**. Separately demonstrate direct revocation in Android without typing while the in-app switch is still on.
10. **Notifications and recovery.** With the service connected, demonstrate the mapped notification action with controlled notifications and the available Settings and dialer routes without placing a call. After direct revocation, show that the launcher remains usable and daily limits require access again.
11. **Focus app blocks.** With Focus off and enforcement access missing, enable Settings → Home screen → Focus switch → Block selected apps and show the disclosure immediately. Choose Not now, select the controlled fixture and Save; show the disclosure reopening, with the selection retained and Focus still off. Accept and grant Android access. Turn Focus on, open the fixture through Recents and demonstrate Black&White's **Focus switch is on** explanation. Tap **Return home** and show the selected Android launcher. Turn Focus off and verify access returns when no daily limit or schedule blocks it. Demonstrate calling/Settings/recovery remaining available; do not imitate enforcement with Home.
12. **Finish.** Restore temporary rules, permissions and the prior launcher. Retain the authentic video, accessible link and device results. Fix and retest failures before claiming them in submission.

Track further checks in the [validation record](../android-validation.md). Approval was pending at submission.
