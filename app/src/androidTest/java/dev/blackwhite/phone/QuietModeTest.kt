/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Rect
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.blackwhite.phone.data.SettingsStore
import dev.blackwhite.phone.platform.QuietController
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class QuietModeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val notifications get() = context.getSystemService(NotificationManager::class.java)
    private val audio get() = context.getSystemService(AudioManager::class.java)
    private val ui = LauncherTestUi()

    /** Change Home visibility and position without activating Do Not Disturb. */
    @Test fun homeControlAndSettingsSurviveRecreationWithoutChangingDoNotDisturb() {
        val store = SettingsStore.get(context)
        val before = store.state.value
        val baseline = deviceSoundState()
        val report = capabilityProbe().put("baseline", baseline.json())
        var failure: Throwable? = null
        try {
            assertTrue("Prepare a visible Home control without changing device audio settings", runBlocking {
                store.update { it.withSetupHandled().copy(onboarded = true, showInterruptionsOnHome = true, doNotDisturbExplained = false,
                    silenceSwitchRight = true, silenceSwitchHeight = .22f,
                    focusSwitchEnabled = false, focusSwitchDnd = true, focusSwitchBlockApps = false,
                    focusSwitchOwnsDnd = false, focusSwitchOwnsGrayscale = false) }
            })
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var originalIntent: Intent
                scenario.onActivity {
                    originalIntent = Intent(it.intent)
                    it.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                var scenarioFailure: Throwable? = null
                try {
                    ui.awaitPage("Home")
                    report.put("homeControlRole", assertHomeControl())
                    val initialGeometry = assertHomePosition(right = true, height = .22f)
                    report.put("initialHomeGeometry", initialGeometry.json())
                    assertTrue("The enabled Home preference displays the control", store.state.value.showInterruptionsOnHome)
                    assertSoundUnchanged(baseline, "Opening the launcher")

                    holdHomeControl()
                    ui.control("Switch position")
                    assertFalse("Holding the switch bypasses the first-use introduction", ui.hasText("Configure"))
                    assertFalse("Holding the switch does not acknowledge the introduction", store.state.value.doNotDisturbExplained)
                    assertSoundUnchanged(baseline, "Holding the Home switch to open its settings")
                    ui.click("Back")
                    ui.awaitPage("Home")
                    assertHomeControl()
                    assertFalse("Returning from settings leaves first-use help available", store.state.value.doNotDisturbExplained)

                    ui.navigate("Home settings")
                    ui.click("Focus switch")
                    ui.text("Focus switch")
                    ui.control("Back")
                    assertSoundUnchanged(baseline, "Opening Interruptions settings")
                    ui.click("Switch position")
                    ui.click("Left")
                    ui.click("Lower")
                    assertTrue("Position previews wait for Save", store.state.value.silenceSwitchRight)
                    assertEquals("Position previews retain the saved height", .22f, store.state.value.silenceSwitchHeight, .0001f)
                    assertSoundUnchanged(baseline, "Previewing the switch position")
                    ui.click("Save")
                    ui.await("The switch position is saved") {
                        !store.state.value.silenceSwitchRight && abs(store.state.value.silenceSwitchHeight - .24f) < .0001f
                    }
                    ui.text("Focus switch")
                    ui.click("Back")
                    ui.awaitPage("Home settings")
                    ui.navigate("Home")
                    assertHomeControl()
                    val movedGeometry = assertHomePosition(right = false, height = .24f)
                    report.put("savedHomeGeometry", movedGeometry.json())
                    assertTrue("Lower moves the switch down", movedGeometry.control.exactCenterY() > initialGeometry.control.exactCenterY() + 1f)
                    assertEquals("Moving the switch leaves the clock unchanged", initialGeometry.clock, movedGeometry.clock)
                    assertSoundUnchanged(baseline, "Returning Home")

                    scenario.recreate()
                    ui.awaitPage("Home")
                    assertTrue("Recreation preserves the visible Home preference", store.state.value.showInterruptionsOnHome)
                    assertEquals("Recreation preserves the legacy explanation preference", false,
                        store.state.value.doNotDisturbExplained)
                    assertFalse("Recreation preserves the selected edge", store.state.value.silenceSwitchRight)
                    assertEquals("Recreation preserves the selected height", .24f, store.state.value.silenceSwitchHeight, .0001f)
                    assertFalse("Recreation does not reopen the introduction", ui.hasText("Configure"))
                    assertHomeControl()
                    val recreatedGeometry = assertHomePosition(right = false, height = .24f)
                    report.put("recreatedHomeGeometry", recreatedGeometry.json())
                    assertEquals("Recreation preserves the switch position", movedGeometry.control, recreatedGeometry.control)
                    assertEquals("Recreation leaves the clock unchanged", initialGeometry.clock, recreatedGeometry.clock)
                    assertSoundUnchanged(baseline, "Recreating the launcher")

                    ui.navigate("Home settings")
                    ui.click("Focus switch")
                    ui.click("Show on Home screen")
                    ui.await("The Home control can be hidden independently of Android audio") { !store.state.value.showInterruptionsOnHome }
                    ui.click("Back")
                    ui.navigate("Home")
                    assertFalse("The disabled Home preference removes the control", hasHomeDoNotDisturbControl())
                    assertSoundUnchanged(baseline, "Hiding the Home control")
                    scenario.recreate()
                    ui.awaitPage("Home")
                    assertFalse("Recreation retains the hidden Home preference", store.state.value.showInterruptionsOnHome)
                    assertFalse("The hidden Home control stays absent after recreation", hasHomeDoNotDisturbControl())
                    assertSoundUnchanged(baseline, "Recreating with the Home control hidden")
                    ui.navigate("Home settings")
                    ui.click("Focus switch")
                    ui.click("Show on Home screen")
                    ui.await("Settings can restore the hidden Home control") { store.state.value.showInterruptionsOnHome }
                    ui.click("Back")
                    ui.navigate("Home")
                    assertHomeControl()
                    assertEquals("Restoring visibility retains the calibrated position", movedGeometry.control,
                        assertHomePosition(right = false, height = .24f).control)
                    assertEquals("Visibility changes preserve the legacy explanation preference", false,
                        store.state.value.doNotDisturbExplained)
                    assertSoundUnchanged(baseline, "Restoring the Home control")
                    checkCompactHome(scenario, report)
                    assertSoundUnchanged(baseline, "Using the compact Home with large text")
                    report.put("homeVisibleWhenEnabled", true)
                        .put("homeCanBeHiddenAndRestored", true).put("hiddenVisibilitySurvivesRecreation", true)
                        .put("focusProgramInitiallyOff", true)
                        .put("legacyIntroductionPreferencePreserved", true)
                        .put("homeHoldOpensSettingsWithoutActivationOrAcknowledgment", true)
                        .put("switchPositionSavedAndRetained", true)
                        .put("settingsDirectRoute", true).put("homeVisibilitySurvivesRecreation", true)
                        .put("doNotDisturbActivationRequested", false)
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
                assertTrue("Restore the complete original QA settings", runBlocking { store.update { before } })
                assertEquals("Our original settings remain intact", before, store.state.value)
                assertSoundUnchanged(baseline, "Restoring the original QA settings")
                report.put("settingsRestored", true)
            } catch (cleanupError: Throwable) {
                if (failure != null) failure.addSuppressed(cleanupError) else failure = cleanupError
            }
            try {
                val after = deviceSoundState()
                report.put("after", after.json())
                    .put("dndFilterAndAccessUnchanged", baseline.accessGranted == after.accessGranted && baseline.interruptionFilter == after.interruptionFilter)
                    .put("audioVolumesAndRingerUnchanged", baseline.volumeLevels == after.volumeLevels && baseline.ringerMode == after.ringerMode)
                    .put("passed", failure == null)
                writeProbe(report)
            } catch (outputError: Throwable) {
                if (failure != null) failure.addSuppressed(outputError) else failure = outputError
            }
        }
        failure?.let { throw it }
    }

    private fun assertHomeControl(): String {
        ui.await("Home exposes the current Focus switch state") {
            ui.control("Focus switch").let { it.isEnabled && it.isClickable && it.isCheckable && !it.isChecked }
        }
        val control = ui.control("Focus switch")
        assertEquals("Holding Focus opens its configuration", "Focus switch settings",
            control.actionList.firstOrNull { it.id == AccessibilityNodeInfo.ACTION_LONG_CLICK }?.label?.toString())
        return "Switch · Focus off"
    }

    private fun holdHomeControl() {
        val control = ui.control(homeControlLabel)
        val root = requireNotNull(ui.automation.rootInActiveWindow)
        assertEquals("Hold only our own Home control", context.packageName, control.packageName?.toString())
        assertEquals("Hold only inside our active window", context.packageName, root.packageName?.toString())
        assertEquals("The switch belongs to the active window", root.windowId, control.windowId)
        val bounds = Rect().also(control::getBoundsInScreen)
        val window = Rect().also(root::getBoundsInScreen)
        assertFalse("The switch has touch bounds", bounds.isEmpty)
        assertTrue("The switch touch stays inside our window", window.contains(bounds))
        val downTime = SystemClock.uptimeMillis()
        fun inject(action: Int) {
            val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action,
                bounds.exactCenterX(), bounds.exactCenterY(), 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
            try { assertTrue("The switch touch event is accepted", ui.automation.injectInputEvent(event, true)) }
            finally { event.recycle() }
        }
        inject(MotionEvent.ACTION_DOWN)
        try { SystemClock.sleep(ViewConfiguration.getLongPressTimeout().toLong() + 250) }
        finally { inject(MotionEvent.ACTION_UP) }
        ui.automation.waitForIdle(250, 5_000)
    }

    private fun hasHomeDoNotDisturbControl(): Boolean {
        val automation = ui.automation
        if (Build.VERSION.SDK_INT >= 34) automation.clearCache()
        val root = automation.rootInActiveWindow ?: return false
        if (root.packageName?.toString() != context.packageName) return false
        return nodes(root).any { node ->
            node.isVisibleToUser && listOfNotNull(node.text?.toString(), node.contentDescription?.toString()).any { label ->
                label == homeControlLabel || label.startsWith("$homeControlLabel\n")
            }
        }
    }

    private data class HomeGeometry(val window: Rect, val viewport: Rect, val control: Rect, val clock: Rect) {
        fun json() = JSONObject().put("windowBounds", window.toShortString()).put("homeViewportBounds", viewport.toShortString())
            .put("controlBounds", control.toShortString()).put("clockBounds", clock.toShortString())
    }

    private fun assertHomePosition(right: Boolean, height: Float): HomeGeometry {
        val root = requireNotNull(ui.automation.rootInActiveWindow)
        assertEquals("Home geometry is checked only in our own window", context.packageName, root.packageName?.toString())
        val window = Rect().also(root::getBoundsInScreen)
        val viewport = Rect().also(ui.text("Home screen")::getBoundsInScreen)
        val control = Rect().also(ui.control(homeControlLabel)::getBoundsInScreen)
        val clock = Rect().also(ui.control("Open alarms", contains = true)::getBoundsInScreen)
        val edgeDistance = if (right) control.right - window.right else control.left - window.left
        val expectedTop = viewport.top + (viewport.height() - control.height()) * height
        assertTrue("Interruptions stays at its selected physical edge: $control in $window", abs(edgeDistance) <= 1)
        assertTrue("Interruptions follows its saved height: $control in $viewport at $height", abs(control.top - expectedTop) <= 1f)
        assertTrue("The clock stays horizontally centered: $clock in $window", abs(clock.exactCenterX() - window.exactCenterX()) <= 1f)
        return HomeGeometry(window, viewport, control, clock)
    }

    @Suppress("DEPRECATION")
    private fun checkCompactHome(scenario: ActivityScenario<MainActivity>, report: JSONObject) {
        var originalHeight = 0
        var originalGravity = 0
        lateinit var originalConfiguration: Configuration
        lateinit var originalMetrics: DisplayMetrics
        scenario.onActivity { activity ->
            originalHeight = activity.window.attributes.height
            originalGravity = activity.window.attributes.gravity
            originalConfiguration = Configuration(activity.resources.configuration)
            originalMetrics = DisplayMetrics().also { it.setTo(activity.resources.displayMetrics) }
        }
        try {
            scenario.onActivity { activity ->
                activity.window.attributes = activity.window.attributes.apply {
                    height = (360 * activity.resources.displayMetrics.density).roundToInt()
                    gravity = Gravity.CENTER
                }
                val largeText = Configuration(originalConfiguration).apply { fontScale = 2f }
                activity.resources.updateConfiguration(largeText, originalMetrics)
                activity.window.decorView.dispatchConfigurationChanged(largeText)
            }
            var observedHeightDp = 0f
            ui.await("Own compact 360dp window and 200% text are rendered") {
                scenario.onActivity { activity ->
                    observedHeightDp = activity.window.decorView.height / activity.resources.displayMetrics.density
                }
                abs(observedHeightDp - 360f) < 4f
            }
            ui.automation.waitForIdle(250, 5_000)
            scenario.onActivity { assertEquals(2f, it.resources.configuration.fontScale, .01f) }
            ui.awaitPage("Home")
            val targets = assertCompactTargets()
            assertHomeControl()
            ui.navigate("Apps")
            ui.awaitPage("Apps")
            ui.navigate("Home")
            ui.awaitPage("Home")
            assertCompactTargets()
            assertHomeControl()
            report.put("compactHome", JSONObject().put("requestedWindowHeightDp", 360)
                .put("observedWindowHeightDp", observedHeightDp.toDouble()).put("fontScale", 2)
                .put("targetBounds", targets).put("allAppsAndHomeNavigation", true))
        } finally {
            scenario.onActivity { activity ->
                activity.resources.updateConfiguration(originalConfiguration, originalMetrics)
                activity.window.decorView.dispatchConfigurationChanged(originalConfiguration)
                activity.window.attributes = activity.window.attributes.apply {
                    height = originalHeight
                    gravity = originalGravity
                }
            }
            ui.automation.waitForIdle(250, 5_000)
        }
    }

    private fun assertCompactTargets(): JSONObject {
        showCompactDoNotDisturbWithoutPressing()
        val result = JSONObject()
        val control = ui.control(homeControlLabel)
        val root = requireNotNull(ui.automation.rootInActiveWindow)
        assertEquals("Only our own window is checked", context.packageName, root.packageName?.toString())
        val rootBounds = Rect().also(root::getBoundsInScreen)
        val bounds = Rect().also(control::getBoundsInScreen)
        val minimum = (48 * context.resources.displayMetrics.density).roundToInt()
        assertTrue("Interruptions is fully inside the own window: $bounds in $rootBounds", rootBounds.contains(bounds))
        assertTrue("Interruptions retains at least a 48dp target: $bounds", bounds.width() >= minimum && bounds.height() >= minimum)
        assertTrue("Interruptions is fully visible within its own containers: $bounds", targetFullyVisible(control))
        result.put("Focus switch", JSONObject().put("bounds", bounds.toShortString()).put("minimumTargetPx", minimum))
        return result
    }

    private fun showCompactDoNotDisturbWithoutPressing() {
        val deadline = SystemClock.uptimeMillis() + 10_000
        var forward = true
        while (SystemClock.uptimeMillis() < deadline) {
            if (hasHomeDoNotDisturbControl()) {
                val control = ui.control(homeControlLabel)
                if (targetFullyVisible(control)) return
                if (control.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.id)) {
                    ui.automation.waitForIdle(250, 5_000)
                    if (targetFullyVisible(ui.control(homeControlLabel))) return
                }
            }
            val automation = ui.automation
            if (Build.VERSION.SDK_INT >= 34) automation.clearCache()
            val root = requireNotNull(automation.rootInActiveWindow)
            assertEquals("Only our own list may scroll", context.packageName, root.packageName?.toString())
            val action = if (forward) AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.id
                else AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.id
            val scrollable = nodes(root).firstOrNull { node ->
                node.isVisibleToUser && node.actionList.any { it.id == action }
            }
            if (scrollable?.performAction(action) == true) automation.waitForIdle(250, 5_000)
            else { forward = !forward; SystemClock.sleep(100) }
        }
        throw AssertionError("Interruptions must fit fully inside the compact list without activating its control")
    }

    private fun targetFullyVisible(control: AccessibilityNodeInfo): Boolean {
        if (!control.isVisibleToUser || !control.isEnabled) return false
        val bounds = Rect().also(control::getBoundsInScreen)
        val minimum = (48 * context.resources.displayMetrics.density).roundToInt()
        if (bounds.width() < minimum || bounds.height() < minimum) return false
        var parent: AccessibilityNodeInfo? = control
        repeat(10) {
            val ancestor = parent ?: return true
            val clip = Rect().also(ancestor::getBoundsInScreen)
            if (!clip.isEmpty && !clip.contains(bounds)) return false
            parent = ancestor.parent
        }
        return true
    }

    private fun nodes(node: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
        yield(node)
        for (index in 0 until node.childCount) node.getChild(index)?.let { yieldAll(nodes(it)) }
    }

    private data class DeviceSoundState(
        val accessGranted: Boolean,
        val interruptionFilter: Int,
        val volumeLevels: Map<String, Int>,
        val ringerMode: Int,
    ) {
        fun json() = JSONObject().put("policyAccessGranted", accessGranted).put("interruptionFilter", interruptionFilter)
            .put("volumeLevels", JSONObject(volumeLevels)).put("ringerMode", ringerMode)
    }

    private fun deviceSoundState() = DeviceSoundState(
        notifications.isNotificationPolicyAccessGranted, notifications.currentInterruptionFilter,
        mapOf("ring" to AudioManager.STREAM_RING, "notification" to AudioManager.STREAM_NOTIFICATION,
            "media" to AudioManager.STREAM_MUSIC, "alarm" to AudioManager.STREAM_ALARM, "system" to AudioManager.STREAM_SYSTEM)
            .mapValues { audio.getStreamVolume(it.value) }, audio.ringerMode,
    )

    private val homeControlLabel: String
        get() = "Focus switch"

    private fun assertSoundUnchanged(expected: DeviceSoundState, operation: String) {
        assertEquals("$operation must not change device audio, DND or policy access", expected, deviceSoundState())
    }

    private fun capabilityProbe(): JSONObject {
        val intents = listOf(
            "policyAccess" to Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS),
            "legacyPriorityExceptions" to Intent(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS),
            "managedRuleExceptions" to Intent(Settings.ACTION_AUTOMATIC_ZEN_RULE_SETTINGS)
                .putExtra(Settings.EXTRA_AUTOMATIC_ZEN_RULE_ID, "capability-probe-only"),
        )
        val handlers = JSONObject()
        intents.forEach { (name, intent) ->
            val info = context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo
            handlers.put(name, JSONObject().put("action", intent.action)
                .put("resolvedForThisApp", info != null)
                .put("activity", info?.let { "${it.packageName}/${it.name}" } ?: JSONObject.NULL)
                .put("screenOpened", false))
        }
        val result = JSONObject().put("capturedAtMillis", System.currentTimeMillis())
            .put("model", Build.MODEL).put("sdk", Build.VERSION.SDK_INT)
            .put("targetSdk", context.applicationInfo.targetSdkVersion).put("package", context.packageName)
            .put("managedModesApi35Plus", Build.VERSION.SDK_INT >= 35)
            .put("nativeModesUserManaged", Build.VERSION.SDK_INT >= 35 && notifications.areAutomaticZenRulesUserManaged())
            .put("nativeIntentHandlers", handlers)
            .put("probeScope", "Read-only API/handler capability; no permission request, native settings launch, rule creation, or DND/caller/channel change")
        if (notifications.isNotificationPolicyAccessGranted) {
            try {
                val rules = notifications.automaticZenRules
                result.put("readableOwnedRuleCount", rules.size)
                if (Build.VERSION.SDK_INT >= 35) {
                    result.put("ownedRuleStates", JSONArray(rules.keys.map(notifications::getAutomaticZenRuleState)))
                }
            } catch (error: SecurityException) {
                result.put("ownedRuleReadError", error.javaClass.simpleName)
            }
        } else result.put("ownedRulesRead", false)
        return result
    }

    private fun writeProbe(report: JSONObject) {
        val supplied = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        val directory = if (supplied != null) File(supplied, "quiet-mode") else
            requireNotNull(context.getExternalFilesDir("quiet-mode"))
        assertTrue("Quiet capability output is writable", directory.isDirectory || directory.mkdirs())
        val file = File(directory, "capabilities.json")
        file.writeText(report.toString(2))
        instrumentation.sendStatus(0, Bundle().apply { putString("quiet_mode_capabilities", file.absolutePath) })
    }
}
