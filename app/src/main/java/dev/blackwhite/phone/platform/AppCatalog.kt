/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.platform

import android.app.Activity
import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.MediaStore
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager
import androidx.core.net.toUri
import dev.blackwhite.phone.domain.AppTarget
import java.text.Collator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext

data class NativeAppLaunch(val target: AppTarget, val intent: Intent)
data class NativeShortcuts(
    val phone: AppTarget? = null,
    val camera: AppTarget? = null,
    val alarms: NativeAppLaunch? = null,
)

class AppCatalog(context: Context) {
    private val context = context.applicationContext
    private val manager = context.packageManager
    @Volatile private var essentialPackages = setOf(context.packageName, "android", "com.android.systemui", "com.android.settings")

    suspend fun load(): List<AppTarget> = withContext(Dispatchers.IO) {
        refreshEssentialPackages()
        val collator = Collator.getInstance()
        manager.queryIntentActivities(launcherIntent(), 0)
            .filter { it.activityInfo.enabled && it.activityInfo.applicationInfo.enabled && it.activityInfo.exported }
            .filterNot { it.activityInfo.packageName == context.packageName }
            .map {
                AppTarget(
                    ComponentName(it.activityInfo.packageName, it.activityInfo.name).flattenToString(),
                    it.activityInfo.packageName,
                    it.loadLabel(manager).toString().ifBlank { it.activityInfo.packageName },
                )
            }
            .distinctBy { it.componentString }
            .sortedWith { a, b -> collator.compare(a.label, b.label).takeIf { it != 0 } ?: a.componentString.compareTo(b.componentString) }
    }

    fun launch(componentString: String): Boolean = launch(context, componentString)

    fun launch(activity: Activity, target: AppTarget, intent: Intent? = null): Boolean =
        launch(activity, target.componentString, target.packageName, intent)

