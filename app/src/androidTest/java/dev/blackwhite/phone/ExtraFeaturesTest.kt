/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.app.Activity
import android.app.Instrumentation
import android.app.KeyguardManager
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.provider.AlarmClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.blackwhite.phone.data.SettingsStore
import dev.blackwhite.phone.domain.AppRule
import dev.blackwhite.phone.domain.Appearance
import dev.blackwhite.phone.domain.LauncherSettings
import dev.blackwhite.phone.platform.AppCatalog
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeFalse
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExtraFeaturesTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val store get() = SettingsStore.get(context)
    private val ui = LauncherTestUi()
    private val fixturePackage = "dev.blackwhite.phone.fixture"

    @Test fun hidingRestoringAndSwipeSearchPreserveSavedAppsAndPreferences() = withLauncher { scenario, _ ->
        val targets = runBlocking { AppCatalog(context).load().filter { it.packageName == fixturePackage } }
        assertTrue("Install the data-free :test-target fixture before this case", targets.size >= 2)
        val first = targets[0]
        val second = targets[1]
        val favorites = setOf(first.componentString, second.componentString)
        val rule = AppRule(17, 5)
        assertTrue(runBlocking { store.update { it.copy(favorites = favorites, hiddenApps = emptySet(),
            swipeUpSearch = true, rules = it.rules + (fixturePackage to rule)) } })
        ui.await("Both real fixture favorites are displayed") { appButtonCount(first.label) == 2 }

        ui.navigate("Apps")
        ui.setText("Search apps or web", fixturePackage)
        ui.openAppOptions(first)
        ui.click("Hide app")
        ui.await("Only the exact first component is hidden") {
            first.componentString in store.state.value.hiddenApps && second.componentString !in store.state.value.hiddenApps
        }
        assertEquals(favorites, store.state.value.favorites)
        assertEquals(rule, store.state.value.rules[fixturePackage])
        ui.await("The search keeps only the other installed fixture targets") { appButtonCount(first.label) == targets.size - 1 }
        assertFalse("Hidden target is absent from the same-package search", ownText("${first.label}: ${first.componentString}"))
        ui.navigate("Home")
        ui.await("One favorite remains visible without deleting the other") { appButtonCount(first.label) == 1 }
        assertFalse("A hidden favorite is not reported unavailable", ownText("unavailable favorite", true))

        scenario.recreate()
        keepWindowAwake(scenario)
        ui.awaitPage("Home")
        ui.await("Hidden visibility survives recreation") { appButtonCount(first.label) == 1 }
        assertTrue(first.componentString in store.state.value.hiddenApps)
        assertEquals(favorites, store.state.value.favorites)
        assertEquals(rule, store.state.value.rules[fixturePackage])
        ui.navigate("Home settings")
        ui.click("Hidden apps")
        ui.click("${first.label}: ${first.componentString}")
        ui.await("Recovery restores precisely the hidden component") { first.componentString !in store.state.value.hiddenApps }
        ui.click("Back")
        ui.navigate("Home")
        ui.await("The original saved favorite returns") { appButtonCount(first.label) == 2 }
        assertEquals(favorites, store.state.value.favorites)
        assertEquals(rule, store.state.value.rules[fixturePackage])
        ui.capture(scenario, "extras-restored-favorites", Appearance.DARK)

        ui.navigate("Settings")
        ensureOwnText("Dark mode")
        assertTrue("The current appearance is reflected by the switch", ui.control("Dark mode").isChecked)
        assertTrue(runBlocking { store.update { it.copy(swipeUpSearch = false) } })
        scenario.recreate()
        keepWindowAwake(scenario)
        ui.awaitPage("Settings")
        assertFalse("The legacy gesture preference survives without disabling access", store.state.value.swipeUpSearch)
        ui.navigate("Home")
        awaitIme(scenario, false)
        swipeUpInOwnFavorites()
        ui.awaitPage("Apps")
        ui.await("A legacy disabled preference still opens focused search") { ownNodes().any { it.isEditable && it.isFocused } }
        awaitIme(scenario, true)
        ui.capture(scenario, "extras-swipe-search", Appearance.DARK)
        ui.navigate("Home")
        ui.homeAction("Open apps")
        ui.awaitPage("Apps")
        ui.await("The accessible app drawer route focuses the actual search editor") { ownNodes().any { it.isEditable && it.isFocused } }
        awaitIme(scenario, true)
        queueReport("hidden-gesture", JSONObject().put("hiddenFavoriteAndRulePreserved", true)
            .put("hiddenComponentRestored", true).put("appearanceChoicesInline", true)
            .put("legacyDisabledPreferencePreserved", true).put("legacyDisabledPreferenceStillOpensApps", true)
            .put("accessibleOpenAppsWorked", true).put("accessibleOpenAppsOpenedFocusedSearchWithIme", true)
            .put("quietSwitchPressed", false))
    }

    @Test fun returningHomeRestoresClockPositionAfterSearchKeyboardCloses() = withLauncher(captureFailure = false) { scenario, _ ->
        fun imeBottom(): Int {
            var bottom = 0
            scenario.onActivity { activity ->
                bottom = ViewCompat.getRootWindowInsets(activity.window.decorView)?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
            }
            return bottom
        }
        ui.await("Home starts without a keyboard inset") { imeBottom() == 0 }
        val baseline = Rect().also(ui.control("Open alarms", contains = true)::getBoundsInScreen)
        ui.homeAction("Open apps")
        ui.awaitPage("Apps")
        awaitIme(scenario, true)
        ui.await("Search has a positive keyboard inset") { imeBottom() > 0 }
        val back = ui.control("Home")
        assertTrue("The app drawer's own Home action is accepted", back.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        ui.awaitPage("Home")
        awaitIme(scenario, false)
        ui.await("The keyboard inset is cleared") { imeBottom() == 0 }
        val finished = Rect().also(ui.control("Open alarms", contains = true)::getBoundsInScreen)
        queueReport("home-search-ime-return", JSONObject().put("baselineClockBounds", baseline.toShortString())
            .put("finalClockBounds", finished.toShortString()).put("imeBottomPx", imeBottom())
            .put("measurement", "Home clock geometry after the Home landmark and native IME visibility/insets clear; not per-frame animation coverage"))
        assertTrue("The final Home clock must match its original position", abs(finished.top - baseline.top) <= 1 && abs(finished.left - baseline.left) <= 1)
    }

    @Test fun clockUsesThePauseAndPreservesTheAlarmActionWithoutOpeningClock() = withLauncher(captureFailure = false) { scenario, _ ->
        val catalog = AppCatalog(context)
        val apps = runBlocking { catalog.load() }
        val alarm = runBlocking { catalog.nativeShortcuts(apps).alarms }
        if (alarm != null) assumeFalse("An essential recovery package cannot be paused", catalog.isEssential(alarm.target.packageName))
        val observed = CopyOnWriteArrayList<Intent>()
        val canceled = Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
        val guard = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action == AlarmClock.ACTION_SHOW_ALARMS ||
                    (intent.`package` != context.packageName && intent.component?.packageName != context.packageName)) {
                    observed.add(Intent(intent))
                    // Even a regression dropping SHOW_ALARMS must never open the personal Clock app.
                    if (intent.action != AlarmClock.ACTION_SHOW_ALARMS) return canceled
                }
                return null
            }
        }
        val blocking = Instrumentation.ActivityMonitor(IntentFilter(AlarmClock.ACTION_SHOW_ALARMS), canceled, true)
        instrumentation.addMonitor(guard)
        instrumentation.addMonitor(blocking)
        try {
            assertTrue("The actual alarm intent is blocked before any start", blocking.isBlocking)
            if (alarm == null) {
                ui.expectToast("No alarm app is available on this device.") { ui.click("Open alarms", contains = true) }
                assertEquals("No handler means no attempted external launch", 0, blocking.hits)
                assertTrue(observed.isEmpty())
                queueReport("clock-route", JSONObject().put("alarmHandlerAvailable", false)
                    .put("explicitUnavailableToast", true).put("clockActivityOpened", false))
                return@withLauncher
            }
            assertTrue(runBlocking { store.update { it.copy(rules = it.rules +
                (alarm.target.packageName to AppRule(0, 5)), schedules = it.schedules.map { schedule ->
                    if (alarm.target.packageName in schedule.packages) schedule.copy(enabled = false) else schedule
                }) } })
            ui.click("Open alarms", contains = true)
            ui.text("Opening pause")
            assertFalse(ui.control("Open app").isEnabled)
            assertEquals("Opening the pause is not an alarm handoff", 0, blocking.hits)
            assertTrue(observed.isEmpty())
            ui.click("Cancel opening")
            ui.await("Cancelling closes the clock opening") { !ui.hasText("Opening pause") }
            assertEquals("Cancelling never reaches Clock", 0, blocking.hits)
            assertTrue(observed.isEmpty())
            assertEquals("Cancelling preserves the Clock pause", 5, store.state.value.rules[alarm.target.packageName]?.pauseSeconds)
            ui.await("Home regains real window focus after cancelling the clock opening") {
                var focused = false
                scenario.onActivity { focused = it.window.decorView.hasWindowFocus() }
                focused && ui.isPage("Home")
            }
            ui.click("Open alarms", contains = true, useTouch = true)
            ui.text("Opening pause")
            assertFalse("Retrying the clock starts a fresh pause", ui.control("Open app").isEnabled)
            ui.await("The alarm pause becomes ready without auto-opening") { ui.control("Open app").isEnabled }
            ui.awaitOpeningPauseReady()
            assertEquals("Waiting is not an alarm handoff", 0, blocking.hits)
            assertTrue(observed.isEmpty())
            ui.click("Open app")
            ui.await("Only the explicit Open action attempts an alarm handoff") { observed.isNotEmpty() || blocking.hits > 0 }
            assertEquals("There is exactly one attempted alarm intent", 1, observed.size)
            val launched = observed[0]
            assertEquals("Keep the original SHOW_ALARMS action through the pause", AlarmClock.ACTION_SHOW_ALARMS, launched.action)
            assertEquals("Keep the resolved alarm package", alarm.target.packageName, launched.`package`)
            assertEquals("Keep the resolved native alarm component", alarm.intent.component, launched.component)
            assertEquals("The matching public monitor blocked the one handoff", 1, blocking.hits)
            assertEquals("No wrong-action fallback reached Clock", 0, guard.hits)
            assertEquals("The blocked handoff leaves our own window foreground", context.packageName,
                ui.automation.rootInActiveWindow?.packageName?.toString())
            queueReport("clock-route", JSONObject().put("alarmHandlerAvailable", true)
                .put("cancelledHandoffs", 0).put("readyHandoffs", 0).put("explicitOpenHandoffs", blocking.hits)
                .put("action", launched.action).put("package", launched.`package`)
                .put("nativeActionAndComponentPreserved", true).put("clockActivityOpened", false))
        } finally {
            instrumentation.removeMonitor(blocking)
            instrumentation.removeMonitor(guard)
        }
    }

    private val heldWindows = mutableMapOf<MainActivity, Int>()
    private val reports = mutableMapOf<String, JSONObject>()

    private fun keepWindowAwake(scenario: ActivityScenario<MainActivity>) {
        scenario.onActivity { activity ->
            val flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            if (activity !in heldWindows) heldWindows[activity] = activity.window.attributes.flags and flag
            activity.window.addFlags(flag)
        }
    }

    private fun withLauncher(captureFailure: Boolean = true, test: (ActivityScenario<MainActivity>, LauncherSettings) -> Unit) {
        val before = store.state.value
        var failure: Throwable? = null
        var restored = false
        try {
            assertTrue(runBlocking { store.update { it.withSetupHandled().copy(onboarded = true, appearance = Appearance.DARK,
                favorites = emptySet(), hiddenApps = emptySet(), showInterruptionsOnHome = true, swipeUpSearch = true) } })
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var originalIntent: Intent
                scenario.onActivity { originalIntent = Intent(it.intent) }
                keepWindowAwake(scenario)
                var scenarioFailure: Throwable? = null
                try {
                    ui.awaitPage("Home")
                    test(scenario, before)
                } catch (error: Throwable) {
                    scenarioFailure = error
                    if (captureFailure) {
                        try { ui.recordReadinessFailure(scenario, before.onboarded, store.state.value.onboarded) }
                        catch (diagnosticError: Throwable) { error.addSuppressed(diagnosticError) }
                    }
                    throw error
                } finally {
                    try {
                        instrumentation.runOnMainSync {
                            val flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                            heldWindows.forEach { (activity, original) ->
                                if (!activity.isDestroyed) activity.window.setFlags(original, flag)
                            }
                        }
                        ui.restoreScenarioForClose(scenario, originalIntent)
                    } catch (cleanupError: Throwable) {
                        if (scenarioFailure != null) scenarioFailure.addSuppressed(cleanupError) else throw cleanupError
                    }
                }
            }
        } catch (error: Throwable) { failure = error }
        finally {
            try {
                assertTrue("Restore original QA selections", runBlocking { store.update { before } })
                assertEquals(before, store.state.value)
                restored = true
            } catch (restoreError: Throwable) {
                if (failure != null) failure.addSuppressed(restoreError) else failure = restoreError
            }
            heldWindows.clear()
            reports.forEach { (name, report) ->
                try { writeReport(name, report.put("settingsRestored", restored).put("passed", failure == null)) }
                catch (outputError: Throwable) {
                    if (failure != null) failure.addSuppressed(outputError) else failure = outputError
                }
            }
            reports.clear()
        }
        failure?.let { throw it }
    }

    private fun ownNodes(): List<AccessibilityNodeInfo> {
        val automation = ui.automation
        if (Build.VERSION.SDK_INT >= 34) automation.clearCache()
        val root = automation.rootInActiveWindow ?: return emptyList()
        if (root.packageName?.toString() != context.packageName) return emptyList()
        fun descendants(node: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
            yield(node)
            for (index in 0 until node.childCount) node.getChild(index)?.let { yieldAll(descendants(it)) }
        }
        return descendants(root).filter { it.isVisibleToUser }.toList()
    }

    private fun ownText(value: String, contains: Boolean = false): Boolean = ownNodes().any { node ->
        listOfNotNull(node.text?.toString(), node.contentDescription?.toString()).any {
            if (contains) it.contains(value) else it == value
        }
    }

    private fun appButtonCount(label: String): Int = ownNodes().count { node ->
        node.isClickable && node.className?.toString() == "android.widget.Button" &&
            node.contentDescription?.toString()?.startsWith("$label: ") == true
    }

    private fun ensureOwnText(value: String, contains: Boolean = false) {
        val deadline = SystemClock.uptimeMillis() + 10_000
        var forward = true
        while (SystemClock.uptimeMillis() < deadline) {
            if (ownText(value, contains)) return
            val action = if (forward) AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.id
                else AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.id
            val scrollable = ownNodes().firstOrNull { node -> node.actionList.any { it.id == action } }
            if (scrollable?.performAction(action) == true) ui.automation.waitForIdle(250, 5_000)
            else { forward = !forward; SystemClock.sleep(100) }
        }
        throw AssertionError("Own visible text is unreachable: $value")
    }

    private fun awaitIme(scenario: ActivityScenario<MainActivity>, expected: Boolean) = ui.await("Own IME visible=$expected") {
        var visible = !expected
        scenario.onActivity { visible = ViewCompat.getRootWindowInsets(it.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime()) == true }
        visible == expected
    }

    private fun swipeUpInOwnFavorites() {
        assertFalse("The test cannot inject input through a locked device", context.getSystemService(KeyguardManager::class.java).isDeviceLocked)
        assertTrue("The display must already be interactive", context.getSystemService(PowerManager::class.java).isInteractive)
        val root = requireNotNull(ui.automation.rootInActiveWindow)
        assertEquals(context.packageName, root.packageName?.toString())
        val bounds = Rect().also(root::getBoundsInScreen)
        val clock = Rect().also(ui.control("Open alarms", contains = true)::getBoundsInScreen)
        val density = context.resources.displayMetrics.density
        val x = bounds.exactCenterX()
        val startY = bounds.bottom - 48 * density
        val endY = clock.bottom + 16 * density
        assertTrue("The owned favorites area must allow a deliberate upward swipe", startY - endY >= 96 * density)
        assertTrue(bounds.contains(x.toInt(), startY.toInt()) && bounds.contains(x.toInt(), endY.toInt()))
        val downTime = SystemClock.uptimeMillis()
        var released = false
        fun inject(action: Int, y: Float) {
            assertEquals("Input stays in our own window", context.packageName, ui.automation.rootInActiveWindow?.packageName?.toString())
            val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
            try { assertTrue("The native input event is accepted", ui.automation.injectInputEvent(event, true)) }
            finally { event.recycle() }
        }
        inject(MotionEvent.ACTION_DOWN, startY)
        try {
            for (step in 1..12) {
                SystemClock.sleep(16)
                inject(MotionEvent.ACTION_MOVE, startY + (endY - startY) * step / 12)
            }
            inject(MotionEvent.ACTION_UP, endY)
            released = true
        } finally {
            if (!released) {
                val cancel = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL, x, endY, 0)
                    .apply { source = InputDevice.SOURCE_TOUCHSCREEN }
                try { ui.automation.injectInputEvent(cancel, true) } finally { cancel.recycle() }
            }
        }
    }

    private fun queueReport(name: String, report: JSONObject) { reports[name] = report }

    private fun writeReport(name: String, report: JSONObject) {
        val supplied = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        val directory = if (supplied != null) File(supplied, "extras") else requireNotNull(context.getExternalFilesDir("extras"))
        assertTrue(directory.isDirectory || directory.mkdirs())
        report.put("sdk", Build.VERSION.SDK_INT).put("package", context.packageName).put("capturedAtMillis", System.currentTimeMillis())
        val file = File(directory, "$name.json").apply { writeText(report.toString(2)) }
        instrumentation.sendStatus(0, Bundle().apply { putString("extra_features_$name", file.absolutePath) })
    }
}
