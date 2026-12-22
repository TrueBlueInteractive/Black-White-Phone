/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.data

import dev.blackwhite.phone.domain.AppRule
import dev.blackwhite.phone.domain.BlockSchedule
import dev.blackwhite.phone.domain.LauncherSettings
import dev.blackwhite.phone.domain.MemoryPreferences
import dev.blackwhite.phone.domain.OnboardingGoal
import dev.blackwhite.phone.platform.InfiniteFeedPages
import org.junit.Assert.*
import org.junit.Test

class SupportHistoryTest {
    private val memory = MemoryPreferences()
    private val history = SupportHistory(memory.preferences)
    private val setup = LauncherSettings(onboarded = true, supportInvitationSeen = true)
    private val feeds = setup.copy(blockInfiniteFeeds = true,
        feedBlockingConsentVersion = InfiniteFeedPages.CONSENT_VERSION, feedSupportAllowed = true)

    @Test fun nativeReviewWaitsAWeekAfterSetupAndCannotBeReplayed() {
        assertFalse(history.reservePlayReview(setup.copy(onboarded = false), 90))
        assertFalse(history.reservePlayReview(setup.copy(supportInvitationSeen = false), 91))
        assertFalse(history.reservePlayReview(setup.copy(nextGoals = listOf(OnboardingGoal.HOME)), 92))
        assertTrue(memory.values.isEmpty())
        // An older installation with just the invitation flag starts here.
        assertFalse(history.reservePlayReview(setup, 100))
        assertFalse(history.reservePlayReview(setup, 99))
        assertFalse(history.reservePlayReview(setup, 106))
        assertTrue(history.reservePlayReview(setup, 107))
        val reopened = SupportHistory(memory.preferences)
        assertFalse(reopened.reservePlayReview(setup, 107))
        assertFalse(reopened.reservePlayReview(setup, 500))
        assertEquals(listOf(SupportStep.DONATE, SupportStep.SHARE), reopened.remaining)
        assertFalse(memory.values.containsKey("feedback"))
    }

    @Test fun supportAndReviewNeverCompeteAndPriorFeedbackSuppressesPlay() {
        history.start(100)
        history.recordPrompt(107)
        assertFalse(history.reservePlayReview(setup, 113))
        history.recordFeedback()
        assertFalse(history.reservePlayReview(setup, 200))
        assertFalse(memory.values.containsKey("reviewRequested"))
    }

    @Test fun reviewConsumesTheSupportCooldownWithoutInferringASubmission() {
        history.start(100)
        history.recordPrompt(108)
        for (day in 109L..110L) assertFalse(history.feedReady(feeds, day))
        assertTrue(history.reservePlayReview(setup, 115))
        assertFalse(memory.values.containsKey("days"))
        for (day in 115L..119L) assertFalse(history.feedReady(feeds, day))
        assertTrue(history.feedReady(feeds, 120))
        history.recordTip()
        history.recordShare()
        assertTrue(history.finished)
        assertEquals(mapOf<String, Any>("tipped" to true, "shared" to true, "reviewRequested" to true), memory.values)
    }

    @Test fun aReviewOpportunityCanBeTheLastRemainingStep() {
        history.start(100)
        history.recordTip()
        history.recordShare()
        assertTrue(history.reservePlayReview(setup, 107))
        assertTrue(history.finished)
        assertFalse(history.feedReady(feeds, 120))
        assertFalse(memory.values.containsKey("lastPrompt"))
        assertFalse(memory.values.containsKey("start"))
    }

    @Test fun threeDistinctActiveDaysWithinAWeekExcludeTheInitialOffer() {
        history.start(100)
        repeat(5) { assertFalse(history.feedReady(feeds, 100)) }
        repeat(5) { assertFalse(history.feedReady(feeds, 101)) }
        assertFalse(history.feedReady(feeds, 104))
        val reopened = SupportHistory(memory.preferences)
        assertTrue(reopened.feedReady(feeds, 107))
    }

    @Test fun olderActivityFallsOutOfTheRollingWeek() {
        history.start(100)
        assertFalse(history.feedReady(feeds, 101))
        assertFalse(history.feedReady(feeds, 105))
        assertFalse(history.feedReady(feeds, 108))
        assertTrue(history.feedReady(feeds, 111))
    }

    @Test fun incompleteSetupOrUnseenInvitationNeverStartsTracking() {
        for (day in 100L..106L) {
            assertFalse(history.feedReady(feeds.copy(onboarded = false), day))
            assertFalse(history.feedReady(feeds.copy(supportInvitationSeen = false), day))
            assertFalse(history.feedReady(feeds.copy(nextGoals = listOf(OnboardingGoal.HOME)), day))
        }
        assertTrue(memory.values.isEmpty())
    }

