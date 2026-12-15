/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.app.AutomaticZenRule
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.service.notification.Condition
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.blackwhite.phone.data.SettingsStore
import dev.blackwhite.phone.platform.QuietController
import dev.blackwhite.phone.platform.QuietOwnedState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InterruptionsUiTest {
    @Test fun turningDoNotDisturbOnQuietsThePhoneAndOffRestoresIt() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val notifications = context.getSystemService(NotificationManager::class.java)
        val audio = context.getSystemService(AudioManager::class.java)
        val controller = QuietController.get(context)
        val store = SettingsStore.get(context)
        val beforeSettings = store.state.value
        val beforeFilter = notifications.currentInterruptionFilter
        val beforeAccess = notifications.isNotificationPolicyAccessGranted
        assumeTrue("Grant the debug app Do Not Disturb access in Android before this UI mutation test", beforeAccess)
        val beforeRinger = audio.ringerMode
        val streams = listOf(AudioManager.STREAM_RING, AudioManager.STREAM_NOTIFICATION,
            AudioManager.STREAM_MUSIC, AudioManager.STREAM_SYSTEM, AudioManager.STREAM_ALARM)
        fun levels() = streams.associateWith(audio::getStreamVolume)
        val beforeLevels = levels()
        val recovery = context.getSharedPreferences("volume_silence", Context.MODE_PRIVATE)
        val beforeRecovery = recovery.all.toMap()
        assumeTrue("Restore any pending volume recovery before this DND-only callback test", !recovery.contains("baseline"))
        val configuration = ComponentName(context, MainActivity::class.java)
        val conditionId = Uri.Builder().scheme(Condition.SCHEME).authority(context.packageName).appendPath("quiet").build()
        fun ownsLegacy(rule: AutomaticZenRule) = rule.conditionId == conditionId && rule.configurationActivity == configuration
        fun owns(rule: AutomaticZenRule) = if (Build.VERSION.SDK_INT >= 35)
            rule.owner == null && rule.configurationActivity == null else ownsLegacy(rule)
        fun activations(ids: Set<String>): Map<String, Int> = if (Build.VERSION.SDK_INT >= 35)
            ids.associateWith(notifications::getAutomaticZenRuleState) else emptyMap()
        var beforeRules: Map<String, AutomaticZenRule>? = null
        var beforeActivations: Map<String, Int> = emptyMap()
        var beforePolicy: NotificationManager.Policy? = null
        var createdId: String? = null
        var activationAttempted = false
        var failure: Throwable? = null
        fun retain(error: Throwable) { failure?.addSuppressed(error) ?: run { failure = error } }
        fun assertExistingRulesUnchanged() {
            val baseline = requireNotNull(beforeRules)
            assertEquals("Existing mode configurations stay unchanged", baseline,
                notifications.automaticZenRules.filterKeys { it != createdId })
            assertEquals("Existing mode activations stay unchanged", beforeActivations, activations(baseline.keys))
            assertEquals("Android's existing interruption exceptions stay unchanged", beforePolicy, notifications.notificationPolicy)
        }
        try {
            assertTrue("DND mutation is restricted to the isolated debug app", context.packageName.endsWith(".debug"))
            assertEquals("This callback regression requires interruptions initially allowed; no existing mode is disabled",
                NotificationManager.INTERRUPTION_FILTER_ALL, beforeFilter)
            assertTrue("The app's actual policy access must satisfy the controller access gate",
                runBlocking { controller.refresh() }.accessGranted)
            beforeRules = notifications.automaticZenRules.toMap()
            beforeActivations = activations(requireNotNull(beforeRules).keys)
            beforePolicy = notifications.notificationPolicy
            assertTrue("No existing launcher mode may be overwritten", requireNotNull(beforeRules).values.none(::owns))
            assertTrue("The callback test must not migrate an existing legacy launcher mode",
                requireNotNull(beforeRules).values.none(::ownsLegacy))
            assertTrue("Prepare only local onboarding for the UI callback test", runBlocking {
                store.update { it.withSetupHandled().copy(onboarded = true, doNotDisturbExplained = true, showInterruptionsOnHome = true,
                    focusSwitchEnabled = false, focusSwitchDnd = true, focusSwitchBlockApps = false,
                    focusSwitchOwnsDnd = false, focusSwitchOwnsGrayscale = false) }
            })
            val ui = LauncherTestUi()
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var originalIntent: Intent
                scenario.onActivity { originalIntent = Intent(it.intent) }
                var scenarioFailure: Throwable? = null
                try {
                    ui.awaitPage("Home")
                    ui.await("Do Not Disturb starts off when Android allows interruptions") {
                        ui.control("Focus switch").let { it.isEnabled && it.isCheckable && !it.isChecked }
                    }
                    activationAttempted = true
                    ui.click("Focus switch")
                    awaitObserved("Switching Do Not Disturb on activates our priority mode") {
                        val observed = runBlocking { controller.refresh() }
                        createdId = observed.ruleId
                        observed.doNotDisturbEnabled == true &&
                            notifications.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_PRIORITY &&
                            (Build.VERSION.SDK_INT < 35 || observed.ownedRule == QuietOwnedState.ACTIVE)
                    }
                    ui.await("The checked switch reflects the observed restricted mode") {
                        ui.control("Focus switch").let { it.isEnabled && it.isCheckable && it.isChecked }
                    }
                    assertExistingRulesUnchanged()
                    assertEquals("Blocking interruptions leaves the audio sliders unchanged", beforeLevels, levels())

                    ui.click("Focus switch")
                    awaitObserved("Switching Do Not Disturb off disables our mode and restores the global state") {
                        val observed = runBlocking { controller.refresh() }
                        observed.doNotDisturbEnabled == false && observed.ownedRule ==
                            (if (Build.VERSION.SDK_INT >= 35) QuietOwnedState.INACTIVE else QuietOwnedState.DISABLED) &&
                            notifications.currentInterruptionFilter == beforeFilter
                    }
                    ui.await("The unchecked switch reflects the observed restored mode") {
                        ui.control("Focus switch").let { it.isEnabled && it.isCheckable && !it.isChecked }
                    }
                    assertExistingRulesUnchanged()
                } catch (error: Throwable) {
                    scenarioFailure = error
                    throw error
                } finally {
                    try { ui.restoreScenarioForClose(scenario, originalIntent) }
                    catch (cleanupError: Throwable) {
                        if (scenarioFailure != null) scenarioFailure.addSuppressed(cleanupError) else throw cleanupError
                    }
                }
            }
        } catch (error: Throwable) { retain(error) }
        finally {
            try {
                val baseline = beforeRules
                if (activationAttempted && baseline != null) {
                    if (createdId == null) {
                        val candidates = notifications.automaticZenRules.filter { (id, rule) -> id !in baseline && owns(rule) }
                        assertTrue("Cleanup refuses ambiguous newly created launcher modes", candidates.size <= 1)
                        createdId = candidates.keys.singleOrNull()
                    }
                    createdId?.let { id ->
                        assertFalse("Cleanup cannot remove a pre-existing mode", baseline.containsKey(id))
                        notifications.getAutomaticZenRule(id)?.let { rule ->
                            assertTrue("Cleanup requires the created app-owned mode identity", owns(rule))
                            try { assertTrue("Cleanup disables only our created mode", runBlocking { controller.setEnabled(false) }.applied) }
                            finally {
                                notifications.getAutomaticZenRule(id)?.let { current ->
                                    assertTrue("Removal retains the strict ownership guard", owns(current))
                                    assertTrue("Remove only the mode created by this test", notifications.removeAutomaticZenRule(id))
                                }
                            }
                        }
                    }
                    awaitObserved("Cleanup restores the original Android interruption filter") {
                        notifications.currentInterruptionFilter == beforeFilter
                    }
                    assertExistingRulesUnchanged()
                }
            } catch (cleanupError: Throwable) { retain(cleanupError) }
            try {
                assertTrue("Restore the original local settings", runBlocking { store.update { beforeSettings } })
                assertEquals("Original local settings are intact", beforeSettings, store.state.value)
                assertEquals("Legacy audio recovery data remains intact", beforeRecovery, recovery.all)
                assertEquals("Audio sliders remain unchanged", beforeLevels, levels())
                assertEquals("Ringer mode remains unchanged", beforeRinger, audio.ringerMode)
                assertEquals("User policy access remains unchanged", beforeAccess, notifications.isNotificationPolicyAccessGranted)
                assertEquals("Global DND returns to its original state", beforeFilter, notifications.currentInterruptionFilter)
            } catch (restorationError: Throwable) { retain(restorationError) }
        }
        failure?.let { throw it }
    }

    private fun awaitObserved(description: String, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 5_000L
        do {
            if (condition()) return
            SystemClock.sleep(100L)
        } while (SystemClock.elapsedRealtime() < deadline)
        throw AssertionError("Timed out: $description")
    }
}
