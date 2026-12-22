/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.domain

import dev.blackwhite.phone.data.SettingsStore
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SettingsStoreTest {
    @Test fun `old consent keeps blocking without permitting a Support redirect`() = runBlocking {
        val memory = MemoryPreferences()
        val current = configuredSettings().copy(blockInfiniteFeeds = true, feedBlockingConsentVersion = 2,
            feedSupportAllowed = true)
        assertTrue(SettingsStore(memory.preferences).update { current })
        assertTrue(SettingsStore(memory.preferences).state.value.feedSupportAllowed)
        val json = JSONObject(memory.values.getValue("settings") as String)
        json.remove("feedSupportAllowed")
        memory.values["settings"] = json.toString()
        val older = SettingsStore(memory.preferences).state.value
        assertFalse(older.feedSupportAllowed)
        assertTrue(older.blockInfiniteFeeds)
        assertEquals(2, older.feedBlockingConsentVersion)
    }

    @Test fun `support invitation is remembered across restarts and absent in legacy settings`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        assertFalse(store.state.value.supportInvitationSeen)
        assertTrue(store.update { configuredSettings().copy(supportInvitationSeen = true) })
        val saved = store.state.value
        assertEquals(saved, SettingsStore(memory.preferences).state.value)
        val legacy = JSONObject(memory.values.getValue("settings") as String).apply { remove("supportInvitationSeen") }
        memory.values["settings"] = legacy.toString()
        assertEquals(saved.copy(supportInvitationSeen = false), SettingsStore(memory.preferences).state.value)
    }

    @Test fun `search app survives restart and legacy settings use automatic without losing other preferences`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        assertTrue(store.update { configuredSettings().copy(searchAppPackage = "org.mozilla.firefox") })
        val expected = store.state.value
        assertEquals(expected, SettingsStore(memory.preferences).state.value)
        memory.failNextCommit = true
        assertFalse(store.update { it.copy(searchAppPackage = "com.android.chrome") })
        assertEquals(expected, store.state.value)
        assertFalse(store.update { it.copy(searchAppPackage = "https://example.com") })
        assertEquals(expected, store.state.value)
        val legacy = JSONObject(memory.values.getValue("settings") as String).apply { remove("searchAppPackage") }
        memory.values["settings"] = legacy.toString()
        assertEquals(expected.copy(searchAppPackage = null), SettingsStore(memory.preferences).state.value)
        assertTrue(store.update { it.copy(searchAppPackage = null) })
        assertNull(SettingsStore(memory.preferences).state.value.searchAppPackage)
        assertTrue(store.update { it })
        memory.values["settings"] = JSONObject(memory.values.getValue("settings") as String).put("searchAppPackage", 123).toString()
        val recovered = SettingsStore(memory.preferences)
        assertNotNull(recovered.errors.value)
        assertNull(recovered.state.value.searchAppPackage)
        assertEquals(expected.favorites, recovered.state.value.favorites)
    }

    @Test fun `voice input consent requires a saved choice and survives restart without enabling other voice options`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        assertFalse(store.state.value.voiceInputConsent)
        assertTrue(store.update { configuredSettings() })
        val before = store.state.value
        memory.failNextCommit = true
        assertFalse(store.update { it.copy(voiceInputConsent = true) })
        assertEquals(before, SettingsStore(memory.preferences).state.value)
        assertTrue(store.update { it.copy(voiceInputConsent = true) })
        val expected = before.copy(voiceInputConsent = true)
        assertEquals(expected, SettingsStore(memory.preferences).state.value)
        val raw = JSONObject(memory.values.getValue("settings") as String)
        raw.remove("voiceInputConsent")
        memory.values["settings"] = raw.toString()
        assertEquals(before, SettingsStore(memory.preferences).state.value)
        assertTrue(store.update { it })
        for (invalid in listOf("true", 1, JSONObject.NULL)) {
            memory.values["settings"] = JSONObject(raw.toString()).put("voiceInputConsent", invalid).toString()
            val recovered = SettingsStore(memory.preferences)
            assertNotNull(recovered.errors.value)
            assertFalse(recovered.state.value.voiceInputConsent)
            assertEquals(expected.favorites, recovered.state.value.favorites)
        }
    }

    @Test fun `voice web consent defaults off and survives restart independently of microphone gestures`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        assertFalse(store.state.value.voiceWebSearchEnabled)
        assertTrue(store.update { configuredSettings().copy(voiceSearchOnSwipeUp = true, voiceWebSearchEnabled = true) })
        val expected = store.state.value
        assertEquals(expected, SettingsStore(memory.preferences).state.value)
        val raw = JSONObject(memory.values.getValue("settings") as String)
        raw.remove("voiceWebSearchEnabled")
        memory.values["settings"] = raw.toString()
        assertEquals(expected.copy(voiceWebSearchEnabled = false), SettingsStore(memory.preferences).state.value)
        memory.failNextCommit = true
        assertFalse(store.update { it.copy(voiceWebSearchEnabled = false) })
        assertTrue(store.state.value.voiceWebSearchEnabled)
        raw.put("voiceWebSearchEnabled", "true")
        memory.values["settings"] = raw.toString()
        val recovered = SettingsStore(memory.preferences)
        assertNotNull(recovered.errors.value)
        assertFalse(recovered.state.value.voiceWebSearchEnabled)
    }

    @Test fun `Home gesture acknowledgement survives restart without changing setup or app controls`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        assertFalse(store.state.value.homeGesturesExplained)
        assertTrue(store.update { configuredSettings().copy(setupSeen = SetupPermission.entries.toSet(),
            setupGranted = setOf(SetupPermission.HOME, SetupPermission.USAGE)) })
        val before = store.state.value
        assertTrue(store.update { it.copy(homeGesturesExplained = true) })
        val expected = before.copy(homeGesturesExplained = true)
        assertEquals(expected, SettingsStore(memory.preferences).state.value)
        val legacy = JSONObject(memory.values.getValue("settings") as String)
        legacy.remove("homeGesturesExplained")
        memory.values["settings"] = legacy.toString()
        val restored = SettingsStore(memory.preferences)
        assertNull(restored.errors.value)
        assertEquals(before, restored.state.value)
    }

    @Test fun `invalid Home gesture acknowledgement restores the previous setup with blocking paused`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        assertTrue(store.update { configuredSettings().copy(homeGesturesExplained = true) })
        assertTrue(store.update { it })
        val before = store.state.value
        val valid = memory.values.getValue("settings") as String
        for (invalid in listOf("true", 1, JSONObject.NULL)) {
            memory.values["settings"] = JSONObject(valid).put("homeGesturesExplained", invalid).toString()
            val restored = SettingsStore(memory.preferences)
            assertNotNull(restored.errors.value)
            assertEquals(before.copy(focusConsent = false, blockInfiniteFeeds = false, focusSwitchEnabled = false), restored.state.value)
        }
    }

    @Test fun `failed Home gesture acknowledgement keeps it unseen without changing saved settings`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        assertTrue(store.update { configuredSettings() })
        val before = store.state.value
        val saved = memory.values.getValue("settings")
        memory.failNextCommit = true
        assertFalse(store.update { it.copy(homeGesturesExplained = true) })
        assertEquals(before, store.state.value)
        assertEquals(saved, memory.values.getValue("settings"))
        assertEquals(before, SettingsStore(memory.preferences).state.value)
        assertNotNull(store.errors.value)
    }

    @Test fun `automatic voice search is opt in and persists independently of gesture mappings`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        assertFalse(store.state.value.voiceSearchOnSwipeUp)
        assertTrue(store.update { configuredSettings().copy(voiceSearchOnSwipeUp = true) })
        val expected = store.state.value
        assertEquals(expected, SettingsStore(memory.preferences).state.value)
        val raw = JSONObject(memory.values.getValue("settings") as String)
        raw.remove("voiceSearchOnSwipeUp")
        memory.values["settings"] = raw.toString()
        assertEquals(expected.copy(voiceSearchOnSwipeUp = false), SettingsStore(memory.preferences).state.value)
        raw.put("voiceSearchOnSwipeUp", "true")
        memory.values["settings"] = raw.toString()
        assertNotNull(SettingsStore(memory.preferences).errors.value)
    }

    @Test fun `Focus switch configuration survives restart and old installs keep DND as default`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        assertTrue(store.update { configuredSettings().copy(focusSwitchEnabled = true,
            focusSwitchBlockApps = true, focusSwitchPackages = setOf("example.app"), focusSwitchOwnsDnd = true) })
        val expected = store.state.value
        assertEquals(expected, SettingsStore(memory.preferences).state.value)
        val raw = JSONObject(memory.values.getValue("settings") as String)
        raw.keys().asSequence().filter { it.startsWith("focusSwitch") }.toList().forEach(raw::remove)
        memory.values["settings"] = raw.toString()
        val legacy = SettingsStore(memory.preferences).state.value
        assertFalse(legacy.focusSwitchEnabled)
        assertTrue(legacy.focusSwitchDnd)
        assertTrue(legacy.focusSwitchPackages.isEmpty())
        assertEquals(expected.rules, legacy.rules)
    }

    @Test fun `damaged Focus switch data pauses blocking and preserves pending native releases`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        assertTrue(store.update { configuredSettings().copy(focusSwitchEnabled = true, focusSwitchOwnsGrayscale = true) })
        assertTrue(store.update { it })
        val expected = store.state.value.copy(focusConsent = false, blockInfiniteFeeds = false, focusSwitchEnabled = false)
        val raw = memory.values.getValue("settings") as String
        for ((key, value) in listOf("focusSwitchEnabled" to "true", "focusSwitchDnd" to 1,
            "focusSwitchBlockApps" to JSONObject.NULL,
            "focusSwitchOwnsDnd" to "true", "focusSwitchOwnsGrayscale" to 0,
            "focusSwitchPackages" to true, "focusSwitchPackages" to JSONArray().put(""))) {
            memory.values["settings"] = JSONObject(raw).put(key, value).toString()
            val recovered = SettingsStore(memory.preferences)
            assertNotNull(recovered.errors.value)
            assertEquals(expected, recovered.state.value)
        }
    }

    @Test fun `damaged setup history preserves the previous settings with blocking paused`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        assertTrue(store.update { configuredSettings().copy(setupSeen = SetupPermission.entries.toSet(),
            setupGranted = setOf(SetupPermission.HOME)) })
        assertTrue(store.update { it })
        val before = store.state.value
        val valid = memory.values.getValue("settings") as String
        for (key in listOf("setupSeen", "setupGranted")) {
            for (invalid in listOf<Any>(true, JSONObject.NULL, JSONObject(), JSONArray().put(1),
                JSONArray().put("UNKNOWN"))) {
                memory.values["settings"] = JSONObject(valid).put(key, invalid).toString()
                val recovered = SettingsStore(memory.preferences)
                assertNotNull(recovered.errors.value)
                assertEquals(before.copy(focusConsent = false, blockInfiniteFeeds = false), recovered.state.value)
            }
        }
        assertFalse(store.update { it.copy(setupSeen = emptySet()) })
        assertEquals(before, store.state.value)
    }

    @Test fun `setup decisions and grant history survive restart without granting access`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        val prepared = configuredSettings().copy(setupSeen = SetupPermission.entries.toSet(),
            setupGranted = setOf(SetupPermission.HOME, SetupPermission.USAGE))
        assertTrue(store.update { prepared })
        val restored = SettingsStore(memory.preferences)
        assertEquals(store.state.value, restored.state.value)
        assertEquals(SetupPermission.USAGE, nextSetupPermission(restored.state.value.setupSeen,
            restored.state.value.setupGranted, setOf(SetupPermission.HOME)))
        assertTrue(restored.update { it.copy(setupGranted = it.setupGranted - SetupPermission.USAGE) })
        assertNull(nextSetupPermission(SettingsStore(memory.preferences).state.value.setupSeen,
            SettingsStore(memory.preferences).state.value.setupGranted, setOf(SetupPermission.HOME)))
    }

    @Test fun `legacy installations get the new setup without changing their other settings`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        assertTrue(store.update { configuredSettings() })
        val saved = JSONObject(memory.values.getValue("settings") as String)
        saved.remove("setupSeen")
        saved.remove("setupGranted")
        memory.values["settings"] = saved.toString()
        val restored = SettingsStore(memory.preferences)
        assertNull(restored.errors.value)
        assertEquals(store.state.value, restored.state.value)
        assertEquals(SetupPermission.HOME, nextSetupPermission(restored.state.value.setupSeen,
            restored.state.value.setupGranted, emptySet()))
    }

    @Test fun `first-run goals survive restart in order and installations without them keep their settings`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        val waiting = listOf(OnboardingGoal.HOME, OnboardingGoal.FEEDS)
        assertTrue(store.update { configuredSettings().copy(onboardingGoal = OnboardingGoal.LIMITS, nextGoals = waiting) })
        val expected = store.state.value
        assertEquals(waiting, SettingsStore(memory.preferences).state.value.nextGoals)
        assertEquals(expected, SettingsStore(memory.preferences).state.value)
        val saved = JSONObject(memory.values.getValue("settings") as String)
        assertEquals("LIMITS", saved.getString("onboardingGoal"))
        saved.remove("onboardingGoal")
        saved.remove("nextGoals")
        memory.values["settings"] = saved.toString()
        val restored = SettingsStore(memory.preferences)
        assertNull(restored.errors.value)
        assertEquals(expected.copy(onboardingGoal = null, nextGoals = emptyList()), restored.state.value)
    }

    @Test fun `favorites and focus rules survive a fresh store`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        val schedule = BlockSchedule("work", "Work", setOf("example.app"), setOf(1, 2), 23 * 60, 7 * 60)
        assertTrue(store.update { it.copy(
            favorites = setOf("example.app/.Main"), onboarded = true, focusConsent = true,
            rules = mapOf("example.app" to AppRule(30, 10)), schedules = listOf(schedule),
        ) })
        assertEquals(store.state.value, SettingsStore(memory.preferences).state.value)
    }

    @Test fun `failed commit leaves current observable settings unchanged`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        memory.failNextCommit = true
        assertFalse(store.toggleFavorite("example.app/.Main"))
        assertTrue(store.state.value.favorites.isEmpty())
        assertNotNull(store.errors.value)
        assertTrue(store.toggleFavorite("example.app/.Main"))
        assertEquals(setOf("example.app/.Main"), store.state.value.favorites)
        assertNull(store.errors.value)
    }

    @Test fun `reordering alone emits settings and survives unrelated writes and reload`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        assertTrue(store.update { configuredSettings() })
        val before = store.state.value
        val order = before.favoriteComponents.reversed()
        val emission = async(start = CoroutineStart.UNDISPATCHED) { store.state.drop(1).first() }

        assertTrue(store.update { it.copy(favoriteOrder = order) })
        assertEquals(order, withTimeout(5_000) { emission.await() }.favoriteComponents)
        assertEquals(before.favorites, store.state.value.favorites)
        assertEquals(order, SettingsStore(memory.preferences).state.value.favoriteComponents)
        val saved = JSONObject(memory.values.getValue("settings") as String)
        for (key in listOf("favorites", "favoriteOrder")) {
            val array = saved.getJSONArray(key)
            assertEquals(order, (0 until array.length()).map { array.getString(it) })
        }

        assertTrue(store.update { it.copy(showInterruptionsOnHome = false) })
        assertEquals(order, store.state.value.favoriteComponents)
        assertEquals(store.state.value, SettingsStore(memory.preferences).state.value)
    }

    @Test fun `version one settings without favorite order retain the saved array order`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        assertTrue(store.update { configuredSettings() })
        val order = store.state.value.favoriteComponents.reversed()
        val legacy = JSONObject(memory.values.getValue("settings") as String)
        legacy.remove("favoriteOrder")
        legacy.put("favorites", JSONArray(order))
        memory.values["settings"] = legacy.toString()

        val restored = SettingsStore(memory.preferences)
        assertEquals(order, restored.state.value.favoriteOrder)
        assertEquals(order, restored.state.value.favoriteComponents)
        assertNull(restored.errors.value)
        assertTrue(restored.update { it.copy(onboarded = false) })
        assertEquals(order, SettingsStore(memory.preferences).state.value.favoriteComponents)
        assertEquals(1, JSONObject(memory.values.getValue("settings") as String).getInt("version"))
    }

    @Test fun `failed reorder preserves the displayed order and every saved record`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        assertTrue(store.update { configuredSettings() })
        val before = store.state.value
        val saved = memory.values.toMap()
        memory.failNextCommit = true

        assertFalse(store.update { it.copy(favoriteOrder = it.favoriteComponents.reversed()) })
        assertEquals(before, store.state.value)
        assertEquals(saved, memory.values)
        assertEquals(before, SettingsStore(memory.preferences).state.value)
        assertNotNull(store.errors.value)
    }

    @Test fun `invalid optional favorite order recovers the previous complete setup`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        assertTrue(store.update { configuredSettings() })
        assertTrue(store.update { it.copy(favoriteOrder = it.favoriteComponents.reversed()) })
        assertTrue(store.update { it })
        val before = store.state.value
        val valid = memory.values.getValue("settings") as String

        for (invalid in listOf("example.app/.First", JSONObject.NULL, JSONObject(),
            JSONArray().put(42), JSONArray().put(true), JSONArray().put(JSONObject.NULL),
            JSONArray().put(" "), JSONArray().put("example.app/.First").put("example.app/.First"))) {
            val damaged = JSONObject(valid).put("favoriteOrder", invalid).toString()
            memory.values["settings"] = damaged
            val recovered = SettingsStore(memory.preferences)
            assertNotNull("Malformed favorite order must be reported", recovered.errors.value)
            assertEquals(before.copy(focusConsent = false, blockInfiniteFeeds = false), recovered.state.value)
            assertEquals("Unreadable input remains recoverable", damaged, memory.values.getValue("settings"))
        }
    }

    @Test fun `Focus is off and hidden by default including when Home visibility is missing`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        assertFalse(store.state.value.focusSwitchEnabled)
        assertFalse(store.state.value.showInterruptionsOnHome)
        assertTrue(store.update { it.copy(onboarded = true) })
        val legacy = JSONObject(memory.values.getValue("settings") as String)
        legacy.remove("showInterruptionsOnHome")
        legacy.put("showQuietOnHome", true)
        memory.values["settings"] = legacy.toString()

        val restored = SettingsStore(memory.preferences)
        assertFalse(restored.state.value.showInterruptionsOnHome)
        assertFalse(restored.state.value.focusSwitchEnabled)
        assertTrue(restored.state.value.onboarded)
        assertNull(restored.errors.value)
    }

    @Test fun `saved Home Focus visibility survives a fresh store`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)

        for (visible in listOf(true, false)) {
            assertTrue(store.update { it.copy(showInterruptionsOnHome = visible) })
            val saved = JSONObject(memory.values.getValue("settings") as String)
            assertEquals(visible, saved.get("showInterruptionsOnHome"))
            assertFalse(saved.has("showQuietOnHome"))
            assertEquals(visible, SettingsStore(memory.preferences).state.value.showInterruptionsOnHome)
        }
    }

    @Test fun `legacy settings default to unexplained Do Not Disturb and retain acknowledgement after reload`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        assertTrue(store.update { configuredSettings() })
        val before = store.state.value
        val legacy = JSONObject(memory.values.getValue("settings") as String)
        legacy.remove("doNotDisturbExplained")
        memory.values["settings"] = legacy.toString()

        val restored = SettingsStore(memory.preferences)
        assertFalse(restored.state.value.doNotDisturbExplained)
        assertEquals(before, restored.state.value)
        assertNull(restored.errors.value)
        assertTrue(restored.update { it.copy(doNotDisturbExplained = true) })
        assertEquals(true, JSONObject(memory.values.getValue("settings") as String).get("doNotDisturbExplained"))
        assertEquals(before.copy(doNotDisturbExplained = true), SettingsStore(memory.preferences).state.value)
    }

    @Test fun `failed Home visibility commit preserves observable and saved selection`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        assertTrue(store.update { it.copy(showInterruptionsOnHome = false) })
        val before = store.state.value
        val saved = memory.values.getValue("settings")
        memory.failNextCommit = true

        assertFalse(store.update { it.copy(showInterruptionsOnHome = true) })
        assertEquals(before, store.state.value)
        assertEquals(saved, memory.values.getValue("settings"))
        assertEquals(before, SettingsStore(memory.preferences).state.value)
        assertNotNull(store.errors.value)
    }

    @Test fun `legacy switch position defaults and calibrated positions preserve the complete setup`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        assertFalse("A fresh installation places the control on the physical left", store.state.value.silenceSwitchRight)
        assertEquals(.22f, store.state.value.silenceSwitchHeight, 0f)
        assertTrue(store.update { configuredSettings().copy(silenceSwitchRight = true, silenceSwitchHeight = .73f) })
        val before = store.state.value
        val legacy = JSONObject(memory.values.getValue("settings") as String)
        legacy.remove("silenceSwitchRight")
        legacy.remove("silenceSwitchHeight")
        memory.values["settings"] = legacy.toString()

        val restored = SettingsStore(memory.preferences)
        assertFalse("Missing calibration keys use the physical left", restored.state.value.silenceSwitchRight)
        assertEquals(.22f, restored.state.value.silenceSwitchHeight, 0f)
        assertEquals(before.copy(silenceSwitchRight = false, silenceSwitchHeight = .22f), restored.state.value)
        assertNull(restored.errors.value)
        for (right in listOf(true, false)) for (height in listOf(.73f, 0f, 1f)) {
            assertTrue(restored.update { it.copy(silenceSwitchRight = right, silenceSwitchHeight = height) })
            val expected = before.copy(silenceSwitchRight = right, silenceSwitchHeight = height)
            assertEquals(expected, restored.state.value)
            assertEquals(expected, SettingsStore(memory.preferences).state.value)
            val saved = JSONObject(memory.values.getValue("settings") as String)
            assertEquals(right, saved.get("silenceSwitchRight"))
            assertTrue(saved.get("silenceSwitchHeight") is Number)
        }
        val saved = memory.values.toMap()
        val calibrated = restored.state.value
        for (height in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, -.01f, 1.01f)) {
            assertFalse(restored.update { it.copy(silenceSwitchHeight = height) })
            assertEquals(calibrated, restored.state.value)
            assertEquals(saved, memory.values)
        }
    }

    @Test fun `present Home visibility must be a boolean and recovery keeps the previous hidden preference`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        assertTrue(store.update { it.copy(showInterruptionsOnHome = false) })
        assertTrue(store.update { it.copy(onboarded = true) })
        val valid = memory.values.getValue("settings") as String

        for (invalid in listOf("true", "false", 1, 0, JSONObject.NULL)) {
            val damaged = JSONObject(valid).put("showInterruptionsOnHome", invalid).toString()
            memory.values["settings"] = damaged
            val recovered = SettingsStore(memory.preferences)
            assertNotNull("Invalid boolean $invalid must be reported", recovered.errors.value)
            assertFalse("Recovery retains the previous display preference", recovered.state.value.showInterruptionsOnHome)
            assertEquals("Unreadable settings remain available for recovery", damaged, memory.values.getValue("settings"))
        }
    }

    @Test fun `older version one settings default to visible apps and enabled swipe search`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        assertTrue(store.update { configuredSettings() })
        val before = store.state.value
        val legacy = JSONObject(memory.values.getValue("settings") as String)
        legacy.remove("hiddenApps")
        legacy.remove("swipeUpSearch")
        memory.values["settings"] = legacy.toString()

        val restored = SettingsStore(memory.preferences)
        assertEquals(before.copy(hiddenApps = emptySet(), swipeUpSearch = true), restored.state.value)
        assertNull(restored.errors.value)
    }

    @Test fun `hidden identities and swipe preference round trip without deleting favorites or rules`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        assertTrue(store.update { configuredSettings() })
        val before = store.state.value
        val hidden = setOf("example.app/.First", "example.missing/.Main")
        assertTrue(store.update { it.copy(hiddenApps = hidden, swipeUpSearch = false) })
        val expected = before.copy(hiddenApps = hidden, swipeUpSearch = false)

        assertEquals(expected, store.state.value)
        assertEquals(expected, SettingsStore(memory.preferences).state.value)
        val saved = JSONObject(memory.values.getValue("settings") as String)
        assertEquals(false, saved.get("swipeUpSearch"))
        assertEquals(hidden, (0 until saved.getJSONArray("hiddenApps").length()).map {
            saved.getJSONArray("hiddenApps").get(it)
        }.toSet())

        assertTrue(store.update { it.copy(hiddenApps = emptySet()) })
        assertEquals(before.copy(swipeUpSearch = false), store.state.value)
    }

    @Test fun `failed hiding and swipe commit preserves every setting and saved record`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        assertTrue(store.update { configuredSettings().copy(hiddenApps = setOf("example.app/.First"), swipeUpSearch = false) })
        val before = store.state.value
        val saved = memory.values.toMap()
        memory.failNextCommit = true

        assertFalse(store.update { it.copy(hiddenApps = setOf("example.app/.Second"), swipeUpSearch = true) })
        assertEquals(before, store.state.value)
        assertEquals(saved, memory.values)
        assertEquals(before, SettingsStore(memory.preferences).state.value)
        assertNotNull(store.errors.value)
    }

    @Test fun `invalid optional display values recover previous complete settings`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        assertTrue(store.update { configuredSettings().copy(hiddenApps = setOf("example.app/.First"), swipeUpSearch = false,
            doNotDisturbExplained = true, silenceSwitchRight = false, silenceSwitchHeight = .73f) })
        assertTrue(store.update { it })
        val before = store.state.value
        val valid = memory.values.getValue("settings") as String
        val invalidValues = listOf(
            "hiddenApps" to "example.app/.First",
            "hiddenApps" to JSONObject.NULL,
            "hiddenApps" to JSONObject(),
            "hiddenApps" to JSONArray().put(42),
            "hiddenApps" to JSONArray().put(true),
            "hiddenApps" to JSONArray().put(JSONObject.NULL),
            "hiddenApps" to JSONArray().put(" "),
            "hiddenApps" to JSONArray().put("example.app/.First").put(JSONObject()),
            "swipeUpSearch" to "false",
            "swipeUpSearch" to 0,
            "swipeUpSearch" to JSONObject.NULL,
            "doNotDisturbExplained" to "true",
            "doNotDisturbExplained" to 1,
            "doNotDisturbExplained" to JSONObject.NULL,
            "silenceSwitchRight" to "false",
            "silenceSwitchRight" to 0,
            "silenceSwitchRight" to JSONObject.NULL,
            "silenceSwitchHeight" to "0.22",
            "silenceSwitchHeight" to true,
            "silenceSwitchHeight" to JSONObject.NULL,
            "silenceSwitchHeight" to JSONObject(),
            "silenceSwitchHeight" to JSONArray(),
            "silenceSwitchHeight" to -.01,
            "silenceSwitchHeight" to 1.01,
            "silenceSwitchHeight" to 1.00000001,
        )
        val damagedRecords = invalidValues.map { (key, value) -> key to JSONObject(valid).put(key, value).toString() } +
            listOf("NaN", "Infinity", "-Infinity", "1e309").map { value ->
                "silenceSwitchHeight" to JSONObject(valid).put("silenceSwitchHeight", "invalidHeight").toString()
                    .replace("\"invalidHeight\"", value)
            }
        for ((key, damaged) in damagedRecords) {
            memory.values["settings"] = damaged
            val recovered = SettingsStore(memory.preferences)
            assertNotNull("Invalid $key must be reported", recovered.errors.value)
            assertEquals("All fields survive recovery except the existing focus safety reset",
                before.copy(focusConsent = false, blockInfiniteFeeds = false), recovered.state.value)
            assertEquals("Unreadable input remains recoverable", damaged, memory.values.getValue("settings"))
        }
    }

    @Test fun `blank hidden target is rejected without changing unrelated settings`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        assertTrue(store.update { configuredSettings() })
        val before = store.state.value
        val saved = memory.values.toMap()

        assertFalse(store.update { it.copy(hiddenApps = setOf("")) })
        assertEquals(before, store.state.value)
        assertEquals(saved, memory.values)
    }

    @Test fun `concurrent updates transform the latest saved state`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        (1..20).map { index -> async { store.toggleFavorite("example.app/.App$index") } }.awaitAll()
        assertEquals(20, store.state.value.favorites.size)
        assertEquals(store.state.value, SettingsStore(memory.preferences).state.value)
    }

    @Test fun `damaged settings recover previous favorites with protection paused`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        assertTrue(store.update { it.copy(favorites = setOf("example.app/.Main"), focusConsent = true, showInterruptionsOnHome = true) })
        assertTrue(store.update { it.copy(swipeUpSearch = false) })
        memory.values["settings"] = "{damaged"
        val recovered = SettingsStore(memory.preferences)
        assertEquals(setOf("example.app/.Main"), recovered.state.value.favorites)
        assertFalse(recovered.state.value.focusConsent)
        assertTrue(recovered.state.value.showInterruptionsOnHome)
        assertNotNull(recovered.errors.value)
        assertTrue(recovered.update { it.copy(onboarded = true) })
        assertEquals("{damaged", memory.values["damaged_settings"])
    }

    @Test fun `wrong preference type and invalid rule do not crash or discard originals`() = runBlocking {
        val memory = MemoryPreferences()
        memory.values["settings"] = 42
        val store = SettingsStore(memory.preferences)
        assertNotNull(store.errors.value)
        assertTrue(store.update { it.copy(onboarded = true) })
        assertEquals("42", memory.values["damaged_settings"])
        val bad = JSONObject(memory.values.getValue("settings") as String)
        bad.getJSONObject("rules").put("example.app", JSONObject().put("dailyLimitMinutes", -10).put("pauseSeconds", 10).put("tracked", true))
        memory.values["settings"] = bad.toString()
        val invalidRule = SettingsStore(memory.preferences)
        assertNotNull(invalidRule.errors.value)
        assertTrue(invalidRule.update { it.copy(onboarded = true) })
        assertEquals(bad.toString(), memory.values["damaged_settings"])
    }

    @Test fun `legacy measurement records are removed without deleting app controls`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        assertTrue(store.update { configuredSettings() })
        val legacy = JSONObject(memory.values.getValue("settings") as String)
            .put("coverageStartedEpochDay", 1).put("pausesPresented", 8).put("pausesCancelled", 3)
        legacy.getJSONObject("rules").getJSONObject("example.app").put("tracked", true)
        legacy.getJSONObject("rules").put("measurement.only", JSONObject()
            .put("dailyLimitMinutes", 0).put("pauseSeconds", 0).put("tracked", true))
        memory.values["settings"] = legacy.toString()
        val restored = SettingsStore(memory.preferences)
        assertNull(restored.errors.value)
        assertEquals(mapOf("example.app" to AppRule(30, 10)), restored.state.value.rules)
        assertEquals(configuredSettings().favorites, restored.state.value.favorites)
        assertTrue(restored.update { it })
        val saved = JSONObject(memory.values.getValue("settings") as String)
        listOf("coverageStartedEpochDay", "pausesPresented", "pausesCancelled").forEach { assertFalse(saved.has(it)) }
        assertFalse(saved.getJSONObject("rules").getJSONObject("example.app").has("tracked"))
    }

    @Test fun `all swipe mappings and separate feed consent survive reload`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        for (version in listOf(1, 2)) {
            assertTrue(store.update { configuredSettings().copy(
                swipeLeft = HomeAction.NONE, swipeRight = HomeAction.SETTINGS,
                swipeUp = HomeAction.NOTIFICATIONS, swipeDown = HomeAction.APPS,
                blockInfiniteFeeds = true, feedBlockingConsentVersion = version,
            ) })
            val saved = memory.values.toMap()
            val restored = SettingsStore(memory.preferences)
            assertNull("Both old and renewed feed consent parse without recovery", restored.errors.value)
            assertEquals(store.state.value, restored.state.value)
            assertEquals("Reload preserves the user's actual consent version", version, restored.state.value.feedBlockingConsentVersion)
            assertEquals("Reload does not migrate or rewrite saved preferences", saved, memory.values)
        }
    }

    @Test fun `old settings retain default swipes and cannot opt into feed inspection`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        assertTrue(store.update { configuredSettings() })
        val legacy = JSONObject(memory.values.getValue("settings") as String).put("swipeUpSearch", false)
        listOf("swipeLeft", "swipeRight", "swipeUp", "swipeDown", "swipeApps", "blockInfiniteFeeds", "feedBlockingConsentVersion").forEach(legacy::remove)
        memory.values["settings"] = legacy.toString()
        val restored = SettingsStore(memory.preferences)
        assertNull(restored.errors.value)
        assertEquals(HomeAction.CAMERA, restored.state.value.swipeLeft)
        assertEquals(HomeAction.PHONE, restored.state.value.swipeRight)
        assertEquals(HomeAction.APPS, restored.state.value.swipeUp)
        assertEquals(HomeAction.NOTIFICATIONS, restored.state.value.swipeDown)
        assertTrue(restored.state.value.swipeApps.isEmpty())
        assertFalse(restored.state.value.blockInfiniteFeeds)
        assertEquals(0, restored.state.value.feedBlockingConsentVersion)
    }

    @Test fun `swipe app identities survive reload independently of favorites`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        val selected = SwipeDirection.entries.fold(configuredSettings()) { settings, direction ->
            settings.withHomeApp(direction, "example.app/.${direction.name}")
        }
        assertTrue(store.update { selected })
        val restored = SettingsStore(memory.preferences)
        assertNull(restored.errors.value)
        assertEquals(store.state.value, restored.state.value)
        assertEquals(selected.swipeApps, restored.state.value.swipeApps)
        assertTrue(restored.update { it.withHomeAction(SwipeDirection.UP, HomeAction.APPS) })
        assertEquals(selected.swipeApps - SwipeDirection.UP, SettingsStore(memory.preferences).state.value.swipeApps)
        assertEquals(selected.favorites, restored.state.value.favorites)
    }

    @Test fun `invalid swipe app data preserves the last valid settings`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        assertTrue(store.update { configuredSettings().withHomeApp(SwipeDirection.LEFT, "example.app/.First") })
        assertTrue(store.update { it })
        val before = store.state.value
        val valid = memory.values.getValue("settings") as String
        listOf<Any>(true, JSONObject.NULL, JSONObject(),
            JSONObject().put("LEFT", ""), JSONObject().put("LEFT", 1),
            JSONObject().put("UNKNOWN", "example.app/.First")).forEach { invalid ->
            memory.values["settings"] = JSONObject(valid).put("swipeApps", invalid).toString()
            val recovered = SettingsStore(memory.preferences)
            assertNotNull(recovered.errors.value)
            assertEquals(before.copy(focusConsent = false, blockInfiniteFeeds = false), recovered.state.value)
        }
        assertFalse(store.update { it.withHomeApp(SwipeDirection.RIGHT, " ") })
        assertEquals(before, store.state.value)
    }

    @Test fun `invalid swipe actions and feed consent recover with blocking paused`() = runBlocking {
        val memory = MemoryPreferences()
        val store = SettingsStore(memory.preferences)
        assertTrue(store.update { configuredSettings().copy(blockInfiniteFeeds = true, feedBlockingConsentVersion = 1) })
        assertTrue(store.update { it })
        val before = store.state.value
        val valid = memory.values.getValue("settings") as String
        val invalid = listOf(
            "swipeLeft" to "UNKNOWN", "swipeRight" to true, "swipeUp" to 7, "swipeDown" to JSONObject.NULL,
            "blockInfiniteFeeds" to "true", "blockInfiniteFeeds" to 1,
            "feedBlockingConsentVersion" to "1", "feedBlockingConsentVersion" to 3,
            "feedBlockingConsentVersion" to -1, "feedBlockingConsentVersion" to true,
        )
        invalid.forEach { (key, value) ->
            memory.values["settings"] = JSONObject(valid).put(key, value).toString()
            val recovered = SettingsStore(memory.preferences)
            assertNotNull("Invalid $key must be reported", recovered.errors.value)
            assertEquals(before.copy(focusConsent = false, blockInfiniteFeeds = false), recovered.state.value)
        }
    }

    private fun configuredSettings() = LauncherSettings(
        favorites = setOf("example.app/.First", "example.app/.Second"),
        onboarded = true, focusConsent = true,
        rules = mapOf("example.app" to AppRule(30, 10)),
        schedules = listOf(BlockSchedule("work", "Work", setOf("example.app"), setOf(1, 3), 540, 1020)),
        showInterruptionsOnHome = true,
    )

}
