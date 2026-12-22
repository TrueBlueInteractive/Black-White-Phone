/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.content.Intent
import android.os.Build
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.blackwhite.phone.data.SettingsStore
import dev.blackwhite.phone.domain.LauncherSettings
import dev.blackwhite.phone.domain.OnboardingGoal
import dev.blackwhite.phone.platform.AppCatalog
import dev.blackwhite.phone.platform.FocusPermissions
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SupportInvitationTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = SettingsStore.get(context)
    private val ui = LauncherTestUi()
    private fun hasSetupSupport() = ui.hasText("Donate?") || ui.hasText("Help others detox?")

    private fun awaitSetupSupport() {
        val confirmations = listOf("Your favorites are ready", "You’ve set up feed blocking",
            "Your Focus apps are ready", "Your app controls are ready")
        ui.await("Setup goes directly to tipping or sharing") {
            assertFalse("No extra confirmation before support", confirmations.any(ui::hasText))
            hasSetupSupport()
        }
        assertFalse(ui.hasText("Support this project"))
        assertFalse(ui.hasText("Maybe next time"))
        assertFalse(ui.hasText("Feedback"))
        if (ui.hasText("Help others detox?")) assertTrue(ui.control("Share on social media").isEnabled)
        assertTrue(ui.control("Not now").isEnabled)
        assertTrue(ui.control("Back").isEnabled)
    }

    @Test fun savingFirstFavoritesOffersSupportOnceWhetherSkippedOrClosed() {
        for (choice in listOf("Back", "Not now")) {
            withHomeGoal { scenario, component ->
                ui.click("Done")
                awaitSetupSupport()
                assertEquals(setOf(component), store.state.value.favorites)
                ui.click(choice)
                ui.awaitPage("Home")
                ui.await("The invitation has been answered") { store.state.value.supportInvitationSeen }
                scenario.recreate()
                ui.awaitPage("Home")
                assertFalse(hasSetupSupport())
                assertTrue(store.state.value.supportInvitationSeen)
                assertEquals(setOf(component), store.state.value.favorites)
            }
        }
    }

    @Test fun cancellingFirstFavoritesDoesNotAskForSupport() = withHomeGoal { _, _ ->
        ui.click("Back")
        ui.awaitPage("Home")
        assertFalse(hasSetupSupport())
        assertTrue(store.state.value.favorites.isEmpty())
        assertFalse(store.state.value.supportInvitationSeen)
    }

    @Test fun savedFavoritesWaitForTheLastGoalBeforeOfferingSupport() = withHomeGoal(thenFeeds = true) { scenario, component ->
        assertEquals(listOf(OnboardingGoal.FEEDS), store.state.value.nextGoals)
        ui.click("Done")
        ui.text("Your privacy")
        assertEquals(setOf(component), store.state.value.favorites)
        assertFalse(hasSetupSupport())
        assertFalse(store.state.value.supportInvitationSeen)

        ui.click("Not now")
        awaitSetupSupport()
        assertTrue(store.state.value.nextGoals.isEmpty())
        assertFalse(store.state.value.blockInfiniteFeeds)
        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        ui.awaitPage("Settings")
        ui.await("Back dismisses the invitation for good") { store.state.value.supportInvitationSeen }
        scenario.recreate()
        ui.awaitPage("Settings")
        assertFalse(hasSetupSupport())
    }

    @Test fun limitsGoalWaitsForAnActualRuleWhenOpeningAppControlsFromDetox() = withFirstRun {
        val catalog = AppCatalog(context)
        val app = runBlocking { catalog.load() }.first { !catalog.isEssential(it.packageName) }
        ui.click(OnboardingGoal.LIMITS.title)
        ui.click("Continue")
        if (!FocusPermissions(context).snapshot().usageAccess) {
            ui.text("See where your time goes")
            ui.click("Not now")
        }
        ui.text("Time for other things")
        ui.click("Not now")
        ui.awaitPage("Detox")
        assertFalse(store.state.value.supportInvitationSeen)
        ui.setText("Search apps", app.packageName)
        assertTrue(ui.control("Usage for ${app.label}").performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK))
        ui.click("App controls", contains = true)
        ui.click("Opening pause for ${app.label}")
        ui.click("Off")
        ui.await("The picker closes") { !ui.hasText("5 sec") }
        assertFalse(store.state.value.supportInvitationSeen)
        ui.click("Opening pause for ${app.label}")
        ui.click("5 sec")
        awaitSetupSupport()
        assertEquals(5, store.state.value.rules[app.packageName]?.pauseSeconds)
        ui.click("Not now")
        ui.awaitPage("Detox")
        ui.await("The invitation is remembered") { store.state.value.supportInvitationSeen }
    }

    @Test fun feedConsentOffersSupportOnceEvenWhenStartingAnotherGoal() = withConnectedFirstRun {
        ui.click(OnboardingGoal.FEEDS.title)
        ui.click("Continue")
        ui.text("Android Accessibility is on. We need your permission", contains = true)
        assertFalse(store.state.value.supportInvitationSeen)
        ui.click("I agree · Enable feed blocking")
        awaitSetupSupport()
        assertTrue(store.state.value.blockInfiniteFeeds)
        ui.click("Not now")
        ui.awaitPage("Settings")
        ui.click("Home")
        ui.text("What do you want?")
        ui.click(OnboardingGoal.HOME.title)
        ui.text("A simpler Home")
        ui.click("Not now")
        val app = runBlocking { AppCatalog(context).load() }.first()
        ui.click("${app.label}: ${app.componentString}")
        ui.click("Done")
        ui.awaitPage("Home")
        assertTrue(store.state.value.supportInvitationSeen)
        assertTrue(app.componentString in store.state.value.favorites)
        assertFalse(hasSetupSupport())
    }

    @Test fun existingFeedProtectionRequiresConsentForTheNewSupportRoute() = withConnectedFirstRun {
        assertTrue(runBlocking {
            store.update { it.copy(blockInfiniteFeeds = true, feedBlockingConsentVersion = 2, feedSupportAllowed = false) }
        })
        ui.click(OnboardingGoal.FEEDS.title)
        ui.click("Continue")
        ui.text("Android Accessibility is on. We need your permission", contains = true)
        assertTrue(store.state.value.blockInfiniteFeeds)
        assertFalse(store.state.value.feedSupportAllowed)
        assertFalse(store.state.value.supportInvitationSeen)
        ui.click("I agree · Enable feed blocking")
        awaitSetupSupport()
        assertTrue(store.state.value.feedSupportAllowed)
        ui.click("Not now")
        ui.awaitPage("Settings")
    }

    @Test fun focusWaitsUntilTheSelectedAppIsBlocked() = withConnectedFirstRun {
        val catalog = AppCatalog(context)
        val app = runBlocking { catalog.load() }.first { !catalog.isEssential(it.packageName) }
        ui.click(OnboardingGoal.BLOCK_APPS.title)
        ui.click("Continue")
        ui.text("Apps blocked by Focus")
        ui.click("${app.label}: ${app.componentString}")
        ui.click("Save")
        ui.text("Time for other things")
        assertFalse(store.state.value.focusSwitchEnabled)
        assertFalse(store.state.value.supportInvitationSeen)
        ui.click("I agree · Continue")
        awaitSetupSupport()
        assertEquals(setOf(app.packageName), store.state.value.focusSwitchBlockedPackages)
        ui.click("Not now")
        ui.text("Focus switch")
        ui.click("Enabled")
        ui.await("Focus stops normally after setup") { !store.state.value.focusSwitchEnabled }
        ui.text("Focus switch")
        assertTrue(store.state.value.supportInvitationSeen)
    }

    private fun withConnectedFirstRun(test: (ActivityScenario<MainActivity>) -> Unit) {
        assumeTrue(Build.HARDWARE in setOf("ranchu", "goldfish") && context.packageName.endsWith(".debug"))
        val access = FocusPermissions(context)
        assumeTrue("Requires the debug Accessibility service on a test emulator", access.snapshot().accessibilityEnabled)
        assumeTrue(!access.snapshot().isDefaultHome && !context.getSystemService(android.app.NotificationManager::class.java).isNotificationPolicyAccessGranted)
        ui.await("Accessibility is connected") { access.snapshot().serviceConnected }
        withFirstRun(test)
    }

    private fun withHomeGoal(thenFeeds: Boolean = false, test: (ActivityScenario<MainActivity>, String) -> Unit) =
        withFirstRun { scenario ->
            val app = runBlocking { AppCatalog(context).load() }.first()
            ui.click(OnboardingGoal.HOME.title)
            if (thenFeeds) ui.click(OnboardingGoal.FEEDS.title)
            ui.click("Continue")
            ui.await("Home setup or Favorites") { ui.hasText("A simpler Home") || ui.hasText("Favorites") }
            if (ui.hasText("A simpler Home")) ui.click("Not now")
            ui.text("Favorites")
            ui.click("${app.label}: ${app.componentString}")
            ui.text("On Home · 1")
            assertFalse("A draft is not a completed setup", hasSetupSupport())
            assertFalse(store.state.value.supportInvitationSeen)
            test(scenario, app.componentString)
        }

    private fun withFirstRun(test: (ActivityScenario<MainActivity>) -> Unit) {
        val before = store.state.value
        try {
            assertTrue(runBlocking { store.update { LauncherSettings(homeGesturesExplained = true) } })
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var original: Intent
                scenario.onActivity {
                    original = Intent(it.intent)
                    it.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                try {
                    ui.await("First run asks for an estimate or shows measured usage") {
                        ui.hasText("Guess instead") || ui.hasText("4 hours") || ui.hasText("Continue")
                    }
                    if (ui.hasText("Guess instead")) {
                        ui.click("Guess instead")
                        ui.click("4 hours")
                    } else if (ui.hasText("4 hours")) ui.click("4 hours")
                    ui.click("Continue")
                    test(scenario)
                } finally { ui.restoreScenarioForClose(scenario, original) }
            }
        } finally {
            assertTrue(runBlocking { store.update { before } })
        }
    }
}
