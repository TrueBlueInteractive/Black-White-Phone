/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.data

import android.content.Context
import android.content.SharedPreferences
import dev.blackwhite.phone.domain.AppRule
import dev.blackwhite.phone.domain.BlockSchedule
import dev.blackwhite.phone.domain.LauncherSettings
import dev.blackwhite.phone.domain.HomeAction
import dev.blackwhite.phone.domain.OnboardingGoal
import dev.blackwhite.phone.domain.SwipeDirection
import dev.blackwhite.phone.domain.SetupPermission
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class SettingsStore internal constructor(private val preferences: SharedPreferences) {
    private val mutex = Mutex()
    private val mutableErrors = MutableStateFlow<String?>(null)
    val errors: StateFlow<String?> = mutableErrors.asStateFlow()
    private var damagedSettings: String? = null
    private val mutableState = MutableStateFlow(load())
    val state: StateFlow<LauncherSettings> = mutableState.asStateFlow()

    suspend fun update(transform: (LauncherSettings) -> LauncherSettings): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            try {
                val old = mutableState.value
                var next = transform(old)
                validate(next)
                next = next.copy(favoriteOrder = next.favoriteComponents)
                val encoded = encode(next).toString()
                val editor = preferences.edit()
                    .putString("previous", encode(old).toString())
                    .putString("settings", encoded)
                damagedSettings?.let {
                    editor.putString("damaged_settings", it)
                }
                if (!editor.commit()) {
                    mutableErrors.value = "Your change could not be saved. Free some device storage and try again."
                    false
                } else {
                    mutableState.value = next
                    damagedSettings = null
                    mutableErrors.value = null
                    true
                }
            } catch (error: IllegalArgumentException) {
                mutableErrors.value = error.message ?: "These settings could not be saved."
                false
            } catch (_: Exception) {
                mutableErrors.value = "Your change could not be saved. Your previous settings are still in use."
                false
            }
        }
    }

    suspend fun toggleFavorite(componentString: String): Boolean = update {
        it.copy(favorites = if (componentString in it.favorites) it.favorites - componentString else it.favorites + componentString)
    }

    private fun load(): LauncherSettings {
        val stored = preferences.all["settings"] ?: return LauncherSettings()
        val raw = stored.toString()
        return try {
            require(stored is String) { "Saved settings have an invalid format." }
            decode(JSONObject(raw))
        } catch (_: Exception) {
            damagedSettings = raw
            val previous = (preferences.all["previous"] as? String)?.let {
                runCatching { decode(JSONObject(it)) }.getOrNull()
            }
            mutableErrors.value = if (previous != null) {
                "Some settings could not be read. The previous setup was restored and focus protection paused. Check your rules before enabling it again."
            } else {
                "Your saved setup could not be read. The unreadable setup is retained for recovery; check your favorites and focus rules."
            }
            previous?.copy(focusConsent = false, blockInfiniteFeeds = false, focusSwitchEnabled = false,
                voiceInputConsent = false, voiceWebSearchEnabled = false) ?: LauncherSettings()
        }
    }

    private fun validate(settings: LauncherSettings) {
        require(settings.searchAppPackage == null || settings.searchAppPackage.matches(Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+"))) {
            "Choose a valid search app."
        }
        require(settings.favorites.none(String::isBlank)) { "A favorite needs a valid app target." }
        require(settings.favoriteOrder.none(String::isBlank) && settings.favoriteOrder.distinct().size == settings.favoriteOrder.size) {
            "Favorite order needs unique, valid app targets."
        }
        require(settings.hiddenApps.none(String::isBlank)) { "A hidden app needs a valid app target." }
        require(settings.swipeApps.values.none(String::isBlank) && SwipeDirection.entries.all {
            (settings.homeAction(it) == HomeAction.APP) == settings.swipeApps.containsKey(it)
        }) { "Choose an app for each Open app gesture." }
        require(settings.rules.keys.none(String::isBlank)) { "A focus rule needs a valid app." }
        require(settings.schedules.map { it.id }.distinct().size == settings.schedules.size) { "Schedules need unique identifiers." }
        require(settings.silenceSwitchHeight.isFinite() && settings.silenceSwitchHeight in 0f..1f) {
            "Choose a switch height from top to bottom."
        }
        require(settings.feedBlockingConsentVersion in 0..2) { "Saved feed blocking consent is invalid." }
        require(settings.setupSeen.containsAll(settings.setupGranted)) { "Saved setup progress is invalid." }
        require(settings.focusSwitchPackages.none(String::isBlank)) { "Choose valid apps for the Focus switch." }
    }

    private fun encode(settings: LauncherSettings): JSONObject = JSONObject().apply {
        put("version", 1)
        put("favorites", JSONArray(settings.favoriteComponents))
        put("favoriteOrder", JSONArray(settings.favoriteComponents))
        put("showInterruptionsOnHome", settings.showInterruptionsOnHome)
        put("doNotDisturbExplained", settings.doNotDisturbExplained)
        put("silenceSwitchRight", settings.silenceSwitchRight)
        put("silenceSwitchHeight", settings.silenceSwitchHeight)
        put("voiceSearchOnSwipeUp", settings.voiceSearchOnSwipeUp)
        put("voiceInputConsent", settings.voiceInputConsent)
        put("voiceWebSearchEnabled", settings.voiceWebSearchEnabled)
        settings.searchAppPackage?.let { put("searchAppPackage", it) }
        put("homeGesturesExplained", settings.homeGesturesExplained)
        put("supportInvitationSeen", settings.supportInvitationSeen)
        put("focusSwitchEnabled", settings.focusSwitchEnabled)
        put("focusSwitchDnd", settings.focusSwitchDnd)
        put("focusSwitchBlockApps", settings.focusSwitchBlockApps)
        put("focusSwitchPackages", JSONArray(settings.focusSwitchPackages.toList()))
        put("focusSwitchOwnsDnd", settings.focusSwitchOwnsDnd)
        put("focusSwitchOwnsGrayscale", settings.focusSwitchOwnsGrayscale)
        put("hiddenApps", JSONArray(settings.hiddenApps.toList()))
        put("swipeUpSearch", settings.swipeUpSearch)
        put("swipeLeft", settings.swipeLeft.name)
        put("swipeRight", settings.swipeRight.name)
        put("swipeUp", settings.swipeUp.name)
        put("swipeDown", settings.swipeDown.name)
        put("swipeApps", JSONObject().apply {
            settings.swipeApps.forEach { (direction, component) -> put(direction.name, component) }
        })
        put("onboarded", settings.onboarded)
        settings.onboardingGoal?.let { put("onboardingGoal", it.name) }
        put("nextGoals", JSONArray(settings.nextGoals.map { it.name }))
        put("setupSeen", JSONArray(settings.setupSeen.map { it.name }))
        put("setupGranted", JSONArray(settings.setupGranted.map { it.name }))
        put("focusConsent", settings.focusConsent)
        put("blockInfiniteFeeds", settings.blockInfiniteFeeds)
        put("feedBlockingConsentVersion", settings.feedBlockingConsentVersion)
        put("feedSupportAllowed", settings.feedSupportAllowed)
        put("rules", JSONObject().apply {
            settings.rules.forEach { (packageName, rule) ->
                put(packageName, JSONObject().apply {
                    put("dailyLimitMinutes", rule.dailyLimitMinutes)
                    put("pauseSeconds", rule.pauseSeconds)
                })
            }
        })
        put("schedules", JSONArray().apply {
            settings.schedules.forEach { schedule ->
                put(JSONObject().apply {
                    put("id", schedule.id)
                    put("name", schedule.name)
                    put("packages", JSONArray(schedule.packages.toList()))
                    put("weekdays", JSONArray(schedule.weekdays.sorted()))
                    put("startMinute", schedule.startMinute)
                    put("endMinute", schedule.endMinute)
                    put("enabled", schedule.enabled)
                })
            }
        })
    }

    private fun decode(json: JSONObject): LauncherSettings {
        require(json.getInt("version") == 1) { "Unsupported settings version." }
        val rules = json.getJSONObject("rules")
        val blockInfiniteFeeds = json.opt("blockInfiniteFeeds")
        require(!json.has("blockInfiniteFeeds") || blockInfiniteFeeds is Boolean) { "Saved infinite feed preference has an invalid format." }
        val feedConsent = json.opt("feedBlockingConsentVersion")
        require(!json.has("feedBlockingConsentVersion") || feedConsent is Int && feedConsent in 0..2) { "Saved feed blocking consent has an invalid format." }
        val schedules = json.getJSONArray("schedules")
        val interruptionsVisibility = json.opt("showInterruptionsOnHome")
        require(!json.has("showInterruptionsOnHome") || interruptionsVisibility is Boolean) { "Saved Interruptions display preference has an invalid format." }
        val doNotDisturbExplained = json.opt("doNotDisturbExplained")
        require(!json.has("doNotDisturbExplained") || doNotDisturbExplained is Boolean) { "Saved Do Not Disturb explanation preference has an invalid format." }
        val silenceSwitchRight = json.opt("silenceSwitchRight")
        require(!json.has("silenceSwitchRight") || silenceSwitchRight is Boolean) { "Saved switch side has an invalid format." }
        val silenceSwitchHeight = json.opt("silenceSwitchHeight")
        require(!json.has("silenceSwitchHeight") || silenceSwitchHeight is Number &&
            silenceSwitchHeight.toDouble().isFinite() && silenceSwitchHeight.toDouble() in 0.0..1.0) {
            "Saved switch height has an invalid format."
        }
        val hiddenTargets = json.opt("hiddenApps")
        require(!json.has("hiddenApps") || hiddenTargets is JSONArray) { "Saved hidden apps have an invalid format." }
        val swipeSearch = json.opt("swipeUpSearch")
        require(!json.has("swipeUpSearch") || swipeSearch is Boolean) { "Saved search gesture preference has an invalid format." }
        val swipeApps = json.opt("swipeApps")
        require(!json.has("swipeApps") || swipeApps is JSONObject) { "Saved swipe apps have an invalid format." }
        val favorites = json.getJSONArray("favorites").strings()
        val favoriteOrder = json.opt("favoriteOrder")
        require(!json.has("favoriteOrder") || favoriteOrder is JSONArray) { "Saved favorite order has an invalid format." }
        return LauncherSettings(
            favorites = favorites,
            onboarded = json.getBoolean("onboarded"),
            setupSeen = json.setupPermissions("setupSeen"),
            setupGranted = json.setupPermissions("setupGranted"),
            focusConsent = json.optBoolean("focusConsent", false),
            rules = rules.keys().asSequence().associateWith { packageName ->
                val rule = rules.getJSONObject(packageName)
                AppRule(rule.getInt("dailyLimitMinutes"), rule.getInt("pauseSeconds"))
            }.filterValues { it.dailyLimitMinutes > 0 || it.pauseSeconds > 0 },
            schedules = (0 until schedules.length()).map { index ->
                val schedule = schedules.getJSONObject(index)
                val weekdays = schedule.getJSONArray("weekdays")
                BlockSchedule(
                    schedule.getString("id"), schedule.getString("name"), schedule.getJSONArray("packages").strings(),
                    (0 until weekdays.length()).map { weekdays.getInt(it) }.toSet(),
                    schedule.getInt("startMinute"), schedule.getInt("endMinute"), schedule.getBoolean("enabled"),
                )
            },
            blockInfiniteFeeds = blockInfiniteFeeds as? Boolean ?: false,
            feedBlockingConsentVersion = feedConsent as? Int ?: 0,
            feedSupportAllowed = json.strictBoolean("feedSupportAllowed", false),
            showInterruptionsOnHome = interruptionsVisibility as? Boolean ?: false,
            doNotDisturbExplained = doNotDisturbExplained as? Boolean ?: false,
            silenceSwitchRight = silenceSwitchRight as? Boolean ?: false,
            silenceSwitchHeight = (silenceSwitchHeight as? Number)?.toFloat() ?: .22f,
            voiceSearchOnSwipeUp = json.strictBoolean("voiceSearchOnSwipeUp", false),
            voiceInputConsent = json.strictBoolean("voiceInputConsent", false),
            voiceWebSearchEnabled = json.strictBoolean("voiceWebSearchEnabled", false),
            searchAppPackage = if (json.has("searchAppPackage")) {
                val value = json.get("searchAppPackage")
                require(value is String) { "The saved search app is invalid." }
                value
            } else null,
            homeGesturesExplained = json.strictBoolean("homeGesturesExplained", false),
            supportInvitationSeen = json.strictBoolean("supportInvitationSeen", false),
            onboardingGoal = if (json.has("onboardingGoal")) {
                val value = json.get("onboardingGoal")
                require(value is String) { "The saved setup goal is invalid." }
                OnboardingGoal.valueOf(value)
            } else null,
            nextGoals = if (json.has("nextGoals")) json.getJSONArray("nextGoals").strictStrings().map(OnboardingGoal::valueOf) else emptyList(),
            focusSwitchEnabled = json.strictBoolean("focusSwitchEnabled", false),
            focusSwitchDnd = json.strictBoolean("focusSwitchDnd", true),
            focusSwitchBlockApps = json.strictBoolean("focusSwitchBlockApps", false),
            focusSwitchPackages = if (json.has("focusSwitchPackages")) json.getJSONArray("focusSwitchPackages").strictStrings() else emptySet(),
            focusSwitchOwnsDnd = json.strictBoolean("focusSwitchOwnsDnd", false),
            focusSwitchOwnsGrayscale = json.strictBoolean("focusSwitchOwnsGrayscale", false),
            hiddenApps = (hiddenTargets as? JSONArray)?.strictStrings() ?: emptySet(),
            swipeUpSearch = swipeSearch as? Boolean ?: true,
            swipeLeft = json.homeAction("swipeLeft", HomeAction.CAMERA),
            swipeRight = json.homeAction("swipeRight", HomeAction.PHONE),
            swipeUp = json.homeAction("swipeUp", HomeAction.APPS),
            swipeDown = json.homeAction("swipeDown", HomeAction.NOTIFICATIONS),
            swipeApps = (swipeApps as? JSONObject)?.let { targets ->
                targets.keys().asSequence().associate { key ->
                    val component = targets.get(key)
                    require(component is String && component.isNotBlank()) { "A swipe app needs a valid app target." }
                    SwipeDirection.valueOf(key) to component
                }
            }.orEmpty(),
            favoriteOrder = (favoriteOrder as? JSONArray)?.let { order ->
                (0 until order.length()).map { index ->
                    val target = order.get(index)
                    require(target is String && target.isNotBlank()) { "Favorite order needs valid app targets." }
                    target
                }
            } ?: favorites.toList(),
        ).also(::validate).let { it.copy(favoriteOrder = it.favoriteComponents) }
    }

    private fun JSONArray.strings(): Set<String> = (0 until length()).map { getString(it) }.toSet()

    private fun JSONObject.strictBoolean(key: String, fallback: Boolean): Boolean {
        if (!has(key)) return fallback
        val value = get(key)
        require(value is Boolean) { "Saved preference has an invalid format." }
        return value
    }

    private fun JSONObject.setupPermissions(key: String): Set<SetupPermission> {
        if (!has(key)) return emptySet()
        val values = get(key)
        require(values is JSONArray) { "Saved setup progress has an invalid format." }
        return values.strictStrings().map(SetupPermission::valueOf).toSet()
    }

    private fun JSONObject.homeAction(key: String, fallback: HomeAction): HomeAction {
        if (!has(key)) return fallback
        val action = get(key)
        require(action is String) { "Saved Home gesture has an invalid format." }
        return HomeAction.valueOf(action)
    }

    private fun JSONArray.strictStrings(): Set<String> = (0 until length()).map { index ->
        val target = get(index)
        require(target is String && target.isNotBlank()) { "A hidden app needs a valid app target." }
        target
    }.toSet()

    companion object {
        @Volatile private var instance: SettingsStore? = null

        fun get(context: Context): SettingsStore = instance ?: synchronized(this) {
            instance ?: SettingsStore(context.applicationContext.getSharedPreferences("launcher_settings", Context.MODE_PRIVATE)).also { instance = it }
        }
    }
}
