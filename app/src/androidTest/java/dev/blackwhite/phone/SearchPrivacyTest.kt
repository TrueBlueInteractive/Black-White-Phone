/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.blackwhite.phone.data.SettingsStore
import dev.blackwhite.phone.domain.Appearance
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SearchPrivacyTest {
    @Test fun automaticVoiceWebSearchRequiresConsentAndCanBeDisabled() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = SettingsStore.get(context)
        val before = store.state.value
        val ui = LauncherTestUi()
        try {
            for (appearance in Appearance.entries) {
                assertTrue(runBlocking { store.update { it.withSetupHandled().copy(appearance = appearance,
                    voiceWebSearchEnabled = false, voiceSearchOnSwipeUp = false) } })
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    lateinit var original: Intent
                    scenario.onActivity {
                        original = Intent(it.intent)
                        it.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                    try {
                        ui.navigate("Home settings")
                        ui.click("Automatic voice web search")
                        ui.text("After speech recognition finishes", contains = true)
                        ui.text("This is optional and off by default.", contains = true)
                        assertFalse(store.state.value.voiceWebSearchEnabled)
                        ui.click("Not now")
                        assertFalse(store.state.value.voiceWebSearchEnabled)
                        ui.click("Automatic voice web search")
                        ui.click("Close")
                        assertFalse(store.state.value.voiceWebSearchEnabled)
                        ui.click("Automatic voice web search")
                        ui.click("Enable")
                        ui.await("Consent enables only automatic web search") { store.state.value.voiceWebSearchEnabled }
                        assertFalse(store.state.value.voiceSearchOnSwipeUp)
                        scenario.recreate()
                        ui.navigate("Home settings")
                        assertTrue(store.state.value.voiceWebSearchEnabled)
                        ui.click("Automatic voice web search")
                        ui.await("The setting can be disabled without a prompt") { !store.state.value.voiceWebSearchEnabled }
                        assertFalse(ui.hasText("Enable"))
                    } finally { ui.restoreScenarioForClose(scenario, original) }
                }
            }
        } finally { assertTrue(runBlocking { store.update { before } }) }
    }
}
