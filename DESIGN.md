---
name: Black&White Phone
description: A modern monochrome Android launcher centered on app names and personal order.
colors:
  paper: "#000000"
  ink: "#FFFFFF"
  surface: "#121212"
  muted: "#B3B3B3"
  stroke: "#2E2E2E"
typography:
  clock:
    fontFamily: "sans-serif"
    fontSize: "48sp"
    fontWeight: 400
    lineHeight: 1.1667
    letterSpacing: "-1sp"
    fontFeature: "tnum"
  favorite:
    fontFamily: "sans-serif"
    fontSize: "18sp"
    fontWeight: 400
    lineHeight: 1.4
    letterSpacing: "0sp"
  headline:
    fontFamily: "sans-serif"
    fontSize: "26sp"
    fontWeight: 500
    lineHeight: 1.2
    letterSpacing: "-0.015em"
  title:
    fontFamily: "sans-serif"
    fontSize: "22sp"
    fontWeight: 500
    lineHeight: 1.4
  body:
    fontFamily: "sans-serif"
    fontSize: "16sp"
    fontWeight: 400
    lineHeight: 1.4
  label:
    fontFamily: "sans-serif"
    fontSize: "15sp"
    fontWeight: 500
    lineHeight: 1.4
  supporting:
    fontFamily: "sans-serif"
    fontSize: "13sp"
    fontWeight: 400
    lineHeight: 1.4
rounded:
  control: "24dp"
  field: "16dp"
  row: "12dp"
  choice: "6dp"
  sheet: "24dp"
spacing:
  compact: "8dp"
  row: "12dp"
  related: "16dp"
  editor: "20dp"
  page: "24dp"
components:
  action-primary:
    backgroundColor: "{colors.ink}"
    textColor: "{colors.paper}"
    typography: "{typography.label}"
    rounded: "{rounded.control}"
    padding: "8dp 16dp"
  action-tertiary:
    backgroundColor: "{colors.paper}"
    textColor: "{colors.ink}"
    typography: "{typography.label}"
    rounded: "{rounded.control}"
    padding: "8dp 16dp"
  field:
    backgroundColor: "{colors.surface}"
    textColor: "{colors.ink}"
    rounded: "{rounded.field}"
    padding: "16dp"
  section:
    backgroundColor: "{colors.paper}"
    textColor: "{colors.ink}"
    padding: "0dp"
  favorite:
    backgroundColor: "{colors.paper}"
    textColor: "{colors.ink}"
    rounded: "{rounded.row}"
    padding: "8dp"
  context-sheet:
    backgroundColor: "{colors.paper}"
    textColor: "{colors.ink}"
    rounded: "{rounded.sheet}"
    padding: "24dp"
---

# Design System: Black&White Phone

## Overview

**Creative North Star: "A calmer phone"**

App names and stable personal order lead the interface. Generous space, restrained type and quiet monochrome surfaces make everyday launching feel direct, while management appears beside the task that needs it. App identities use text throughout Home, search, selection, rules and opening flows.

This record is extracted from current Compose source and the confirmed icon-free direction. Native token units remain `dp` and `sp`; sidecar HTML/CSS examples translate their numeric values to pixels for documentation only. This design record alone does not establish device acceptance; the validation record distinguishes initial onboarding tablet evidence from revised artwork awaiting device checks. The earlier voice-only [finish review](.impeccable/critique/voice-search-finish.md) records ship for the supplied phone captures and source inspection, confirming the incumbent palette, type, field geometry, microphone target and settings-row rhythm without changing this system. That review predates Google suggestion rows and speech auto-actions. The subsequent [Google-search finish review](.impeccable/critique/google-search-finish.md) records ship for the controlled dark-phone capture and source, including the source-only speech safety follow-up. It confirms the existing type, monochrome ground, field/microphone geometry and plain-row treatment without new tokens or visual rules; new light/tablet/enlarged-text captures and TalkBack/audio checks remain outside its scope. Those historical reviews do not validate the new inline speech-service states. The [inline-speech finish review](.impeccable/critique/inline-speech-finish.md) records ship for four dark/light idle/listening phone captures and source inspection, with unchanged palette, type, field geometry and 48dp target. It accepts the incumbent native-toast notice pattern; actual service/audio/permission UI, tablet, enlarged text, TalkBack, reduced motion and animation performance remain outside that review.

