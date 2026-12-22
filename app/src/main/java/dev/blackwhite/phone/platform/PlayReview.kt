/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.platform

import android.os.Build
import androidx.lifecycle.Lifecycle
import com.google.android.play.core.ktx.launchReview
import com.google.android.play.core.ktx.requestReview
import com.google.android.play.core.review.ReviewManagerFactory
import dev.blackwhite.phone.MainActivity
import dev.blackwhite.phone.data.SupportHistory
import dev.blackwhite.phone.domain.LauncherSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/** The explicit Google Play link in Support never calls this flow. */
internal suspend fun offerPlayReview(activity: MainActivity, history: SupportHistory, settings: LauncherSettings) {
    val resume = activity.resumes.value
    val home = activity.homeRequests.value
    fun ready() = activity.lifecycle.currentState == Lifecycle.State.RESUMED &&
        !activity.isFinishing && !activity.isDestroyed && activity.hasWindowFocus() &&
        activity.resumes.value == resume && activity.homeRequests.value == home &&
        activity.feedSupportUntil.value == 0L && FocusAccessibilityService.pendingBlock.value == null

    if (!ready() || activity.packageName != "dev.blackwhite.phone") return
    try {
        val installer = if (Build.VERSION.SDK_INT >= 30) {
            activity.packageManager.getInstallSourceInfo(activity.packageName).installingPackageName
        } else {
            @Suppress("DEPRECATION")
            activity.packageManager.getInstallerPackageName(activity.packageName)
        }
        if (installer != "com.android.vending" || !history.reservePlayReview(settings)) return
        val manager = ReviewManagerFactory.create(activity.applicationContext)
        val info = withTimeoutOrNull(4_000) { manager.requestReview() } ?: return
        if (ready()) manager.launchReview(activity, info)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // Quota, unavailability and failure are all silent. Never open a listing as fallback.
    }
}
