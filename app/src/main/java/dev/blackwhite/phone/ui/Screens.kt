/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.blackwhite.phone.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import dev.blackwhite.phone.domain.*
import dev.blackwhite.phone.platform.InfiniteFeedPages
import kotlinx.coroutines.delay
import java.time.ZonedDateTime
import dev.blackwhite.phone.platform.PermissionStatus

enum class Destination(val title: String) { HOME("Home"), APPS("Apps"), FOCUS("Detox"), SETTINGS("Settings"), HOME_SETTINGS("Home settings"), PERMISSIONS("Permissions") }

internal fun navigationPath(path: List<Destination>, target: Destination): List<Destination> {
    if (target == Destination.HOME) return listOf(Destination.HOME)
    val existing = path.indexOf(target)
    return if (existing >= 0) path.take(existing + 1) else path + target
}

internal fun navigationParent(destination: Destination, path: List<Destination>): Destination =
    path.indexOf(destination).takeIf { it > 0 }?.let { path[it - 1] } ?: Destination.HOME

@Composable
fun TextRow(label: String, detail: String? = null, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var focused by remember { mutableStateOf(false) }
    val p = LocalPalette.current
    val ink = p.ink
    Row(modifier.fillMaxWidth().sizeIn(minHeight = 48.dp).onFocusChanged { focused = it.isFocused }
        .background(if (pressed || focused) p.surface else p.paper, RoundedCornerShape(12.dp))
        .then(if (focused) Modifier.border(1.dp, p.ink, RoundedCornerShape(12.dp)) else Modifier)
        .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
        .semantics { if (!enabled) stateDescription = "Unavailable" }
        .alpha(if (enabled) 1f else .45f)
        .padding(8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        CompositionLocalProvider(LocalPalette provides p) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Copy(label, size = 18, color = ink)
                if (detail != null) Copy(detail, size = 13, color = p.muted)
            }
            UiIcon(UiSymbol.CHEVRON, size = 16.dp)
        }
    }
}

@Composable
fun SettingsScreen(settings: LauncherSettings, apps: List<AppTarget>, permissions: PermissionStatus, catalogReady: Boolean, onTheme: (Appearance) -> Unit,
    onPrivacy: () -> Unit, onRemoveMissing: () -> Unit, onUninstall: () -> Unit,
    onSupport: () -> Unit, onContact: () -> Unit, onReview: () -> Unit, onRecommend: () -> Unit,
    onPermissions: () -> Unit, onProtection: () -> Unit,
    onHomeSettings: () -> Unit, onFocus: () -> Unit, onQuiet: () -> Unit,
    onFeeds: (Boolean) -> Unit, onMonochrome: () -> Unit,
    onSchedule: (BlockSchedule?) -> Unit, onToggleSchedule: (BlockSchedule) -> Unit, active: Boolean = true) {
    var showMore by rememberSaveable { mutableStateOf(false) }
    var showSchedules by rememberSaveable { mutableStateOf(false) }
    val enforcementActive = settings.focusConsent && permissions.serviceConnected
    val now = currentMinute(active && showMore && showSchedules && enforcementActive)
    val context = LocalContext.current
    val version = remember(context) {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()
    }
    TextRow("Detox", onClick = onFocus)
    TextRow("Focus switch", onClick = onQuiet)
    TextRow("Home screen", onClick = onHomeSettings)
    SwitchRow("Dark mode", settings.appearance == Appearance.DARK) { dark ->
        onTheme(if (dark) Appearance.DARK else Appearance.LIGHT)
    }
    val feedsEnabled = InfiniteFeedPages.enabled(settings.blockInfiniteFeeds, settings.feedBlockingConsentVersion)
    SwitchRow("Block infinite feeds", feedsEnabled,
        description = if (!permissions.accessibilityEnabled) "Accessibility access required"
            else if (!permissions.serviceConnected) "Accessibility is not connected" else null,
        enabled = feedsEnabled || permissions.serviceConnected, onRequestAccess = { onFeeds(true) }, onChange = onFeeds)
    TextRow("Black & white everything", onClick = onMonochrome)
    Disclosure("More", showMore, { showMore = !showMore }) {
        TextRow("Permissions", onClick = onPermissions)
        Disclosure("Schedules", showSchedules, { showSchedules = !showSchedules }) {
            if (!enforcementActive) TextRow("Set up app blocking", "Schedules are saved but cannot block apps yet.", onClick = onProtection)
            settings.schedules.forEach { schedule ->
                val running = FocusRules.isActive(schedule, now)
                TextRow(schedule.name, when {
                    !schedule.enabled -> "Off"
                    !enforcementActive -> "Paused · App blocking access required"
                    running -> "Active"
                    else -> "${timeLabel(schedule.startMinute)}–${timeLabel(schedule.endMinute)}"
                }) { onSchedule(schedule) }
                SwitchRow("${schedule.name} enabled", schedule.enabled) { onToggleSchedule(schedule) }
            }
            Action("Create schedule") { onSchedule(null) }
        }
        TextRow("Support this project", onClick = onSupport)
        TextRow("Request a feature / report a bug", onClick = onContact)
        TextRow("Leave a review", onClick = onReview)
        TextRow("Recommend to a friend", onClick = onRecommend)
        TextRow("Privacy and help", onClick = onPrivacy)
        val live = remember(apps) { apps.map { it.componentString }.toSet() }
        val missing = if (catalogReady) settings.favorites.count { it !in live } else 0
        if (missing > 0) TextRow("Remove unavailable favorites", "$missing saved favorite${if (missing == 1) "" else "s"}", onClick = onRemoveMissing)
        TextRow("Uninstall", onClick = onUninstall)
        version?.let { Copy("Version $it", Modifier.padding(8.dp), size = 12) }
    }
}

