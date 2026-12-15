/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.ui

import android.os.SystemClock
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.dp

internal fun backSwipeCompleted(distanceX: Float, velocityX: Float, distanceThreshold: Float, flingThreshold: Float): Boolean =
    distanceX > 0f && velocityX > -flingThreshold && (distanceX >= distanceThreshold || velocityX >= flingThreshold)

internal suspend fun PointerInputScope.detectBackSwipe(onBack: () -> Unit) {
    val distanceThreshold = 72.dp.toPx()
    val flingThreshold = 800.dp.toPx()
    var distance = 0f
    var lastPosition = Offset.Zero
    var tracking = false
    val velocity = VelocityTracker()
    detectHorizontalDragGestures(
        onDragStart = { distance = 0f; tracking = false; velocity.resetTracking() },
        onDragCancel = { distance = 0f },
        onDragEnd = {
            velocity.addPosition(SystemClock.uptimeMillis(), lastPosition)
            if (backSwipeCompleted(distance, velocity.calculateVelocity().x, distanceThreshold, flingThreshold)) onBack()
            distance = 0f
        },
    ) { change, amount ->
        if (!tracking) {
            velocity.addPosition(change.previousUptimeMillis, change.previousPosition)
            tracking = true
        }
        distance += amount
        lastPosition = change.position
        velocity.addPosition(change.uptimeMillis, change.position)
        change.consume()
    }
}
