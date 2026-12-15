# Black & White Phone: initial research

Checked 2026-10-19 against first-party product pages and Android documentation.

The current product scope, including the iPhone app and free public distribution, is defined in the [product brief](product-brief.md). This note records the initial research.

## Initial Android feature selection

The user selected a text home screen, an app list, and favorites. The goal is a simpler, affordable alternative inspired by minimalist phone. We will create our own implementation, name, wording, and visual details; proprietary assets are unnecessary.

Proposed acceptance criteria:

- The user can choose this app as their default home screen.
- The home screen displays favorite apps as accessible text buttons.
- An alphabetical app list opens installed, launchable apps.
- The user can add and remove favorites, which survive app/process restarts.
- Returning Home consistently returns to the favorites screen.
- Removed or unavailable apps cannot crash the launcher.

The initial launcher-only selection excluded focus controls. The current [product brief](product-brief.md) now includes daily app limits, scheduled blocking, opening pauses, and local usage summaries. Notification filtering, per-app grayscale, folders, and renaming remain outside scope. No account, backend, subscription, or remote analytics service is needed.

## What the reference product provides

minimalist phone describes a text-based replacement home screen, favorites, hiding/renaming apps, launch delays, reminders, blocking schedules, notification filtering, and selective grayscale. These are its published feature descriptions, not independently tested behavior or evidence of effectiveness. [Product FAQ](https://faq.minimalistphone.com/en/article/how-does-minimalist-phone-work-10lkqlz/)

Its pricing FAQ lists monthly, annual, and one-time purchase options, with prices varying by region and taxes. Exact Dutch pricing has not been verified in-app, so this research does not establish a euro saving or target retail price. [Pricing FAQ](https://faq.minimalistphone.com/en/article/what-is-the-price-of-minimalist-phone-how-much-will-i-pay-cygfyp/)

## Android feasibility and proposed implementation

**Recommendation, not a confirmed stack decision:** build Android-first using Kotlin and Jetpack Compose. Native platform access fits the selected launcher behavior; a cross-platform layer adds little value to this scope.

Android provides `ROLE_HOME`, which requires user consent. Check role availability before presenting the system request. The launcher activity must handle the Home intent; `ACTION_MAIN` with `CATEGORY_HOME` identifies that entry point. [RoleManager](https://developer.android.com/reference/android/app/role/RoleManager), [Intent reference](https://developer.android.com/reference/android/content/Intent#CATEGORY_HOME)

Discover launchable activities through `ACTION_MAIN` / `CATEGORY_LAUNCHER` and declare the matching narrow `<queries>` intent signature for package visibility. The selected app list does not need a general installed-package inventory or `QUERY_ALL_PACKAGES`. The intent documentation defines launcher entries; Android's visibility documentation supports discovery by intent signature. [Launcher category](https://developer.android.com/reference/android/content/Intent#CATEGORY_LAUNCHER), [Package visibility](https://developer.android.com/training/package-visibility/declaring)

Persist favorites locally, using component identifiers rather than display labels so similarly named apps remain distinct. Preferences DataStore is a suitable small-settings store; this is an engineering recommendation based on Android's guidance. Refresh the app list on resume and handle launch failures when apps disappear. [DataStore](https://developer.android.com/topic/libraries/architecture/datastore)

## REA status

The requested skill is **REA: Reverse Engineer Anything**, maintained at `morluto/rea`. Its Android route inspects APK code using caller-supplied JADX and Java. The skill supplies instructions; the analysis tools require a separate MCP connection or CLI. [Official project](https://github.com/morluto/rea), [REA skill](https://github.com/morluto/rea/blob/main/.agents/skills/reverse-engineer-anything/SKILL.md)

Local checks found no installed REA skill, no connected REA tools, and no `rea` or `jadx` executable on PATH. The user confirmed they do not have an APK yet. The attempted ADB device check failed because this environment could not open its local server socket; device connection status remains unknown. No REA installation or APK analysis has been performed.

Recommendation: implement the selected launcher features using the documented Android APIs. If a specific behavior later needs investigation, obtain an APK from the user's installation, set up the necessary REA tooling, and inspect that behavior. Public product descriptions do not establish how its internal code works.

## Validation still required

Before daily use, test default-Home selection and cancellation, app launching, favorite persistence, app removal, returning Home, large text, and TalkBack on an Android device. OEM gesture navigation and work-profile/private-space behavior need explicit device checks if included in supported use. No APK, device behavior, or proprietary implementation has been inspected yet.
