/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.ui

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp

@Composable
fun OpeningPauseProgress(deadlineMillis: Long, totalMillis: Long, remainingSeconds: Int) {
    val palette = LocalPalette.current
    val frameClock = remember(deadlineMillis) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(deadlineMillis) {
        frameClock.longValue = SystemClock.elapsedRealtime()
        while (frameClock.longValue < deadlineMillis) {
            withFrameNanos { frameClock.longValue = SystemClock.elapsedRealtime() }
        }
    }
    val accessibleFraction = remember(deadlineMillis, totalMillis, remainingSeconds) {
        if (remainingSeconds > 0) openingPauseRemainingFraction(deadlineMillis, totalMillis, SystemClock.elapsedRealtime()) else 0f
    }
    val label = if (remainingSeconds > 0) "$remainingSeconds sec left" else "Ready"
    Column(Modifier.fillMaxWidth().clearAndSetSemantics {
        contentDescription = "Opening pause remaining"
        progressBarRangeInfo = ProgressBarRangeInfo(accessibleFraction, 0f..1f)
        stateDescription = label
    }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Copy(label, size = 15)
        Canvas(Modifier.fillMaxWidth().height(4.dp)) {
            val fraction = openingPauseRemainingFraction(deadlineMillis, totalMillis, frameClock.longValue)
            val corner = CornerRadius(size.height / 2)
            drawRoundRect(palette.stroke, cornerRadius = corner)
            if (fraction > 0f) drawRoundRect(palette.ink,
                size = Size(size.width * fraction, size.height), cornerRadius = corner)
        }
    }
}

internal fun openingPauseRemainingFraction(deadlineMillis: Long, totalMillis: Long, nowMillis: Long): Float {
    if (totalMillis <= 0L) return 0f
    val remaining = (deadlineMillis.coerceAtLeast(0L) - nowMillis.coerceAtLeast(0L)).coerceAtLeast(0L)
    return (remaining.toDouble() / totalMillis).toFloat().coerceIn(0f, 1f)
}
