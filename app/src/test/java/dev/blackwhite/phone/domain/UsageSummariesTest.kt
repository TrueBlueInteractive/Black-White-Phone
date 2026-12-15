/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.domain

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.TimeZone
import org.junit.Assert.*
import org.junit.Test

class UsageSummariesTest {
    private val now = Instant.parse("2026-10-21T12:00:00Z")
    private val week = Duration.ofDays(7).toMillis()
    private val start = now.minus(Duration.ofDays(21)).toEpochMilli()
    private fun record(from: Long, total: Long = 7 * 3_600_000L, pkg: String = "example.app") =
        RecordedUsageStat(pkg, from, from + week - 1, total)
    private fun records(previous: Long = 14 * 3_600_000L, latest: Long = 10 * 3_600_000L + 30 * 60_000L) = listOf(
        record(start, previous), record(start + week, latest),
        record(start + 2 * week).copy(lastTimestamp = now.toEpochMilli()),
    )
    private fun periods(records: List<RecordedUsageStat> = records()) = UsageSummaries.fromAndroid(records, now)
    private fun compare(records: List<RecordedUsageStat> = records()) = UsageSummaries.compare(periods(records))

    @Test fun `comparison uses reported weekly buckets as daily averages`() {
        val result = compare()
        assertEquals(2 * 3_600_000L, result.previous!!.averageDailyMillis)
        assertEquals(90 * 60_000L, result.latest!!.averageDailyMillis)
        assertEquals(-30 * 60_000L, result.changeMillis)
        assertEquals(-25.0, result.percentageChange!!, 0.000001)
        assertEquals(Instant.ofEpochMilli(start), result.previous.start)
        assertEquals(Instant.ofEpochMilli(start + 2 * week), result.latest.end)
    }

    @Test fun `increased usage remains a positive change`() {
        val result = compare(records(previous = 7 * 60_000L, latest = 14 * 60_000L))
        assertEquals(60_000L, result.changeMillis)
        assertEquals(100.0, result.percentageChange!!, 0.000001)
    }

    @Test fun `recorded zero baseline keeps absolute change without a percent`() {
        val result = compare(records(previous = 0, latest = 7 * 60_000L))
        assertEquals(60_000L, result.changeMillis)
        assertNull(result.percentageChange)
        assertEquals(0L, result.previous!!.averageDailyMillis)
    }

    @Test fun `active bucket is excluded and an absent older week is not zero`() {
        val result = periods()
        assertEquals(2, result.size)
        assertEquals(Instant.ofEpochMilli(start + week), result.last().start)
        assertTrue(periods(emptyList()).isEmpty())
        assertNull(compare(records().drop(1)).changeMillis)
    }

    @Test fun `multiple package totals are counted once per native interval`() {
        val result = periods(records() + record(start, 7 * 3_600_000L, "other.app"))
        assertEquals(21 * 3_600_000L, result.first().totalMillis)
        assertEquals(3 * 3_600_000L, result.first().averageDailyMillis)
    }

    @Test fun `launcher foreground time does not inflate totals or comparisons`() {
        val launcher = records(previous = week, latest = week).map { it.copy(packageName = "launcher.app") }
        val result = UsageSummaries.fromAndroid(records() + launcher, now, excludedPackageName = "launcher.app")
        assertEquals(periods(), result)
        assertEquals(-30 * 60_000L, UsageSummaries.compare(result).changeMillis)
    }

    @Test fun `launcher-only weeks retain their boundaries with zero app usage`() {
        val native = records().map { it.copy(packageName = "launcher.app") }
        val result = UsageSummaries.fromAndroid(native, now, excludedPackageName = "launcher.app")
        assertEquals(periods().map { it.start to it.end }, result.map { it.start to it.end })
        assertTrue(result.all { it.totalMillis == 0L && it.averageDailyMillis == 0L })
    }

    @Test fun `app history excludes other packages and compares the same native weeks`() {
        val native = records() + record(start, 7 * 3_600_000L, "other.app")
        val result = UsageSummaries.fromAndroid(native, now, "example.app")
        assertEquals(periods(), result)
        assertEquals(-30 * 60_000L, UsageSummaries.compare(result).changeMillis)
    }

