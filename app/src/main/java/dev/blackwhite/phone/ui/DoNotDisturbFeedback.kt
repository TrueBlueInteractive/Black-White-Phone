/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.ui

import android.content.Context
import dev.blackwhite.phone.R
import dev.blackwhite.phone.platform.QuietSnapshot

internal fun Context.doNotDisturbFeedback(snapshot: QuietSnapshot): String = getString(
    when (snapshot.doNotDisturbEnabled) {
        true -> R.string.do_not_disturb_on
        false -> R.string.do_not_disturb_off
        null -> R.string.interruptions_setting_updated
    }
)
