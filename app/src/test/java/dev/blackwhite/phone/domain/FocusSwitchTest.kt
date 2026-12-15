/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.domain

import dev.blackwhite.phone.data.SettingsStore
import dev.blackwhite.phone.platform.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.time.ZonedDateTime

class FocusSwitchTest {
    private val memory = MemoryPreferences()
    private val store = SettingsStore(memory.preferences)
    private val native = Native()
    private val controller = FocusSwitchController(store, native)

    @Test fun `selected apps are blocked without usage data only while Focus is on`() {
        val selected = LauncherSettings(focusConsent = true, focusSwitchBlockApps = true, focusSwitchPackages = setOf("distracting"))
        val now = ZonedDateTime.now()
        assertNull(FocusRules.blockReason("distracting", now, null, emptyMap(), emptyList(), selected.focusSwitchBlockedPackages))
        val on = selected.copy(focusSwitchEnabled = true)
        val reason = FocusRules.blockReason("distracting", now, null, emptyMap(), emptyList(), on.focusSwitchBlockedPackages)!!
        assertEquals(BlockType.FOCUS_SWITCH, reason.type)
        assertNull(reason.availableAt)
        assertNull(FocusRules.blockReason("other", now, null, emptyMap(), emptyList(), on.focusSwitchBlockedPackages))
        assertTrue(on.copy(focusSwitchBlockApps = false).focusSwitchBlockedPackages.isEmpty())
        assertTrue(on.copy(focusConsent = false).focusSwitchBlockedPackages.isEmpty())
    }

    @Test fun `activation persists ownership before native changes and release preserves ordinary rules`() = runBlocking {
        configure()
        native.beforeWrite = {
            assertTrue(store.state.value.focusSwitchOwnsDnd)
            assertFalse(store.state.value.focusSwitchOwnsGrayscale)
        }
        assertNull(controller.setEnabled(true))
        native.beforeWrite = {}
        assertTrue(store.state.value.focusSwitchEnabled)
        assertEquals(store.state.value, SettingsStore(memory.preferences).state.value)
        assertNull(FocusSwitchController(store, native).setEnabled(false))
        assertEquals(listOf("dnd true", "dnd false"), native.writes)
        assertFalse(store.state.value.focusSwitchEnabled)
        assertFalse(store.state.value.focusSwitchNeedsRelease)
        assertEquals(mapOf("distracting" to AppRule(30, 5)), store.state.value.rules)
    }

    @Test fun `existing native modes are not acquired or released`() = runBlocking {
        configure()
        native.snapshot = native.snapshot.copy(dnd = true)
        assertNull(controller.setEnabled(true))
        assertFalse(store.state.value.focusSwitchNeedsRelease)
        assertNull(controller.setEnabled(false))
        assertTrue(native.writes.isEmpty())
    }

    @Test fun `partly failed activation rolls back and keeps app blocking off`() = runBlocking {
        configure()
        native.dndFailure = "DND rejected"
        assertEquals("DND rejected", controller.setEnabled(true))
        assertFalse(store.state.value.focusSwitchEnabled)
        assertFalse(store.state.value.focusSwitchNeedsRelease)
        assertEquals(listOf("dnd true", "dnd false"), native.writes)
    }

    @Test fun `release failure still frees apps and retains a recoverable native release`() = runBlocking {
        configure()
        assertNull(controller.setEnabled(true))
        native.releaseFailure = "Access revoked"
        assertNotNull(controller.setEnabled(false))
        assertFalse(store.state.value.focusSwitchEnabled)
        assertTrue(store.state.value.focusSwitchBlockedPackages.isEmpty())
        assertTrue(SettingsStore(memory.preferences).state.value.focusSwitchNeedsRelease)
        assertNotNull(controller.setEnabled(true))
        native.releaseFailure = null
        assertNull(FocusSwitchController(store, native).setEnabled(false))
        assertFalse(store.state.value.focusSwitchNeedsRelease)
    }

    @Test fun `storage failure before activation makes no native change`() = runBlocking {
        configure()
        memory.failNextCommit = true
        assertNotNull(controller.setEnabled(true))
        assertTrue(native.writes.isEmpty())
        assertFalse(store.state.value.focusSwitchEnabled)
    }

    @Test fun `storage failure after activation releases its native mode`() = runBlocking {
        configure()
        native.beforeWrite = { if (native.writes.lastOrNull() == "dnd true") memory.failNextCommit = true }
        assertNotNull(controller.setEnabled(true))
        assertFalse(store.state.value.focusSwitchEnabled)
        assertFalse(store.state.value.focusSwitchNeedsRelease)
        assertEquals(listOf("dnd true", "dnd false"), native.writes)
    }

    @Test fun `missing permission and unknown native state reject activation without writes`() = runBlocking {
        configure()
        val initial = native.snapshot
        for (state in listOf(initial.copy(access = false), initial.copy(dnd = null))) {
            native.snapshot = state
            assertNotNull(controller.setEnabled(true))
            assertTrue(native.writes.isEmpty())
            assertFalse(store.state.value.focusSwitchEnabled)
        }
    }

    @Test fun `empty program and missing app choices cannot activate Focus`() = runBlocking {
        assertTrue(store.update { it.copy(focusSwitchDnd = false) })
        assertNotNull(controller.setEnabled(true))
        assertTrue(store.update { it.copy(focusSwitchBlockApps = true) })
        assertNotNull(controller.setEnabled(true))
        assertTrue(native.writes.isEmpty())
    }

    @Test fun `legacy color ownership is released without changing a preexisting DND mode`() = runBlocking {
        assertTrue(store.update { it.copy(focusSwitchEnabled = true, focusSwitchOwnsGrayscale = true) })
        native.snapshot = native.snapshot.copy(dnd = true)
        assertNull(controller.setEnabled(false))
        assertEquals(listOf("release grayscale"), native.writes)
        assertFalse(store.state.value.focusSwitchNeedsRelease)
    }

    private suspend fun configure() {
        assertTrue(store.update { it.copy(focusSwitchDnd = true,
            focusSwitchBlockApps = true, focusConsent = true, focusSwitchPackages = setOf("distracting"),
            rules = mapOf("distracting" to AppRule(30, 5))) })
    }

    private class Native : FocusSwitchNative {
        var snapshot = FocusNativeState(true, false)
        val writes = mutableListOf<String>()
        var dndFailure: String? = null
        var releaseFailure: String? = null
        var beforeWrite: () -> Unit = {}
        override suspend fun state() = snapshot
        override suspend fun dnd(enabled: Boolean): String? {
            writes += "dnd $enabled"
            beforeWrite()
            return if (!enabled) releaseFailure else dndFailure
        }
        override suspend fun releaseGrayscale(): String? {
            writes += "release grayscale"
            return releaseFailure
        }
    }
}
