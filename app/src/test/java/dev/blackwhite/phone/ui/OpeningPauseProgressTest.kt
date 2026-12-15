/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class OpeningPauseProgressTest {
    @Test fun `remaining progress empties against the deadline and stays within its track`() {
        assertEquals(1f, openingPauseRemainingFraction(15_000, 5_000, 10_000), 0f)
        assertEquals(.5f, openingPauseRemainingFraction(15_000, 5_000, 12_500), 0f)
        assertEquals(0f, openingPauseRemainingFraction(15_000, 5_000, 15_000), 0f)
        assertEquals(0f, openingPauseRemainingFraction(15_000, 5_000, 16_000), 0f)
        assertEquals(1f, openingPauseRemainingFraction(15_000, 5_000, 9_000), 0f)
        assertEquals(0f, openingPauseRemainingFraction(15_000, 0, 10_000), 0f)
        assertEquals(0f, openingPauseRemainingFraction(15_000, -1, 10_000), 0f)
        assertEquals(0f, openingPauseRemainingFraction(-1, 5_000, 0), 0f)
    }
}
