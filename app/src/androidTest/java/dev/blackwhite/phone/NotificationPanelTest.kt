/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Rect
import android.os.PowerManager
import android.os.Process
import android.view.KeyEvent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.blackwhite.phone.platform.FocusPermissions
import dev.blackwhite.phone.platform.NotificationPanelController
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotificationPanelTest {
    @Test fun notificationActionOpensNativeShadeUnderTheAppIdentity() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        assertFalse("Unlock the phone before checking notification expansion",
            context.getSystemService(KeyguardManager::class.java).isKeyguardLocked)
        assertTrue("Leave the phone screen on during this check",
            context.getSystemService(PowerManager::class.java).isInteractive)
        val access = FocusPermissions(context)
        val permissionsBefore = access.snapshot()
        val ui = LauncherTestUi()
        val scenario = ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java))
        try {
            ui.await("Our app is foreground before opening notifications") {
                ui.automation.rootInActiveWindow?.packageName?.toString() == context.packageName
            }
            val appBounds = Rect().also(requireNotNull(ui.automation.rootInActiveWindow)::getBoundsInScreen)
            var requested = false
            instrumentation.runOnMainSync {
                assertEquals("Notification expansion uses the app's UID", context.applicationInfo.uid, Process.myUid())
                requested = NotificationPanelController.open(context)
            }
            assertTrue("Android accepts our notification expansion request", requested)
            ui.await("The native notification panel covers the app") {
                val root = ui.automation.rootInActiveWindow
                val bounds = Rect()
                root?.getBoundsInScreen(bounds)
                root?.packageName?.toString() == SYSTEM_UI &&
                    bounds.width() >= appBounds.width() * .9f && bounds.height() >= appBounds.height() * .8f
            }
        } finally {
            try {
                if (ui.automation.rootInActiveWindow?.packageName?.toString() == SYSTEM_UI) {
                    instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
                    ui.await("Back returns from notifications to our app") {
                        ui.automation.rootInActiveWindow?.packageName?.toString() == context.packageName
                    }
                }
                assertEquals("Opening notifications changes no app access", permissionsBefore, access.snapshot())
            } finally { scenario.close() }
        }
    }

    private companion object { const val SYSTEM_UI = "com.android.systemui" }
}
