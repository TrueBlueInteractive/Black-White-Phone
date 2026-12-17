/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.domain

import kotlin.math.roundToInt

enum class SetupPermission { HOME, USAGE, APP_LIMITS, DO_NOT_DISTURB }

/**
 * What the person came for. First run asks only for the access in the ticked goals' [permissions], then opens
 * each goal's feature in turn. Feed blocking and Focus app blocking ask for their own access when they start.
 */
enum class OnboardingGoal(val title: String, val permissions: Set<SetupPermission>) {
    FEEDS("Stop Reels and Shorts", emptySet()),
    BLOCK_APPS("Block distracting apps", emptySet()),
    LIMITS("Limit app time", setOf(SetupPermission.USAGE, SetupPermission.APP_LIMITS)),
    HOME("Black & white Home screen", setOf(SetupPermission.HOME))
}

/** Setup screens first run leaves out for these goals. */
fun skippedPermissions(goals: Collection<OnboardingGoal>): Set<SetupPermission> =
    SetupPermission.entries.toSet() - goals.flatMap { it.permissions }.toSet()

/** Waking days in a year that this much time a day adds up to: 16 waking hours a day, after 8 hours of sleep. */
fun wakingDaysPerYear(minutesPerDay: Int): Int = (minutesPerDay * 365 / 960.0).roundToInt()

fun nextSetupPermission(seen: Set<SetupPermission>, previouslyGranted: Set<SetupPermission>,
    granted: Set<SetupPermission>): SetupPermission? = SetupPermission.entries.firstOrNull {
    it !in granted && (it !in seen || it in previouslyGranted)
}
