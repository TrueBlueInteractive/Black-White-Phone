/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.data

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.UserManager
import dev.blackwhite.phone.domain.RecordedUsageStat
import dev.blackwhite.phone.domain.UsagePeriod
import dev.blackwhite.phone.domain.UsageSummaries
import dev.blackwhite.phone.platform.FocusPermissions
import dev.blackwhite.phone.platform.RecordedUsageEvent
import dev.blackwhite.phone.platform.UsageEventKind
import dev.blackwhite.phone.platform.UsageEventReducer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class UsageSnapshot(
    val available: Boolean = false,
    val todayMillis: Map<String, Long> = emptyMap(),
    val unavailablePackages: Set<String> = emptySet(),
    val periods: List<UsagePeriod> = emptyList(),
    val historyAvailable: Boolean = false,
    val historyMessage: String? = null,
    val updatedAt: Instant = Instant.now(),
    val message: String? = null,
    // Live all-app usage since yesterday's local midnight; uncertain apps are excluded per day.
    val recentMillis: Map<String, Long> = emptyMap(),
    val weeklyStats: List<RecordedUsageStat> = emptyList(),
)

data class TodayUsage(val millis: Long, val isResumed: Boolean)

class UsageRepository(context: Context) {
    private val context = context.applicationContext

    suspend fun refresh(): UsageSnapshot = withContext(Dispatchers.IO) {
        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        val today = now.atZone(zone).toLocalDate()
        context.deleteSharedPreferences("usage_history")
        if (!FocusPermissions.hasUsageAccess(context)) {
            val message = "Allow Usage access to see activity and enforce daily limits."
            return@withContext UsageSnapshot(updatedAt = now, historyMessage = message, message = message)
        }
        if (context.getSystemService(UserManager::class.java)?.isUserUnlocked != true) {
            val message = "Unlock your device to read usage records."
            return@withContext UsageSnapshot(updatedAt = now, historyMessage = message, message = message)
        }
        val historyFrom = today.minusDays(35).atStartOfDay(zone).toInstant().toEpochMilli()
        val native = readWeeklyStats(historyFrom, now.toEpochMilli())
        val records = readEvents(today.minusDays(2).atStartOfDay(zone).toInstant().toEpochMilli(), now.toEpochMilli())
        val reduction = records?.takeIf { it.isNotEmpty() }?.let {
            UsageEventReducer.reduce(it, today.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(), now.toEpochMilli(), zone)
        }
        val unavailablePackages = reduction?.uncertainPackagesByDate?.get(today).orEmpty()
        UsageSnapshot(
            available = reduction != null,
            todayMillis = reduction?.millisByDate?.get(today).orEmpty().filterKeys { it !in unavailablePackages },
            unavailablePackages = unavailablePackages,
            recentMillis = buildMap {
                reduction?.millisByDate?.forEach { (date, values) ->
                    values.forEach { (pkg, millis) ->
                        if (pkg !in reduction.uncertainPackagesByDate[date].orEmpty()) put(pkg, (get(pkg) ?: 0L) + millis)
                    }
                }
            },
            periods = native?.let { UsageSummaries.fromAndroid(it, now, excludedPackageName = context.packageName) }.orEmpty(),
            weeklyStats = native.orEmpty(),
            historyAvailable = native != null,
            historyMessage = if (native == null) "Android usage statistics are unavailable. Try again after unlocking your device." else null,
            updatedAt = now,
            message = when {
                reduction == null -> "Android has not supplied recent usage events. Daily limits cannot be checked reliably yet."
                unavailablePackages.isNotEmpty() -> "Some apps have incomplete session records today. Their daily limits cannot be checked reliably yet."
                else -> null
            },
        )
    }

