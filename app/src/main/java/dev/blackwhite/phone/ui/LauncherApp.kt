/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.ui

import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.blackwhite.phone.MainActivity
import dev.blackwhite.phone.data.SettingsStore
import dev.blackwhite.phone.data.SupportHistory
import dev.blackwhite.phone.data.SupportStep
import dev.blackwhite.phone.data.UsageRepository
import dev.blackwhite.phone.data.UsageSnapshot
import dev.blackwhite.phone.domain.*
import dev.blackwhite.phone.platform.*
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.ceil
import kotlin.math.min

private enum class EditorKind { FAVORITES, SCHEDULE, HIDDEN_APPS, SWIPE_APP, FOCUS_APPS, QUIET, SWITCH_POSITION, PRIVACY, MONOCHROME, SUPPORT, DISABLE_FEEDS }
private data class EditorRoute(val kind: EditorKind, val id: String? = null)

private data class PendingLaunch(val target: AppTarget, val intent: Intent? = null, val pauseCompleted: Boolean = false)

@Composable
private fun CancelOpeningOnWindowFocusLoss(onCancel: () -> Unit) {
    val view = LocalView.current
    val cancel = rememberUpdatedState(onCancel)
    DisposableEffect(view) {
        var hadFocus = view.hasWindowFocus()
        val listener = ViewTreeObserver.OnWindowFocusChangeListener { focused ->
            if (focused) hadFocus = true else if (hadFocus) cancel.value()
        }
        view.viewTreeObserver.addOnWindowFocusChangeListener(listener)
        onDispose {
            view.viewTreeObserver.takeIf { it.isAlive }?.removeOnWindowFocusChangeListener(listener)
        }
    }
}

