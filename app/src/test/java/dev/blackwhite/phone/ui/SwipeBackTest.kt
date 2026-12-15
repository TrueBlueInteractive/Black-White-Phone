/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeBackTest {
    @Test fun `only an intentional right swipe goes back`() {
        assertTrue(backSwipeCompleted(72f, 0f, 72f, 800f))
        assertTrue(backSwipeCompleted(20f, 1000f, 72f, 800f))
        assertFalse(backSwipeCompleted(20f, 60f, 72f, 800f))
        assertFalse(backSwipeCompleted(-100f, 0f, 72f, 800f))
        assertFalse(backSwipeCompleted(-20f, -1000f, 72f, 800f))
        assertFalse(backSwipeCompleted(0f, 1000f, 72f, 800f))
        assertFalse(backSwipeCompleted(100f, -1000f, 72f, 800f))
    }
}