    /**
     * Phone time a day over the last seven whole days: the time apps were on screen, leaving out the Home screen app,
     * this app and the system UI. Null without Usage access or records.
     */
    suspend fun averageDailyMillis(): Long? = withContext(Dispatchers.IO) {
        if (!FocusPermissions.hasUsageAccess(context) || context.getSystemService(UserManager::class.java)?.isUserUnlocked != true) return@withContext null
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val from = today.minusDays(7).atStartOfDay(zone).toInstant().toEpochMilli()
        val until = today.atStartOfDay(zone).toInstant().toEpochMilli()
        // Read from a day earlier, so an app already open when the week starts counts from its start.
        val events = readEvents(today.minusDays(8).atStartOfDay(zone).toInstant().toEpochMilli(), until)
            ?.takeIf { it.isNotEmpty() } ?: return@withContext null
        val home = context.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        UsageEventReducer.reduce(events, from, until, zone).averageDailyMillis(setOfNotNull(home, context.packageName, "com.android.systemui"))
    }

    suspend fun todayUsage(packageName: String): Long? = todayReading(packageName)?.millis

    suspend fun todayReading(packageName: String): TodayUsage? = withContext(Dispatchers.IO) {
        if (!FocusPermissions.hasUsageAccess(context) || context.getSystemService(UserManager::class.java)?.isUserUnlocked != true) return@withContext null
        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        val today = now.atZone(zone).toLocalDate()
        val from = today.minusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()
        val records = readEvents(from, now.toEpochMilli()) ?: return@withContext null
        if (records.isEmpty()) return@withContext null
        val result = UsageEventReducer.reduce(records, today.atStartOfDay(zone).toInstant().toEpochMilli(), now.toEpochMilli(), zone)
        result.millisFor(today, packageName)?.let { TodayUsage(it, packageName in result.activePackages) }
    }

    suspend fun foregroundPackage(): String? = withContext(Dispatchers.IO) {
        if (!FocusPermissions.hasUsageAccess(context)) return@withContext null
        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        val from = now.atZone(zone).toLocalDate().minusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()
        val events = readEvents(from, now.toEpochMilli()) ?: return@withContext null
        val active = UsageEventReducer.reduce(events, from, now.toEpochMilli(), zone).activePackages
        events.lastOrNull { it.kind == UsageEventKind.RESUMED && it.packageName in active }?.packageName
    }

    private fun readEvents(from: Long, until: Long): List<RecordedUsageEvent>? = try {
        val events = context.getSystemService(UsageStatsManager::class.java)?.queryEvents(from, until)
        if (events == null) null else buildList {
            val event = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                val kind = when (event.eventType) {
                    UsageEvents.Event.ACTIVITY_RESUMED -> UsageEventKind.RESUMED
                    UsageEvents.Event.ACTIVITY_PAUSED -> UsageEventKind.PAUSED
                    UsageEvents.Event.ACTIVITY_STOPPED -> UsageEventKind.STOPPED
                    UsageEvents.Event.SCREEN_NON_INTERACTIVE -> UsageEventKind.SCREEN_OFF
                    UsageEvents.Event.KEYGUARD_SHOWN -> UsageEventKind.KEYGUARD_SHOWN
                    UsageEvents.Event.DEVICE_SHUTDOWN -> UsageEventKind.SHUTDOWN
                    UsageEvents.Event.DEVICE_STARTUP -> UsageEventKind.STARTUP
                    else -> null
                }
                if (kind != null) add(RecordedUsageEvent(event.timeStamp, kind, event.packageName.orEmpty(), event.className.orEmpty()))
            }
        }
    } catch (_: SecurityException) { null } catch (_: IllegalStateException) { null }

    private fun readWeeklyStats(from: Long, until: Long): List<RecordedUsageStat>? = try {
        context.getSystemService(UsageStatsManager::class.java)
            ?.queryUsageStats(UsageStatsManager.INTERVAL_WEEKLY, from, until)?.map {
                RecordedUsageStat(it.packageName.orEmpty(), it.firstTimeStamp, it.lastTimeStamp, it.totalTimeInForeground)
            }
    } catch (_: SecurityException) { null } catch (_: IllegalStateException) { null }
}
