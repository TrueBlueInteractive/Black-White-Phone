/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.domain

import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

object FocusRules {
    fun isActive(schedule: BlockSchedule, now: ZonedDateTime): Boolean = schedule.enabled &&
        listOf(now.toLocalDate().minusDays(1), now.toLocalDate()).any { date ->
            schedule.weekdays.contains(date.dayOfWeek.value) && interval(schedule, date, now.zone).let {
                !now.isBefore(it.first) && now.isBefore(it.second)
            }
        }

    fun activeSchedules(packageName: String, now: ZonedDateTime, schedules: List<BlockSchedule>): List<BlockSchedule> =
        schedules.filter { packageName in it.packages && isActive(it, now) }

    fun nextScheduleChange(schedule: BlockSchedule, now: ZonedDateTime): ZonedDateTime? =
        if (!schedule.enabled) null else scheduleBoundaries(schedule, now)
            .sortedBy { it.toInstant() }
            .firstOrNull { isActive(schedule, it) != isActive(schedule, it.minusNanos(1)) }

    fun blockReason(
        packageName: String,
        now: ZonedDateTime,
        usageMillis: Long?,
        rules: Map<String, AppRule>,
        schedules: List<BlockSchedule>,
        focusSwitchPackages: Set<String> = emptySet(),
    ): BlockReason? {
        if (packageName in focusSwitchPackages) return BlockReason(BlockType.FOCUS_SWITCH, "Focus switch is on", null)
        val reason = currentReason(packageName, now, usageMillis, rules, schedules) ?: return null
        val midnight = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
        val boundaries = scheduleBoundaries(packageName, now, schedules) + (1L..8L).map {
            now.toLocalDate().plusDays(it).atStartOfDay(now.zone)
        }
        val available = boundaries.sortedBy { it.toInstant() }.firstOrNull { boundary ->
            currentReason(packageName, boundary, if (boundary.isBefore(midnight)) usageMillis else 0L, rules, schedules) == null
        }
        return BlockReason(reason.first, reason.second, available)
    }

    /** The caller rechecks this boundary only while a protected app is foreground. */
    fun nextChange(
        packageName: String,
        now: ZonedDateTime,
        usageMillis: Long?,
        rules: Map<String, AppRule>,
        schedules: List<BlockSchedule>,
    ): ZonedDateTime? {
        val boundaries = scheduleBoundaries(packageName, now, schedules).toMutableList()
        val limit = rules[packageName]?.dailyLimitMinutes ?: 0
        if (limit > 0) {
            boundaries += now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
            if (usageMillis != null && usageMillis >= 0) {
                val remaining = limit * 60_000L - usageMillis
                if (remaining > 0) boundaries += now.plus(Duration.ofMillis(remaining))
            }
        }
        return boundaries.minByOrNull { it.toInstant() }
    }

    private fun currentReason(
        packageName: String,
        now: ZonedDateTime,
        usageMillis: Long?,
        rules: Map<String, AppRule>,
        schedules: List<BlockSchedule>,
    ): Pair<BlockType, String>? {
        val limit = rules[packageName]?.dailyLimitMinutes ?: 0
        if (limit > 0 && usageMillis != null && usageMillis >= limit * 60_000L) {
            return BlockType.DAILY_LIMIT to "Daily limit reached"
        }
        val active = activeSchedules(packageName, now, schedules)
        return active.takeIf { it.isNotEmpty() }?.let {
            BlockType.SCHEDULE to it.joinToString(" · ") { schedule -> schedule.name }
        }
    }

    private fun scheduleBoundaries(
        packageName: String,
        now: ZonedDateTime,
        schedules: List<BlockSchedule>,
    ): List<ZonedDateTime> = schedules.filter { it.enabled && packageName in it.packages }.flatMap { scheduleBoundaries(it, now) }

    private fun scheduleBoundaries(schedule: BlockSchedule, now: ZonedDateTime): List<ZonedDateTime> =
        (-1L..8L).flatMap { offset ->
            val date = now.toLocalDate().plusDays(offset)
            if (date.dayOfWeek.value in schedule.weekdays) {
                interval(schedule, date, now.zone).toList().filter { it.isAfter(now) }
            } else emptyList()
        }

    private fun interval(schedule: BlockSchedule, date: LocalDate, zone: ZoneId): Pair<ZonedDateTime, ZonedDateTime> {
        val endDate = if (schedule.endMinute < schedule.startMinute) date.plusDays(1) else date
        return boundary(date, schedule.startMinute, zone, ending = false) to boundary(endDate, schedule.endMinute, zone, ending = true)
    }

    private fun boundary(date: LocalDate, minute: Int, zone: ZoneId, ending: Boolean): ZonedDateTime {
        val local = date.atTime(minute / 60, minute % 60)
        val transition = zone.rules.getTransition(local)
        // Skipped times use the first valid instant; repeated times cover both clock occurrences.
        val resolved = if (transition?.isGap == true) transition.dateTimeAfter.atZone(zone) else local.atZone(zone)
        return if (ending) resolved.withLaterOffsetAtOverlap() else resolved.withEarlierOffsetAtOverlap()
    }
}