**Key Characteristics:**

- App names without app icons.
- Compact, readable type and generous spacing.
- Rounded primary actions and softly filled fields.
- Unframed sections and quiet contextual management.
- Immediate state changes, a smooth search opening and direct manipulation while dragging.

## Permission onboarding

First launch offers to read the person's daily phone time from Android's usage records, with Guess instead as the other choice, counts up what that time adds up to in waking days a year (16 waking hours a day), then asks what they want with as many goals ticked as apply. With Usage access the figure is the daily average of the last seven whole days of app time from Android's usage events, leaving out the Home screen app, Black&White and the system UI; without it, it is arithmetic on the guess. There is no Not now: leaving the app is the way out. Continue first asks for the access the ticked goals need, skipping access already granted, then opens each goal's feature in the order ticked, the next as soon as nothing from the one before is open: default Home then Favorites for the Home screen goal, Usage access and Accessibility then Detox for daily limits, the feed-blocking consent page for Reels and Shorts, and the Focus switch app picker for app blocking, which switches on once app blocking access is in place. Daily limits go last, because Detox has nothing to finish before the next goal would cover it. Goals not yet opened carry on the next time the app opens. The Home screen and its swipe guide show only to people who picked the Home screen goal or made Black&White Android's Home app. Anyone else opens the app on What do you want?, listing every goal with Settings below; picking one runs the same access step and opens its feature, and Back leaves the app. Other access is requested when its feature is first used. Each screen explains why and how, opens Android settings only after its primary action, and offers Not now. Android lets no app open its own Accessibility switch, so opening Accessibility settings shows a short notice with the way to it (Installed apps first on Samsung), and turning the service on brings the person back to the app. App-limit consent names Android Accessibility, foreground app/window identifiers, local processing and returning Home when a rule applies, including limits/schedules with Focus off. The longer disclosure remains in the existing scrolling body. Skips are remembered across restarts. After setup, revoked access leaves the current screen in place. Features expose recovery when used. Saved rules and favorites remain intact. Accessibility consent requires an explicit I agree action. If Android is already connected, I agree · Continue saves consent without reopening native settings. Remembered consent uses connection-specific recovery; feed inspection still requires its separate consent. Setup never grants Android access, enables Do Not Disturb or changes volume itself.

The first-run pages and the What do you want? page carry no illustration, step count or hint text. Each has one heading and its choices, centered between the toolbar and the fixed actions as Home centers favorites, and scrolls when it does not fit. The one supporting line sits on the screen-time question, where it says what is read and that it stays on the phone. Guessing offers four answers. The result is three lines: the time a day, the waking days a year counted up, and its label, with Continue below. Goal rows are tick boxes with a title only; Continue keeps its place and appears once a goal is ticked.

Permission pages use the shared safe-viewport Back toolbar, centered 600dp content frame and 24dp gutters. A short 26sp heading and one benefit sentence explain why to use the feature, followed by permission instructions. The body scrolls independently of the fixed primary and Not now actions at large text sizes. The covered launcher is hidden from accessibility navigation. The monochrome illustrations are decorative. See [asset provenance](docs/assets/onboarding-illustration.md).

When Accessibility is disconnected, the app and feed blocking pages replace the illustration with Watch setup tutorial beneath the benefit sentence. The same row is available from the Notifications prompt and Settings → Permissions. The eight-second Samsung example plays locally on request, with written instructions and pause, resume and replay controls. The main switch is separate from the shortcut switch. Back and Done return to the original disclosure. Watching the tutorial never accepts consent or opens Android settings.

The Block infinite feeds permission page leads with the access it needs. It keeps the title at the top even when Accessibility is already connected. Short sections explain which identifiers stay on the phone and how blocking works. The open-source row explains that anyone can inspect and improve the code. Tapping the row opens the project on GitHub and leaves consent unchanged.

