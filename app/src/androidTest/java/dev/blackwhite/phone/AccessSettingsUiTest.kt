/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.app.Instrumentation
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.media.AudioManager
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.blackwhite.phone.data.SettingsStore
import dev.blackwhite.phone.platform.QuietController
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AccessSettingsUiTest {
    @Test fun allowAccessTargetsTheAppAndShowsItsNativeRowWithoutTestScrolling() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val notifications = context.getSystemService(NotificationManager::class.java)
        val beforeAccess = notifications.isNotificationPolicyAccessGranted
        assumeFalse("An existing permission grant must never be revoked for this navigation test", beforeAccess)
        val targetedIntent = QuietController.get(context).accessSettingsIntent(context.packageName)
        val settingsActivity = context.packageManager.resolveActivity(targetedIntent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo
        assumeTrue("The phone must provide a native Do Not Disturb access screen", settingsActivity != null)
        val settingsPackage = requireNotNull(settingsActivity).packageName
        val appLabel = context.applicationInfo.loadLabel(context.packageManager).toString()
        val audio = context.getSystemService(AudioManager::class.java)
        val streams = listOf(AudioManager.STREAM_RING, AudioManager.STREAM_NOTIFICATION,
            AudioManager.STREAM_MUSIC, AudioManager.STREAM_SYSTEM, AudioManager.STREAM_ALARM)
        fun levels() = streams.associateWith(audio::getStreamVolume)
        val beforeLevels = levels()
        val beforeRinger = audio.ringerMode
        val beforeFilter = notifications.currentInterruptionFilter
        val store = SettingsStore.get(context)
        val beforeSettings = store.state.value
        val ui = LauncherTestUi()
        val observed = CopyOnWriteArrayList<Intent>()
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action == Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS) observed.add(Intent(intent))
                return null
            }
        }
        var failure: Throwable? = null
        fun retain(error: Throwable) { failure?.addSuppressed(error) ?: run { failure = error } }
        instrumentation.addMonitor(monitor)
        try {
            assertTrue("Prepare only local onboarding for native settings navigation", runBlocking {
                store.update { it.withSetupHandled().copy(onboarded = true, doNotDisturbExplained = false, showInterruptionsOnHome = true,
                    focusSwitchEnabled = false, focusSwitchDnd = true, focusSwitchBlockApps = false,
                    focusSwitchOwnsDnd = false, focusSwitchOwnsGrayscale = false) }
            })
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var originalIntent: Intent
                scenario.onActivity { originalIntent = Intent(it.intent) }
                var scenarioFailure: Throwable? = null
                try {
                    ui.awaitPage("Home")
                    ui.await("Home exposes the direct access action without a misleading switch state") {
                        ui.control("Focus switch").let { it.isEnabled && it.isClickable && it.isCheckable && !it.isChecked }
                    }
                    val accessButton = ui.control("Focus switch")
                    assertEquals("Holding the access button still opens app settings", "Focus switch settings",
                        accessButton.actionList.firstOrNull { it.id == AccessibilityNodeInfo.ACTION_LONG_CLICK }?.label?.toString())
                    for (route in 0..2) {
                        if (route == 0) ui.click("Focus switch", useTouch = true)
                        else {
                            context.startActivity(Intent(context, MainActivity::class.java).setAction(Intent.ACTION_MAIN)
                                .addCategory(Intent.CATEGORY_LAUNCHER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            ui.text("A little quiet")
                            ui.click("Not now")
                            ui.awaitPage("Home")
                            if (route == 2) assertTrue(runBlocking { store.update { it.copy(focusSwitchDnd = false) } })
                            ui.navigate("Home settings")
                            ui.click("Focus switch")
                            if (route == 1) {
                                ui.click("Enabled", useTouch = true)
                            } else {
                                assertFalse("Access is requested through the effect switch", ui.hasText("Allow Do Not Disturb access"))
                                ui.click("Do Not Disturb")
                            }
                        }
                        ui.text("A little quiet")
                        ui.click("Open Do Not Disturb access")
                        ui.await("The onboarding action launches Android's native access settings") { observed.size > route }
                        assertEquals("Each route starts the access page only once", route + 1, observed.size)
                        val launched = observed[route]
                        assertEquals("Keep the public Android access action", Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS, launched.action)
                        assertNull("The access-list action does not use a package data URI", launched.data)
                        val key = ":settings:fragment_args_key"
                        assertEquals("Highlight the actual installed app package", context.packageName, launched.getStringExtra(key))
                        assertEquals("Pass the same package to the native fragment", context.packageName,
                            launched.getBundleExtra(":settings:show_fragment_args")?.getString(key))

                        // text() only observes; no native scroll or permission control is invoked.
                        ui.text(appLabel, packageName = settingsPackage)
                        val root = requireNotNull(ui.automation.rootInActiveWindow)
                        assertEquals("The native settings window is foreground", settingsPackage, root.packageName?.toString())
                        val labels = descendants(root).filter {
                            it.isVisibleToUser && (it.text?.toString() == appLabel || it.contentDescription?.toString() == appLabel)
                        }.toList()
                        val rows = labels.mapNotNull { label ->
                            generateSequence(label) { it.parent }.take(6).firstOrNull {
                                it.packageName?.toString() == settingsPackage && it.isVisibleToUser && it.isEnabled && it.isClickable
                            }
                        }.distinctBy { Rect().also(it::getBoundsInScreen).toShortString() }
                        instrumentation.sendStatus(0, Bundle().apply { putInt("visible_native_app_label_rows", rows.size) })
                        assertEquals("Identical app labels must not make the target row ambiguous", 1, rows.size)
                        val rowBounds = Rect().also(rows.single()::getBoundsInScreen)
                        val windowBounds = Rect().also(root::getBoundsInScreen)
                        assertFalse("The app row has usable bounds", rowBounds.isEmpty)
                        assertTrue("Android brings the entire enabled app row into view without test scrolling",
                            windowBounds.contains(rowBounds))
                        assertFalse("Requesting access does not acknowledge the first-use introduction",
                            store.state.value.doNotDisturbExplained)
                    }
                } catch (error: Throwable) {
                    scenarioFailure = error
                    throw error
                } finally {
                    try {
                        context.startActivity(Intent(context, MainActivity::class.java).setAction(Intent.ACTION_MAIN)
                            .addCategory(Intent.CATEGORY_LAUNCHER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        ui.text("A little quiet")
                        ui.click("Not now")
                        ui.awaitPage("Home")
                        ui.restoreScenarioForClose(scenario, originalIntent)
                    } catch (cleanupError: Throwable) {
                        if (scenarioFailure != null) scenarioFailure.addSuppressed(cleanupError) else throw cleanupError
                    }
                }
            }
        } catch (error: Throwable) { retain(error) }
        finally {
            instrumentation.removeMonitor(monitor)
            try {
                assertTrue("Restore the original local settings", runBlocking { store.update { beforeSettings } })
                assertEquals("Local settings remain intact", beforeSettings, store.state.value)
                assertEquals("Native navigation must not grant or revoke access", beforeAccess, notifications.isNotificationPolicyAccessGranted)
                assertEquals("Native navigation must not change Do Not Disturb", beforeFilter, notifications.currentInterruptionFilter)
                assertEquals("Native navigation must not change volume sliders", beforeLevels, levels())
                assertEquals("Native navigation must not change ringer mode", beforeRinger, audio.ringerMode)
            } catch (cleanupError: Throwable) { retain(cleanupError) }
        }
        failure?.let { throw it }
    }

    private fun descendants(node: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
        yield(node)
        for (index in 0 until node.childCount) node.getChild(index)?.let { yieldAll(descendants(it)) }
    }

}
