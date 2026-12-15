/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Build
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.blackwhite.phone.data.SettingsStore
import dev.blackwhite.phone.domain.AppTarget
import dev.blackwhite.phone.platform.AppCatalog
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FavoritesLayoutTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val ui = LauncherTestUi()

    /** Measure accessibility bounds only; never launch a favorite or capture the screen. */
    @Test fun favoritesShareSearchRowsAndCenterInTheWholeHomeViewport() {
        val store = SettingsStore.get(context)
        val before = store.state.value
        val targets = runBlocking { AppCatalog(context).load() }
            .filter { it.label.length in 1..20 }.distinctBy { it.label }.take(3).reversed()
        assertEquals("Three installed short-label targets are available for layout coverage", 3, targets.size)
        val components = targets.map { it.componentString }
        var failure: Throwable? = null
        try {
            assertTrue("Prepare only temporary Home selections", runBlocking {
                store.update { it.withSetupHandled().copy(onboarded = true, favorites = components.toSet(),
                    favoriteOrder = components, hiddenApps = emptySet()) }
            })
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var originalIntent: Intent
                scenario.onActivity {
                    originalIntent = Intent(it.intent)
                    it.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                var scenarioFailure: Throwable? = null
                try {
                    ui.awaitPage("Home")
                    val viewport = bounds(ui.text("Home screen"))
                    val density = context.resources.displayMetrics.density
                    assertTrue("Centering coverage needs the normal Home layout",
                        viewport.height() / density >= 600f && context.resources.configuration.fontScale < 1.5f)
                    val homeRows = targets.map { bounds(ui.control(description(it))) }
                    val minimum = (48 * density).roundToInt()
                    homeRows.forEach { row ->
                        assertTrue("Each favorite has a full 48dp target", row.height() >= minimum)
                        assertTrue("Every favorite is fully inside Home", viewport.contains(row))
                    }
                    homeRows.zipWithNext().forEach { (previous, next) ->
                        assertTrue("Saved favorite order has no additional row gap", abs(previous.bottom - next.top) <= 1)
                    }
                    assertEquals("Center the entire favorites group in Home, independently of the clock",
                        viewport.exactCenterY(), (homeRows.first().top + homeRows.last().bottom) / 2f, 1f)
                    val clock = bounds(ui.control("Open alarms", contains = true))
                    assertTrue("The favorites do not cover the clock", clock.bottom <= homeRows.first().top)

                    ui.homeAction("Open apps")
                    ui.awaitPage("Apps")
                    targets.forEachIndexed { index, target ->
                        ui.setText("Search apps or web", target.packageName)
                        val searchRow = bounds(ui.control(description(target)))
                        assertEquals("Favorites use the same left gutter as search", homeRows[index].left, searchRow.left)
                        assertEquals("Favorites use the same right gutter as search", homeRows[index].right, searchRow.right)
                        assertEquals("Favorites use the same row height as search", homeRows[index].height(), searchRow.height())
                    }
                    ui.navigate("Home")
                    checkCompactLargeText(scenario, targets)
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
                assertEquals("Layout coverage retains the user's selections and rules", before, store.state.value)
            } catch (cleanupError: Throwable) {
                if (failure != null) failure.addSuppressed(cleanupError) else failure = cleanupError
            }
        }
        failure?.let { throw it }
    }

    @Suppress("DEPRECATION")
    private fun checkCompactLargeText(scenario: ActivityScenario<MainActivity>, targets: List<AppTarget>) {
        var originalHeight = 0
        var originalGravity = 0
        lateinit var originalConfiguration: Configuration
        lateinit var originalMetrics: DisplayMetrics
        scenario.onActivity {
            originalHeight = it.window.attributes.height
            originalGravity = it.window.attributes.gravity
            originalConfiguration = Configuration(it.resources.configuration)
            originalMetrics = DisplayMetrics().also { metrics -> metrics.setTo(it.resources.displayMetrics) }
        }
        try {
            scenario.onActivity {
                it.window.attributes = it.window.attributes.apply {
                    height = (360 * it.resources.displayMetrics.density).roundToInt()
                    gravity = Gravity.CENTER
                }
                val largeText = Configuration(originalConfiguration).apply { fontScale = 2f }
                it.resources.updateConfiguration(largeText, originalMetrics)
                it.window.decorView.dispatchConfigurationChanged(largeText)
            }
            ui.await("Own compact window uses 200% text") {
                var ready = false
                scenario.onActivity {
                    ready = abs(it.window.decorView.height / it.resources.displayMetrics.density - 360f) < 4f &&
                        abs(it.resources.configuration.fontScale - 2f) < .01f
                }
                ready
            }
            ui.automation.waitForIdle(250, 5_000)
            ui.awaitPage("Home")
            assertReachable("clock initial", "Open alarms")
            targets.forEachIndexed { index, target -> assertReachable("favorite $index", target.componentString, component = true) }
            assertReachable("clock return", "Open alarms")
        } finally {
            scenario.onActivity {
                it.resources.updateConfiguration(originalConfiguration, originalMetrics)
                it.window.decorView.dispatchConfigurationChanged(originalConfiguration)
                it.window.attributes = it.window.attributes.apply {
                    height = originalHeight
                    gravity = originalGravity
                }
            }
            ui.automation.waitForIdle(250, 5_000)
        }
    }

    private fun assertReachable(stage: String, identity: String, component: Boolean = false) {
        var forward = true
        var diagnostic = "No own window observed"
        try { ui.await("The compact Home control is fully reachable without activating it") {
            if (Build.VERSION.SDK_INT >= 34) ui.automation.clearCache()
            val root = requireNotNull(ui.automation.rootInActiveWindow)
            assertEquals("Scroll only our own launcher window", context.packageName, root.packageName?.toString())
            val ownNodes = nodes(root).toList()
            val target = matchingControl(ownNodes, identity, component)
            diagnostic = "window=${bounds(root).toShortString()}, " +
                "viewport=${ownNodes.firstOrNull { it.contentDescription?.toString() == "Home screen" }?.let(::bounds)?.toShortString()}, " +
                "minimumTargetPx=${(48 * context.resources.displayMetrics.density).roundToInt()}, " +
                "target=${target?.let(::geometry) ?: "absent"}, " +
                "matchingTextNodes=${ownNodes.count { matches(it.text?.toString(), identity, component) }}, " +
                "matchingDescriptionNodes=${ownNodes.count { matches(it.contentDescription?.toString(), identity, component) }}, " +
                "clickableBounds=${ownNodes.filter { it.isClickable }.map { bounds(it).toShortString() }}"
            if (target != null && fullyVisible(target)) true
            else {
                if (target?.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.id) == true) {
                    ui.automation.waitForIdle(250, 5_000)
                    if (Build.VERSION.SDK_INT >= 34) ui.automation.clearCache()
                    val shown = ui.automation.rootInActiveWindow?.let(::nodes)?.toList()
                        ?.let { matchingControl(it, identity, component) }
                    if (shown != null && fullyVisible(shown)) return@await true
                }
                val direction = if (forward) AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.id
                    else AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.id
                val scroller = ownNodes.firstOrNull { it.isVisibleToUser && it.actionList.any { action -> action.id == direction } }
                if (scroller?.performAction(direction) != true) forward = !forward
                ui.automation.waitForIdle(250, 5_000)
                false
            }
        } } catch (error: AssertionError) {
            throw AssertionError("Compact Home reachability failed at $stage: $diagnostic", error)
        }
    }

    private fun matchingControl(nodes: List<AccessibilityNodeInfo>, identity: String, component: Boolean): AccessibilityNodeInfo? =
        nodes.firstNotNullOfOrNull { label ->
            if (!label.isVisibleToUser || !listOf(label.text?.toString(), label.contentDescription?.toString())
                    .any { matches(it, identity, component) }) null
            else generateSequence(label) { it.parent }.take(6).firstOrNull {
                it.packageName?.toString() == context.packageName && it.isVisibleToUser && it.isClickable
            }
        }

    private fun matches(value: String?, identity: String, component: Boolean): Boolean = value != null &&
        if (component) value.split(' ', '\n', '\r', '\t').any { it == identity } else value.contains(identity)

    private fun geometry(node: AccessibilityNodeInfo) = generateSequence(node) { it.parent }.take(12)
        .mapIndexed { index, ancestor ->
            "$index:${bounds(ancestor).toShortString()},visible=${ancestor.isVisibleToUser},enabled=${ancestor.isEnabled}"
        }.joinToString("; ")

    private fun fullyVisible(node: AccessibilityNodeInfo): Boolean {
        val rectangle = bounds(node)
        val minimum = (48 * context.resources.displayMetrics.density).roundToInt()
        if (rectangle.width() < minimum || rectangle.height() < minimum) return false
        var parent = node.parent
        repeat(12) {
            val ancestor = parent ?: return true
            val clip = bounds(ancestor)
            if (!clip.isEmpty && !clip.contains(rectangle)) return false
            parent = ancestor.parent
        }
        return true
    }

    private fun description(target: AppTarget) = "${target.label}: ${target.componentString}"
    private fun bounds(node: AccessibilityNodeInfo) = Rect().also(node::getBoundsInScreen)
    private fun nodes(root: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
        yield(root)
        for (index in 0 until root.childCount) root.getChild(index)?.let { yieldAll(nodes(it)) }
    }
}
