/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchDrawerTest {
    @Test fun `restoring app results bypasses the previous animation frame`() {
        assertEquals(1f, searchDrawerReveal(Destination.APPS, false, 0f, 0f), 0f)
        assertEquals(1f, searchDrawerReveal(Destination.APPS, false, .4f, 0f), 0f)
    }

    @Test fun `only a new search opening follows the animated reveal`() {
        assertEquals(.4f, searchDrawerReveal(Destination.APPS, true, .4f, 0f), 0f)
        assertEquals(.2f, searchDrawerReveal(Destination.HOME, false, 1f, .2f), 0f)
        assertEquals(0f, searchDrawerReveal(Destination.HOME, false, 1f, 0f), 0f)
        assertEquals(0f, searchDrawerReveal(Destination.SETTINGS, false, 1f, 0f), 0f)
    }
}
