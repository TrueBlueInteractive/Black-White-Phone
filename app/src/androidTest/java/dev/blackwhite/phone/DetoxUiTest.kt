/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.content.Intent
import android.graphics.Rect
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.blackwhite.phone.data.SettingsStore
import dev.blackwhite.phone.data.UsageSnapshot
import dev.blackwhite.phone.ui.FocusScreen
import dev.blackwhite.phone.ui.LocalPalette
import dev.blackwhite.phone.ui.Palette
import dev.blackwhite.phone.domain.SetupPermission
import dev.blackwhite.phone.domain.AppTarget
import dev.blackwhite.phone.domain.UsagePeriod
import dev.blackwhite.phone.platform.FocusPermissions
import dev.blackwhite.phone.platform.AppCatalog
import dev.blackwhite.phone.platform.PermissionStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

@RunWith(AndroidJUnit4::class)
class DetoxUiTest {
    @Test fun grantedEnforcementAccessWaitsForConnectionWithoutAskingForPermissionAgain() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val store = SettingsStore.get(context)
        val before = store.state.value
        val access = FocusPermissions(context)
        fun nativeGrants() = access.snapshot().let { Triple(it.usageAccess, it.accessibilityEnabled, it.isDefaultHome) }
        val beforeGrants = nativeGrants()
        val permissions = mutableStateOf(PermissionStatus(true, false, false, false))
        val target = AppTarget("sample.app/.Main", "sample.app", "Sample app")
        var protectionRequests = 0
        var limitRequests = 0
        val ui = LauncherTestUi()
        try {
            assertTrue(runBlocking { store.update { it.withSetupHandled() } })
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var originalIntent: Intent
                scenario.onActivity { activity ->
                    originalIntent = Intent(activity.intent)
                    activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    activity.setContent {
                        CompositionLocalProvider(LocalPalette provides Palette(Color.Black, Color.White)) {
                            Box(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding()) {
                                FocusScreen(listOf(target), before.copy(focusConsent = true), permissions.value,
                                    UsageSnapshot(), false, onRefresh = {}, onUsage = { fail("Usage access is already allowed") },
                                    onProtection = { protectionRequests++ }, onPause = {}, onLimit = { limitRequests++ },
                                    isEssential = { false }, onAppOptions = {}, onSchedule = {}, onToggleSchedule = {}, active = true)
                            }
                        }
                    }
                }
                try {
                    ui.click("Daily limit for Sample app")
                    ui.text("Allow Accessibility access to enforce daily limits.")
                    ui.click("Close")
                    scenario.onActivity { permissions.value = permissions.value.copy(accessibilityEnabled = true) }
                    instrumentation.waitForIdleSync()
                    assertEquals("Not connected", AccessibilityNodeInfoCompat.wrap(ui.control("Daily limit for Sample app")).stateDescription?.toString())
                    ui.click("Daily limit for Sample app")
                    ui.text("App blocking is not connected")
                    assertFalse("Granted access must not be described as missing", ui.hasText("Daily limits need permission"))
                    scenario.onActivity { permissions.value = permissions.value.copy(serviceConnected = true) }
                    ui.await("A successful connection dismisses the obsolete setup prompt") { !ui.hasText("App blocking is not connected") }
                    scenario.onActivity { permissions.value = permissions.value.copy(serviceConnected = false) }
                    ui.await("A disconnected service offers recovery again") {
                        AccessibilityNodeInfoCompat.wrap(ui.control("Daily limit for Sample app")).stateDescription?.toString() == "Not connected"
                    }
                    ui.click("Daily limit for Sample app")
                    ui.click("Check app blocking access")
                    ui.await("Connection recovery requests the enforcement explanation") { protectionRequests == 1 }
                    assertEquals(0, limitRequests)
                    scenario.onActivity { permissions.value = permissions.value.copy(serviceConnected = true) }
                    instrumentation.waitForIdleSync()
                    ui.click("Daily limit for Sample app")
                    ui.await("The connected service enables the limit editor") { limitRequests == 1 }
                    assertEquals(1, protectionRequests)
                } finally { ui.restoreScenarioForClose(scenario, originalIntent) }
            }
        } finally {
            assertTrue(runBlocking { store.update { before } })
            assertEquals("The controlled grant transition changes no native access", beforeGrants, nativeGrants())
        }
    }

    @Test fun dailyLimitCellsExplainMissingPermissionWithoutChangingRules() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val permissions = FocusPermissions(context)
        fun permissionGrants() = permissions.snapshot().let { Triple(it.usageAccess, it.accessibilityEnabled, it.isDefaultHome) }
        val beforeGrants = permissionGrants()
        val store = SettingsStore.get(context)
        val before = store.state.value
        val ui = LauncherTestUi()
        var failure: Throwable? = null
        try {
            assertTrue("Prepare only local onboarding and an empty controls view", runBlocking {
                store.update { it.copy(onboarded = true, focusConsent = false, rules = emptyMap(), schedules = emptyList()).withSetupHandled() }
            })
            val prepared = store.state.value
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var originalIntent: Intent
                scenario.onActivity {
                    originalIntent = Intent(it.intent)
                    it.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                var scenarioFailure: Throwable? = null
                try {
                    repeat(SetupPermission.entries.size) {
                        if (ui.hasText("Permission setup screen")) ui.click("Not now")
                    }
                    ui.navigate("Home")
                    ui.navigate("Detox")
                    if (beforeGrants.first) {
                        ui.text("Usage")
                        assertFalse(ui.hasText("Allow Usage access"))
                    } else {
                        assertFalse("Missing access does not add a redundant empty Usage section", ui.hasText("Usage"))
                        assertTrue("Usage setup remains discoverable after skipping onboarding", ui.control("Allow Usage access").isEnabled)
                    }
                    listOf("Usage access", "Enforce Detox limits", "Pause limit enforcement", "Enable app limits", "Schedules").forEach {
                        assertFalse("Redundant setup controls stay absent: $it", ui.hasText(it))
                    }
                    ui.text("Opening pause")
                    ui.text("Daily limit")
                    val catalog = AppCatalog(context)
                    val target = runBlocking { catalog.load() }.first {
                        !catalog.isEssential(it.packageName)
                    }
                    ui.setText("Search apps", target.packageName)
                    ui.click("Usage for ${target.label}")
                    ui.await("Tapping the app name fills the usage search") {
                        generateSequence(ui.text("Search apps")) { it.parent }.take(6)
                            .any { it.isEditable && it.text?.toString() == target.label }
                    }
                    assertTrue("Long pressing an app name opens its existing menu",
                        ui.control("Usage for ${target.label}").performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK))
                    ui.control("App info", contains = true)
                    ui.control("App controls", contains = true)
                    ui.click("Close")
                    val limit = "Daily limit for ${target.label}"
                    assertEquals("Unavailable limits explain their state to accessibility services", "Permission required",
                        AccessibilityNodeInfoCompat.wrap(ui.control(limit)).stateDescription?.toString())
                    ui.click(limit)
                    ui.text("Daily limits need permission")
                    ui.text(if (!beforeGrants.first) "Grant Usage access to read app usage for daily limits."
                        else "Allow Accessibility access to enforce daily limits.")
                    assertTrue("The popup offers the existing permission setup", ui.control("Grant permission").isEnabled)
                    ui.click("Close")
                    assertFalse("Dismissing the popup returns to the table", ui.hasText("Daily limits need permission"))
                    ui.control(limit)
                    ui.click("Clear search")
                    ui.await("Clear search restores the unfiltered app list") {
                        generateSequence(ui.text("Search apps")) { it.parent }.take(6)
                            .any { it.isEditable && it.text.isNullOrEmpty() }
                    }
                    assertFalse("An empty search hides the clear icon", ui.hasText("Clear search"))
                    val window = Rect().also(ui.automation.rootInActiveWindow::getBoundsInScreen)
                    repeat(5) {
                        ui.dragInOwnWindow(window.exactCenterX(), window.top + window.height() * .8f,
                            window.exactCenterX(), window.top + window.height() * .4f)
                        ui.text("Opening pause")
                        ui.text("Daily limit")
                    }
                    listOf("Time for other things", "Progress", "Choose apps", "Apps to measure", "History",
                        "Opening pauses", "How measurement works", "Add app controls")
                        .forEach { assertFalse("Removed measurement navigation stays absent", ui.hasText(it)) }
                    ui.navigate("Settings")
                    assertFalse("Settings no longer offers custom progress-history controls", ui.hasText("Clear progress history"))
                    listOf("Usage access", "Enforce Detox limits", "Pause limit enforcement", "Enable app limits").forEach {
                        assertFalse("Detox setup is not duplicated in Settings", ui.hasText(it))
                    }
                    assertFalse("Uninstall lives in Privacy and help", ui.hasText("Uninstall"))
                    listOf("Support this project", "Privacy and help").forEach { label ->
                        val action = ui.control(label)
                        assertTrue("Settings exposes $label without invoking it", action.isEnabled && action.isClickable)
                    }
                    ui.click("Privacy and help")
                    assertTrue("Privacy and help offers Uninstall without invoking it", ui.control("Uninstall").let { it.isEnabled && it.isClickable })
                    if (permissions.snapshot().isDefaultHome) {
                        ui.click("Uninstall")
                        ui.control("Yes, switch launcher only")
                        ui.control("No, uninstall")
                        ui.click("Close")
                    }
                    assertEquals("Inspecting setup never changes consent or app controls", prepared, store.state.value)
                    assertEquals("Inspecting setup never changes native grants", beforeGrants, permissionGrants())
                    val incomplete = AppTarget("incomplete.app/.Main", "incomplete.app", "Incomplete session")
                    val sample = mutableStateOf(UsageSnapshot(available = true,
                        todayMillis = mapOf(target.packageName to 12 * 60_000L, incomplete.packageName to 6 * 60_000L),
                        unavailablePackages = setOf(incomplete.packageName), historyAvailable = true,
                        periods = listOf(UsagePeriod(Instant.parse("2026-10-12T00:00:00Z"),
                            Instant.parse("2026-10-19T00:00:00Z"), 7 * 12 * 60_000L))))
                    scenario.onActivity { activity ->
                        activity.setContent {
                            CompositionLocalProvider(LocalPalette provides Palette(Color.Black, Color.White)) {
                                Box(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding()) {
                                    FocusScreen(listOf(target, incomplete), prepared, permissions.snapshot().copy(usageAccess = true),
                                        sample.value, false, onRefresh = {}, onUsage = {}, onProtection = {},
                                        onPause = {}, onLimit = {}, isEssential = { false }, onAppOptions = {},
                                        onSchedule = {}, onToggleSchedule = {}, active = true)
                                }
                            }
                        }
                    }
                    ui.text("12 min today")
                    ui.text("12 min / day")
                    ui.text("Usage unavailable")
                    assertFalse("Only the app with incomplete sessions loses its usage subtitle", ui.hasText("6 min today"))
                    scenario.onActivity { sample.value = UsageSnapshot(available = true) }
                    ui.await("Apps with no usage have no usage subtitle") { !ui.hasText("12 min today") }
                    assertFalse("Zero usage is not shown", ui.hasText("0 min today"))
                    scenario.onActivity { sample.value = UsageSnapshot(available = true,
                        todayMillis = mapOf(target.packageName to 0L)) }
                    assertFalse("Explicit zero usage is not shown", ui.hasText("0 min today"))
                    scenario.onActivity { sample.value = UsageSnapshot(available = false) }
                    ui.text("Usage unavailable")
                    ui.await("Missing usage is never presented as zero") { !ui.hasText("0 min today") }
                } catch (error: Throwable) {
                    scenarioFailure = error
                    throw error
                } finally {
                    try { ui.restoreScenarioForClose(scenario, originalIntent) }
                    catch (cleanupError: Throwable) {
                        if (scenarioFailure != null) scenarioFailure.addSuppressed(cleanupError) else throw cleanupError
                    }
                }
            }
        } catch (error: Throwable) {
            failure = error
        } finally {
            try {
                assertTrue("Restore the complete original settings", runBlocking { store.update { before } })
                assertEquals("App controls and preferences remain intact", before, store.state.value)
                assertEquals("The test leaves native grants unchanged", beforeGrants, permissionGrants())
            } catch (cleanupError: Throwable) {
                if (failure != null) failure.addSuppressed(cleanupError) else failure = cleanupError
            }
        }
        failure?.let { throw it }
    }
}
