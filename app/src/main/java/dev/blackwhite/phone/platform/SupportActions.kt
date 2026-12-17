/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.platform

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.core.net.toUri

class SupportActions {
    fun contactIntent(): Intent = Intent(Intent.ACTION_SENDTO, "mailto:contact@trueblueinteractive.com".toUri())
        .putExtra(Intent.EXTRA_SUBJECT, "Black&White Phone™")

    fun privacyPolicyIntent(): Intent = Intent(Intent.ACTION_VIEW, "https://trueblueinteractive.com/black-white-phone/privacy.html".toUri())

    fun sourceCodeIntent(): Intent = Intent(Intent.ACTION_VIEW, "https://github.com/TrueBlueInteractive/Black-White-Phone".toUri())

    fun reviewIntent(): Intent = Intent(Intent.ACTION_VIEW, PLAY_LISTING.toUri()).setPackage(PLAY_STORE)

    fun recommendIntent(): Intent = Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, SHARE_TEXT)
    }, null)

    fun contact(activity: Activity): Boolean = open(activity, contactIntent())

    fun privacyPolicy(activity: Activity): Boolean = open(activity, privacyPolicyIntent())

    fun sourceCode(activity: Activity): Boolean = open(activity, sourceCodeIntent())

    fun leaveReview(activity: Activity): Boolean =
        open(activity, reviewIntent()) || open(activity, reviewIntent().setPackage(null))

    fun recommend(activity: Activity): Boolean = open(activity, recommendIntent())

    private fun open(activity: Activity, intent: Intent): Boolean {
        if (activity.isFinishing || activity.isDestroyed) return false
        return try {
            activity.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    private companion object {
        const val PLAY_PACKAGE = "dev.blackwhite.phone"
        const val PLAY_STORE = "com.android.vending"
        const val PLAY_LISTING = "https://play.google.com/store/apps/details?id=$PLAY_PACKAGE"
        const val SHARE_TEXT = "I recommend Black&White Phone™. It blocks Reels and Shorts, and it is free and open source.\n$PLAY_LISTING"
    }
}
