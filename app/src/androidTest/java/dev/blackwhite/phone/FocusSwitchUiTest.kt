/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.app.NotificationManager
import android.content.Intent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.blackwhite.phone.data.SettingsStore
import dev.blackwhite.phone.platform.AppCatalog
import dev.blackwhite.phone.platform.PermissionStatus
import dev.blackwhite.phone.platform.QuietSnapshot
import dev.blackwhite.phone.ui.FocusSwitchSettings
import dev.blackwhite.phone.ui.HomeDoNotDisturbSwitch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FocusSwitchUiTest {
    @Test fun homeFocusCanBeTurnedOffAfterAccessIsRevoked() {
        val ui = LauncherTestUi()
        val enabled = mutableStateOf(true)
        var requests = 0
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var originalIntent: Intent
            scenario.onActivity { activity ->
                originalIntent = Intent(activity.intent)
                activity.setContent {
                    HomeDoNotDisturbSwitch(enabled.value, busy = false, onChange = { enabled.value = it }, onSettings = {},
                        accessGranted = false, onRequestAccess = { requests++ })
                }
            }
            try {
                assertTrue(ui.control("Focus switch").isChecked)
                ui.click("Focus switch")
                ui.await("Focus switches off without requesting access") { !enabled.value }
                assertEquals(0, requests)
                ui.click("Focus switch")
                ui.await("Turning Focus back on offers recovery") { requests == 1 }
                assertFalse(enabled.value)
            } finally { ui.restoreScenarioForClose(scenario, originalIntent) }
        }
    }

    @Test fun revokedAccessHasRecoveryActionsAndFocusCanStillBeTurnedOff() {
        val ui = LauncherTestUi()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val original = SettingsStore.get(context).state.value
        val quiet = mutableStateOf(QuietSnapshot(accessGranted = true))
        val permissions = mutableStateOf(PermissionStatus(true, true, true, true))
        val enabled = mutableStateOf(true)
        val blockApps = mutableStateOf(true)
        val changes = mutableListOf<Boolean>()
        var dndRequests = 0
        var blockingRequests = 0
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var originalIntent: Intent
            scenario.onActivity { activity ->
                originalIntent = Intent(activity.intent)
                activity.setContent {
                    FocusSwitchSettings(original.copy(focusSwitchEnabled = enabled.value, focusSwitchDnd = true,
                        focusSwitchBlockApps = blockApps.value, focusConsent = true, focusSwitchOwnsDnd = false,
                        focusSwitchOwnsGrayscale = false), quiet.value, permissions.value,
                        busy = false, hasSavedVolumes = false, onChange = { changes += it }, onSave = {},
                        onPosition = {}, onApps = {}, onAccess = { dndRequests++ }, onProtection = { blockingRequests++ },
                        onExceptions = {}, onRestore = {}, onForget = {}, onDismiss = {})
                }
            }
            try {
                assertTrue(ui.control("Enabled").isChecked)
                scenario.onActivity {
                    quiet.value = QuietSnapshot(accessGranted = false)
                    permissions.value = PermissionStatus(true, false, false, true)
                }
                ui.click("Allow Do Not Disturb access")
                ui.click("Allow app blocking access")
                assertEquals(1, dndRequests)
                assertEquals(1, blockingRequests)
                ui.click("Enabled")
                assertEquals("Turning Focus off needs no new permission", listOf(false), changes)
                scenario.onActivity {
                    enabled.value = false
                    blockApps.value = false
                    permissions.value = PermissionStatus(true, true, false, true)
                }
                ui.click("Block selected apps")
                assertEquals("Configuring blocking also recovers a disconnected service", 2, blockingRequests)
            } finally { ui.restoreScenarioForClose(scenario, originalIntent) }
        }
    }

    @Test fun legacyColorReleaseRequestsMissingAccessBeforeRetrying() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val store = SettingsStore.get(context)
        val before = store.state.value
        val notifications = context.getSystemService(NotificationManager::class.java)
        val originalFilter = notifications.currentInterruptionFilter
        val originalAccess = notifications.isNotificationPolicyAccessGranted
        val access = mutableStateOf(false)
        var requests = 0
        val changes = mutableListOf<Boolean>()
        val ui = LauncherTestUi()
        try {
            assertTrue(runBlocking { store.update { it.withSetupHandled() } })
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var originalIntent: Intent
                scenario.onActivity { activity ->
                    originalIntent = Intent(activity.intent)
                    activity.setContent {
                        FocusSwitchSettings(before.copy(focusSwitchEnabled = false, focusSwitchDnd = false,
                            focusSwitchBlockApps = false, focusSwitchOwnsDnd = false, focusSwitchOwnsGrayscale = true),
                            QuietSnapshot(accessGranted = access.value), PermissionStatus(false, false, false, false),
                            busy = false, hasSavedVolumes = false, onChange = { changes += it }, onSave = {},
                            onPosition = {}, onApps = {}, onAccess = { requests++ }, onProtection = {},
                            onExceptions = {}, onRestore = {}, onForget = {}, onDismiss = {})
                    }
                }
                try {
                    ui.click("Release Android controls")
                    ui.await("Legacy release can request permission even with DND deselected") { requests == 1 }
                    assertTrue("No native release is attempted without access", changes.isEmpty())
                    scenario.onActivity { access.value = true }
                    instrumentation.waitForIdleSync()
                    ui.click("Release Android controls")
                    ui.await("Release retries once access is available") { changes == listOf(false) }
                    assertEquals(1, requests)
                } finally { ui.restoreScenarioForClose(scenario, originalIntent) }
            }
        } finally {
            assertTrue(runBlocking { store.update { before } })
            assertEquals("The recovery UI test never changes native DND", originalFilter, notifications.currentInterruptionFilter)
            assertEquals("The recovery UI test never changes native access", originalAccess, notifications.isNotificationPolicyAccessGranted)
        }
    }

    @Test fun configurationPersistsAndTurningOffNeedsNoNativePermission() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = SettingsStore.get(context)
        val before = store.state.value
        val notifications = context.getSystemService(NotificationManager::class.java)
        val originalFilter = notifications.currentInterruptionFilter
        val originalAccess = notifications.isNotificationPolicyAccessGranted
        val ui = LauncherTestUi()
        val fixture = runBlocking { AppCatalog(context).load() }.first { it.packageName == "dev.blackwhite.phone.fixture" }
        try {
            assertTrue(runBlocking { store.update {
                it.copy(focusSwitchEnabled = false, focusSwitchDnd = true, focusSwitchBlockApps = false,
                    focusSwitchPackages = emptySet(), focusSwitchOwnsDnd = false,
                    focusSwitchOwnsGrayscale = false, focusConsent = false, showInterruptionsOnHome = true).withSetupHandled()
            } })
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                ui.awaitPage("Home")
                assertTrue(ui.control("Focus switch").performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK))
                ui.control("Switch position")
                ui.click("Do Not Disturb")
                ui.await("DND can be deselected without granting native access") { !store.state.value.focusSwitchDnd }
                ui.click("Block selected apps")
                ui.text("Time for other things")
                assertFalse("Configuring app blocking never grants consent", store.state.value.focusConsent)
                assertFalse("Focus stays off while permission is requested", store.state.value.focusSwitchEnabled)
                ui.click("Not now")
                ui.click("Choose apps")
                ui.setText("Search apps", fixture.packageName)
                ui.click("${fixture.label}: ${fixture.componentString}")
                ui.click("Save")
                ui.await("The app selection is saved by package") { store.state.value.focusSwitchPackages == setOf(fixture.packageName) }
                ui.text("Time for other things")
                ui.click("Not now")
                ui.control("Switch position")
                scenario.recreate()
                ui.control("Switch position")
                assertFalse(store.state.value.focusSwitchDnd)
                assertTrue(store.state.value.focusSwitchBlockApps)
                assertFalse(store.state.value.focusSwitchEnabled)
                assertFalse("Programming does not grant enforcement consent", store.state.value.focusConsent)
                ui.click("Choose apps")
                ui.setText("Search apps", fixture.packageName)
                ui.click("${fixture.label}: ${fixture.componentString}")
                ui.click("Back")
                assertEquals("Cancelling preserves the app selection", setOf(fixture.packageName), store.state.value.focusSwitchPackages)
                ui.control("Switch position")
                ui.click("Back")
                ui.awaitPage("Home")
                ui.click("Focus switch")
                ui.text("Time for other things")
                assertFalse("Declining during configuration cannot enable Focus later", store.state.value.focusSwitchEnabled)
                ui.click("Not now")
                ui.awaitPage("Home")
                assertTrue(runBlocking { store.update { it.copy(focusSwitchEnabled = true) } })
                ui.await("Home reflects the saved program state") { ui.control("Focus switch").isChecked }
                ui.click("Focus switch")
                ui.await("Focus can always release its app blocks without granting access") { !store.state.value.focusSwitchEnabled }
            }
        } finally {
            assertTrue(runBlocking { store.update { before } })
            assertEquals("Configuration and app-only release never change native DND", originalFilter, notifications.currentInterruptionFilter)
            assertEquals(originalAccess, notifications.isNotificationPolicyAccessGranted)
        }
    }
}
