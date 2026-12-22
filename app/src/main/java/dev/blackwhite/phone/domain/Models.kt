/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.domain

import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime

data class AppTarget(val componentString: String, val packageName: String, val label: String)

fun searchApps(apps: List<AppTarget>, query: String, usageMillis: Map<String, Long> = emptyMap()): List<AppTarget> {
    val term = query.trim()
    if (term.isEmpty()) return apps
    val matches = apps.filter {
        it.label.contains(term, ignoreCase = true) || it.packageName.contains(term, ignoreCase = true)
    }
    val recommended = matches.indices.maxByOrNull { usageMillis[matches[it].packageName] ?: 0L } ?: return matches
    if (recommended == 0 || (usageMillis[matches[recommended].packageName] ?: 0L) <= 0L) return matches
    return listOf(matches[recommended]) + matches.filterIndexed { index, _ -> index != recommended }
}

fun visibleApps(apps: List<AppTarget>, hiddenApps: Set<String>): List<AppTarget> =
    if (hiddenApps.isEmpty()) apps else apps.filterNot { it.componentString in hiddenApps }

fun orderedFavorites(apps: List<AppTarget>, favorites: Collection<String>, hiddenApps: Set<String>): List<AppTarget> {
    val installed = apps.associateBy { it.componentString }
    return favorites.filterNot { it in hiddenApps }.mapNotNull(installed::get)
}

fun LauncherSettings.withAppControls(packageName: String, controls: AppRule?): LauncherSettings {
    val updated = controls?.takeIf { it.dailyLimitMinutes > 0 || it.pauseSeconds > 0 }
    return copy(rules = if (updated == null) rules - packageName else rules + (packageName to updated))
}

enum class SwipeDirection(val label: String) {
    LEFT("Swipe left"), RIGHT("Swipe right"), UP("Swipe up"), DOWN("Swipe down")
}

enum class HomeAction(val label: String, val actionLabel: String) {
    APPS("Apps", "Open apps"), CAMERA("Camera", "Open camera"), PHONE("Phone", "Open phone"),
    NOTIFICATIONS("Notifications", "Open notifications"), SETTINGS("Settings", "Open settings"),
    DETOX("Detox", "Open Detox"), APP("Open app", "Open app"), NONE("None", "Do nothing")
}

data class AppRule(
    val dailyLimitMinutes: Int = 0,
    val pauseSeconds: Int = 0,
) {
    init {
        require(dailyLimitMinutes in 0..1440) { "Choose a daily limit from 1 to 1440 minutes, or disable it." }
        require(pauseSeconds in setOf(0, 5, 10, 15, 30)) { "Choose a pause of 5, 10, 15, or 30 seconds, or disable it." }
    }
}

data class BlockSchedule(
    val id: String,
    val name: String,
    val packages: Set<String>,
    val weekdays: Set<Int>,
    val startMinute: Int,
    val endMinute: Int,
    val enabled: Boolean = true,
) {
    init {
        require(id.isNotBlank()) { "A schedule needs an identifier." }
        require(name.isNotBlank()) { "Give this schedule a name." }
        require(packages.isNotEmpty() && packages.none(String::isBlank)) { "Choose at least one app." }
        require(weekdays.isNotEmpty() && weekdays.all { it in 1..7 }) { "Choose at least one weekday." }
        require(startMinute in 0..1439 && endMinute in 0..1439 && startMinute != endMinute) {
            "Choose different start and end times."
        }
    }
}

