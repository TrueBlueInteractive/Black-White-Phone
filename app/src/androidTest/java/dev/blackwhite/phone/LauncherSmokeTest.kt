/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.content.pm.ActivityInfo
import androidx.lifecycle.Lifecycle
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
class LauncherSmokeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val store get() = SettingsStore.get(instrumentation.targetContext)
    private val ui = LauncherTestUi()

    @Test fun startupAndActivityRecreationRenderRealContent() = withSetup {
        val before = store.state.value
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            ui.await("Startup is complete") { store.state.value.onboarded }
            ui.capture(scenario, "startup", before.appearance)
            scenario.recreate()
            ui.capture(scenario, "recreated", before.appearance)
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
            assertEquals("Recreation must retain existing settings", before.copy(onboarded = true), store.state.value)
        }
    }

    @Test fun bothAppearancesRenderDuringAppOrientationRequests() = withSetup {
        val before = store.state.value
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            ui.await("Startup is complete") { store.state.value.onboarded }
            var originalOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            scenario.onActivity { originalOrientation = it.requestedOrientation }
            try {
                assertTrue(runBlocking { store.update { it.copy(appearance = Appearance.DARK) } })
                scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
                ui.capture(scenario, "dark-requested-portrait", Appearance.DARK)
                assertTrue(runBlocking { store.update { it.copy(appearance = Appearance.LIGHT) } })
                scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
                ui.capture(scenario, "light-requested-landscape", Appearance.LIGHT)
            } finally {
                try {
                    assertTrue("Original appearance must be restored", runBlocking { store.update { it.copy(appearance = before.appearance) } })
                } finally {
                    scenario.onActivity { it.requestedOrientation = originalOrientation }
                }
            }
            assertEquals("Only appearance may be changed, then restored", before.copy(onboarded = true), store.state.value)
        }
    }

    private fun withSetup(test: () -> Unit) {
        val original = store.state.value
        try {
            assertTrue(runBlocking { store.update { it.withSetupHandled().copy(onboarded = true) } })
            test()
        } finally {
            assertTrue(runBlocking { store.update { original } })
        }
    }
}
