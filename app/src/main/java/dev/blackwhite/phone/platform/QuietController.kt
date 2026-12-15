/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.platform

import android.app.Activity
import android.app.AutomaticZenRule
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.service.notification.Condition
import androidx.core.content.ContextCompat
import dev.blackwhite.phone.MainActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class QuietGlobalState { OFF, PRIORITY, ALARMS, NONE, UNKNOWN }
enum class QuietOwnedState { MISSING, DISABLED, ACTIVE, INACTIVE, UNKNOWN }
enum class QuietExceptionsScope { OWNED_RULE, SHARED_ANDROID, ANDROID_SETTINGS_ONLY }

data class QuietSnapshot(
    val accessGranted: Boolean = false,
    val globalDnd: QuietGlobalState = QuietGlobalState.UNKNOWN,
    val ownedRule: QuietOwnedState = QuietOwnedState.UNKNOWN,
    val ruleId: String? = null,
    val exceptionsScope: QuietExceptionsScope = QuietExceptionsScope.ANDROID_SETTINGS_ONLY,
    val error: String? = null,
) {
    val interruptionsAllowed: Boolean? get() = when (globalDnd) {
        QuietGlobalState.OFF -> true
        QuietGlobalState.PRIORITY, QuietGlobalState.ALARMS, QuietGlobalState.NONE -> false
        QuietGlobalState.UNKNOWN -> null
    }

    val doNotDisturbEnabled: Boolean? get() = interruptionsAllowed?.not()

    val switchOn: Boolean? get() = when {
        !accessGranted -> false
        ownedRule == QuietOwnedState.ACTIVE -> true
        ownedRule != QuietOwnedState.UNKNOWN -> false
        globalDnd == QuietGlobalState.UNKNOWN -> null
        else -> globalDnd != QuietGlobalState.OFF
    }
}

/** [applied] means Android accepted the commands; [snapshot] is a separate observation, which can lag. */
data class QuietResult(val snapshot: QuietSnapshot, val applied: Boolean, val error: String? = null)