Settings → Permissions opens its own page with the shared Back toolbar, direct Android settings links and current allowed/missing/disconnected states. Saved schedules remain editable while paused and offer app-blocking setup. Remembered Accessibility consent uses Restore/Reconnect app blocking instructions. Microphone failures use the shared contextual sheet with Open app permissions and Keep typing, preserving the draft and requiring another tap to listen after settings. Feed blocking reuses the full-page permission layout with separate consent and no onboarding progress count; remembered consent never bypasses the explanation when Accessibility is missing. Its switch retains the saved choice, explains unavailable access and permits turning the feature off. Contextual menus stay anchored to the bottom system inset while the search keyboard closes; they do not follow keyboard padding.

## Colors

### Primary

**Ink** carries foreground text, functional symbols and primary-action fills. **Paper** is the main background and contrasting content on filled controls. The app uses white on black with no light theme. The feed-blocking confirmation has the sole exception for typing feedback.

### Neutral

**Surface** is ink at 7% over paper, used for fields and quiet interaction feedback. **Muted** is ink at 70% over paper, used for necessary status and supporting text. **Stroke** is ink at 18% over paper, used for quiet chart and control detail. Disabled actions retain their labels at reduced emphasis. Modal sheets use a dimmed backdrop.

**The Monochrome Rule.** Use black, white and grayscale. Reserve green and red for live letter matching in the feed-blocking popup. Underline mistakes so they remain visible in grayscale.

## Typography

Use Android's sans-serif family and system-scaled text. The shared heading style is 26sp medium; editor and sheet titles use 22sp medium. Settings, Home settings and Detox omit repeated page-name titles while keeping meaningful content headings and accessible screen landmarks. Body copy uses 16sp regular, action labels 15sp medium and supporting copy 13sp regular. Shared text at 24sp and above uses 1.2 line height and slightly tightened tracking; smaller copy uses 1.4 line height.

Home uses a 48sp regular clock with a 56sp line height, -1sp tracking and tabular numerals. Home favorites and app search share left-aligned 18sp regular names through AppSearchRow, with 1.4 line height, no tracking adjustment and at least 48dp touch targets. App rows stay readable when names wrap. Every app-search row uses its app label and exact launcher component as its accessibility identity, including unavailable placeholders, without visible identity subtitles. Copy stays limited to labels, observed state, validation and necessary consent, recovery or measurement limits; welcome prompts and coaching are absent.

## Layout

Main content is centered with a readable maximum width of 600dp and 24dp horizontal gutters. Home favorites, main pages, the drawer and full-page editor bodies/footers share these bounds through contentMargins. App rows, settings rows, switches and disclosure headers add an 8dp text inset. Unframed page/help copy, editor headings, selection summaries, form labels and search empty/loading states follow that same text edge; expanded children retain the grid without extra container indentation. Page/editor bodies, sections and expanded disclosures stack without additional child gaps. Standalone copy has 8dp padding, while compound status and summary rows receive padding once around the group. Field interiors retain 16dp padding and an 8dp label gap; chips and chart internals keep their own relationships. Page, drawer and full-page editor frames span the safe window, with BackToolbar at its top edge and bounded content beginning 12dp below. Home and switch calibration also fill the safe window so their controls can reach the physical edges; the clock/date header reserves 56dp on both sides. Calibration's left-aligned scrolling controls sit below the actual toolbar within a 600dp maximum frame, retaining 56dp edge clearance for the draggable preview. Text and action groups wrap. Forms scroll inside persistent headers and save actions, respecting system-bar and keyboard insets.

Home centers the complete personally ordered favorites group in the full safe screen, independently of the clock/date header. The header is measured before list placement, and equal measured header space above and below keeps the group's center stable from its first layout. Overflowing favorites scroll below the fixed header. When the two margins would leave less than 96dp for the list, the header joins the scrolling content. Saved launcher identities key placement. Focus is hidden on Home until Show on Home screen is enabled in Settings → Home screen → Focus switch. Its settings retain Switch position, Enabled and Show on Home screen in that order. Hiding it changes only visibility. The unlabeled vertical control retains a saved physical Left/Right edge and normalized height, with a 26×44dp track inside a 48×56dp touch target. It defaults left at 22% of available travel, outside scrolling content and the Home swipe handler. Calibration uses the same safe viewport and switch component, supports drag, Higher/Lower and accessibility progress actions, and saves only on Save. Back discards the draft; the preview never changes Android mode or audio. Physical edges remain unchanged under RTL. Its accessible name is Focus switch and checked state follows the saved program state. Holding it opens Focus switch settings; the accessibility long-click action has the same name. A short tap runs the chosen actions or opens their required setup. No first-use introduction intervenes. Accessible Home actions follow the saved gesture mappings; Open apps remains available independently. Empty Home stays quiet, and favorites remain editable through Settings.

