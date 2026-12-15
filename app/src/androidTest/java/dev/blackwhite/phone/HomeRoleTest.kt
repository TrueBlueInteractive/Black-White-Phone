/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.blackwhite.phone.data.SettingsStore
import java.io.File
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeRoleTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val ui = LauncherTestUi()

    @Test fun defaultHomeCanBeCancelledSelectedAndRestored() {
        val store = SettingsStore.get(context)
        val before = store.state.value
        val home = NativeHomeController(ui)
        val evidence = JSONObject().put("device", Build.MODEL).put("sdk", Build.VERSION.SDK_INT)
            .put("qaComponent", home.qa.flattenToString()).put("originalHome", home.original.flattenToString())
            .put("settingsPackage", home.settingsPackage).put("rolePackage", home.rolePackage)
        var originalFailure: Throwable? = null
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var scenarioIntent: Intent
            scenario.onActivity { scenarioIntent = Intent(it.intent) }
            try {
                assertTrue(runBlocking { store.update { it.withSetupHandled().copy(onboarded = true) } })
                ui.awaitPage("Home")
                home.preflightRestoration()
                home.openQa()
                ui.navigate("Home settings")
                ui.click("Change default home")
                ui.click("Choose Black&White as your launcher")
                home.cancelRequest()
                evidence.put("cancelRetainedOriginal", true)

                ui.navigate("Home settings")
                ui.click("Change default home")
                ui.click("Choose Black&White as your launcher")
                home.confirmRequest()
                evidence.put("grantedHome", home.resolvedHome()?.flattenToString())
                home.openQa()
                ui.navigate("Apps")
                ui.setText("Search apps or web", "__home_role_no_match__")
                assertFalse("Unmatched drawer searches stay quiet", ui.hasText("No apps match “__home_role_no_match__”."))
                assertTrue("Use Android's real Home action", ui.automation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME))
                ui.awaitPage("Home")
                ui.capture(scenario, "actual-default-home", before.appearance)
                ui.navigate("Apps")
                var fields = emptyList<AccessibilityNodeInfo>()
                ui.await("Apps must expose its current search field") {
                    fields = home.visibleNodes(context.packageName).filter { it.isEditable &&
                        it.actionList.any { action -> action.id == AccessibilityNodeInfo.ACTION_SET_TEXT } }
                    fields.size == 1
                }
                assertEquals("Apps must expose one unambiguous search field", 1, fields.size)
                assertEquals("Real Home must clear the app-list search", "", fields.single().text?.toString().orEmpty())
                evidence.put("realHomeReturnedToFavoritesAndClearedSearch", true)
                ui.navigate("Home settings")
                ui.click("Change default home")
                home.awaitRestorationChoice()
                evidence.put("appRecoveryOpenedOriginalHomeChoice", true)
            } catch (failure: Throwable) {
                originalFailure = failure
                evidence.put("failureType", failure.javaClass.name).put("failure", failure.message)
                try { home.addFailureDiagnostics(evidence) }
                catch (diagnosticFailure: Throwable) { failure.addSuppressed(diagnosticFailure) }
                throw failure
            } finally {
                try {
                    try {
                        home.restore()
                        evidence.put("restoredHome", home.resolvedHome()?.flattenToString())
                    } finally {
                        assertTrue("Restore QA settings", runBlocking { store.update { before } })
                        assertEquals(before, store.state.value)
                        evidence.put("qaSettingsRestored", true)
                        try { home.openQa() } finally { writeEvidence(evidence) }
                    }
                } catch (cleanupFailure: Throwable) {
                    val first = originalFailure
                    if (first != null) first.addSuppressed(cleanupFailure)
                    else { originalFailure = cleanupFailure; throw cleanupFailure }
                } finally {
                    try { ui.restoreScenarioForClose(scenario, scenarioIntent) }
                    catch (lifecycleFailure: Throwable) {
                        val first = originalFailure
                        if (first != null) first.addSuppressed(lifecycleFailure) else throw lifecycleFailure
                    }
                }
            }
        }
    }

    private fun writeEvidence(evidence: JSONObject) {
        val supplied = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        val directory = if (supplied != null) File(supplied, "home-role") else requireNotNull(context.getExternalFilesDir("home-role"))
        assertTrue(directory.isDirectory || directory.mkdirs())
        File(directory, "home-role.json").writeText(evidence.toString(2))
        instrumentation.sendStatus(0, Bundle().apply { putString("home_role_evidence", directory.absolutePath) })
    }
}
