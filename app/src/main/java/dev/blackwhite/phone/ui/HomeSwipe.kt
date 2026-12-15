/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.ui

import dev.blackwhite.phone.domain.SwipeDirection
import kotlin.math.abs

internal fun homeSwipeDirection(
    horizontalDistance: Float,
    verticalDistance: Float,
    velocityX: Float,
    velocityY: Float,
    distanceThreshold: Float,
    flingThreshold: Float,
): SwipeDirection? {
    val horizontal = horizontalDistance != 0f
    val distance = if (horizontal) horizontalDistance else verticalDistance
    val velocity = if (horizontal) velocityX else velocityY
    if (!distance.isFinite() || !velocity.isFinite() || distance == 0f) return null
    if (distance * velocity < 0f && abs(velocity) >= flingThreshold) return null
    if (abs(distance) < distanceThreshold && abs(velocity) < flingThreshold) return null
    return if (horizontal) {
        if (distance < 0f) SwipeDirection.LEFT else SwipeDirection.RIGHT
    } else {
        if (distance < 0f) SwipeDirection.UP else SwipeDirection.DOWN
    }
}