Home saves the last visible favorite identities and labels in Android's screen state. Restoring Home keeps those names in place while app discovery runs; background refreshes do not replace known favorites with loading copy. Current selection, hiding and order still apply, and a completed catalog replaces saved rows, including removed apps. A fresh launch without saved screen state still needs initial discovery. Saved rows never authorize removing unavailable favorites.

## Elevation & Depth

The interface has no decorative shadows. Related content is grouped by proximity, while fields and quiet interaction states use the subtle surface role. Bottom sheets establish context through position and a dimmed backdrop; the search drawer covers Home as it rises. Filled primary actions and selected controls use strong inversion. Keyboard focus receives a visible foreground stroke.

## Shapes

Primary and tertiary actions use a 24dp radius. Filled fields use a 16dp radius; interactive rows use 12dp. Context sheets round their top corners by 24dp. Checkboxes use a 6dp radius and a visible check; switches use a rounded track with a contrasting moving thumb. App names have no logo or fallback app symbol.

## Components

**Actions.** Filled inversion identifies the main action. Tertiary actions rest on the page and receive a subtle surface fill on press or focus. Shared actions have a minimum 48dp touch target. Disabled actions retain a readable label and unavailable state. Pages, the drawer and full-page editors share BackToolbar at the safe viewport's top edge, with a 20dp arrow in a 48dp target and a 12dp start gutter. Back controls retain Back or the destination name in their accessibility description. Contextual Close controls show an X alone and retain Close in their accessibility description.

**Rows and sections.** Home favorites use AppSearchRow in saved order, matching search's left-aligned 18sp text, 8dp padding and zero gaps. App rows, TextRow, SwitchRow and disclosure headers retain a minimum 48dp target and 8dp vertical padding; ordinary actions use 8dp vertical padding while Back retains its 14dp glyph padding. Settings, Detox and full-page editors form contiguous stacks. Long labels/details grow naturally. Page bodies keep 20dp bottom clearance, and editor footers remain outside the scroll. Drawer, Favorites, schedules, hidden apps and Detox share AppSearchList; launch/selection rows use AppSearchRow, while Detox adds independent Opening pause and Daily limit columns with headings pinned above the app rows during scrolling. Home and drawer rows launch directly; long press opens app options.

**Navigation.** Home's default swipes are left Camera, right Phone, up Apps and down Notifications. Settings → Home screen opens a dedicated page containing Favorites, Focus switch, Hidden apps, default-Home recovery and the four swipe mappings to Apps, Camera, Phone, Notifications, Settings, Detox, a chosen installed app or None. Open app leads to the shared searchable app picker; choosing an app saves its exact component for that direction and the settings row shows its readable name. Cancelling preserves the mapping. Swipe launches retain normal focus and pause checks. It uses the shared margins, compact row rhythm and top Back control, retains the accessible Home settings landmark and has no visible page title; navigation is immediate. Accessible actions follow the saved mappings; Open apps remains available. Empty Home has no Add favorites prompt. The drawer keeps Back left and Settings right. Back controls show only their arrow, with meaningful accessible names, and follow the visited route; outside Home a right swipe performs the same one-step Back action. Search remains in the scrolling list below the toolbar. Reliable recent usage promotes the most-used matching app; unavailable usage preserves catalog order. Settings retains search, while returning Home starts a fresh drawer session. Detox owns the graph, permission controls, Schedules and app controls; there is no Progress destination. Settings is one flat list with no More group: Detox, Home screen, Block infinite feeds, Black & white everything, Permissions, Support this project, Privacy and help, unavailable-favorite recovery when needed and the available version. Privacy and help ends its links with Uninstall. Uninstall opens Android's own confirmation for this app, falling back to app details if unsupported, without confirming removal. While Black&White Phone is the default Home app, Uninstall first asks Keep Reels blocked? (Just switch launcher? when feed blocking is off): Yes, switch launcher only opens Android's Home app choice, and No, uninstall continues. Small choices use contextual sheets with Close and right-swipe Back; dismissal leaves unsaved choices unapplied. Full-page editors retain underlying state and persistent Back/save controls.

