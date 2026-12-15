/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.ui

import android.app.TimePickerDialog
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.blackwhite.phone.domain.AppRule
import dev.blackwhite.phone.domain.AppTarget
import dev.blackwhite.phone.domain.BlockSchedule
import java.util.Calendar
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScheduleEditor(
    schedule: BlockSchedule?,
    apps: List<AppTarget>,
    isEssential: (String) -> Boolean,
    onSave: (BlockSchedule) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val key = schedule?.id ?: "new"
    val id = rememberSaveable(key) { schedule?.id ?: UUID.randomUUID().toString() }
    var name by rememberSaveable(key) { mutableStateOf(schedule?.name ?: "") }
    var start by rememberSaveable(key) { mutableStateOf(formatScheduleTime(schedule?.startMinute ?: 9 * 60)) }
    var end by rememberSaveable(key) { mutableStateOf(formatScheduleTime(schedule?.endMinute ?: 17 * 60)) }
    var weekdays: List<Int> by rememberSaveable(key) { mutableStateOf(schedule?.weekdays?.sorted() ?: listOf(1, 2, 3, 4, 5)) }
    var selected: List<String> by rememberSaveable(key) { mutableStateOf(schedule?.packages?.sorted() ?: emptyList()) }
    var enabled by rememberSaveable(key) { mutableStateOf(schedule?.enabled ?: true) }
    var query by rememberSaveable(key) { mutableStateOf("") }
    var choosingApps by rememberSaveable(key) { mutableStateOf(false) }
    var error by rememberSaveable(key) { mutableStateOf<String?>(null) }
    var confirmDelete by rememberSaveable(key) { mutableStateOf(false) }
    val p = LocalPalette.current
    val catalog = remember(apps) { apps.distinctBy { it.packageName } }
    val selectable = catalog.filter { !isEssential(it.packageName) }
    val unavailable = selected.filter { packageName -> selectable.none { it.packageName == packageName } }

    Sheet(if (schedule == null) "New schedule" else "Edit schedule", onDismiss, actions = {
        Column {
            error?.let { FormError(it) }
            Action("Save schedule", Modifier.fillMaxWidth(), selected = true) {
                val startMinute = parseScheduleTime(start)
                val endMinute = parseScheduleTime(end)
                error = when {
                    name.isBlank() -> "Give this schedule a name."
                    weekdays.isEmpty() -> "Choose at least one start day."
                    startMinute == null || endMinute == null -> "Choose a valid start and end time."
                    startMinute == endMinute -> "Choose different start and end times."
                    selected.isEmpty() -> "Choose at least one app."
                    selected.any(isEssential) -> "Remove essential apps so calling, Settings, and launcher recovery stay available."
                    else -> null
                }
                if (error == null) {
                    onSave(BlockSchedule(id, name.trim(), selected.toSet(), weekdays.toSet(), startMinute!!, endMinute!!, enabled))
                }
            }
        }
    }) {
        Field("Schedule name", name, { name = it; error = null }, hint = "Name")
        SectionCard {
            Copy("When", Modifier.padding(8.dp), size = 20, weight = FontWeight.Medium)
            Copy("Start days", Modifier.padding(8.dp), size = 14, color = p.muted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").forEachIndexed { index, day ->
                    val weekday = index + 1
                    Action(day, selected = weekday in weekdays, isSelection = true) {
                        weekdays = if (weekday in weekdays) weekdays - weekday else weekdays + weekday
                        error = null
                    }
                }
            }
            ScheduleTime("Start time", start) { start = it; error = null }
            ScheduleTime("End time", end) { end = it; error = null }
            val startMinute = parseScheduleTime(start)
            val endMinute = parseScheduleTime(end)
            if (startMinute != null && endMinute != null && endMinute < startMinute) Copy("Ends next day.", Modifier.padding(8.dp), size = 14, color = p.muted)
        }
        SectionCard {
            Copy("Apps to block", Modifier.padding(8.dp), size = 20, weight = FontWeight.Medium)
            Action("Apps · ${selected.size} selected", Modifier.fillMaxWidth().semantics {
                stateDescription = if (choosingApps) "Expanded" else "Collapsed"
            }) { choosingApps = !choosingApps }
            if (choosingApps) {
                AppSearchList(selectable, query, { query = it },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp, max = 360.dp),
                    beforeResults = {
                        items(unavailable, key = { "unavailable:$it" }) { packageName ->
                            val app = catalog.find { it.packageName == packageName }
                                ?: AppTarget("package:$packageName", packageName, "Unavailable app")
                            AppSearchRow(app, checked = true,
                                description = if (isEssential(packageName)) "Essential app · remove from schedule" else "Unavailable",
                                onClickLabel = "Remove from schedule") {
                                selected = selected - packageName
                                error = null
                            }
                        }
                    }) { app ->
                    AppSearchRow(app, checked = app.packageName in selected,
                        onClickLabel = if (app.packageName in selected) "Remove from schedule" else "Add to schedule") {
                        selected = if (app.packageName in selected) selected - app.packageName else selected + app.packageName
                        error = null
                    }
                }
            }
        }
        SectionCard {
            SwitchRow("Schedule enabled", enabled, "Blocking requires focus protection.") { enabled = it }
        }
        if (onDelete != null) {
            if (confirmDelete) {
                Copy("Delete this schedule?", Modifier.padding(8.dp), size = 14)
                Action("Delete schedule", Modifier.fillMaxWidth(), onClick = onDelete)
                Action("Keep schedule", Modifier.fillMaxWidth()) { confirmDelete = false }
            } else {
                Action("Delete schedule", Modifier.fillMaxWidth()) { confirmDelete = true }
            }
        }
    }
}

@Composable
private fun ScheduleTime(label: String, value: String, onChange: (String) -> Unit) {
    val context = LocalContext.current
    val minute = parseScheduleTime(value) ?: 0
    val time = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, minute / 60)
        set(Calendar.MINUTE, minute % 60)
    }
    Action("$label · ${DateFormat.getTimeFormat(context).format(time.time)}", Modifier.fillMaxWidth().semantics {
        contentDescription = label
    }) {
        TimePickerDialog(context, { _, hour, minutes -> onChange(formatScheduleTime(hour * 60 + minutes)) },
            minute / 60, minute % 60, DateFormat.is24HourFormat(context)).show()
    }
}

@Composable
private fun FormError(message: String) {
    Copy(message, Modifier.padding(8.dp).semantics { liveRegion = LiveRegionMode.Polite }, size = 14)
}

internal fun parseScheduleTime(value: String): Int? {
    if (!value.matches(Regex("[0-2][0-9]:[0-5][0-9]"))) return null
    val hour = value.substring(0, 2).toInt()
    return if (hour < 24) hour * 60 + value.substring(3, 5).toInt() else null
}

internal fun formatScheduleTime(minute: Int): String = "${(minute / 60).toString().padStart(2, '0')}:${(minute % 60).toString().padStart(2, '0')}"