@Composable
fun PermissionsScreen(permissions: PermissionStatus, dndAccess: Boolean?,
    onAccessibilitySettings: () -> Unit, onUsageSettings: () -> Unit, onDndSettings: () -> Unit,
    onAppPermissions: () -> Unit, onDefaultHomeSettings: () -> Unit) {
    Copy("Open Android settings to change or turn off access.", Modifier.padding(8.dp), size = 14)
    TextRow("Accessibility", when {
        !permissions.accessibilityEnabled -> "Not allowed"
        !permissions.serviceConnected -> "Allowed · Not connected"
        else -> "Allowed"
    }, onClick = onAccessibilitySettings)
    TextRow("Usage access", if (permissions.usageAccess) "Allowed" else "Not allowed", onClick = onUsageSettings)
    TextRow("Do Not Disturb", when (dndAccess) { true -> "Allowed"; false -> "Not allowed"; null -> "Checking…" }, onClick = onDndSettings)
    TextRow("Microphone", "${if (permissions.microphoneGranted) "Allowed" else "Not allowed"} · App info → Permissions", onClick = onAppPermissions)
    TextRow("Default home app", if (permissions.isDefaultHome) "Selected" else "Not selected", onClick = onDefaultHomeSettings)
}

@Composable
fun HomeSettingsScreen(settings: LauncherSettings, apps: List<AppTarget>, permissions: PermissionStatus,
    searchAppLabel: String, onSearchApp: () -> Unit,
    onFavorites: () -> Unit, onHiddenApps: () -> Unit, onHome: () -> Unit, onSwipe: (SwipeDirection) -> Unit,
    onVoiceSearch: (Boolean) -> Unit, onVoiceWebSearch: (Boolean) -> Unit) {
    TextRow("Favorites", onClick = onFavorites)
    TextRow("Hidden apps", "${settings.hiddenApps.size} hidden", onClick = onHiddenApps)
    TextRow("Change default home", if (permissions.isDefaultHome) "Black&White Phone™" else "Another launcher", onClick = onHome)
    SwipeDirection.entries.forEach { direction ->
        val action = settings.homeAction(direction)
        val label = if (action == HomeAction.APP)
            apps.firstOrNull { it.componentString == settings.swipeApps[direction] }?.label ?: "App unavailable"
            else action.label
        TextRow(direction.label, label) { onSwipe(direction) }
    }
    TextRow("Search app", searchAppLabel, onClick = onSearchApp)
    SwitchRow("Voice search on swipe up", settings.voiceSearchOnSwipeUp,
        description = "Starts Android speech recognition when Swipe up opens Apps.", onChange = onVoiceSearch)
    SwitchRow("Automatic voice web search", settings.voiceWebSearchEnabled,
        description = "Uses your search app after speech ends when no app matches.", onChange = onVoiceWebSearch)
}

@Composable
private fun currentMinute(active: Boolean): ZonedDateTime {
    val now by produceState(ZonedDateTime.now(), active) {
        while (active) {
            value = ZonedDateTime.now()
            delay(60_000L - System.currentTimeMillis() % 60_000L)
        }
    }
    return now
}
