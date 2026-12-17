/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.platform

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class UsageEventKind { RESUMED, PAUSED, STOPPED, SCREEN_OFF, KEYGUARD_SHOWN, SHUTDOWN, STARTUP }

data class RecordedUsageEvent(val timestamp: Long, val kind: UsageEventKind, val packageName: String = "", val activityName: String = "")

data class UsageReduction(
    val millisByDate: Map<LocalDate, Map<String, Long>>,
    val uncertainPackagesByDate: Map<LocalDate, Set<String>>,
    val activePackages: Set<String>,
) {
    val uncertainDays: Set<LocalDate> get() = uncertainPackagesByDate.keys
    fun millisFor(date: LocalDate, packageName: String): Long? =
        if (packageName in uncertainPackagesByDate[date].orEmpty()) null else millisByDate[date]?.get(packageName) ?: 0L

    /** Average time a day over the days with any time once [skipped] packages are left out; null when none has. */
    fun averageDailyMillis(skipped: Set<String>): Long? = millisByDate.values
        .map { day -> day.filterKeys { it !in skipped }.values.sum() }
        .filter { it > 0L }
        .takeIf { it.isNotEmpty() }?.let { it.sum() / it.size }
}

/** Union of resumed activities per package; different packages may overlap in multi-window. */
object UsageEventReducer {
    fun reduce(events: List<RecordedUsageEvent>, startMillis: Long, endMillis: Long, zone: ZoneId): UsageReduction {
        require(endMillis >= startMillis)
        val totals = mutableMapOf<LocalDate, MutableMap<String, Long>>()
        val activities = mutableMapOf<String, MutableSet<String>>()
        val pendingStops = mutableMapOf<Pair<String, String>, Int>()
        val opened = mutableMapOf<String, Long>()
        val seen = mutableSetOf<String>()
        val uncertain = mutableMapOf<LocalDate, MutableSet<String>>()
        val ambiguousFrom = mutableMapOf<String, Long>()

        fun add(packageName: String, from: Long, until: Long) {
            var cursor = maxOf(from, startMillis)
            val finish = minOf(until, endMillis)
            while (cursor < finish) {
                val date = Instant.ofEpochMilli(cursor).atZone(zone).toLocalDate()
                val boundary = minOf(date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(), finish)
                val day = totals.getOrPut(date) { mutableMapOf() }
                day[packageName] = (day[packageName] ?: 0L) + boundary - cursor
                cursor = boundary
            }
        }

        fun markAmbiguousUntil(time: Long, unresolved: Boolean = false) {
            ambiguousFrom.forEach { (packageName, from) ->
                val begin = maxOf(from, startMillis)
                val finish = minOf(time, endMillis)
                if (begin < finish) {
                    var date = Instant.ofEpochMilli(begin).atZone(zone).toLocalDate()
                    val last = Instant.ofEpochMilli(finish - 1L).atZone(zone).toLocalDate()
                    while (date <= last) {
                        uncertain.getOrPut(date) { mutableSetOf() } += packageName
                        date = date.plusDays(1)
                    }
                }
                if (unresolved && from <= endMillis) {
                    val date = Instant.ofEpochMilli(endMillis).atZone(zone).toLocalDate()
                    uncertain.getOrPut(date) { mutableSetOf() } += packageName
                }
            }
            ambiguousFrom.clear()
        }

        fun closeAll(time: Long, unresolved: Boolean = false) {
            markAmbiguousUntil(time, unresolved)
            opened.forEach { (packageName, from) -> add(packageName, from, time) }
            opened.clear()
            activities.clear()
        }

        for (event in events.sortedBy { it.timestamp }) {
            if (event.timestamp > endMillis) break
            val packageName = event.packageName
            when (event.kind) {
                UsageEventKind.RESUMED -> if (packageName.isNotBlank()) {
                    seen += packageName
                    val active = activities.getOrPut(packageName) { mutableSetOf() }
                    // Public usage events lack instance IDs; duplicate classes cannot prove when every instance pauses.
                    if (event.activityName in active) ambiguousFrom.putIfAbsent(packageName, event.timestamp)
                    if (active.isEmpty()) opened[packageName] = event.timestamp
                    active += event.activityName
                }
                UsageEventKind.PAUSED, UsageEventKind.STOPPED -> if (packageName.isNotBlank()) {
                    val activity = packageName to event.activityName
                    if (event.kind == UsageEventKind.PAUSED) {
                        pendingStops[activity] = (pendingStops[activity] ?: 0) + 1
                    } else {
                        // A paused instance can stop after another instance of its class resumes.
                        val pending = pendingStops[activity] ?: 0
                        if (pending > 0) {
                            if (pending == 1) pendingStops.remove(activity) else pendingStops[activity] = pending - 1
                            continue
                        }
                    }
                    if (event.kind == UsageEventKind.PAUSED && packageName !in seen && event.timestamp >= startMillis) {
                        var date = Instant.ofEpochMilli(startMillis).atZone(zone).toLocalDate()
                        val last = Instant.ofEpochMilli(event.timestamp).atZone(zone).toLocalDate()
                        while (date <= last) {
                            uncertain.getOrPut(date) { mutableSetOf() } += packageName
                            date = date.plusDays(1)
                        }
                    }
                    seen += packageName
                    val active = activities[packageName]
                    active?.remove(event.activityName)
                    if (active?.isEmpty() == true) {
                        opened.remove(packageName)?.let { add(packageName, it, event.timestamp) }
                        activities.remove(packageName)
                    }
                }
                UsageEventKind.SCREEN_OFF, UsageEventKind.KEYGUARD_SHOWN -> closeAll(event.timestamp)
                UsageEventKind.SHUTDOWN -> closeAll(event.timestamp)
                UsageEventKind.STARTUP -> {
                    markAmbiguousUntil(event.timestamp)
                    // A missing shutdown leaves an unknown session end, never count the powered-off interval.
                    if (event.timestamp >= startMillis) {
                        opened.forEach { (pkg, from) ->
                            var date = Instant.ofEpochMilli(maxOf(startMillis, from)).atZone(zone).toLocalDate()
                            val last = Instant.ofEpochMilli(event.timestamp).atZone(zone).toLocalDate()
                            while (date <= last) {
                                uncertain.getOrPut(date) { mutableSetOf() } += pkg
                                date = date.plusDays(1)
                            }
                        }
                    }
                    opened.clear()
                    activities.clear()
                    pendingStops.clear()
                    seen.clear()
                }
            }
        }
        val activePackages = opened.keys.toSet()
        closeAll(endMillis, unresolved = true)
        return UsageReduction(totals, uncertain, activePackages)
    }
}

