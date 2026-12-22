/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.platform

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.AppOpsManager
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import dev.blackwhite.phone.data.SettingsStore
import dev.blackwhite.phone.data.SupportHistory
import dev.blackwhite.phone.data.UsageRepository
import dev.blackwhite.phone.domain.BlockReason
import dev.blackwhite.phone.domain.FocusRules
import java.time.Duration
import java.time.ZonedDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class BlockedApp(val packageName: String, val label: String, val reason: BlockReason)

/** Event driven: one deadline exists only while a protected app is in use. */
class FocusAccessibilityService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var store: SettingsStore
    private val supportHistory by lazy { SupportHistory(this) }
    private lateinit var usage: UsageRepository
    private lateinit var catalog: AppCatalog
    private var currentPackage: String? = null
    private var evaluation: Job? = null
    private var transitionLookup: Job? = null
    private var permissionRefresh: Job? = null
    private var foregroundRecovery: Job? = null
    private var observingConsent: Pair<Boolean, Boolean>? = null
    private var feedEvaluation: Job? = null
    private val tikTokFeedWindow = TikTokFeedWindow()
    private var nextFeedActionAt = 0L
    private val connectionJobs = mutableListOf<Job>()
    private var receiverRegistered = false
    private var watchingOps = false
    private var attached = false
    private var inputPackages = emptySet<String>()
    private val knownActivityWindows = mutableMapOf<ComponentName, Boolean>()
    private var lastBlocked: String? = null
    private var blockTransitionUntil = 0L
    private var homeHandoff: BlockedApp? = null
    private var handoffHome: ComponentName? = null
    private var handoffExpiresAt = 0L

    private val changes = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    evaluation?.cancel()
                    feedEvaluation?.cancel()
                    tikTokFeedWindow.clear()
                    clearHomeHandoff()
                }
                Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> {
                    reconcile()
                }
                Intent.ACTION_INPUT_METHOD_CHANGED -> {
                    refreshInputPackages()
                    reconcile()
                }
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    if (intent.action == Intent.ACTION_USER_PRESENT && feedBlockingEnabled()) {
                        // Only count the day. The invitation must wait for an actual blocked feed.
                        supportHistory.feedReady(store.state.value)
                    }
                    reconcile()
                }
            }
        }
    }

    private val opChanges = AppOpsManager.OnOpChangedListener { op, changedPackage ->
        if (op == AppOpsManager.OPSTR_GET_USAGE_STATS && changedPackage == packageName) scope.launch {
            if (!attached || !store.state.value.focusConsent) return@launch
            permissionRefresh?.cancel()
            permissionRefresh = scope.launch {
                usage.refresh()
                reconcile()
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        disconnect()
        store = SettingsStore.get(this)
        usage = UsageRepository(this)
        catalog = AppCatalog(this)
        knownActivityWindows.clear()
        observingConsent = null
        attached = true
        activeService = this
        refreshInputPackages()
        mutableConnected.value = true
        // Turned on from the app's own request: go back to it, so nobody has to find the way out of Settings.
        if (SystemClock.elapsedRealtime() < returnUntil) {
            returnUntil = 0L
            try { startActivity(Intent().setClassName(this, "dev.blackwhite.phone.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            catch (_: android.content.ActivityNotFoundException) { } catch (_: SecurityException) { }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_INPUT_METHOD_CHANGED)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(changes, filter, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(changes, filter)
        receiverRegistered = true
        getSystemService(AppOpsManager::class.java)?.startWatchingMode(AppOpsManager.OPSTR_GET_USAGE_STATS, packageName, opChanges)
        watchingOps = true
        connectionJobs += scope.launch { store.state.collect { settings ->
            clearHomeHandoff()
            val feedsEnabled = InfiniteFeedPages.enabled(settings.blockInfiniteFeeds, settings.feedBlockingConsentVersion)
            val consent = settings.focusConsent to feedsEnabled
            if (observingConsent != consent) {
                observingConsent = consent
                serviceInfo?.let { info ->
                    info.eventTypes = (if (settings.focusConsent || feedsEnabled) AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED else 0) or
                        (if (feedsEnabled) AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or AccessibilityEvent.TYPE_VIEW_SCROLLED else 0)
                    info.flags = if (feedsEnabled) info.flags or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
                        else info.flags and AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS.inv()
                    info.packageNames = if (!settings.focusConsent && feedsEnabled) InfiniteFeedPages.supportedPackages.toTypedArray() else null
                    serviceInfo = info
                }
                feedEvaluation?.cancel()
                tikTokFeedWindow.clear()
                nextFeedActionAt = 0L
                foregroundRecovery?.cancel()
                if (settings.focusConsent) {
                    foregroundRecovery = scope.launch {
                        val foreground = usage.foregroundPackage()
                        if (attached && store.state.value.focusConsent && currentPackage == null && foreground != null) acceptForeground(foreground)
                    }
                } else {
                    currentPackage = null
                    transitionLookup?.cancel()
                }
            }
            reconcile()
        } }
        connectionJobs += scope.launch { catalog.changes.collect { knownActivityWindows.clear() } }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!attached || !::store.isInitialized || event == null) return
        val eventPackage = event.packageName?.toString()?.takeIf { it.isNotBlank() }
        val feedsEnabled = feedBlockingEnabled()
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            if (feedsEnabled) tikTokFeedWindow.observe(eventPackage, event.windowId, event.className?.toString())
            else tikTokFeedWindow.clear()
        }
        val observedPackage = eventPackage ?: return
        if (feedsEnabled && observedPackage in InfiniteFeedPages.supportedPackages &&
            event.eventType in setOf(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
                AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED, AccessibilityEvent.TYPE_VIEW_SCROLLED)) {
            checkInfiniteFeed(observedPackage)
        }
        if (!store.state.value.focusConsent || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        // Daily limits and schedules use only package and Activity class identifiers.
        transitionLookup?.cancel()
        val observedClass = event.className?.toString()?.takeIf { it.isNotBlank() }
        homeHandoff?.let { blocked ->
            if (SystemClock.elapsedRealtime() >= handoffExpiresAt || !interactive()) clearHomeHandoff()
            else if (handoffHome != null && handoffHome == observedClass?.let { ComponentName(observedPackage, it) }) {
                clearHomeHandoff()
                mutablePendingBlock.value = blocked
                openExplanation(blocked)
            } else if (observedPackage != blocked.packageName && observedClass != null) {
                val component = ComponentName(observedPackage, observedClass)
                when (knownActivityWindows[component]) {
                    true -> clearHomeHandoff()
                    false -> Unit
                    null -> {
                        transitionLookup = scope.launch {
                            val activity = withContext(Dispatchers.IO) {
                                try { packageManager.getActivityInfo(component, 0); true }
                                catch (_: android.content.pm.PackageManager.NameNotFoundException) { false }
                                catch (_: SecurityException) { false }
                            }
                            knownActivityWindows[component] = activity
                            if (activity && homeHandoff === blocked) clearHomeHandoff()
                            if (activity || !ForegroundWindows.isTransient(observedPackage, inputPackages)) acceptForeground(observedPackage)
                        }
                        return
                    }
                }
            }
        }
        if (ForegroundWindows.isTransient(observedPackage, inputPackages)) {
            val className = observedClass ?: return
            val component = ComponentName(observedPackage, className)
            when (knownActivityWindows[component]) {
                true -> acceptForeground(observedPackage)
                false -> Unit
                null -> transitionLookup = scope.launch {
                    val activity = withContext(Dispatchers.IO) {
                        try { packageManager.getActivityInfo(component, 0); true }
                        catch (_: android.content.pm.PackageManager.NameNotFoundException) { false }
                        catch (_: SecurityException) { false }
                    }
                    knownActivityWindows[component] = activity
                    if (activity) acceptForeground(observedPackage)
                }
            }
            return
        }
        acceptForeground(observedPackage)
    }

    private fun feedBlockingEnabled(): Boolean = attached && ::store.isInitialized && store.state.value.let {
        InfiniteFeedPages.enabled(it.blockInfiniteFeeds, it.feedBlockingConsentVersion)
    }

    private fun checkInfiniteFeed(observedPackage: String, allowSupport: Boolean = true) {
        if (feedEvaluation?.isActive == true) return
        feedEvaluation = scope.launch {
            delay((nextFeedActionAt - SystemClock.elapsedRealtime()).coerceAtLeast(80L))
            if (!feedBlockingEnabled() || !interactive()) return@launch
            // Only the separately consented feed feature can retrieve nodes; no text is inspected.
            val root = try { rootInActiveWindow } catch (_: SecurityException) { null } ?: return@launch
            try {
                if (!feedBlockingEnabled() || !root.refresh() || root.packageName?.toString() != observedPackage) return@launch
                val visibleIds = mutableSetOf<String>()
                for (id in InfiniteFeedPages.viewIds(observedPackage)) {
                    if (!feedBlockingEnabled()) return@launch
                    val matches = root.findAccessibilityNodeInfosByViewId(id) ?: return@launch
                    try { if (matches.any { node ->
                        node.isVisibleToUser && node.packageName?.toString() == observedPackage && node.viewIdResourceName == id
                    }) visibleIds.add(id) } finally {
                        @Suppress("DEPRECATION")
                        matches.forEach { it.recycle() }
                    }
                }
                val activity = tikTokFeedWindow.activityFor(observedPackage, root.windowId)
                if (InfiniteFeedPages.detected(observedPackage, visibleIds, activity) && feedBlockingEnabled() && interactive()) {
                    val active = rootInActiveWindow ?: return@launch
                    try {
                        if (!feedBlockingEnabled() || !interactive() || !active.refresh() || active.windowId != root.windowId ||
                            active.packageName?.toString() != observedPackage) return@launch
                        if (observedPackage == InfiniteFeedPages.TIKTOK_PACKAGE &&
                            tikTokFeedWindow.activityFor(observedPackage, active.windowId) != activity) return@launch
                        nextFeedActionAt = SystemClock.elapsedRealtime() + 900L
                        if (allowSupport && openFeedSupport()) {
                            // An OEM can silently ignore startActivity. Recheck all identifiers before
                            // falling back to normal blocking, and never send Back into our own page.
                            scope.launch {
                                delay(900)
                                if (feedBlockingEnabled()) checkInfiniteFeed(observedPackage, allowSupport = false)
                            }
                            return@launch
                        }
                        if (observedPackage == InfiniteFeedPages.TIKTOK_PACKAGE) performGlobalAction(GLOBAL_ACTION_HOME)
                        else if (!performGlobalAction(GLOBAL_ACTION_BACK)) performGlobalAction(GLOBAL_ACTION_HOME)
                    } finally {
                        @Suppress("DEPRECATION")
                        active.recycle()
                    }
                }
            } catch (_: SecurityException) {
                // Restricted or stale app controls leave the app usable.
            } finally {
                @Suppress("DEPRECATION")
                root.recycle()
            }
        }
    }

    private fun acceptForeground(observedPackage: String) {
        currentPackage = observedPackage
        reconcile(trustWindow = true)
    }

    private fun reconcile(trustWindow: Boolean = false) {
        evaluation?.cancel()
        if (!attached || !::store.isInitialized || !store.state.value.focusConsent || !interactive()) return
        val target = currentPackage ?: return
        val settings = store.state.value
        val hasLimit = (settings.rules[target]?.dailyLimitMinutes ?: 0) > 0
        val hasSchedule = settings.schedules.any { it.enabled && target in it.packages }
        if (!hasLimit && !hasSchedule && target !in settings.focusSwitchBlockedPackages) return
        evaluation = scope.launch {
            if (trustWindow) delay(80L)
            catalog.refreshEssentialPackages()
            val safe = catalog.isEssential(target)
            if (safe || target != currentPackage || !interactive()) return@launch
            if (target == lastBlocked && SystemClock.elapsedRealtime() < blockTransitionUntil) {
                delay(blockTransitionUntil - SystemClock.elapsedRealtime())
                if (target != currentPackage || !interactive()) return@launch
            }
            var reading = usage.todayReading(target)
            if (reading?.isResumed == false) {
                // Accessibility can arrive just before the corresponding activity usage event.
                delay(200L)
                reading = usage.todayReading(target)
                if (reading?.isResumed == false && !trustWindow) return@launch
            }
            val now = ZonedDateTime.now()
            if (target != currentPackage || !interactive() || !store.state.value.focusConsent) return@launch
            val consumed = reading?.millis
            val currentSettings = store.state.value
            val reason = FocusRules.blockReason(target, now, consumed, currentSettings.rules, currentSettings.schedules,
                currentSettings.focusSwitchBlockedPackages)
            if (reason != null) {
                val (label, home) = withContext(Dispatchers.IO) {
                    val appLabel = try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(target, 0)).toString() }
                    catch (_: android.content.pm.PackageManager.NameNotFoundException) { target }
                    val homeActivity = packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo
                    appLabel to homeActivity?.let { ComponentName(it.packageName, it.targetActivity ?: it.name) }
                }
                if (target == currentPackage && interactive() && store.state.value.focusConsent) block(target, label, reason, home)
            } else {
                FocusRules.nextChange(target, now, consumed, currentSettings.rules, currentSettings.schedules)?.let { boundary ->
                    delay(Duration.between(now, boundary).toMillis().coerceAtLeast(100L))
                    if (target == currentPackage && interactive()) reconcile()
                }
            }
        }
    }

    private fun openFeedSupport(): Boolean {
        if (pendingBlock.value != null || !supportHistory.feedReady(store.state.value)) return false
        val now = SystemClock.elapsedRealtime()
        if (now < requestedFeedSupportUntil) return false
        requestedFeedSupportUntil = now + 3_000
        try {
            startActivity(Intent(this, dev.blackwhite.phone.MainActivity::class.java)
                .setAction(FEED_SUPPORT_ACTION)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            return true
        } catch (_: android.content.ActivityNotFoundException) {
            // Fall through to the usual feed exit.
        } catch (_: SecurityException) {
            // A restricted activity transition must not defeat blocking.
        }
        requestedFeedSupportUntil = 0L
        return false
    }

    private fun block(packageName: String, label: String, reason: BlockReason, home: ComponentName?) {
        val blocked = BlockedApp(packageName, label, reason)
        mutablePendingBlock.value = blocked
        lastBlocked = packageName
        blockTransitionUntil = SystemClock.elapsedRealtime() + 600L
        currentPackage = null
        homeHandoff = blocked
        handoffHome = home
        handoffExpiresAt = SystemClock.elapsedRealtime() + 3_000L
        // Home completes asynchronously; opening the explanation first lets its completion hide it.
        if (!performGlobalAction(GLOBAL_ACTION_HOME)) {
            clearHomeHandoff()
            openExplanation(blocked)
        }
    }

    private fun clearHomeHandoff() {
        homeHandoff = null
        handoffHome = null
        handoffExpiresAt = 0L
    }

    private fun openExplanation(blocked: BlockedApp) {
        try {
            startActivity(Intent().setClassName(this, "dev.blackwhite.phone.MainActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra("blocked_package", blocked.packageName)
                .putExtra("blocked_reason", blocked.reason.label))
        } catch (_: android.content.ActivityNotFoundException) {
            // The Home action remains a recovery route if an OEM refuses the explanation activity.
        } catch (_: SecurityException) {
            // The system can reject an activity transition; the pending reason is shown on next Home.
        }
    }

    private fun interactive(): Boolean = getSystemService(PowerManager::class.java)?.isInteractive == true &&
        getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == false

    private fun refreshInputPackages() {
        inputPackages = getSystemService(InputMethodManager::class.java)?.enabledInputMethodList
            ?.map { it.packageName }?.toSet().orEmpty()
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        disconnect()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        disconnect()
        scope.cancel()
        super.onDestroy()
    }

    private fun disconnect() {
        if (activeService === this) activeService = null
        mutableConnected.value = false
        attached = false
        currentPackage = null
        clearHomeHandoff()
        evaluation?.cancel()
        feedEvaluation?.cancel()
        tikTokFeedWindow.clear()
        transitionLookup?.cancel()
        permissionRefresh?.cancel()
        foregroundRecovery?.cancel()
        connectionJobs.forEach { it.cancel() }
        connectionJobs.clear()
        if (receiverRegistered) {
            unregisterReceiver(changes)
            receiverRegistered = false
        }
        if (watchingOps) {
            getSystemService(AppOpsManager::class.java)?.stopWatchingMode(opChanges)
            watchingOps = false
        }
    }

    companion object {
        // ponytail: kept in memory, so it is lost if Android stops the app while Settings is open; the person then goes back by hand.
        @Volatile private var returnUntil = 0L
        /** The next connection within ten minutes opens the app again. */
        fun returnWhenConnected() { returnUntil = SystemClock.elapsedRealtime() + 10 * 60_000L }
        private var activeService: FocusAccessibilityService? = null
        private val mutableConnected = MutableStateFlow(false)
        val connected = mutableConnected.asStateFlow()
        private val mutablePendingBlock = MutableStateFlow<BlockedApp?>(null)
        val pendingBlock = mutablePendingBlock.asStateFlow()
        // A foreground resume or an unrelated Home intent cannot claim a pending feed exit.
        private const val FEED_SUPPORT_ACTION = "dev.blackwhite.phone.action.FEED_SUPPORT"
        private var requestedFeedSupportUntil = 0L
        internal fun receiveFeedSupport(intent: Intent): Long {
            val until = requestedFeedSupportUntil
            requestedFeedSupportUntil = 0L
            return if (intent.action == FEED_SUPPORT_ACTION && SystemClock.elapsedRealtime() < until) until else 0L
        }
        fun clearPendingBlock() { mutablePendingBlock.value = null }
        fun openNotifications(): Boolean {
            val service = activeService ?: return false
            if (!service.attached || !service.interactive()) return false
            return try { service.performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS) }
            catch (_: SecurityException) { false }
        }
    }
}

internal object ForegroundWindows {
    fun isTransient(packageName: String, inputPackages: Set<String>): Boolean =
        packageName == "com.android.systemui" || packageName == "android" || packageName in inputPackages
}
