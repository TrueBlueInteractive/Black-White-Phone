/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.blackwhite.phone.platform.VolumeSilenceController
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VolumeSilenceNativeTest {
    @Test fun switchLowersAndRestoresActualAudioSliders() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val audio = context.getSystemService(AudioManager::class.java)
        val notifications = context.getSystemService(NotificationManager::class.java)
        val preferences = context.getSharedPreferences("volume_silence", Context.MODE_PRIVATE)
        val streams = listOf(AudioManager.STREAM_RING, AudioManager.STREAM_NOTIFICATION,
            AudioManager.STREAM_MUSIC, AudioManager.STREAM_SYSTEM, AudioManager.STREAM_ALARM)
        fun levels() = streams.associateWith(audio::getStreamVolume)
        assertTrue("Audio mutation test only runs in the debug app", context.packageName.endsWith(".debug"))
        assertFalse("Do not overwrite an existing volume recovery snapshot", preferences.contains("baseline"))
        val before = levels()
        val minimum = streams.associateWith(audio::getStreamMinVolume)
        val target = before.mapValues { (stream, level) -> minOf(level, minimum.getValue(stream)) }
        val ringer = audio.ringerMode
        val filter = notifications.currentInterruptionFilter
        val access = notifications.isNotificationPolicyAccessGranted
        assertTrue("At least one slider must be above its minimum to exercise lowering", before != target)
        val controller = VolumeSilenceController.get(context)
        var failure: Throwable? = null
        try {
            val enabled = runBlocking { controller.setEnabled(true) }
            assertTrue("Lowering failed: $enabled; before=$before; minimum=$minimum; after=${levels()}; ringer=${audio.ringerMode}; policyAccess=$access",
                enabled.applied)
            assertEquals("Every actual audio slider reaches its minimum without raising muted streams", target, levels())
            assertEquals(true, enabled.snapshot.on)
            assertEquals("Lowering sliders does not change Do not disturb", filter, notifications.currentInterruptionFilter)
            val disabled = runBlocking { controller.setEnabled(false) }
            assertTrue("Restore failed: $disabled", disabled.applied)
            assertEquals("Restore the original slider levels", before, levels())
            assertEquals("Restore the original ringer mode", ringer, audio.ringerMode)
            assertFalse("Successful restoration clears the recovery snapshot", preferences.contains("baseline"))
        } catch (error: Throwable) {
            failure = error
        } finally {
            try {
                if (preferences.contains("baseline")) runBlocking { controller.setEnabled(false) }
                val deadline = SystemClock.elapsedRealtime() + 3_000L
                while (levels() != before && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(50)
                assertEquals("Cleanup restores original audio sliders", before, levels())
                assertEquals("Cleanup restores original ringer mode", ringer, audio.ringerMode)
                assertEquals("Policy access stays unchanged", access, notifications.isNotificationPolicyAccessGranted)
                assertEquals("Do not disturb stays unchanged", filter, notifications.currentInterruptionFilter)
            } catch (cleanupError: Throwable) {
                failure?.addSuppressed(cleanupError) ?: run { failure = cleanupError }
            }
        }
        failure?.let { throw it }
    }
}
