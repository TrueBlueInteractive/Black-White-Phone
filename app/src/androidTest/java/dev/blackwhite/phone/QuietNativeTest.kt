/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.app.AutomaticZenRule
import android.app.NotificationManager
import android.app.UiAutomation
import android.content.ComponentName
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.Condition
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.blackwhite.phone.platform.QuietController
import dev.blackwhite.phone.platform.QuietGlobalState
import dev.blackwhite.phone.platform.QuietExceptionsScope
import dev.blackwhite.phone.platform.QuietOwnedState
import java.io.File
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class QuietNativeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val notifications get() = context.getSystemService(NotificationManager::class.java)
    private val configuration get() = ComponentName(context, MainActivity::class.java)
    private val conditionId get() = Uri.Builder().scheme(Condition.SCHEME)
        .authority(context.packageName).appendPath("quiet").build()

    @Test fun ownedQuietRuleActivatesAndRestoresWithoutChangingUserPolicyAccess() {
        val automation = requireNotNull(instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES))
        val controller = QuietController.get(context)
        val baselineFilter = notifications.currentInterruptionFilter
        val baselineAccess = notifications.isNotificationPolicyAccessGranted
        assumeTrue("Native implicit-mode checks require existing user-granted access", baselineAccess)
        val baselinePolicy = notifications.notificationPolicy
        val report = JSONObject().put("capturedAtMillis", System.currentTimeMillis())
            .put("sdk", Build.VERSION.SDK_INT).put("package", context.packageName)
            .put("baselineInterruptionFilter", baselineFilter).put("baselinePolicyAccess", baselineAccess)
            .put("snapshotScope", "Rules readable through the public NotificationManager API; configurations compared only in memory")
            .put("nativeSettingsOpened", false)
        var baselineRules: Map<String, AutomaticZenRule>? = null
        var baselineActivations: Map<String, Int> = emptyMap()
        var createdId: String? = null
        var prepareAttempted = false
        var phase = "preflight"
        var failure: Throwable? = null
        fun <T> readAllRules(read: () -> T): T {
            automation.adoptShellPermissionIdentity("android.permission.MANAGE_NOTIFICATIONS")
            return try { read() } finally { automation.dropShellPermissionIdentity() }
        }
        fun retain(error: Throwable) { failure?.addSuppressed(error) ?: run { failure = error } }
        fun assertOtherRulesUnchanged() {
            val before = requireNotNull(baselineRules)
            val after = readAllRules { notifications.automaticZenRules.filterKeys { it != createdId } }
            assertTrue("Existing readable rule identities and configurations stay unchanged", before == after)
            assertTrue("Existing readable rule activation stays unchanged", baselineActivations == readAllRules { activations(before.keys) })
        }
        try {
            assertTrue("Native mutation test is restricted to the isolated QA app", context.packageName.endsWith(".debug"))
            assertTrue("The original interruption filter must be observable", baselineFilter in setOf(
                NotificationManager.INTERRUPTION_FILTER_ALL, NotificationManager.INTERRUPTION_FILTER_PRIORITY,
                NotificationManager.INTERRUPTION_FILTER_ALARMS, NotificationManager.INTERRUPTION_FILTER_NONE))
            val preflight = runBlocking { controller.refresh() }
            report.put("controllerAccess", preflight.accessGranted)
            assertTrue("Controller access uses the user's existing grant without privileged global-DND identity", preflight.accessGranted)
            assumeTrue("Never overwrite an existing owned mode during the mutation test",
                notifications.automaticZenRules.values.none(::owns))
            val beforeRules = readAllRules { notifications.automaticZenRules.toMap() }
            baselineRules = beforeRules
            baselineActivations = readAllRules { activations(beforeRules.keys) }
            report.put("existingReadableRuleCount", beforeRules.size)
            assertEquals("Preflight must leave the global filter unchanged", baselineFilter, notifications.currentInterruptionFilter)

            phase = "prepare"
            prepareAttempted = true
            val prepared = runBlocking { controller.prepare() }
            createdId = prepared.snapshot.ruleId
            assertTrue("Android accepts creation of an inactive rule", prepared.applied)
            val id = requireNotNull(createdId) { "Android must return the created owned rule" }
            assertFalse("The created rule must not replace a pre-existing identity", beforeRules.containsKey(id))
            val inactiveRule = requireNotNull(notifications.getAutomaticZenRule(id))
            assertTrue("The created rule satisfies ownership within the caller-owned API result", owns(inactiveRule))
            val inactiveState = if (Build.VERSION.SDK_INT >= 35) QuietOwnedState.INACTIVE else QuietOwnedState.DISABLED
            assertEquals(inactiveState, runBlocking { controller.refresh() }.ownedRule)
            assertEquals("Preparing an inactive rule does not activate DND", baselineFilter, notifications.currentInterruptionFilter)
            assertEquals("Preparation copies the complete Android policy, including its opaque exception flags",
                baselinePolicy, notifications.notificationPolicy)
            val settingsIntent = requireNotNull(controller.exceptionsSettingsIntent(prepared.snapshot))
            if (prepared.snapshot.exceptionsScope == QuietExceptionsScope.OWNED_RULE) {
                assertEquals(Settings.ACTION_AUTOMATIC_ZEN_RULE_SETTINGS, settingsIntent.action)
                assertEquals("The Android exceptions link targets the actual returned rule",
                    id, settingsIntent.getStringExtra(Settings.EXTRA_AUTOMATIC_ZEN_RULE_ID))
                assertNotNull("The supported native mode settings link resolves",
                    settingsIntent.resolveActivity(context.packageManager))
            } else {
                assertEquals(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS, settingsIntent.action)
            }
            assertOtherRulesUnchanged()
            report.put("prepareCreatedInactive", true).put("existingPolicyCopiedExactly", true)
                .put("nativeSettingsLinkValidated", true)

            phase = "enable"
            val enableStarted = SystemClock.elapsedRealtime()
            assertTrue("Android accepts enabling only our rule", runBlocking { controller.setEnabled(true) }.applied)
            awaitObserved("Our rule becomes active and global DND is on") {
                val observed = runBlocking { controller.refresh() }
                val own = notifications.getAutomaticZenRule(id)
                own != null && owns(own) && own.isEnabled &&
                    (Build.VERSION.SDK_INT < 35 || observed.ownedRule == QuietOwnedState.ACTIVE) &&
                    observed.globalDnd != QuietGlobalState.OFF && observed.globalDnd != QuietGlobalState.UNKNOWN
            }
            report.put("enableObservedMillis", SystemClock.elapsedRealtime() - enableStarted)
                .put("ownedActiveObserved", Build.VERSION.SDK_INT >= 35)
                .put("activeInterruptionFilter", notifications.currentInterruptionFilter)
            assertOtherRulesUnchanged()

            phase = "disable"
            val disableStarted = SystemClock.elapsedRealtime()
            assertTrue("Android accepts disabling only our rule", runBlocking { controller.setEnabled(false) }.applied)
            awaitObserved("Our rule is inactive and the original global filter returns") {
                runBlocking { controller.refresh() }.ownedRule == inactiveState &&
                    notifications.currentInterruptionFilter == baselineFilter
            }
            report.put("disableObservedMillis", SystemClock.elapsedRealtime() - disableStarted)
                .put("ownedInactiveObserved", true).put("offInterruptionFilter", notifications.currentInterruptionFilter)
            assertOtherRulesUnchanged()
        } catch (error: Throwable) {
            report.put("failurePhase", phase).put("failureType", error.javaClass.simpleName)
            retain(error)
        } finally {
            try {
                val beforeRules = baselineRules
                if (prepareAttempted && beforeRules != null) {
                    // A failed prepare can still have created one inactive rule. Never select an old or foreign rule.
                    if (createdId == null) {
                        val candidates = notifications.automaticZenRules.filter { (id, rule) ->
                            id !in beforeRules.keys && owns(rule)
                        }
                        assertTrue("Cleanup refuses ambiguous new owned rules", candidates.size <= 1)
                        createdId = candidates.keys.singleOrNull()
                    }
                    createdId?.let { id ->
                        assertFalse("Cleanup cannot remove any pre-existing rule", beforeRules.containsKey(id))
                        notifications.getAutomaticZenRule(id)?.let { rule ->
                            assertTrue("Cleanup only targets the newly created caller-owned mode", owns(rule))
                            try {
                                assertTrue("Cleanup deactivates our created rule",
                                    runBlocking { controller.setEnabled(false) }.applied)
                            } finally {
                                val current = notifications.getAutomaticZenRule(id)
                                if (current != null) {
                                    assertTrue("Removal retains the strict ownership guard", owns(current))
                                    assertTrue("Android removes only the created owned rule", notifications.removeAutomaticZenRule(id))
                                }
                            }
                        }
                    }
                    awaitObserved("Owned test rule is gone and the original global filter is restored") {
                        (createdId == null || notifications.getAutomaticZenRule(createdId) == null) &&
                            notifications.currentInterruptionFilter == baselineFilter
                    }
                    assertOtherRulesUnchanged()
                    assertEquals("The user's original Android notification policy is unchanged after cleanup",
                        baselinePolicy, notifications.notificationPolicy)
                    report.put("createdRuleRemoved", true).put("existingRulesUnchanged", true)
                        .put("userPolicyUnchanged", true)
                }
            } catch (cleanupError: Throwable) { retain(cleanupError) }
            finally {
                try { automation.dropShellPermissionIdentity() }
                catch (identityError: Throwable) { retain(identityError) }
            }
            try {
                val finalAccess = notifications.isNotificationPolicyAccessGranted
                val finalFilter = notifications.currentInterruptionFilter
                report.put("finalPolicyAccess", finalAccess).put("finalInterruptionFilter", finalFilter)
                    .put("userPolicyAccessChanged", finalAccess != baselineAccess)
                assertEquals("The user's policy access remains unchanged after dropping adopted identity", baselineAccess, finalAccess)
                assertEquals("The global filter returns to its original value", baselineFilter, finalFilter)
                report.put("policyAccessRestored", true).put("globalFilterRestored", true)
            } catch (restorationError: Throwable) { retain(restorationError) }
            report.put("prepareAttempted", prepareAttempted).put("passed", failure == null)
            try { writeReport(report) } catch (outputError: Throwable) { retain(outputError) }
        }
        failure?.let { throw it }
    }

    private fun owns(rule: AutomaticZenRule) = if (Build.VERSION.SDK_INT >= 35)
        (rule.owner == null && rule.configurationActivity == null) ||
            (rule.conditionId == conditionId && rule.configurationActivity == configuration)
        else rule.conditionId == conditionId && rule.configurationActivity == configuration

    private fun activations(ids: Set<String>): Map<String, Int> = if (Build.VERSION.SDK_INT >= 35)
        ids.associateWith { notifications.getAutomaticZenRuleState(it) } else emptyMap()

    private fun awaitObserved(description: String, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 5_000L
        do {
            if (condition()) return
            SystemClock.sleep(100L)
        } while (SystemClock.elapsedRealtime() < deadline)
        throw AssertionError("Timed out: $description")
    }

    private fun writeReport(report: JSONObject) {
        val supplied = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        val directory = if (supplied != null) File(supplied, "quiet-native") else
            requireNotNull(context.getExternalFilesDir("quiet-native"))
        assertTrue("Quiet native output is writable", directory.isDirectory || directory.mkdirs())
        val file = File(directory, "controller.json")
        file.writeText(report.toString(2))
        instrumentation.sendStatus(0, Bundle().apply { putString("quiet_native_report", file.absolutePath) })
    }
}