The Focus switch starts off with Do Not Disturb selected and app blocking off. Hold Home's control or open Settings → Home screen → Focus switch to choose its actions. Enabled reports the saved Focus program state, independently of global Android DND. Show on Home screen defaults off and changes only visibility. Existing saved visibility choices are preserved. Switch position keeps the existing device-local physical edge and height; calibration never activates a control. Action editing is disabled while Focus is active or Android controls still need release. There is no first-use introduction; its old acknowledgment remains saved only for compatibility.

Do Not Disturb applies Android priority DND with native allowed exceptions and requires Android's Do Not Disturb access. Block selected apps uses package selections and separately disclosed Accessibility enforcement access, covering launcher entry and active apps until Focus is off. Calling, Settings and recovery remain accessible. Daily limits, schedules and opening pauses keep their independent settings; switching Focus off does not clear another restriction. Grayscale selection and activation have been removed. The retained colors controller can only release the exact legacy mode previously acquired by this installation, using saved ownership for recovery; it never activates a new colors mode or reads/changes global color settings.

Focus saves ownership before applying Android effects, rolls back on failure and retains Release Android controls when a release needs retry. It releases only the controls it acquired; pre-existing DND remains active. Saved legacy color-mode ownership is retained solely to release the removed grayscale feature. Native status messages report changes made outside Focus without redefining the saved program state. Turning Focus off clears its app blocks even when native release needs recovery. Normal changes leave volume sliders alone; when legacy saved volumes exist, releasing owned DND restores them first, with Restore previous volumes and Forget still available. When selected Do Not Disturb access is missing, Focus settings expose Allow Do Not Disturb access even while Focus is active. Home marks missing access, preserves the saved program state and allows Focus to be turned off without restoring permission. Allowed interruptions uses the shared chevron TextRow, like Switch position, and opens Android's native exception settings. Android 15+ DND starts with the current Android policy and later exception edits belong to that mode; Android 10–14 uses the shared policy. Other modes may still suppress interruptions and touch haptics may remain.

Support uses external email, store and share-sheet flows. Request a feature / report a bug, in Support this project, drafts an email to contact@trueblueinteractive.com. Review on Google Play, also there, opens the production Google Play listing in the Play app, falling back to the same HTTPS URL in a browser. No share recipient is preselected. These controls retain the house type, spacing and minimum 48dp targets; failed handoffs use the existing native-toast notice pattern. No search queries, usage records or app selections are attached. These actions never automatically send a message, submit a review or confirm removal.

On Android, Google Play controls the native review card. Allow one request after a completed task, at least seven days after setup or the most recent Support prompt. Never prime the card with a question or trigger it from a button. If Play shows nothing, continue silently. Keep the explicit store link available in Settings.

**Support.** End setup with a single optional **Donate?** page. Show it once, after all selected goals have been attempted and at least one has succeeded. Saving favorites, enabling feed blocking, starting Focus with blocked apps or setting a working app control counts. Permission choices alone never trigger it. Opening Support from Settings also counts as seeing the initial invitation. Fetch prices during setup so people can go directly to the amounts. Explain that Black&White Phone is a free, open-source app that helps people scroll less. Use ordinary rows with the tip name and local price from Google Play. If no amounts are available, offer just the share action with the project description. Back and Not now end the flow. A completed or pending tip also ends the flow without another request.

Follow-ups start after three active days within a week, excluding the setup day. Show only unfinished steps when the service blocks a recognized feed with the updated consent. Count each local date once on device unlock or a recognized feed attempt while consented blocking is enabled and connected. Returning Home never counts a day or opens Support. Unlocking alone cannot open it. Wait at least five days and another three active days before the next invitation. Never trigger on a visit to Settings or Detox, a permission request or a notification. Back closes the entire follow-up. Stop prompting once Play confirms a tip, the person picks a share destination and the app has handled the feedback step. Opening a feedback destination or requesting the Play card retires that step from automatic prompts.