/** Owns one Android mode. Global DND and this mode's activation are separate OS states. */
class QuietController internal constructor(
    private val backend: QuietBackend,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val mutex = Mutex()
    val changes: Flow<Unit> get() = backend.changes

    suspend fun refresh(): QuietSnapshot = mutex.withLock { withContext(dispatcher) { snapshot() } }

    /** Explicit setup may create an inactive rule; merely displaying Home never creates one. */
    suspend fun prepare(): QuietResult = mutate { rule -> rule ?: createRule() }

    suspend fun setEnabled(enabled: Boolean): QuietResult = mutate { existing ->
        val rule = existing ?: if (enabled) createRule() else {
            backend.releaseLegacyRule()
            return@mutate null
        }
        if (enabled && !backend.setRuleEnabled(rule.id, true))
            error("Android did not enable Do Not Disturb. Open its mode settings and try again.")
        // A legacy native manual-off snooze clears only after our condition completes a false/true cycle.
        if (enabled && !backend.supportsActivation) backend.setRuleActive(rule.id, false)
        backend.setRuleActive(rule.id, enabled)
        // Android 10–14 cannot read activation, so also disable the legacy rule for a verifiable Off.
        if (!enabled && !backend.supportsActivation && !backend.setRuleEnabled(rule.id, false))
            error("Android did not disable Do Not Disturb. Open its mode settings and try again.")
        backend.releaseLegacyRule()
        singleRule()
    }

    fun accessSettingsIntent(packageName: String): Intent {
        val highlightKey = ":settings:fragment_args_key"
        // shortcut: OEMs may ignore Settings highlight extras; verify this route on each supported phone.
        return Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
            .putExtra(highlightKey, packageName)
            .putExtra(":settings:show_fragment_args", Bundle().apply { putString(highlightKey, packageName) })
    }

    fun exceptionsSettingsIntent(snapshot: QuietSnapshot): Intent? = when (snapshot.exceptionsScope) {
        QuietExceptionsScope.OWNED_RULE -> snapshot.ruleId?.let {
            Intent(Settings.ACTION_AUTOMATIC_ZEN_RULE_SETTINGS)
                .putExtra(Settings.EXTRA_AUTOMATIC_ZEN_RULE_ID, it)
        }
        QuietExceptionsScope.SHARED_ANDROID, QuietExceptionsScope.ANDROID_SETTINGS_ONLY ->
            Intent(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS)
    }

    fun openAccessSettings(activity: Activity): Boolean = open(activity, accessSettingsIntent(activity.packageName)) ||
        open(activity, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))

    fun openExceptions(activity: Activity, snapshot: QuietSnapshot): Boolean = listOfNotNull(
        exceptionsSettingsIntent(snapshot),
        Intent(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS),
        Intent(Settings.ACTION_SOUND_SETTINGS),
    ).distinctBy { it.action }.any { open(activity, it) }

    private suspend fun mutate(action: (QuietRule?) -> QuietRule?): QuietResult = mutex.withLock {
        withContext(dispatcher) {
            if (!backendHasAccess()) {
                val message = "Allow Do Not Disturb access in Android to use this switch."
                return@withContext QuietResult(snapshot(message), false, message)
            }
            try {
                action(singleRule())
                val state = snapshot()
                QuietResult(state, state.error == null, state.error)
            } catch (failure: RuntimeException) {
                if (failure is CancellationException) throw failure
                val message = if (failure is SecurityException)
                    "Do Not Disturb access changed. Check access in Android and try again."
                else failure.message?.takeIf { it.startsWith("Android ") }
                    ?: "Android could not update Do Not Disturb. Check its mode settings and try again."
                QuietResult(snapshot(message), false, message)
            }
        }
    }

    private fun createRule(): QuietRule {
        val id = backend.createInactiveRule()
            ?: error("Android could not create this mode. Check Do Not Disturb access.")
        return singleRule()?.takeIf { it.id == id }
            ?: error("Android has not made this mode available yet. Try again.")
    }

    private fun singleRule(): QuietRule? {
        val rules = backend.rules()
        check(rules.size <= 1) { "Android has multiple modes for this app. Manage them in Android settings." }
        return rules.singleOrNull()
    }

    private fun backendHasAccess(): Boolean = try { backend.hasAccess() } catch (_: RuntimeException) { false }

    private fun snapshot(message: String? = null): QuietSnapshot {
        var error = message
        val global = try { backend.globalDnd() } catch (_: RuntimeException) {
            error = error ?: "Android's Do Not Disturb state is unavailable."
            QuietGlobalState.UNKNOWN
        }
        val access = backendHasAccess()
        val scope = when {
            !backend.supportsActivation -> QuietExceptionsScope.SHARED_ANDROID
            try { backend.hasNativeRuleSettings() } catch (_: RuntimeException) { false } -> QuietExceptionsScope.OWNED_RULE
            else -> QuietExceptionsScope.ANDROID_SETTINGS_ONLY
        }
        if (!access) return QuietSnapshot(false, global, exceptionsScope = scope, error = error)
        return try {
            val rule = singleRule()
            QuietSnapshot(true, global, when {
                rule == null -> QuietOwnedState.MISSING
                !rule.enabled -> QuietOwnedState.DISABLED
                else -> rule.activation
            }, rule?.id, scope, error)
        } catch (_: RuntimeException) {
            QuietSnapshot(true, global, exceptionsScope = scope,
                error = error ?: "Android's mode state is unavailable.")
        }
    }

    private fun open(activity: Activity, intent: Intent): Boolean = try {
        activity.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) { false } catch (_: SecurityException) { false }

    companion object {
        @Volatile private var instance: QuietController? = null
        fun get(context: Context): QuietController = instance ?: synchronized(this) {
            instance ?: QuietController(AndroidQuietBackend(context.applicationContext)).also { instance = it }
        }
    }
}

internal data class QuietRule(val id: String, val enabled: Boolean, val activation: QuietOwnedState)

/** The Android boundary keeps ownership and state-transition behavior testable without changing DND. */
internal interface QuietBackend {
    val supportsActivation: Boolean
    val changes: Flow<Unit>
    fun hasAccess(): Boolean
    fun globalDnd(): QuietGlobalState
    fun hasNativeRuleSettings(): Boolean
    fun rules(): List<QuietRule>
    fun createInactiveRule(): String?
    fun releaseLegacyRule()
    fun setRuleEnabled(id: String, enabled: Boolean): Boolean
    fun setRuleActive(id: String, active: Boolean)
}

private class AndroidQuietBackend(private val context: Context) : QuietBackend {
    private val manager get() = checkNotNull(context.getSystemService(NotificationManager::class.java))
    private val configuration = ComponentName(context, MainActivity::class.java)
    private val conditionId = Uri.Builder().scheme(Condition.SCHEME).authority(context.packageName).appendPath("quiet").build()
    override val supportsActivation get() = Build.VERSION.SDK_INT >= 35

