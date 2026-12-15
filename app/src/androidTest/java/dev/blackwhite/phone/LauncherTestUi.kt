/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.app.UiAutomation
import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import dev.blackwhite.phone.domain.Appearance
import dev.blackwhite.phone.domain.AppTarget
import dev.blackwhite.phone.domain.LauncherSettings
import dev.blackwhite.phone.domain.OnboardingGoal
import dev.blackwhite.phone.domain.SetupPermission
import dev.blackwhite.phone.platform.FocusPermissions
import dev.blackwhite.phone.platform.QuietController
import kotlinx.coroutines.runBlocking
import java.io.File
import org.json.JSONObject
import org.json.JSONArray
import org.junit.Assert.*

internal class LauncherTestUi {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    val automation get() = requireNotNull(instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES))
    private val ownPackage get() = instrumentation.targetContext.packageName
    private val pageNames = listOf("Home", "Apps", "Settings", "Home settings", "Permissions", "Detox")

    fun text(value: String, contains: Boolean = false, packageName: String = ownPackage): AccessibilityNodeInfo {
        var found: AccessibilityNodeInfo? = null
        await("Visible text '$value' in $packageName") {
            found = find(value, contains, packageName)?.takeIf { it.isVisibleToUser }
            found != null
        }
        return found!!
    }

    fun control(value: String, contains: Boolean = false): AccessibilityNodeInfo {
        var found: AccessibilityNodeInfo? = null
        var forward = true
        await("Control '$value'") {
            found = find(value, contains, ownPackage)?.let { label ->
                generateSequence(label) { it.parent }.take(6).firstOrNull {
                    it.isVisibleToUser && (it.isClickable || it.isCheckable)
                }
            }
            if (found == null) {
                val direction = if (forward) AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.id
                    else AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.id
                val scrollable = freshRoot(ownPackage)?.let(::descendants)?.firstOrNull { node ->
                    node.isVisibleToUser && node.isEnabled && node.actionList.any { it.id == direction }
                }
                if (scrollable?.performAction(direction) == true) automation.waitForIdle(250, 5_000)
                else forward = !forward
            }
            found != null
        }
        return found!!
    }

    fun isPage(destination: String): Boolean = currentPage() == destination

    fun awaitPage(destination: String) {
        val context = instrumentation.targetContext
        assertFalse("Unlock the connected phone before running UI checks",
            context.getSystemService(KeyguardManager::class.java).isKeyguardLocked)
        assertTrue("Leave the connected phone's screen on during UI checks",
            context.getSystemService(PowerManager::class.java).isInteractive)
        await("$destination screen is visible") { isPage(destination) }
    }

    fun expandGroup(label: String) {
        if (AccessibilityNodeInfoCompat.wrap(control(label)).stateDescription?.toString() != "Expanded") click(label)
        await("$label is expanded") {
            AccessibilityNodeInfoCompat.wrap(control(label)).stateDescription?.toString() == "Expanded"
        }
    }

    fun hasText(value: String): Boolean = find(value, false, ownPackage) != null

    fun dragInOwnWindow(startX: Float, startY: Float, endX: Float, endY: Float, durationMillis: Long = 360) {
        val context = instrumentation.targetContext
        assertFalse("The test must not inject input through a locked device", context.getSystemService(KeyguardManager::class.java).isDeviceLocked)
        assertTrue("The display must already be interactive", context.getSystemService(PowerManager::class.java).isInteractive)
        val root = requireNotNull(automation.rootInActiveWindow)
        assertEquals("Drag only in the launcher window", ownPackage, root.packageName?.toString())
        val window = Rect().also(root::getBoundsInScreen)
        assertTrue("Both drag endpoints stay inside the owned window",
            window.contains(startX.toInt(), startY.toInt()) && window.contains(endX.toInt(), endY.toInt()))
        val downTime = SystemClock.uptimeMillis()
        var released = false
        fun inject(action: Int, x: Float, y: Float) {
            assertEquals("Input stays in the launcher window", ownPackage, automation.rootInActiveWindow?.packageName?.toString())
            val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0)
                .apply { source = InputDevice.SOURCE_TOUCHSCREEN }
            try { assertTrue("The owned-window input is accepted", automation.injectInputEvent(event, true)) }
            finally { event.recycle() }
        }
        inject(MotionEvent.ACTION_DOWN, startX, startY)
        try {
            for (step in 1..12) {
                SystemClock.sleep(durationMillis / 12)
                inject(MotionEvent.ACTION_MOVE, startX + (endX - startX) * step / 12, startY + (endY - startY) * step / 12)
            }
            inject(MotionEvent.ACTION_UP, endX, endY)
            released = true
        } finally {
            if (!released) {
                val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL, endX, endY, 0)
                    .apply { source = InputDevice.SOURCE_TOUCHSCREEN }
                try { automation.injectInputEvent(event, true) } finally { event.recycle() }
            }
        }
        automation.waitForIdle(250, 5_000)
    }

    fun awaitOpeningPauseReady() {
        await("Opening pause announces Ready") {
            find("Opening pause remaining", false, ownPackage)?.let {
                AccessibilityNodeInfoCompat.wrap(it).stateDescription?.toString() == "Ready"
            } == true
        }
    }

    fun expectToast(value: String, action: () -> Unit) {
        automation.executeAndWaitForEvent({ action() }, { event ->
            event.eventType == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED &&
                event.packageName?.toString() == ownPackage && event.className?.toString() == "android.widget.Toast" &&
                event.text.any { it.toString() == value }
        }, 10_000).recycle()
    }

    fun openAppOptions(target: AppTarget) {
        awaitPage("Apps")
        assertTrue("The exact app exposes its options through long press",
            control("${target.label}: ${target.componentString}").performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK))
        automation.waitForIdle(250, 5_000)
    }

    fun homeAction(label: String) {
        awaitPage("Home")
        await("Home action '$label'") {
            freshRoot(ownPackage)?.let(::descendants)?.filter { it.isVisibleToUser }
                ?.mapNotNull { node -> node.actionList.firstOrNull { it.label?.toString() == label }?.let { node to it } }
                ?.firstOrNull()?.let { (node, action) -> node.performAction(action.id) } == true
        }
        automation.waitForIdle(250, 5_000)
    }

    private fun currentPage(): String? {
        val root = freshRoot(ownPackage) ?: return null
        var current: String? = null
        for (node in descendants(root)) {
            if (!node.isVisibleToUser) continue
            for (page in pageNames) {
                if (node.contentDescription?.toString() == "$page screen") {
                    if (current != null && current != page) return null
                    current = page
                }
            }
        }
        return current
    }

    /** Walk the product's public routes; never open a hidden feature directly. */
    fun navigate(destination: String, useTouch: Boolean = false): Int {
        require(destination in pageNames)
        var transitions = 0
        repeat(8) {
            var current: String? = null
            await("A launcher page is visible") {
                current = currentPage()
                current != null
            }
            if (current == destination) return transitions
            val next = when (current) {
                "Detox" -> if (hasText("Settings")) "Settings" else "Home"
                "Home settings", "Permissions" -> "Settings"
                "Apps" -> if (destination == "Home") "Home" else "Settings"
                "Settings" -> when (destination) {
                    "Detox" -> "Detox"
                    "Home settings" -> "Home settings"
                    "Permissions" -> "Permissions"
                    else -> if (hasText("Apps")) "Apps" else "Home"
                }
                "Home" -> "Apps"
                else -> throw AssertionError("Unknown launcher page: $current")
            }
            if (current == "Home" && next == "Apps") homeAction("Open apps")
            else {
                if (next == "Permissions") expandGroup("More")
                click(if (next == "Home settings") "Home screen" else next, useTouch = useTouch)
            }
            awaitPage(next)
            transitions++
        }
        throw AssertionError("Cannot reach $destination through visible launcher routes")
    }

    fun restoreScenarioForClose(scenario: ActivityScenario<MainActivity>, originalIntent: Intent) {
        val alreadyDestroyed = try { scenario.state == Lifecycle.State.DESTROYED }
            catch (_: NullPointerException) { false }
        if (!alreadyDestroyed) scenario.onActivity { it.intent = Intent(originalIntent) }
        val activities = mutableSetOf<MainActivity>()
        instrumentation.runOnMainSync {
            val monitor = ActivityLifecycleMonitorRegistry.getInstance()
            Stage.values().forEach { stage ->
                activities += monitor.getActivitiesInStage(stage).filterIsInstance<MainActivity>()
                    .filter { it.packageName == ownPackage }
            }
            activities.filterNot { it.isDestroyed }.forEach { it.finish() }
        }
        await("Every QA Activity and the tracked Scenario must really be destroyed") {
            var destroyed = false
            instrumentation.runOnMainSync {
                destroyed = activities.all { it.isDestroyed && it.lifecycle.currentState == Lifecycle.State.DESTROYED }
            }
            destroyed && try { scenario.state == Lifecycle.State.DESTROYED }
                catch (_: NullPointerException) { false }
        }
    }

    fun click(value: String, contains: Boolean = false, packageName: String = ownPackage, useTouch: Boolean = false) {
        val deadline = SystemClock.uptimeMillis() + 10_000
        var forward = true
        while (SystemClock.uptimeMillis() < deadline) {
            val node = find(value, contains, packageName)
            if (node != null) {
                val button = generateSequence(node) { it.parent }.take(6).firstOrNull { candidate ->
                    candidate.isVisibleToUser && candidate.isEnabled && candidate.isClickable &&
                        candidate.actionList.any { it.id == AccessibilityNodeInfo.ACTION_CLICK }
                }
                val clicked = if (button == null) false else if (useTouch) touchOwnControl(button, packageName)
                    else button.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                if (clicked) {
                    automation.waitForIdle(250, 5_000)
                    return
                }
            }
            if (node == null || useTouch) {
                val direction = when {
                    forward -> AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.id
                    else -> AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.id
                }
                val scrollable = freshRoot(packageName)?.let(::descendants)?.firstOrNull { candidate ->
                    candidate.isVisibleToUser && candidate.isEnabled && candidate.actionList.any { it.id == direction }
                }
                if (scrollable?.performAction(direction) == true) automation.waitForIdle(250, 5_000)
                else forward = !forward
            }
            SystemClock.sleep(150)
        }
        throw AssertionError("Could not click '$value' in $packageName")
    }

    private fun touchOwnControl(button: AccessibilityNodeInfo, packageName: String): Boolean {
        if (packageName != ownPackage || !button.refresh() || !button.isVisibleToUser || !button.isEnabled ||
            !button.isClickable) return false
        val root = automation.rootInActiveWindow ?: return false
        if (root.packageName?.toString() != ownPackage || button.packageName?.toString() != ownPackage ||
            root.windowId != button.windowId) return false
        val bounds = Rect().also(button::getBoundsInScreen)
        val rootBounds = Rect().also(root::getBoundsInScreen)
        val minimum = (24 * instrumentation.targetContext.resources.displayMetrics.density).toInt()
        if (bounds.width() < minimum || bounds.height() < minimum || !rootBounds.contains(bounds)) return false
        var parent = button.parent
        repeat(8) {
            val ancestor = parent ?: return@repeat
            val clip = Rect().also(ancestor::getBoundsInScreen)
            if (!clip.isEmpty && !clip.contains(bounds)) return false
            parent = ancestor.parent
        }
        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN,
            bounds.exactCenterX(), bounds.exactCenterY(), 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
        try {
            assertTrue("Own-window touch DOWN is accepted", automation.injectInputEvent(down, true))
            SystemClock.sleep(16)
        } finally {
            down.recycle()
            val up = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP,
                bounds.exactCenterX(), bounds.exactCenterY(), 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
            try {
                assertTrue("Own-window touch UP is accepted", automation.injectInputEvent(up, true))
            } finally { up.recycle() }
        }
        return true
    }

    fun setText(label: String, value: String) {
        var forward = true
        await("Set text '$label'") {
            val nodes = freshRoot(ownPackage)
                ?.let(::descendants)?.filter { it.isVisibleToUser }?.toList().orEmpty()
            val descriptions = nodes.filter { it.contentDescription?.toString() == label }
            val labels = descriptions.ifEmpty { nodes.filter { it.text?.toString() == label } }
            val candidates = labels.mapNotNull { node ->
                generateSequence(node) { it.parent }.take(6).firstOrNull { candidate ->
                    candidate.packageName?.toString() == ownPackage && candidate.isVisibleToUser && candidate.isEditable &&
                        candidate.actionList.any { it.id == AccessibilityNodeInfo.ACTION_SET_TEXT }
                }
            }.distinct()
            assertTrue("Ambiguous editable label '$label'", candidates.size <= 1)
            val field = candidates.singleOrNull()
            if (field != null) {
                field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,
                    Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value) })
            } else {
                val direction = if (forward) AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.id
                    else AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.id
                val scrollable = nodes.firstOrNull { it.isEnabled && it.actionList.any { action -> action.id == direction } }
                if (scrollable?.performAction(direction) == true) automation.waitForIdle(250, 5_000)
                else forward = !forward
                false
            }
        }
        automation.waitForIdle(250, 5_000)
    }

    fun await(description: String, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 10_000
        while (SystemClock.uptimeMillis() < deadline) {
            if (condition()) return
            SystemClock.sleep(100)
        }
        throw AssertionError("Timed out: $description")
    }

    private fun find(value: String, contains: Boolean, packageName: String): AccessibilityNodeInfo? =
        freshRoot(packageName)
            ?.let(::descendants)?.firstOrNull { node ->
                node.isVisibleToUser && listOfNotNull(node.text?.toString(), node.contentDescription?.toString()).any {
                    if (contains) it.contains(value) else it == value
                }
            }

    private fun freshRoot(packageName: String): AccessibilityNodeInfo? {
        val ui = automation
        if (Build.VERSION.SDK_INT >= 34) ui.clearCache()
        val root = ui.rootInActiveWindow
        if (Build.VERSION.SDK_INT < 34) root?.refresh()
        return root?.takeIf { it.packageName?.toString() == packageName }
    }

    private fun descendants(node: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
        yield(node)
        for (index in 0 until node.childCount) node.getChild(index)?.let { yieldAll(descendants(it)) }
    }

    fun recordReadinessFailure(scenario: ActivityScenario<MainActivity>, originalOnboarded: Boolean, onboarded: Boolean) {
        val context = instrumentation.targetContext
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        val root = automation.rootInActiveWindow
        val ownRoot = root?.packageName?.toString() == ownPackage
        val report = JSONObject().put("capturedAtMillis", System.currentTimeMillis())
            .put("interactive", context.getSystemService(PowerManager::class.java).isInteractive)
            .put("keyguardLocked", keyguard.isKeyguardLocked).put("deviceLocked", keyguard.isDeviceLocked)
            .put("deviceSecure", keyguard.isDeviceSecure).put("originalOnboarded", originalOnboarded).put("onboarded", onboarded)
            .put("expectedPackage", ownPackage).put("activeRootPackage", root?.packageName?.toString())
            .put("rootClass", root?.className?.toString()).put("rootWindowId", root?.windowId)
        val bounds = Rect()
        scenario.onActivity { activity ->
            val decor = activity.window.decorView
            val location = IntArray(2).also(decor::getLocationOnScreen)
            bounds.set(location[0], location[1], location[0] + decor.width, location[1] + decor.height)
            report.put("activityResumed", activity.foreground.value).put("windowFlags", activity.window.attributes.flags)
                .put("windowHasFocus", decor.hasWindowFocus()).put("decorShown", decor.isShown)
                .put("decorVisibility", decor.visibility).put("windowBounds", bounds.toShortString())
        }
        if (ownRoot) {
            val nodes = descendants(root!!).toList()
            report.put("nodeCount", nodes.size).put("visibleOwnNodes", JSONArray(nodes.filter { it.isVisibleToUser }.map { node ->
                JSONObject().put("text", node.text?.toString()).put("description", node.contentDescription?.toString())
                    .put("class", node.className?.toString()).put("clickable", node.isClickable)
                    .put("enabled", node.isEnabled).put("editable", node.isEditable).put("focused", node.isFocused)
                    .put("selected", node.isSelected).put("checkable", node.isCheckable).put("checked", node.isChecked)
                    .put("stateDescription", if (Build.VERSION.SDK_INT >= 30) node.stateDescription?.toString() else null)
                    .put("actionIds", JSONArray(node.actionList.map { it.id }))
                    .put("bounds", Rect().also(node::getBoundsInScreen).toShortString())
                    .also { details -> node.parent?.takeIf { it.isVisibleToUser && it.packageName?.toString() == ownPackage }?.let { parent ->
                        details.put("parentText", parent.text?.toString()).put("parentDescription", parent.contentDescription?.toString())
                            .put("parentClass", parent.className?.toString()).put("parentEditable", parent.isEditable)
                            .put("parentEnabled", parent.isEnabled).put("parentSelected", parent.isSelected)
                            .put("parentCheckable", parent.isCheckable).put("parentChecked", parent.isChecked)
                            .put("parentStateDescription", if (Build.VERSION.SDK_INT >= 30) parent.stateDescription?.toString() else null)
                    } }
            }))
        }
        val supplied = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        val directory = if (supplied != null) File(supplied, "launcher-smoke") else
            requireNotNull(context.getExternalFilesDir("launcher-smoke"))
        assertTrue("Readiness diagnostic directory is writable", directory.isDirectory || directory.mkdirs())
        File(directory, "flows-readiness-failure.json").writeText(report.toString(2))
        if (ownRoot && report.optBoolean("windowHasFocus")) {
            val screenshot = requireNotNull(automation.takeScreenshot())
            try {
                if (Rect(0, 0, screenshot.width, screenshot.height).contains(bounds) && !bounds.isEmpty) {
                    val content = Bitmap.createBitmap(screenshot, bounds.left, bounds.top, bounds.width(), bounds.height())
                    try { File(directory, "flows-readiness-failure.png").outputStream().use { content.compress(Bitmap.CompressFormat.PNG, 100, it) } }
                    finally { if (content !== screenshot) content.recycle() }
                }
            } finally { screenshot.recycle() }
        }
        instrumentation.sendStatus(0, Bundle().apply { putString("launcher_readiness_failure", directory.absolutePath) })
    }

    fun capture(scenario: ActivityScenario<MainActivity>, name: String, expected: Appearance) {
        instrumentation.waitForIdleSync()
        val ui = automation
        ui.waitForIdle(500, 10_000)
        val root = requireNotNull(ui.rootInActiveWindow) { "No active app window; no screenshot evidence" }
        assertEquals("A system dialog or another app is foreground", instrumentation.targetContext.packageName, root.packageName?.toString())
        val textNodes = textNodeCount(root)
        assertTrue("Rendered app must expose readable text", textNodes > 0)
        var bounds = Rect()
        val metadata = JSONObject().put("capturedAtMillis", System.currentTimeMillis())
            .put("model", Build.MODEL).put("sdk", Build.VERSION.SDK_INT)
            .put("package", instrumentation.targetContext.packageName).put("appearance", expected.name)
            .put("accessibleTextNodes", textNodes)
        scenario.onActivity { activity ->
            val view = activity.window.decorView
            val location = IntArray(2).also(view::getLocationOnScreen)
            val insets = ViewCompat.getRootWindowInsets(view)?.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime(),
            ) ?: error("Window insets unavailable")
            bounds = Rect(location[0] + insets.left, location[1] + insets.top,
                location[0] + view.width - insets.right, location[1] + view.height - insets.bottom)
            metadata.put("windowWidthPx", view.width).put("windowHeightPx", view.height)
                .put("windowWidthDp", (view.width / activity.resources.displayMetrics.density).toDouble())
                .put("observedOrientation", activity.resources.configuration.orientation)
                .put("requestedOrientation", activity.requestedOrientation)
                .put("widthDp", activity.resources.configuration.screenWidthDp)
                .put("heightDp", activity.resources.configuration.screenHeightDp)
                .put("fontScale", activity.resources.configuration.fontScale.toDouble())
        }
        var screenshot = requireNotNull(ui.takeScreenshot()) { "Device screenshot failed" }
        if (screenshot.config == Bitmap.Config.HARDWARE) {
            val software = requireNotNull(screenshot.copy(Bitmap.Config.ARGB_8888, false))
            screenshot.recycle()
            screenshot = software
        }
        try {
            assertTrue("App content must be within the captured display", Rect(0, 0, screenshot.width, screenshot.height).contains(bounds))
            assertTrue("App content must have a usable viewport", bounds.width() > 100 && bounds.height() > 100)
            val content = Bitmap.createBitmap(screenshot, bounds.left, bounds.top, bounds.width(), bounds.height())
            try {
                val supplied = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
                val directory = if (supplied != null) File(supplied, "launcher-smoke") else
                    requireNotNull(instrumentation.targetContext.getExternalFilesDir("launcher-smoke"))
                assertTrue("Screenshot output directory is writable", directory.isDirectory || directory.mkdirs())
                val imageFile = File(directory, "$name.png")
                imageFile.outputStream().use { assertTrue(content.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                var black = 0L
                var white = 0L
                var colored = 0L
                val row = IntArray(content.width)
                for (y in 0 until content.height) {
                    content.getPixels(row, 0, row.size, 0, y, row.size, 1)
                    for (pixel in row) {
                        val low = minOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel))
                        val high = maxOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel))
                        if (high - low > 4) colored++
                        if (high <= 8) black++
                        if (low >= 247) white++
                    }
                }
                val pixels = content.width.toLong() * content.height
                metadata.put("contentBoundsPx", bounds.toShortString()).put("pixels", pixels)
                    .put("nearBlackPixels", black).put("nearWhitePixels", white).put("coloredPixels", colored)
                File(directory, "$name.json").writeText(metadata.toString(2))
                instrumentation.sendStatus(0, Bundle().apply { putString("launcher_smoke_$name", imageFile.absolutePath) })
                assertTrue("UI needs visible ink and paper, not a blank frame", black > 100 && white > 100)
                assertTrue("App content contains colored pixels ($colored of $pixels)", colored <= pixels / 1000)
                assertTrue("Appearance must invert the dominant paper color", if (expected == Appearance.DARK) black > white else white > black)
            } finally {
                if (content !== screenshot) content.recycle()
            }
        } finally {
            screenshot.recycle()
        }
    }

    private fun textNodeCount(node: AccessibilityNodeInfo): Int =
        (if (node.text?.isNotBlank() == true) 1 else 0) +
            (0 until node.childCount).sumOf { index -> node.getChild(index)?.let(::textNodeCount) ?: 0 }
}

internal fun LauncherSettings.withSetupHandled(): LauncherSettings {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val granted = FocusPermissions(context).snapshot().setupPermissions(focusConsent,
        runBlocking { QuietController.get(context).refresh().accessGranted })
    return copy(setupSeen = SetupPermission.entries.toSet(), setupGranted = granted, homeGesturesExplained = true,
        onboardingGoal = onboardingGoal ?: OnboardingGoal.HOME, nextGoals = emptyList())
}
