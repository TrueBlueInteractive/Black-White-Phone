/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.platform

import android.media.AudioManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONException
import org.junit.Assert.*
import org.junit.Test

class VolumeSilenceControllerTest {
    @Test fun `reading is passive and on off restores every previous level and ringer mode`() = runBlocking {
        val backend = FakeBackend()
        val before = backend.current()
        val control = controller(backend)
        assertEquals(false, control.refresh().on)
        assertTrue(backend.writes.isEmpty())

        val enabled = control.setEnabled(true)
        assertTrue(enabled.applied)
        assertEquals(true, enabled.snapshot.on)
        assertTrue(enabled.snapshot.hasSavedVolumes)
        assertEquals(before, backend.saved)
        assertEquals("save", backend.writes.first())
        assertEquals(silencedStreams.toSet(), backend.changedStreams.toSet())

        val disabled = control.setEnabled(false)
        assertTrue(disabled.applied)
        assertEquals(false, disabled.snapshot.on)
        assertFalse(disabled.snapshot.hasSavedVolumes)
        assertEquals(before, backend.current())
    }

    @Test fun `repeated enable and a new controller retain the original persistent baseline`() = runBlocking {
        val backend = FakeBackend()
        val before = backend.current()
        assertTrue(controller(backend).setEnabled(true).applied)
        assertTrue(controller(backend).setEnabled(true).applied)
        backend.levels[AudioManager.STREAM_MUSIC] = 2
        assertTrue(controller(backend).setEnabled(true).applied)
        assertEquals(1, backend.writes.count { it == "save" })
        assertEquals(before, backend.saved)
        assertTrue(controller(backend).setEnabled(false).applied)
        assertEquals(before, backend.current())
    }

    @Test fun `missing policy fixed volume and failed persistence never partially mute`() = runBlocking {
        for (failure in listOf("access", "fixed", "save")) {
            val backend = FakeBackend().apply {
                access = failure != "access"
                fixed = failure == "fixed"
                failSave = failure == "save"
            }
            val before = backend.current()
            val result = controller(backend).setEnabled(true)
            assertFalse(failure, result.applied)
            assertNotNull(result.error)
            assertEquals(failure == "access", result.snapshot.needsAccess)
            assertEquals(before, backend.current())
            assertTrue(backend.changedStreams.isEmpty())
            assertNull(backend.saved)
        }
    }

    @Test fun `media and alarms mute and restore without policy access when ring and notifications stay zero`() = runBlocking {
        val backend = FakeBackend().apply {
            access = false
            mode = AudioManager.RINGER_MODE_VIBRATE
            levels[AudioManager.STREAM_RING] = 0
            levels[AudioManager.STREAM_NOTIFICATION] = 0
            levels[AudioManager.STREAM_SYSTEM] = 0
            levels[AudioManager.STREAM_MUSIC] = 3
            levels[AudioManager.STREAM_ALARM] = 10
        }
        val before = backend.current()
        val control = controller(backend)
        assertTrue(control.setEnabled(true).applied)
        assertEquals(listOf(AudioManager.STREAM_MUSIC, AudioManager.STREAM_ALARM), backend.changedStreams)
        assertTrue(control.setEnabled(false).applied)
        assertEquals(before, backend.current())
        assertNull(backend.saved)
    }

    @Test fun `Samsung alarm minimum allows lowering every slider and restoring the exact original levels`() = runBlocking {
        val backend = FakeBackend().apply {
            access = false
            mode = AudioManager.RINGER_MODE_VIBRATE
            levels.replaceAll { _, _ -> 0 }
            levels[AudioManager.STREAM_MUSIC] = 9
            levels[AudioManager.STREAM_ALARM] = 10
            minima[AudioManager.STREAM_ALARM] = 1
        }
        val before = backend.current()
        val control = controller(backend)
        assertEquals(false, control.refresh().on)

        val enabled = control.setEnabled(true)
        assertTrue(enabled.error, enabled.applied)
        assertEquals(true, enabled.snapshot.on)
        assertEquals(true, control.refresh().on)
        assertEquals(silencedStreams.associateWith { if (it == AudioManager.STREAM_ALARM) 1 else 0 }, backend.levels)
        assertEquals(listOf(AudioManager.STREAM_MUSIC, AudioManager.STREAM_ALARM), backend.changedStreams)
        assertEquals(before, backend.saved)

        assertTrue(control.setEnabled(false).applied)
        assertEquals(before, backend.current())
        assertNull(backend.saved)
    }

