/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.animation.ValueAnimator
import android.app.NotificationManager
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Rect
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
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
import dev.blackwhite.phone.domain.*
import dev.blackwhite.phone.platform.FocusPermissions
import dev.blackwhite.phone.ui.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class HomeGesturesGuideTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val store get() = SettingsStore.get(context)
    private val ui = LauncherTestUi()
    private val directions = listOf("Swipe up", "Swipe down", "Swipe left", "Swipe right")

    @Test fun homeGuideExplainsAllDirectionsAndAcknowledgementSurvivesRecreation() {
        val before = store.state.value
        val grants = FocusPermissions(context).snapshot()
        val notifications = context.getSystemService(NotificationManager::class.java)
        val filter = notifications.currentInterruptionFilter
        try {
            assertTrue(runBlocking { store.update { it.withSetupHandled().copy(homeGesturesExplained = false,
                swipeUp = HomeAction.APPS, swipeDown = HomeAction.NOTIFICATIONS,
                swipeLeft = HomeAction.CAMERA, swipeRight = HomeAction.PHONE, swipeApps = emptyMap()) } })
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var original: Intent
                scenario.onActivity { original = Intent(it.intent); it.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
                try {
                    ui.text("Home swipe guide")
                    directions.forEach { ui.text(it) }
                    listOf("Apps", "Notifications", "Camera", "Phone").forEach { ui.text(it) }
                    assertFalse("The underlying Home actions are hidden during the guide", ui.isPage("Home"))
                    scenario.recreate()
                    ui.text("Home swipe guide")
                    assertFalse(store.state.value.homeGesturesExplained)
                    val bounds = Rect().also(ui.text("Home swipe guide")::getBoundsInScreen)
                    val x = bounds.exactCenterX()
                    val y = bounds.exactCenterY()
                    listOf(floatArrayOf(x, y + 60, x, y - 60), floatArrayOf(x, y - 60, x, y + 60),
                        floatArrayOf(x + 60, y, x - 60, y), floatArrayOf(x - 60, y, x + 60, y)).forEach { drag ->
                        ui.dragInOwnWindow(drag[0], drag[1], drag[2], drag[3])
                        ui.text("Home swipe guide")
                    }
                    ui.click("Got it")
                    ui.awaitPage("Home")
                    assertTrue(store.state.value.homeGesturesExplained)
                    scenario.recreate()
                    ui.awaitPage("Home")
                    assertFalse(ui.hasText("Home swipe guide"))
                } finally { ui.restoreScenarioForClose(scenario, original) }
            }
        } finally {
            assertTrue(runBlocking { store.update { before } })
            assertEquals(grants.usageAccess, FocusPermissions(context).snapshot().usageAccess)
            assertEquals(grants.accessibilityEnabled, FocusPermissions(context).snapshot().accessibilityEnabled)
            assertEquals(grants.isDefaultHome, FocusPermissions(context).snapshot().isDefaultHome)
            assertEquals(filter, notifications.currentInterruptionFilter)
        }
    }

    @Test fun guideRendersBothAppearancesAndPausesMotionWithLargeTextFallback() {
        val before = store.state.value
        val appearance = mutableStateOf(Appearance.DARK)
        val active = mutableStateOf(true)
        try {
            assertTrue(runBlocking { store.update { it.withSetupHandled() } })
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var original: Intent
                lateinit var configuration: Configuration
                lateinit var metrics: DisplayMetrics
                var height = 0
                var gravity = 0
                scenario.onActivity { activity ->
                    original = Intent(activity.intent)
                    configuration = Configuration(activity.resources.configuration)
                    metrics = DisplayMetrics().also { it.setTo(activity.resources.displayMetrics) }
                    height = activity.window.attributes.height
                    gravity = activity.window.attributes.gravity
                    activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    activity.setContent {
                        val palette = if (appearance.value == Appearance.DARK) Palette(Color.Black, Color.White) else Palette(Color.White, Color.Black)
                        CompositionLocalProvider(LocalPalette provides palette) {
                            Box(Modifier.fillMaxSize().background(palette.paper).systemBarsPadding()) {
                                HomeGesturesGuide(LauncherSettings(), emptyList(), active.value, onDismiss = {})
                            }
                        }
                    }
                }
                try {
                    directions.forEach { ui.text(it) }
                    ui.capture(scenario, "home-swipes-dark", Appearance.DARK)
                    val region = Rect().also(ui.text("Home swipe guide")::getBoundsInScreen)
                    if (ValueAnimator.areAnimatorsEnabled()) {
                        val first = pixels(region)
                        Thread.sleep(350)
                        assertFalse("The directional visual moves while the guide is active", first.contentEquals(pixels(region)))
                    }
                    scenario.onActivity { active.value = false }
                    instrumentation.waitForIdleSync()
                    ui.automation.waitForIdle(500, 5_000)
                    var stopped = pixels(region)
                    var stable = 0
                    ui.await("The paused visual finishes its in-flight render") {
                        Thread.sleep(100)
                        val frame = pixels(region)
                        stable = if (stopped.contentEquals(frame)) stable + 1 else 0
                        stopped = frame
                        stable >= 3
                    }
                    Thread.sleep(350)
                    assertArrayEquals("Backgrounded motion is static", stopped, pixels(region))
                    scenario.onActivity { appearance.value = Appearance.LIGHT }
                    ui.capture(scenario, "home-swipes-light-static", Appearance.LIGHT)
                    scenario.onActivity { activity ->
                        @Suppress("DEPRECATION")
                        activity.resources.updateConfiguration(Configuration(configuration).apply { fontScale = 2f }, metrics)
                        activity.window.decorView.dispatchConfigurationChanged(activity.resources.configuration)
                        activity.window.attributes = activity.window.attributes.apply {
                            this.height = (360 * metrics.density).roundToInt()
                            this.gravity = Gravity.CENTER
                        }
                    }
                    ui.automation.waitForIdle(500, 5_000)
                    ui.capture(scenario, "home-swipes-compact-font200-top", Appearance.LIGHT)
                    directions.forEach(::reachText)
                    assertTrue("Dismissal remains available with large text", ui.control("Got it").isEnabled)
                    ui.capture(scenario, "home-swipes-compact-font200-bottom", Appearance.LIGHT)
                } finally {
                    scenario.onActivity { activity ->
                        @Suppress("DEPRECATION")
                        activity.resources.updateConfiguration(configuration, metrics)
                        activity.window.decorView.dispatchConfigurationChanged(configuration)
                        activity.window.attributes = activity.window.attributes.apply { this.height = height; this.gravity = gravity }
                    }
                    ui.restoreScenarioForClose(scenario, original)
                }
            }
        } finally { assertTrue(runBlocking { store.update { before } }) }
    }

    private fun reachText(text: String) {
        var forward = true
        ui.await("Large-text guide can reveal $text") {
            if (ui.hasText(text)) true else {
                val root = requireNotNull(ui.automation.rootInActiveWindow)
                assertEquals(context.packageName, root.packageName?.toString())
                val action = if (forward) AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.id
                    else AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.id
                if (nodes(root).firstOrNull { node -> node.isVisibleToUser && node.actionList.any { it.id == action } }
                        ?.performAction(action) != true) forward = !forward
                ui.automation.waitForIdle(150, 5_000)
                false
            }
        }
    }

    private fun pixels(bounds: Rect): IntArray {
        assertEquals(context.packageName, ui.automation.rootInActiveWindow?.packageName?.toString())
        val screenshot = requireNotNull(ui.automation.takeScreenshot())
        val software = requireNotNull(screenshot.copy(Bitmap.Config.ARGB_8888, false))
        return try {
            assertTrue(Rect(0, 0, software.width, software.height).contains(bounds))
            IntArray(bounds.width() * bounds.height()).also {
                software.getPixels(it, 0, bounds.width(), bounds.left, bounds.top, bounds.width(), bounds.height())
            }
        } finally { software.recycle(); screenshot.recycle() }
    }

    private fun nodes(node: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
        yield(node)
        for (index in 0 until node.childCount) node.getChild(index)?.let { yieldAll(nodes(it)) }
    }
}
