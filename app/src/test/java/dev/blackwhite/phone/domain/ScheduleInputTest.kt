/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.domain

import dev.blackwhite.phone.ui.formatScheduleTime
import dev.blackwhite.phone.ui.parseScheduleTime
import org.junit.Assert.*
import org.junit.Test

class ScheduleInputTest {
    @Test fun `schedule times accept strict 24 hour format`() {
        assertEquals(0, parseScheduleTime("00:00"))
        assertEquals(9 * 60 + 5, parseScheduleTime("09:05"))
        assertEquals(1439, parseScheduleTime("23:59"))
        listOf("24:00", "29:00", "9:00", "09:5", "09:60", "-1:00", " 09:00", "09:00 ", "9am", "").forEach {
            assertNull(it, parseScheduleTime(it))
        }
    }

    @Test fun `every valid minute roundtrips without locale changes`() {
        (0..1439).forEach { minute -> assertEquals(minute, parseScheduleTime(formatScheduleTime(minute))) }
    }
}
