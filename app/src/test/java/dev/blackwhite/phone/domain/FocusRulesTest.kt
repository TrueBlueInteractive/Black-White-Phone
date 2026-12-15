/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.domain

import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class FocusRulesTest {
    private val app = "example.app"
    private val zone = ZoneId.of("Europe/Amsterdam")
    private fun at(value: String) = ZonedDateTime.parse("$value[Europe/Amsterdam]")
    private fun schedule(
        name: String = "Evening", days: Set<Int> = setOf(1), start: Int = 23 * 60, end: Int = 7 * 60,
    ) = BlockSchedule(name, name, setOf(app), days, start, end)

    @Test fun `overnight schedule belongs to its starting weekday`() {
        val mondayNight = schedule()
        assertFalse(FocusRules.isActive(mondayNight, at("2026-10-19T22:59:00+02:00")))
        assertTrue(FocusRules.isActive(mondayNight, at("2026-10-19T23:00:00+02:00")))
        assertTrue(FocusRules.isActive(mondayNight, at("2026-10-20T06:59:00+02:00")))
        assertFalse(FocusRules.isActive(mondayNight, at("2026-10-20T07:00:00+02:00")))
        assertFalse(FocusRules.isActive(mondayNight, at("2026-10-21T01:00:00+02:00")))
    }

    @Test fun `schedule overview moves from its next start to its actual overnight end`() {
        val mondayNight = schedule()
        assertEquals(at("2026-10-19T23:00:00+02:00"),
            FocusRules.nextScheduleChange(mondayNight, at("2026-10-19T22:30:00+02:00")))
        assertEquals(at("2026-10-20T07:00:00+02:00"),
            FocusRules.nextScheduleChange(mondayNight, at("2026-10-20T01:00:00+02:00")))
        assertNull(FocusRules.nextScheduleChange(mondayNight.copy(enabled = false), at("2026-10-19T22:30:00+02:00")))
    }

    @Test fun `schedule overview respects repeated clock time and skips an interval lost to spring gap`() {
        val sunday = schedule(days = setOf(7), start = 60, end = 150)
        assertEquals(at("2026-10-25T02:30:00+01:00"),
            FocusRules.nextScheduleChange(sunday, at("2026-10-25T02:15:00+01:00")))
        val lostInterval = schedule(days = setOf(7), start = 150, end = 165)
        assertEquals(at("2026-04-05T02:30:00+02:00"),
            FocusRules.nextScheduleChange(lostInterval, at("2026-03-29T01:00:00+01:00")))
    }

    @Test fun `ending a schedule does not clear another active schedule`() {
        val now = at("2026-10-19T10:00:00+02:00")
        val schedules = listOf(schedule("Morning", start = 9 * 60, end = 12 * 60), schedule("Work", start = 11 * 60, end = 17 * 60))
        val reason = FocusRules.blockReason(app, now, 0, emptyMap(), schedules)!!
        assertEquals(BlockType.SCHEDULE, reason.type)
        assertEquals(now.withHour(17), reason.availableAt)
        assertEquals(now.withHour(11), FocusRules.nextChange(app, now, 0, emptyMap(), schedules))
    }

    @Test fun `exhausted limit stays blocked through overnight schedule after daily reset`() {
        val now = at("2026-10-19T23:30:00+02:00")
        val rules = mapOf(app to AppRule(dailyLimitMinutes = 30))
        val reason = FocusRules.blockReason(app, now, 30 * 60_000, rules, listOf(schedule()))!!
        assertEquals(BlockType.DAILY_LIMIT, reason.type)
        assertEquals(at("2026-10-20T07:00:00+02:00"), reason.availableAt)
    }

    @Test fun `daily reset uses next local midnight across daylight saving`() {
        val now = at("2026-10-25T00:30:00+02:00")
        val rules = mapOf(app to AppRule(dailyLimitMinutes = 1))
        val reset = FocusRules.blockReason(app, now, 60_000, rules, emptyList())!!.availableAt!!
        assertEquals(at("2026-10-26T00:00:00+01:00"), reset)
        assertEquals(24 * 60 + 30, Duration.between(now, reset).toMinutes().toInt())
    }

    @Test fun `remaining budget schedules a foreground check without polling`() {
        val now = at("2026-10-19T10:00:00+02:00")
        val rules = mapOf(app to AppRule(dailyLimitMinutes = 30))
        assertEquals(now.plusMinutes(5), FocusRules.nextChange(app, now, 25 * 60_000, rules, emptyList()))
        assertNull(FocusRules.blockReason(app, now, 29 * 60_000, rules, emptyList()))
        assertNotNull(FocusRules.blockReason(app, now, 30 * 60_000, rules, emptyList()))
    }

    @Test fun `missing usage never becomes exhausted allowance or disables schedules`() {
        val now = at("2026-10-19T23:30:00+02:00")
        val rules = mapOf(app to AppRule(dailyLimitMinutes = 1))
        assertNull(FocusRules.blockReason(app, now, null, rules, emptyList()))
        assertEquals(BlockType.SCHEDULE, FocusRules.blockReason(app, now, null, rules, listOf(schedule()))!!.type)
    }

    @Test fun `disabled and unrelated rules do not block`() {
        val now = at("2026-10-19T23:30:00+02:00")
        val schedules = listOf(schedule().copy(enabled = false), schedule("Other").copy(packages = setOf("other.app")))
        assertNull(FocusRules.blockReason(app, now, 600_000, emptyMap(), schedules))
        assertNull(FocusRules.nextChange(app, now, 600_000, emptyMap(), schedules))
    }

    @Test fun `overnight schedule follows spring and autumn clock changes`() {
        val saturday = schedule(days = setOf(6))
        val spring = at("2026-03-28T23:00:00+01:00")
        val autumn = at("2026-10-24T23:00:00+02:00")
        val springEnd = FocusRules.blockReason(app, spring, 0, emptyMap(), listOf(saturday))!!.availableAt!!
        val autumnEnd = FocusRules.blockReason(app, autumn, 0, emptyMap(), listOf(saturday))!!.availableAt!!
        assertEquals(7, Duration.between(spring, springEnd).toHours().toInt())
        assertEquals(9, Duration.between(autumn, autumnEnd).toHours().toInt())
        assertEquals(7, springEnd.hour)
        assertEquals(7, autumnEnd.hour)
    }

    @Test fun `repeated end time includes both daylight saving occurrences`() {
        val sunday = schedule(days = setOf(7), start = 60, end = 150)
        val repeatedHour = at("2026-10-25T02:15:00+01:00")
        assertTrue(FocusRules.isActive(sunday, repeatedHour))
        assertEquals(at("2026-10-25T02:30:00+01:00"), FocusRules.blockReason(app, repeatedHour, 0, emptyMap(), listOf(sunday))!!.availableAt)
    }

    @Test fun `nonexistent clock boundaries use the first real instant after spring gap`() {
        val now = at("2026-03-29T03:05:00+02:00")
        val skippedStart = schedule(days = setOf(7), start = 150, end = 195)
        assertTrue(FocusRules.isActive(skippedStart, now))
        assertEquals(now.withMinute(15), FocusRules.blockReason(app, now, 0, emptyMap(), listOf(skippedStart))!!.availableAt)
        val skippedEnd = schedule(days = setOf(7), start = 60, end = 150)
        assertFalse(FocusRules.isActive(skippedEnd, now))
    }

    @Test fun `a continuous weekly schedule has no invented next opening`() {
        val allDays = (1..7).toSet()
        val schedules = listOf(schedule("Night", allDays), schedule("Day", allDays, 7 * 60, 23 * 60))
        assertNull(FocusRules.blockReason(app, at("2026-10-19T10:00:00+02:00"), 0, emptyMap(), schedules)!!.availableAt)
    }

    @Test fun `schedule boundaries are recomputed in device timezone`() {
        val local = at("2026-10-19T23:30:00+02:00")
        val newYork = local.withZoneSameInstant(ZoneId.of("America/New_York"))
        assertTrue(FocusRules.isActive(schedule(), local))
        assertFalse(FocusRules.isActive(schedule(), newYork))
        assertEquals(zone, local.zone)
    }

    @Test fun `invalid schedules and allowances are rejected`() {
        assertThrows(IllegalArgumentException::class.java) { schedule(start = 0, end = 0) }
        assertThrows(IllegalArgumentException::class.java) { schedule(days = emptySet()) }
        assertThrows(IllegalArgumentException::class.java) { schedule(days = setOf(0)) }
        assertThrows(IllegalArgumentException::class.java) { AppRule(dailyLimitMinutes = -1) }
        assertThrows(IllegalArgumentException::class.java) { AppRule(pauseSeconds = 8) }
    }
}
