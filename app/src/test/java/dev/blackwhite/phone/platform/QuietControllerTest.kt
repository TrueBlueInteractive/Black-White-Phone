/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.platform

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class QuietControllerTest {
    @Test fun `DND enabled follows global state regardless of own rule or access`() {
        for (owned in QuietOwnedState.entries) for (access in listOf(false, true)) {
            val state = QuietSnapshot(accessGranted = access, ownedRule = owned)
            assertEquals(false, state.copy(globalDnd = QuietGlobalState.OFF).doNotDisturbEnabled)
            for (global in listOf(QuietGlobalState.PRIORITY, QuietGlobalState.ALARMS, QuietGlobalState.NONE)) {
                assertEquals(true, state.copy(globalDnd = global).doNotDisturbEnabled)
            }
            assertNull(state.copy(globalDnd = QuietGlobalState.UNKNOWN).doNotDisturbEnabled)
        }
    }

    @Test fun `interruptions allowed follows observed global state regardless of own rule or access`() {
        for (owned in QuietOwnedState.entries) for (access in listOf(false, true)) {
            val state = QuietSnapshot(accessGranted = access, ownedRule = owned)
            assertEquals(true, state.copy(globalDnd = QuietGlobalState.OFF).interruptionsAllowed)
            for (global in listOf(QuietGlobalState.PRIORITY, QuietGlobalState.ALARMS, QuietGlobalState.NONE)) {
                assertEquals(false, state.copy(globalDnd = global).interruptionsAllowed)
            }
            assertNull(state.copy(globalDnd = QuietGlobalState.UNKNOWN).interruptionsAllowed)
        }
    }

    @Test fun `switch follows the owned mode while unknown activation uses honest global fallback`() {
        val state = QuietSnapshot(accessGranted = true, globalDnd = QuietGlobalState.PRIORITY)
        for (owned in listOf(QuietOwnedState.MISSING, QuietOwnedState.DISABLED, QuietOwnedState.INACTIVE)) {
            assertEquals("Another mode cannot prevent enabling ours", false, state.copy(ownedRule = owned).switchOn)
        }
        assertEquals(true, state.copy(ownedRule = QuietOwnedState.ACTIVE, globalDnd = QuietGlobalState.OFF).switchOn)
        for (global in listOf(QuietGlobalState.PRIORITY, QuietGlobalState.ALARMS, QuietGlobalState.NONE)) {
            assertEquals(true, state.copy(ownedRule = QuietOwnedState.UNKNOWN, globalDnd = global).switchOn)
        }
        assertEquals(false, state.copy(ownedRule = QuietOwnedState.UNKNOWN, globalDnd = QuietGlobalState.OFF).switchOn)
        assertNull(state.copy(ownedRule = QuietOwnedState.UNKNOWN, globalDnd = QuietGlobalState.UNKNOWN).switchOn)
        assertEquals(false, state.copy(accessGranted = false, ownedRule = QuietOwnedState.ACTIVE).switchOn)
        assertEquals(false, QuietSnapshot().switchOn)
    }

    @Test fun `reading without access reports actual global DND and never creates a rule`() = runBlocking {
        val backend = FakeBackend().apply { access = false; global = QuietGlobalState.ALARMS }
        val state = controller(backend).refresh()
        assertFalse(state.accessGranted)
        assertEquals(QuietGlobalState.ALARMS, state.globalDnd)
        assertEquals(QuietOwnedState.UNKNOWN, state.ownedRule)
        assertNull(state.ruleId)
        assertTrue(backend.writes.isEmpty())
        assertEquals(0, backend.ruleReads)
    }

    @Test fun `explicit modern prepare creates an inactive mode without activating DND`() = runBlocking {
        val backend = FakeBackend()
        val result = controller(backend).prepare()
        assertTrue(result.applied)
        assertEquals(QuietOwnedState.INACTIVE, result.snapshot.ownedRule)
        assertEquals(QuietGlobalState.OFF, result.snapshot.globalDnd)
        assertEquals(listOf("create inactive"), backend.writes)
    }

    @Test fun `preparing an existing active mode changes neither policy nor activation`() = runBlocking {
        val backend = FakeBackend().apply { existing = QuietRule("owned", true, QuietOwnedState.ACTIVE) }
        val result = controller(backend).prepare()
        assertTrue(result.applied)
        assertEquals("owned", result.snapshot.ruleId)
        assertEquals(QuietOwnedState.ACTIVE, result.snapshot.ownedRule)
        assertTrue(backend.writes.isEmpty())
    }

    @Test fun `on enables the existing rule before requesting activation`() = runBlocking {
        val backend = FakeBackend().apply { existing = QuietRule("owned", false, QuietOwnedState.INACTIVE) }
        val result = controller(backend).setEnabled(true)
        assertTrue(result.applied)
        assertEquals(QuietOwnedState.ACTIVE, result.snapshot.ownedRule)
        assertEquals(listOf("owned enabled true", "owned active true"), backend.writes)
    }

    @Test fun `accepted activation can precede its observed state without inventing success or failure`() = runBlocking {
        val backend = FakeBackend().apply {
            existing = QuietRule("owned", true, QuietOwnedState.INACTIVE)
            lagActivation = true
        }
        val control = controller(backend)
        val result = control.setEnabled(true)
        assertTrue("The API accepted the request", result.applied)
        assertNull(result.error)
        assertEquals("Observed state must not be replaced with requested state", QuietOwnedState.INACTIVE, result.snapshot.ownedRule)
        assertEquals(QuietGlobalState.OFF, result.snapshot.globalDnd)
        assertEquals(false, result.snapshot.doNotDisturbEnabled)

        backend.existing = backend.existing!!.copy(activation = QuietOwnedState.ACTIVE)
        backend.global = QuietGlobalState.PRIORITY
        val observedLater = control.refresh()
        assertEquals(QuietOwnedState.ACTIVE, observedLater.ownedRule)
        assertEquals(QuietGlobalState.PRIORITY, observedLater.globalDnd)
        assertEquals(true, observedLater.doNotDisturbEnabled)
    }

    @Test fun `modern off deactivates only our rule while another mode can keep DND on`() = runBlocking {
        val backend = FakeBackend().apply {
            existing = QuietRule("owned", true, QuietOwnedState.ACTIVE)
            global = QuietGlobalState.NONE
        }
        val result = controller(backend).setEnabled(false)
        assertTrue(result.applied)
        assertEquals(QuietOwnedState.INACTIVE, result.snapshot.ownedRule)
        assertEquals(QuietGlobalState.NONE, result.snapshot.globalDnd)
        assertEquals(false, result.snapshot.interruptionsAllowed)
        assertEquals(true, result.snapshot.doNotDisturbEnabled)
        assertEquals(listOf("owned active false"), backend.writes)
    }

    @Test fun `prepare and reads preserve the old rule until an explicit toggle migrates it`() = runBlocking {
        val backend = FakeBackend().apply { legacyRule = true }
        val control = controller(backend)
        control.refresh()
        control.prepare()
        assertTrue(backend.legacyRule)
        assertEquals(listOf("create inactive"), backend.writes)
        assertTrue(control.setEnabled(false).applied)
        assertFalse(backend.legacyRule)
        assertEquals(listOf("create inactive", "owned active false", "release legacy"), backend.writes)
    }

    @Test fun `off migrates the old rule even when no modern mode has been prepared`() = runBlocking {
        val backend = FakeBackend().apply { legacyRule = true }
        assertTrue(controller(backend).setEnabled(false).applied)
        assertFalse(backend.legacyRule)
        assertEquals(listOf("release legacy"), backend.writes)
    }

    @Test fun `failed activation preserves the old active mode until migration can succeed`() = runBlocking {
        val backend = FakeBackend().apply {
            existing = QuietRule("owned", true, QuietOwnedState.INACTIVE)
            legacyRule = true
            revokeDuringActivation = true
        }
        assertFalse(controller(backend).setEnabled(true).applied)
        assertTrue(backend.legacyRule)
        assertFalse("release legacy" in backend.writes)
    }

    @Test fun `off without an owned rule neither creates one nor clears global DND`() = runBlocking {
        val backend = FakeBackend().apply { global = QuietGlobalState.PRIORITY }
        val result = controller(backend).setEnabled(false)
        assertTrue(result.applied)
        assertEquals(QuietOwnedState.MISSING, result.snapshot.ownedRule)
        assertEquals(QuietGlobalState.PRIORITY, result.snapshot.globalDnd)
        assertTrue(backend.writes.isEmpty())
    }

    @Test fun `older Android does not infer owned activation from the global DND state`() = runBlocking {
        val backend = FakeBackend().apply {
            supportsActivation = false
            global = QuietGlobalState.PRIORITY
            existing = QuietRule("owned", true, QuietOwnedState.UNKNOWN)
        }
        val control = controller(backend)
        assertEquals(QuietOwnedState.UNKNOWN, control.refresh().ownedRule)
        assertEquals(QuietExceptionsScope.SHARED_ANDROID, control.refresh().exceptionsScope)
        val off = control.setEnabled(false)
        assertTrue(off.applied)
        assertEquals(QuietOwnedState.DISABLED, off.snapshot.ownedRule)
        assertEquals(QuietGlobalState.PRIORITY, off.snapshot.globalDnd)
    }

    @Test fun `explicit legacy On clears a native manual snooze before requesting activation`() = runBlocking {
        val backend = FakeBackend().apply {
            supportsActivation = false
            existing = QuietRule("owned", true, QuietOwnedState.UNKNOWN)
            global = QuietGlobalState.OFF
            legacySnoozed = true
        }
        val result = controller(backend).setEnabled(true)
        assertTrue(result.applied)
        assertEquals("A true condition alone cannot clear a legacy native snooze", QuietGlobalState.PRIORITY, result.snapshot.globalDnd)
        assertEquals(QuietOwnedState.UNKNOWN, result.snapshot.ownedRule)
        assertEquals(listOf("owned active false", "owned active true"), backend.writes.filter { " active " in it })
    }

    @Test fun `no access is an explicit failed change without writes`() = runBlocking {
        val backend = FakeBackend().apply { access = false }
        val result = controller(backend).setEnabled(true)
        assertFalse(result.applied)
        assertNotNull(result.error)
        assertFalse(result.snapshot.accessGranted)
        assertTrue(backend.writes.isEmpty())
    }

    @Test fun `revocation during activation is reported and never stored as on`() = runBlocking {
        val backend = FakeBackend().apply {
            existing = QuietRule("owned", true, QuietOwnedState.INACTIVE)
            revokeDuringActivation = true
        }
        val result = controller(backend).setEnabled(true)
        assertFalse(result.applied)
        assertNotNull(result.error)
        assertFalse(result.snapshot.accessGranted)
        assertEquals(QuietOwnedState.UNKNOWN, result.snapshot.ownedRule)
    }

    @Test fun `rejected disable stays visible as failure rather than pretending the rule is disabled`() = runBlocking {
        val backend = FakeBackend().apply {
            supportsActivation = false
            existing = QuietRule("owned", true, QuietOwnedState.ACTIVE)
            refuseEnableChange = true
        }
        val result = controller(backend).setEnabled(false)
        assertFalse(result.applied)
        assertNotNull(result.error)
        assertEquals(QuietOwnedState.UNKNOWN, result.snapshot.ownedRule)
        assertTrue(backend.existing!!.enabled)
    }

    @Test fun `ambiguous own rules fail without choosing or altering an arbitrary rule`() = runBlocking {
        val backend = FakeBackend().apply { duplicate = true }
        val result = controller(backend).setEnabled(true)
        assertFalse(result.applied)
        assertNotNull(result.error)
        assertTrue(backend.writes.isEmpty())
    }

    @Test fun `modern native exception scope never claims shared live inheritance`() = runBlocking {
        val backend = FakeBackend()
        assertEquals(QuietExceptionsScope.OWNED_RULE, controller(backend).refresh().exceptionsScope)
        backend.nativeRuleSettings = false
        assertEquals(QuietExceptionsScope.ANDROID_SETTINGS_ONLY, controller(backend).refresh().exceptionsScope)
    }

    @Test fun `concurrent explicit setup and activation share one owned mode`() = runBlocking {
        val backend = FakeBackend()
        val control = controller(backend)
        (1..12).map { index -> async {
            if (index % 2 == 0) control.prepare() else control.setEnabled(true)
        } }.awaitAll().forEach { assertTrue(it.applied) }
        assertEquals(1, backend.writes.count { it == "create inactive" })
        assertEquals(QuietOwnedState.ACTIVE, control.refresh().ownedRule)
    }

    private fun controller(backend: FakeBackend) = QuietController(backend, Dispatchers.Unconfined)

    private class FakeBackend : QuietBackend {
        override var supportsActivation = true
        override val changes: Flow<Unit> = emptyFlow()
        var access = true
        var global = QuietGlobalState.OFF
        var nativeRuleSettings = true
        var existing: QuietRule? = null
        var duplicate = false
        var revokeDuringActivation = false
        var refuseEnableChange = false
        var lagActivation = false
        var legacySnoozed: Boolean? = null
        var ruleReads = 0
        var legacyRule = false
        val writes = mutableListOf<String>()

        override fun hasAccess() = access
        override fun globalDnd() = global
        override fun hasNativeRuleSettings() = nativeRuleSettings
        override fun rules(): List<QuietRule> {
            ruleReads++
            check(access)
            if (duplicate) return listOf(QuietRule("first", true, QuietOwnedState.ACTIVE), QuietRule("second", true, QuietOwnedState.ACTIVE))
            return listOfNotNull(existing)
        }
        override fun createInactiveRule(): String {
            writes += "create inactive"
            existing = QuietRule("owned", supportsActivation, QuietOwnedState.INACTIVE)
            return "owned"
        }
        override fun releaseLegacyRule() {
            if (supportsActivation && legacyRule) {
                writes += "release legacy"
                legacyRule = false
            }
        }
        override fun setRuleEnabled(id: String, enabled: Boolean): Boolean {
            writes += "$id enabled $enabled"
            assertEquals("owned", id)
            if (refuseEnableChange) return false
            existing = existing!!.copy(enabled = enabled)
            return true
        }
        override fun setRuleActive(id: String, active: Boolean) {
            writes += "$id active $active"
            assertEquals("owned", id)
            if (revokeDuringActivation) {
                access = false
                throw SecurityException("revoked")
            }
            if (lagActivation) return
            if (!supportsActivation && legacySnoozed != null) {
                if (active && legacySnoozed == true) return
                if (!active) legacySnoozed = false
                global = if (active) QuietGlobalState.PRIORITY else QuietGlobalState.OFF
            }
            existing = existing!!.copy(activation = if (supportsActivation) {
                if (active) QuietOwnedState.ACTIVE else QuietOwnedState.INACTIVE
            } else QuietOwnedState.UNKNOWN)
        }
    }
}
