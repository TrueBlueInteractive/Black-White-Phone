# iPhone focus features: feasibility

Feasibility notes checked 2026-10-19 against Apple documentation. See the [iPhone build and device checklist](../ios/README.md) for current implementation and release steps.

## Limits and scheduled blocking

Use Family Controls **individual authorization** for adults managing their own device. Users can revoke access in Settings and delete the app. These are voluntary controls, not tamperproof parental controls. Declining or revoking access must leave favorites usable and clearly mark focus features unavailable. [Individual authorization](https://developer.apple.com/documentation/familycontrols/authorizationcenter/requestauthorization(for:)), [Apple's authorization walkthrough](https://developer.apple.com/videos/play/wwdc2022/110336/)

Use the system Family Activity Picker for protected app selection. Its privacy tokens are separate from favorites' URLs/Shortcuts; do not promise an automatic mapping between them. [Family Activity Picker and opaque tokens](https://developer.apple.com/videos/play/wwdc2021/10123/)

Daily usage thresholds and recurring schedules are supported through Device Activity. A monitor extension applies/removes Managed Settings shields when a threshold or schedule boundary is reached. A shield covers the selected application when opened; it is more than blocking our own widget links. [Monitor extension and shielding](https://developer.apple.com/documentation/deviceactivity/deviceactivitymonitor), [Schedules](https://developer.apple.com/documentation/deviceactivity/deviceactivityschedule)

For a daily allowance created or edited mid-day, `includesPastActivity: true` counts earlier OS-recorded activity within the monitoring interval. Use a local-midnight interval; Apple notes that non-hour-aligned starts can count back to the beginning of that hour. Require SDK/OS availability during implementation rather than silently granting a fresh daily budget after an edit. [Past-activity semantics](https://developer.apple.com/documentation/deviceactivity/deviceactivityevent/includespastactivity)

Calendar callbacks occur when the device is in use, not necessarily at the exact wall-clock instant. Handle monitoring errors and reconcile overlapping limits/schedules without clearing unrelated restrictions. Test reboot, overnight intervals, time-zone/DST changes, revoked permissions, and an already-open target app. These checks are engineering requirements, not verified behavior. [Device Activity Center](https://developer.apple.com/documentation/deviceactivity/deviceactivitycenter), [Monitoring errors and time zones](https://developer.apple.com/documentation/deviceactivity/deviceactivitycenter/startmonitoring(_:during:events:))

## Usage and impact

The globally applicable v1 approach is a Device Activity Report extension displaying OS-reported usage and comparisons. Its sandbox prevents network requests and moving sensitive report data outside the extension. Do not send raw or derived report totals to the main app, App Groups, widgets, analytics, or a backend. App-owned rule settings are separate from report usage data. [Report privacy boundary](https://developer.apple.com/documentation/deviceactivity/deviceactivityreport)

Recommendation: compare the latest seven complete days with the preceding seven, using the same selected apps/device and available source data. Compute and render within the report extension. Show dates, last update, and unavailable/incomplete states; never substitute zero for missing data. Do not promise permanent saved starting-week totals or lifetime history. Filters permit date/device/app selection but the cited documentation does not guarantee lifetime retention. Reduced measured usage is an observation, not proof the app caused it. [Report filters](https://developer.apple.com/documentation/deviceactivity/deviceactivityfilter)

Do not label `numberOfPickups` as all app openings: Apple defines it as pickups made directly to an application. [Metric definition](https://developer.apple.com/documentation/deviceactivity/deviceactivitydata/applicationactivity/numberofpickups)

Current Apple APIs also offer direct data access/export through `DeviceActivityData.activityData(filteredBy:using:)`, requiring `approvedWithDataAccess` and the additional Family Controls App and Website Usage entitlement. Production access requires both an EU-located device and an EU Apple Account region. This is a separate regional capability, not a basis for worldwide v1 promises. [Data access and regional conditions](https://developer.apple.com/documentation/deviceactivity/deviceactivitydata/activitydata(filteredby:using:)), [Additional entitlement](https://developer.apple.com/documentation/bundleresources/entitlements/com.apple.developer.family-controls.app-and-website-usage)

## Opening pause and release dependencies

Recommendation: pause inside our app before handing off a supported favorite opened through our widgets/catalog. Offer cancel and explicit continue; do not auto-open after a timer. Other launch routes bypass this pause. Screen Time shields enforce limits/schedules separately; the documented APIs do not establish a universal arbitrary countdown intercepting every launch. Newer SDKs document opening the controlling app from a shield action, which needs its own availability and device validation if later adopted. [Shield action responses](https://developer.apple.com/documentation/managedsettings/shieldactionresponse)

Public distribution requires Apple approval for the Family Controls entitlement for the main app and **each** Screen Time extension used: monitor, report, shield configuration, and shield action as applicable. Entitlement approval, signing, macOS/Xcode, real-device checks, and App Review remain release dependencies. [Apple's entitlement requirements](https://developer.apple.com/documentation/familycontrols/requesting-the-family-controls-entitlement)
