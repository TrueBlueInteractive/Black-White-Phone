/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.content.Intent
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.blackwhite.phone.platform.Tip
import dev.blackwhite.phone.ui.DonationScreen
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DonationScreenTest {
    private val ui = LauncherTestUi()
    private val tips = listOf(
        Tip("tip_small", "Small tip", "€1,00") { error("Test tips cannot start Google Play") },
        Tip("tip_medium", "Medium tip", "€5,00") { error("Test tips cannot start Google Play") },
        Tip("tip_large", "Large tip", "€10,00") { error("Test tips cannot start Google Play") }
    )
    private val busy = mutableStateOf(false)
    private val actions = CopyOnWriteArrayList<String>()

    @Test fun eachPriceBelongsToOneTipAndCheckoutDisablesAllAmounts() {
        withTips(fromSetup = false) { scenario ->
            ui.click("€5,00")
            ui.await("All amounts are disabled during checkout") { tips.none { ui.control(it.name).isEnabled } }
            assertEquals(listOf("tip_medium"), actions)
            scenario.onActivity { busy.value = false }
            ui.await("Cancelling checkout makes each amount available again") { tips.all { ui.control(it.name).isEnabled } }
            ui.click("Maybe next time")
            ui.click("Back")
            assertEquals(listOf("tip_medium", "skip", "back"), actions)
        }
    }

    @Test fun setupShowsDonationAmountsDirectlyAndBothExitsAvoidCheckout() {
        withTips(fromSetup = true) {
            assertFalse(ui.hasText("Support this project"))
            assertFalse(ui.hasText("Maybe next time"))
            assertFalse(ui.hasText("Share on social media"))
            ui.click("Not now")
            ui.click("Back")
            assertEquals(listOf("skip", "back"), actions)
        }
    }

    private fun withTips(fromSetup: Boolean, check: (ActivityScenario<MainActivity>) -> Unit) {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var original: Intent
            scenario.onActivity { activity ->
                original = Intent(activity.intent)
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                activity.setContent {
                    Box(Modifier.systemBarsPadding()) {
                        DonationScreen(tips, busy.value,
                            onGive = { actions += it.id; busy.value = true },
                            onSkip = { actions += "skip" }, onBack = { actions += "back" }, fromSetup = fromSetup)
                    }
                }
            }
            try {
                ui.text("Donate?")
                ui.text("Black&White Phone is a free, open-source app that helps people scroll less.")
                for (tip in tips) {
                    val row = ui.control(tip.name)
                    assertTrue(row.isEnabled && row.isClickable && !row.isCheckable)
                    assertEquals("Price activates the same tip as its name", row, ui.control(tip.price))
                }
                assertTrue("Displaying prices starts no checkout", actions.isEmpty())
                check(scenario)
            } finally { ui.restoreScenarioForClose(scenario, original) }
        }
    }
}
