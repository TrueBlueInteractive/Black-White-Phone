/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.platform

import android.app.NotificationManager
import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class VolumeSilenceSnapshot(
    val on: Boolean? = null,
    val error: String? = null,
    val needsAccess: Boolean = false,
    val hasSavedVolumes: Boolean = false,
)

data class VolumeSilenceResult(val snapshot: VolumeSilenceSnapshot, val applied: Boolean, val error: String? = snapshot.error)

internal val silencedStreams = listOf(AudioManager.STREAM_RING, AudioManager.STREAM_NOTIFICATION,
    AudioManager.STREAM_MUSIC, AudioManager.STREAM_SYSTEM, AudioManager.STREAM_ALARM)

internal data class SavedVolumes(val levels: Map<Int, Int>, val ringerMode: Int, val routes: String? = null) {
    init {
        require(levels.keys == silencedStreams.toSet() && levels.values.all { it >= 0 })
        require(ringerMode in setOf(AudioManager.RINGER_MODE_SILENT, AudioManager.RINGER_MODE_VIBRATE, AudioManager.RINGER_MODE_NORMAL))
        require(routes == null || routes.isNotBlank())
    }
}

/** Changes the five ordinary volume sliders; never creates a DND rule or changes a DND policy. */
class VolumeSilenceController internal constructor(
    private val backend: VolumeSilenceBackend,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val mutex = Mutex()

    /** On means every observed slider is at its minimum; external changes are never overwritten here. */
    suspend fun refresh(): VolumeSilenceSnapshot = mutex.withLock { withContext(dispatcher) { snapshot() } }

    /** Discards recovery data only; never changes a volume or the ringer mode. */
    suspend fun forgetSavedVolumes(): VolumeSilenceResult = mutex.withLock { withContext(dispatcher) {
        try {
            if (!backend.clearSavedVolumes()) failed("Saved volume levels could not be forgotten. Try again.")
            else VolumeSilenceResult(snapshot(), true)
        } catch (_: RuntimeException) {
            failed("Saved volume levels could not be forgotten. They have been kept; try again.")
        }
    } }

    suspend fun setEnabled(enabled: Boolean): VolumeSilenceResult = mutex.withLock { withContext(dispatcher) {
        val saved = try { backend.savedVolumes() } catch (_: Exception) {
            return@withContext failed("Saved volume levels cannot be read. They have been kept; check Android sound settings.")
        }
        try {
            val before = readVolumes()
            val minimums = readMinimums()
            if (saved != null && saved.routes != before.routes) return@withContext failed(routeChangedMessage)
            if (!enabled && saved == null) {
                return@withContext if (atMinimum(before.levels, minimums)) {
                    failed("No previous volume levels are saved. Adjust Android's volume sliders.")
                } else VolumeSilenceResult(snapshot(), true)
            }
            if (enabled && atMinimum(before.levels, minimums)) return@withContext VolumeSilenceResult(snapshot(), true)
            if (backend.isVolumeFixed()) return@withContext failed("This device does not allow its volume levels to be changed.")
            val target = if (enabled) before.copy(levels = before.levels.mapValues { (stream, level) ->
                minOf(level, minimums.getValue(stream))
            }) else saved!!
            if (requiresPolicyAccess(before, target) && !backend.hasPolicyAccess()) {
                return@withContext failed("Allow Do Not Disturb access in Android before changing these volume levels.", true)
            }
            if (!enabled) {
                if (!restore(saved!!)) return@withContext failed("Some volume levels could not be restored. Your saved levels are kept; try again.")
                if (!backend.clearSavedVolumes()) return@withContext failed("Volumes were restored, but the saved levels could not be cleared. Try again.")
                return@withContext VolumeSilenceResult(snapshot(), true)
            }
            if (saved == null && !backend.saveVolumes(before)) return@withContext failed("Previous volume levels could not be saved. No volumes were changed.")
            try {
                silencedStreams.forEach { stream ->
                    // Already-muted streams can hide an audible level that public APIs cannot read.
                    requireRoute(before.routes)
                    val level = target.levels.getValue(stream)
                    if (backend.volume(stream) != level) backend.setVolume(stream, level)
                }
                val after = readVolumes()
                if (after.routes != before.routes) throw VolumeRouteChanged()
                check(after.levels == target.levels)
                VolumeSilenceResult(snapshot(), true)
            } catch (failure: RuntimeException) {
                val restored = restore(before)
                val cleared = saved != null || (restored && backend.clearSavedVolumes())
                val reason = when (failure) {
                    is VolumeRouteChanged -> routeChangedMessage
                    is SecurityException -> "Android denied a volume change. Check Do Not Disturb access."
                    else -> "Android did not lower every volume slider."
                }
                failed(reason + if (!restored) " Some previous levels could not be restored; their saved copy is kept."
                    else if (!cleared) " Previous levels were restored; their saved copy could not be cleared."
                    else " Previous levels were restored.", failure is SecurityException)
            }
        } catch (failure: RuntimeException) {
            failed(when (failure) {
                is VolumeRouteChanged -> routeChangedMessage
                is SecurityException -> "Android denied access to audio settings. Check Do Not Disturb access."
                else -> "Audio settings could not be read or changed. Saved volume levels have been kept."
            }, failure is SecurityException)
        }
    } }

    private fun readLevels() = silencedStreams.associateWith { backend.volume(it) }.also { levels -> require(levels.values.all { it >= 0 }) }

    private fun readMinimums() = silencedStreams.associateWith { backend.minimumVolume(it) }
        .also { minimums -> require(minimums.values.all { it >= 0 }) }

    private fun atMinimum(levels: Map<Int, Int>, minimums: Map<Int, Int>) =
        silencedStreams.all { levels.getValue(it) <= minimums.getValue(it) }

    private fun readVolumes(): SavedVolumes {
        val routes = backend.routes() ?: throw VolumeRouteChanged()
        val volumes = SavedVolumes(readLevels(), backend.ringerMode(), routes)
        requireRoute(routes)
        return volumes
    }

    private fun requireRoute(routes: String?) {
        if (routes == null || backend.routes() != routes) throw VolumeRouteChanged()
    }

    private fun requiresPolicyAccess(before: SavedVolumes, target: SavedVolumes) =
        before.ringerMode != target.ringerMode || listOf(AudioManager.STREAM_RING, AudioManager.STREAM_NOTIFICATION).any { stream ->
            (before.levels.getValue(stream) == 0) != (target.levels.getValue(stream) == 0)
        }

    private fun restore(saved: SavedVolumes): Boolean {
        silencedStreams.forEach { stream ->
            try {
                requireRoute(saved.routes)
                if (backend.volume(stream) != saved.levels.getValue(stream)) backend.setVolume(stream, saved.levels.getValue(stream))
            } catch (_: VolumeRouteChanged) { return false
            } catch (_: RuntimeException) { }
        }
        try {
            requireRoute(saved.routes)
            if (backend.ringerMode() != saved.ringerMode) backend.setRingerMode(saved.ringerMode)
        } catch (_: RuntimeException) { }
        return try { readVolumes() == saved } catch (_: RuntimeException) { false }
    }

    private fun failed(message: String, needsAccess: Boolean = false) = VolumeSilenceResult(snapshot(message, needsAccess), false)

    private fun snapshot(message: String? = null, needsAccess: Boolean = false): VolumeSilenceSnapshot {
        var error = message
        val saved = try { backend.hasSavedVolumes() } catch (_: RuntimeException) {
            error = error ?: "Saved volume levels could not be checked."
            true
        }
        val on = try { atMinimum(readLevels(), readMinimums()) } catch (_: RuntimeException) {
            error = error ?: "Current volume levels are unavailable."
            null
        }
        val access = try { backend.hasPolicyAccess() } catch (_: RuntimeException) {
            error = error ?: "Android audio access could not be checked."
            false
        }
        return VolumeSilenceSnapshot(on, error, needsAccess || !access, saved)
    }

    companion object {
        private const val routeChangedMessage = "Audio output changed or cannot be verified. Reconnect the previous output and retry, or use Android sound settings. Saved levels are kept."
        @Volatile private var instance: VolumeSilenceController? = null
        fun get(context: Context): VolumeSilenceController = instance ?: synchronized(this) {
            instance ?: VolumeSilenceController(AndroidVolumeSilenceBackend(context.applicationContext)).also { instance = it }
        }
    }
}

