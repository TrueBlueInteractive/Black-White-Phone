/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.platform

import android.content.Context

object NotificationPanelController {
    fun open(context: Context): Boolean {
        if (FocusAccessibilityService.openNotifications()) return true
        val statusBar = context.getSystemService("statusbar") ?: return false
        return try {
            // shortcut: non-SDK expansion avoids requiring Accessibility; replace it if Android or an OEM blocks it.
            statusBar.javaClass.getMethod("expandNotificationsPanel").invoke(statusBar)
            true
        } catch (_: ReflectiveOperationException) { false }
        catch (_: SecurityException) { false }
    }
}
