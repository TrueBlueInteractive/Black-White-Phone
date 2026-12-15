/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.domain

import kotlin.math.roundToInt

enum class SetupPermission { HOME, USAGE, APP_LIMITS, DO_NOT_DISTURB }

/**
 * What the person came for. First run asks only for the access in [permissions], then opens the goal's
 * feature. Feed blocking and Focus app blocking ask for their own access when they start.
 */
enum class OnboardingGoal(val title: String, val action: String, val permissions: Set<SetupPermission>) {
    FEEDS("Stop Reels and Shorts", "Stop Reels and Shorts", emptySet()),
    BLOCK_APPS("Block distracting apps", "Block my apps now", emptySet()),
    LIMITS("Limit app time", "Set a daily limit", setOf(SetupPermission.USAGE, SetupPermission.APP_LIMITS)),
    HOME("Black & white Home screen", "Choose my favorites", setOf(SetupPermission.HOME));

    /** Setup screens first run leaves out for this goal. */
    val skippedPermissions: Set<SetupPermission> get() = SetupPermission.entries.toSet() - permissions
}

/** Whole 24-hour days in a year that this much time a day adds up to. */
fun fullDaysPerYear(minutesPerDay: Int): Int = (minutesPerDay * 365 / 1440.0).roundToInt()

fun nextSetupPermission(seen: Set<SetupPermission>, previouslyGranted: Set<SetupPermission>,
    granted: Set<SetupPermission>): SetupPermission? = SetupPermission.entries.firstOrNull {
    it !in granted && (it !in seen || it in previouslyGranted)
}
