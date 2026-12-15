/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.blackwhite.phone.domain.AppTarget
import dev.blackwhite.phone.domain.LauncherSettings
import dev.blackwhite.phone.platform.PermissionStatus
import dev.blackwhite.phone.platform.QuietSnapshot

@Composable
internal fun FocusSwitchSettings(
    settings: LauncherSettings, quiet: QuietSnapshot?,
    permissions: PermissionStatus, busy: Boolean, hasSavedVolumes: Boolean,
    onChange: (Boolean) -> Unit, onSave: ((LauncherSettings) -> LauncherSettings) -> Unit,
    onPosition: () -> Unit, onApps: () -> Unit, onAccess: () -> Unit, onProtection: () -> Unit,
    onExceptions: () -> Unit, onRestore: () -> Unit, onForget: () -> Unit, onDismiss: () -> Unit,
) {
    val editable = !busy && !settings.focusSwitchEnabled && !settings.focusSwitchNeedsRelease
    val missingDnd = settings.focusSwitchDnd && quiet?.accessGranted == false
    val missingBlocking = settings.focusSwitchBlockApps && (!settings.focusConsent || !permissions.serviceConnected)
    Sheet("Focus switch", onDismiss) {
        TextRow("Switch position", onClick = onPosition)
        SwitchRow("Enabled", settings.focusSwitchEnabled,
            description = if (settings.focusSwitchEnabled && (missingDnd || missingBlocking)) "Some controls are unavailable. Restore access or turn Focus off." else null,
            enabled = !busy && (settings.focusSwitchEnabled || quiet != null), onChange = onChange)
        SwitchRow("Show on Home screen", settings.showInterruptionsOnHome) { visible ->
            onSave { it.copy(showInterruptionsOnHome = visible) }
        }
        Copy("When switched on", Modifier.padding(8.dp), size = 20, weight = FontWeight.Medium)
        if (settings.focusSwitchEnabled || settings.focusSwitchNeedsRelease) Copy(if (settings.focusSwitchEnabled) "Turn Focus off to change its actions."
            else "Release the Android controls before changing actions.", Modifier.padding(8.dp), size = 14)
        SwitchRow("Do Not Disturb", settings.focusSwitchDnd, enabled = editable && (settings.focusSwitchDnd || quiet?.accessGranted == true),
            onRequestAccess = if (editable && !settings.focusSwitchDnd && quiet?.accessGranted == false) onAccess else null) { checked ->
            onSave { it.copy(focusSwitchDnd = checked) }
        }
        SwitchRow("Block selected apps", settings.focusSwitchBlockApps, enabled = editable) { checked ->
            onSave { it.copy(focusSwitchBlockApps = checked) }
            if (checked && (!settings.focusConsent || !permissions.serviceConnected)) onProtection()
        }
        if (settings.focusSwitchBlockApps) {
            TextRow("Choose apps", "${settings.focusSwitchPackages.size} selected", enabled = editable, onClick = onApps)
            if (!permissions.accessibilityEnabled || !settings.focusConsent)
                TextRow("Allow app blocking access", onClick = onProtection)
            else if (!permissions.serviceConnected)
                TextRow("Check app blocking access", "Not connected", onClick = onProtection)
        }
        if (settings.focusSwitchDnd) {
            if (missingDnd) TextRow("Allow Do Not Disturb access", onClick = onAccess)
            Copy("Do Not Disturb silences calls and notifications using Android's allowed exceptions.", Modifier.padding(8.dp), size = 14)
            TextRow("Allowed interruptions", enabled = !busy, onClick = onExceptions)
        }
        if (!settings.focusSwitchEnabled && !settings.focusSwitchOwnsDnd && quiet?.doNotDisturbEnabled == true)
            Copy("Android Do Not Disturb is already on. Focus leaves existing modes on when switched off.", Modifier.padding(8.dp), size = 14)
        if (settings.focusSwitchEnabled && settings.focusSwitchDnd && !missingDnd && quiet?.doNotDisturbEnabled == false)
            Copy("Android Do Not Disturb is off. Switch Focus off and on to apply it again.", Modifier.padding(8.dp), size = 14)
        if (!settings.focusSwitchEnabled && settings.focusSwitchNeedsRelease)
            Action("Release Android controls", enabled = !busy) {
                if (quiet?.accessGranted != true) onAccess() else onChange(false)
            }
        if (hasSavedVolumes) {
            Action("Restore previous volumes", enabled = !busy, onClick = onRestore)
            Action("Forget saved volumes", enabled = !busy, onClick = onForget)
        }
        quiet?.error?.let { Copy(it, Modifier.padding(8.dp), size = 14) }
    }
}

@Composable
internal fun FocusAppsEditor(apps: List<AppTarget>, settings: LauncherSettings, isEssential: (String) -> Boolean,
    onSave: (Set<String>) -> Unit, onDismiss: () -> Unit) {
    var selected by rememberSaveable { mutableStateOf(settings.focusSwitchPackages.toList()) }
    var query by rememberSaveable { mutableStateOf("") }
    val available = remember(apps) { apps.distinctBy { it.packageName }.filterNot { isEssential(it.packageName) } }
    Sheet("Apps blocked by Focus", onDismiss, scrollable = false, actions = {
        Action("Save", Modifier.fillMaxWidth(), selected = true) { onSave(selected.filterNot(isEssential).toSet()) }
    }) {
        AppSearchList(available, query, { query = it }, Modifier.weight(1f).imePadding(), beforeSearch = {
            val missing = selected.filter { packageName -> available.none { it.packageName == packageName } }
            if (missing.isNotEmpty()) item(key = "missing") {
                TextRow("Remove unavailable selections", "${missing.size} apps") { selected = selected - missing.toSet() }
            }
            item(key = "selection") {
                Copy("${selected.size} selected. Calling, Settings and recovery stay available.", Modifier.padding(8.dp), size = 14)
            }
        }) { app ->
            AppSearchRow(app, checked = app.packageName in selected, onClickLabel = "Select app") {
                selected = if (app.packageName in selected) selected - app.packageName else selected + app.packageName
            }
        }
    }
}
