/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.content.Intent
import android.view.WindowManager
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.blackwhite.phone.data.SettingsStore
import dev.blackwhite.phone.platform.AppCatalog
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HiddenAppsTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val ui = LauncherTestUi()

    @Test fun hiddenAppsCanBeFoundAndUnhiddenFromTheAppsList() {
        val store = SettingsStore.get(context)
        val original = store.state.value
        val catalog = AppCatalog(context)
        val target = requireNotNull(runBlocking { catalog.load() }.firstOrNull { !catalog.isEssential(it.packageName) }) {
            "An installed nonessential app is needed to hide"
        }
        val row = "${target.label}: ${target.componentString}"
        try {
            assertTrue(runBlocking { store.update {
                it.withSetupHandled().copy(onboarded = true, hiddenApps = setOf(target.componentString))
            } })
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var originalIntent: Intent
                scenario.onActivity {
                    originalIntent = Intent(it.intent)
                    it.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                try {
                    ui.navigate("Apps")
                    ui.click("Hidden apps")
                    ui.text("Tap to unhide")
                    ui.click(row)
                    ui.await("Tapping a hidden app unhides it") { target.componentString !in store.state.value.hiddenApps }
                    ui.text("No hidden apps", contains = true)
                    ui.click("Back")
                    ui.awaitPage("Apps")
                    ui.control(row)
                } finally { ui.restoreScenarioForClose(scenario, originalIntent) }
            }
        } finally {
            assertTrue(runBlocking { store.update { original } })
        }
    }
}