private class VolumeRouteChanged : IllegalStateException()

internal interface VolumeSilenceBackend {
    fun volume(stream: Int): Int
    fun minimumVolume(stream: Int): Int
    fun ringerMode(): Int
    fun isVolumeFixed(): Boolean
    fun hasPolicyAccess(): Boolean
    fun routes(): String?
    fun setVolume(stream: Int, level: Int)
    fun setRingerMode(mode: Int)
    fun hasSavedVolumes(): Boolean
    fun savedVolumes(): SavedVolumes?
    fun saveVolumes(volumes: SavedVolumes): Boolean
    fun clearSavedVolumes(): Boolean
}

// Audio changes require the synchronous commit result; KTX/apply cannot provide it.
@SuppressLint("UseKtx", "ApplySharedPref")
private class AndroidVolumeSilenceBackend(context: Context) : VolumeSilenceBackend {
    private val audio = checkNotNull(context.getSystemService(AudioManager::class.java))
    private val notifications = checkNotNull(context.getSystemService(NotificationManager::class.java))
    private val preferences = context.getSharedPreferences("volume_silence", Context.MODE_PRIVATE)

    override fun volume(stream: Int) = audio.getStreamVolume(stream)
    override fun minimumVolume(stream: Int) = audio.getStreamMinVolume(stream)
    override fun ringerMode() = audio.ringerMode
    override fun isVolumeFixed() = audio.isVolumeFixed
    override fun hasPolicyAccess() = notifications.isNotificationPolicyAccessGranted
    @SuppressLint("InlinedApi") // Device-type constants are only compared as integers on older Android.
    override fun routes(): String? {
        val outputs = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        if (Build.VERSION.SDK_INT < 33) {
            val external = setOf(AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_LINE_DIGITAL,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_HDMI,
                AudioDeviceInfo.TYPE_HDMI_ARC, AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_ACCESSORY,
                AudioDeviceInfo.TYPE_DOCK, AudioDeviceInfo.TYPE_FM, AudioDeviceInfo.TYPE_AUX_LINE, AudioDeviceInfo.TYPE_IP,
                AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_HEARING_AID, AudioDeviceInfo.TYPE_REMOTE_SUBMIX,
                AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_HDMI_EARC,
                AudioDeviceInfo.TYPE_BLE_BROADCAST)
            if (audio.mode != AudioManager.MODE_NORMAL || outputs.isEmpty() || outputs.any { it.type in external }) return null
            return "built-in:" + outputs.map { "${it.type}:${it.id}" }.sorted().joinToString("|")
        }
        // shortcut: route checks and volume writes are not atomic; use per-device APIs if privileged routing becomes available.
        val routes = silencedStreams.map { stream ->
            val devices = audio.getAudioDevicesForAttributes(AudioAttributes.Builder().setLegacyStreamType(stream).build())
            // Loopback playback can differ from the device Android selects for volume control.
            if (devices.isEmpty() || devices.any { it.type == AudioDeviceInfo.TYPE_REMOTE_SUBMIX }) return null
            "$stream=" + devices.map { "${it.type}:${it.id}" }.sorted().joinToString(",")
        }
        return "${audio.mode}:" + routes.joinToString("|")
    }
    override fun setVolume(stream: Int, level: Int) = audio.setStreamVolume(stream, level, 0)
    override fun setRingerMode(mode: Int) { audio.ringerMode = mode }
    override fun hasSavedVolumes() = preferences.contains("baseline")
    override fun savedVolumes(): SavedVolumes? {
        val raw = preferences.all["baseline"] ?: return null
        require(raw is String)
        val json = JSONObject(raw)
        val levels = json.getJSONObject("levels")
        require(levels.keys().asSequence().toSet() == silencedStreams.map(Int::toString).toSet())
        val ringer = json.get("ringerMode")
        require(ringer is Int)
        val routes = json.opt("routes")
        require(!json.has("routes") || routes is String)
        return SavedVolumes(silencedStreams.associateWith { stream ->
            val level = levels.get(stream.toString())
            require(level is Int)
            level
        }, ringer, routes as? String)
    }
    override fun saveVolumes(volumes: SavedVolumes) = writeBaseline(JSONObject().apply {
        put("levels", JSONObject(volumes.levels.mapKeys { it.key.toString() }))
        put("ringerMode", volumes.ringerMode)
        volumes.routes?.let { put("routes", it) }
    }.toString())
    override fun clearSavedVolumes() = writeBaseline(null)

    private fun writeBaseline(value: String?): Boolean {
        val previous = preferences.getString("baseline", null)
        val edit = preferences.edit()
        if (value == null) edit.remove("baseline") else edit.putString("baseline", value)
        if (edit.commit()) return true
        // A failed commit still changes memory; neither invent nor discard a durable recovery copy.
        val rollback = preferences.edit()
        if (previous == null) rollback.remove("baseline") else rollback.putString("baseline", previous)
        rollback.commit()
        return false
    }
}
