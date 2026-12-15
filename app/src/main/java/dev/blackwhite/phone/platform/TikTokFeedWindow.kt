/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.platform

/** Keeps Activity provenance only for the currently confirmed TikTok application window. */
internal class TikTokFeedWindow {
    private var mainWindowId: Int? = null

    fun observe(packageName: String?, windowId: Int, className: String?) {
        when {
            packageName != InfiniteFeedPages.TIKTOK_PACKAGE || windowId < 0 || className.isNullOrBlank() -> clear()
            className == InfiniteFeedPages.TIKTOK_ACTIVITY -> mainWindowId = windowId
            windowId != mainWindowId || !isControlClass(className) -> clear()
        }
    }

    fun activityFor(packageName: String?, windowId: Int): String? =
        InfiniteFeedPages.TIKTOK_ACTIVITY.takeIf {
            packageName == InfiniteFeedPages.TIKTOK_PACKAGE && windowId >= 0 && windowId == mainWindowId
        }

    fun clear() { mainWindowId = null }

    private fun isControlClass(className: String): Boolean =
        className.startsWith("android.view.") || className.startsWith("android.widget.") ||
            className == "android.app.Dialog" || className == "android.app.AlertDialog" ||
            className == "androidx.appcompat.app.AlertDialog" || className.startsWith("androidx.compose.ui.")
}
