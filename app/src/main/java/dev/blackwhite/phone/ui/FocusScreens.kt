/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import dev.blackwhite.phone.data.UsageSnapshot
import dev.blackwhite.phone.domain.*
import dev.blackwhite.phone.platform.PermissionStatus
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

@Composable
@OptIn(ExperimentalFoundationApi::class)
fun FocusScreen(apps: List<AppTarget>, settings: LauncherSettings, permissions: PermissionStatus,
    usage: UsageSnapshot?, loading: Boolean, onRefresh: () -> Unit, onUsage: () -> Unit, onProtection: () -> Unit,
    onPause: (AppTarget) -> Unit, onLimit: (AppTarget) -> Unit, isEssential: (String) -> Boolean,
    onAppOptions: (AppTarget) -> Unit, onSchedule: (BlockSchedule?) -> Unit, onToggleSchedule: (BlockSchedule) -> Unit,
    active: Boolean, initialPackage: String? = null) {
    var query by rememberSaveable(initialPackage) { mutableStateOf<String?>(null) }
    var showLimitPermission by rememberSaveable { mutableStateOf(false) }
    val catalog = remember(apps, initialPackage, query) {
        apps.filter { query != null || initialPackage == null || it.packageName == initialPackage }.distinctBy { it.packageName }
    }
    val searchQuery = query ?: apps.firstOrNull { it.packageName == initialPackage }?.label.orEmpty()
    val usageTarget = remember(catalog, searchQuery) {
        if (searchQuery.isBlank()) null else searchApps(catalog, searchQuery).singleOrNull()
    }
    val dailyLimitsAvailable = permissions.canEnforceDailyLimits(settings.focusConsent)
    val permissionRequired = !permissions.usageAccess || !settings.focusConsent || !permissions.accessibilityEnabled
    LaunchedEffect(dailyLimitsAvailable) { if (dailyLimitsAvailable) showLimitPermission = false }
    AppSearchList(catalog, searchQuery, { query = it }, Modifier.fillMaxSize().imePadding(),
        usageMillis = usage?.recentMillis.orEmpty(), beforeSearch = {
            if (permissions.usageAccess) item(key = "usage") { UsageOverview(usage, loading, onRefresh, usageTarget) }
            else item(key = "usage-access") {
                TextRow("Allow Usage access", "See your app usage and set daily limits.", onClick = onUsage)
            }
            item(key = "schedules") { ScheduleRows(settings, permissions, active, onProtection, onSchedule, onToggleSchedule) }
        }, beforeResults = {
            stickyHeader(key = "control-columns") {
                Row(Modifier.fillMaxWidth().background(LocalPalette.current.paper).padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Spacer(Modifier.weight(1f))
                    Copy("Opening pause", Modifier.width(80.dp), size = 13)
                    Copy("Daily limit", Modifier.width(80.dp), size = 13)
                }
            }
        }) { target ->
        val rule = settings.rules[target.packageName]
        val essential = isEssential(target.packageName)
        val pauseSeconds = rule?.pauseSeconds ?: 0
        val limitMinutes = rule?.dailyLimitMinutes ?: 0
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .semantics { contentDescription = "${target.label}: ${target.componentString}" }
            .padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).heightIn(min = 48.dp)
                .semantics { contentDescription = "Usage for ${target.label}" }
                .combinedClickable(role = Role.Button, onClickLabel = "Show app usage",
                    onLongClickLabel = "App options", onLongClick = { onAppOptions(target) },
                    onClick = { query = target.label })
                .padding(vertical = 8.dp), verticalArrangement = Arrangement.Center) {
                Copy(target.label, size = 18)
                val summary = when {
                    !permissions.usageAccess -> "Usage unavailable"
                    usage == null && loading -> "Reading usage…"
                    usage?.available != true -> "Usage unavailable"
                    target.packageName in usage.unavailablePackages -> "Usage unavailable"
                    else -> usage.todayMillis[target.packageName]?.takeIf { it > 0L }?.let { "${duration(it)} today" }
                }
                summary?.let { Copy(it, size = 13) }
            }
            Action(if (essential) "—" else if (pauseSeconds > 0) "${pauseSeconds}s" else "Off",
                Modifier.width(80.dp).semantics {
                    contentDescription = "Opening pause for ${target.label}"
                    stateDescription = if (essential) "Unavailable" else if (pauseSeconds > 0) "$pauseSeconds seconds" else "Off"
                }, enabled = !essential) { onPause(target) }
            Action(if (essential) "—" else if (limitMinutes > 0) "${limitMinutes}m" else "Off",
                Modifier.width(80.dp).alpha(if (!essential && !dailyLimitsAvailable) .45f else 1f).semantics {
                    contentDescription = "Daily limit for ${target.label}"
                    stateDescription = if (essential) "Unavailable" else if (permissionRequired) "Permission required"
                        else if (!dailyLimitsAvailable) "Not connected" else if (limitMinutes > 0)
                        "$limitMinutes minute${if (limitMinutes == 1) "" else "s"}" else "Off"
                }, enabled = !essential) {
                    if (dailyLimitsAvailable) onLimit(target) else showLimitPermission = true
                }
        }
    }
    if (showLimitPermission) ContextSheet(if (permissionRequired) "Daily limits need permission" else "App blocking is not connected", { showLimitPermission = false }) {
        Copy(if (!permissions.usageAccess) "Grant Usage access to read app usage for daily limits."
            else if (permissionRequired) "Allow Accessibility access to enforce daily limits."
            else "Accessibility access is already allowed. Android has not connected app blocking yet.")
        Action(if (permissionRequired) "Grant permission" else "Check app blocking access", Modifier.fillMaxWidth(), selected = true) {
            showLimitPermission = false
            if (!permissions.usageAccess) onUsage() else onProtection()
        }
    }
}