@Composable
fun LauncherApp(activity: MainActivity) {
    val store = remember { SettingsStore.get(activity) }
    val settings by store.state.collectAsState()
    val storageError by store.errors.collectAsState()
    val scope = rememberCoroutineScope()
    val catalog = remember { AppCatalog(activity) }
    val access = remember { FocusPermissions(activity) }
    val support = remember { SupportActions() }
    val supportHistory = remember { SupportHistory(activity) }
    var remainingSupport by remember { mutableStateOf(supportHistory.remaining) }
    val volumeController = remember { VolumeSilenceController.get(activity) }
    val quietController = remember { QuietController.get(activity) }
    val grayscaleController = remember { GrayscaleController(activity) }
    val focusSwitch = remember { FocusSwitchController(store, AndroidFocusSwitchNative(quietController, grayscaleController, volumeController)) }
    val repository = remember { UsageRepository(activity) }
    val monochrome = remember { MonochromeController(activity) }
    val resumes by activity.resumes.collectAsState()
    val homeRequests by activity.homeRequests.collectAsState()
    val foreground by activity.foreground.collectAsState()
    val quietRequests by activity.quietRequests.collectAsState()
    val serviceConnected by FocusAccessibilityService.connected.collectAsState()
    val pendingBlock by FocusAccessibilityService.pendingBlock.collectAsState()
    val feedSupportUntil by activity.feedSupportUntil.collectAsState()
    var permissions by remember { mutableStateOf(access.snapshot()) }
    var apps by remember { mutableStateOf(emptyList<AppTarget>()) }
    var searchApps by remember { mutableStateOf(emptyList<AppTarget>()) }
    var loadingApps by remember { mutableStateOf(true) }
    var catalogReady by remember { mutableStateOf(false) }
    var usage by remember { mutableStateOf<UsageSnapshot?>(null) }
    var loadingUsage by remember { mutableStateOf(false) }
    var destination by rememberSaveable { mutableStateOf(Destination.HOME) }
    var path by rememberSaveable { mutableStateOf(listOf(Destination.HOME)) }
    var appsEntry by rememberSaveable { mutableIntStateOf(0) }
    var searchDrag by remember { mutableFloatStateOf(0f) }
    var viewportHeight by remember { mutableFloatStateOf(1f) }
    val savedScreens = rememberSaveableStateHolder()
    val keyboard = LocalSoftwareKeyboardController.current
    val launcherView = LocalView.current
    var autoVoiceOnOpen by rememberSaveable { mutableStateOf(false) }
    var initiallySearchingApps by rememberSaveable { mutableStateOf(false) }
    var favoritesEditor by rememberSaveable { mutableStateOf(false) }
    var appOptionsComponent by rememberSaveable { mutableStateOf<String?>(null) }
    var controlsPackage by rememberSaveable { mutableStateOf<String?>(null) }
    var pausePicker by rememberSaveable { mutableStateOf<String?>(null) }
    var limitPicker by rememberSaveable { mutableStateOf<String?>(null) }
    var scheduleEditor by rememberSaveable { mutableStateOf(false) }
    var editingScheduleId by rememberSaveable { mutableStateOf<String?>(null) }
    var disclosure by rememberSaveable { mutableStateOf(false) }
    var feedDisclosure by rememberSaveable { mutableStateOf(false) }
    var disablingFeeds by rememberSaveable { mutableStateOf(false) }
    var savingFeedChange by remember { mutableStateOf(false) }
    var voiceWebSearchDisclosure by rememberSaveable { mutableStateOf(false) }
    var searchAppChoices by rememberSaveable { mutableStateOf(false) }
    var editingSwipe by rememberSaveable { mutableStateOf<SwipeDirection?>(null) }
    var pickingSwipeApp by rememberSaveable { mutableStateOf<SwipeDirection?>(null) }
    var monochromeSettings by rememberSaveable { mutableStateOf(false) }
    var lockWallpaperConfirm by rememberSaveable { mutableStateOf(false) }
    var uninstallChoice by rememberSaveable { mutableStateOf(false) }
    var wallpaperBusy by remember { mutableStateOf(false) }
    var requestedSetup by rememberSaveable { mutableStateOf<SetupPermission?>(null) }
    var setupBusy by remember { mutableStateOf(false) }
    var goalStart by rememberSaveable { mutableStateOf<OnboardingGoal?>(null) }
    var focusQuickStart by rememberSaveable { mutableStateOf(false) }
    var privacy by rememberSaveable { mutableStateOf(false) }
    var supportSheet by rememberSaveable { mutableStateOf(false) }
    // A completed task is a transient opportunity. Never replay it after recreation.
    var reviewPage by remember { mutableStateOf<Destination?>(null) }
    var followUp by rememberSaveable { mutableStateOf(false) }
    // A successful goal qualifies once the entire setup queue is finished.
    var configuringGoal by rememberSaveable { mutableStateOf<OnboardingGoal?>(null) }
    var setupSupportPending by rememberSaveable { mutableStateOf(false) }
    // Null while Google Play is being asked.
    var tips by remember { mutableStateOf<List<Tip>?>(null) }
    // Both the later invitation and manual Support continue to sharing and feedback.
    var supportStep by rememberSaveable { mutableStateOf(SupportStep.DONATE) }
    var removeMissing by rememberSaveable { mutableStateOf(false) }
    var hiddenAppsSettings by rememberSaveable { mutableStateOf(false) }
    var quietSettings by rememberSaveable { mutableStateOf(false) }
    var focusAppsEditor by rememberSaveable { mutableStateOf(false) }
    var switchPositionEditor by rememberSaveable { mutableStateOf(false) }
    var forgetVolumeLevels by rememberSaveable { mutableStateOf(false) }
    var volumeSnapshot by remember { mutableStateOf<VolumeSilenceSnapshot?>(null) }
    var quietSnapshot by remember { mutableStateOf<QuietSnapshot?>(null) }
    var quietBusy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val tipJar = remember {
        TipJar(activity, onPaidTip = {
            supportHistory.recordTip()
            remainingSupport = supportHistory.remaining
        }) { result ->
            message = when (result) {
                TipResult.PAID -> "Thank you."
                TipResult.PENDING -> "Your tip is pending in Google Play."
                TipResult.FAILED -> "Google Play could not complete the tip."
                TipResult.UNCONFIRMED -> "Google Play received your tip. We’ll retry confirmation automatically."
            }
            if (result == TipResult.PAID || result == TipResult.PENDING) setupSupportPending = false
            if (supportSheet && supportStep == SupportStep.DONATE && (result == TipResult.PAID ||
                    followUp && result == TipResult.PENDING)) supportStep = SupportStep.SHARE
        }
    }
    val selectedTip by tipJar.selection.collectAsState()
    DisposableEffect(tipJar) { onDispose { tipJar.close() } }
    LaunchedEffect(resumes) {
        if (resumes > 0) {
            remainingSupport = supportHistory.remaining
            tipJar.recover()
        }
    }
    // Fetch prices during the last goal so setup can go straight to the available actions.
    val skipTips = followUp && SupportStep.DONATE !in remainingSupport
    val needTips = (supportSheet && !skipTips) || setupSupportPending ||
        (configuringGoal != null && settings.nextGoals.isEmpty() && !settings.supportInvitationSeen)
    LaunchedEffect(needTips) {
        tips = if (needTips) withTimeoutOrNull(4_000) { tipJar.tips() } ?: emptyList() else null
    }
    fun finishGoal(goal: OnboardingGoal, success: Boolean) {
        if (configuringGoal != goal) return
        configuringGoal = null
        if (success && !store.state.value.supportInvitationSeen) setupSupportPending = true
    }
    fun markSupportSeen() {
        supportHistory.start()
        if (!store.state.value.supportInvitationSeen) scope.launch {
            store.update { it.copy(supportInvitationSeen = true) }
        }
    }
    fun openSupport(later: Boolean = false) {
        markSupportSeen()
        setupSupportPending = false
        followUp = later
        remainingSupport = supportHistory.remaining
        supportHistory.recordPrompt()
        supportStep = SupportStep.DONATE
        supportSheet = true
    }
    fun closeSupport() {
        setupSupportPending = false
        supportSheet = false
        followUp = false
    }
    var status by remember { mutableStateOf<String?>(null) }
    val currentToast = remember { mutableStateOf<Toast?>(null) }
    fun showNotice(text: String) {
        currentToast.value?.cancel()
        currentToast.value = Toast.makeText(activity, text, Toast.LENGTH_LONG).apply { show() }
    }
    DisposableEffect(activity) { onDispose { currentToast.value?.cancel() } }
    LaunchedEffect(message, status) {
        (message ?: status)?.let(::showNotice)
        message = null
        status = null
    }
    LaunchedEffect(storageError) { storageError?.let(::showNotice) }
    var blocked by remember { mutableStateOf<BlockedApp?>(null) }
    var pauseRequest by remember { mutableStateOf<PendingLaunch?>(null) }
    var pauseAllowUnavailableUsage by remember { mutableStateOf(false) }
    var pauseDeadline by remember { mutableLongStateOf(0L) }
    var pauseDurationMillis by remember { mutableLongStateOf(0L) }
    var pauseRemaining by remember { mutableIntStateOf(0) }
    var unavailableTarget by remember { mutableStateOf<PendingLaunch?>(null) }
    var launching by remember { mutableStateOf(false) }
    var launchSerial by remember { mutableLongStateOf(0L) }
    var launchJob by remember { mutableStateOf<Job?>(null) }

    fun cancelLaunch() {
        reviewPage = null
        launchSerial++
        launchJob?.cancel()
        launchJob = null
        launching = false
        pauseRequest = null
        pauseAllowUnavailableUsage = false
        unavailableTarget = null
    }

    fun navigate(target: Destination) {
        cancelLaunch()
        status = null
        scheduleEditor = false; pausePicker = null; limitPicker = null; controlsPackage = null
        favoritesEditor = false; appOptionsComponent = null
        // The app menu can narrow Detox to a single app without leaving the limits goal.
        if (target != Destination.FOCUS || configuringGoal != OnboardingGoal.LIMITS) configuringGoal = null
        privacy = false; supportSheet = false; followUp = false; removeMissing = false; monochromeSettings = false; editingSwipe = null
        pickingSwipeApp = null
        feedDisclosure = false; disablingFeeds = false; lockWallpaperConfirm = false; uninstallChoice = false
        voiceWebSearchDisclosure = false
        searchAppChoices = false
        hiddenAppsSettings = false
        focusAppsEditor = false; focusQuickStart = false
        quietSettings = false; switchPositionEditor = false; forgetVolumeLevels = false
        disclosure = false
        blocked = null; FocusAccessibilityService.clearPendingBlock()
        initiallySearchingApps = false
        autoVoiceOnOpen = false
        searchDrag = 0f
        if (target == Destination.HOME) savedScreens.removeState("apps:$appsEntry")
        path = navigationPath(path, target)
        destination = target
    }

    fun openFavorites() { cancelLaunch(); favoritesEditor = true }
    fun openSearch() { navigate(Destination.APPS); appsEntry++; initiallySearchingApps = true }
    fun openAppOptions(target: AppTarget) { cancelLaunch(); appOptionsComponent = target.componentString }

    suspend fun loadApps() {
        loadingApps = true
        try { apps = catalog.load(); searchApps = catalog.webSearchApps(); catalogReady = true }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { catalogReady = false; message = "Apps could not be loaded. Swipe up to retry." }
        finally { loadingApps = false }
    }

    fun refreshUsage() {
        if (loadingUsage) return
        // Set before the read starts, so a screen that waits for it never sees access without a read under way.
        loadingUsage = true
        scope.launch {
            try { usage = repository.refresh() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { message = "Usage could not be read. Try again in Detox." }
            finally { loadingUsage = false }
        }
    }

    fun requestLaunch(target: AppTarget, skipPause: Boolean = false, allowUnavailable: Boolean = false, intent: Intent? = null,
        initiatingView: View = launcherView) {
        if (launching || !initiatingView.hasWindowFocus()) return
        launching = true
        val generation = activity.homeRequests.value
        val serial = ++launchSerial
        launchJob = scope.launch {
            val observer = initiatingView.viewTreeObserver
            val focusListener = ViewTreeObserver.OnWindowFocusChangeListener { focused ->
                if (!focused && serial == launchSerial) cancelLaunch()
            }
            try {
                observer.addOnWindowFocusChangeListener(focusListener)
                if (!initiatingView.hasWindowFocus()) return@launch
                if (!catalogReady) catalog.refreshEssentialPackages()
                val current = store.state.value
                val essential = catalog.isEssential(target.packageName)
                val rule = current.rules[target.packageName]
                val launchPermissions = access.snapshot()
                val enforcementActive = current.focusConsent && launchPermissions.serviceConnected
                val dailyLimitActive = launchPermissions.canEnforceDailyLimits(current.focusConsent) && (rule?.dailyLimitMinutes ?: 0) > 0
                val used = if (!essential && dailyLimitActive) repository.todayUsage(target.packageName) else null
                if (!activity.foreground.value || !initiatingView.hasWindowFocus() ||
                    generation != activity.homeRequests.value || serial != launchSerial) return@launch
                val reason = if (essential || !enforcementActive) null else FocusRules.blockReason(target.packageName, ZonedDateTime.now(), used, current.rules, current.schedules, current.focusSwitchBlockedPackages)
                unavailableTarget = null
                if (reason != null) {
                    pauseRequest = null
                    pauseAllowUnavailableUsage = false
                    blocked = BlockedApp(target.packageName, target.label, reason)
                } else if (!essential && dailyLimitActive && used == null && !allowUnavailable) {
                    pauseRequest = null
                    pauseAllowUnavailableUsage = false
                    unavailableTarget = PendingLaunch(target, intent, pauseCompleted = skipPause)
                } else if (!essential && !skipPause && (rule?.pauseSeconds ?: 0) > 0) {
                    pauseDurationMillis = rule!!.pauseSeconds * 1000L
                    pauseDeadline = SystemClock.elapsedRealtime() + pauseDurationMillis
                    pauseRemaining = rule.pauseSeconds
                    pauseRequest = PendingLaunch(target, intent)
                    pauseAllowUnavailableUsage = allowUnavailable
                } else {
                    pauseRequest = null
                    pauseAllowUnavailableUsage = false
                    if (!catalog.launch(activity, target, intent)) message = "${target.label} could not be opened."
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { message = "The app could not be opened. Please try again." }
            finally {
                observer.takeIf { it.isAlive }?.removeOnWindowFocusChangeListener(focusListener)
                if (serial == launchSerial) { launching = false; launchJob = null }
            }
        }
    }

    fun save(transform: (LauncherSettings) -> LauncherSettings, after: () -> Unit = {}) {
        scope.launch { if (store.update(transform)) after() else message = "Your change could not be saved. Please try again." }
    }

    fun hideApp(target: AppTarget) {
        cancelLaunch()
        save({ it.copy(hiddenApps = it.hiddenApps + target.componentString) }) {
            appOptionsComponent = null
            status = "${target.label} hidden. Unhide it under Hidden apps, at the end of your apps."
        }
    }

    fun useShortcut(kind: String) {
        cancelLaunch()
        val generation = activity.homeRequests.value
        val serial = launchSerial
        scope.launch {
            val observer = launcherView.viewTreeObserver
            val focusListener = ViewTreeObserver.OnWindowFocusChangeListener { focused ->
                if (!focused && serial == launchSerial) cancelLaunch()
            }
            try {
                observer.addOnWindowFocusChangeListener(focusListener)
                if (!launcherView.hasWindowFocus()) return@launch
                val shortcuts = catalog.nativeShortcuts(apps)
                if (!activity.foreground.value || !launcherView.hasWindowFocus() ||
                    generation != activity.homeRequests.value || serial != launchSerial) return@launch
                if (kind == "Alarms") {
                    val alarm = shortcuts.alarms
                    if (alarm == null) message = "No alarm app is available on this device."
                    else requestLaunch(alarm.target, intent = alarm.intent)
                } else {
                    val target = if (kind == "Phone") shortcuts.phone else shortcuts.camera
                    if (target == null) message = "$kind is not available in this device's app list."
                    else requestLaunch(target)
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { message = "$kind could not be opened. Check Android's default apps." }
            finally { observer.takeIf { it.isAlive }?.removeOnWindowFocusChangeListener(focusListener) }
        }
    }

    fun searchWeb(query: String) {
        if (query.isBlank()) return
        cancelLaunch()
        val generation = activity.homeRequests.value
        val serial = launchSerial
        scope.launch {
            val observer = launcherView.viewTreeObserver
            val listener = ViewTreeObserver.OnWindowFocusChangeListener { focused ->
                if (!focused && serial == launchSerial) cancelLaunch()
            }
            try {
                observer.addOnWindowFocusChangeListener(listener)
                if (!launcherView.hasWindowFocus()) return@launch
                val search = catalog.webSearch(apps, query, settings.searchAppPackage)
                if (!activity.foreground.value || !launcherView.hasWindowFocus() ||
                    generation != activity.homeRequests.value || serial != launchSerial) return@launch
                if (search == null) {
                    searchAppChoices = true
                    message = if (settings.searchAppPackage != null) "Your search app is unavailable. Choose another app."
                        else "Choose an app to search the web."
                }
                else requestLaunch(search.target, intent = search.intent)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { message = "Web search could not be opened. Please try again." }
            finally { observer.takeIf { it.isAlive }?.removeOnWindowFocusChangeListener(listener) }
        }
    }

    fun openQuietSettings() { cancelLaunch(); quietSettings = true }

    fun openQuietAccessSettings() {
        if (quietBusy) return
        cancelLaunch()
        if (quietSnapshot?.accessGranted != true) requestedSetup = SetupPermission.DO_NOT_DISTURB
        else if (!quietController.openAccessSettings(activity)) {
            message = "Android's Do Not Disturb access settings could not be opened."
        }
    }

    fun setFocusSwitch(enabled: Boolean) {
        if (quietBusy) return
        cancelLaunch()
        val current = store.state.value
        if (enabled) {
            if (current.focusSwitchDnd && quietSnapshot?.accessGranted != true) {
                requestedSetup = SetupPermission.DO_NOT_DISTURB
                return
            }
            if (current.focusSwitchBlockApps) {
                if (current.focusSwitchPackages.isEmpty()) { quietSettings = true; focusAppsEditor = true; return }
                val granted = access.snapshot()
                if (!current.focusConsent || !granted.serviceConnected) {
                    requestedSetup = SetupPermission.APP_LIMITS
                    return
                }
            }
        }
        quietBusy = true
        scope.launch {
            try {
                val error = focusSwitch.setEnabled(enabled)
                quietSnapshot = quietController.refresh()
                if (error == null) {
                    if (enabled && store.state.value.focusSwitchBlockedPackages.isNotEmpty())
                        finishGoal(OnboardingGoal.BLOCK_APPS, true)
                    if (!enabled && current.focusSwitchEnabled && !quietSettings && configuringGoal == null)
                        reviewPage = Destination.HOME
                    showNotice(activity.getString(if (enabled) dev.blackwhite.phone.R.string.focus_switch_on else dev.blackwhite.phone.R.string.focus_switch_off))
                } else { quietSettings = true; message = error }
            } finally { quietBusy = false }
        }
    }

    fun restorePreviousVolumes() {
        if (quietBusy) return
        quietBusy = true
        scope.launch {
            try {
                val result = volumeController.setEnabled(false)
                volumeSnapshot = result.snapshot
                result.error?.let { message = it }
            } finally { quietBusy = false }
        }
    }

    fun openAllowedInterruptions() {
        if (quietBusy) return
        cancelLaunch()
        quietBusy = true
        scope.launch {
            try {
                val current = quietController.refresh()
                val state = if (current.accessGranted && current.ruleId == null) {
                    val prepared = quietController.prepare()
                    prepared.error?.let { message = it }
                    prepared.snapshot
                } else current
                quietSnapshot = state
                if (!quietController.openExceptions(activity, state)) {
                    message = "Android's Do Not Disturb settings could not be opened."
                }
            } finally { quietBusy = false }
        }
    }

    fun openHomeSettings() { cancelLaunch(); requestedSetup = SetupPermission.HOME }
    fun changeDefaultHome() { cancelLaunch(); if (!access.openHomeSettings(activity)) message = "Open Android Settings → Apps → Default apps → Home app to choose your launcher." }
    fun uninstallApp() { cancelLaunch(); if (!access.requestUninstall(activity, activity.packageName)) message = "Android's uninstall screen could not be opened." }
    fun openAppPermissions() {
        cancelLaunch()
        if (!access.openAppInfo(activity, activity.packageName)) message = "Android's app info screen could not be opened."
    }
    fun openUsageSettings() {
        cancelLaunch()
        if (!access.snapshot().usageAccess) requestedSetup = SetupPermission.USAGE
        else if (!access.openUsageSettings(activity)) message = "Android's Usage access settings could not be opened."
    }
    fun openProtectionSettings() {
        cancelLaunch()
        requestedSetup = SetupPermission.APP_LIMITS
    }
    fun allowSetup(step: SetupPermission) {
        if (setupBusy) return
        setupBusy = true
        scope.launch {
            try {
                if (step == SetupPermission.APP_LIMITS && !store.state.value.focusConsent &&
                    !store.update { it.copy(focusConsent = true) }) return@launch
                val opened = when (step) {
                    SetupPermission.HOME -> access.requestHome(activity)
                    SetupPermission.USAGE -> access.openUsageSettings(activity)
                    SetupPermission.APP_LIMITS -> access.snapshot().serviceConnected || access.openAccessibilitySettings(activity)
                    SetupPermission.DO_NOT_DISTURB -> quietController.openAccessSettings(activity)
                }
                if (opened && step == SetupPermission.APP_LIMITS) requestedSetup = null
                if (!opened) message = "Android's access settings could not be opened. Please try again."
            } finally { setupBusy = false }
        }
    }
    fun skipSetup(step: SetupPermission) {
        if (setupBusy) return
        setupBusy = true
        scope.launch {
            try {
                if (store.update { current ->
                    val seen = current.setupSeen + step
                    current.copy(setupSeen = seen, setupGranted = current.setupGranted - step,
                        onboarded = current.onboarded || seen.size == SetupPermission.entries.size)
                }) requestedSetup = null
            } finally { setupBusy = false }
        }
    }
    fun dismissHomeGestures() {
        if (setupBusy) return
        setupBusy = true
        scope.launch {
            try { store.update { it.copy(homeGesturesExplained = true) } }
            finally { setupBusy = false }
        }
    }
    fun scheduleSaved(id: String) {
        val current = store.state.value
        if (current.focusConsent && access.snapshot().serviceConnected && current.schedules.any { it.id == id && it.enabled })
            finishGoal(OnboardingGoal.LIMITS, true)
    }
    fun openDailyLimit(target: AppTarget) {
        val snapshot = access.snapshot()
        when {
            !snapshot.usageAccess -> openUsageSettings()
            !snapshot.canEnforceDailyLimits(store.state.value.focusConsent) -> openProtectionSettings()
            else -> limitPicker = target.componentString
        }
    }
    fun openSourceCode() {
        if (!support.sourceCode(activity)) message = "The source code page could not be opened."
    }
    fun changeFeedBlocking(enabled: Boolean) {
        cancelLaunch()
        if (!enabled) disablingFeeds = true
        else if (store.state.value.feedBlockingConsentVersion != InfiniteFeedPages.CONSENT_VERSION || !access.snapshot().serviceConnected)
            feedDisclosure = true
        else scope.launch {
            val saved = store.update { it.copy(blockInfiniteFeeds = true) }
            finishGoal(OnboardingGoal.FEEDS, saved && access.snapshot().serviceConnected)
        }
    }
    fun confirmDisableFeeds() {
        if (savingFeedChange || !disablingFeeds) return
        savingFeedChange = true
        scope.launch {
            try {
                if (store.update { it.copy(blockInfiniteFeeds = false) }) disablingFeeds = false
            } finally { savingFeedChange = false }
        }
    }
    fun skipFeedBlocking() {
        if (setupBusy) return
        feedDisclosure = false
        finishGoal(OnboardingGoal.FEEDS, false)
    }
    fun allowFeedBlocking(acceptsSupportRoute: Boolean) {
        if (setupBusy) return
        setupBusy = true
        scope.launch {
            try {
                if (!store.update { it.copy(blockInfiniteFeeds = true,
                        feedSupportAllowed = it.feedSupportAllowed || acceptsSupportRoute,
                        feedBlockingConsentVersion = InfiniteFeedPages.CONSENT_VERSION) }) return@launch
                if (!access.snapshot().serviceConnected && !access.openAccessibilitySettings(activity))
                    message = "Android accessibility settings could not be opened."
            } finally { setupBusy = false }
        }
    }
    // First run ends inside the feature the person asked for.
    fun startGoal(goal: OnboardingGoal) {
        when (goal) {
            OnboardingGoal.FEEDS -> {
                navigate(Destination.SETTINGS)
                // Existing protection stays active while a returning user reviews the new destination.
                if (!store.state.value.feedSupportAllowed) feedDisclosure = true else changeFeedBlocking(true)
            }
            OnboardingGoal.BLOCK_APPS -> {
                navigate(Destination.HOME_SETTINGS)
                // Do Not Disturb needs its own access, so it stays on only where that is already granted.
                val quietAccess = quietSnapshot?.accessGranted == true
                // The app picker opens at once, so nothing else shows while the switch is saved.
                focusQuickStart = true
                quietSettings = true
                focusAppsEditor = true
                save({ it.copy(focusSwitchBlockApps = true, focusSwitchDnd = it.focusSwitchDnd && quietAccess) })
            }
            OnboardingGoal.LIMITS -> navigate(Destination.FOCUS)
            OnboardingGoal.HOME -> openFavorites()
        }
        configuringGoal = goal
    }
    // A goal with its access in place starts at once, so no other screen shows in between. Any other waits for its setup screens.
    fun startOrQueue(goal: OnboardingGoal, ready: Boolean) { if (ready) startGoal(goal) else goalStart = goal }
    // First run asks for the access every ticked goal needs, then runs the goals one after another. Limit app time goes
    // last: it opens Detox with nothing to finish, so a goal after it would cover the page at once.
    fun finishIntro(goals: List<OnboardingGoal>) {
        if (setupBusy) return
        setupBusy = true
        scope.launch {
            try {
                val queue = goals.sortedBy { it == OnboardingGoal.LIMITS }
                val skipped = skippedPermissions(goals)
                val ready = (SetupPermission.entries - skipped - permissions.setupPermissions(store.state.value.focusConsent, quietSnapshot?.accessGranted == true)).isEmpty()
                // Ticking the Home screen counts as asking for the Home screen.
                if (store.update { it.copy(onboardingGoal = OnboardingGoal.HOME.takeIf { it in goals } ?: queue.first(), nextGoals = queue.drop(1),
                        setupSeen = it.setupSeen + skipped, onboarded = it.onboarded || ready) }) startOrQueue(queue.first(), ready)
            } finally { setupBusy = false }
        }
    }
    // Starts a goal picked after first run. Access it still misses goes through the setup screens first, as at first run.
    fun takeNextGoal(goal: OnboardingGoal) {
        if (setupBusy) return
        setupBusy = true
        scope.launch {
            try {
                val granted = permissions.setupPermissions(store.state.value.focusConsent, quietSnapshot?.accessGranted == true)
                val missing = goal.permissions - granted
                // Access granted before and lost since is asked for again without being marked unseen.
                // Picking the Home screen goal later counts as asking for the Home screen, as it does at first run.
                if (store.update { it.copy(onboardingGoal = if (goal == OnboardingGoal.HOME) goal else it.onboardingGoal,
                        setupSeen = it.setupSeen - (missing - it.setupGranted), onboarded = missing.isEmpty()) }) startOrQueue(goal, missing.isEmpty())
            } finally { setupBusy = false }
        }
    }
    // The next goal ticked at first run. Its access was asked for with the rest, so it starts as it is; a feature
    // still missing access asks for it when used.
    fun takeQueuedGoal(goal: OnboardingGoal) {
        if (setupBusy) return
        setupBusy = true
        startGoal(goal)
        scope.launch {
            try { if (!store.update { it.copy(nextGoals = it.nextGoals - goal) }) message = "Your change could not be saved. Please try again." }
            finally { setupBusy = false }
        }
    }
    fun performHomeAction(direction: SwipeDirection) {
        when (settings.homeAction(direction)) {
            HomeAction.APPS -> {
                openSearch()
                autoVoiceOnOpen = direction == SwipeDirection.UP && settings.voiceSearchOnSwipeUp
            }
            HomeAction.CAMERA -> useShortcut("Camera")
            HomeAction.PHONE -> useShortcut("Phone")
            HomeAction.NOTIFICATIONS -> {
                cancelLaunch()
                if (!NotificationPanelController.open(activity)) disclosure = true
            }
            HomeAction.SETTINGS -> navigate(Destination.SETTINGS)
            HomeAction.DETOX -> navigate(Destination.FOCUS)
            HomeAction.APP -> {
                val target = apps.firstOrNull { it.componentString == settings.swipeApps[direction] }
                if (target == null) message = "The app assigned to ${direction.label.lowercase()} is unavailable. Choose another in Home screen settings."
                else requestLaunch(target)
            }
            HomeAction.NONE -> Unit
        }
    }
    fun dismissBlock() { blocked = null; FocusAccessibilityService.clearPendingBlock() }

    val setupGrants = quietSnapshot?.let { permissions.setupPermissions(settings.focusConsent, it.accessGranted) }
    // First run opens with the questions; the setup screens for the chosen goal follow.
    val introVisible = setupGrants != null && !settings.onboarded && settings.onboardingGoal == null
    val automaticSetup = setupGrants?.takeUnless { settings.onboarded || introVisible }?.let { nextSetupPermission(settings.setupSeen, settings.setupGranted, it) }
    val setupStep = automaticSetup ?: requestedSetup
    // First run's daily time, read once Usage access is allowed. The question waits for the read, and is asked if it fails.
    var dailyMillis by remember { mutableStateOf<Long?>(null) }
    var dailyRead by remember { mutableStateOf(false) }
    LaunchedEffect(introVisible, permissions.usageAccess) {
        if (!introVisible || !permissions.usageAccess || dailyRead) return@LaunchedEffect
        try { dailyMillis = repository.averageDailyMillis() }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { }
        dailyRead = true
    }
    val feedConsentCurrent = settings.feedBlockingConsentVersion == InfiniteFeedPages.CONSENT_VERSION &&
        (configuringGoal != OnboardingGoal.FEEDS || settings.feedSupportAllowed)
    LaunchedEffect(feedDisclosure, permissions.serviceConnected, settings.blockInfiniteFeeds, feedConsentCurrent) {
        if (feedDisclosure && permissions.serviceConnected && settings.blockInfiniteFeeds && feedConsentCurrent) {
            feedDisclosure = false
            finishGoal(OnboardingGoal.FEEDS, true)
        }
    }
    LaunchedEffect(setupGrants, settings.setupSeen, settings.setupGranted, requestedSetup) {
        val granted = setupGrants ?: return@LaunchedEffect
        if (requestedSetup != SetupPermission.APP_LIMITS && requestedSetup in granted) requestedSetup = null
        val current = store.state.value
        val seen = current.setupSeen + granted
        val remembered = current.setupGranted + granted
        val completed = current.onboardingGoal != null && seen.size == SetupPermission.entries.size &&
            nextSetupPermission(seen, remembered, granted) == null
        if (seen != current.setupSeen || remembered != current.setupGranted || completed && !current.onboarded) {
            store.update { it.copy(setupSeen = it.setupSeen + granted, setupGranted = it.setupGranted + granted,
                onboarded = it.onboarded || completed) }
        }
    }
    LaunchedEffect(automaticSetup) {
        if (automaticSetup != null) navigate(destination)
    }
    LaunchedEffect(goalStart, settings.onboarded, setupStep) {
        val goal = goalStart ?: return@LaunchedEffect
        if (settings.onboarded && setupStep == null) { goalStart = null; startGoal(goal) }
    }
    // After the first-run app choice, Focus switches on as soon as app blocking access is in place.
    LaunchedEffect(focusQuickStart, focusAppsEditor, setupStep, permissions.serviceConnected, settings.focusConsent, settings.focusSwitchPackages) {
        if (!focusQuickStart || focusAppsEditor || setupStep != null) return@LaunchedEffect
        val current = store.state.value
        if (current.focusSwitchPackages.isEmpty()) focusQuickStart = false
        else if (current.focusConsent && permissions.serviceConnected) {
            focusQuickStart = false
            if (!current.focusSwitchEnabled) setFocusSwitch(true)
            else if (current.focusSwitchBlockedPackages.isNotEmpty()) finishGoal(OnboardingGoal.BLOCK_APPS, true)
        }
    }
    LaunchedEffect(resumes, serviceConnected) {
        permissions = access.snapshot()
        if (foreground) {
            loadApps()
            refreshUsage()
        }
    }
    LaunchedEffect(foreground, resumes, destination, quietSettings) {
        if (foreground) {
            while (true) {
                quietSnapshot = quietController.refresh()
                if (quietSettings) volumeSnapshot = volumeController.refresh()
                if (destination != Destination.HOME && !quietSettings) break
                delay(1_000)
            }
        }
    }
    LaunchedEffect(settings.focusSwitchEnabled) {
        if (!settings.focusSwitchEnabled && blocked?.reason?.type == BlockType.FOCUS_SWITCH) {
            blocked = null
            FocusAccessibilityService.clearPendingBlock()
        }
    }
    LaunchedEffect(quietRequests) {
        if (quietRequests > 0) { closeSupport(); navigate(Destination.SETTINGS); openQuietSettings() }
    }
    LaunchedEffect(Unit) {
        catalog.changes.collect { loadApps() }
    }
    LaunchedEffect(settings.rules, settings.schedules) { if (foreground) refreshUsage() }
    LaunchedEffect(destination) {
        if (foreground && destination == Destination.FOCUS) refreshUsage()
        if (foreground && destination == Destination.APPS && !catalogReady && !loadingApps) loadApps()
    }
    LaunchedEffect(pendingBlock) { pendingBlock?.let { closeSupport(); navigate(Destination.HOME); blocked = it } }
    LaunchedEffect(apps) {
        val pending = pauseRequest
        if (catalogReady && pending != null && pending.intent == null && apps.none { it.componentString == pending.target.componentString }) cancelLaunch()
    }
    LaunchedEffect(pauseRequest, foreground) {
        if (!foreground) { cancelLaunch(); return@LaunchedEffect }
        if (pauseRequest != null) {
            while (pauseRequest != null) {
                val remaining = (pauseDeadline - SystemClock.elapsedRealtime()).coerceAtLeast(0)
                pauseRemaining = ceil(remaining / 1000.0).toInt()
                if (remaining == 0L) break
                delay(min(remaining, 1000L))
            }
        }
    }

    BackHandler {
        navigate(navigationParent(destination, path))
    }
    // White on black throughout; the window theme already paints the system bars black.
    val palette = Palette(Color.Black, Color.White)
    val betweenGoals = settings.onboarded && configuringGoal == null && goalStart == null && setupStep == null &&
        !feedDisclosure && !setupBusy && blocked == null && pauseRequest == null && unavailableTarget == null
    val setupSupport = setupSupportPending && betweenGoals && settings.nextGoals.isEmpty()
    val editorRoute = when {
        favoritesEditor -> EditorRoute(EditorKind.FAVORITES)
        scheduleEditor -> EditorRoute(EditorKind.SCHEDULE, editingScheduleId)
        hiddenAppsSettings -> EditorRoute(EditorKind.HIDDEN_APPS)
        pickingSwipeApp != null -> EditorRoute(EditorKind.SWIPE_APP, pickingSwipeApp?.name)
        focusAppsEditor -> EditorRoute(EditorKind.FOCUS_APPS)
        switchPositionEditor -> EditorRoute(EditorKind.SWITCH_POSITION)
        disablingFeeds -> EditorRoute(EditorKind.DISABLE_FEEDS)
        setupSupport || (supportSheet && (followUp || tips != null)) -> EditorRoute(EditorKind.SUPPORT)
        quietSettings -> EditorRoute(EditorKind.QUIET)
        privacy -> EditorRoute(EditorKind.PRIVACY)
        monochromeSettings -> EditorRoute(EditorKind.MONOCHROME)
        else -> null
    }
    val onHome = settings.onboarded && goalStart == null && setupStep == null && !feedDisclosure && destination == Destination.HOME &&
        editorRoute == null && blocked == null && pauseRequest == null && unavailableTarget == null
    // The goals ticked at first run follow one another: the next starts once nothing from the one before is open.
    val queuedGoal = settings.nextGoals.firstOrNull()?.takeIf { betweenGoals && editorRoute == null }
    LaunchedEffect(queuedGoal) { queuedGoal?.let(::takeQueuedGoal) }
    // The Home screen is for people who picked it or made this Android's Home app. Anyone else opens the app on the goals.
    val goalPicker = onHome && settings.nextGoals.isEmpty() && !permissions.isDefaultHome && settings.onboardingGoal != OnboardingGoal.HOME
    val setupVisible = setupGrants == null || introVisible || setupStep != null || feedDisclosure || goalPicker || goalStart != null || queuedGoal != null
    val showHomeGestures = destination == Destination.HOME && !setupVisible && editorRoute == null &&
        !settings.homeGesturesExplained && blocked == null && pauseRequest == null && unavailableTarget == null
    val reviewReady = reviewPage == destination && foreground && betweenGoals && !setupVisible && !showHomeGestures &&
        editorRoute == null && !supportSheet && !setupSupportPending && selectedTip == null && feedSupportUntil == 0L &&
        pendingBlock == null && !launching && searchDrag == 0f && appOptionsComponent == null &&
        pausePicker == null && limitPicker == null && !disclosure
    LaunchedEffect(reviewPage, reviewReady) {
        if (reviewPage == null) return@LaunchedEffect
        if (reviewReady) {
            // Let the editor close and any Focus status toast clear. Moving on cancels this opportunity.
            delay(2_500)
            offerPlayReview(activity, supportHistory, store.state.value)
            remainingSupport = supportHistory.remaining
        }
        reviewPage = null
    }
    LaunchedEffect(homeRequests) {
        if (homeRequests > 0) {
            closeSupport()
            navigate(Destination.HOME)
        }
    }
    LaunchedEffect(feedSupportUntil, foreground, setupGrants != null) {
        if (feedSupportUntil == 0L || !foreground || setupGrants == null) return@LaunchedEffect
        if (activity.takeFeedSupport(feedSupportUntil) && pendingBlock == null &&
            betweenGoals && editorRoute == null && selectedTip == null && supportHistory.feedReady(store.state.value)) {
            navigate(Destination.HOME)
            openSupport(later = true)
        }
    }
    val drawerPreview = if (destination == Destination.HOME) (searchDrag / viewportHeight).coerceIn(0f, 1f) else 0f
    val drawerOpening = animateFloatAsState(if (destination == Destination.APPS) 1f else drawerPreview,
        if (destination == Destination.APPS && initiallySearchingApps) tween(220, easing = LinearOutSlowInEasing) else snap(),
        label = "Search opening")
    val drawerSettled by remember { derivedStateOf { drawerOpening.value == 1f } }
    val drawerVisible = destination == Destination.APPS || drawerPreview > 0f
    LaunchedEffect(destination, editorRoute, setupVisible) {
        if (destination != Destination.APPS || editorRoute != null || setupVisible) keyboard?.hide()
    }
    val backAction = rememberUpdatedState { activity.onBackPressedDispatcher.onBackPressed() }
    CompositionLocalProvider(LocalPalette provides palette) {
        Box(Modifier.fillMaxSize().background(palette.paper).systemBarsPadding()
            .onSizeChanged { viewportHeight = it.height.toFloat().coerceAtLeast(1f) }
            .pointerInput(destination, editorRoute, foreground, setupStep, feedDisclosure) {
                if (!foreground) return@pointerInput
                if (setupStep != null) detectBackSwipe { skipSetup(setupStep) }
                else if (feedDisclosure) detectBackSwipe { skipFeedBlocking() }
                else if (destination != Destination.HOME || editorRoute != null) detectBackSwipe { backAction.value() }
            }, contentAlignment = Alignment.TopCenter) {
            val page = if (destination == Destination.APPS) Destination.HOME else destination
            Box(Modifier.fillMaxSize()
                .then(if (drawerVisible || editorRoute != null || setupVisible || showHomeGestures) Modifier.clearAndSetSemantics { } else Modifier)) {
                key(page) {
                savedScreens.SaveableStateProvider(page) {
                    Column(Modifier.fillMaxSize().background(palette.paper).semantics { contentDescription = "${page.title} screen" }) {
                        if (page != Destination.HOME) {
                            val parent = navigationParent(page, path)
                            BackToolbar(parent.title, { navigate(parent) })
                        }
                        Box(Modifier.weight(1f).align(Alignment.CenterHorizontally).then(if (page == Destination.HOME) Modifier.fillMaxWidth()
                            else Modifier.contentMargins().padding(vertical = 12.dp))) {
                                when (page) {
                                    Destination.APPS -> Unit
                                    Destination.HOME -> HomeScreen(
                                        apps = apps, settings = settings, active = foreground && destination == Destination.HOME && editorRoute == null && !showHomeGestures,
                                        catalogReady = catalogReady, onLaunch = { requestLaunch(it) }, onApps = ::openSearch, onHomeAction = ::performHomeAction,
                                        onFavorites = ::openFavorites, isLoading = loadingApps,
                                        doNotDisturbEnabled = settings.focusSwitchEnabled, doNotDisturbBusy = quietBusy || quietSnapshot == null,
                                        onDoNotDisturbChange = ::setFocusSwitch,
                                        onDoNotDisturbSettings = ::openQuietSettings,
                                        doNotDisturbAccessGranted = (!settings.focusSwitchDnd || quietSnapshot?.accessGranted == true) &&
                                            (!settings.focusSwitchBlockApps || settings.focusConsent && permissions.serviceConnected),
                                        onDoNotDisturbAccess = { setFocusSwitch(true) },
                                        onAlarms = { useShortcut("Alarms") },
                                        onAppOptions = ::openAppOptions, onSearchDrag = { searchDrag = it })
                                    Destination.FOCUS -> FocusScreen(apps, settings, permissions, usage, loadingUsage,
                                        ::refreshUsage, ::openUsageSettings, ::openProtectionSettings,
                                        onPause = { pausePicker = it.componentString }, onLimit = ::openDailyLimit, isEssential = catalog::isEssential,
                                        onAppOptions = ::openAppOptions,
                                        onSchedule = { rule -> editingScheduleId = rule?.id; scheduleEditor = true },
                                        onToggleSchedule = { schedule -> save({ current -> current.copy(schedules = current.schedules.map {
                                            if (it.id == schedule.id) it.copy(enabled = !it.enabled) else it
                                        }) }) { scheduleSaved(schedule.id) } },
                                        active = foreground && editorRoute == null,
                                        initialPackage = controlsPackage)
                                    Destination.SETTINGS -> Page { SettingsScreen(settings, apps, permissions, catalogReady && !loadingApps,
                                        onPrivacy = { privacy = true }, onSupport = { openSupport() },
                                        onPermissions = { navigate(Destination.PERMISSIONS) },
                                        onRemoveMissing = { removeMissing = true }, onHomeSettings = { navigate(Destination.HOME_SETTINGS) },
                                        onFocus = { navigate(Destination.FOCUS) },
                                        onFeeds = ::changeFeedBlocking, onMonochrome = { monochromeSettings = true }) }
                                    Destination.PERMISSIONS -> Page { PermissionsScreen(permissions, quietSnapshot?.accessGranted,
                                        onAccessibilitySettings = {
                                            cancelLaunch()
                                            if (!access.openAccessibilitySettings(activity)) message = "Android accessibility settings could not be opened."
                                        },
                                        onUsageSettings = {
                                            cancelLaunch()
                                            if (!access.openUsageSettings(activity)) message = "Android's Usage access settings could not be opened."
                                        },
                                        onDndSettings = {
                                            cancelLaunch()
                                            if (!quietController.openAccessSettings(activity)) message = "Android's Do Not Disturb access settings could not be opened."
                                        },
                                        onAppPermissions = ::openAppPermissions,
                                        onDefaultHomeSettings = ::changeDefaultHome) }
                                    Destination.HOME_SETTINGS -> Page { HomeSettingsScreen(settings, apps, permissions,
                                        searchAppLabel = if (settings.searchAppPackage == null) "Automatic"
                                            else searchApps.firstOrNull { it.packageName == settings.searchAppPackage }?.label ?: "App unavailable",
                                        onSearchApp = { cancelLaunch(); searchAppChoices = true },
                                        onFavorites = ::openFavorites, onFocusSwitch = ::openQuietSettings, onHiddenApps = { hiddenAppsSettings = true },
                                        onHome = { if (permissions.isDefaultHome) changeDefaultHome() else openHomeSettings() },
                                        onSwipe = { editingSwipe = it },
                                        onVoiceSearch = { enabled -> save({ it.copy(voiceSearchOnSwipeUp = enabled) }) },
                                        onVoiceWebSearch = { enabled ->
                                            if (enabled) voiceWebSearchDisclosure = true
                                            else save({ it.copy(voiceWebSearchEnabled = false) })
                                        }) }
                                }
                        }
                    }
                }
                }
            }
            if (drawerVisible) {
                Box(Modifier.fillMaxSize().graphicsLayer {
                    alpha = .12f * searchDrawerReveal(destination, initiallySearchingApps, drawerOpening.value, drawerPreview)
                }.background(palette.ink))
                Column(Modifier.fillMaxSize()
                    .graphicsLayer {
                        translationY = viewportHeight * (1f - searchDrawerReveal(destination, initiallySearchingApps, drawerOpening.value, drawerPreview))
                    }
                    .background(palette.paper).imePadding()
                    .pointerInput(Unit) { detectTapGestures { } }
                    .then(if (destination != Destination.APPS || editorRoute != null || setupVisible) Modifier.clearAndSetSemantics { } else Modifier)
                    .semantics { contentDescription = "Apps screen" }) {
                    BackToolbar("Home", { navigate(Destination.HOME) }) {
                        Action("Settings") { navigate(Destination.SETTINGS) }
                    }
                    Box(Modifier.weight(1f).contentMargins().align(Alignment.CenterHorizontally)
                        .padding(vertical = 12.dp)) {
                        savedScreens.SaveableStateProvider("apps:$appsEntry") {
                            key(appsEntry) {
                                AppsScreen(apps, settings, loadingApps, appsEntry, { requestLaunch(it) },
                                    ::openAppOptions, ::searchWeb,
                                    onVoiceInputConsent = { save({ it.copy(voiceInputConsent = true) }) },
                                    onMicrophoneSettings = ::openAppPermissions,
                                    initiallySearching = destination == Destination.APPS && initiallySearchingApps && drawerSettled,
                                    autoVoiceSearch = autoVoiceOnOpen,
                                    active = destination == Destination.APPS && editorRoute == null && !setupVisible,
                                    catalogReady = catalogReady,
                                    onVoiceWebSearchSettings = { voiceWebSearchDisclosure = true },
                                    onHiddenApps = { cancelLaunch(); hiddenAppsSettings = true },
                                    usageMillis = usage?.recentMillis.orEmpty())
                            }
                        }
                    }
                }
            }

            Box(Modifier.fillMaxSize().imePadding().then(if (setupVisible) Modifier.clearAndSetSemantics { } else Modifier)) {
                val panel = editorRoute
                key(panel) {
                when (panel?.kind) {
                    EditorKind.DISABLE_FEEDS -> DisableFeedsDialog(savingFeedChange,
                        onCancel = { disablingFeeds = false }, onConfirm = ::confirmDisableFeeds)
                    EditorKind.FAVORITES -> FavoriteEditor(apps, settings, { favorites ->
                        val changed = favorites.isNotEmpty() && favorites.toList() != settings.favoriteComponents
                        save({ it.copy(favorites = favorites, favoriteOrder = favorites.toList()) }) {
                            val regularEdit = configuringGoal == null
                            finishGoal(OnboardingGoal.HOME, favorites.isNotEmpty())
                            navigate(Destination.HOME)
                            if (regularEdit && changed) reviewPage = Destination.HOME
                        }
                    }, { favoritesEditor = false; finishGoal(OnboardingGoal.HOME, false) })
                    EditorKind.HIDDEN_APPS -> HiddenAppsSheet(apps, settings, { hiddenAppsSettings = false }) { target ->
                        save({ it.copy(hiddenApps = it.hiddenApps - target.componentString) }) {
                            status = "${target.label} is back in your apps."
                        }
                    }
                    EditorKind.SWIPE_APP -> pickingSwipeApp?.let { direction ->
                        SwipeAppPicker(apps, settings, direction, { pickingSwipeApp = null }) { target ->
                            save({ it.withHomeApp(direction, target.componentString) }) { pickingSwipeApp = null }
                        }
                    }
                    EditorKind.SCHEDULE -> {
                        val existing = settings.schedules.firstOrNull { it.id == panel.id }
                        ScheduleEditor(existing, apps, catalog::isEssential,
                            { schedule -> save({ current -> current.copy(schedules = current.schedules.filterNot { it.id == schedule.id } + schedule) }) {
                                scheduleEditor = false
                                if (configuringGoal == null && schedule.enabled && schedule != existing)
                                    reviewPage = Destination.FOCUS
                                scheduleSaved(schedule.id)
                            } },
                            if (existing != null) ({ save({ current -> current.copy(schedules = current.schedules.filterNot { it.id == existing.id }) }) { scheduleEditor = false } }) else null,
                            { scheduleEditor = false })
                    }
                    EditorKind.SWITCH_POSITION -> SwitchPositionEditor(settings.silenceSwitchRight, settings.silenceSwitchHeight,
                        { right, height -> save({ it.copy(silenceSwitchRight = right, silenceSwitchHeight = height) }) { switchPositionEditor = false } },
                        { switchPositionEditor = false })
                    EditorKind.FOCUS_APPS -> FocusAppsEditor(apps, settings, catalog::isEssential,
                        { packages -> save({ it.copy(focusSwitchPackages = packages) }) {
                            focusAppsEditor = false
                            if (packages.isNotEmpty() && (!store.state.value.focusConsent || !access.snapshot().serviceConnected))
                                openProtectionSettings()
                        } },
                        { focusAppsEditor = false; focusQuickStart = false })
                    EditorKind.QUIET -> FocusSwitchSettings(settings, quietSnapshot, permissions, quietBusy, volumeSnapshot?.hasSavedVolumes == true,
                        onChange = ::setFocusSwitch, onSave = { transform ->
                            if (!quietBusy) {
                                quietBusy = true
                                scope.launch {
                                    try { if (!store.update(transform)) message = "Your change could not be saved. Please try again." }
                                    finally { quietBusy = false }
                                }
                            }
                        },
                        onPosition = { switchPositionEditor = true }, onApps = { focusAppsEditor = true },
                        onAccess = ::openQuietAccessSettings, onProtection = ::openProtectionSettings,
                        onExceptions = ::openAllowedInterruptions, onRestore = ::restorePreviousVolumes,
                        onForget = { forgetVolumeLevels = true }, onDismiss = {
                            quietSettings = false
                            focusQuickStart = false
                            finishGoal(OnboardingGoal.BLOCK_APPS, false)
                        })
                    EditorKind.SUPPORT -> {
                        LaunchedEffect(foreground) { if (foreground) markSupportSeen() }
                        val steps = if (followUp) remainingSupport else SupportStep.entries
                        val available = steps.filterNot { it == SupportStep.DONATE && tips?.isEmpty() == true }
                        val step = if (setupSupport) available.firstOrNull() else available.firstOrNull { it >= supportStep }
                        fun advance() {
                            val next = available.firstOrNull { step != null && it > step }
                            if (setupSupport || next == null) closeSupport() else supportStep = next
                        }
                        when (step) {
                            null -> LaunchedEffect(Unit) { closeSupport() }
                            SupportStep.DONATE -> DonationScreen(tips, busy = selectedTip != null,
                                onGive = { tipJar.give(activity, it) }, onSkip = ::advance,
                                onBack = ::closeSupport, fromSetup = setupSupport)
                            SupportStep.SHARE, SupportStep.REVIEW -> QuestionScreen(
                                if (step == SupportStep.SHARE) "Help others detox?" else "Feedback",
                                onBack = {
                                    val previous = available.lastOrNull { it < step }
                                    if (previous == null || followUp) closeSupport() else supportStep = previous
                                },
                                action = { Action("Not now", Modifier.fillMaxWidth(), onClick = ::advance) }
                            ) {
                                if (setupSupport) Copy(PROJECT_PURPOSE, Modifier.padding(8.dp))
                                if (step == SupportStep.SHARE) {
                                    TextRow("Share on social media") {
                                        cancelLaunch()
                                        if (support.recommend(activity)) advance()
                                        else message = "The share sheet could not be opened."
                                    }
                                } else {
                                    TextRow("Review on Google Play") {
                                        cancelLaunch()
                                        if (support.leaveReview(activity)) {
                                            supportHistory.recordFeedback()
                                            closeSupport()
                                        } else message = "The Google Play listing could not be opened."
                                    }
                                    TextRow("Request a feature / report a bug") {
                                        cancelLaunch()
                                        if (support.contact(activity)) {
                                            supportHistory.recordFeedback()
                                            closeSupport()
                                        } else message = "No email app could be opened. Email contact@trueblueinteractive.com."
                                    }
                                }
                            }
                        }
                    }
                    EditorKind.PRIVACY -> Sheet("Privacy and help", { privacy = false }) {
                        TextRow("Privacy policy") {
                            if (!support.privacyPolicy(activity)) message = "The privacy policy could not be opened."
                        }
                        TextRow("Source code", onClick = ::openSourceCode)
                        // As the launcher, offer switching away first: the blocking keeps working without it.
                        TextRow("Uninstall") { if (permissions.isDefaultHome) uninstallChoice = true else uninstallApp() }
                        Copy("Favorites, settings, rules and schedules stay on this device. There is no account, ads or remote analytics. Android backup is disabled. The app is open source.", Modifier.padding(8.dp))
                        Copy("Typing searches visible apps on this phone. There are no online suggestions. Search web or keyboard Search sends your query to the app chosen in Home screen → Search app. Apps use their own search engine when supported; other browsers open Google results. Automatic uses Google when available, then your default search app or browser. No app list or usage records are attached.", Modifier.padding(8.dp))
                        Copy("Speech opens a single exact app-name match. Unmatched speech stays in the field unless you submit it or separately enable Automatic voice web search in Home screen settings. That option is off by default. Cancel stops further search actions and keeps the draft editable.", Modifier.padding(8.dp))
                        Copy("Usage access reads Android's existing app-usage records for the first-launch total, daily limits and the Detox graph. This app does not collect or store its own usage history. Android's native totals can overlap when multiple apps are foreground at once.", Modifier.padding(8.dp))
                        Copy("Daily limits require Usage access and connected Accessibility enforcement. Schedules require connected enforcement. Opening pauses work through this launcher independently. Infinite-feed blocking has separate consent before inspecting control identifiers; it does not store screen content, messages or videos.", Modifier.padding(8.dp))
                        Copy("Support this project can open an email draft, Android's share sheet or the Google Play listing. After you’ve used the app, Google Play may also offer a review card once. You choose what to send. The app cannot see whether you submitted a review. No search queries, usage records or app list are attached. Google Play handles tips without sharing payment details with this app.", Modifier.padding(8.dp))
                        Copy("Before first use, voice search explains that your phone's speech service may process audio online. Continue saves your agreement before Android microphone access is requested. Not now keeps typing available. This also applies to voice search on swipe up. The service handles speech under its own privacy policy; this app receives recognized text and does not save audio.", Modifier.padding(8.dp))
                        Copy("The Focus switch runs your selected controls. Do Not Disturb uses Android's allowed exceptions and leaves volume sliders unchanged. Notification-policy access does not read notifications or contacts.", Modifier.padding(8.dp))
                        Copy("Black & white everything opens Android's color correction. Applying a black lock screen replaces its wallpaper; the previous image is not read or saved.", Modifier.padding(8.dp))
                        Copy("To leave this launcher, use Home screen → Change default home. Uninstalling removes this app's local settings; Android's usage history is separate. Hidden apps can be restored under Home screen → Hidden apps.", Modifier.padding(8.dp))
                    }
                    EditorKind.MONOCHROME -> Sheet("Black & white everything", { monochromeSettings = false }) {
                        TextRow("Phone colors") {
                            if (!monochrome.openSettings(activity)) message = "Android color settings could not be opened."
                        }
                        TextRow("Lock screen") { lockWallpaperConfirm = true }
                    }
                    null -> Unit
                }
                }
            }

            pausePicker?.let { component -> apps.firstOrNull { it.componentString == component }?.let { target ->
                OpeningPausePicker(target, settings.rules[target.packageName], { seconds ->
                    save({ current -> current.withAppControls(target.packageName,
                        AppRule(current.rules[target.packageName]?.dailyLimitMinutes ?: 0, seconds)) }) {
                        pausePicker = null
                        if (seconds > 0) finishGoal(OnboardingGoal.LIMITS, true)
                    }
                }, { pausePicker = null })
            } }
            limitPicker?.let { component -> apps.firstOrNull { it.componentString == component }?.let { target ->
                DailyLimitPicker(target, settings.rules[target.packageName], { minutes ->
                    if (!access.snapshot().canEnforceDailyLimits(store.state.value.focusConsent)) {
                        limitPicker = null
                        openDailyLimit(target)
                    } else save({ current -> current.withAppControls(target.packageName,
                        AppRule(minutes, current.rules[target.packageName]?.pauseSeconds ?: 0)) }) {
                        limitPicker = null
                        if (minutes > 0) finishGoal(OnboardingGoal.LIMITS, true)
                    }
                }, { limitPicker = null })
            } }
            if (searchAppChoices) ContextSheet("Search app", { searchAppChoices = false }) {
                Copy("Automatic uses Google when available, otherwise your default search app or browser.")
                Copy("Apps use their own search engine when supported. Other browsers open Google results.")
                Column {
                    Action("Automatic", Modifier.fillMaxWidth(), selected = settings.searchAppPackage == null, isSelection = true) {
                        save({ it.copy(searchAppPackage = null) }) { searchAppChoices = false }
                    }
                    searchApps.forEach { app ->
                        Action(app.label, Modifier.fillMaxWidth(), selected = settings.searchAppPackage == app.packageName, isSelection = true) {
                            save({ it.copy(searchAppPackage = app.packageName) }) { searchAppChoices = false }
                        }
                    }
                }
                if (searchApps.isEmpty()) Copy(if (loadingApps) "Loading search apps…" else "Install or enable a search app or browser to search the web.")
            }
            editingSwipe?.let { direction -> ContextSheet(direction.label, { editingSwipe = null }) {
                HomeAction.entries.forEach { action ->
                    Action(action.label, Modifier.fillMaxWidth(), selected = settings.homeAction(direction) == action, isSelection = true) {
                        if (action == HomeAction.APP) { editingSwipe = null; pickingSwipeApp = direction }
                        else save({ it.withHomeAction(direction, action) }) { editingSwipe = null }
                    }
                }
            } }
            if (voiceWebSearchDisclosure) ContextSheet("Automatic voice web search", { voiceWebSearchDisclosure = false }) {
                Copy("After speech recognition finishes, send the recognized words to your selected search app and open a web search automatically when no visible app matches. This can include misheard words and hidden-app names. The app and its search provider receive the query and connection information under their own privacy policies. Change the app in Home screen → Search app.")
                Copy("This is optional and off by default. Cancel keeps the draft out of further search requests. Android's speech provider may already have processed audio online. Turn this off in Home screen settings anytime.")
                Action("Enable", Modifier.fillMaxWidth(), selected = true) {
                    save({ it.copy(voiceWebSearchEnabled = true) }) { voiceWebSearchDisclosure = false }
                }
                Action("Not now", Modifier.fillMaxWidth()) { voiceWebSearchDisclosure = false }
            }
            if (uninstallChoice) ContextSheet(
                if (InfiniteFeedPages.enabled(settings.blockInfiniteFeeds, settings.feedBlockingConsentVersion)) "Keep Reels blocked?"
                    else "Just switch launcher?", { uninstallChoice = false }) {
                Action("Yes, switch launcher only", Modifier.fillMaxWidth(), selected = true) { uninstallChoice = false; changeDefaultHome() }
                Action("No, uninstall", Modifier.fillMaxWidth()) { uninstallChoice = false; uninstallApp() }
            }
            if (lockWallpaperConfirm) ContextSheet("Black lock screen", { if (!wallpaperBusy) lockWallpaperConfirm = false }) {
                Box(Modifier.fillMaxWidth().height(144.dp).background(Color.Black))
                Copy("Replace the lock-screen wallpaper with black.")
                Action("Apply", Modifier.fillMaxWidth(), selected = true, enabled = !wallpaperBusy) {
                    wallpaperBusy = true
                    scope.launch {
                        try {
                            val changed = withContext(Dispatchers.IO) { monochrome.setBlackLockWallpaper() }
                            if (changed) { lockWallpaperConfirm = false; status = "Lock-screen wallpaper updated." }
                            else message = "Android could not change the lock-screen wallpaper."
                        } finally { wallpaperBusy = false }
                    }
                }
            }
            if (forgetVolumeLevels) ContextSheet("Forget saved volumes?", { forgetVolumeLevels = false }) {
                Copy("Current volumes stay as they are. The saved levels will be deleted.")
                Action("Forget", enabled = !quietBusy) {
                    quietBusy = true
                    scope.launch {
                        try {
                            val result = volumeController.forgetSavedVolumes()
                            volumeSnapshot = result.snapshot
                            if (result.applied) forgetVolumeLevels = false
                            else result.error?.let { message = it }
                        } finally { quietBusy = false }
                    }
                }
            }
            appOptionsComponent?.let { component ->
                val target = apps.firstOrNull { it.componentString == component }
                if (target != null) ContextSheet(target.label, { appOptionsComponent = null }) {
                    val description = target.label + if (apps.count { it.label == target.label } > 1) ": $component" else ""
                    val favoriteAction = if (component in settings.favorites) "Remove favorite" else "Add favorite"
                    Action(favoriteAction, Modifier.fillMaxWidth().semantics { contentDescription = "$favoriteAction: $description" }) {
                        scope.launch {
                            if (store.toggleFavorite(component)) appOptionsComponent = null
                            else message = "Your favorite could not be saved. Please try again."
                        }
                    }
                    Action("App controls", Modifier.fillMaxWidth().semantics { contentDescription = "App controls: $description" }) {
                        savedScreens.removeState(Destination.FOCUS)
                        navigate(Destination.FOCUS); controlsPackage = target.packageName
                    }
                    Action("Hide app", Modifier.fillMaxWidth().semantics { contentDescription = "Hide $description" }) { hideApp(target) }
                    Action("App info", Modifier.fillMaxWidth().semantics { contentDescription = "App info: $description" }) {
                        appOptionsComponent = null
                        if (!access.openAppInfo(activity, target.packageName)) message = "Android's app info screen could not be opened."
                    }
                    Action("Uninstall", Modifier.fillMaxWidth().semantics { contentDescription = "Uninstall: $description" }) {
                        appOptionsComponent = null
                        if (!access.requestUninstall(activity, target.packageName)) message = "Android's uninstall screen could not be opened."
                    }
                }
            }
            if (disclosure) ContextSheet("Notifications", { disclosure = false }) {
                Copy("Android Accessibility access lets your Home swipe open the notification panel. It does not read notification contents.")
                if (!permissions.serviceConnected) AccessibilityTutorial()
                Action("I agree · Open system settings", Modifier.fillMaxWidth(), selected = true) {
                    disclosure = false
                    if (!access.openAccessibilitySettings(activity)) message = "Android accessibility settings could not be opened."
                }
                Action("Not now", Modifier.fillMaxWidth()) { disclosure = false }
            }
            if (removeMissing) ContextSheet("Remove unavailable favorites?", { removeMissing = false }) {
                val available = apps.map { it.componentString }.toSet()
                val count = settings.favorites.count { it !in available }
                Copy("Remove $count unavailable favorite${if (count == 1) "" else "s"} from your home? Installed favorites and all focus rules stay as they are.")
                Action("Remove unavailable favorites", enabled = catalogReady && !loadingApps && count > 0) {
                    if (catalogReady && !loadingApps) save({ it.copy(favorites = it.favorites.intersect(available)) }) { removeMissing = false }
                }
                Action("Keep favorites") { removeMissing = false }
            }
            blocked?.let { entry -> ContextSheet(entry.label, ::dismissBlock) {
                Copy(entry.reason.label, size = 20)
                Copy(if (entry.reason.type == BlockType.FOCUS_SWITCH) "Available when Focus is switched off. Other saved limits may still apply."
                    else entry.reason.availableAt?.let { "Next available ${it.format(DateTimeFormatter.ofPattern("EEE d MMM, HH:mm"))}." } ?: "This app remains restricted by your active rules.")
                Action("Return home", Modifier.fillMaxWidth(), selected = true) {
                    if (access.openHome(activity)) navigate(Destination.HOME)
                    else message = "Android Home could not be opened."
                }
                if (entry.reason.type == BlockType.FOCUS_SWITCH) Action("Focus switch settings", Modifier.fillMaxWidth()) {
                    dismissBlock()
                    openQuietSettings()
                } else Action("Manage my rules", Modifier.fillMaxWidth()) { navigate(Destination.FOCUS) }
            } }
            unavailableTarget?.let { pending -> ContextSheet("Daily allowance unavailable", ::cancelLaunch) {
                val openingView = LocalView.current
                CancelOpeningOnWindowFocusLoss { if (unavailableTarget === pending) cancelLaunch() }
                Copy("${pending.target.label}'s daily limit cannot be checked without readable usage data. Scheduled boundaries are still checked.")
                Action("Manage usage access", Modifier.fillMaxWidth(), selected = true, onClick = ::openUsageSettings)
                Action("Open without a usage check", Modifier.fillMaxWidth()) {
                    requestLaunch(pending.target, skipPause = pending.pauseCompleted, allowUnavailable = true,
                        intent = pending.intent, initiatingView = openingView)
                }
                Action("Cancel", Modifier.fillMaxWidth(), onClick = ::cancelLaunch)
            } }
            val pauseTarget = pauseRequest
            if (pauseTarget != null) {
                ContextSheet("Opening pause", ::cancelLaunch) {
                    val openingView = LocalView.current
                    CancelOpeningOnWindowFocusLoss { if (pauseRequest === pauseTarget) cancelLaunch() }
                    Copy("Open ${pauseTarget.target.label}?", size = 24, weight = FontWeight.Light)
                    OpeningPauseProgress(pauseDeadline, pauseDurationMillis, pauseRemaining)
                    Action("Open app", Modifier.fillMaxWidth(), selected = pauseRemaining == 0, enabled = pauseRemaining == 0) {
                        requestLaunch(pauseTarget.target, skipPause = true, allowUnavailable = pauseAllowUnavailableUsage,
                            intent = pauseTarget.intent, initiatingView = openingView)
                    }
                    Action("Cancel opening", Modifier.fillMaxWidth(), onClick = ::cancelLaunch)
                }
            }
            if (setupGrants == null) {
                Box(Modifier.fillMaxSize().background(palette.paper).pointerInput(Unit) { detectTapGestures { } }, contentAlignment = Alignment.Center) {
                    Copy("Checking Android access…", Modifier.padding(24.dp))
                }
            } else if (introVisible) {
                OnboardingIntro(setupBusy, permissions.usageAccess,
                    measured = dailyMillis?.takeIf { permissions.usageAccess }?.let { (it / 60_000).toInt() }?.takeIf { it > 0 },
                    loading = permissions.usageAccess && !dailyRead,
                    onAllowUsage = { if (!access.openUsageSettings(activity)) message = "Android's Usage access settings could not be opened." },
                    onFinish = ::finishIntro)
            } else if (setupStep != null) {
                val step = setupStep
                OnboardingScreen(step, step in settings.setupGranted && step !in setupGrants, setupBusy,
                    onAllow = { allowSetup(step) }, onSkip = { skipSetup(step) },
                    focusConsent = settings.focusConsent, permissions = permissions)
            } else if (feedDisclosure) {
                FeedPermissionScreen(permissions, consented = feedConsentCurrent,
                    showSupport = !feedConsentCurrent || settings.feedSupportAllowed, busy = setupBusy,
                    onAllow = { allowFeedBlocking(acceptsSupportRoute = !feedConsentCurrent) },
                    onSkip = ::skipFeedBlocking, onSourceCode = ::openSourceCode)
            } else if (goalPicker) {
                GoalListScreen("What do you want?", OnboardingGoal.entries, setupBusy, onStart = { takeNextGoal(it) },
                    action = "Settings", onAction = { navigate(Destination.SETTINGS) }, onBack = { activity.moveTaskToBack(true) })
            } else if (goalStart != null || queuedGoal != null) {
                // A chosen goal is about to start: the page behind stays covered in between.
                Box(Modifier.fillMaxSize().background(palette.paper))
            }
            if (showHomeGestures) HomeGesturesGuide(settings, apps, foreground, setupBusy, ::dismissHomeGestures)
        }
    }
}

@Composable
private fun HiddenAppsSheet(apps: List<AppTarget>, settings: LauncherSettings, onDismiss: () -> Unit, onShow: (AppTarget) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val hidden = remember(apps, settings.hiddenApps) {
        settings.hiddenApps.sorted().map { component ->
            apps.firstOrNull { it.componentString == component }
                ?: AppTarget(component, component.substringBefore('/'), "Unavailable app")
        }
    }
    Sheet("Hidden apps", onDismiss, scrollable = false) {
        if (hidden.isEmpty()) Copy("No hidden apps. To hide one, hold its name and choose Hide app.", Modifier.padding(8.dp))
        else AppSearchList(hidden, query, { query = it }, Modifier.weight(1f)) { target ->
            AppSearchRow(target, description = "Tap to unhide", onClickLabel = "Unhide app") { onShow(target) }
        }
    }
}
