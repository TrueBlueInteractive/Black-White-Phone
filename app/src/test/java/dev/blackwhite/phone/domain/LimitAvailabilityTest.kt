/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.domain

import dev.blackwhite.phone.platform.PermissionStatus
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LimitAvailabilityTest {
    @Test fun `daily limits require consent usage access and a connected service`() {
        val ready = PermissionStatus(usageAccess = true, accessibilityEnabled = true,
            serviceConnected = true, isDefaultHome = false)
        assertTrue("Full setup makes daily limits available", ready.canEnforceDailyLimits(true))
        assertFalse("Another Accessibility feature cannot supply limit consent", ready.canEnforceDailyLimits(false))
        assertFalse("A connection without usage records cannot enforce a daily allowance",
            ready.copy(usageAccess = false).canEnforceDailyLimits(true))
        assertFalse("An enabled but disconnected service cannot enforce limits",
            ready.copy(serviceConnected = false).canEnforceDailyLimits(true))
    }
}
