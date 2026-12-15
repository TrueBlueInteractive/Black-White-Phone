/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.app.Activity
import android.app.Instrumentation
import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.core.content.IntentCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.blackwhite.phone.data.SettingsStore
import dev.blackwhite.phone.platform.SupportActions
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SupportActionsIntentTest {
    @Test fun supportBuildersContainOnlyPublicDestinationsAndText() {
        val actions = SupportActions()
        val contact = actions.contactIntent()
        assertEquals(Intent.ACTION_SENDTO, contact.action)
        assertEquals("mailto:contact@trueblueinteractive.com", contact.dataString)
        assertEquals("Black&White Phone™", contact.getStringExtra(Intent.EXTRA_SUBJECT))
        assertEquals("No body, attachment or app data is included", setOf(Intent.EXTRA_SUBJECT), contact.extras?.keySet())
        assertNull(contact.clipData)

        val privacy = actions.privacyPolicyIntent()
        assertEquals(Intent.ACTION_VIEW, privacy.action)
        assertEquals("https://trueblueinteractive.com/black-white-phone/privacy.html", privacy.dataString)
        assertNull(privacy.extras)
        assertNull(privacy.clipData)

        val source = actions.sourceCodeIntent()
        assertEquals(Intent.ACTION_VIEW, source.action)
        assertEquals("https://github.com/AbrahamWisman/Black-White-Phone", source.dataString)
        assertNull(source.extras)

        val review = actions.reviewIntent()
        assertEquals(Intent.ACTION_VIEW, review.action)
        assertEquals("https://play.google.com/store/apps/details?id=dev.blackwhite.phone", review.dataString)
        assertEquals("com.android.vending", review.`package`)
        assertNull(review.extras)
        assertNull(review.clipData)

        val chooser = actions.recommendIntent()
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val share = requireNotNull(IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java))
        assertEquals(Intent.ACTION_SEND, share.action)
        assertEquals("text/plain", share.type)
        assertEquals("Black&White Phone™\nhttps://play.google.com/store/apps/details?id=dev.blackwhite.phone",
            share.getStringExtra(Intent.EXTRA_TEXT))
        assertEquals("Only the public app name and link are shared", setOf(Intent.EXTRA_TEXT), share.extras?.keySet())
        assertNull(share.`package`)
        assertNull(share.component)
        assertNull(share.clipData)
    }

    @Test fun reviewUsesPlayWhenAvailableAndFallsBackWithoutIt() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val attempts = mutableListOf<Intent>()
            var playFailure: RuntimeException? = null
            var browserUnavailable = false
            val activity = object : Activity() {
                override fun startActivity(intent: Intent) {
                    attempts += Intent(intent)
                    if (intent.`package` == "com.android.vending") playFailure?.let { throw it }
                    else if (browserUnavailable) throw ActivityNotFoundException()
                }
            }
            val actions = SupportActions()
            assertTrue(actions.leaveReview(activity))
            assertEquals(1, attempts.size)
            assertEquals("com.android.vending", attempts.single().`package`)
            for (failure in listOf(ActivityNotFoundException(), SecurityException())) {
                attempts.clear()
                playFailure = failure
                assertTrue(actions.leaveReview(activity))
                assertEquals(2, attempts.size)
                assertEquals("com.android.vending", attempts.first().`package`)
                assertNull(attempts.last().`package`)
                assertEquals(attempts.first().data, attempts.last().data)
                assertEquals("https://play.google.com/store/apps/details?id=dev.blackwhite.phone", attempts.last().dataString)
            }
            attempts.clear()
            browserUnavailable = true
            assertFalse(actions.leaveReview(activity))
            assertEquals(2, attempts.size)
            assertFalse(actions.recommend(activity))
        }
    }

    @Test fun moreOpensTheListingAndShareSheetWithoutSendingAnything() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val store = SettingsStore.get(context)
        val before = store.state.value
        val ui = LauncherTestUi()
        val observed = java.util.concurrent.CopyOnWriteArrayList<Intent>()
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.component?.packageName == context.packageName || intent.`package` == context.packageName) return null
                observed += Intent(intent)
                return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
            }
        }
        instrumentation.addMonitor(monitor)
        try {
            assertTrue(runBlocking { store.update { it.withSetupHandled().copy(onboarded = true) } })
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var original: Intent
                scenario.onActivity {
                    original = Intent(it.intent)
                    it.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                try {
                    ui.navigate("Settings")
                    ui.expandGroup("More")
                    assertFalse(ui.hasText("Donate to digital wellbeing"))
                    assertTrue("Opening More starts no external action", observed.isEmpty())
                    ui.click("Leave a review")
                    ui.await("Review opens the listing once") { observed.size == 1 }
                    assertEquals(Intent.ACTION_VIEW, observed.single().action)
                    assertEquals("com.android.vending", observed.single().`package`)
                    assertEquals("https://play.google.com/store/apps/details?id=dev.blackwhite.phone", observed.single().dataString)

                    ui.click("Recommend to a friend")
                    ui.await("Recommendation opens the share sheet once") { observed.size == 2 }
                    assertEquals(Intent.ACTION_CHOOSER, observed.last().action)
                    val share = requireNotNull(IntentCompat.getParcelableExtra(observed.last(), Intent.EXTRA_INTENT, Intent::class.java))
                    assertEquals("Black&White Phone™\nhttps://play.google.com/store/apps/details?id=dev.blackwhite.phone",
                        share.getStringExtra(Intent.EXTRA_TEXT))
                } finally { ui.restoreScenarioForClose(scenario, original) }
            }
        } finally {
            instrumentation.removeMonitor(monitor)
            assertTrue(runBlocking { store.update { before } })
        }
    }
}
