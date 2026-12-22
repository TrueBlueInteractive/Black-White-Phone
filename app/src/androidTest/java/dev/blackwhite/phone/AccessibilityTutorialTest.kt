/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.blackwhite.phone.data.SettingsStore
import dev.blackwhite.phone.domain.LauncherSettings
import dev.blackwhite.phone.domain.SetupPermission
import dev.blackwhite.phone.platform.FocusPermissions
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeFalse
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AccessibilityTutorialTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val store = SettingsStore.get(context)
    private val ui = LauncherTestUi()

    @Test fun appLimitsVideoPausesFinishesAndReplaysWithoutAcceptingSetup() = withSetup(firstRun = true) {
        ui.text("Time for other things")
        val before = store.state.value
        startTutorial()
        ui.click("Pause")
        ui.click("Play")
        ui.click("Replay")
        ui.text("Pause")
        ui.click("Back")
        ui.text("Time for other things")
        assertTrue(ui.control("I agree · Open system settings").isEnabled)
        assertEquals("The tutorial leaves setup untouched", before, store.state.value)
        ui.click("Not now")
        ui.awaitPage("Home")
        assertEquals(before.copy(onboarded = true, setupSeen = before.setupSeen + SetupPermission.APP_LIMITS),
            store.state.value)
    }

    @Test fun feedAndPermissionsVideosReturnToThePageThatOpenedThem() = withSetup(firstRun = false) {
        ui.navigate("Settings")
        val before = store.state.value
        ui.click("Block infinite feeds")
        startTutorial()
        ui.text("Replay")
        ui.click("Back")
        ui.text("We need Android Accessibility permission", contains = true)
        assertTrue(ui.control("I agree · Open system settings").isEnabled)
        assertEquals(before, store.state.value)
        ui.click("Not now")
        ui.awaitPage("Settings")
        ui.click("Permissions")
        ui.awaitPage("Permissions")
        startTutorial()
        ui.click("Back")
        ui.awaitPage("Permissions")
        assertTrue(ui.control("Accessibility").isEnabled)
        assertEquals("Watching either video leaves choices and consent untouched", before, store.state.value)
    }

    private fun startTutorial() {
        // Check the player as soon as it starts, without waiting for the entire clip to go idle.
        assertTrue(ui.control("Watch setup tutorial").performAction(AccessibilityNodeInfo.ACTION_CLICK))
        ui.text("Samsung example")
        ui.text("Pause")
    }

    private fun withSetup(firstRun: Boolean, test: () -> Unit) {
        val access = FocusPermissions(context)
        val grants = access.snapshot()
        assumeFalse("The tutorial is for disconnected services", grants.serviceConnected)
        val original = store.state.value
        val ready = LauncherSettings(onboarded = true).withSetupHandled()
        val initial = if (firstRun) ready.copy(onboarded = false, setupSeen = ready.setupSeen - SetupPermission.APP_LIMITS) else ready
        val monitor = instrumentation.addMonitor(IntentFilter(Settings.ACTION_ACCESSIBILITY_SETTINGS),
            Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null), true)
        try {
            assertTrue(runBlocking { store.update { initial } })
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var intent: Intent
                scenario.onActivity {
                    intent = Intent(it.intent)
                    it.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                try { test() } finally { ui.restoreScenarioForClose(scenario, intent) }
            }
            assertEquals("Watching the tutorial never opens Android settings", 0, monitor.hits)
            assertEquals(grants, access.snapshot())
        } finally {
            instrumentation.removeMonitor(monitor)
            assertTrue(runBlocking { store.update { original } })
        }
    }
}
