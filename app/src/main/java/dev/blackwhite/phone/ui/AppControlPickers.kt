/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.blackwhite.phone.domain.AppRule
import dev.blackwhite.phone.domain.AppTarget

@Composable
fun OpeningPausePicker(target: AppTarget, rule: AppRule?, onSave: (Int) -> Unit, onDismiss: () -> Unit) {
    ContextSheet("Opening pause · ${target.label}", onDismiss) {
        listOf(0, 5, 10, 15, 30).forEach { seconds ->
            Action(if (seconds == 0) "Off" else "$seconds sec", Modifier.fillMaxWidth(),
                selected = (rule?.pauseSeconds ?: 0) == seconds, isSelection = true) { onSave(seconds) }
        }
    }
}

@Composable
fun DailyLimitPicker(target: AppTarget, rule: AppRule?, onSave: (Int) -> Unit, onDismiss: () -> Unit) {
    var minutes by rememberSaveable(target.componentString) { mutableStateOf(rule?.dailyLimitMinutes?.takeIf { it > 0 }?.toString() ?: "30") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    ContextSheet("Daily limit · ${target.label}", onDismiss) {
        Field("Daily limit (minutes)", minutes, { minutes = it; error = null }, numeric = true, hint = "30")
        error?.let { Copy(it, Modifier.padding(8.dp).semantics { liveRegion = LiveRegionMode.Polite }, size = 14) }
        Action("Save", Modifier.fillMaxWidth(), selected = true) {
            val value = minutes.toIntOrNull()
            if (value == null || value !in 1..1440) error = "Enter a whole number from 1 to 1440 minutes."
            else onSave(value)
        }
        Action("Off", Modifier.fillMaxWidth()) { onSave(0) }
    }
}
