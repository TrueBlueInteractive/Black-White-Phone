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
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.blackwhite.phone.data.SettingsStore
import dev.blackwhite.phone.domain.Appearance
import dev.blackwhite.phone.domain.BlockSchedule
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
        ui.navigate("Settings")
        ui.expandGroup("More")
        ui.expandGroup("Schedules")
        ui.text("Paused · App blocking access required")
        ui.control("Set up app blocking")
        ui.click("Evening enabled")
        ui.await("A saved schedule can be disabled without permission") { !store.state.value.schedules.single().enabled }
        ui.click("Evening")
        ui.control("Save schedule")
        ui.click("Back")
        ui.awaitPage("Settings")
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
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action != Settings.ACTION_ACCESSIBILITY_SETTINGS) return null
                settingsRequests += Intent(intent)
                return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
            }
        }
        instrumentation.addMonitor(monitor)
        try {
            assertTrue(runBlocking { store.update { it.copy(blockInfiniteFeeds = false, feedBlockingConsentVersion = 0).withSetupHandled() } })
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
                    val disclosure = ui.text("These identifiers are processed locally", contains = true).text.toString()
                    assertTrue(disclosure.contains("not sent anywhere"))
                    ui.click("Not now")
                    ui.awaitPage("Settings")
                    assertFalse(store.state.value.blockInfiniteFeeds)
                    assertEquals(0, store.state.value.feedBlockingConsentVersion)
                    assertTrue("Declining never opens Android settings", settingsRequests.isEmpty())
                    ui.click("Block infinite feeds")
                    ui.click(if (nativeBefore.serviceConnected) "I agree · Enable feed blocking" else "I agree · Open system settings")
                    ui.await("Only affirmative consent enables feed inspection") {
                        store.state.value.blockInfiniteFeeds && store.state.value.feedBlockingConsentVersion == 2
                    }
                    if (!nativeBefore.serviceConnected) {
                        ui.await("Consent opens Android settings") { settingsRequests.size == 1 }
                        ui.click("Not now")
                        ui.awaitPage("Settings")
                        assertTrue("A disconnected service does not disguise the saved choice as off", ui.control("Block infinite feeds").isChecked)
                        ui.click("Block infinite feeds")
                        ui.await("Feed blocking can be turned off without restoring access") { !store.state.value.blockInfiniteFeeds }
                        ui.click("Block infinite feeds")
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

    @Test fun firstRunAsksOnlyForTheChosenGoalsAccessThenOpensIt() = withSetup(false) { _ ->
        val granted = FocusPermissions(context).snapshot().setupPermissions(false,
            runBlocking { QuietController.get(context).refresh().accessGranted })
        assertTrue(runBlocking { store.update { it.copy(onboardingGoal = null, onboarded = false,
            setupSeen = emptySet(), setupGranted = emptySet()) } })
        ui.text("How long are you on your phone each day?")
        assertFalse("The launcher behind first run is not exposed to accessibility", ui.isPage("Home"))
        guessHours("4 hours")
        ui.text("What do you want?")
        assertFalse("Continue stays hidden until a goal is ticked", ui.hasText("Continue"))
        ui.click(OnboardingGoal.LIMITS.title)
        ui.click("Continue")
        ui.text("4 hr a day is 61 full days a year.")
        assertNull("Answering alone saves nothing", store.state.value.onboardingGoal)
        ui.click(OnboardingGoal.LIMITS.action)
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

    @Test fun firstRunNotNowSkipsEverySetupScreen() = withSetup(false) { _ ->
        assertTrue(runBlocking { store.update { it.copy(onboardingGoal = null, onboarded = false,
            setupSeen = emptySet(), setupGranted = emptySet()) } })
        guessHours("8 or more")
        ui.click(OnboardingGoal.HOME.title)
        ui.click("Continue")
        ui.text("8 hr a day is 122 full days a year.")
        ui.click("Back")
        ui.click(OnboardingGoal.HOME.title)
        ui.click(OnboardingGoal.FEEDS.title)
        ui.click(OnboardingGoal.LIMITS.title)
        ui.click("Continue")
        ui.click("Not now")
        ui.awaitPage("Home")
        assertEquals("An unticked goal is not kept", OnboardingGoal.FEEDS, store.state.value.onboardingGoal)
        assertEquals("Not now offers no other goal either", emptyList<OnboardingGoal>(), store.state.value.nextGoals)
        // Home shows as soon as no setup screen is left; the finished flag is saved a moment later.
        ui.await("First run is marked finished") { store.state.value.onboarded }
        assertEquals(all, store.state.value.setupSeen)
    }

    @Test fun otherChosenGoalsWaitOnAListBackOnHome() = withSetup(false) { _ ->
        val granted = FocusPermissions(context).snapshot().setupPermissions(false,
            runBlocking { QuietController.get(context).refresh().accessGranted })
        assertTrue(runBlocking { store.update { it.copy(onboardingGoal = null, onboarded = false,
            setupSeen = emptySet(), setupGranted = emptySet()) } })
        guessHours("4 hours")
        ui.click(OnboardingGoal.BLOCK_APPS.title)
        ui.click(OnboardingGoal.FEEDS.title)
        ui.click(OnboardingGoal.LIMITS.title)
        ui.click("Continue")
        ui.click(OnboardingGoal.BLOCK_APPS.action)
        ui.text("Apps blocked by Focus")
        assertEquals("The rest waits in the order picked", listOf(OnboardingGoal.FEEDS, OnboardingGoal.LIMITS), store.state.value.nextGoals)
        assertFalse("Nothing is offered while the first goal is open", ui.hasText("Next on your list"))
        ui.click("Back")
        ui.text("Focus switch")
        ui.click("Back")
        ui.awaitPage("Settings")
        ui.click("Home")
        ui.text("Next on your list")
        assertFalse("The launcher behind the list is not exposed to accessibility", ui.isPage("Home"))
        ui.text(OnboardingGoal.FEEDS.title)
        ui.click(OnboardingGoal.LIMITS.title)
        for (step in OnboardingGoal.LIMITS.permissions.filterNot { it in granted }) {
            ui.text(titles.getValue(step))
            ui.click("Not now")
        }
        ui.awaitPage("Detox")
        assertEquals("Any goal on the list can go next", listOf(OnboardingGoal.FEEDS), store.state.value.nextGoals)
        assertTrue(store.state.value.onboarded)
        assertEquals(all, store.state.value.setupSeen)
        ui.click("Home")
        ui.text("Next on your list")
        ui.click("Not now")
        ui.awaitPage("Home")
        assertEquals(emptyList<OnboardingGoal>(), store.state.value.nextGoals)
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
        ui.navigate("Settings")
        ui.click("Focus switch")
        ui.click("Block selected apps")
        ui.text("Time for other things")
        ui.text("Uses Android Accessibility", contains = true)
        ui.click("Not now")
        ui.control("Choose apps")
        ui.click("Back")
        scenario.recreate()
        ui.awaitPage("Settings")
        assertFalse("Access loss does not replace the user's screen on resume", ui.hasText("Permission setup screen"))
        assertFalse(store.state.value.focusConsent)
    }

    @Test fun allPermissionScreensRenderInBothAppearancesWithoutOpeningSettings() = withSetup(false) { scenario ->
        lateinit var originalConfiguration: Configuration
        lateinit var originalMetrics: DisplayMetrics
        scenario.onActivity {
            originalConfiguration = Configuration(it.resources.configuration)
            originalMetrics = DisplayMetrics().also { metrics -> metrics.setTo(it.resources.displayMetrics) }
        }
        fun render(step: SetupPermission, appearance: Appearance) {
            val drawn = CountDownLatch(1)
            scenario.onActivity { activity ->
                val palette = if (appearance == Appearance.DARK) Palette(Color.Black, Color.White)
                    else Palette(Color.White, Color.Black)
                @Suppress("DEPRECATION")
                activity.window.statusBarColor = palette.paper.toArgb()
                @Suppress("DEPRECATION")
                activity.window.navigationBarColor = palette.paper.toArgb()
                val bars = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                bars.isAppearanceLightStatusBars = appearance == Appearance.LIGHT
                bars.isAppearanceLightNavigationBars = appearance == Appearance.LIGHT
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
                    DisposableEffect(step, appearance) {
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
            for (appearance in Appearance.entries) {
                for (step in SetupPermission.entries) {
                    render(step, appearance)
                    ui.text(titles.getValue(step))
                    assertTrue(ui.control("Not now").isEnabled)
                    ui.capture(scenario, "setup-${step.name.lowercase()}-${appearance.name.lowercase()}", appearance)
                }
            }
            scenario.onActivity {
                val largeText = Configuration(originalConfiguration).apply { fontScale = 2f }
                @Suppress("DEPRECATION")
                it.resources.updateConfiguration(largeText, originalMetrics)
                it.window.decorView.dispatchConfigurationChanged(largeText)
            }
            render(SetupPermission.APP_LIMITS, Appearance.LIGHT)
            ui.control("I agree · Open system settings")
            assertTrue(ui.control("Not now").isEnabled)
            ui.capture(scenario, "setup-limits-light-font200", Appearance.LIGHT)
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