Settings → Support this project keeps the longer flow. Center each heading and its choices, with one quiet action below and Back on top. On **Donate?**, paying a tip or choosing Maybe next time leads to Help others detox? If Play returns no offers, start there. Share on social media opens Android’s share sheet with a one-line recommendation and the listing link. The text is in the poster’s own voice and never mentions their phone use. Sharing or choosing Not now leads to Feedback with Review on Google Play, Request a feature / report a bug and Not now. A completed tip shows Thank you and unlocks nothing.

**Fields and selection.** Form fields keep persistent labels, a subtle surface and a foreground focus stroke. App search fields show a transparent 48dp Clear search X while nonempty; clearing resets the query through its normal change handler and cancels drawer voice input. The app drawer shows the plain Search placeholder and a transparent idle microphone with a 48dp Voice search button; its accessible field name remains Search apps or web. App-only editors keep Search and Search apps. Search drafts filter apps locally without online suggestions. When no visible app matches, a shared Search web TextRow shows the query and offers explicit submission; keyboard Search also uses the normal app/browser handoff and launch checks. App-only pickers retain empty-state copy. Dictation opens one unique exact app-name match, ignoring case. Unmatched speech remains editable unless Automatic voice web search was separately enabled; partial/duplicate matches remain for selection. The new Home screen switch defaults off and opens a shared ContextSheet explaining transmission to the selected search app and its provider, misheard/hidden-app names and Cancel’s limits, with Enable and Not now. The drawer offers this disclosure below Search web after unmatched speech. Close, Back and Not now leave it off, and disabling requires no dialog. Inline recognition uses Android’s speech service after microphone permission, without a recognition Activity popup. Listening pulses around the microphone; Processing speech holds a steady ring. The active action is Cancel voice search with its explicit state description. During listening, nonblank interim recognition text replaces the visible query without launching an app or a web search; empty updates leave the draft intact. The [live-text finish review](.impeccable/critique/live-speech-text-finish.md) records ship for the controlled dark-phone state/source delta, with unchanged field geometry, type, palette and microphone target. Providers may omit interim updates. Speech handoff waits for window focus/catalog readiness and consumes only final results once. Partial-name or duplicate final matches remain manual. Cancellation preserves the visible draft without an action. A second microphone tap, typing, leaving, window-focus loss, backgrounding or disposal cancels recognition and queued speech; stale callbacks are rejected. The opt-in Voice search on swipe up setting starts recognition once only for an upward Apps gesture, after the drawer opens, with no restart on return/cancel/recreation. Favorites use the dedicated editor, direct drag ordering, accessible Move up/down and Alt+arrow controls. Detox's pause and limit pickers edit only their respective setting. No tracking checklist or app-owned history/counters are exposed. There is no Dark mode switch. The launcher retains its black background. Checkboxes, switches and chevrons retain explicit states. Focus retains its saved checked state when access is missing; enabling an action opens the required permission setup before activation.

Home screen → Search app uses the shared TextRow with Automatic, the chosen app’s name or App unavailable as its detail. Its ContextSheet explains Automatic and the native-provider/browser fallback, then lists Automatic and installed compatible search apps and browsers through full-width Action controls with persistent selected semantics. Choosing an option saves it and closes the sheet without submitting the search draft. Close, Back and outside dismissal preserve the current choice. Loading or an empty compatible-app list gets the existing supporting-copy treatment. An unavailable selected app or unresolved Automatic search opens the same chooser with a native-toast notice and retains the draft.

