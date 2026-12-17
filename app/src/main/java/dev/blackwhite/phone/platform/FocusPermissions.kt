/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.platform

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.app.AppOpsManager
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.widget.Toast
import dev.blackwhite.phone.domain.SetupPermission

data class PermissionStatus(
    val usageAccess: Boolean,
    val accessibilityEnabled: Boolean,
    val serviceConnected: Boolean,
    val isDefaultHome: Boolean,
    val microphoneGranted: Boolean = false,
) {
    fun canEnforceDailyLimits(consent: Boolean): Boolean = consent && usageAccess && serviceConnected

    fun setupPermissions(consent: Boolean, doNotDisturbAccess: Boolean): Set<SetupPermission> = buildSet {
        if (isDefaultHome) add(SetupPermission.HOME)
        if (usageAccess) add(SetupPermission.USAGE)
        if (consent && accessibilityEnabled) add(SetupPermission.APP_LIMITS)
        if (doNotDisturbAccess) add(SetupPermission.DO_NOT_DISTURB)
    }
}

class FocusPermissions(private val context: Context) {
    fun snapshot(): PermissionStatus {
        val expected = ComponentName(context, FocusAccessibilityService::class.java)
        val enabled = context.getSystemService(AccessibilityManager::class.java)
            ?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            ?.any { ComponentName(it.resolveInfo.serviceInfo.packageName, it.resolveInfo.serviceInfo.name) == expected } == true
        return PermissionStatus(
            usageAccess = hasUsageAccess(context),
            accessibilityEnabled = enabled,
            serviceConnected = enabled && FocusAccessibilityService.connected.value,
            isDefaultHome = context.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_HOME) == true,
            microphoneGranted = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
        )
    }

    fun usageSettingsIntent() = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).setData(Uri.parse("package:${context.packageName}"))
    fun accessibilitySettingsIntent(): Intent {
        val service = ComponentName(context, FocusAccessibilityService::class.java).flattenToString()
        val key = ":settings:fragment_args_key"
        return Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            .putExtra(key, service)
            .putExtra(":settings:show_fragment_args", Bundle().apply { putString(key, service) })
    }
    fun homeSettingsIntent() = Intent(Settings.ACTION_HOME_SETTINGS)

    fun openUsageSettings(activity: Activity): Boolean = open(activity, usageSettingsIntent(), Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
    /**
     * Android lets no app open its own Accessibility switch, so the way to it shows over Settings, and turning it on
     * brings the person back here.
     */
    fun openAccessibilitySettings(activity: Activity): Boolean {
        if (!open(activity, accessibilitySettingsIntent(), Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))) return false
        val pm = context.packageManager
        val label = runCatching { pm.getServiceInfo(ComponentName(context, FocusAccessibilityService::class.java), 0).loadLabel(pm) }
            .getOrDefault("Black&White")
        // Samsung keeps other apps' switches one page down, under Installed apps.
        val way = if (Build.MANUFACTURER.equals("samsung", ignoreCase = true)) "Tap Installed apps, then $label, and turn it on."
            else "Tap $label and turn it on."
        Toast.makeText(activity, way, Toast.LENGTH_LONG).show()
        FocusAccessibilityService.returnWhenConnected()
        return true
    }
    fun openHomeSettings(activity: Activity): Boolean = open(activity, homeSettingsIntent(), homeSettingsIntent())
    fun openHome(activity: Activity): Boolean {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return open(activity, intent, intent)
    }
    fun openAppInfo(activity: Activity, packageName: String): Boolean {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
        return open(activity, intent, intent)
    }

    fun requestUninstall(activity: Activity, packageName: String): Boolean = open(activity,
        Intent(Intent.ACTION_DELETE, Uri.fromParts("package", packageName, null)),
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    fun requestHome(activity: Activity): Boolean {
        val role = context.getSystemService(RoleManager::class.java)
        if (role == null || !role.isRoleAvailable(RoleManager.ROLE_HOME) || role.isRoleHeld(RoleManager.ROLE_HOME))
            return openHomeSettings(activity)
        return try {
            // Android identifies the requesting package through the activity result caller.
            @Suppress("DEPRECATION")
            activity.startActivityForResult(role.createRequestRoleIntent(RoleManager.ROLE_HOME), HOME_ROLE_REQUEST)
            true
        } catch (_: ActivityNotFoundException) {
            openHomeSettings(activity)
        } catch (_: SecurityException) { false }
    }

    private fun open(activity: Activity, intent: Intent, fallback: Intent): Boolean = try {
        activity.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        try { activity.startActivity(fallback); true } catch (_: ActivityNotFoundException) { false } catch (_: SecurityException) { false }
    } catch (_: SecurityException) { false }

    companion object {
        private const val HOME_ROLE_REQUEST = 1001

        fun hasUsageAccess(context: Context): Boolean = try {
            context.getSystemService(AppOpsManager::class.java)
                ?.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED
        } catch (_: SecurityException) { false }
    }
}
