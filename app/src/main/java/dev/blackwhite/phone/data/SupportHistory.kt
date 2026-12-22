/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import dev.blackwhite.phone.domain.LauncherSettings
import dev.blackwhite.phone.platform.InfiniteFeedPages
import java.time.LocalDate

internal enum class SupportStep { DONATE, SHARE, REVIEW }

/** Separate from launcher settings so day changes never trigger a rule refresh. */
internal class SupportHistory(private val prefs: SharedPreferences) {
    constructor(context: Context) : this(context.getSharedPreferences("support_history", Context.MODE_PRIVATE))

    val hasTipped get() = prefs.getBoolean("tipped", false)
    val hasShared get() = prefs.getBoolean("shared", false)
    // Neither a listing handoff nor the Play API tells us whether a review was submitted.
    private val feedbackHandled get() = prefs.getBoolean("feedback", false) || prefs.getBoolean("reviewRequested", false)
    val finished get() = hasTipped && hasShared && feedbackHandled
    val remaining get() = buildList {
        if (!hasTipped) add(SupportStep.DONATE)
        if (!hasShared) add(SupportStep.SHARE)
        if (!feedbackHandled) add(SupportStep.REVIEW)
    }

    fun recordTip() = complete("tipped")
    fun recordShare() = complete("shared")
    fun recordFeedback() = complete("feedback")

    private fun complete(key: String) {
        if (prefs.getBoolean(key, false)) return
        prefs.edit { putBoolean(key, true) }
        if (finished) prefs.edit { remove("days").remove("start").remove("lastPrompt") }
    }

    fun start(today: Long = LocalDate.now().toEpochDay()) {
        if (!finished && !prefs.contains("start")) prefs.edit { putLong("start", today) }
    }

    /** Called only after a normal task has finished. Reserve before contacting Play,
     * even if the request later fails or Play's quota hides the dialog. */
    fun reservePlayReview(settings: LauncherSettings, today: Long = LocalDate.now().toEpochDay()): Boolean {
        if (!settings.onboarded || !settings.supportInvitationSeen || settings.nextGoals.isNotEmpty() || feedbackHandled)
            return false
        start(today)
        val first = prefs.getLong("start", today)
        val latest = maxOf(first, prefs.getLong("lastPrompt", first))
        if (today - latest < 7L) return false
        complete("reviewRequested")
        recordPrompt(today)
        return true
    }

    /** Count a protected day without retaining an app, window or feed identifier. */
    fun feedReady(settings: LauncherSettings, today: Long = LocalDate.now().toEpochDay()) =
        settings.feedSupportAllowed && InfiniteFeedPages.enabled(settings.blockInfiniteFeeds, settings.feedBlockingConsentVersion) &&
            activeDay(settings, today)

    /** Three separate days within a week, excluding the day of the initial invitation. */
    private fun activeDay(settings: LauncherSettings, today: Long): Boolean {
        if (!settings.onboarded || !settings.supportInvitationSeen || settings.nextGoals.isNotEmpty() || finished) return false
        start(today) // Existing installations may only have the original invitation flag.
        if (today <= prefs.getLong("start", today)) return false
        val lastPrompt = prefs.getLong("lastPrompt", prefs.getLong("start", today))
        if (today <= lastPrompt) return false
        val previous = prefs.getStringSet("days", emptySet()).orEmpty()
        val recent = (previous.mapNotNull { it.toLongOrNull() } + today)
            .filter { it > lastPrompt && it in (today - 6)..today }
            .distinct().sorted().takeLast(3).mapTo(mutableSetOf()) { it.toString() }
        if (recent != previous) prefs.edit { putStringSet("days", recent) }
        return recent.size == 3 && (!prefs.contains("lastPrompt") || today - lastPrompt >= 5)
    }

    /** A skip, Back or a partially completed flow gets the same pause as a successful one. */
    fun recordPrompt(today: Long = LocalDate.now().toEpochDay()) {
        if (!finished) prefs.edit { putLong("lastPrompt", today).remove("days") }
    }
}
