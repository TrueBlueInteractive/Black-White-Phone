/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.app.Activity
import android.app.Instrumentation
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.provider.Settings
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.blackwhite.phone.data.SettingsStore
import dev.blackwhite.phone.domain.Appearance
import dev.blackwhite.phone.platform.FocusAccessibilityService
import dev.blackwhite.phone.platform.FocusPermissions
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PermissionLinksTest {
    @Test fun permissionsScreenOpensAndroidControlsAndReturnsWithoutChangingAccess() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val store = SettingsStore.get(context)
        val before = store.state.value
        val access = FocusPermissions(context)
        val notifications = context.getSystemService(NotificationManager::class.java)
        fun nativeAccess() = access.snapshot().let { listOf(it.usageAccess, it.accessibilityEnabled, it.isDefaultHome,
            notifications.isNotificationPolicyAccessGranted) }
        val nativeBefore = nativeAccess()
        val ui = LauncherTestUi()
        val routes = listOf(
            "Accessibility" to Settings.ACTION_ACCESSIBILITY_SETTINGS,
            "Usage access" to Settings.ACTION_USAGE_ACCESS_SETTINGS,
            "Do Not Disturb" to Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS,
            "Microphone" to Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            "Default home app" to Settings.ACTION_HOME_SETTINGS,
        )
        val observed = CopyOnWriteArrayList<Intent>()
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (routes.none { it.second == intent.action }) return null
                observed += Intent(intent)
                return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
            }
        }
        instrumentation.addMonitor(monitor)
        try {
            assertTrue(runBlocking { store.update { it.copy(onboarded = true, focusConsent = false,
                focusSwitchEnabled = false, blockInfiniteFeeds = false, feedBlockingConsentVersion = 0).withSetupHandled() } })
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var original: Intent
                scenario.onActivity {
                    original = Intent(it.intent)
                    it.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                try {
                    ui.navigate("Permissions")
                    assertFalse("Permission links have their own screen", ui.hasText("Detox"))
                    assertTrue("Opening the screen launches nothing", observed.isEmpty())
                    for (appearance in Appearance.entries) {
                        assertTrue(runBlocking { store.update { it.copy(appearance = appearance) } })
                        val saved = store.state.value
                        val state = access.snapshot()
                        val statuses = mapOf(
                            "Accessibility" to if (!state.accessibilityEnabled) "Not allowed" else if (!state.serviceConnected) "Allowed · Not connected" else "Allowed",
                            "Usage access" to if (state.usageAccess) "Allowed" else "Not allowed",
                            "Do Not Disturb" to if (notifications.isNotificationPolicyAccessGranted) "Allowed" else "Not allowed",
                            "Microphone" to if (context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) "Allowed" else "Not allowed",
                            "Default home app" to if (state.isDefaultHome) "Selected" else "Not selected",
                        )
                        for ((label, action) in routes) {
                            val control = ui.control(label)
                            assertTrue("$label reports its current Android state", descendants(control).any { it.text?.contains(statuses.getValue(label)) == true })
                            assertTrue(control.isEnabled && control.isClickable)
                            val bounds = Rect().also(control::getBoundsInScreen)
                            assertTrue("$label retains a 48dp touch target", bounds.height() >= 48 * context.resources.displayMetrics.density - 1)
                            val count = observed.size
                            ui.click(label)
                            ui.await("$label opens Android settings directly") { observed.size == count + 1 }
                            val intent = observed.last()
                            assertEquals(action, intent.action)
                            assertNotNull("Android can handle $label", intent.resolveActivity(context.packageManager))
                            when (action) {
                                Settings.ACTION_ACCESSIBILITY_SETTINGS -> assertEquals(
                                    ComponentName(context, FocusAccessibilityService::class.java).flattenToString(),
                                    intent.getStringExtra(":settings:fragment_args_key"))
                                Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS ->
                                    assertEquals(context.packageName, intent.getStringExtra(":settings:fragment_args_key"))
                                Settings.ACTION_USAGE_ACCESS_SETTINGS, Settings.ACTION_APPLICATION_DETAILS_SETTINGS ->
                                    assertEquals("package:${context.packageName}", intent.dataString)
                            }
                            assertEquals("Opening $label changes no preferences or consent", saved, store.state.value)
                            assertFalse(ui.hasText("Permission setup screen"))
                            ui.awaitPage("Permissions")
                        }
                        ui.click("Settings")
                        ui.awaitPage("Settings")
                        assertFalse("Permission links no longer expand in Settings", ui.hasText("Accessibility"))
                        ui.click("Permissions")
                        ui.awaitPage("Permissions")
                        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                        ui.awaitPage("Settings")
                        ui.click("Permissions")
                        ui.awaitPage("Permissions")
                    }
                } finally { ui.restoreScenarioForClose(scenario, original) }
            }
            assertEquals(nativeBefore, nativeAccess())
        } finally {
            instrumentation.removeMonitor(monitor)
            assertTrue(runBlocking { store.update { before } })
        }
    }

    private fun descendants(node: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
        yield(node)
        for (index in 0 until node.childCount) node.getChild(index)?.let { yieldAll(descendants(it)) }
    }
}
