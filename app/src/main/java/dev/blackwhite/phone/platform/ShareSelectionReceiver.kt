/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.platform

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.chooser.ChooserResult
import androidx.core.content.IntentCompat
import dev.blackwhite.phone.data.SupportHistory

/** A destination was chosen. Android cannot tell us whether the user sent anything there. */
internal class ShareSelectionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val selected = if (Build.VERSION.SDK_INT >= 35 && intent.hasExtra(Intent.EXTRA_CHOOSER_RESULT)) {
            val result = intent.getParcelableExtra(Intent.EXTRA_CHOOSER_RESULT, ChooserResult::class.java)
            result?.type == ChooserResult.CHOOSER_RESULT_SELECTED_COMPONENT && result.selectedComponent != null
        } else {
            IntentCompat.getParcelableExtra(intent, Intent.EXTRA_CHOSEN_COMPONENT, ComponentName::class.java) != null
        }
        if (selected) SupportHistory(context).recordShare()
    }
}
