/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.app.NotificationManager
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Rect
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inspector.WindowInspector
import androidx.compose.ui.window.DialogWindowProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.blackwhite.phone.data.SettingsStore
import dev.blackwhite.phone.domain.HomeAction
import dev.blackwhite.phone.domain.SwipeDirection
import dev.blackwhite.phone.domain.withHomeAction
import kotlin.math.roundToInt
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChoiceSwipeTest {
    @Test fun choiceDialogRightSwipeReturnsWithoutSelecting() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = SettingsStore.get(context)
        val before = store.state.value
        val audio = context.getSystemService(AudioManager::class.java)
        val notifications = context.getSystemService(NotificationManager::class.java)
        val streams = listOf(AudioManager.STREAM_RING, AudioManager.STREAM_NOTIFICATION,
            AudioManager.STREAM_MUSIC, AudioManager.STREAM_SYSTEM, AudioManager.STREAM_ALARM)
        val levels = streams.associateWith(audio::getStreamVolume)
        val ringer = audio.ringerMode
        val filter = notifications.currentInterruptionFilter
        val policyAccess = notifications.isNotificationPolicyAccessGranted
        val ui = LauncherTestUi()
        var failure: Throwable? = null
        try {
            assertTrue("Prepare only local onboarding and one known selection", runBlocking {
                store.update { it.withSetupHandled().withHomeAction(SwipeDirection.LEFT, HomeAction.CAMERA).copy(onboarded = true) }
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
                    ui.navigate("Home settings")
                    ui.click("Swipe left")
                    awaitFocusedChoiceDialog(ui)
                    val selected = Rect().also(ui.control("Camera")::getBoundsInScreen)
                    val window = Rect().also(requireNotNull(ui.automation.rootInActiveWindow)::getBoundsInScreen)
                    val density = context.resources.displayMetrics.density
                    val inset = 8 * density
                    assertTrue("Ending beyond the action prevents a swipe from becoming a selection tap", window.right - inset > selected.right)
                    ui.dragInOwnWindow(selected.left + inset, selected.exactCenterY(), window.right - inset, selected.exactCenterY())
                    val deadline = SystemClock.uptimeMillis() + 2_000
                    while (!ui.isPage("Home settings") && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(50)
                    if (!ui.isPage("Home settings")) {
                        val pages = listOf("Home", "Apps", "Settings", "Home settings", "Detox")
                            .filter { ui.hasText("$it screen") }
                        fail("A right swipe dismisses the choice dialog and reveals its parent; " +
                            "visible page landmarks=$pages, Close present=${ui.hasText("Close")}")
                    }
                    assertEquals("Swipe Back leaves the selected action unchanged", HomeAction.CAMERA, store.state.value.swipeLeft)

                    ui.click("Swipe left")
                    awaitFocusedChoiceDialog(ui)
                    val option = Rect().also(ui.control("Camera")::getBoundsInScreen)
                    ui.dragInOwnWindow(option.exactCenterX() - 16 * density, option.exactCenterY(),
                        option.exactCenterX() + 16 * density, option.exactCenterY(), durationMillis = 600)
                    ui.control("Close")
                    assertEquals("A short drag does not select or dismiss", HomeAction.CAMERA, store.state.value.swipeLeft)
                    ui.dragInOwnWindow(option.right - inset, option.exactCenterY(), window.left + inset, option.exactCenterY())
                    ui.control("Close")
                    assertEquals("A left drag does not change selection", HomeAction.CAMERA, store.state.value.swipeLeft)
                    lateinit var originalConfiguration: Configuration
                    lateinit var originalMetrics: DisplayMetrics
                    var dialog: Window? = null
                    var originalDialogHeight = 0
                    scenario.onActivity { activity ->
                        originalConfiguration = Configuration(activity.resources.configuration)
                        originalMetrics = DisplayMetrics().also { it.setTo(activity.resources.displayMetrics) }
                    }
                    try {
                        scenario.onActivity { activity ->
                            val largeText = Configuration(originalConfiguration).apply { fontScale = 2f }
                            @Suppress("DEPRECATION")
                            activity.resources.updateConfiguration(largeText, originalMetrics)
                            activity.window.decorView.dispatchConfigurationChanged(largeText)
                            dialog = WindowInspector.getGlobalWindowViews().mapNotNull(::dialogWindow).single().also { window ->
                                originalDialogHeight = window.attributes.height
                                // Dialog windows do not inherit the Activity's compact height.
                                window.setLayout(window.attributes.width, (360 * density).roundToInt())
                            }
                        }
                        ui.await("The owned choice dialog has a compact viewport") {
                            Rect().also(requireNotNull(ui.automation.rootInActiveWindow)::getBoundsInScreen).height() <= 364 * density
                        }
                        awaitFocusedChoiceDialog(ui)
                        val cameraBefore = Rect().also(requireNotNull(choiceControl(ui, "Camera"))::getBoundsInScreen)
                        fun noneIsReachable(): Boolean = choiceControl(ui, "None")?.let {
                            val bounds = Rect().also(it::getBoundsInScreen)
                            it.isVisibleToUser && it.isEnabled && bounds.height() >= cameraBefore.height() &&
                                generateSequence(it) { node -> node.parent }.all { ancestor ->
                                    Rect().also(ancestor::getBoundsInScreen).let { clip -> clip.isEmpty || clip.contains(bounds) }
                                }
                        } == true
                        assertFalse("The last choice initially overflows the compact dialog", noneIsReachable())
                        repeat(3) {
                            if (!noneIsReachable()) {
                                val viewport = Rect().also(requireNotNull(ui.automation.rootInActiveWindow)::getBoundsInScreen)
                                ui.dragInOwnWindow(viewport.exactCenterX(), viewport.bottom - 32 * density,
                                    viewport.exactCenterX(), viewport.top + 80 * density)
                                assertEquals("Finger scrolling never selects a choice", HomeAction.CAMERA, store.state.value.swipeLeft)
                            }
                        }
                        val cameraAfter = choiceControl(ui, "Camera")?.let { Rect().also(it::getBoundsInScreen) }
                        assertTrue("Finger dragging moves the choices", cameraAfter == null || cameraAfter.top < cameraBefore.top - 8 * density)
                        assertTrue("Finger scrolling makes the last choice fully reachable", noneIsReachable())
                        ui.click("None", useTouch = true)
                    } finally {
                        scenario.onActivity { activity ->
                            @Suppress("DEPRECATION")
                            activity.resources.updateConfiguration(originalConfiguration, originalMetrics)
                            activity.window.decorView.dispatchConfigurationChanged(originalConfiguration)
                            dialog?.takeIf { it.decorView.isAttachedToWindow }?.let { window ->
                                window.setLayout(window.attributes.width, originalDialogHeight)
                            }
                        }
                    }
                    ui.await("A normal tap still saves its selection") { store.state.value.swipeLeft == HomeAction.NONE }
                    ui.awaitPage("Home settings")
                    ui.await("The parent page regains window focus before its swipe") {
                        var focused = false
                        scenario.onActivity { focused = it.window.decorView.hasWindowFocus() }
                        focused
                    }
                    val pageRow = Rect().also(ui.control("Swipe left")::getBoundsInScreen)
                    val pageWindow = Rect().also(requireNotNull(ui.automation.rootInActiveWindow)::getBoundsInScreen)
                    ui.dragInOwnWindow(pageRow.left + inset, pageRow.exactCenterY(), pageWindow.right - inset, pageRow.exactCenterY())
                    ui.awaitPage("Settings")
                    assertEquals("The parent page keeps the saved gesture action", HomeAction.NONE, store.state.value.swipeLeft)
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
                assertTrue("Restore every original preference", runBlocking { store.update { before } })
                assertEquals("Gesture coverage preserves the user's setup", before, store.state.value)
                assertEquals("Gesture coverage leaves audio sliders unchanged", levels, streams.associateWith(audio::getStreamVolume))
                assertEquals("Gesture coverage leaves vibration and ringer mode unchanged", ringer, audio.ringerMode)
                assertEquals("Gesture coverage leaves Do Not Disturb unchanged", filter, notifications.currentInterruptionFilter)
                assertEquals("Gesture coverage leaves policy access unchanged", policyAccess, notifications.isNotificationPolicyAccessGranted)
            } catch (cleanupError: Throwable) {
                if (failure != null) failure.addSuppressed(cleanupError) else failure = cleanupError
            }
        }
        failure?.let { throw it }
    }

    private fun dialogWindow(view: View): Window? = (view as? DialogWindowProvider)?.window
        ?: (view as? ViewGroup)?.let { group ->
            (0 until group.childCount).firstNotNullOfOrNull { dialogWindow(group.getChildAt(it)) }
        }

    private fun awaitFocusedChoiceDialog(ui: LauncherTestUi) {
        ui.await("The owned choice Dialog has window focus before input") {
            var focused = false
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val windows = WindowInspector.getGlobalWindowViews().mapNotNull(::dialogWindow)
                focused = windows.size == 1 && windows.single().decorView.hasWindowFocus()
            }
            focused
        }
    }

    /** Read native nodes only; this must never scroll through accessibility actions. */
    private fun choiceControl(ui: LauncherTestUi, label: String): AccessibilityNodeInfo? {
        if (Build.VERSION.SDK_INT >= 34) ui.automation.clearCache()
        val root = requireNotNull(ui.automation.rootInActiveWindow)
        assertEquals(InstrumentationRegistry.getInstrumentation().targetContext.packageName, root.packageName?.toString())
        fun find(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            if (node.text?.toString() == label || node.contentDescription?.toString() == label)
                return generateSequence(node) { it.parent }.take(6).firstOrNull { it.isClickable }
            return (0 until node.childCount).firstNotNullOfOrNull { node.getChild(it)?.let(::find) }
        }
        return find(root)
    }
}
