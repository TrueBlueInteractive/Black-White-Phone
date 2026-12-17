/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.domain

import dev.blackwhite.phone.platform.RecordedUsageEvent
import dev.blackwhite.phone.platform.ForegroundWindows
import dev.blackwhite.phone.platform.UsageEventKind
import dev.blackwhite.phone.platform.UsageEventReducer
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class UsageEventReducerTest {
    private val zone = ZoneId.of("Europe/Amsterdam")
    private val start = ZonedDateTime.of(2026, 10, 19, 0, 0, 0, 0, zone).toInstant().toEpochMilli()
    private val app = "example.app"
    private fun event(minute: Long, kind: UsageEventKind, activity: String = "Main", packageName: String = app) =
        RecordedUsageEvent(start + minute * 60_000, kind, packageName, activity)

    @Test fun `overlapping activities of one app are counted once`() {
        val result = UsageEventReducer.reduce(listOf(
            event(0, UsageEventKind.RESUMED, "One"), event(2, UsageEventKind.RESUMED, "Two"),
            event(4, UsageEventKind.PAUSED, "One"), event(6, UsageEventKind.PAUSED, "Two"),
        ), start, start + 10 * 60_000, zone)
        assertEquals(6 * 60_000L, result.millisByDate.getValue(LocalDate.of(2026, 10, 19)).getValue(app))
        assertTrue(result.uncertainDays.isEmpty())
    }

    @Test fun `multiwindow apps retain their own foreground time`() {
        val result = UsageEventReducer.reduce(listOf(
            event(0, UsageEventKind.RESUMED), event(2, UsageEventKind.RESUMED, packageName = "other.app"),
            event(5, UsageEventKind.PAUSED), event(6, UsageEventKind.PAUSED, packageName = "other.app"),
        ), start, start + 10 * 60_000, zone)
        val totals = result.millisByDate.getValue(LocalDate.of(2026, 10, 19))
        assertEquals(5 * 60_000L, totals.getValue(app))
        assertEquals(4 * 60_000L, totals.getValue("other.app"))
    }

    @Test fun `screen off and keyguard end foreground sessions`() {
        for (end in listOf(UsageEventKind.SCREEN_OFF, UsageEventKind.KEYGUARD_SHOWN)) {
            val result = UsageEventReducer.reduce(listOf(
                event(0, UsageEventKind.RESUMED), event(3, end), event(5, UsageEventKind.PAUSED),
            ), start, start + 10 * 60_000, zone)
            assertEquals(3 * 60_000L, result.millisByDate.values.single().getValue(app))
            assertTrue(result.activePackages.isEmpty())
        }
    }

    @Test fun `active session remains identifiable at query end`() {
        val result = UsageEventReducer.reduce(listOf(event(0, UsageEventKind.RESUMED)), start, start + 10 * 60_000, zone)
        assertEquals(setOf(app), result.activePackages)
        assertEquals(10 * 60_000L, result.millisByDate.values.single().getValue(app))
    }

    @Test fun `an old instance stop cannot end its same class replacement`() {
        for (close in listOf(null, UsageEventKind.SCREEN_OFF, UsageEventKind.KEYGUARD_SHOWN)) {
            val events = listOfNotNull(
                event(0, UsageEventKind.RESUMED), event(5, UsageEventKind.PAUSED),
                close?.let { event(5, it) }, event(6, UsageEventKind.RESUMED),
                event(7, UsageEventKind.STOPPED), event(10, UsageEventKind.PAUSED),
            )
            val active = UsageEventReducer.reduce(events, start, start + 9 * 60_000, zone)
            assertEquals(setOf(app), active.activePackages)
            assertEquals(8 * 60_000L, active.millisByDate.values.single().getValue(app))
            val completed = UsageEventReducer.reduce(events, start, start + 12 * 60_000, zone)
            assertEquals(9 * 60_000L, completed.millisByDate.values.single().getValue(app))
            assertTrue(completed.activePackages.isEmpty())
            assertTrue(completed.uncertainDays.isEmpty())
        }
    }

    @Test fun `multiple delayed stops leave the latest same class instance active`() {
        val result = UsageEventReducer.reduce(listOf(
            event(0, UsageEventKind.RESUMED), event(1, UsageEventKind.PAUSED),
            event(2, UsageEventKind.RESUMED), event(3, UsageEventKind.PAUSED),
            event(4, UsageEventKind.RESUMED), event(5, UsageEventKind.STOPPED),
            event(6, UsageEventKind.STOPPED),
        ), start, start + 7 * 60_000, zone)
        assertEquals(setOf(app), result.activePackages)
        assertEquals(5 * 60_000L, result.millisByDate.values.single().getValue(app))
        assertTrue(result.uncertainDays.isEmpty())
    }

    @Test fun `a stop without a recorded pause still closes its foreground session`() {
        val result = UsageEventReducer.reduce(listOf(
            event(0, UsageEventKind.RESUMED), event(5, UsageEventKind.STOPPED),
        ), start, start + 10 * 60_000, zone)
        assertEquals(5 * 60_000L, result.millisByDate.values.single().getValue(app))
        assertTrue(result.activePackages.isEmpty())
    }

    @Test fun `startup discards pending stops from the previous boot`() {
        val result = UsageEventReducer.reduce(listOf(
            event(0, UsageEventKind.RESUMED), event(1, UsageEventKind.PAUSED),
            event(2, UsageEventKind.STARTUP), event(3, UsageEventKind.RESUMED),
            event(4, UsageEventKind.STOPPED),
        ), start, start + 10 * 60_000, zone)
        assertEquals(2 * 60_000L, result.millisByDate.values.single().getValue(app))
        assertTrue(result.activePackages.isEmpty())
    }

    @Test fun `same class multi instance usage stays unavailable after the first pause`() {
        val result = UsageEventReducer.reduce(listOf(
            event(1, UsageEventKind.RESUMED), event(2, UsageEventKind.RESUMED), event(3, UsageEventKind.PAUSED),
        ), start, start + 10 * 60_000, zone)
        assertTrue(LocalDate.of(2026, 10, 19) in result.uncertainDays)
    }

    @Test fun `incomplete sessions only invalidate usage for their own app`() {
        val date = LocalDate.of(2026, 10, 19)
        val valid = listOf(event(0, UsageEventKind.RESUMED, packageName = "known.app"),
            event(2, UsageEventKind.PAUSED, packageName = "known.app"))
        val incomplete = listOf(
            listOf(event(3, UsageEventKind.RESUMED), event(4, UsageEventKind.RESUMED), event(5, UsageEventKind.PAUSED)),
            listOf(event(5, UsageEventKind.PAUSED)),
            listOf(event(3, UsageEventKind.RESUMED), event(5, UsageEventKind.STARTUP)),
        )
        for (events in incomplete) {
            val result = UsageEventReducer.reduce(valid + events, start, start + 10 * 60_000, zone)
            assertEquals("Another app's incomplete sessions must not discard valid usage", 2 * 60_000L,
                result.millisFor(date, "known.app"))
            assertNull("Incomplete sessions cannot supply a daily-limit reading", result.millisFor(date, app))
            assertEquals(0L, result.millisFor(date, "unused.app"))
        }
    }

    @Test fun `overlapping ambiguous apps retain their own uncertain dates`() {
        val result = UsageEventReducer.reduce(listOf(
            event(1435, UsageEventKind.RESUMED), event(1436, UsageEventKind.RESUMED),
            event(1441, UsageEventKind.RESUMED, packageName = "other.app"),
            event(1442, UsageEventKind.RESUMED, packageName = "other.app"),
            event(1445, UsageEventKind.SCREEN_OFF),
        ), start, start + 1450 * 60_000, zone)
        val first = LocalDate.of(2026, 10, 19)
        assertNull(result.millisFor(first, app))
        assertEquals(0L, result.millisFor(first, "other.app"))
        assertNull(result.millisFor(first.plusDays(1), app))
        assertNull(result.millisFor(first.plusDays(1), "other.app"))
        assertEquals(0L, result.millisFor(first.plusDays(1), "unused.app"))
    }

    @Test fun `ambiguous multi instance sessions carry across midnight until a system close`() {
        val result = UsageEventReducer.reduce(listOf(
            event(1435, UsageEventKind.RESUMED), event(1436, UsageEventKind.RESUMED), event(1437, UsageEventKind.PAUSED),
            event(1445, UsageEventKind.SCREEN_OFF),
            event(2881, UsageEventKind.RESUMED), event(2885, UsageEventKind.PAUSED),
        ), start, start + 2890 * 60_000, zone)
        assertTrue(LocalDate.of(2026, 10, 19) in result.uncertainDays)
        assertTrue(LocalDate.of(2026, 10, 20) in result.uncertainDays)
        assertFalse(LocalDate.of(2026, 10, 21) in result.uncertainDays)
        assertEquals(4 * 60_000L, result.millisByDate.getValue(LocalDate.of(2026, 10, 21)).getValue(app))
    }

    @Test fun `transient windows retain the underlying target but activities do not`() {
        val keyboards = setOf("keyboard.app")
        assertTrue(ForegroundWindows.isTransient("keyboard.app", keyboards))
        assertTrue(ForegroundWindows.isTransient("com.android.systemui", keyboards))
        assertTrue(ForegroundWindows.isTransient("android", keyboards))
        assertFalse(ForegroundWindows.isTransient(app, keyboards))
        assertFalse(ForegroundWindows.isTransient("com.android.settings", keyboards))
        assertFalse(ForegroundWindows.isTransient("dev.blackwhite.phone", keyboards))
    }

    @Test fun `known session is clipped to query boundaries`() {
        val result = UsageEventReducer.reduce(listOf(event(-5, UsageEventKind.RESUMED), event(3, UsageEventKind.PAUSED)),
            start, start + 10 * 60_000, zone)
        assertEquals(3 * 60_000L, result.millisByDate.values.single().getValue(app))
    }

    @Test fun `unknown shutdown is never counted as powered off usage`() {
        val result = UsageEventReducer.reduce(listOf(event(0, UsageEventKind.RESUMED), event(50, UsageEventKind.STARTUP)),
            start, start + 60 * 60_000, zone)
        assertTrue(result.millisByDate.isEmpty())
        assertTrue(LocalDate.of(2026, 10, 19) in result.uncertainDays)
    }

    @Test fun `unmatched pause marks missing history instead of zero`() {
        val result = UsageEventReducer.reduce(listOf(event(5, UsageEventKind.PAUSED)), start, start + 10 * 60_000, zone)
        assertTrue(LocalDate.of(2026, 10, 19) in result.uncertainDays)
        val before = UsageEventReducer.reduce(listOf(event(-5, UsageEventKind.PAUSED)), start, start + 10 * 60_000, zone)
        assertTrue(before.uncertainDays.isEmpty())
    }

    @Test fun `daily splitting uses real daylight saving boundaries`() {
        listOf("2026-03-28T23:30:00+01:00" to 150, "2026-10-24T23:30:00+02:00" to 270).forEach { (date, secondDayMinutes) ->
            val from = ZonedDateTime.parse("$date[Europe/Amsterdam]")
            val until = from.toLocalDate().plusDays(1).atTime(3, 30).atZone(zone)
            val result = UsageEventReducer.reduce(listOf(
                RecordedUsageEvent(from.toInstant().toEpochMilli(), UsageEventKind.RESUMED, app, "Main"),
                RecordedUsageEvent(until.toInstant().toEpochMilli(), UsageEventKind.PAUSED, app, "Main"),
            ), from.toInstant().toEpochMilli(), until.toInstant().toEpochMilli(), zone)
            assertEquals(30 * 60_000L, result.millisByDate.getValue(from.toLocalDate()).getValue(app))
            assertEquals(secondDayMinutes * 60_000L, result.millisByDate.getValue(from.toLocalDate().plusDays(1)).getValue(app))
        }
    }

    @Test fun `the daily average leaves out skipped apps and days without other time`() {
        val day = 24 * 60L
        val result = UsageEventReducer.reduce(listOf(
            event(0, UsageEventKind.RESUMED), event(60, UsageEventKind.PAUSED),
            event(60, UsageEventKind.RESUMED, packageName = "home.app"), event(90, UsageEventKind.PAUSED, packageName = "home.app"),
            event(day, UsageEventKind.RESUMED), event(day + 180, UsageEventKind.PAUSED),
            event(2 * day, UsageEventKind.RESUMED, packageName = "home.app"), event(2 * day + 30, UsageEventKind.PAUSED, packageName = "home.app"),
        ), start, start + 3 * day * 60_000, zone)
        assertEquals("Two hours a day: one and three, without the Home app or its day", 120 * 60_000L, result.averageDailyMillis(setOf("home.app")))
        assertNull(result.averageDailyMillis(setOf(app, "home.app")))
    }
}
