/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.content.ComponentName
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Rect
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inspector.WindowInspector
import android.widget.TimePicker
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.compose.ui.window.DialogWindowProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.blackwhite.phone.data.SettingsStore
import dev.blackwhite.phone.domain.AppRule
import dev.blackwhite.phone.domain.AppTarget
import dev.blackwhite.phone.domain.Appearance
import dev.blackwhite.phone.domain.LauncherSettings
import dev.blackwhite.phone.domain.HomeAction
import dev.blackwhite.phone.domain.SwipeDirection
import dev.blackwhite.phone.platform.AppCatalog
import dev.blackwhite.phone.platform.FocusPermissions
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LauncherFlowsTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val store get() = SettingsStore.get(instrumentation.targetContext)
    private val ui = LauncherTestUi()
    private val fixturePackage = "dev.blackwhite.phone.fixture"

    @Test fun searchFavoritesAndDuplicateIdentitySurviveRecreation() = withFixture { scenario, targets, _ ->
        ui.navigate("Apps")
        ui.setText("Search apps or web", "  fOcUs Qa TaRgEt  ")
        targets.forEach { ui.text("${it.label}: ${it.componentString}") }
        ui.setText("Search apps or web", "__no_fixture_match__")
        assertFalse("Unmatched drawer searches stay quiet", ui.hasText("No apps match “__no_fixture_match__”."))
        ui.setText("Search apps or web", fixturePackage.uppercase())
        assertFalse("Ordinary All apps hides favorite editing", ui.hasText("Add favorite"))
        assertFalse("Ordinary All apps hides app-rule controls", ui.hasText("App controls"))
        val launchRow = ui.control("${targets[0].label}: ${targets[0].componentString}")
        assertEquals("Ordinary app rows expose launching as their primary action", "Open app",
            launchRow.actionList.firstOrNull { it.id == AccessibilityNodeInfo.ACTION_CLICK }?.label?.toString())
        ui.click("Settings")
        ui.awaitPage("Settings")
        ui.click("Apps")
        ui.awaitPage("Apps")
        assertEquals("Returning from Settings preserves the app search", fixturePackage.uppercase(),
            ui.text(fixturePackage.uppercase()).text?.toString())
        ui.navigate("Home")
        ui.navigate("Apps")
        ui.setText("Search apps or web", fixturePackage)
        ui.openAppOptions(targets[0])
        listOf("App info", "Uninstall").forEach { label ->
            val action = ui.control("$label: ${targets[0].label}: ${targets[0].componentString}")
            assertTrue("App options expose $label for the selected target", action.isEnabled && action.isClickable)
        }
        ui.click("Add favorite")
        ui.await("First target is saved") { store.state.value.favorites == setOf(targets[0].componentString) }
        ui.openAppOptions(targets[1])
        ui.click("Add favorite")
        val chosen = targets.take(2).map { it.componentString }.toSet()
        ui.await("Distinct duplicate targets are saved") { store.state.value.favorites == chosen }
        ui.navigate("Home")
        assertFalse("Home keeps Detox in Settings", ui.hasText("Detox"))
        assertFalse("The removed Progress route stays absent", ui.hasText("Progress"))
        assertFalse("Home hides rule-editing controls", ui.hasText("App controls"))
        assertFalse("Home has no Edit control", ui.hasText("Edit"))
        assertFalse("Home has no overflow menu", ui.hasText("More"))
        assertFalse("Home keeps Settings in All apps", ui.hasText("Settings"))
        ui.navigate("Home settings")
        ui.click("Favorites")
        ui.text("Favorites")
        ui.click("Back")
        ui.awaitPage("Home settings")
        ui.navigate("Home")
        ui.awaitPage("Home")
        assertEquals("Leaving the editor keeps both selected apps", chosen, store.state.value.favorites)
        targets.take(2).forEach { ui.text("${it.label}: ${it.componentString}") }
        ui.capture(scenario, "flows-duplicate-favorites", Appearance.DARK)
        scenario.recreate()
        targets.take(2).forEach { ui.text("${it.label}: ${it.componentString}") }
        assertEquals(chosen, store.state.value.favorites)
        ui.navigate("Apps")
        ui.setText("Search apps or web", fixturePackage)
        ui.openAppOptions(targets[0])
        ui.click("Remove favorite")
        ui.await("Only the chosen target is removed") { store.state.value.favorites == setOf(targets[1].componentString) }
        captureQuietHome(scenario)
    }

    @Test fun appControlsShowTheNameAndAllowSearchingOtherApps() = withFixture(captureFailure = false) { scenario, targets, _ ->
        ui.navigate("Detox")
        ui.setText("Search apps", "__no_fixture_match__")
        ui.navigate("Apps")
        ui.setText("Search apps or web", fixturePackage)
        ui.openAppOptions(targets[0])
        ui.click("App controls")
        ui.awaitPage("Detox")
        ui.text("${targets[0].label}: ${targets[0].componentString}")
        assertEquals(targets[0].label, ui.control("Search apps").text?.toString())
        assertFalse("Aliases share one package-level control row",
            ui.hasText("${targets[1].label}: ${targets[1].componentString}"))

        scenario.recreate()
        ui.awaitPage("Detox")
        ui.text("${targets[0].label}: ${targets[0].componentString}")
        assertEquals(targets[0].label, ui.control("Search apps").text?.toString())
        ui.setText("Search apps", "")
        val other = runBlocking { AppCatalog(instrumentation.targetContext).load() }.first { it.packageName != fixturePackage }
        ui.setText("Search apps", other.packageName)
        ui.text("${other.label}: ${other.componentString}")
    }

    @Test fun swipeAppsCanBeChosenCancelledAndStillRequireTheOpeningPause() = withFixture(captureFailure = false) { scenario, targets, _ ->
        ui.navigate("Home settings")
        val before = store.state.value
        ui.click("Swipe left")
        ui.click("Open app")
        ui.text("Swipe left · Open app")
        ui.click("Back")
        ui.awaitPage("Home settings")
        assertEquals("Cancelling the app picker leaves every mapping unchanged", before, store.state.value)

        SwipeDirection.entries.forEachIndexed { index, direction ->
            val target = targets[index % targets.size]
            ui.click(direction.label)
            ui.click("Open app")
            ui.setText("Search apps", fixturePackage)
            ui.click("${target.label}: ${target.componentString}")
            ui.awaitPage("Home settings")
            ui.await("The exact swipe target is saved") {
                store.state.value.homeAction(direction) == HomeAction.APP &&
                    store.state.value.swipeApps[direction] == target.componentString
            }
        }
        scenario.recreate()
        ui.awaitPage("Home settings")
        assertTrue(runBlocking { store.update { it.copy(rules = it.rules + (fixturePackage to AppRule(0, 5))) } })
        ui.navigate("Home")
        SwipeDirection.entries.forEach { direction ->
            val target = targets.first { it.componentString == store.state.value.swipeApps[direction] }
            ui.homeAction("${direction.label}: Open ${target.label}")
            ui.text("Opening pause")
            assertFalse("Swipe apps use the ordinary opening-pause gate", ui.control("Open app").isEnabled)
            ui.click("Cancel opening")
            ui.awaitPage("Home")
        }
    }

    @Test fun appAndOvernightScheduleEditorsRejectInvalidInput() = withFixture(captureFailure = false) { scenario, targets, _ ->
        assumeTrue("Daily limits require enabled enforcement and Usage access",
            FocusPermissions(instrumentation.targetContext).snapshot().canEnforceDailyLimits(store.state.value.focusConsent))
        assertTrue(runBlocking { store.update { it.copy(rules = it.rules - fixturePackage) } })
        ui.navigate("Detox")
        ui.setText("Search apps", fixturePackage)
        val rulesBefore = store.state.value.rules
        val dailyCell = "Daily limit for ${targets[0].label}"
        val pauseCell = "Opening pause for ${targets[0].label}"
        ui.click(dailyCell)
        ui.setText("Daily limit (minutes)", "0")
        ui.click("Save")
        ui.text("Enter a whole number from 1 to 1440 minutes.")
        assertNull("An invalid form must not create a rule", store.state.value.rules[fixturePackage])
        assertEquals("An invalid form preserves the other app controls", rulesBefore, store.state.value.rules)
        ui.setText("Daily limit (minutes)", "2")
        ui.click("Save")
        ui.await("The daily-limit cell saves only its own value") { store.state.value.rules[fixturePackage] == AppRule(2, 0) }
        ui.click(pauseCell)
        ui.click("5 sec")
        ui.await("The pause cell preserves the daily limit") {
            store.state.value.rules[fixturePackage] == AppRule(2, 5)
        }
        ui.click(dailyCell)
        ui.click("Off")
        ui.await("Disabling the daily limit keeps the opening pause") { store.state.value.rules[fixturePackage] == AppRule(0, 5) }
        ui.click(pauseCell)
        ui.click("Off")
        ui.await("Disabling both cells removes the unused rule") { fixturePackage !in store.state.value.rules }
        assertEquals("Removing controls preserves the other app rules", rulesBefore, store.state.value.rules)
        ui.navigate("Detox")
        assertFalse("Schedules have moved out of Detox", ui.hasText("Schedules"))
        ui.navigate("Settings")
        ui.expandGroup("More")
        val existingScheduleIds = store.state.value.schedules.map { it.id }.toSet()
        ui.expandGroup("Schedules")
        ui.click("Create schedule")
        ui.setText("Schedule name", "UI smoke overnight")
        listOf("Tue", "Wed", "Thu", "Fri").forEach { ui.click(it) }
        assertTrue(ui.control("Mon").isChecked)
        assertFalse(ui.control("Tue").isChecked)
        setScheduleTime(scenario, "Start time", 23, 0)
        setScheduleTime(scenario, "End time", 23, 0)
        ui.click("Apps · 0 selected")
        ui.setText("Search apps", fixturePackage)
        ui.click("Focus QA target", contains = true)
        ui.click("Save schedule")
        ui.text("Choose different start and end times.")
        assertEquals(existingScheduleIds, store.state.value.schedules.map { it.id }.toSet())
        setScheduleTime(scenario, "End time", 7, 0)
        ui.click("Save schedule")
        ui.await("Overnight schedule is saved") { store.state.value.schedules.any { it.id !in existingScheduleIds } }
        ui.awaitPage("Settings")
        val schedule = store.state.value.schedules.single { it.id !in existingScheduleIds }
        assertEquals("UI smoke overnight", schedule.name)
        assertEquals(setOf(1), schedule.weekdays)
        assertEquals(setOf(fixturePackage), schedule.packages)
        assertEquals(23 * 60, schedule.startMinute)
        assertEquals(7 * 60, schedule.endMinute)
    }

    @Suppress("DEPRECATION")
    @Test fun compactPagesAndOpeningPauseRequireAnExplicitChoice() = withFixture(captureFailure = false) { scenario, targets, _ ->
        ui.navigate("Apps")
        ui.setText("Search apps or web", fixturePackage)
        ui.openAppOptions(targets[0])
        ui.click("Add favorite")
        ui.navigate("Home")
        var originalWidth = 0
        var originalGravity = 0
        lateinit var originalConfiguration: Configuration
        lateinit var originalMetrics: DisplayMetrics
        scenario.onActivity { activity ->
            originalWidth = activity.window.attributes.width
            originalGravity = activity.window.attributes.gravity
            originalConfiguration = Configuration(activity.resources.configuration)
            originalMetrics = DisplayMetrics().also { it.setTo(activity.resources.displayMetrics) }
        }
        try {
            scenario.onActivity { activity ->
                activity.window.attributes = activity.window.attributes.apply {
                    width = (360 * activity.resources.displayMetrics.density).roundToInt()
                    gravity = Gravity.CENTER
                }
                val largeText = Configuration(originalConfiguration).apply { fontScale = 2f }
                activity.resources.updateConfiguration(largeText, originalMetrics)
                activity.window.decorView.dispatchConfigurationChanged(largeText)
            }
            ui.await("Compact Activity width") {
                var compact = false
                scenario.onActivity { compact = abs(it.window.decorView.width / it.resources.displayMetrics.density - 360f) < 4 }
                compact
            }
            for (page in listOf("Home", "Apps", "Detox", "Settings")) {
                ui.navigate(page)
                if (page == "Apps") ui.setText("Search apps or web", fixturePackage)
                scenario.onActivity { assertEquals(2f, it.resources.configuration.fontScale, .01f) }
            }
            scenario.onActivity {
                it.resources.updateConfiguration(originalConfiguration, originalMetrics)
                it.window.decorView.dispatchConfigurationChanged(originalConfiguration)
            }
            assertTrue(runBlocking { store.update { it.copy(rules = it.rules +
                (fixturePackage to AppRule(pauseSeconds = 5))) } })
            ui.navigate("Home")
            ui.click("Focus QA target")
            ui.text("Opening pause")
            assertFalse(ui.control("Open app").isEnabled)
            val initialProgress = ui.text("Opening pause remaining")
            val initialRange = requireNotNull(initialProgress.rangeInfo) { "The named progress node exposes its range" }
            assertEquals(0f, initialRange.min, 0f)
            assertEquals(1f, initialRange.max, 0f)
            assertTrue("The pause starts with time remaining", initialRange.current > 0f && initialRange.current <= 1f)
            assertTrue("The time left is accessible",
                AccessibilityNodeInfoCompat.wrap(initialProgress).stateDescription?.toString()?.matches(Regex("[1-5] sec left")) == true)
            ui.await("The progress empties while Open stays disabled") {
                val current = ui.text("Opening pause remaining").rangeInfo?.current
                current != null && current > 0f && current < initialRange.current && !ui.control("Open app").isEnabled
            }
            assertTrue("Only this opening can be cancelled", ui.control("Cancel opening").isEnabled)
            var generation = 0
            scenario.onActivity {
                generation = it.homeRequests.value
                it.startActivity(Intent(it, MainActivity::class.java).setAction(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP))
            }
            ui.await("Explicit Home intent was handled") {
                var handled = false
                scenario.onActivity { handled = it.homeRequests.value > generation }
                handled
            }
            SystemClock.sleep(5_500)
            assertEquals(instrumentation.targetContext.packageName, ui.automation.rootInActiveWindow?.packageName?.toString())
            ui.awaitPage("Home")
            assertFalse("A system Home request aborts the pending handoff", ui.hasText("Opening pause"))
            ui.click("Focus QA target")
            ui.text("Open app")
            ui.await("The countdown enables only the explicit Open action") { ui.control("Open app").isEnabled }
            val completedProgress = ui.text("Opening pause remaining")
            assertEquals("The completed bar is empty", 0f, requireNotNull(completedProgress.rangeInfo).current, 0f)
            assertEquals("The countdown announces completion", "Ready",
                AccessibilityNodeInfoCompat.wrap(completedProgress).stateDescription?.toString())
            assertEquals("Countdown must never auto-open", instrumentation.targetContext.packageName,
                ui.automation.rootInActiveWindow?.packageName?.toString())
            ui.click("Open app")
            ui.text("FOCUS QA TARGET", packageName = fixturePackage)
            ui.click("Finish fixture", packageName = fixturePackage)
            ui.await("Return from fixture") { ui.automation.rootInActiveWindow?.packageName?.toString() == instrumentation.targetContext.packageName }
        } finally {
            scenario.onActivity {
                it.resources.updateConfiguration(originalConfiguration, originalMetrics)
                it.window.decorView.dispatchConfigurationChanged(originalConfiguration)
                it.window.attributes = it.window.attributes.apply { width = originalWidth; gravity = originalGravity }
            }
        }
    }

    @Test fun cancellingOpeningPreservesPauseAndRequiresFreshDelay() = withFixture(captureFailure = false) { scenario, targets, _ ->
        val target = targets.first()
        val ownPackage = instrumentation.targetContext.packageName
        val rule = AppRule(pauseSeconds = 5)
        assertTrue(runBlocking { store.update { it.copy(favorites = setOf(target.componentString),
            rules = it.rules + (fixturePackage to rule)) } })
        ui.navigate("Home")

        fun beginOpening(): Long {
            ui.await("The Home Activity window has regained real focus") {
                var focused = false
                scenario.onActivity { focused = it.window.decorView.hasWindowFocus() }
                focused && ui.isPage("Home")
            }
            val started = SystemClock.elapsedRealtime()
            ui.click(target.label, useTouch = true)
            ui.text("Opening pause")
            assertFalse("Every attempt starts with a complete pause", ui.control("Open app").isEnabled)
            return started
        }
        fun assertCancelled() {
            ui.await("The pending opening is dismissed") { !ui.hasText("Opening pause") }
            ui.awaitPage("Home")
            assertEquals("Cancelling an opening preserves its configured pause", rule, store.state.value.rules[fixturePackage])
            assertEquals("Cancelling cannot open the target", ownPackage, ui.automation.rootInActiveWindow?.packageName?.toString())
        }

        val firstStarted = beginOpening()
        SystemClock.sleep(2_750)
        ui.click("Cancel opening")
        assertCancelled()
        beginOpening()
        SystemClock.sleep((firstStarted + 5_250 - SystemClock.elapsedRealtime()).coerceAtLeast(0))
        assertFalse("A retry cannot reuse the cancelled attempt's elapsed time", ui.control("Open app").isEnabled)
        assertEquals("Back is sent only to our pending-opening dialog", ownPackage,
            ui.automation.rootInActiveWindow?.packageName?.toString())
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        assertCancelled()

        beginOpening()
        val heading = Rect().also(ui.text("Opening pause")::getBoundsInScreen)
        val root = requireNotNull(ui.automation.rootInActiveWindow)
        assertEquals("Outside-panel input stays inside our own dialog window", ownPackage, root.packageName?.toString())
        val windowBounds = Rect().also(root::getBoundsInScreen)
        val outsideY = heading.top - 32 * instrumentation.targetContext.resources.displayMetrics.density
        assertTrue("The outside-panel touch is inside the owned window", outsideY > windowBounds.top && outsideY < heading.top)
        val downTime = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action,
                windowBounds.exactCenterX(), outsideY, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
            try { assertTrue(ui.automation.injectInputEvent(event, true)) } finally { event.recycle() }
        }
        assertCancelled()

        beginOpening()
        val open = Rect().also(ui.control("Open app")::getBoundsInScreen)
        val density = instrumentation.targetContext.resources.displayMetrics.density
        val inset = 16 * density
        assertTrue("The action is wide enough for a complete Back gesture", open.width() - 2 * inset > 72 * density)
        ui.dragInOwnWindow(open.left + inset, open.exactCenterY(), open.right - inset, open.exactCenterY())
        assertCancelled()

        beginOpening()
        ui.click("Close")
        assertCancelled()

        beginOpening()
        var dialog: Window? = null
        var originalFocusableFlag = 0
        val notFocusable = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        try {
            ui.await("The owned pending-opening dialog has real window focus") {
                instrumentation.runOnMainSync {
                    dialog = WindowInspector.getGlobalWindowViews().mapNotNull(::findDialogWindow)
                        .singleOrNull { it.decorView.hasWindowFocus() }
                }
                dialog != null
            }
            instrumentation.runOnMainSync {
                originalFocusableFlag = requireNotNull(dialog).attributes.flags and notFocusable
                requireNotNull(dialog).addFlags(notFocusable)
            }
            assertCancelled()
        } finally {
            instrumentation.runOnMainSync { dialog?.setFlags(originalFocusableFlag, notFocusable) }
        }

        beginOpening()
        scenario.onActivity { it.startActivity(Intent.makeMainActivity(requireNotNull(ComponentName.unflattenFromString(target.componentString)))) }
        ui.text("FOCUS QA TARGET", packageName = fixturePackage)
        ui.click("Finish fixture", packageName = fixturePackage)
        assertCancelled()

        val finalStarted = beginOpening()
        ui.awaitOpeningPauseReady()
        assertTrue("A fresh attempt waits the whole configured pause", SystemClock.elapsedRealtime() - finalStarted >= 5_000)
        assertEquals("Waiting never launches automatically", ownPackage, ui.automation.rootInActiveWindow?.packageName?.toString())
        ui.click("Cancel opening")
        assertCancelled()
        SystemClock.sleep(5_500)
        assertCancelled()
    }

    @Test fun unavailableDailyLimitsDoNotOverrideTheIndependentOpeningPause() = withFixture(captureFailure = false) { _, targets, _ ->
        assertFalse("This regression requires Usage access already off; it never changes permissions",
            FocusPermissions(instrumentation.targetContext).snapshot().usageAccess)
        assertTrue(runBlocking { store.update { it.copy(favorites = setOf(targets.first().componentString),
            rules = it.rules + (fixturePackage to AppRule(dailyLimitMinutes = 1440, pauseSeconds = 5))) } })
        ui.navigate("Home")
        ui.click("Focus QA target")
        ui.text("Opening pause")
        assertFalse("An inactive saved limit does not request a usage override", ui.hasText("Daily allowance unavailable"))
        ui.awaitOpeningPauseReady()
        ui.click("Open app")
        ui.text("FOCUS QA TARGET", packageName = fixturePackage)
        ui.click("Finish fixture", packageName = fixturePackage)
        ui.awaitPage("Home")
        assertFalse("Usage access remains off", FocusPermissions(instrumentation.targetContext).snapshot().usageAccess)
    }

    @Test fun addingAnUnavailableDailyLimitDoesNotRepeatTheCompletedPause() = withFixture(captureFailure = false) { _, targets, _ ->
        assertFalse("This regression requires Usage access already off; it never changes permissions",
            FocusPermissions(instrumentation.targetContext).snapshot().usageAccess)
        assertTrue(runBlocking { store.update { it.copy(favorites = setOf(targets.first().componentString),
            rules = it.rules + (fixturePackage to AppRule(pauseSeconds = 5))) } })
        ui.navigate("Home")
        ui.click("Focus QA target")
        ui.text("Opening pause")
        ui.awaitOpeningPauseReady()
        // A saved daily limit cannot become active without the required access.
        assertTrue(runBlocking { store.update { it.copy(rules = it.rules +
            (fixturePackage to it.rules.getValue(fixturePackage).copy(dailyLimitMinutes = 1440))) } })
        ui.click("Open app")
        ui.text("FOCUS QA TARGET", packageName = fixturePackage)
        ui.click("Finish fixture", packageName = fixturePackage)
        ui.awaitPage("Home")
        assertFalse("Usage access remains off", FocusPermissions(instrumentation.targetContext).snapshot().usageAccess)
    }

    private fun setScheduleTime(scenario: ActivityScenario<MainActivity>, label: String, hour: Int, minute: Int) {
        ui.click(label)
        ui.await("Native $label picker is available") {
            var selected = false
            scenario.onActivity {
                val windows = WindowInspector.getGlobalWindowViews().mapNotNull { window ->
                    findTimePicker(window)?.let { picker -> window to picker }
                }
                assertTrue("Only this app's time picker is open", windows.size <= 1)
                windows.singleOrNull()?.let { (window, picker) ->
                    picker.hour = hour
                    picker.minute = minute
                    assertEquals(hour, picker.hour)
                    assertEquals(minute, picker.minute)
                    selected = window.findViewById<View>(android.R.id.button1)?.performClick() == true
                }
            }
            selected
        }
        ui.automation.waitForIdle(250, 5_000)
    }

    private fun findTimePicker(view: View): TimePicker? {
        if (view is TimePicker) return view
        if (view is ViewGroup) for (index in 0 until view.childCount) {
            findTimePicker(view.getChildAt(index))?.let { return it }
        }
        return null
    }

    private fun findDialogWindow(view: View): Window? {
        if (view is DialogWindowProvider) return view.window
        if (view is ViewGroup) for (index in 0 until view.childCount) {
            findDialogWindow(view.getChildAt(index))?.let { return it }
        }
        return null
    }

    private fun captureQuietHome(scenario: ActivityScenario<MainActivity>) {
        val context = instrumentation.targetContext
        val catalog = AppCatalog(context)
        val apps = runBlocking { catalog.load() }
        val counts = apps.groupingBy { it.label }.eachCount()
        val eligible = apps.filter { it.packageName != fixturePackage && it.packageName != context.packageName &&
            counts[it.label] == 1 }
        val preview = mutableListOf<AppTarget>()
        val intents = listOf(Intent(Intent.ACTION_DIAL), Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
            Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")))
        for (intent in intents) {
            val packageName = context.packageManager.resolveActivity(intent, 0)?.activityInfo?.packageName
            eligible.firstOrNull { it.packageName == packageName && it !in preview }?.let(preview::add)
        }
        for (app in eligible.filter { catalog.isEssential(it.packageName) } + eligible) {
            if (preview.size >= 3) break
            if (preview.none { it.packageName == app.packageName || it.label == app.label }) preview.add(app)
        }
        if (preview.size < 2) return
        assertTrue(runBlocking { store.update { it.copy(favorites = preview.take(3).map { app -> app.componentString }.toSet()) } })
        ui.navigate("Home")
        preview.take(3).forEach { ui.text("${it.label}: ${it.componentString}") }
        ui.capture(scenario, "quiet-home-real-apps", Appearance.DARK)
    }

    private fun withFixture(captureFailure: Boolean = true,
        test: (ActivityScenario<MainActivity>, List<AppTarget>, LauncherSettings) -> Unit) {
        val before = store.state.value
        val targets = runBlocking { AppCatalog(instrumentation.targetContext).load().filter { it.packageName == fixturePackage } }
        assertTrue("Install :test-target:installDebug before running flows", targets.size >= 3)
        try {
            assertTrue(runBlocking { store.update { it.withSetupHandled().copy(onboarded = true, appearance = Appearance.DARK, favorites = emptySet(), hiddenApps = emptySet(),
                rules = it.rules - fixturePackage,
                schedules = it.schedules.map { schedule -> if (fixturePackage in schedule.packages) schedule.copy(enabled = false) else schedule }) } })
            ActivityScenario.launch(MainActivity::class.java).use {
                lateinit var scenarioIntent: Intent
                var initialActivity: MainActivity? = null
                var originalKeepScreenOn = 0
                val keepScreenOn = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                it.onActivity { activity ->
                    scenarioIntent = Intent(activity.intent)
                    initialActivity = activity
                    originalKeepScreenOn = activity.window.attributes.flags and keepScreenOn
                    activity.window.addFlags(keepScreenOn)
                }
                try {
                    ui.awaitPage("Home")
                    test(it, targets, before)
                } catch (failure: Throwable) {
                    if (captureFailure) {
                        try { ui.recordReadinessFailure(it, before.onboarded, store.state.value.onboarded) }
                        catch (diagnosticFailure: Throwable) { failure.addSuppressed(diagnosticFailure) }
                    }
                    throw failure
                } finally {
                    instrumentation.runOnMainSync {
                        initialActivity?.takeIf { activity -> !activity.isDestroyed }?.window
                            ?.setFlags(originalKeepScreenOn, keepScreenOn)
                    }
                    ui.restoreScenarioForClose(it, scenarioIntent)
                }
            }
        } finally {
            assertTrue("Restore original QA settings", runBlocking { store.update { before } })
            assertEquals(before, store.state.value)
        }
    }
}
