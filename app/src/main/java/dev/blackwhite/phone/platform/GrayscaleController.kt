/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.platform

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Build
import android.service.notification.Condition
import dev.blackwhite.phone.MainActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Retained only to release the exact color mode acquired by earlier builds. */
class GrayscaleController(private val context: Context) {
    suspend fun release(): String? = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < 35) return@withContext null
        try {
            val manager = checkNotNull(context.getSystemService(NotificationManager::class.java))
            check(manager.isNotificationPolicyAccessGranted) { "Allow Do Not Disturb access to release the previous color mode." }
            val configuration = ComponentName(context, MainActivity::class.java)
            val condition = Uri.Builder().scheme(Condition.SCHEME).authority(context.packageName).appendPath("focus-colors").build()
            val matches = manager.automaticZenRules.filterValues {
                it.conditionId == condition && it.configurationActivity == configuration && it.owner == null
            }
            check(matches.size <= 1) { "Android has multiple previous color modes. Review them in Android settings." }
            matches.keys.singleOrNull()?.let { id ->
                manager.setAutomaticZenRuleState(id, Condition(condition, "Focus colors", Condition.STATE_FALSE, Condition.SOURCE_USER_ACTION))
            }
            null
        } catch (failure: RuntimeException) {
            if (failure is CancellationException) throw failure
            if (failure is SecurityException) "Allow Do Not Disturb access to release the previous color mode."
            else failure.message ?: "Android could not release the previous color mode."
        }
    }
}
