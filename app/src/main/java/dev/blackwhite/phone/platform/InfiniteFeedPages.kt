/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.platform

internal object InfiniteFeedPages {
    const val CONSENT_VERSION = 2
    const val TIKTOK_PACKAGE = "com.zhiliaoapp.musically"
    const val TIKTOK_ACTIVITY = "com.ss.android.ugc.aweme.main.MainActivity"

    private val tikTokPlayerIds = setOf(
        "$TIKTOK_PACKAGE:id/a5u", "$TIKTOK_PACKAGE:id/a5z", "$TIKTOK_PACKAGE:id/a65",
    )
    private val tikTokExcludedIds = setOf("$TIKTOK_PACKAGE:id/vma", "$TIKTOK_PACKAGE:id/vmb")

    // shortcut: upstream view IDs change; update only after verifying full-screen feed containers.
    private val pages = mapOf(
        "com.google.android.youtube" to setOf(
            "com.google.android.youtube:id/reel_player_page_container",
            "com.google.android.youtube:id/reel_watch_player",
        ),
        "com.instagram.android" to setOf(
            "com.instagram.android:id/clips_viewer_view_pager",
            "com.instagram.android:id/root_clips_layout",
        ),
        "com.snapchat.android" to setOf(
            "com.snapchat.android:id/spotlight_container",
        ),
        // shortcut: sampled obfuscated IDs have no recorded app version; reverify against new TikTok builds.
        TIKTOK_PACKAGE to (tikTokPlayerIds + tikTokExcludedIds),
    )

    val supportedPackages: Set<String> get() = pages.keys
    fun enabled(blockFeeds: Boolean, consentVersion: Int): Boolean = blockFeeds && consentVersion == CONSENT_VERSION
    fun viewIds(packageName: String): Set<String> = pages[packageName].orEmpty()
    fun matches(packageName: String, viewId: String?): Boolean = viewId != null && viewId in viewIds(packageName)
    fun detected(packageName: String, visibleIds: Set<String>, activityClass: String? = null): Boolean = when (packageName) {
        TIKTOK_PACKAGE -> activityClass == TIKTOK_ACTIVITY && visibleIds.containsAll(tikTokPlayerIds) &&
            visibleIds.none { it in tikTokExcludedIds }
        "com.google.android.youtube" -> visibleIds.count { matches(packageName, it) } >= 2
        else -> visibleIds.any { matches(packageName, it) }
    }
}
