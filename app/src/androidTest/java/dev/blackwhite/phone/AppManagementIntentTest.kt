/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.blackwhite.phone.platform.FocusPermissions
import dev.blackwhite.phone.data.SettingsStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppManagementIntentTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val selectedPackage = "dev.blackwhite.phone.fixture"

    @Test fun returnHomeOpensTheChosenLauncherWithoutChangingIt() {
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        fun chosenHome() = requireNotNull(context.packageManager.resolveActivity(homeIntent, 0)).activityInfo.let {
            android.content.ComponentName(it.packageName, it.name)
        }
        val beforeHome = chosenHome()
        val store = SettingsStore.get(context)
        val before = store.state.value
        val ui = LauncherTestUi()
        try {
            assertTrue(runBlocking { store.update { it.withSetupHandled() } })
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var originalIntent: Intent
                scenario.onActivity { originalIntent = Intent(it.intent) }
                try {
                    ui.awaitPage("Home")
                    scenario.onActivity { assertTrue(FocusPermissions(context).openHome(it)) }
                    ui.await("Return home opens the user's chosen launcher") {
                        ui.automation.rootInActiveWindow?.packageName?.toString() == beforeHome.packageName
                    }
                    assertEquals(beforeHome, chosenHome())
                } finally { ui.restoreScenarioForClose(scenario, originalIntent) }
            }
        } finally { assertTrue(runBlocking { store.update { before } }) }
    }

    @Test fun appActionsTargetTheSelectedPackageAndKeepLauncherUninstallAvailable() = InstrumentationRegistry.getInstrumentation().runOnMainSync {
        val intents = mutableListOf<Intent>()
        val activity = object : Activity() {
            override fun startActivity(intent: Intent) { intents += intent }
        }
        val access = FocusPermissions(context)

        assertTrue(access.openAppInfo(activity, selectedPackage))
        assertTrue(access.requestUninstall(activity, selectedPackage))
        assertTrue(access.requestUninstall(activity, context.packageName))

        assertEquals(listOf(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Intent.ACTION_DELETE, Intent.ACTION_DELETE),
            intents.map { it.action })
        assertEquals(listOf(selectedPackage, selectedPackage, context.packageName), intents.map { it.data?.schemeSpecificPart })
        intents.forEach {
            assertEquals("package", it.data?.scheme)
            assertNull("Android owns the confirmation; no additional options are supplied", it.extras)
        }
    }

    @Test fun unsupportedUninstallFallsBackToTheSameAppsInfo() = InstrumentationRegistry.getInstrumentation().runOnMainSync {
        val intents = mutableListOf<Intent>()
        val activity = object : Activity() {
            override fun startActivity(intent: Intent) {
                intents += intent
                if (intent.action == Intent.ACTION_DELETE) throw ActivityNotFoundException()
            }
        }

        assertTrue(FocusPermissions(context).requestUninstall(activity, selectedPackage))
        assertEquals(listOf(Intent.ACTION_DELETE, Settings.ACTION_APPLICATION_DETAILS_SETTINGS), intents.map { it.action })
        assertTrue(intents.all { it.dataString == "package:$selectedPackage" })
    }

    @Test fun deniedAppActionsReportFailure() = InstrumentationRegistry.getInstrumentation().runOnMainSync {
        val activity = object : Activity() {
            override fun startActivity(intent: Intent) { throw SecurityException() }
        }
        val access = FocusPermissions(context)
        assertFalse(access.openAppInfo(activity, selectedPackage))
        assertFalse(access.requestUninstall(activity, selectedPackage))
        assertFalse(access.openHome(activity))
    }
}
