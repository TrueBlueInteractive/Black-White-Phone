# Android access management requirements

Checked against Google's current published guidance on **27 October 2026**. Scope: whether this launcher must add a permission-management or revoke-access page under Settings → More.

## Decision

**Do not add a new More section solely for this requirement.** No reviewed Google Play policy or Android permission guide requires a centralized in-app panel for revoking all the access used here, or requires its placement under More. This is an interpretation of the sources below, not a promise of Play approval.

Google requires meaningful consent, respect for denied access and continued access to ordinary Android disabling/uninstalling. Those requirements do not prescribe a duplicate permission manager. The app must keep Android Settings and launcher recovery usable. [Google Play sensitive-permission policy](https://support.google.com/googleplay/android-developer/answer/16558241?hl=en)

## Explicit requirements

| Requirement | Consequence for this app |
| --- | --- |
| Accessibility must not prevent users from disabling or uninstalling an app or service, except specified parental/enterprise cases. | Preserve ordinary Android Settings and uninstall routes; the app is not such an exception. This does not mandate an app-owned revoke button. [Accessibility policy](https://support.google.com/googleplay/android-developer/answer/16558241?hl=en#accessibility) |
| A non-accessibility-tool app must provide a separate prominent in-app disclosure, explain accessed data and its use/sharing, and obtain affirmative consent. The disclosure cannot be buried in settings or only in a privacy policy. | Keep the enforcement disclosure before access and the separate feed-inspection disclosure. A More page would not replace these. The policy specifically lists launchers among non-tools. [AccessibilityService guidance](https://support.google.com/googleplay/android-developer/answer/10964491?hl=en) |
| Sensitive access must be limited to disclosed, consented purposes; denied noncritical permissions must be respected with reasonable alternatives. | Keep feature-specific checks and a usable launcher when optional access is missing. [Sensitive-permission policy](https://support.google.com/googleplay/android-developer/answer/16558241?hl=en) |
| A privacy policy must be available within the app and in Play Console. The in-app/external account-deletion requirement applies when an app allows account creation. | Retain the published privacy-policy link. There is no app account in this implementation, so that account-deletion requirement does not create an all-permissions panel requirement. [User Data policy](https://support.google.com/googleplay/android-developer/answer/10144311?hl=en) |

## Android mechanisms are distinct from Play UI requirements

| Access | Platform mechanism; required addition under More |
| --- | --- |
| Usage access and Do Not Disturb policy access | Android exposes native settings through `ACTION_USAGE_ACCESS_SETTINGS` and `ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS`. These are not app-owned switches. The API documents settings destinations, not a mandated in-app menu. [Settings API](https://developer.android.com/reference/android/provider/Settings#ACTION_USAGE_ACCESS_SETTINGS), [DND access settings](https://developer.android.com/reference/android/provider/Settings#ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS) |
| Accessibility service | The system starts the service only after the user enables it in device settings. It stops when the user disables it there or the service calls `disableSelf()`. That optional API exists; its availability does not require an in-app disable action. [Service lifecycle and disableSelf](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService#disableSelf()) |
| Microphone | Request runtime permission in context, check access before use and handle denial/revocation. Android's guide does not require a custom revoke page. [Runtime-permission workflow](https://developer.android.com/training/permissions/requesting) |
| Special access generally | Explain access, allow opting out, open the appropriate native page and recheck permission on return. These instructions describe a grant workflow, not an all-access management requirement. [Special-permission workflow](https://developer.android.com/training/permissions/requesting-special) |
| Normal/install-time declarations | These are granted by the platform at installation rather than through per-feature runtime consent. Do not invent revoke switches for declarations such as Internet, wallpaper, audio settings, status-bar expansion or alarm handoff. [Android permission types](https://developer.android.com/guide/topics/permissions/overview) |

Google's user-facing instructions also direct people to Android Settings to change app permissions. That supports native management as the ordinary mechanism; it is not evidence that every app must reproduce that interface. [Change app permissions](https://support.google.com/googleplay/answer/9431959?hl=en)

## Implementation boundary and remaining checks

The reviewed [manifest](../app/src/main/AndroidManifest.xml) declares Usage access, DND policy access, microphone, Internet, wallpaper/audio/status-bar, uninstall and alarm capabilities; Accessibility is declared as a protected service. Existing [permission helpers](../app/src/main/java/dev/blackwhite/phone/platform/FocusPermissions.kt) and [DND controller](../app/src/main/java/dev/blackwhite/phone/platform/QuietController.kt) open native settings. Local Focus/feed switches control app behavior; they must not be described as revoking Android's grant. The current [privacy/help text](../app/src/main/java/dev/blackwhite/phone/ui/LauncherApp.kt) explains native revocation and launcher recovery.

No product controls were added by this research. A reviewer-specific instruction or a newly applicable permission policy would require a new decision. This note does not establish acceptance of the Accessibility declaration, manufacturer-specific settings behavior or legal consent requirements outside Google's reviewed platform/store guidance.
