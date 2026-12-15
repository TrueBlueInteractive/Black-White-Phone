/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.ui

import dev.blackwhite.phone.domain.HomeAction
import dev.blackwhite.phone.domain.LauncherSettings
import dev.blackwhite.phone.domain.SwipeDirection
import dev.blackwhite.phone.domain.withHomeAction
import dev.blackwhite.phone.domain.withHomeApp
import org.junit.Assert.*
import org.junit.Test

class HomeSwipeTest {
    private fun swipe(x: Float = 0f, y: Float = 0f, vx: Float = 0f, vy: Float = 0f) =
        homeSwipeDirection(x, y, vx, vy, distanceThreshold = 72f, flingThreshold = 800f)

    @Test fun `all four directions require enough movement`() {
        assertEquals(SwipeDirection.LEFT, swipe(x = -72f))
        assertEquals(SwipeDirection.RIGHT, swipe(x = 72f))
        assertEquals(SwipeDirection.UP, swipe(y = -72f))
        assertEquals(SwipeDirection.DOWN, swipe(y = 72f))
        assertNull(swipe(x = -71f))
        assertNull(swipe(x = 71f))
        assertNull(swipe(y = -71f))
        assertNull(swipe(y = 71f))
    }

    @Test fun `a short fling opens in its captured direction`() {
        assertEquals(SwipeDirection.LEFT, swipe(x = -20f, vx = -1000f))
        assertEquals(SwipeDirection.RIGHT, swipe(x = 20f, vx = 1000f))
        assertEquals(SwipeDirection.UP, swipe(y = -20f, vy = -1000f))
        assertEquals(SwipeDirection.DOWN, swipe(y = 20f, vy = 1000f))
    }

    @Test fun `reversing beyond fling speed cancels even after enough movement`() {
        assertNull(swipe(x = -100f, vx = 1000f))
        assertNull(swipe(x = 100f, vx = -1000f))
        assertNull(swipe(y = -100f, vy = 1000f))
        assertNull(swipe(y = 100f, vy = -1000f))
    }

    @Test fun `pulling back below threshold cancels without a phantom fling`() {
        assertNull(swipe(x = 0f, vx = 1000f))
        assertNull(swipe(y = 0f, vy = -1000f))
        assertNull(swipe(y = 50f, vy = 10f))
        assertNull(swipe(y = Float.NaN))
    }

    @Test fun `default mappings retain shortcuts and add notifications`() {
        val settings = LauncherSettings(swipeUpSearch = false)
        assertEquals(HomeAction.CAMERA, settings.homeAction(SwipeDirection.LEFT))
        assertEquals(HomeAction.PHONE, settings.homeAction(SwipeDirection.RIGHT))
        assertEquals(HomeAction.APPS, settings.homeAction(SwipeDirection.UP))
        assertEquals(HomeAction.NOTIFICATIONS, settings.homeAction(SwipeDirection.DOWN))
    }

    @Test fun `any action can be assigned independently to every direction`() {
        val defaults = LauncherSettings()
        SwipeDirection.entries.forEach { direction ->
            HomeAction.entries.filterNot { it == HomeAction.APP }.forEach { action ->
                val configured = defaults.withHomeAction(direction, action)
                assertEquals(action, configured.homeAction(direction))
                SwipeDirection.entries.filterNot { it == direction }.forEach { other ->
                    assertEquals(defaults.homeAction(other), configured.homeAction(other))
                }
            }
        }
    }

    @Test fun `each direction keeps its exact app and changing an action clears only that target`() {
        var settings = LauncherSettings()
        SwipeDirection.entries.forEach { direction ->
            settings = settings.withHomeApp(direction, "example.app/.${direction.name}")
        }
        SwipeDirection.entries.forEach { direction ->
            assertEquals(HomeAction.APP, settings.homeAction(direction))
            assertEquals("example.app/.${direction.name}", settings.swipeApps[direction])
        }
        val changed = settings.withHomeAction(SwipeDirection.LEFT, HomeAction.NONE)
        assertEquals(HomeAction.NONE, changed.homeAction(SwipeDirection.LEFT))
        assertEquals(settings.swipeApps - SwipeDirection.LEFT, changed.swipeApps)
        assertEquals(4, settings.swipeApps.size)
    }
}
