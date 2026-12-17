/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.domain

import dev.blackwhite.phone.platform.PermissionStatus
import org.junit.Assert.*
import org.junit.Test

class SetupTest {
    private val all = SetupPermission.entries.toSet()

    @Test fun `first setup skips access Android already grants`() {
        assertEquals(SetupPermission.HOME, nextSetupPermission(emptySet(), emptySet(), emptySet()))
        assertEquals(SetupPermission.USAGE, nextSetupPermission(emptySet(), emptySet(), setOf(SetupPermission.HOME)))
        assertNull(nextSetupPermission(emptySet(), emptySet(), all))
    }

    @Test fun `not now does not repeatedly ask for an ungranted permission`() {
        assertNull(nextSetupPermission(all, emptySet(), emptySet()))
        assertEquals(SetupPermission.APP_LIMITS,
            nextSetupPermission(all - SetupPermission.APP_LIMITS, emptySet(), emptySet()))
    }

    @Test fun `each lost permission reopens its own screen after completed setup`() {
        for (permission in all) {
            assertEquals(permission, nextSetupPermission(all, all, all - permission))
        }
        assertEquals(SetupPermission.USAGE, nextSetupPermission(all, all, setOf(SetupPermission.HOME)))
        assertEquals(SetupPermission.APP_LIMITS,
            nextSetupPermission(all, all - SetupPermission.USAGE, setOf(SetupPermission.HOME)))
    }

    @Test fun `granting a dismissed permission rearms recovery on a later loss`() {
        val dismissed = all - SetupPermission.USAGE
        assertNull(nextSetupPermission(all, dismissed, dismissed))
        val rememberedAfterGrant = dismissed + SetupPermission.USAGE
        assertNull(nextSetupPermission(all, rememberedAfterGrant, all))
        assertEquals(SetupPermission.USAGE, nextSetupPermission(all, rememberedAfterGrant, dismissed))
    }

    @Test fun `a service reconnect is not a revoked permission and does not grant limit consent`() {
        val permissions = PermissionStatus(true, true, false, true)
        assertEquals(all, permissions.setupPermissions(consent = true, doNotDisturbAccess = true))
        assertFalse(permissions.canEnforceDailyLimits(consent = true))
        assertEquals(all - SetupPermission.APP_LIMITS,
            permissions.setupPermissions(consent = false, doNotDisturbAccess = true))
    }

    @Test fun `each goal asks first run only for its own access`() {
        assertEquals(emptySet<SetupPermission>(), OnboardingGoal.FEEDS.permissions)
        assertEquals(emptySet<SetupPermission>(), OnboardingGoal.BLOCK_APPS.permissions)
        assertEquals(listOf(SetupPermission.USAGE, SetupPermission.APP_LIMITS), OnboardingGoal.LIMITS.permissions.toList())
        assertEquals(setOf(SetupPermission.HOME), OnboardingGoal.HOME.permissions)
        fun asked(goals: List<OnboardingGoal>): List<SetupPermission> {
            var seen = skippedPermissions(goals)
            return generateSequence { nextSetupPermission(seen, emptySet(), emptySet())?.also { seen = seen + it } }.toList()
        }
        for (goal in OnboardingGoal.entries) assertEquals(goal.permissions.sortedBy { it.ordinal }, asked(listOf(goal)))
        // Ticked together, the goals' access is asked once each, in the usual order.
        assertEquals(listOf(SetupPermission.HOME, SetupPermission.USAGE, SetupPermission.APP_LIMITS),
            asked(listOf(OnboardingGoal.LIMITS, OnboardingGoal.FEEDS, OnboardingGoal.HOME)))
    }

    @Test fun `time a day adds up to waking days a year`() {
        assertEquals(listOf(46, 91, 114, 137, 183), listOf(120, 240, 300, 360, 480).map(::wakingDaysPerYear))
    }
}
