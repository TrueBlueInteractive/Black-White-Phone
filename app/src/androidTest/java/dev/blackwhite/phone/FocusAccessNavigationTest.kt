/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.blackwhite.phone.platform.FocusPermissions
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FocusAccessNavigationTest {
    @Test fun focusAccessOpensTheServiceWithoutSearchingSettings() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val access = FocusPermissions(context)
        val before = access.snapshot().accessibilityEnabled
        val ui = LauncherTestUi()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var original: Intent
            scenario.onActivity {
                original = Intent(it.intent)
                assertTrue(access.openAccessibilitySettings(it))
            }
            try {
                ui.text("Black&White Phone™ focus controls", packageName = "com.android.settings")
                assertEquals("Navigation must not change the permission", before, access.snapshot().accessibilityEnabled)
            } finally {
                context.startActivity(Intent(context, MainActivity::class.java)
                    .setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                ui.await("Return to the launcher before closing the scenario") {
                    ui.automation.rootInActiveWindow?.packageName?.toString() == context.packageName
                }
                ui.restoreScenarioForClose(scenario, original)
            }
        }
    }
}