    @Test fun `lowering media never raises an externally muted alarm below its declared minimum`() = runBlocking {
        val backend = FakeBackend().apply {
            access = false
            mode = AudioManager.RINGER_MODE_VIBRATE
            levels.replaceAll { _, _ -> 0 }
            levels[AudioManager.STREAM_MUSIC] = 9
            minima[AudioManager.STREAM_ALARM] = 1
        }
        val before = backend.current()
        val control = controller(backend)

        val enabled = control.setEnabled(true)
        assertTrue(enabled.error, enabled.applied)
        assertEquals(true, enabled.snapshot.on)
        assertEquals(0, backend.levels.getValue(AudioManager.STREAM_ALARM))
        assertTrue(backend.levels.values.all { it == 0 })
        assertEquals(listOf(AudioManager.STREAM_MUSIC), backend.changedStreams)

        assertTrue(control.setEnabled(false).applied)
        assertEquals(before, backend.current())
        assertNull(backend.saved)
    }

    @Test fun `a rejected or clamped stream rolls back every partial change`() = runBlocking {
        for (clamped in listOf(false, true)) {
            val backend = FakeBackend().apply {
                failStream = AudioManager.STREAM_ALARM
                clamp = clamped
                if (clamped) minima[AudioManager.STREAM_ALARM] = 1
            }
            val before = backend.current()
            val result = controller(backend).setEnabled(true)
            assertFalse(result.applied)
            assertEquals(false, result.snapshot.on)
            assertNotNull(result.error)
            assertEquals(before, backend.current())
            assertNull(backend.saved)
        }
    }

    @Test fun `failed rollback keeps the original baseline for an explicit later restore`() = runBlocking {
        val backend = FakeBackend().apply {
            failStream = AudioManager.STREAM_ALARM
            refuseRestoration = true
        }
        val before = backend.current()
        val failed = controller(backend).setEnabled(true)
        assertFalse(failed.applied)
        assertTrue(failed.snapshot.hasSavedVolumes)
        assertEquals(before, backend.saved)
        assertNotEquals(before, backend.current())

        backend.failStream = null
        backend.refuseRestoration = false
        assertTrue(controller(backend).setEnabled(false).applied)
        assertEquals(before, backend.current())
        assertNull(backend.saved)
    }

    @Test fun `failed restore retains baseline and reports observed volume state without pretending success`() = runBlocking {
        val backend = FakeBackend()
        val before = backend.current()
        assertTrue(controller(backend).setEnabled(true).applied)
        backend.refuseRestoration = true
        val result = controller(backend).setEnabled(false)
        assertFalse(result.applied)
        assertEquals(true, result.snapshot.on)
        assertTrue(result.snapshot.hasSavedVolumes)
        assertEquals(before, backend.saved)
        backend.refuseRestoration = false
        assertTrue(controller(backend).setEnabled(false).applied)
    }

    @Test fun `manual changes update observed state without discarding or enforcing the saved baseline`() = runBlocking {
        val backend = FakeBackend()
        val before = backend.current()
        val control = controller(backend)
        assertTrue(control.setEnabled(true).applied)
        backend.levels[AudioManager.STREAM_MUSIC] = 3
        val writes = backend.writes.toList()
        val state = control.refresh()
        assertEquals(false, state.on)
        assertTrue(state.hasSavedVolumes)
        assertEquals(writes, backend.writes)
        assertTrue(control.setEnabled(false).applied)
        assertEquals(before, backend.current())
    }

    @Test fun `already silent external volumes do not acquire invented restore levels`() = runBlocking {
        val backend = FakeBackend().apply { levels.replaceAll { _, _ -> 0 } }
        val control = controller(backend)
        assertEquals(true, control.refresh().on)
        assertTrue(control.setEnabled(true).applied)
        assertFalse(control.setEnabled(false).applied)
        assertNull(backend.saved)
        assertTrue(backend.changedStreams.isEmpty())
    }

    @Test fun `unreadable audio stays unknown and malformed saved data is retained without writes`() = runBlocking {
        val unreadable = FakeBackend().apply { failRead = true }
        val state = controller(unreadable).refresh()
        assertNull(state.on)
        assertNotNull(state.error)

        val malformed = FakeBackend().apply { malformedSaved = true }
        val result = controller(malformed).setEnabled(false)
        assertFalse(result.applied)
        assertTrue(result.snapshot.hasSavedVolumes)
        assertNotNull(result.error)
        assertTrue(malformed.writes.isEmpty())
    }

    @Test fun `a changed output refuses restoration and repeated enable without overwriting another output`() = runBlocking {
        val backend = FakeBackend().apply { route = "headphones" }
        val before = backend.current()
        assertTrue(controller(backend).setEnabled(true).applied)
        backend.route = "speaker"
        val writes = backend.writes.toList()

        for (enabled in listOf(false, true)) {
            val result = controller(backend).setEnabled(enabled)
            assertFalse(result.applied)
            assertNotNull(result.error)
            assertTrue(result.snapshot.hasSavedVolumes)
            assertEquals(before, backend.saved)
            assertEquals(writes, backend.writes)
        }
        backend.route = "headphones"
        assertTrue(controller(backend).setEnabled(false).applied)
        assertEquals(before, backend.current())
    }