    @Test fun missingConsentAndStaleOrDisabledFeedBlockingDoNotCount() {
        history.start(100)
        val before = memory.values.toMap()
        assertFalse(history.feedReady(feeds.copy(feedSupportAllowed = false), 101))
        assertFalse(history.feedReady(feeds.copy(feedBlockingConsentVersion = 1), 102))
        assertFalse(history.feedReady(feeds.copy(blockInfiniteFeeds = false), 103))
        assertEquals(before, memory.values)
        assertFalse(history.feedReady(feeds, 104))
        assertFalse(history.feedReady(feeds, 105))
        assertTrue(history.feedReady(feeds, 106))
    }

    @Test fun focusRulesAloneNeverStartSupportTracking() {
        val basic = setup.copy(focusConsent = true)
        val focus = basic.copy(focusSwitchEnabled = true, focusSwitchBlockApps = true,
            focusSwitchPackages = setOf("app"))
        val schedule = BlockSchedule("id", "Work", setOf("app"), setOf(1), 540, 1020)
        val scheduled = basic.copy(schedules = listOf(schedule))
        val limited = basic.copy(rules = mapOf("app" to AppRule(dailyLimitMinutes = 15)))
        for (settings in listOf(setup, focus, scheduled, limited)) {
            for (day in 100L..106L) assertFalse(history.feedReady(settings, day))
        }
        assertTrue(memory.values.isEmpty())
    }

    @Test fun legacyInstallationWithOnlyTheOriginalInvitationStartsFromToday() {
        assertFalse(history.feedReady(feeds, 100))
        assertFalse(history.feedReady(feeds, 101))
        assertFalse(history.feedReady(feeds, 102))
        assertTrue(history.feedReady(feeds, 103))
    }

    @Test fun skipWaitsForFiveDaysAndThreeFreshActiveDaysWithoutRepeatingOnReturn() {
        history.start(100)
        for (day in 101L..103L) history.feedReady(feeds, day)
        history.recordPrompt(103)
        for (day in 103L..107L) assertFalse(history.feedReady(feeds, day))
        assertTrue(SupportHistory(memory.preferences).feedReady(feeds, 108))
        history.recordPrompt(108)
        assertFalse(history.feedReady(feeds, 120))
        assertFalse(history.feedReady(feeds, 125))
        assertTrue(history.feedReady(feeds, 126))
        assertFalse(history.finished)
        assertEquals(SupportStep.entries, history.remaining)
    }

    @Test fun eachCompletionSkipsJustThatStepIncludingAfterRestart() {
        for (mask in 0..7) {
            val prefs = MemoryPreferences().preferences
            val h = SupportHistory(prefs)
            h.start(100)
            if (mask and 1 != 0) h.recordTip()
            if (mask and 2 != 0) h.recordShare()
            if (mask and 4 != 0) h.recordFeedback()
            val reopened = SupportHistory(prefs)
            assertEquals(SupportStep.entries.filterIndexed { index, _ -> mask and (1 shl index) == 0 }, reopened.remaining)
            assertEquals(mask == 7, reopened.finished)
            for (day in 101L..102L) assertFalse(reopened.feedReady(feeds, day))
            assertEquals(mask != 7, reopened.feedReady(feeds, 103))
            if (reopened.finished) {
                assertFalse(prefs.contains("days"))
                assertFalse(prefs.contains("start"))
            }
        }
    }

    @Test fun feedHandoffNeedsNewDisclosureAndStopsWhenAllStepsAreDone() {
        val legacy = feeds.copy(feedSupportAllowed = false)
        history.start(100)
        for (day in 101L..105L) assertFalse(history.feedReady(legacy, day))
        assertFalse(history.feedReady(feeds, 105))
        assertFalse(history.feedReady(feeds, 106))
        assertFalse(history.feedReady(feeds.copy(blockInfiniteFeeds = false), 107))
        assertTrue(history.feedReady(feeds, 107))
        assertFalse(history.feedReady(legacy, 107))
        history.recordTip()
        history.recordShare()
        history.recordPrompt(107)
        assertEquals(listOf(SupportStep.REVIEW), history.remaining)
        assertFalse(history.feedReady(feeds, 108))
        assertFalse(history.feedReady(feeds, 109))
        assertTrue(history.feedReady(feeds, 112))
        history.recordFeedback()
        for (day in 120L..130L) assertFalse(history.feedReady(feeds, day))
        assertFalse(memory.preferences.contains("days"))
        assertFalse(memory.preferences.contains("start"))
        assertFalse(memory.preferences.contains("lastPrompt"))
        assertTrue(SupportHistory(memory.preferences).finished)
    }
}
