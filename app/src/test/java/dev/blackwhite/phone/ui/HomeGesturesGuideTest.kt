/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.ui

import dev.blackwhite.phone.domain.*
import org.junit.Assert.*
import org.junit.Test

class HomeGesturesGuideTest {
    @Test fun `guide names the actual saved direction and exact app component`() {
        val defaults = LauncherSettings()
        assertEquals("Apps", homeGestureLabel(defaults, emptyList(), SwipeDirection.UP))
        assertEquals("Notifications", homeGestureLabel(defaults, emptyList(), SwipeDirection.DOWN))
        assertEquals("Camera", homeGestureLabel(defaults, emptyList(), SwipeDirection.LEFT))
        assertEquals("Phone", homeGestureLabel(defaults, emptyList(), SwipeDirection.RIGHT))
        val first = AppTarget("sample/.First", "sample", "First app")
        val second = AppTarget("sample/.Second", "sample", "Second app")
        val selected = defaults.withHomeApp(SwipeDirection.LEFT, second.componentString)
            .withHomeAction(SwipeDirection.DOWN, HomeAction.NONE)
        assertEquals("Second app", homeGestureLabel(selected, listOf(first, second), SwipeDirection.LEFT))
        assertEquals("App unavailable", homeGestureLabel(selected, listOf(first), SwipeDirection.LEFT))
        assertEquals("No action", homeGestureLabel(selected, listOf(first, second), SwipeDirection.DOWN))
    }
}
