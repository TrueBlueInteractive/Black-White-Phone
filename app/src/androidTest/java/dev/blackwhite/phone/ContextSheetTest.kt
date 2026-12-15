/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.content.Intent
import android.graphics.Rect
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.blackwhite.phone.ui.Action
import dev.blackwhite.phone.ui.ContextSheet
import dev.blackwhite.phone.ui.Copy
import dev.blackwhite.phone.ui.Field
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ContextSheetTest {
    @Test fun openingAnAppMenuDoesNotMoveItsContentWhileTheKeyboardCloses() {
        val ui = LauncherTestUi()
        val positions = CopyOnWriteArrayList<Int>()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var original: Intent
            scenario.onActivity { activity ->
                original = Intent(activity.intent)
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                activity.setContent {
                    var query by remember { mutableStateOf("") }
                    var menu by remember { mutableStateOf(false) }
                    val focus = remember { FocusRequester() }
                    val keyboard = LocalSoftwareKeyboardController.current
                    LaunchedEffect(Unit) { focus.requestFocus(); keyboard?.show() }
                    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
                        Field("Search apps", query, { query = it }, showLabel = false, inputModifier = Modifier.focusRequester(focus))
                        Action("Open app menu") { menu = true }
                    }
                    if (menu) ContextSheet("App menu", { menu = false }) {
                        Copy("Add favorite", Modifier.onGloballyPositioned { positions += it.boundsInWindow().top.toInt() })
                        Action("App controls") {}
                    }
                }
            }
            try {
                ui.setText("Search apps", "app")
                ui.await("Search keyboard is visible before opening the menu") {
                    var visible = false
                    scenario.onActivity { visible = ViewCompat.getRootWindowInsets(it.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime()) == true }
                    visible
                }
                ui.click("Open app menu")
                ui.text("Add favorite")
                ui.automation.waitForIdle(500, 5_000)
                assertTrue("The menu content was placed", positions.isNotEmpty())
                assertEquals("The menu opens at its final position without a keyboard-height jump", 1, positions.distinct().size)
                val close = Rect().also(ui.control("Close")::getBoundsInScreen)
                assertFalse("The menu remains dismissible", close.isEmpty)
                ui.click("Close")
            } finally { ui.restoreScenarioForClose(scenario, original) }
        }
    }
}