data class LauncherSettings(
    val favorites: Set<String> = emptySet(),
    val onboarded: Boolean = false,
    val focusConsent: Boolean = false,
    val rules: Map<String, AppRule> = emptyMap(),
    val schedules: List<BlockSchedule> = emptyList(),
    val showInterruptionsOnHome: Boolean = false,
    val hiddenApps: Set<String> = emptySet(),
    val swipeUpSearch: Boolean = true,
    val swipeLeft: HomeAction = HomeAction.CAMERA,
    val swipeRight: HomeAction = HomeAction.PHONE,
    val swipeUp: HomeAction = HomeAction.APPS,
    val swipeDown: HomeAction = HomeAction.NOTIFICATIONS,
    val favoriteOrder: List<String> = emptyList(),
    val doNotDisturbExplained: Boolean = false,
    val silenceSwitchRight: Boolean = false,
    val silenceSwitchHeight: Float = .22f,
    val blockInfiniteFeeds: Boolean = false,
    val feedBlockingConsentVersion: Int = 0,
    /** Earlier feed disclosures only covered Back and Home. */
    val feedSupportAllowed: Boolean = false,
    val swipeApps: Map<SwipeDirection, String> = emptyMap(),
    val setupSeen: Set<SetupPermission> = emptySet(),
    val setupGranted: Set<SetupPermission> = emptySet(),
    val focusSwitchEnabled: Boolean = false,
    val focusSwitchDnd: Boolean = true,
    val focusSwitchBlockApps: Boolean = false,
    val focusSwitchPackages: Set<String> = emptySet(),
    val focusSwitchOwnsDnd: Boolean = false,
    val focusSwitchOwnsGrayscale: Boolean = false,
    val voiceSearchOnSwipeUp: Boolean = false,
    val voiceInputConsent: Boolean = false,
    val voiceWebSearchEnabled: Boolean = false,
    val searchAppPackage: String? = null,
    val homeGesturesExplained: Boolean = false,
    val onboardingGoal: OnboardingGoal? = null,
    /** Goals also chosen at first run that are still on the list to set up, in the order picked. */
    val nextGoals: List<OnboardingGoal> = emptyList(),
    val supportInvitationSeen: Boolean = false,
) {
    val favoriteComponents: List<String> get() = (favoriteOrder.filter { it in favorites } + favorites).distinct()
    val focusSwitchBlockedPackages: Set<String> get() =
        if (focusConsent && focusSwitchEnabled && focusSwitchBlockApps) focusSwitchPackages else emptySet()
    val focusSwitchNeedsRelease: Boolean get() = focusSwitchOwnsDnd || focusSwitchOwnsGrayscale

    fun homeAction(direction: SwipeDirection): HomeAction = when (direction) {
        SwipeDirection.LEFT -> swipeLeft
        SwipeDirection.RIGHT -> swipeRight
        SwipeDirection.UP -> swipeUp
        SwipeDirection.DOWN -> swipeDown
    }
}

fun LauncherSettings.withHomeAction(direction: SwipeDirection, action: HomeAction): LauncherSettings = when (direction) {
    SwipeDirection.LEFT -> copy(swipeLeft = action)
    SwipeDirection.RIGHT -> copy(swipeRight = action)
    SwipeDirection.UP -> copy(swipeUp = action)
    SwipeDirection.DOWN -> copy(swipeDown = action)
}.let { it.copy(swipeApps = it.swipeApps - direction) }

fun LauncherSettings.withHomeApp(direction: SwipeDirection, component: String): LauncherSettings =
    withHomeAction(direction, HomeAction.APP).copy(swipeApps = swipeApps + (direction to component))

enum class BlockType { DAILY_LIMIT, SCHEDULE, FOCUS_SWITCH }

data class BlockReason(val type: BlockType, val label: String, val availableAt: ZonedDateTime?)

data class UsagePeriod(
    val start: Instant,
    val end: Instant,
    val totalMillis: Long?,
) {
    val averageDailyMillis: Long?
        get() {
            val total = totalMillis?.takeIf { it >= 0L } ?: return null
            val elapsed = Duration.between(start, end).toMillis()
            // shortcut: native rollovers may lag a day; longer gaps need finer native records before comparing.
            return if (elapsed in 7 * 86_400_000L..8 * 86_400_000L)
                (total.toDouble() / elapsed * 86_400_000L).toLong() else null
        }
}

data class WeeklyComparison(
    val previous: UsagePeriod?,
    val latest: UsagePeriod?,
    val changeMillis: Long?,
    val percentageChange: Double?,
)
