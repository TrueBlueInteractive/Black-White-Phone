/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.platform

import dev.blackwhite.phone.data.SettingsStore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class FocusNativeState(val access: Boolean, val dnd: Boolean?)

internal interface FocusSwitchNative {
    suspend fun state(): FocusNativeState
    suspend fun dnd(enabled: Boolean): String?
    suspend fun releaseGrayscale(): String?
}

internal class AndroidFocusSwitchNative(
    private val quiet: QuietController,
    private val colors: GrayscaleController,
    private val volumes: VolumeSilenceController,
) : FocusSwitchNative {
    override suspend fun state(): FocusNativeState {
        val state = quiet.refresh()
        return FocusNativeState(state.accessGranted, state.switchOn)
    }
    override suspend fun dnd(enabled: Boolean): String? {
        if (!enabled && volumes.refresh().hasSavedVolumes) {
            val restored = volumes.setEnabled(false)
            if (!restored.applied) return restored.error ?: "Previous volumes could not be restored."
        }
        val result = quiet.setEnabled(enabled)
        return if (result.applied) null else result.error ?: "Android could not change Do Not Disturb."
    }
    override suspend fun releaseGrayscale(): String? = colors.release()
}

/** Persist ownership before touching Android so interruption or process death leaves a recoverable release. */
internal class FocusSwitchController(private val store: SettingsStore, private val native: FocusSwitchNative) {
    private val mutex = Mutex()

    suspend fun setEnabled(enabled: Boolean): String? = mutex.withLock {
        if (!enabled) return@withLock release()
        val settings = store.state.value
        if (settings.focusSwitchEnabled) return@withLock null
        if (settings.focusSwitchNeedsRelease) return@withLock "Release the previous Android controls before turning Focus on again."
        if (!settings.focusSwitchDnd && !settings.focusSwitchBlockApps)
            return@withLock "Choose at least one Focus switch action."
        if (settings.focusSwitchBlockApps && settings.focusSwitchPackages.isEmpty())
            return@withLock "Choose apps to block before turning Focus on."
        if (settings.focusSwitchBlockApps && !settings.focusConsent)
            return@withLock "Allow app blocking access before turning Focus on."
        val state = native.state()
        if (settings.focusSwitchDnd && !state.access)
            return@withLock "Allow Do Not Disturb access to use the selected Android controls."
        if (settings.focusSwitchDnd && state.dnd == null)
            return@withLock "Android's mode state is unavailable. Try again."
        val ownDnd = settings.focusSwitchDnd && state.dnd != true
        if (!store.update { it.copy(focusSwitchOwnsDnd = ownDnd) })
            return@withLock "Focus could not be saved. Your Android settings were not changed."
        val failure = if (ownDnd) native.dnd(true) else null
        if (failure != null) return@withLock listOfNotNull(failure, release()).joinToString(" ")
        if (!store.update { it.copy(focusSwitchEnabled = true) })
            return@withLock listOfNotNull("Focus could not be saved.", release()).joinToString(" ")
        null
    }

    private suspend fun release(): String? {
        if (!store.update { it.copy(focusSwitchEnabled = false) }) return "Focus could not be switched off. Free some storage and try again."
        val failures = mutableListOf<String>()
        if (store.state.value.focusSwitchOwnsGrayscale) {
            val error = native.releaseGrayscale()
            if (error != null) failures += error
            else if (!store.update { it.copy(focusSwitchOwnsGrayscale = false) }) failures += "The grayscale release could not be saved. Retry Release Android controls."
        }
        if (store.state.value.focusSwitchOwnsDnd) {
            val error = native.dnd(false)
            if (error != null) failures += error
            else if (!store.update { it.copy(focusSwitchOwnsDnd = false) }) failures += "The Do Not Disturb release could not be saved. Retry Release Android controls."
        }
        return failures.takeIf { it.isNotEmpty() }?.joinToString(" ")
    }
}
