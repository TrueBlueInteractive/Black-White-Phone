/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.platform

import org.junit.Assert.*
import org.junit.Test

class TikTokFeedWindowTest {
    private val tikTok = InfiniteFeedPages.TIKTOK_PACKAGE
    private val main = InfiniteFeedPages.TIKTOK_ACTIVITY

    @Test fun onlyAnExactActivityEventConfirmsItsWindow() {
        val window = TikTokFeedWindow()
        window.observe(tikTok, 7, "android.view.View")
        assertNull(window.activityFor(tikTok, 7))
        window.observe(tikTok, 7, main)
        assertEquals(main, window.activityFor(tikTok, 7))
        assertNull(window.activityFor(tikTok, 8))
        assertNull(window.activityFor("com.ss.android.ugc.trill", 7))
        assertNull(window.activityFor(tikTok, -1))
    }

    @Test fun sameWindowControlAndDialogNoiseRetainsConfirmedActivityOnly() {
        val window = TikTokFeedWindow()
        window.observe(tikTok, 7, main)
        for (control in listOf("android.view.View", "android.widget.FrameLayout", "android.app.Dialog",
            "android.app.AlertDialog", "androidx.appcompat.app.AlertDialog", "androidx.compose.ui.platform.ComposeView")) {
            window.observe(tikTok, 7, control)
            assertEquals(main, window.activityFor(tikTok, 7))
        }
    }

    @Test fun otherOrUnknownWindowEventsDiscardOldActivityProvenance() {
        for ((pkg, id, name) in listOf(
            Triple(tikTok, 8, "android.view.View"),
            Triple(tikTok, -1, main),
            Triple("com.other.app", 7, main),
            Triple(null, 7, main),
            Triple(tikTok, 7, null),
            Triple(tikTok, 7, ""),
            Triple(tikTok, 7, "com.ss.android.ugc.aweme.settings.SettingsActivity"),
        )) {
            val window = TikTokFeedWindow()
            window.observe(tikTok, 7, main)
            window.observe(pkg, id, name)
            assertNull("Unconfirmed event $pkg/$id/$name clears the old window", window.activityFor(tikTok, 7))
            assertNull(window.activityFor(tikTok, id))
        }
    }

    @Test fun aNewExactMainWindowReplacesTheOldOneAndClearForgetsIt() {
        val window = TikTokFeedWindow()
        window.observe(tikTok, 7, main)
        window.observe(tikTok, 8, main)
        assertNull(window.activityFor(tikTok, 7))
        assertEquals(main, window.activityFor(tikTok, 8))
        window.clear()
        assertNull(window.activityFor(tikTok, 8))
        window.observe(tikTok, 8, "android.app.Dialog")
        assertNull(window.activityFor(tikTok, 8))
    }
}
