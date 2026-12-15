/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.app.NotificationManager
import android.os.Build
import android.os.SystemClock
import android.service.notification.Condition
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.blackwhite.phone.data.SettingsStore
import dev.blackwhite.phone.platform.GrayscaleController
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Explicit cleanup for the removed feature; leaves DND and app blocking in their saved state. */
@RunWith(AndroidJUnit4::class)
class GrayscaleNativeTest {
    @Test fun releaseLegacyColorModeWithoutChangingOtherControls() = runBlocking {
        assumeTrue(Build.VERSION.SDK_INT >= 35)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = context.getSystemService(NotificationManager::class.java)
        assumeTrue(manager.isNotificationPolicyAccessGranted)
        val store = SettingsStore.get(context)
        val before = store.state.value
        val filter = manager.currentInterruptionFilter
        val policy = manager.notificationPolicy
        if (before.focusSwitchOwnsGrayscale) assertNull(GrayscaleController(context).release())
        val mode = manager.automaticZenRules.entries.singleOrNull {
            it.value.conditionId?.authority == context.packageName && it.value.conditionId?.lastPathSegment == "focus-colors"
        }
        if (mode != null && before.focusSwitchOwnsGrayscale) {
            val deadline = SystemClock.elapsedRealtime() + 3_000
            while (manager.getAutomaticZenRuleState(mode.key) == Condition.STATE_TRUE && SystemClock.elapsedRealtime() < deadline)
                SystemClock.sleep(50)
            assertEquals(Condition.STATE_FALSE, manager.getAutomaticZenRuleState(mode.key))
        }
        assertTrue(store.update { it.copy(focusSwitchOwnsGrayscale = false) })
        assertEquals(before.copy(focusSwitchOwnsGrayscale = false), store.state.value)
        assertEquals(filter, manager.currentInterruptionFilter)
        assertEquals(policy, manager.notificationPolicy)
    }
}