    @Test fun `missing app weeks retain global boundaries without inventing zero usage`() {
        val native = records() + record(start, 0L, "other.app")
        val result = UsageSummaries.fromAndroid(native, now, "other.app")
        assertEquals(periods().map { it.start to it.end }, result.map { it.start to it.end })
        assertEquals(0L, result.first().totalMillis)
        assertNull(result.last().totalMillis)
        assertNull(UsageSummaries.compare(result).changeMillis)
        assertTrue(UsageSummaries.fromAndroid(native, now, "missing.app").all { it.totalMillis == null })
    }

    @Test fun `invalid app records stay unavailable without affecting another app`() {
        val native = records() + record(start, -1L, "other.app")
        assertNull(UsageSummaries.fromAndroid(native, now, "other.app").first().totalMillis)
        assertEquals(periods(), UsageSummaries.fromAndroid(native, now, "example.app"))
    }

    @Test fun `duplicate package records leave a gap and cannot inflate usage`() {
        val duplicate = records() + records()[1]
        assertNull(periods(duplicate)[1].totalMillis)
        assertNull(compare(duplicate).changeMillis)
    }

    @Test fun `negative and out of bounds native durations are unavailable`() {
        listOf(-1L, week + 1L, Long.MAX_VALUE).forEach { invalid ->
            val broken = records().mapIndexed { index, record -> if (index == 1) record.copy(foregroundMillis = invalid) else record }
            assertNull(periods(broken)[1].totalMillis)
            assertNull(compare(broken).changeMillis)
        }
        val future = records().mapIndexed { index, record -> if (index == 1) record.copy(lastTimestamp = now.plusSeconds(1).toEpochMilli()) else record }
        assertNull(compare(future).changeMillis)
    }

    @Test fun `invalid latest intervals are never skipped to find a flattering comparison`() {
        val history = (0L..3L).map { offset -> record(start - week + offset * week) }
        val broken = history.mapIndexed { index, record -> if (index == 2) record.copy(foregroundMillis = -1L) else record }
        assertNull(compare(broken).changeMillis)
    }

    @Test fun `missing weeks and truncated initial intervals cannot become comparable averages`() {
        val missing = listOf(record(start - week), record(start + week), records().last())
        assertNull(periods(missing).first().averageDailyMillis)
        assertNull(compare(missing).changeMillis)
        val partial = periods().first().copy(end = Instant.ofEpochMilli(start + week / 2))
        assertNull(partial.averageDailyMillis)
        assertNull(UsageSummaries.compare(listOf(partial, periods().last())).changeMillis)
    }

    @Test fun `slightly delayed native rollover uses its actual duration`() {
        val first = UsagePeriod(Instant.ofEpochMilli(start), Instant.ofEpochMilli(start + week + Duration.ofHours(12).toMillis()), 15 * 60_000L)
        assertEquals(2 * 60_000L, first.averageDailyMillis)
    }

    @Test fun `native elapsed weeks stay comparable across clock changes without accepting partial weeks`() {
        val originalZone = TimeZone.getDefault()
        val zone = ZoneId.of("Europe/Amsterdam")
        try {
            TimeZone.setDefault(TimeZone.getTimeZone(zone))
            for (date in listOf(LocalDate.of(2026, 3, 23), LocalDate.of(2026, 10, 19))) {
                val from = date.atStartOfDay(zone).toInstant()
                val until = from.plus(Duration.ofDays(7))
                val period = UsagePeriod(from, until, week / 24)
                assertEquals("A complete native week spanning $date", 3_600_000L, period.averageDailyMillis)
                assertNull("A truncated native week spanning $date", period.copy(end = until.minusMillis(1)).averageDailyMillis)
                assertNotNull(period.copy(end = from.plus(Duration.ofDays(8))).averageDailyMillis)
                assertNull(period.copy(end = from.plus(Duration.ofDays(8)).plusMillis(1)).averageDailyMillis)
                val previous = UsagePeriod(from.minus(Duration.ofDays(7)), from, week / 24)
                assertEquals(0L, UsageSummaries.compare(listOf(previous, period)).changeMillis)
            }
        } finally { TimeZone.setDefault(originalZone) }
    }

    @Test fun `disconnected and duplicate periods cannot compare`() {
        val native = periods()
        assertNull(UsageSummaries.compare(native + native.last()).changeMillis)
        assertNull(UsageSummaries.compare(listOf(native.first().copy(end = native.first().end.minusSeconds(1)), native.last())).changeMillis)
    }
}