**Disclosure.** Detox shows its usage graph only with Usage access granted. Without access, an Allow Usage access chevron row above search opens the existing permission setup, including after onboarding was skipped. Daily-limit cells stay visible with dimmed values until required setup is complete. Tapping a dimmed cell opens a contextual permission sheet with Grant permission leading to the existing setup flow; no separate Enable app limits action appears. Daily-limit controls require consent, Usage access and connected Accessibility enforcement; schedules live in Detox under Schedules and require consent and connected enforcement to run; missing access shows paused status without hiding their controls. Opening pauses remain available independently. There is no separate enforcement or global pause row, and saved rules remain intact after access loss. Detox app names have a muted 13sp subtitle showing today’s nonzero usage (zero has no subtitle), Reading usage… while loading, or Usage unavailable when access or reliable records are missing. Tapping an app name in Detox fills Search with its label; long press opens the shared app menu. Pause and limit cells keep their own actions. When search narrows to one app, the graph and comparison show that app’s usage and name; clearing search or matching several apps shows overall usage. Missing app records remain unavailable. Overall usage excludes Black&White Phone’s own foreground time, including Home, Detox and settings, while retaining native period boundaries. The graph shows average usage per day for up to four closed Android weekly periods; only adjacent valid periods produce a comparison. Increases, unavailable data and zero-baseline limits remain truthful. No local collection period, fabricated zero, saved usage history or causal time-saving claim is shown. Dismiss-only notices use native toasts; validation stays inline and permission setup uses its dedicated full-page flow, while other consent/recovery choices use contextual sheets.

Opening pause uses a smoothly emptying horizontal bar with a small seconds-left/Ready label, bound to the elapsed-time deadline. Cancel opening, Close, Back, outside taps and right-swipe Back discard the pending opening without changing its saved pause. Losing the pause dialog's focus or backgrounding also cancels the opening; another attempt starts the full wait again. Open app remains disabled until ready and rechecks launch safety. Cancellation never causes a later background launch.

Block infinite feeds needs separate consent version 2 and an enabled flag before inspecting app, Activity, window and control identifiers. Exact rules cover YouTube Shorts, Instagram Reels, Snapchat Spotlight viewers and a limited global TikTok signature. Normally TikTok returns Home directly and other recognized viewers use Back with Home as fallback. The revised feed disclosure covers the occasional Support route. Earlier consent leaves the original exits in place. Choosing **Stop Reels and Shorts** again in setup or the goals list lets a returning user review and accept the new option. Text, labels, typed text, messages, screenshots and notifications are not read or stored by this inspection. Existing version-1 consent and other preferences remain saved, but inspection requires renewed version-2 consent without automatic enablement. Limit consent and native notification expansion do not enable it. App-version and locale coverage are not guaranteed; see [scope and evidence](docs/feed-blocking.md). Black & white everything opens native Phone colors and a separate Lock screen action. Global colors have no invented switch state; replacing the lock wallpaper requires a black preview and Apply, with no old-image access or restore promise.

Turning off **Block infinite feeds** opens a single popup with one continuous 99-word passage about scrolling and habits. As the person types, show matching letters in green and incorrect letters in red with an underline. Capitalization and punctuation are optional. Enable **Turn off blocking** only when the passage matches. Require that separate tap to confirm. **Keep blocking** and Back discard the draft and leave blocking on. The user can always revoke the service in Android settings.

**Motion.** App navigation, editors, contextual sheets, control states, disclosure content and list placement change immediately. Opening app search is the sole animated navigation transition: its drawer follows the drag directly and settles over 220ms, with search focus and keyboard requested once fully open. Returning from Settings restores the drawer fully visible on its first frame. Keyboard padding belongs to input screens; Home retains its full layout height while the keyboard closes. Favorites dragging follows the finger and commits or resets immediately. The opening-pause bar continuously reflects its deadline. The microphone pulses only while actively listening, then holds a steady processing ring; its idle state stays still. No other automatic transitions, settling, idle motion or reward effects.

## Do's and Don'ts

- **Do** foreground readable app names and stable personal ordering.
- **Do** use muted state text, generous spacing and functional control states to establish hierarchy.
- **Do** keep permission failures actionable where they affect a boundary.
- **Do** preserve Android Back, keyboard insets, text scaling and accessible touch targets.
- **Do** disclose management and details without hiding the main task or current status.
- **Don't** add app icons or fallback app imagery to launcher content.
- **Don't** add general welcome prompts, coaching copy or visible package/component subtitles outside the specific permission explanations.
- **Don't** add decorative color accents, ornamental cards or a Home navigation dashboard.
- **Don't** turn missing, stale or partial usage data into zero or claim a measured change is time saved.
- **Don't** add automatic animations beyond app-search opening, active-listening feedback and the first-run count-up, or add reward effects.
