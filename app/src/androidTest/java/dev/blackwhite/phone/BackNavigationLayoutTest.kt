/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.app.NotificationManager
import android.content.Intent
import android.graphics.Rect
import android.media.AudioManager
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.blackwhite.phone.data.SettingsStore
import dev.blackwhite.phone.platform.AppCatalog
import dev.blackwhite.phone.platform.FocusPermissions
import kotlin.math.roundToInt
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackNavigationLayoutTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val ui = LauncherTestUi()

    /** Compare public accessibility targets, without screenshots or opening native settings. */
    @Test fun allBackButtonsShareTheSameSafeViewportPositionAndTarget() {
        val store = SettingsStore.get(context)
        val originalSettings = store.state.value
        val catalog = AppCatalog(context)
        val target = requireNotNull(runBlocking { catalog.load() }.distinctBy { it.packageName }.firstOrNull {
            it.componentString !in originalSettings.hiddenApps && it.label.length in 1..20 &&
                !catalog.isEssential(it.packageName) && originalSettings.rules[it.packageName]?.let { rule ->
                    rule.dailyLimitMinutes > 0 || rule.pauseSeconds > 0
                } != true
        }) { "An installed visible nonessential app without controls is needed to compare editor layout" }
        val audio = context.getSystemService(AudioManager::class.java)
        val notifications = context.getSystemService(NotificationManager::class.java)
        val streams = listOf(AudioManager.STREAM_RING, AudioManager.STREAM_NOTIFICATION,
            AudioManager.STREAM_MUSIC, AudioManager.STREAM_SYSTEM, AudioManager.STREAM_ALARM)
        val originalVolumes = streams.associateWith(audio::getStreamVolume)
        val originalRinger = audio.ringerMode
        val originalFilter = notifications.currentInterruptionFilter
        var failure: Throwable? = null
        try {
            assertTrue("Prepare only local onboarding", runBlocking { store.update { it.withSetupHandled().copy(onboarded = true, focusSwitchEnabled = false, focusSwitchDnd = true,
                focusSwitchOwnsDnd = false, focusSwitchOwnsGrayscale = false) } })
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
                    val targetSize = (48 * density).roundToInt()
                    val gutter = (12 * density).roundToInt()
                    val rtl = context.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
                    val left = if (rtl)
                        viewport.right - gutter - targetSize else viewport.left + gutter
                    val expected = Rect(left, viewport.top, left + targetSize, viewport.top + targetSize)
                    val contentWidth = minOf(viewport.width(), (600 * density).roundToInt())
                    val contentLeft = viewport.left + (viewport.width() - contentWidth) / 2 + (24 * density).roundToInt()
                    val contentRight = contentLeft + contentWidth - (48 * density).roundToInt()
                    val textStart = if (rtl) contentRight - (8 * density).roundToInt() else contentLeft + (8 * density).roundToInt()
                    fun checkTextStart(label: String, route: String, container: AccessibilityNodeInfo = ui.text(label)) {
                        val text = textBounds(label, container)
                        assertEquals("$route text aligns with app names", textStart, if (rtl) text.right else text.left)
                    }
                    fun checkRow(label: String, route: String): Rect {
                        val control = ui.control(label)
                        val row = bounds(control)
                        assertEquals("$route retains the shared 24dp left gutter", contentLeft, row.left)
                        assertEquals("$route retains the shared 24dp right gutter", contentRight, row.right)
                        checkTextStart(label, route, control)
                        return row
                    }

                    ui.homeAction("Open apps")
                    ui.awaitPage("Apps")
                    ui.setText("Search apps or web", target.packageName)
                    val appRow = ui.control("${target.label}: ${target.componentString}")
                    val appBounds = bounds(appRow)
                    assertEquals("App rows use the centered content width and 24dp left gutter", contentLeft, appBounds.left)
                    assertEquals("App rows use the centered content width and 24dp right gutter", contentRight, appBounds.right)
                    assertTrue("App rows retain at least a 48dp touch target", appBounds.height() >= targetSize)
                    checkTextStart(target.label, "App list", appRow)
                    val contentTop = expected.bottom + gutter
                    // The input's accessibility bounds begin inside the field's 16dp padding.
                    val searchInputTop = contentTop + (16 * density).roundToInt()
                    val searchInputBounds = bounds(ui.text("Search apps or web"))
                    val searchActionsRight = bounds(ui.control("Voice search")).right
                    assertEquals("Search retains its 12dp toolbar gap and 16dp input padding", searchInputTop,
                        searchInputBounds.top)
                    val buttonClass = ui.control("Home").className?.toString()
                    fun checkBack(label: String, route: String) {
                        val control = ui.control(label)
                        assertTrue("$route back button remains enabled and clickable", control.isEnabled && control.isClickable)
                        assertFalse("$route back button has button semantics rather than a toggle", control.isCheckable)
                        assertEquals("$route uses the same accessible button role", buttonClass, control.className?.toString())
                        assertEquals("$route retains the same 48dp target and safe viewport position", expected, bounds(control))
                    }
                    checkBack("Home", "Apps")
                    ui.click("Settings")
                    ui.awaitPage("Settings")
                    checkBack("Apps", "Settings")
                    if (AccessibilityNodeInfoCompat.wrap(ui.control("More")).stateDescription?.toString() == "Expanded") ui.click("More")
                    val settingsRows = listOf("Detox", "Focus switch", "Home screen", "Dark mode",
                        "Block infinite feeds", "Black & white everything", "More")
                        .map { checkRow(it, "Settings $it") }
                    assertEquals("Settings starts at the same height as search", contentTop, settingsRows.first().top)
                    settingsRows.filterIndexed { index, _ -> index != 4 }.forEach {
                        assertEquals("Plain settings items match the app-row height", appBounds.height(), it.height())
                    }
                    assertTrue("The feed permission detail can grow without reducing its touch target", settingsRows[4].height() >= appBounds.height())
                    settingsRows.zipWithNext().forEach { (previous, next) ->
                        assertEquals("Settings items have no additional vertical gap", previous.bottom, next.top)
                    }
                    listOf("Favorites", "Hidden apps", "Change default home", "Swipe left", "Swipe right", "Swipe up", "Swipe down")
                        .forEach { assertFalse("Home settings stay on their own page", ui.hasText(it)) }

                    ui.navigate("Permissions")
                    checkBack("Settings", "Permissions")
                    ui.click("Settings")
                    ui.awaitPage("Settings")

                    ui.click("Black & white everything")
                    ui.control("Lock screen")
                    checkBack("Back", "Black & white settings")
                    ui.click("Lock screen")
                    ui.text("Black lock screen")
                    assertTrue("The wallpaper change requires an explicit enabled Apply action", ui.control("Apply").isEnabled)
                    ui.click("Close")
                    ui.control("Phone colors")
                    checkBack("Back", "Black & white settings after dismissing preview")
                    ui.click("Back")
                    ui.awaitPage("Settings")
                    checkBack("Apps", "Settings after wallpaper preview")

                    ui.click("Focus switch")
                    ui.control("Switch position")
                    checkBack("Back", "Do Not Disturb")
                    val positionRow = checkRow("Switch position", "Interruptions row")
                    val enabledRow = checkRow("Enabled", "Interruptions toggle")
                    val visibilityRow = checkRow("Show on Home screen", "Home visibility toggle")
                    assertEquals("Interruptions starts at the same height as search", contentTop, positionRow.top)
                    listOf(positionRow, enabledRow, visibilityRow).forEach {
                        assertEquals("Interruptions items match the app-row height", appBounds.height(), it.height())
                    }
                    assertEquals("Interruptions items have no additional vertical gap", positionRow.bottom, enabledRow.top)
                    assertEquals("The Home visibility toggle follows Enabled without a gap", enabledRow.bottom, visibilityRow.top)
                    checkTextStart("Do Not Disturb silences calls and notifications using Android's allowed exceptions.",
                        "Interruptions explanation")
                    ui.click("Switch position")
                    ui.control("Save")
                    checkBack("Back", "Switch position")
                    ui.click("Back")
                    ui.control("Switch position")
                    checkBack("Back", "Interruptions after calibration")
                    ui.click("Back")
                    ui.awaitPage("Settings")

                    ui.navigate("Home settings")
                    checkBack("Settings", "Home settings")
                    val homeRows = listOf("Favorites", "Hidden apps", "Change default home", "Swipe left", "Swipe right", "Swipe up", "Swipe down")
                        .map { checkRow(it, "Home settings item") }
                    assertEquals("Home settings start at the shared content top", contentTop, homeRows.first().top)
                    assertEquals("Plain Home settings items match the app-row height", appBounds.height(), homeRows.first().height())
                    homeRows.zipWithNext().forEach { (previous, next) ->
                        assertEquals("Home settings items have no additional vertical gap", previous.bottom, next.top)
                    }
                    ui.click("Favorites")
                    ui.text("Search apps")
                    checkBack("Back", "Favorites")
                    assertEquals("Favorites search starts at the same height as app search", searchInputTop,
                        bounds(ui.text("Search apps")).top)
                    checkTextStart("On Home · ${store.state.value.favoriteComponents.size}", "Favorites heading")
                    ui.click("Back")
                    ui.awaitPage("Home settings")
                    checkBack("Settings", "Home settings after Favorites")
                    ui.click("Hidden apps")
                    checkBack("Back", "Hidden apps")
                    ui.click("Back")
                    ui.awaitPage("Home settings")
                    checkBack("Settings", "Home settings after Hidden apps")
                    ui.click("Settings")
                    ui.awaitPage("Settings")
                    checkBack("Apps", "Settings after Home settings")

                    ui.click("Detox")
                    ui.awaitPage("Detox")
                    checkBack("Settings", "Detox")
                    ui.setText("Search apps", target.packageName)
                    val tableSearch = bounds(ui.text("Search apps"))
                    assertEquals("Detox search retains the shared left alignment", searchInputBounds.left, tableSearch.left)
                    assertEquals("Search fields share the same right edge despite different action buttons",
                        searchActionsRight, bounds(ui.control("Clear search")).right)
                    val tableRow = ui.text("${target.label}: ${target.componentString}")
                    fun cell(label: String): AccessibilityNodeInfo {
                        val text = requireNotNull(nodes(tableRow).firstOrNull { it.contentDescription?.toString() == label }) {
                            "The exact app row exposes both settings cells"
                        }
                        return requireNotNull(generateSequence(text) { it.parent }.take(6).firstOrNull { it.isClickable })
                    }
                    val pauseCell = bounds(cell("Opening pause for ${target.label}"))
                    val limitCell = bounds(cell("Daily limit for ${target.label}"))
                    listOf(pauseCell, limitCell).forEach {
                        assertEquals("Table cells match the app-row touch height", appBounds.height(), it.height())
                        assertTrue("Each settings cell stays inside its app row", bounds(tableRow).contains(it))
                    }
                    assertTrue("The independent settings columns do not overlap",
                        pauseCell.right <= limitCell.left || limitCell.right <= pauseCell.left)
                    assertEquals("Inspecting the table leaves app controls unchanged", originalSettings.rules, store.state.value.rules)
                    assertFalse("Detox has no app-controls subpage", ui.hasText("Add app controls"))
                    assertFalse("Detox has no separate Progress route", ui.hasText("Progress"))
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
                assertTrue("Restore the complete original settings", runBlocking { store.update { originalSettings } })
                assertEquals("Local settings remain intact", originalSettings, store.state.value)
                assertEquals("Navigating leaves audio sliders unchanged", originalVolumes, streams.associateWith(audio::getStreamVolume))
                assertEquals("Navigating leaves vibration and ringer mode unchanged", originalRinger, audio.ringerMode)
                assertEquals("Navigating leaves Do Not Disturb unchanged", originalFilter, notifications.currentInterruptionFilter)
            } catch (cleanupError: Throwable) {
                if (failure != null) failure.addSuppressed(cleanupError) else failure = cleanupError
            }
        }
        failure?.let { throw it }
    }

    private fun bounds(node: AccessibilityNodeInfo) = Rect().also(node::getBoundsInScreen)

    private fun textBounds(label: String, container: AccessibilityNodeInfo): Rect =
        bounds(requireNotNull(nodes(container).lastOrNull { it.isVisibleToUser && it.text?.toString() == label }) {
            "A visible text node is needed for alignment coverage"
        })

    private fun nodes(root: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
        yield(root)
        for (index in 0 until root.childCount) root.getChild(index)?.let { yieldAll(nodes(it)) }
    }

}
