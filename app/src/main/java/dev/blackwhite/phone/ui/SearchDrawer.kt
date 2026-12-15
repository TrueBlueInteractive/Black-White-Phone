/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.ui

internal fun searchDrawerReveal(destination: Destination, openingSearch: Boolean, animatedReveal: Float, dragPreview: Float): Float =
    when (destination) {
        Destination.APPS -> if (openingSearch) animatedReveal else 1f
        Destination.HOME -> dragPreview
        else -> 0f
    }
