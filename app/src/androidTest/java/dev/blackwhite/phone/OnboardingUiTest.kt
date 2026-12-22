/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.res.Configuration
import android.util.DisplayMetrics
import android.provider.Settings
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.blackwhite.phone.data.SettingsStore
import dev.blackwhite.phone.domain.BlockSchedule
import dev.blackwhite.phone.domain.FeedReflection
import dev.blackwhite.phone.domain.LauncherSettings
import dev.blackwhite.phone.domain.OnboardingGoal
import dev.blackwhite.phone.domain.SetupPermission
import dev.blackwhite.phone.platform.FocusPermissions
import dev.blackwhite.phone.platform.PermissionStatus
import dev.blackwhite.phone.platform.QuietController
import dev.blackwhite.phone.ui.LocalPalette
import dev.blackwhite.phone.ui.OnboardingScreen
import dev.blackwhite.phone.ui.Palette
import kotlinx.coroutines.runBlocking
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Assume.assumeFalse
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OnboardingUiTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val store get() = SettingsStore.get(context)
    private val ui = LauncherTestUi()
    private val all = SetupPermission.entries.toSet()
    private val titles = mapOf(SetupPermission.HOME to "A simpler Home",
        SetupPermission.USAGE to "See where your time goes", SetupPermission.APP_LIMITS to "Time for other things",
        SetupPermission.DO_NOT_DISTURB to "A little quiet")

    @Test fun savedSchedulesRemainEditableWithoutBlockingAccess() = withSetup(true) { _ ->
        val schedule = BlockSchedule("recovery", "Evening", setOf("sample.app"), (1..7).toSet(), 0, 1439)
        assertTrue(runBlocking { store.update { it.copy(focusConsent = false, schedules = listOf(schedule)) } })
        ui.navigate("Detox")
        ui.expandGroup("Schedules")
        ui.text("Paused · App blocking access required")
        ui.control("Set up app blocking")
        ui.click("Evening enabled")
        ui.await("A saved schedule can be disabled without permission") { !store.state.value.schedules.single().enabled }
        ui.click("Evening")
        ui.control("Save schedule")
        ui.click("Back")
        ui.awaitPage("Detox")
        assertFalse(store.state.value.focusConsent)
    }

    @Test fun reconnectingAccessibilityKeepsConsentAndUsesConnectionInstructions() = withSetup(true) { scenario ->
        val permissions = androidx.compose.runtime.mutableStateOf(PermissionStatus(true, true, false, true))
        var opened = 0
        scenario.onActivity { activity ->
            activity.setContent {
                OnboardingScreen(SetupPermission.APP_LIMITS, restoring = false, busy = false,
                    onAllow = { opened++ }, onSkip = {},
                    focusConsent = true, permissions = permissions.value)
            }
        }
        ui.text("Reconnect app blocking")
        assertFalse(ui.hasText("I agree · Open system settings"))
        ui.click("Open Accessibility settings")
        assertEquals(1, opened)
        scenario.onActivity { permissions.value = permissions.value.copy(accessibilityEnabled = false) }
        ui.text("Restore app blocking")
        assertFalse(ui.hasText("I agree · Open system settings"))
    }

    @Test fun feedDisclosureCanBeDeclinedAndReopenedBeforeExplicitConsent() {
        val before = store.state.value
        val access = FocusPermissions(context)
        val nativeBefore = access.snapshot()
        val settingsRequests = CopyOnWriteArrayList<Intent>()
        val sourceRequests = CopyOnWriteArrayList<Intent>()
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                when (intent.action) {
                    Settings.ACTION_ACCESSIBILITY_SETTINGS -> settingsRequests += Intent(intent)
                    Intent.ACTION_VIEW -> sourceRequests += Intent(intent)
                    else -> return null
                }
                return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
            }
        }
        instrumentation.addMonitor(monitor)
        try {
            val ready = LauncherSettings(onboarded = true).withSetupHandled()
            assertTrue(runBlocking { store.update { ready } })
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var originalIntent: Intent
                scenario.onActivity {
                    originalIntent = Intent(it.intent)
                    it.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                try {
                    ui.navigate("Settings")
                    ui.click("Block infinite feeds")
                    ui.text("Permission setup screen")
                    ui.text("Android Accessibility", contains = true)
                    if (!nativeBefore.accessibilityEnabled) ui.text("Accessibility permission", contains = true)
                    val privacy = ui.text("These IDs stay on your phone", contains = true).text.toString()
                    assertTrue(privacy.contains("app, window and control IDs"))
                    assertTrue(privacy.contains("never read or save messages, feed text or videos"))
                    ui.control("Our app is open source")
                    ui.text("see how we use this permission", contains = true)
                    assertTrue(sourceRequests.isEmpty())
                    val beforeSource = store.state.value
                    ui.click("Our app is open source")
                    assertEquals("https://github.com/TrueBlueInteractive/Black-White-Phone", sourceRequests.single().dataString)
                    assertEquals("Viewing the code grants no consent", beforeSource, store.state.value)
                    generateSequence(ui.text("Our app is open source")) { it.parent }
                        .firstOrNull { it.isScrollable }?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                    ui.text("a blocked feed", contains = true)
                    ui.text("type one passage", contains = true)
                    ui.click("Not now")
                    ui.awaitPage("Settings")
                    assertFalse(store.state.value.blockInfiniteFeeds)
                    assertFalse(store.state.value.feedSupportAllowed)
                    assertEquals(0, store.state.value.feedBlockingConsentVersion)
                    assertTrue("Declining never opens Android settings", settingsRequests.isEmpty())
                    ui.click("Block infinite feeds")
                    ui.click(if (nativeBefore.serviceConnected) "I agree · Enable feed blocking" else "I agree · Open system settings")
                    ui.await("Only affirmative consent enables feed inspection") {
                        val saved = store.state.value
                        saved.blockInfiniteFeeds && saved.feedBlockingConsentVersion == 2 && saved.feedSupportAllowed
                    }
                    if (!nativeBefore.serviceConnected) {
                        ui.await("Consent opens Android settings") { settingsRequests.size == 1 }
                        ui.click("Not now")
                    }
                    ui.awaitPage("Settings")
                    assertTrue("The saved choice stays on even when disconnected", ui.control("Block infinite feeds").isChecked)
                    confirmDisablingFeeds()
                    ui.click("Block infinite feeds")
                    if (nativeBefore.serviceConnected) {
                        ui.await("Existing consent allows re-enabling with access") { store.state.value.blockInfiniteFeeds }
                        assertTrue(settingsRequests.isEmpty())
                    } else {
                        ui.text("Permission setup screen")
                        assertEquals("Remembered consent still shows in-app recovery first", 1, settingsRequests.size)
                        ui.click("Open Accessibility settings")
                        ui.await("Recovery opens settings only after its action") { settingsRequests.size == 2 }
                        ui.click("Not now")
                    }
                } finally { ui.restoreScenarioForClose(scenario, originalIntent) }
            }
            assertEquals("The test changes no native access", nativeBefore.accessibilityEnabled, access.snapshot().accessibilityEnabled)
            assertEquals(nativeBefore.isDefaultHome, access.snapshot().isDefaultHome)
        } finally {
            instrumentation.removeMonitor(monitor)
            assertTrue(runBlocking { store.update { before } })
        }
    }

    private fun confirmDisablingFeeds() {
        val enabled = store.state.value
        val field = "Type the passage"
        val action = "Turn off blocking"
        val passage = FeedReflection.passage
        // Compose may expose the field label on a child of the editable node.
        fun awaitDraft(expected: String) = ui.await("The editable passage matches the expected draft") {
            generateSequence(ui.text(field)) { it.parent }.take(6)
                .any { node ->
                    val text = node.text?.toString().orEmpty()
                    node.isEditable && (text == expected || expected.isEmpty() && text == "Type the passage here")
                }
        }
        fun openPopup() {
            ui.click("Block infinite feeds")
            val popup = ui.text("Turn off feed blocking?")
            if (!ui.hasText(field)) ui.control(field)
            assertEquals("The input belongs to the popup", popup.windowId, ui.text(field).windowId)
            awaitDraft("")
            assertFalse(ui.control(action).isEnabled)
            assertFalse(ui.hasText("Continue"))
        }

        openPopup()
        ui.automation.waitForIdle(500, 5_000)
        assertEquals(context.packageName, ui.automation.rootInActiveWindow?.packageName?.toString())
        assertTrue(ui.automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK))
        ui.await("Back dismisses the popup") { !ui.hasText("Turn off feed blocking?") }
        ui.awaitPage("Settings")
        assertEquals("Back keeps feed blocking on", enabled, store.state.value)

        openPopup()
        val firstWord = passage.substringBefore(' ')
        ui.setText(field, firstWord)
        awaitDraft(firstWord)
        ui.click("Keep blocking")
        ui.awaitPage("Settings")
        assertEquals("Cancelling keeps feed blocking on", enabled, store.state.value)

        openPopup()
        ui.setText(field, passage)
        awaitDraft("")
        assertFalse("Pasting the entire passage cannot disable blocking", ui.control(action).isEnabled)
        val typo = firstWord.dropLast(1) + "x have"
        ui.setText(field, typo)
        awaitDraft(typo)
        assertFalse("Wrong letters prevent confirmation", ui.control(action).isEnabled)
        ui.text("Check the underlined letters.")
        ui.click("Find")
        ui.await("Find focuses the editor without changing the draft") {
            generateSequence(ui.text(field)) { it.parent }.take(6).any {
                it.isEditable && it.isFocused && it.text?.toString() == typo
            }
        }
        // Check the actual replacement and the return to the end of the draft.
        assertEquals(context.packageName, ui.automation.rootInActiveWindow?.packageName?.toString())
        instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_S)
        awaitDraft("$firstWord have")
        ui.await("Fixing the typo clears the error") { !ui.hasText("Check the underlined letters.") }
        ui.click("Resume")
        assertEquals(context.packageName, ui.automation.rootInActiveWindow?.packageName?.toString())
        instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_SPACE)
        instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_N)
        awaitDraft("$firstWord have n")

        val words = passage.lowercase().replace(".", "").replace(",", "").split(' ')
        var entered = ""
        for ((i, word) in words.withIndex()) {
            if (i == words.lastIndex) assertFalse("The final word is required", ui.control(action).isEnabled)
            entered = if (i == 0) word else "$entered $word"
            ui.setText(field, entered)
            awaitDraft(entered)
        }
        ui.await("One complete passage enables confirmation") { ui.control(action).isEnabled }
        ui.text("Passage matches.")
        assertEquals("Typing alone cannot disable blocking", enabled, store.state.value)
        ui.click(action)
        ui.awaitPage("Settings")
        assertEquals("Only the block changes, preserving consent", enabled.copy(blockInfiniteFeeds = false), store.state.value)
    }

    @Test fun firstRunWalksThroughEveryMissingPermissionWithNotNow() = withSetup(false) { _ ->
        val granted = FocusPermissions(context).snapshot().setupPermissions(false,
            runBlocking { QuietController.get(context).refresh().accessGranted })
        assertTrue(runBlocking { store.update { it.copy(setupSeen = granted, setupGranted = granted, onboarded = false) } })
        for (step in SetupPermission.entries.filterNot { it in granted }) {
            ui.text(titles.getValue(step))
            ui.click("Not now")
        }
        ui.awaitPage("Home")
        assertEquals(all, store.state.value.setupSeen)
        assertFalse(store.state.value.focusConsent)
    }

    /** Without Usage access the time is the person's own guess. With it, first run measures and asks nothing. */
    private fun guessHours(label: String) {
        assumeFalse("This phone has Usage access, so first run measures the time", FocusPermissions(context).snapshot().usageAccess)
        ui.click("Guess instead")
        ui.click(label)
    }

    /**
     * Without the Home screen goal, the Home screen shows only when this is Android's Home app. Otherwise the app
     * opens on every goal, with Settings as the way on, and hides the launcher behind it from accessibility.
     */
    private fun awaitHomeWithoutHomeGoal() {
        if (FocusPermissions(context).snapshot().isDefaultHome) { ui.awaitPage("Home"); return }
        ui.text("What do you want?")
        OnboardingGoal.entries.forEach { ui.text(it.title) }
        assertFalse("The launcher behind the goals is not exposed to accessibility", ui.isPage("Home"))
        ui.click("Settings")
        ui.awaitPage("Settings")
        ui.click("Home")
        ui.text("What do you want?")
    }

    @Test fun firstRunAsksOnlyForTheChosenGoalsAccessThenOpensIt() = withSetup(false) { _ ->
        val granted = FocusPermissions(context).snapshot().setupPermissions(false,
            runBlocking { QuietController.get(context).refresh().accessGranted })
        assertTrue(runBlocking { store.update { it.copy(onboardingGoal = null, onboarded = false,
            setupSeen = emptySet(), setupGranted = emptySet()) } })
        ui.text("How long are you on your phone each day?")
        assertFalse("The launcher behind first run is not exposed to accessibility", ui.isPage("Home"))
        guessHours("4 hours")
        // The answer follows its question, then the goals.
        ui.text("4 hr a day is 91 waking days a year.")
        ui.click("Continue")
        ui.text("What do you want?")
        assertNull("Answering alone saves nothing", store.state.value.onboardingGoal)
        assertFalse("Continue stays hidden until a goal is ticked", ui.hasText("Continue"))
        ui.click(OnboardingGoal.LIMITS.title)
        ui.click("Continue")
        for (step in OnboardingGoal.LIMITS.permissions.filterNot { it in granted }) {
            ui.text(titles.getValue(step))
            ui.click("Not now")
        }
        ui.awaitPage("Detox")
        assertEquals(OnboardingGoal.LIMITS, store.state.value.onboardingGoal)
        assertTrue(store.state.value.onboarded)
        assertEquals(all, store.state.value.setupSeen)
        assertFalse(store.state.value.focusConsent)
    }

    /** The feed-blocking page shows unless its consent is saved and Accessibility is connected; either way the goal is done. */
    private fun leaveFeedsGoal() {
        val explained = "Your privacy"
        ui.await("The feeds goal opens") { ui.hasText(explained) || ui.isPage("Settings") || ui.isPage("Detox") }
        if (ui.hasText(explained)) ui.click("Not now")
    }

    @Test fun firstRunGoesBackFromTheGoalsToTheAnswer() = withSetup(false) { _ ->
        assertTrue(runBlocking { store.update { it.copy(onboardingGoal = null, onboarded = false,
            setupSeen = emptySet(), setupGranted = emptySet()) } })
        guessHours("8 or more")
        ui.text("8 hr a day is 183 waking days a year.")
        ui.click("Continue")
        ui.click(OnboardingGoal.HOME.title)
        ui.click("Back")
        ui.text("8 hr a day is 183 waking days a year.")
        ui.click("Continue")
        ui.click(OnboardingGoal.HOME.title)
        ui.click(OnboardingGoal.FEEDS.title)
        assertFalse("The goals offer no way out but going on", ui.hasText("Not now"))
        ui.click("Continue")
        leaveFeedsGoal()
        ui.awaitPage("Settings")
        ui.click("Home")
        awaitHomeWithoutHomeGoal()
        assertEquals("An unticked goal is not kept", OnboardingGoal.FEEDS, store.state.value.onboardingGoal)
        assertEquals(emptyList<OnboardingGoal>(), store.state.value.nextGoals)
        assertTrue(store.state.value.onboarded)
        assertEquals(all, store.state.value.setupSeen)
    }

    @Test fun tickedGoalsRunOneAfterAnother() = withSetup(false) { _ ->
        val granted = FocusPermissions(context).snapshot().setupPermissions(false,
            runBlocking { QuietController.get(context).refresh().accessGranted })
        assertTrue(runBlocking { store.update { it.copy(onboardingGoal = null, onboarded = false,
            setupSeen = emptySet(), setupGranted = emptySet()) } })
        guessHours("4 hours")
        ui.click("Continue")
        ui.click(OnboardingGoal.BLOCK_APPS.title)
        ui.click(OnboardingGoal.LIMITS.title)
        ui.click(OnboardingGoal.FEEDS.title)
        ui.click("Continue")
        // The access every ticked goal needs comes first, then the goals in the order ticked, Limit app time last.
        for (step in OnboardingGoal.LIMITS.permissions.filterNot { it in granted }) {
            ui.text(titles.getValue(step))
            ui.click("Not now")
        }
        ui.text("Apps blocked by Focus")
        assertEquals(listOf(OnboardingGoal.FEEDS, OnboardingGoal.LIMITS), store.state.value.nextGoals)
        ui.click("Back")
        ui.text("Focus switch")
        ui.click("Back")
        leaveFeedsGoal()
        ui.awaitPage("Detox")
        assertEquals(emptyList<OnboardingGoal>(), store.state.value.nextGoals)
        assertTrue(store.state.value.onboarded)
        assertEquals(all, store.state.value.setupSeen)
        assertFalse(store.state.value.focusConsent)
    }

    @Test fun initialSetupCanBeSkippedWithoutGrantingConsent() = withSetup(false) { scenario ->
        ui.text("Time for other things")
        assertFalse("The launcher behind setup is not exposed to accessibility", ui.isPage("Home"))
        val disclosure = ui.text("Uses Android Accessibility", contains = true).text.toString()
        assertTrue(disclosure.contains("foreground app and window identifiers"))
        assertTrue(disclosure.contains("processed locally"))
        assertTrue(disclosure.contains("opens Black&White with an explanation"))
        assertTrue(disclosure.contains("your chosen Android home app"))
        assertTrue(disclosure.contains("Focus off"))
        assertTrue(ui.control(if (FocusPermissions(context).snapshot().serviceConnected)
            "I agree · Continue" else "I agree · Open system settings").isEnabled)
        scenario.recreate()
        ui.text("Time for other things")
        assertFalse("Opening or restoring the page never grants consent", store.state.value.focusConsent)
        ui.click("Not now")
        ui.awaitPage("Home")
        assertTrue(store.state.value.onboarded)
        assertEquals(all, store.state.value.setupSeen)
        assertFalse(store.state.value.focusConsent)
    }

    @Test fun lostAccessKeepsTheCurrentScreenAndRecoveryRemainsAvailable() = withSetup(true) { scenario ->
        ui.awaitPage("Home")
        ui.navigate("Home settings")
        ui.click("Focus switch")
        ui.click("Block selected apps")
        ui.text("Time for other things")
        ui.text("Uses Android Accessibility", contains = true)
        ui.click("Not now")
        ui.control("Choose apps")
        ui.click("Back")
        scenario.recreate()
        ui.awaitPage("Home settings")
        assertFalse("Access loss does not replace the user's screen on resume", ui.hasText("Permission setup screen"))
        assertFalse(store.state.value.focusConsent)
    }

    @Test fun allPermissionScreensRenderWithoutOpeningSettings() = withSetup(false) { scenario ->
        lateinit var originalConfiguration: Configuration
        lateinit var originalMetrics: DisplayMetrics
        scenario.onActivity {
            originalConfiguration = Configuration(it.resources.configuration)
            originalMetrics = DisplayMetrics().also { metrics -> metrics.setTo(it.resources.displayMetrics) }
        }
        fun render(step: SetupPermission) {
            val drawn = CountDownLatch(1)
            scenario.onActivity { activity ->
                val palette = Palette(Color.Black, Color.White)
                activity.setContent {
                    CompositionLocalProvider(LocalPalette provides palette) {
                        Box(Modifier.fillMaxSize().systemBarsPadding()) {
                            OnboardingScreen(step, restoring = false, busy = false,
                                onAllow = { fail("Visual inspection must not open Android settings") }, onSkip = {})
                        }
                    }
                    // Captures read the display. Wait for the frame that holds this screen, then one more
                    // so the display has taken it.
                    val view = LocalView.current
                    DisposableEffect(step) {
                        view.viewTreeObserver.registerFrameCommitCallback {
                            view.post {
                                view.viewTreeObserver.registerFrameCommitCallback { drawn.countDown() }
                                view.invalidate()
                            }
                        }
                        onDispose { }
                    }
                }
            }
            assertTrue("The setup screen is drawn before it is captured", drawn.await(5, TimeUnit.SECONDS))
        }
        try {
            for (step in SetupPermission.entries) {
                render(step)
                ui.text(titles.getValue(step))
                assertTrue(ui.control("Not now").isEnabled)
                ui.capture(scenario, "setup-${step.name.lowercase()}")
            }
            scenario.onActivity {
                val largeText = Configuration(originalConfiguration).apply { fontScale = 2f }
                @Suppress("DEPRECATION")
                it.resources.updateConfiguration(largeText, originalMetrics)
                it.window.decorView.dispatchConfigurationChanged(largeText)
            }
            render(SetupPermission.APP_LIMITS)
            ui.control("I agree · Open system settings")
            assertTrue(ui.control("Not now").isEnabled)
            ui.capture(scenario, "setup-limits-font200")
        } finally {
            scenario.onActivity {
                @Suppress("DEPRECATION")
                it.resources.updateConfiguration(originalConfiguration, originalMetrics)
                it.window.decorView.dispatchConfigurationChanged(originalConfiguration)
            }
        }
    }

    private fun withSetup(recovery: Boolean, test: (ActivityScenario<MainActivity>) -> Unit) {
        val before = store.state.value
        val permissions = FocusPermissions(context)
        fun grants() = permissions.snapshot().let { Triple(it.usageAccess, it.accessibilityEnabled, it.isDefaultHome) } to
            runBlocking { QuietController.get(context).refresh().accessGranted }
        val beforeGrants = grants()
        try {
            assertTrue(runBlocking { store.update { before.copy(onboarded = recovery, focusConsent = false, homeGesturesExplained = true,
                onboardingGoal = OnboardingGoal.HOME, nextGoals = emptyList(),
                setupSeen = if (recovery) all else all - SetupPermission.APP_LIMITS,
                setupGranted = if (recovery) setOf(SetupPermission.APP_LIMITS) else emptySet()) } })
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var originalIntent: Intent
                scenario.onActivity {
                    originalIntent = Intent(it.intent)
                    it.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                try { test(scenario) }
                finally { ui.restoreScenarioForClose(scenario, originalIntent) }
            }
            assertEquals("Onboarding inspection changes no native permissions", beforeGrants, grants())
            assertEquals("Limit setup cannot enable feed inspection", before.blockInfiniteFeeds, store.state.value.blockInfiniteFeeds)
            assertEquals(before.feedBlockingConsentVersion, store.state.value.feedBlockingConsentVersion)
        } finally {
            assertTrue(runBlocking { store.update { before } })
            assertEquals(before, store.state.value)
        }
    }
}