@Composable
private fun UsageOverview(usage: UsageSnapshot?, loading: Boolean, onRefresh: () -> Unit, target: AppTarget?) {
    val periods = remember(usage, target?.packageName) {
        if (target == null) usage?.periods.orEmpty()
        else usage?.let { UsageSummaries.fromAndroid(it.weeklyStats, it.updatedAt, target.packageName) }.orEmpty()
    }
    val scopeLabel = target?.label ?: "Android app usage"
    Column(Modifier.fillMaxWidth()) {
        Copy(if (target == null) "Usage" else "Usage · ${target.label}", Modifier.padding(8.dp), size = 18)
        when {
            usage == null && loading -> Copy("Reading usage…", Modifier.padding(8.dp), size = 14)
            usage?.historyAvailable != true -> {
                Copy(usage?.historyMessage ?: "Usage unavailable", Modifier.padding(8.dp), size = 14)
                Action("Try again", enabled = !loading, onClick = onRefresh)
            }
            periods.isEmpty() || (target != null && periods.all { it.totalMillis == null }) ->
                Copy("No Android usage history", Modifier.padding(8.dp), size = 14)
            else -> {
                val comparison = remember(periods) { UsageSummaries.compare(periods) }
                comparison.latest?.averageDailyMillis?.let { Copy("${duration(it)} / day", Modifier.padding(8.dp), size = 20) }
                comparison.changeMillis?.let { change ->
                    val amount = comparison.percentageChange?.let {
                        if (it != 0.0 && abs(it) < 1.0) "<1%" else "${String.format(Locale.getDefault(), "%.0f", abs(it))}%"
                    }
                        ?: "${duration(abs(change))} / day"
                    Copy(when {
                        change < 0L -> "$amount less"
                        change > 0L -> "$amount more"
                        else -> "No change"
                    }, Modifier.padding(8.dp), size = 15)
                }
                UsageGraph(periods, scopeLabel)
                Copy("Daily average · $scopeLabel", Modifier.padding(8.dp), size = 13)
                if (comparison.changeMillis == null) Copy("Comparison unavailable", Modifier.padding(8.dp), size = 13)
            }
        }
    }
}

@Composable
private fun UsageGraph(periods: List<UsagePeriod>, scopeLabel: String) {
    val palette = LocalPalette.current
    val shown = periods.takeLast(4)
    val maximum = shown.mapNotNull { it.averageDailyMillis }.maxOrNull()?.coerceAtLeast(1L) ?: 1L
    val description = shown.joinToString(". ") {
        "${usageDate(it.start)} to ${usageDate(it.end)}: ${it.averageDailyMillis?.let { value -> "${duration(value)} per day" } ?: "unavailable"}"
    }
    Canvas(Modifier.fillMaxWidth().padding(8.dp).height(112.dp)
        .semantics { contentDescription = "$scopeLabel. $description" }) {
        val inset = 4.dp.toPx()
        val points = shown.mapIndexed { index, period ->
            period.averageDailyMillis?.let { value ->
                Offset(if (shown.size == 1) size.width / 2 else inset + index * (size.width - 2 * inset) / (shown.size - 1),
                    size.height - inset - value.toFloat() / maximum * (size.height - 2 * inset))
            }
        }
        points.zipWithNext().forEach { (from, to) ->
            if (from != null && to != null) drawLine(palette.ink, from, to, 2.dp.toPx())
        }
        points.filterNotNull().forEach { drawCircle(palette.ink, 3.dp.toPx(), it) }
    }
    if (shown.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Copy(usageDate(shown.first().start), size = 13)
        Copy(usageDate(shown.last().end), size = 13)
    }
}

private fun usageDate(instant: Instant): String = instant.atZone(java.time.ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d MMM"))

fun timeLabel(minute: Int): String = String.format(Locale.ROOT, "%02d:%02d", minute / 60, minute % 60)
