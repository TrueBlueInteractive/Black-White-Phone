/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.app.NotificationManager
import android.content.Intent
import android.media.AudioManager
import android.view.WindowManager
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.blackwhite.phone.data.SettingsStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ModeNavigationTest {
    @Test fun recreationPreservesNavigationAfterModeEntryAndNewRequestsStillOpenFocus() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = SettingsStore.get(context)
        val before = store.state.value
        val notifications = context.getSystemService(NotificationManager::class.java)
        val audio = context.getSystemService(AudioManager::class.java)
        val originalFilter = notifications.currentInterruptionFilter
        val originalAccess = notifications.isNotificationPolicyAccessGranted
        val originalRinger = audio.ringerMode
        val streams = listOf(AudioManager.STREAM_RING, AudioManager.STREAM_NOTIFICATION,
            AudioManager.STREAM_MUSIC, AudioManager.STREAM_SYSTEM, AudioManager.STREAM_ALARM)
        fun volumes() = streams.associateWith(audio::getStreamVolume)
        val originalVolumes = volumes()
        val ui = LauncherTestUi()
        val modeIntent = Intent(context, MainActivity::class.java).setAction(NotificationManager.ACTION_AUTOMATIC_ZEN_RULE)
        try {
            assertTrue(runBlocking { store.update { it.withSetupHandled() } })
            ActivityScenario.launch<MainActivity>(modeIntent).use { scenario ->
                scenario.onActivity { it.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
                try {
                    ui.control("Switch position")
                    ui.click("Back")
                    ui.navigate("Home settings")
                    ui.click("Favorites")
                    ui.setText("Search apps", "draft query")
                    scenario.recreate()
                    ui.text("Favorites")
                    assertTrue("Recreation retains the current editor's draft", generateSequence(ui.text("Search apps")) { it.parent }
                        .take(6).any { it.isEditable && it.text?.toString() == "draft query" })
                    scenario.onActivity {
                        assertEquals("An already handled mode request is not replayed", 0, it.quietRequests.value)
                        it.startActivity(Intent(it, MainActivity::class.java).setAction(NotificationManager.ACTION_AUTOMATIC_ZEN_RULE))
                    }
                    ui.control("Switch position")
                    scenario.onActivity { assertEquals("A new mode request is still handled", 1, it.quietRequests.value) }
                } finally { ui.restoreScenarioForClose(scenario, modeIntent) }
            }
        } finally {
            assertTrue("Restore the complete original QA settings", runBlocking { store.update { before } })
            assertEquals(before, store.state.value)
            assertEquals("Navigation leaves native DND unchanged", originalFilter, notifications.currentInterruptionFilter)
            assertEquals("Navigation leaves native access unchanged", originalAccess, notifications.isNotificationPolicyAccessGranted)
            assertEquals("Navigation leaves ringer mode unchanged", originalRinger, audio.ringerMode)
            assertEquals("Navigation leaves volumes unchanged", originalVolumes, volumes())
        }
    }
}
