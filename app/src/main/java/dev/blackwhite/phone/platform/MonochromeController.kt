/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.platform

import android.app.Activity
import android.app.WallpaperManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.provider.Settings
import java.io.IOException

class MonochromeController(private val context: Context) {
    fun setBlackLockWallpaper(): Boolean {
        return try {
            val manager = WallpaperManager.getInstance(context)
            if (!manager.isWallpaperSupported || !manager.isSetWallpaperAllowed) return false
            val bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
            try {
                bitmap.eraseColor(Color.BLACK)
                manager.setBitmap(bitmap, null, false, WallpaperManager.FLAG_LOCK) > 0
            } finally { bitmap.recycle() }
        } catch (_: SecurityException) { false }
        catch (_: IOException) { false }
        catch (_: IllegalArgumentException) { false }
        catch (_: UnsupportedOperationException) { false }
    }

    fun openSettings(activity: Activity): Boolean {
        for (action in listOf(COLOR_CORRECTION_SETTINGS, Settings.ACTION_ACCESSIBILITY_SETTINGS)) {
            val intent = Intent(action)
            val resolved = try {
                context.packageManager.queryIntentActivities(intent,
                    PackageManager.MATCH_DEFAULT_ONLY or PackageManager.MATCH_SYSTEM_ONLY)
                    .firstOrNull { it.activityInfo.exported && (it.activityInfo.permission == null ||
                        context.checkSelfPermission(it.activityInfo.permission) == PackageManager.PERMISSION_GRANTED) }
                    ?.activityInfo
            } catch (_: SecurityException) { null } ?: continue
            intent.component = ComponentName(resolved.packageName, resolved.name)
            try { activity.startActivity(intent); return true }
            catch (_: ActivityNotFoundException) { }
            catch (_: SecurityException) { }
        }
        return false
    }

    companion object {
        // Exported by AOSP Settings; OEMs may offer only the public accessibility settings fallback.
        private const val COLOR_CORRECTION_SETTINGS = "com.android.settings.ACCESSIBILITY_COLOR_SPACE_SETTINGS"
    }
}
