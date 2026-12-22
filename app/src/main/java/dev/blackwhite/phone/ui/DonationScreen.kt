/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.blackwhite.phone.platform.Tip

internal const val PROJECT_PURPOSE = "Black&White Phone is a free, open-source app that helps people scroll less."

@Composable
internal fun DonationScreen(tips: List<Tip>?, busy: Boolean, onGive: (Tip) -> Unit, onSkip: () -> Unit,
    onBack: () -> Unit, fromSetup: Boolean = false) {
    QuestionScreen("Donate?", onBack = onBack, action = {
        Action(if (fromSetup) "Not now" else "Maybe next time", Modifier.fillMaxWidth(), onClick = onSkip)
    }) {
        Copy(PROJECT_PURPOSE, Modifier.padding(8.dp))
        if (tips == null) Copy("Loading prices…", Modifier.padding(8.dp), size = 14)
        else tips.forEach { tip ->
            TextRow(tip.name, tip.price, enabled = !busy) { onGive(tip) }
        }
    }
}