    @Test fun `an unverifiable output prevents changes but does not hide observed slider state`() = runBlocking {
        val backend = FakeBackend().apply { route = null }
        assertEquals(false, controller(backend).refresh().on)
        val result = controller(backend).setEnabled(true)
        assertFalse(result.applied)
        assertNotNull(result.error)
        assertNull(backend.saved)
        assertTrue(backend.writes.isEmpty())
    }

    @Test fun `an output change during muting stops writes and keeps baseline instead of rolling back into the new output`() = runBlocking {
        val backend = FakeBackend().apply { route = "headphones"; changeRouteAfterStream = AudioManager.STREAM_MUSIC }
        val before = backend.current()
        val result = controller(backend).setEnabled(true)
        assertFalse(result.applied)
        assertTrue(result.snapshot.hasSavedVolumes)
        assertEquals(before, backend.saved)
        assertEquals(listOf(AudioManager.STREAM_RING, AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_MUSIC), backend.changedStreams)
    }

    @Test fun `forgetting saved levels never changes audio and a failed clear preserves the baseline`() = runBlocking {
        val backend = FakeBackend()
        assertTrue(controller(backend).setEnabled(true).applied)
        val saved = backend.saved
        backend.route = "different-output"
        val before = backend.current()
        val audioWrites = backend.changedStreams.toList()
        backend.failClear = true
        val failed = controller(backend).forgetSavedVolumes()
        assertFalse(failed.applied)
        assertNotNull(failed.error)
        assertTrue(failed.snapshot.hasSavedVolumes)
        assertEquals(saved, backend.saved)
        assertEquals(before, backend.current())
        assertEquals(audioWrites, backend.changedStreams)

        backend.failClear = false
        val forgotten = controller(backend).forgetSavedVolumes()
        assertTrue(forgotten.applied)
        assertFalse(forgotten.snapshot.hasSavedVolumes)
        assertNull(backend.saved)
        assertEquals(before, backend.current())
        assertEquals(audioWrites, backend.changedStreams)
    }

    private fun controller(backend: FakeBackend) = VolumeSilenceController(backend, Dispatchers.Unconfined)

    private class FakeBackend : VolumeSilenceBackend {
        val levels = silencedStreams.associateWith { it + 2 }.toMutableMap()
        val minima = silencedStreams.associateWith { 0 }.toMutableMap()
        var mode = AudioManager.RINGER_MODE_NORMAL
        var access = true
        var fixed = false
        var failSave = false
        var failClear = false
        var failRead = false
        var malformedSaved = false
        var route: String? = "speaker"
        var changeRouteAfterStream: Int? = null
        var failStream: Int? = null
        var clamp = false
        var refuseRestoration = false
        var saved: SavedVolumes? = null
        val writes = mutableListOf<String>()
        val changedStreams = mutableListOf<Int>()

        fun current() = SavedVolumes(levels.toMap(), mode, route)
        override fun volume(stream: Int): Int {
            check(!failRead)
            return levels.getValue(stream)
        }
        override fun minimumVolume(stream: Int) = minima.getValue(stream)
        override fun ringerMode() = mode
        override fun isVolumeFixed() = fixed
        override fun hasPolicyAccess() = access
        override fun routes() = route
        override fun setVolume(stream: Int, level: Int) {
            check(saved != null) { "A baseline must persist before any audio mutation" }
            writes += "$stream=$level"
            changedStreams += stream
            if (refuseRestoration && level > 0) error("restore rejected")
            if (failStream == stream && level <= minimumVolume(stream)) {
                if (clamp) return
                throw SecurityException("change denied")
            }
            levels[stream] = level.coerceAtLeast(minimumVolume(stream))
            if (stream == AudioManager.STREAM_RING) mode = if (level == 0) AudioManager.RINGER_MODE_VIBRATE else AudioManager.RINGER_MODE_NORMAL
            if (stream == changeRouteAfterStream) route = "speaker"
        }
        override fun setRingerMode(mode: Int) { this.mode = mode; writes += "ringer=$mode" }
        override fun hasSavedVolumes() = saved != null || malformedSaved
        override fun savedVolumes(): SavedVolumes? {
            if (malformedSaved) throw JSONException("malformed")
            return saved
        }
        override fun saveVolumes(volumes: SavedVolumes): Boolean {
            writes += "save"
            if (failSave) return false
            saved = volumes
            return true
        }
        override fun clearSavedVolumes(): Boolean { writes += "clear"; if (failClear) return false; saved = null; return true }
    }
}
