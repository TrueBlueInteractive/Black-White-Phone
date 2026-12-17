/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.blackwhite.phone.data.SettingsStore
import dev.blackwhite.phone.domain.BlockSchedule
import dev.blackwhite.phone.platform.FocusAccessibilityService
import dev.blackwhite.phone.platform.FocusPermissions
import dev.blackwhite.phone.platform.QuietController
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Changes real Android grants only on the disposable emulator, restoring every original setting. */
@RunWith(AndroidJUnit4::class)
class PermissionRevocationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val ui = LauncherTestUi()

    @Test fun nativeRevocationKeepsFocusRecoverableAndSavedSchedulesVisible() {
        assumeTrue("Native grant mutations run only on an emulator", Build.HARDWARE in setOf("ranchu", "goldfish"))
        assertTrue("Only the isolated QA package may be changed", context.packageName.endsWith(".debug"))
        val store = SettingsStore.get(context)
        val before = store.state.value
        assumeTrue("Do not interrupt an existing Focus session", !before.focusSwitchEnabled && !before.focusSwitchNeedsRelease)
        val notifications = context.getSystemService(NotificationManager::class.java)
        val originalFilter = notifications.currentInterruptionFilter
        assumeTrue("Do not interrupt an existing Android mode", originalFilter == NotificationManager.INTERRUPTION_FILTER_ALL)
        val access = FocusPermissions(context)
        val quiet = QuietController.get(context)
        val originalDnd = notifications.isNotificationPolicyAccessGranted
        val originalServices = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        val originalUsage = Regex("GET_USAGE_STATS: ([a-z_]+)").find(shell("cmd appops get ${context.packageName} GET_USAGE_STATS"))
            ?.groupValues?.get(1) ?: "default"
        val component = ComponentName(context, FocusAccessibilityService::class.java).flattenToString()
        val otherServices = originalServices.orEmpty().split(':').filter { it.isNotBlank() && it != component }
        var originalRuleIds: Set<String>? = null
        fun dnd(allowed: Boolean) {
            shell("cmd notification ${if (allowed) "allow_dnd" else "disallow_dnd"} ${context.packageName}")
            ui.await("Android DND access is $allowed") { notifications.isNotificationPolicyAccessGranted == allowed }
        }
        fun usage(allowed: Boolean) {
            shell("cmd appops set ${context.packageName} GET_USAGE_STATS ${if (allowed) "allow" else "ignore"}")
            ui.await("Android Usage access is $allowed") { access.snapshot().usageAccess == allowed }
        }
        fun blocking(allowed: Boolean) {
            val services = if (allowed) otherServices + component else otherServices
            writeSecure(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, services.joinToString(":"))
            ui.await("Android Accessibility connection is $allowed") { access.snapshot().serviceConnected == allowed }
        }
        fun resume(scenario: ActivityScenario<MainActivity>) {
            scenario.moveToState(Lifecycle.State.CREATED)
            scenario.moveToState(Lifecycle.State.RESUMED)
        }
        try {
            dnd(true)
            val ruleIds = notifications.automaticZenRules.keys.toSet()
            assumeTrue("Do not disturb existing app-owned Android modes", ruleIds.isEmpty())
            originalRuleIds = ruleIds
            usage(true)
            blocking(true)
            assertTrue(runBlocking { store.update { it.withSetupHandled().copy(focusConsent = false,
                showInterruptionsOnHome = true, focusSwitchEnabled = false, focusSwitchDnd = true,
                focusSwitchBlockApps = true, focusSwitchPackages = setOf("sample.app"),
                schedules = listOf(BlockSchedule("native-recovery", "Evening", setOf("sample.app"), (1..7).toSet(), 0, 1439))) } })
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var original: Intent
                scenario.onActivity { original = Intent(it.intent) }
                try {
                    ui.navigate("Home")
                    ui.click("Focus switch")
                    ui.text("Time for other things")
                    ui.click("I agree · Continue")
                    ui.awaitPage("Home")
                    assertTrue("Existing native access still requires explicit app-blocking consent", store.state.value.focusConsent)
                    ui.click("Focus switch")
                    ui.await("Focus owns an active Android mode") {
                        store.state.value.focusSwitchEnabled && store.state.value.focusSwitchOwnsDnd &&
                            runBlocking { quiet.refresh() }.switchOn == true
                    }
                    dnd(false)
                    ui.awaitPage("Home")
                    assertTrue(ui.control("Focus switch").isChecked)
                    ui.click("Focus switch")
                    ui.await("Focus turns off despite revoked DND access") { !store.state.value.focusSwitchEnabled }
                    ui.control("Allow Do Not Disturb access")
                    assertTrue("Ownership is retained until Android can be released", store.state.value.focusSwitchOwnsDnd)
                    dnd(true)
                    resume(scenario)
                    ui.click("Release Android controls")
                    ui.await("Regrant allows pending ownership cleanup") { !store.state.value.focusSwitchNeedsRelease }
                    ui.click("Back")
                    ui.navigate("Home")
                    ui.click("Focus switch")
                    ui.await("Focus works again after DND recovery") { store.state.value.focusSwitchEnabled }
                    blocking(false)
                    ui.awaitPage("Home")
                    ui.click("Focus switch")
                    ui.await("Focus can turn off without Accessibility") { !store.state.value.focusSwitchEnabled && !store.state.value.focusSwitchNeedsRelease }
                    ui.click("Focus switch")
                    ui.text("Restore app blocking")
                    assertFalse(ui.hasText("I agree · Open system settings"))
                    ui.click("Not now")
                    usage(false)
                    ui.navigate("Permissions")
                    resume(scenario)
                    assertRowStatus("Accessibility", "Not allowed")
                    assertRowStatus("Usage access", "Not allowed")
                    assertRowStatus("Do Not Disturb", "Allowed")
                    ui.navigate("Detox")
                    ui.expandGroup("Schedules")
                    ui.text("Paused · App blocking access required")
                    ui.click("Evening enabled")
                    ui.await("Saved schedules remain controllable") { !store.state.value.schedules.single().enabled }
                    blocking(true)
                    usage(true)
                    ui.navigate("Permissions")
                    resume(scenario)
                    assertRowStatus("Accessibility", "Allowed")
                    assertRowStatus("Usage access", "Allowed")
                    assertTrue("Recovery preserves the existing consent", store.state.value.focusConsent)
                    assertFalse("Recovery preserves schedule edits", store.state.value.schedules.single().enabled)
                    ui.navigate("Home")
                    ui.click("Focus switch")
                    ui.await("Focus starts after Accessibility recovery") { store.state.value.focusSwitchEnabled }
                    ui.click("Focus switch")
                    ui.await("Focus releases Android after recovery") { !store.state.value.focusSwitchEnabled && !store.state.value.focusSwitchNeedsRelease }
                    assertEquals(originalFilter, notifications.currentInterruptionFilter)
                } finally { ui.restoreScenarioForClose(scenario, original) }
            }
        } finally {
            try {
                dnd(true)
                originalRuleIds?.let { ids ->
                    runBlocking { quiet.setEnabled(false) }
                    (notifications.automaticZenRules.keys - ids).forEach { assertTrue(notifications.removeAutomaticZenRule(it)) }
                }
            } finally {
                dnd(originalDnd)
                shell("cmd appops set ${context.packageName} GET_USAGE_STATS $originalUsage")
                writeSecure(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, originalServices)
                assertTrue(runBlocking { store.update { before } })
            }
        }
        assertEquals(originalFilter, notifications.currentInterruptionFilter)
        assertEquals(originalDnd, notifications.isNotificationPolicyAccessGranted)
        assertEquals(originalServices, Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES))
    }

    private fun assertRowStatus(label: String, status: String) {
        ui.await("$label reports $status") { texts(ui.control(label)).any { it == status } }
    }

    private fun texts(node: AccessibilityNodeInfo): Sequence<String> = sequence {
        node.text?.toString()?.let { yield(it) }
        for (index in 0 until node.childCount) node.getChild(index)?.let { yieldAll(texts(it)) }
    }

    private fun writeSecure(key: String, value: String?) {
        ui.automation.adoptShellPermissionIdentity("android.permission.WRITE_SECURE_SETTINGS")
        try { assertTrue(Settings.Secure.putString(context.contentResolver, key, value)) }
        finally { ui.automation.dropShellPermissionIdentity() }
    }

    private fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(ui.automation.executeShellCommand(command))
        .bufferedReader().use { it.readText().trim() }.also {
            assertFalse("Android rejected $command: $it", it.contains("Exception") || it.startsWith("Error"))
        }
}
