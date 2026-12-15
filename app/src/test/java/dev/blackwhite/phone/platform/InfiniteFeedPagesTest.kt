/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.platform

import org.junit.Assert.*
import org.junit.Test

class InfiniteFeedPagesTest {
    @Test fun requiresTheSeparateCurrentFeedConsent() {
        assertFalse(InfiniteFeedPages.enabled(false, 0))
        assertFalse(InfiniteFeedPages.enabled(true, 0))
        assertFalse(InfiniteFeedPages.enabled(false, 1))
        assertFalse(InfiniteFeedPages.enabled(true, 1))
        assertFalse(InfiniteFeedPages.enabled(true, 3))
        assertFalse(InfiniteFeedPages.enabled(false, 2))
        assertTrue(InfiniteFeedPages.enabled(true, 2))
    }

    @Test fun matchesOnlyExactFullScreenPlayerIdsInsideTheirOwningApp() {
        assertTrue(InfiniteFeedPages.matches("com.google.android.youtube", "com.google.android.youtube:id/reel_player_page_container"))
        assertTrue(InfiniteFeedPages.matches("com.google.android.youtube", "com.google.android.youtube:id/reel_watch_player"))
        assertTrue(InfiniteFeedPages.matches("com.instagram.android", "com.instagram.android:id/clips_viewer_view_pager"))
        assertTrue(InfiniteFeedPages.matches("com.instagram.android", "com.instagram.android:id/root_clips_layout"))
        assertFalse(InfiniteFeedPages.matches("com.instagram.android", "com.instagram.android:id/reel_viewer_root"))
        assertFalse(InfiniteFeedPages.matches("com.google.android.youtube", "com.google.android.youtube:id/shorts_shelf"))
        assertFalse(InfiniteFeedPages.matches("com.google.android.youtube", "com.google.android.youtube:id/reel_tab"))
        assertFalse(InfiniteFeedPages.matches("com.instagram.android", "com.google.android.youtube:id/reel_watch_player"))
        assertFalse(InfiniteFeedPages.matches("com.other.app", "com.google.android.youtube:id/reel_watch_player"))
        assertFalse(InfiniteFeedPages.matches("com.google.android.youtube", "reel_watch_player"))
        assertFalse(InfiniteFeedPages.matches("com.google.android.youtube", "com.google.android.youtube:id/reel_watch_player_preview"))
        assertFalse(InfiniteFeedPages.matches("com.google.android.youtube", null))
    }

    @Test fun aSingleLeftoverYouTubeViewCannotTriggerBackOnTheHomeFeed() {
        val youtube = "com.google.android.youtube"
        val player = "com.google.android.youtube:id/reel_watch_player"
        val container = "com.google.android.youtube:id/reel_player_page_container"
        assertFalse(InfiniteFeedPages.detected(youtube, emptySet()))
        assertFalse(InfiniteFeedPages.detected(youtube, setOf(player)))
        assertFalse(InfiniteFeedPages.detected(youtube, setOf(container)))
        assertFalse(InfiniteFeedPages.detected(youtube, setOf("com.google.android.youtube:id/reel_time_bar", "com.google.android.youtube:id/shorts_shelf")))
        assertTrue(InfiniteFeedPages.detected(youtube, setOf(player, container)))
        assertTrue(InfiniteFeedPages.detected("com.instagram.android", setOf("com.instagram.android:id/clips_viewer_view_pager")))
        assertFalse(InfiniteFeedPages.detected("com.instagram.android", setOf("com.instagram.android:id/reel_viewer_root")))
    }

    @Test fun snapchatRequiresSpotlightContentRatherThanItsPersistentNavigationOrStories() {
        val snapchat = "com.snapchat.android"
        val spotlight = "$snapchat:id/spotlight_container"
        assertTrue(InfiniteFeedPages.detected(snapchat, setOf(spotlight)))
        assertFalse(InfiniteFeedPages.matches("com.instagram.android", spotlight))
        for (id in listOf("ngs_spotlight_icon_container", "spotlight_card_static_thumbnail",
            "stories_feed_recycler_view", "snap_view")) {
            assertFalse(InfiniteFeedPages.detected(snapchat, setOf("$snapchat:id/$id")))
        }
        assertFalse(InfiniteFeedPages.detected(snapchat, emptySet()))
    }

    @Test fun tikTokRequiresTheCompletePlayerFingerprintInItsMainActivity() {
        val tiktok = InfiniteFeedPages.TIKTOK_PACKAGE
        val main = InfiniteFeedPages.TIKTOK_ACTIVITY
        val player = setOf("$tiktok:id/a5u", "$tiktok:id/a5z", "$tiktok:id/a65")
        val exclusions = setOf("$tiktok:id/vma", "$tiktok:id/vmb")
        assertEquals(player + exclusions, InfiniteFeedPages.viewIds(tiktok))
        assertTrue(InfiniteFeedPages.detected(tiktok, player, main))
        for (missing in player) {
            assertFalse("A missing player control cannot identify the feed",
                InfiniteFeedPages.detected(tiktok, player - missing, main))
        }
        for (excluded in exclusions) {
            assertFalse("A normal-page fingerprint overrides the player controls",
                InfiniteFeedPages.detected(tiktok, player + excluded, main))
        }
        assertFalse(InfiniteFeedPages.detected(tiktok, player))
        assertFalse(InfiniteFeedPages.detected(tiktok, player, "other.Activity"))
        assertFalse(InfiniteFeedPages.detected(tiktok, emptySet(), main))
        assertFalse(InfiniteFeedPages.detected("com.snapchat.android", player, main))
        assertFalse(InfiniteFeedPages.detected("com.ss.android.ugc.trill", player, main))
        assertFalse(InfiniteFeedPages.matches(tiktok, "com.ss.android.ugc.trill:id/a5u"))
    }

    @Test fun onlyTheFourExplicitlySupportedPackagesReceiveFeedInspection() {
        assertEquals(setOf("com.google.android.youtube", "com.instagram.android", "com.snapchat.android",
            InfiniteFeedPages.TIKTOK_PACKAGE), InfiniteFeedPages.supportedPackages)
    }
}
