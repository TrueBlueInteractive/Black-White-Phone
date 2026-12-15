/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Bundle
import android.os.Build
import android.os.SystemClock
import android.os.PowerManager
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.blackwhite.phone.data.SettingsStore
import dev.blackwhite.phone.data.UsageRepository
import dev.blackwhite.phone.domain.AppRule
import dev.blackwhite.phone.domain.BlockSchedule
import dev.blackwhite.phone.platform.FocusAccessibilityService
import dev.blackwhite.phone.platform.FocusPermissions
import java.io.File
import java.time.Duration
import java.time.ZonedDateTime
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Changes only the QA app's permissions/rules through real Settings and a data-free fixture. */
@RunWith(AndroidJUnit4::class)
class FocusEnforcementTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val store get() = SettingsStore.get(context)
    private val access get() = FocusPermissions(context)
    private val controls = LauncherTestUi()
    private val ui get() = requireNotNull(instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES))
    private val appLabel get() = context.applicationInfo.loadLabel(context.packageManager).toString()
    private val serviceComponent get() = ComponentName(context, FocusAccessibilityService::class.java)
    private val serviceLabel get() = context.packageManager.getServiceInfo(serviceComponent, 0).loadLabel(context.packageManager).toString()
    private val fixture = "dev.blackwhite.phone.fixture"
    private var handoffStartedAt = 0L
    private var homeController: NativeHomeController? = null
    private val dutch get() = context.resources.configuration.locales[0].language == "nl"
    private val serviceCategories get() = listOf("Installed apps", "Downloaded apps", "Installed services") +
        if (dutch) listOf("Geïnstalleerde apps", "Gedownloade apps", "Geïnstalleerde services") else emptyList()
    private val usageDetailLabels get() = listOf("Allow usage tracking", "Permit usage access", "Allow usage access") +
        if (dutch) listOf("Gebruik bijhouden toestaan", "Toegang tot gebruiksgegevens toestaan", "Gebruiksgegevens toestaan", "Gebruiksgegevens bijhouden", "Gebruik volgen toestaan") else emptyList()
    private val usageListLabels get() = listOf("Usage access", "Apps with usage access") +
        if (dutch) listOf("Toegang tot gebruiksgegevens", "Toegang gebruiksgegevens") else emptyList()

    @Test fun consentPermissionsAndActiveDeadlinesCoverExternalAndRecentsEntry() {
        val before = store.state.value
        val permissionsBefore = access.snapshot()
        val restoreUsage = InstrumentationRegistry.getArguments().getString("restoreUsageAccess")
            ?.toBooleanStrict() ?: permissionsBefore.usageAccess
        val otherServices = enabledServices() - serviceComponent
        val defaultHome = defaultHome()
        val repository = UsageRepository(context)
        val evidence = JSONObject().put("device", android.os.Build.MODEL).put("sdk", android.os.Build.VERSION.SDK_INT)
            .put("qaPackage", context.packageName).put("fixturePackage", fixture)
            .put("initialUsageAccess", permissionsBefore.usageAccess).put("restoreUsageAccess", restoreUsage)
        var originalFailure: Throwable? = null
        assertNotNull("Install the data-free :test-target:installDebug fixture first", context.packageManager.getLaunchIntentForPackage(fixture))
        assertTrue(runBlocking { store.update { it.copy(focusConsent = false, onboarded = true).withSetupHandled() } })
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var scenarioIntent: Intent
            scenario.onActivity { scenarioIntent = Intent(it.intent) }
            try {
                waitFor("Launcher navigation must finish its first frame", 10_000) {
                    listOf("Home", "Apps", "Settings", "Home settings", "Detox").any(controls::isPage)
                }
                openFocusControls()
                if (!access.snapshot().usageAccess) {
                    openLimitPermission()
                    clickText("Open usage access settings")
                    setUsageAccess(true)
                    openQa()
                    openFocusControls()
                }
                openLimitPermission()
                waitFor("Separate accessibility disclosure must be visible", 5_000) { findText("Time for other things") != null }
                assertFalse("The disclosure cannot grant consent merely by opening", store.state.value.focusConsent)
                clickText("I agree · Open system settings")
                waitFor("Affirmative in-app consent must be persisted", 5_000) { store.state.value.focusConsent }
                setOwnAccessibility(true)
                waitFor("Own service must actually connect", 10_000) { access.snapshot().serviceConnected }
                openQa()

                if (InstrumentationRegistry.getArguments().getString("asDefaultHome")?.toBooleanStrict() == true) {
                    val controller = NativeHomeController(LauncherTestUi())
                    homeController = controller
                    controller.preflightRestoration()
                    controller.openQa()
                    controls.navigate("Home settings")
                    controls.click("Change default home", contains = true)
                    controls.click("Choose Black&White as your launcher")
                    controller.confirmRequest()
                    controller.openQa()
                    evidence.put("asDefaultHome", true).put("temporaryQaHome", controller.resolvedHome()?.flattenToString())
                }

                val recentsOnly = InstrumentationRegistry.getArguments().getString("recentsOnly")?.toBooleanStrict() == true
                if (recentsOnly || InstrumentationRegistry.getArguments().getString("handoffOnly")?.toBooleanStrict() == true) {
                    val now = ZonedDateTime.now()
                    val minute = now.hour * 60 + now.minute
                    val schedule = BlockSchedule("focus-qa-handoff", "Focus QA handoff", setOf(fixture), setOf(now.dayOfWeek.value), minute, (minute + 2) % 1440)
                    assertTrue(runBlocking { store.update { settings -> settings.copy(
                        rules = settings.rules + (fixture to AppRule()), schedules = settings.schedules + schedule,
                    ) } })
                    handoffStartedAt = SystemClock.elapsedRealtime()
                    launchFixture()
                    var explanationSince = 0L
                    waitFor("Blocked fixture must leave its QA explanation steadily foreground", 10_000) {
                        val visible = activePackage() == context.packageName && findText(schedule.name) != null
                        if (!visible) explanationSince = 0L
                        else if (explanationSince == 0L) explanationSince = SystemClock.elapsedRealtime()
                        visible && SystemClock.elapsedRealtime() - explanationSince >= 1_000L
                    }
                    evidence.put("handoffOnly", true).put("stableExplanationMillis", SystemClock.elapsedRealtime() - explanationSince)
                        .put("handoffElapsedMillis", SystemClock.elapsedRealtime() - handoffStartedAt)
                    capture("handoff-only", evidence)
                    if (recentsOnly) {
                        clickText("Return home")
                        openFixtureRecents()
                        waitFor("Opening the fixture from Recents must still be blocked", 10_000) {
                            activePackage() == context.packageName && findText(schedule.name) != null
                        }
                        evidence.put("recentsEntryBlocked", true)
                        capture("recents-only", evidence)
                    }
                    return@use
                }

                val baseline = runBlocking { repository.todayUsage(fixture) }
                assertNotNull("Real Android usage must be available, not substituted with zero", baseline)
                var allowance = (baseline!! / 60_000L).toInt() + 1
                if (allowance * 60_000L - baseline < 8_000L) allowance++
                assertTrue("Fixture usage exceeded a safe bounded test interval", allowance < 1440)
                assertTrue(runBlocking { store.update { settings -> settings.copy(rules = settings.rules + (fixture to AppRule(dailyLimitMinutes = allowance))) } })
                val remaining = allowance * 60_000L - baseline
                evidence.put("fixtureUsageBeforeMillis", baseline).put("configuredDailyMinutes", allowance)
                    .put("remainingBeforeLaunchMillis", remaining)
                launchFixture()
                waitFor("Fixture must enter foreground before its allowance expires", 8_000) { activePackage() == fixture }
                val openedAt = SystemClock.elapsedRealtime()
                Thread.sleep(minOf(1_000L, remaining / 4).coerceAtLeast(50L))
                assertEquals("An unexpired budget must not eject the fixture immediately", fixture, activePackage())
                waitFor("An already-open app must be stopped at its daily allowance", remaining + 20_000L) {
                    activePackage() == context.packageName && findText("Daily limit reached") != null
                }
                val elapsed = SystemClock.elapsedRealtime() - openedAt
                val usedAfter = runBlocking { repository.todayUsage(fixture) }
                assertNotNull("Consumed allowance must remain readable after blocking", usedAfter)
                assertTrue("OS-reported foreground use must reach the configured allowance", usedAfter!! >= allowance * 60_000L)
                assertTrue("Active expiry must not happen substantially before the remaining allowance", elapsed + 2_000L >= remaining)
                evidence.put("activeLimitElapsedMillis", elapsed).put("fixtureUsageAfterMillis", usedAfter)
                capture("daily-limit", evidence)

                clickText("Return home")
                launchFixture("FirstAlias")
                waitFor("Direct external entry must still be blocked", 10_000) {
                    activePackage() == context.packageName && findText("Daily limit reached") != null
                }
                evidence.put("externalAliasEntryBlocked", true)
                clickText("Return home")
                openFixtureRecents()
                waitFor("Opening the fixture from Recents must still be blocked", 10_000) {
                    activePackage() == context.packageName && findText("Daily limit reached") != null
                }
                evidence.put("recentsEntryBlocked", true)
                capture("recents-block", evidence)
                clickText("Return home")

                var start = ZonedDateTime.now().plusMinutes(1).withSecond(0).withNano(0)
                if (Duration.between(ZonedDateTime.now(), start).seconds < 8) start = start.plusMinutes(1)
                val startMinute = start.hour * 60 + start.minute
                val schedule = BlockSchedule("focus-qa-boundary", "Focus QA boundary", setOf(fixture), setOf(start.dayOfWeek.value), startMinute, (startMinute + 2) % 1440)
                assertTrue(runBlocking { store.update { settings -> settings.copy(
                    rules = settings.rules + (fixture to AppRule()), schedules = settings.schedules + schedule,
                ) } })
                launchFixture()
                waitFor("Fixture must open before the scheduled boundary", 8_000) { activePackage() == fixture }
                assertTrue("Schedule must still be in the future when the fixture opens", ZonedDateTime.now().isBefore(start))
                waitFor("An already-open app must be stopped at its schedule boundary", Duration.between(ZonedDateTime.now(), start).toMillis() + 20_000L) {
                    activePackage() == context.packageName && findText("Focus QA boundary") != null
                }
                val blockedAt = ZonedDateTime.now()
                assertFalse("Scheduled protection must not start early", blockedAt.plusSeconds(1).isBefore(start))
                evidence.put("scheduledStart", start.toString()).put("scheduleObservedBlock", blockedAt.toString())
                    .put("scheduleBoundaryDelayMillis", Duration.between(start, blockedAt).toMillis())
                capture("schedule-boundary", evidence)
            } catch (failure: Throwable) {
                originalFailure = failure
                try { captureFailure(failure) } catch (diagnosticFailure: Throwable) { failure.addSuppressed(diagnosticFailure) }
                throw failure
            } finally {
                try {
                // Rules are restored before opening/closing the fixture or navigating system recovery.
                assertTrue(runBlocking { store.update { settings -> settings.copy(rules = before.rules, schedules = before.schedules) } })
                try {
                    if (access.snapshot().accessibilityEnabled != permissionsBefore.accessibilityEnabled) setOwnAccessibility(permissionsBefore.accessibilityEnabled)
                } finally {
                    try {
                        try {
                            if (access.snapshot().usageAccess != restoreUsage) setUsageAccess(restoreUsage)
                        } finally {
                            homeController?.restore()
                        }
                    } finally {
                        assertTrue("Original QA app settings must be restored", runBlocking { store.update { before } })
                        FocusAccessibilityService.clearPendingBlock()
                    }
                }
                assertEquals("Do not change other accessibility services", otherServices, enabledServices() - serviceComponent)
                assertEquals("Do not change the tablet's default Home app", defaultHome, defaultHome())
                assertEquals("Restore requested original Usage access", restoreUsage, access.snapshot().usageAccess)
                assertEquals("Restore original accessibility enablement", permissionsBefore.accessibilityEnabled, access.snapshot().accessibilityEnabled)
                } catch (cleanupFailure: Throwable) {
                    val first = originalFailure
                    if (first != null) first.addSuppressed(cleanupFailure) else throw cleanupFailure
                } finally {
                    LauncherTestUi().restoreScenarioForClose(scenario, scenarioIntent)
                }
            }
        }
    }

    private fun openFocusControls() {
        controls.navigate("Detox")
        controls.control("Search apps")
    }

    private fun openLimitPermission() {
        controls.setText("Search apps", fixture)
        controls.click("Daily limit for Focus QA target", contains = true)
        controls.click("Grant permission")
    }

    private fun openFixtureRecents() {
        assertTrue("Recents must open through the system action", ui.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS))
        val recentsHost = homeController?.original?.packageName ?: defaultHome()?.packageName
        waitFor("System Recents must expose one clickable fixture task card", 8_000) {
            if (activePackage() != recentsHost) return@waitFor false
            val cards = textMatches("Focus QA target").mapNotNull { node ->
                generateSequence(node) { it.parent }.take(6).firstOrNull {
                    it.viewIdResourceName == "$recentsHost:id/taskView" && it.isVisibleToUser && it.isEnabled && it.isClickable &&
                        it.actionList.any { action -> action.id == AccessibilityNodeInfo.ACTION_CLICK }
                }
            }.distinct()
            assertTrue("Refuse ambiguous fixture task cards", cards.size <= 1)
            cards.singleOrNull()?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        }
    }

    private fun setUsageAccess(enabled: Boolean) {
        if (access.snapshot().usageAccess == enabled) return
        context.startActivity(access.usageSettingsIntent().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        var ownRow: AccessibilityNodeInfo? = null
        waitFor("Own QA app must be identifiable in native Usage access settings", 10_000) {
            ownRow = textMatches(appLabel).singleOrNull()
            activePackage() == settingsPackage() && ownRow != null
        }
        val readyRow = requireNotNull(ownRow)
        if (usageDetailLabels.none { findText(it) != null } &&
            usageListLabels.any { findText(it) != null } &&
            readyRow.viewIdResourceName == "android:id/title") clickNode(readyRow)
        var toggle: AccessibilityNodeInfo? = null
        waitFor("Own Usage switch must finish loading its actual permission state", 8_000) {
            val candidate = ownUsageToggle()
            if (candidate != null) toggle = candidate
            candidate != null && candidate.isChecked == access.snapshot().usageAccess
        }
        if (access.snapshot().usageAccess == enabled) return
        val readyToggle = requireNotNull(toggle)
        if (readyToggle.isChecked != enabled) clickNode(readyToggle)
        try {
            waitFor("Usage access must reflect the user's Settings switch", 10_000) {
                confirmOwnPermission(enabled)
                access.snapshot().usageAccess == enabled
            }
        } catch (failure: Throwable) {
            try { captureFailure(failure, "usage-access-apply-failure") } catch (diagnosticFailure: Throwable) { failure.addSuppressed(diagnosticFailure) }
            throw failure
        }
    }

    private fun settingsPackage(): String? = context.packageManager.resolveActivity(Intent(Settings.ACTION_SETTINGS), 0)?.activityInfo?.packageName
    private fun ownUsageToggle(): AccessibilityNodeInfo? {
        if (activePackage() != settingsPackage() || textMatches(appLabel).size != 1) return null
        val fields = usageDetailLabels.flatMap(::textMatches) +
            if (dutch && findText("Toegang gebruiksgegevens") != null) textMatches("Machtiging toestaan") else emptyList()
        return fields.singleOrNull()?.let(::nearbyCheckable)
    }

    private fun setOwnAccessibility(enabled: Boolean) {
        if (access.snapshot().accessibilityEnabled == enabled) return
        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val categories = serviceCategories
        waitFor("Public native accessibility screen must finish opening", 10_000) {
            activePackage() == context.packageManager.resolveActivity(Intent(Settings.ACTION_SETTINGS), 0)?.activityInfo?.packageName &&
                nodes().any { it.isVisibleToUser && it.viewIdResourceName?.endsWith("/title") == true && it.text?.isNotBlank() == true }
        }
        for (attempt in 0..8) {
            if (ownServiceDescriptionVisible() || restrictedSetting() || categories.any { findText(it) != null } || findText(serviceLabel) != null) break
            if (!scrollNativeSettings()) break
        }
        assertFalse("Android requires human confirmation for this restricted setting; it will not be bypassed", restrictedSetting())
        if (findText(serviceLabel) == null) {
            val category = categories.firstOrNull { findText(it) != null }
            assertNotNull("Find the installed-services category in the public Accessibility screen", category)
            clickText(category!!)
        }
        for (attempt in 0..8) {
            if (findText(serviceLabel) != null || restrictedSetting()) break
            if (!scrollNativeSettings()) break
        }
        waitFor("Own QA service must be identifiable", 8_000) { findText(serviceLabel) != null }
        if (!ownServiceDescriptionVisible() && findText(serviceLabel)?.let(::hasClickTarget) == true) clickText(serviceLabel)
        var switches = emptyList<AccessibilityNodeInfo>()
        waitFor("Own service description and detail switch must be visible", 5_000) {
            switches = checkables()
            (ownServiceDescriptionVisible() && switches.isNotEmpty()) || restrictedSetting()
        }
        assertFalse("Android requires human confirmation for this restricted setting; it will not be bypassed", restrictedSetting())
        assertNotNull("Only the named QA service detail may be changed", findText(serviceLabel))
        assertTrue("Verify the named service's own description before changing its switch", ownServiceDescriptionVisible())
        assertTrue("Refuse to toggle an unidentified system setting", switches.size in 1..2)
        var master: AccessibilityNodeInfo? = null
        waitFor("Own service switch must finish loading its actual enabled state", 8_000) {
            val candidates = checkables()
            if (ownServiceDescriptionVisible() && findText(serviceLabel) != null && candidates.size in 1..2) {
                master = candidates.minBy { node -> Rect().also(node::getBoundsInScreen).top }
            }
            master?.isChecked == access.snapshot().accessibilityEnabled
        }
        if (access.snapshot().accessibilityEnabled == enabled) return
        clickNode(requireNotNull(master))
        try {
            waitFor("Own accessibility service switch must be applied", 12_000) {
                assertFalse("Android requires human confirmation for this restricted setting; it will not be bypassed", restrictedSetting())
                confirmOwnPermission(enabled)
                access.snapshot().accessibilityEnabled == enabled
            }
        } catch (failure: Throwable) {
            try { captureFailure(failure, "accessibility-apply-failure") } catch (diagnosticFailure: Throwable) { failure.addSuppressed(diagnosticFailure) }
            throw failure
        }
    }

    private fun ownServiceDescriptionVisible(): Boolean = nodes().any {
        it.isVisibleToUser && it.text?.toString()?.contains(context.getString(R.string.focus_accessibility_description)) == true
    }
    private fun restrictedSetting(): Boolean = (listOf("Restricted setting", "For your security") +
        if (dutch) listOf("Beperkte instelling", "Beperkte instellingen", "Voor je veiligheid") else emptyList()).any { findText(it) != null }
    private fun confirmOwnPermission(enabled: Boolean) {
        val labels = if (enabled) {
            listOf("Allow") + if (dutch) listOf("Toestaan") else emptyList()
        } else {
            listOf("Turn off", "Stop", "Disable", "Deny", "Don't allow") +
                if (dutch) listOf("Uitschakelen", "Stoppen", "Weigeren", "Niet toestaan") else emptyList()
        }
        val snapshot = nodes()
        val buttons = snapshot.filter { it.isVisibleToUser && it.isEnabled && it.className?.toString()?.endsWith("Button") == true && it.text?.toString() in labels }
        val ownDialog = snapshot.any { it.text?.toString()?.let { text -> text.contains(appLabel) || text.contains(serviceLabel) } == true }
        val settingsPackage = context.packageManager.resolveActivity(Intent(Settings.ACTION_SETTINGS), 0)?.activityInfo?.packageName
        if (!ownDialog || activePackage() !in setOf(settingsPackage, "com.android.permissioncontroller", "com.google.android.permissioncontroller")) return
        val button = buttons.firstOrNull { it.viewIdResourceName == "android:id/button1" } ?: buttons.firstOrNull()
        button?.let(::clickNode)
    }
    private fun scrollNativeSettings(): Boolean {
        val settingsPackage = context.packageManager.resolveActivity(Intent(Settings.ACTION_SETTINGS), 0)?.activityInfo?.packageName
        if (activePackage() != settingsPackage) return false
        val scrollable = nodes().filter { it.isVisibleToUser && it.isScrollable }
            .maxByOrNull { node -> Rect().also(node::getBoundsInScreen).left } ?: return false
        val moved = scrollable.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
        Thread.sleep(400)
        return moved
    }
    private fun openQa() { context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)); waitFor("QA app must be foreground", 8_000) { activePackage() == context.packageName } }
    private fun launchFixture(activity: String = "FixtureActivity") { context.startActivity(Intent(Intent.ACTION_MAIN).setComponent(ComponentName(fixture, "$fixture.$activity")).addCategory(Intent.CATEGORY_LAUNCHER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)) }
    private fun activePackage(): String? = ui.rootInActiveWindow?.packageName?.toString()
    private fun defaultHome(): ComponentName? = context.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.let { ComponentName(it.packageName, it.name) }
    private fun enabledServices(): Set<ComponentName> = context.getSystemService(AccessibilityManager::class.java).getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).map { ComponentName(it.resolveInfo.serviceInfo.packageName, it.resolveInfo.serviceInfo.name) }.toSet()
    private fun nodes(): List<AccessibilityNodeInfo> { if (Build.VERSION.SDK_INT >= 34) ui.clearCache(); val result = mutableListOf<AccessibilityNodeInfo>(); fun visit(node: AccessibilityNodeInfo) { result += node; (0 until node.childCount).forEach { node.getChild(it)?.let(::visit) } }; ui.rootInActiveWindow?.let(::visit); return result }
    private fun textMatches(text: String): List<AccessibilityNodeInfo> = nodes().filter { it.isVisibleToUser && (it.text?.toString() == text || it.contentDescription?.toString() == text) }
    private fun findText(text: String): AccessibilityNodeInfo? = textMatches(text).firstOrNull()
    private fun checkables(): List<AccessibilityNodeInfo> = nodes().filter { it.isVisibleToUser && it.isCheckable && it.isEnabled }
    private fun nearbyCheckable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        fun switchesBelow(candidate: AccessibilityNodeInfo, depth: Int): List<AccessibilityNodeInfo> {
            if (candidate.isVisibleToUser && candidate.isEnabled && candidate.isCheckable) return listOf(candidate)
            if (depth == 0) return emptyList()
            return (0 until candidate.childCount).mapNotNull(candidate::getChild).flatMap { switchesBelow(it, depth - 1) }
        }
        var parent = node.parent
        repeat(3) {
            val candidate = parent ?: return null
            switchesBelow(candidate, 3).singleOrNull()?.let { return it }
            parent = candidate.parent
        }
        return null
    }
    private fun clickText(text: String) {
        waitFor("Expected visible clickable control: $text", 8_000) {
            val matches = textMatches(text)
            assertTrue("Refuse an ambiguous control: $text", matches.size <= 1)
            matches.singleOrNull()?.let(::tryClickNode) == true
        }
        Thread.sleep(300)
    }
    private fun tryClickNode(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        repeat(6) {
            val value = current ?: return false
            if (value.isVisibleToUser && value.isEnabled && value.isClickable &&
                value.actionList.any { it.id == AccessibilityNodeInfo.ACTION_CLICK } && value.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            current = value.parent
        }
        return false
    }
    private fun clickNode(node: AccessibilityNodeInfo) { check(tryClickNode(node)) { "The named QA control was not clickable" } }
    private fun hasClickTarget(node: AccessibilityNodeInfo): Boolean { var current: AccessibilityNodeInfo? = node; repeat(6) { val value = current ?: return false; if (value.isClickable) return true; current = value.parent }; return false }
    private fun waitFor(message: String, timeout: Long, predicate: () -> Boolean) { val end = SystemClock.elapsedRealtime() + timeout; while (!predicate()) { if (SystemClock.elapsedRealtime() >= end) fail(message); Thread.sleep(200) } }
    private fun capture(name: String, evidence: JSONObject) {
        assertEquals("Evidence must show only the QA app", context.packageName, activePackage())
        val supplied = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        val directory = if (supplied != null) File(supplied, "focus-enforcement") else requireNotNull(context.getExternalFilesDir("focus-enforcement"))
        assertTrue(directory.isDirectory || directory.mkdirs())
        val screenshot = requireNotNull(ui.takeScreenshot())
        try { File(directory, "$name.png").outputStream().use { assertTrue(screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)) } }
        finally { screenshot.recycle() }
        File(directory, "$name.json").writeText(evidence.toString(2))
        instrumentation.sendStatus(0, Bundle().apply { putString("focus_enforcement_$name", directory.absolutePath) })
    }

    private fun captureFailure(failure: Throwable, name: String = "failure") {
        val active = activePackage()
        val settingsPackage = context.packageManager.resolveActivity(Intent(Settings.ACTION_SETTINGS), 0)?.activityInfo?.packageName
        val ownUsageDetail = findText(appLabel) != null && usageDetailLabels.any { findText(it) != null }
        val ownSettingsDetail = active == settingsPackage && (ownServiceDescriptionVisible() || ownUsageDetail || nodes().any { node ->
            node.text?.toString() == appLabel && node.viewIdResourceName?.substringAfterLast('/') in setOf("entity_header_title", "app_name")
        })
        val allTextAllowed = active == context.packageName || ownSettingsDetail
        val allowedPackage = active in setOf(context.packageName, settingsPackage, "com.android.systemui")
        val nativeNavigation = setOf("Settings", "Instellingen", "Accessibility", "Toegankelijkheid", "TalkBack", "Advanced settings", "Geavanceerde instellingen", "Visibility enhancements", "Verbeteringen zichtbaarheid", "Hearing enhancements", "Gehoorverbeteringen", "Interaction and dexterity", "Interactie en behendigheid") + serviceCategories
        val identifiers = setOf(appLabel, serviceLabel, "Focus QA target", "Allow", "Toestaan", "Deny", "Weigeren", "Turn off", "Uitschakelen", "Don't allow", "Niet toestaan", "Disable", "Restricted setting", "Beperkte instelling", "Off", "On", "Uit", "Aan") + nativeNavigation + usageDetailLabels
        val details = JSONObject().put("activePackage", active).put("failureType", failure.javaClass.name)
            .put("failure", failure.message).put("focusConsent", store.state.value.focusConsent)
            .put("usageAccess", access.snapshot().usageAccess).put("serviceConnected", access.snapshot().serviceConnected)
            .put("restoreUsageAccessRequested", InstrumentationRegistry.getArguments().getString("restoreUsageAccess"))
            .put("ownSettingsDetailVerified", ownSettingsDetail)
            .put("locales", context.resources.configuration.locales.toLanguageTags())
            .put("visibleNativeNavigationTitles", org.json.JSONArray(nodes().filter { it.isVisibleToUser && it.text?.toString() in nativeNavigation }.map { it.text.toString() }.distinct()))
            .put("interactive", context.getSystemService(PowerManager::class.java).isInteractive)
            .put("deviceLocked", context.getSystemService(KeyguardManager::class.java).isDeviceLocked)
            .put("keyguardLocked", context.getSystemService(KeyguardManager::class.java).isKeyguardLocked)
            .put("keyguardSecure", context.getSystemService(KeyguardManager::class.java).isKeyguardSecure)
        homeController?.addFailureDiagnostics(details)
        if (handoffStartedAt != 0L) {
            val ownBlock = FocusAccessibilityService.pendingBlock.value?.takeIf { it.packageName == fixture }
            details.put("handoffElapsedMillis", SystemClock.elapsedRealtime() - handoffStartedAt)
                .put("fixturePendingBlock", ownBlock != null).put("fixturePendingBlockType", ownBlock?.reason?.type?.name)
                .put("fixturePendingBlockLabel", ownBlock?.reason?.label)
                .put("fixtureResumedFromUsage", runBlocking { UsageRepository(context).todayReading(fixture)?.isResumed })
        }
        if (allowedPackage) {
            details.put("visibleNodes", org.json.JSONArray(nodes().filter { it.isVisibleToUser }.map { node ->
                JSONObject().put("resourceId", node.viewIdResourceName).put("class", node.className?.toString())
                    .put("checkable", node.isCheckable).put("checked", node.isChecked).put("enabled", node.isEnabled)
                    .also { value ->
                        val text = node.text?.toString()
                        val description = node.contentDescription?.toString()
                        if (allTextAllowed || text in identifiers) value.put("text", text)
                        if (allTextAllowed || description in identifiers) value.put("description", description)
                    }
            }))
        }
        val supplied = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        val directory = if (supplied != null) File(supplied, "focus-enforcement") else requireNotNull(context.getExternalFilesDir("focus-enforcement"))
        assertTrue(directory.isDirectory || directory.mkdirs())
        File(directory, "$name.json").writeText(details.toString(2))
        // Recents can contain other apps' private previews; only our app and verified own permission details are captured.
        if (allTextAllowed && activePackage() == active) {
            val screenshot = requireNotNull(ui.takeScreenshot())
            try { File(directory, "$name.png").outputStream().use { assertTrue(screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)) } }
            finally { screenshot.recycle() }
        }
        instrumentation.sendStatus(0, Bundle().apply { putString("focus_enforcement_$name", File(directory, "$name.json").absolutePath) })
    }
}
