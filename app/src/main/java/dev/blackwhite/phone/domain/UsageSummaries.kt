/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.domain

import java.time.Instant

/** A native weekly aggregate, before grouping its packages into one chart value. */
data class RecordedUsageStat(
    val packageName: String,
    val firstTimestamp: Long,
    val lastTimestamp: Long,
    val foregroundMillis: Long,
)

object UsageSummaries {
    fun fromAndroid(records: List<RecordedUsageStat>, now: Instant, packageName: String? = null,
        excludedPackageName: String? = null): List<UsagePeriod> {
        val buckets = records.groupBy { it.firstTimestamp }.toSortedMap()
        // A successor establishes a closed native bucket; the final bucket is still in progress.
        return buckets.keys.zipWithNext { from, until ->
            val native = buckets.getValue(from).filter { packageName == null || it.packageName == packageName }
            val valid = native.isNotEmpty() && from >= 0L && until <= now.toEpochMilli() &&
                native.map { it.packageName }.distinct().size == native.size && native.all {
                    it.packageName.isNotBlank() && it.lastTimestamp in from..until &&
                        it.foregroundMillis in 0L..(until - from)
                }
            val total = if (valid) runCatching {
                native.filterNot { it.packageName == excludedPackageName }
                    .fold(0L) { sum, record -> Math.addExact(sum, record.foregroundMillis) }
            }.getOrNull() else null
            UsagePeriod(Instant.ofEpochMilli(from), Instant.ofEpochMilli(until), total)
        }.takeLast(4)
    }

    fun compare(periods: List<UsagePeriod>): WeeklyComparison {
        val ordered = periods.sortedBy { it.start }
        val latest = ordered.lastOrNull()
        val previous = ordered.dropLast(1).lastOrNull()
        val before = previous?.averageDailyMillis
        val after = latest?.averageDailyMillis
        val contiguous = previous != null && latest != null && previous.end == latest.start &&
            ordered.count { it.start == previous.start } == 1 &&
            ordered.count { it.start == latest.start } == 1
        val change = if (contiguous && before != null && after != null) after - before else null
        return WeeklyComparison(previous, latest, change,
            if (change != null && before != null && before > 0L) change.toDouble() / before * 100.0 else null)
    }
}