    override val changes: Flow<Unit> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) { trySend(Unit) }
        }
        val filter = IntentFilter().apply {
            addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
            addAction(NotificationManager.ACTION_NOTIFICATION_POLICY_ACCESS_GRANTED_CHANGED)
            addAction(NotificationManager.ACTION_NOTIFICATION_POLICY_CHANGED)
            if (Build.VERSION.SDK_INT >= 30) addAction(NotificationManager.ACTION_AUTOMATIC_ZEN_RULE_STATUS_CHANGED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        trySend(Unit)
        awaitClose { context.unregisterReceiver(receiver) }
    }.conflate()

    override fun hasAccess() = manager.isNotificationPolicyAccessGranted

    override fun globalDnd() = when (manager.currentInterruptionFilter) {
        NotificationManager.INTERRUPTION_FILTER_ALL -> QuietGlobalState.OFF
        NotificationManager.INTERRUPTION_FILTER_PRIORITY -> QuietGlobalState.PRIORITY
        NotificationManager.INTERRUPTION_FILTER_ALARMS -> QuietGlobalState.ALARMS
        NotificationManager.INTERRUPTION_FILTER_NONE -> QuietGlobalState.NONE
        else -> QuietGlobalState.UNKNOWN
    }

    override fun hasNativeRuleSettings() = Build.VERSION.SDK_INT >= 35 && manager.areAutomaticZenRulesUserManaged()

    private fun ownsLegacy(rule: AutomaticZenRule) =
        rule.conditionId == conditionId && rule.configurationActivity == configuration

    // shortcut: Android's implicit rule has no owner/configuration Activity; refuse ambiguous matches if that changes.
    private fun owns(rule: AutomaticZenRule) = if (supportsActivation)
        rule.owner == null && rule.configurationActivity == null else ownsLegacy(rule)

    override fun rules(): List<QuietRule> = manager.automaticZenRules.mapNotNull { (id, rule) ->
        if (!owns(rule)) null else QuietRule(id, rule.isEnabled, if (supportsActivation) {
            when (manager.getAutomaticZenRuleState(id)) {
                Condition.STATE_TRUE -> QuietOwnedState.ACTIVE
                Condition.STATE_FALSE -> QuietOwnedState.INACTIVE
                else -> QuietOwnedState.UNKNOWN
            }
        } else QuietOwnedState.UNKNOWN)
    }

    override fun createInactiveRule(): String? {
        if (supportsActivation) {
            // Copy the opaque Android policy so its app exceptions survive without a lossy field conversion.
            manager.setNotificationPolicy(manager.notificationPolicy)
            return rules().singleOrNull()?.id
        }
        val rule = AutomaticZenRule("Do not disturb", null, configuration, conditionId, null,
            NotificationManager.INTERRUPTION_FILTER_PRIORITY, false)
        return manager.addAutomaticZenRule(rule)
    }

    override fun releaseLegacyRule() {
        if (!supportsActivation) return
        val legacy = manager.automaticZenRules.filterValues(::ownsLegacy)
        check(legacy.size <= 1) { "Android has multiple old modes for this app. Manage them in Android settings." }
        for ((id, rule) in legacy) {
            if (!rule.isEnabled) continue
            manager.setAutomaticZenRuleState(id,
                Condition(conditionId, "Do not disturb", Condition.STATE_FALSE, Condition.SOURCE_USER_ACTION))
            rule.isEnabled = false
            check(manager.updateAutomaticZenRule(id, rule)) {
                "Android could not disable the previous Do Not Disturb mode. Open its settings and try again."
            }
        }
    }

    override fun setRuleEnabled(id: String, enabled: Boolean): Boolean {
        val rule = manager.getAutomaticZenRule(id)?.takeIf(::owns) ?: return false
        if (rule.isEnabled == enabled) return true
        if (supportsActivation) return false
        rule.isEnabled = enabled
        return manager.updateAutomaticZenRule(id, rule)
    }

    override fun setRuleActive(id: String, active: Boolean) {
        check(manager.getAutomaticZenRule(id)?.let(::owns) == true) { "Android Do Not Disturb mode is unavailable." }
        if (supportsActivation) {
            manager.setInterruptionFilter(if (active) NotificationManager.INTERRUPTION_FILTER_PRIORITY
                else NotificationManager.INTERRUPTION_FILTER_ALL)
            return
        }
        val state = if (active) Condition.STATE_TRUE else Condition.STATE_FALSE
        manager.setAutomaticZenRuleState(id, Condition(conditionId, "Do not disturb", state))
    }
}