    private fun launch(from: Context, componentString: String, expectedPackage: String? = null, nativeIntent: Intent? = null): Boolean {
        val component = ComponentName.unflattenFromString(componentString) ?: return false
        if (expectedPackage != null && component.packageName != expectedPackage) return false
        return try {
            val info = manager.getActivityInfo(component, 0)
            if (!available(info)) return false
            val intent = if (nativeIntent == null) {
                launcherIntent().setComponent(component).addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            } else {
                val original = Intent(nativeIntent)
                if (original.selector != null || original.`package`?.let { it != component.packageName } == true ||
                    original.component?.packageName?.let { it != component.packageName } == true) return false
                original.setPackage(component.packageName)
                val destination = original.component ?: resolveNativeActivity(original)?.let(::componentOf) ?: return false
                if (destination.packageName != component.packageName) return false
                val destinationInfo = if (destination == component) info else manager.getActivityInfo(destination, 0)
                if (!available(destinationInfo)) return false
                original.setComponent(destination)
            }
            from.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: PackageManager.NameNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    /** Resolve only on an explicit shortcut/clock action; a resolver chooser is not a focus target. */
    suspend fun nativeShortcuts(apps: List<AppTarget>): NativeShortcuts = withContext(Dispatchers.IO) {
        val dialer = try { context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage }
            catch (_: SecurityException) { null }
        val phoneInfo = resolveNativeActivity(Intent(Intent.ACTION_DIAL).apply { dialer?.let { setPackage(it) } })
        val cameraInfo = resolveNativeActivity(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
        val alarmsIntent = Intent(AlarmClock.ACTION_SHOW_ALARMS)
        val alarmsInfo = resolveNativeActivity(alarmsIntent)
        NativeShortcuts(
            phone = phoneInfo?.let { launcherTarget(apps, it) },
            camera = cameraInfo?.let { launcherTarget(apps, it) },
            alarms = alarmsInfo?.let { resolved ->
                val component = componentOf(resolved)
                val target = launcherTarget(apps, resolved) ?: AppTarget(
                    component.flattenToString(), component.packageName,
                    resolved.loadLabel(manager).toString().ifBlank { component.packageName },
                )
                NativeAppLaunch(target, alarmsIntent.setComponent(component))
            },
        )
    }

    suspend fun webSearchApps(): List<AppTarget> = withContext(Dispatchers.IO) {
        val search = matchingActivities(Intent(Intent.ACTION_WEB_SEARCH))
        val browsers = browserActivities()
        val collator = Collator.getInstance()
        (search + browsers).distinctBy { it.activityInfo.packageName }.map { resolved ->
            val component = componentOf(resolved)
            AppTarget(component.flattenToString(), component.packageName,
                resolved.activityInfo.applicationInfo.loadLabel(manager).toString().ifBlank { component.packageName })
        }.sortedWith { a, b -> collator.compare(a.label, b.label).takeIf { it != 0 } ?: a.packageName.compareTo(b.packageName) }
    }

    suspend fun webSearch(apps: List<AppTarget>, query: String, packageName: String? = null): NativeAppLaunch? = withContext(Dispatchers.IO) {
        val (intent, resolved) = resolveWebSearch(query, packageName) { candidate ->
            val matches = if (candidate.action == Intent.ACTION_VIEW) browserActivities()
                .filter { candidate.`package` == null || it.activityInfo.packageName == candidate.`package` }
                else matchingActivities(candidate)
            val preferred = try { manager.resolveActivity(candidate, PackageManager.MATCH_DEFAULT_ONLY)
                ?.takeIf { resolved -> matches.any { componentOf(it) == componentOf(resolved) } }
            } catch (_: SecurityException) { null }
            preferred ?: if (candidate.`package` != null) matches.minByOrNull { it.activityInfo.name }
                else matches.singleOrNull()
        } ?: return@withContext null
        val component = componentOf(resolved)
        val target = launcherTarget(apps, resolved) ?: AppTarget(component.flattenToString(), component.packageName,
            resolved.loadLabel(manager).toString().ifBlank { component.packageName })
        NativeAppLaunch(target, Intent(intent).setComponent(component))
    }

    private fun launcherTarget(apps: List<AppTarget>, resolved: ResolveInfo): AppTarget? {
        val component = componentOf(resolved)
        val main = try { manager.getLaunchIntentForPackage(component.packageName)?.component?.flattenToString() }
            catch (_: SecurityException) { null }
        return nativeLauncherTarget(apps, component.packageName, component.flattenToString(), main)
    }

    private fun resolveNativeActivity(intent: Intent): ResolveInfo? = try {
        val candidates = matchingActivities(intent)
        val resolved = manager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        // A synthetic ResolverActivity/chooser is absent from the actual matching activities.
        resolved?.takeIf { available(it.activityInfo) && candidates.any { match -> componentOf(match) == componentOf(it) } }
    } catch (_: SecurityException) { null }

    private fun matchingActivities(intent: Intent): List<ResolveInfo> = try {
        manager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            .filter { available(it.activityInfo) && it.activityInfo.packageName != context.packageName }
    } catch (_: SecurityException) { emptyList() }

    // A scheme-only URL excludes apps that only handle links for a particular website.
    private fun browserActivities() = matchingActivities(Intent(Intent.ACTION_VIEW, "https://".toUri())
        .addCategory(Intent.CATEGORY_BROWSABLE))

    private fun available(info: ActivityInfo) = info.enabled && info.applicationInfo.enabled && info.exported
    private fun componentOf(resolved: ResolveInfo) = ComponentName(resolved.activityInfo.packageName, resolved.activityInfo.name)

    fun isEssential(packageName: String): Boolean = packageName in essentialPackages

    suspend fun refreshEssentialPackages() = withContext(Dispatchers.IO) {
        val recoveryIntents = listOf(Intent(android.provider.Settings.ACTION_SETTINGS), Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), Intent(Intent.ACTION_DIAL))
        essentialPackages = buildSet {
            addAll(setOf(context.packageName, "android", "com.android.systemui", "com.android.settings"))
            context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage?.let(::add)
            context.getSystemService(InputMethodManager::class.java)?.enabledInputMethodList?.forEach { add(it.packageName) }
            recoveryIntents.forEach { intent -> manager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY).forEach { add(it.activityInfo.packageName) } }
        }
    }

    val changes: Flow<Unit> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) { trySend(Unit) }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        else context.registerReceiver(receiver, filter)
        awaitClose { context.unregisterReceiver(receiver) }
    }

    private fun launcherIntent() = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
}

internal fun webSearchIntent(query: String, packageName: String? = "com.google.android.googlequicksearchbox"): Intent? = query.trim().takeIf { it.isNotEmpty() }?.let {
    Intent(Intent.ACTION_WEB_SEARCH).setPackage(packageName).putExtra(SearchManager.QUERY, it)
}

internal fun resolveWebSearch(query: String, packageName: String?, resolve: (Intent) -> ResolveInfo?): Pair<Intent, ResolveInfo>? {
    if (query.isBlank()) return null
    val intents = if (packageName == null) listOf(
        webSearchIntent(query), webSearchIntent(query, null), googleSearchUrlIntent(query),
    ) else listOf(webSearchIntent(query, packageName), googleSearchUrlIntent(query)?.setPackage(packageName))
    return intents.filterNotNull().firstNotNullOfOrNull { intent -> resolve(intent)?.let { intent to it } }
}

internal fun googleSearchUrlIntent(query: String): Intent? = query.trim().takeIf { it.isNotEmpty() }?.let {
    Intent(Intent.ACTION_VIEW, Uri.Builder().scheme("https").authority("www.google.com").path("/search")
        .appendQueryParameter("q", it).build()).addCategory(Intent.CATEGORY_BROWSABLE)
}

internal fun nativeLauncherTarget(
    apps: List<AppTarget>, packageName: String, resolvedComponent: String?, mainComponent: String?,
): AppTarget? {
    val matching = apps.filter { it.packageName == packageName }
    return matching.firstOrNull { it.componentString == resolvedComponent }
        ?: matching.firstOrNull { it.componentString == mainComponent }
        ?: matching.minByOrNull { it.componentString }
}
