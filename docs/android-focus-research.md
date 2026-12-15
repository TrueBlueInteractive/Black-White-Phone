# Android focus features: feasibility

Checked 2026-10-19 against primary Android and Google Play documentation. This is product research; no app or device behavior has been tested.

## Usage summaries

`UsageStatsManager` supports cross-app usage queries after the user grants Usage access in Android Settings; declaring `PACKAGE_USAGE_STATS` alone is insufficient. Aggregated queries can expand the requested period to whole intervals, while raw events remain available only for a few days. Handle missing data and locked-before-first-unlock states explicitly. [UsageStatsManager](https://developer.android.com/reference/android/app/usage/UsageStatsManager)

`UsageStats.getTotalTimeInForeground()` reports foreground time in milliseconds. Foreground time, visible time, and time running a foreground service are distinct metrics. Do not count background music as foreground engagement or describe summed per-app time as exact unique device screen time without checking overlap. [UsageStats](https://developer.android.com/reference/android/app/usage/UsageStats)

**Product recommendation:** store daily summaries locally with coverage and update timestamps. Show selected-app foreground minutes, daily/weekly trends, and change against a comparable complete earlier period. Use an available pre-setup baseline only when coverage permits; otherwise collect the baseline and show an insufficient-data state. Handle midnight, timezone changes, concurrent windows, reboot, and permission gaps before calling a day complete. Report signed changes, including increases. Label pause cancellations and rejected opening attempts as our own recorded interactions. A decrease is observed change, not proof we caused it; cancelled openings do not establish minutes saved.

## Limits, schedules, and opening pauses

Our launcher can evaluate a daily budget or recurring schedule before it launches an app. A configurable, cancelable pause can run in that same flow. **Architectural limit:** these checks alone cannot intercept entry through another app, notifications, or Recents. Launch-only checks also cannot stop an already-open app when a budget expires.

For broader interception, a proposed opt-in `AccessibilityService` can receive window-change events and perform the Home action, then our launcher can explain the applicable rule. The service is enabled explicitly in system Settings. This documents available building blocks, not guaranteed instant blocking across devices or entry routes; active-session expiry needs a running timer and current-state reconciliation. Do not request window-content reading, screenshots, gestures, or notification access for this design. [AccessibilityService](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService)

Inexact alarms can be delayed by Android battery restrictions; exact alarms involve special access and eligibility. Recheck rules when the launcher resumes and when monitored apps change, including after reboot or clock changes. Do not promise exact background cutoff timing before device validation. [Alarm scheduling](https://developer.android.com/develop/background-work/services/alarms)

Ordinary launcher status does not grant package suspension: `setPackagesSuspended()` requires device/profile ownership or an authorized delegate. Avoid an enterprise-management setup for this consumer product. [DevicePolicyManager](https://developer.android.com/reference/android/app/admin/DevicePolicyManager#setPackagesSuspended(android.content.ComponentName,%20java.lang.String[],%20boolean))

## Distribution and release implications

Google Play permits broader Accessibility API uses, including deterministic user-defined automation, but requires declaration and approval. A general launcher must not claim disability-tool status. Provide separate prominent in-app disclosure, affirmative consent, an accurate listing, and the requested review demonstration; use narrower APIs where possible. Approval remains a release dependency. Users must remain able to disable/uninstall the service. [Accessibility policy](https://support.google.com/googleplay/android-developer/answer/10964491?hl=en), [Sensitive APIs policy](https://support.google.com/googleplay/android-developer/answer/16558241)

Keep focus features optional, show when monitoring is inactive, and retain the basic launcher without permissions. Protect Settings, launcher recovery, and calling from accidental blocking. No ads, tracking SDKs, account, or backend are needed. Device tests must cover active-session limits, scheduled transitions, restarts, revoked access, alternate entry routes, and supported manufacturers. Enforcement remains user-controlled and bypassable.
