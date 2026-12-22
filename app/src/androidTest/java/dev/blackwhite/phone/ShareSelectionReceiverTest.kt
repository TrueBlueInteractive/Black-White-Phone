/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentSender
import android.content.SharedPreferences
import android.os.Build
import android.os.Parcel
import android.service.chooser.ChooserResult
import androidx.core.content.IntentCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import dev.blackwhite.phone.data.SupportHistory
import dev.blackwhite.phone.platform.ShareSelectionReceiver
import dev.blackwhite.phone.platform.SupportActions
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ShareSelectionReceiverTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private val file = "share_selection_test_${System.nanoTime()}"
    private val prefs = app.getSharedPreferences(file, Context.MODE_PRIVATE)
    private val isolated = object : ContextWrapper(app) {
        override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = prefs
    }
    private val receiver = ShareSelectionReceiver()
    private val destination = ComponentName("example.target", "example.target.Share")

    @After fun cleanup() { app.deleteSharedPreferences(file) }

    @Test fun chooserContainsAPrivateCallbackAndOpeningItDoesNotCount() {
        val component = ComponentName(app, ShareSelectionReceiver::class.java)
        assertFalse(app.packageManager.getReceiverInfo(component, 0).exported)
        instrumentation.runOnMainSync {
            var fail = false
            lateinit var chooser: Intent
            val activity = object : Activity() {
                init { attachBaseContext(isolated) }
                override fun startActivity(intent: Intent) {
                    if (fail) throw ActivityNotFoundException()
                    chooser = intent
                }
            }
            val actions = SupportActions()
            assertTrue(actions.recommend(activity))
            assertEquals(Intent.ACTION_CHOOSER, chooser.action)
            val key = if (Build.VERSION.SDK_INT >= 35 && chooser.hasExtra(Intent.EXTRA_CHOOSER_RESULT_INTENT_SENDER))
                Intent.EXTRA_CHOOSER_RESULT_INTENT_SENDER else Intent.EXTRA_CHOSEN_COMPONENT_INTENT_SENDER
            assertNotNull(IntentCompat.getParcelableExtra(chooser, key, IntentSender::class.java))
            fail = true
            assertFalse(actions.recommend(activity))
        }
        assertTrue(prefs.all.isEmpty())
    }

    @Test fun legacySelectionRecordsOnlyABoolean() {
        receiver.onReceive(isolated, Intent())
        assertTrue(prefs.all.isEmpty())
        receiver.onReceive(isolated, Intent().putExtra(Intent.EXTRA_CHOSEN_COMPONENT, destination))
        assertTrue(SupportHistory(isolated).hasShared)
        assertEquals(listOf(true), prefs.all.values.toList())
    }

    @Test @SdkSuppress(minSdkVersion = 35)
    fun newerChooserIgnoresCopyEditAndUnknownResults() {
        fun result(type: Int, target: ComponentName? = null): Intent {
            // ChooserResult has no public constructor. Use its API 35/36 parcel format.
            val parcel = Parcel.obtain()
            return try {
                parcel.writeInt(type)
                ComponentName.writeToParcel(target, parcel)
                parcel.writeBoolean(false)
                parcel.setDataPosition(0)
                Intent().putExtra(Intent.EXTRA_CHOOSER_RESULT, ChooserResult.CREATOR.createFromParcel(parcel))
            } finally { parcel.recycle() }
        }
        for (type in listOf(ChooserResult.CHOOSER_RESULT_COPY, ChooserResult.CHOOSER_RESULT_EDIT,
            ChooserResult.CHOOSER_RESULT_UNKNOWN, ChooserResult.CHOOSER_RESULT_SELECTED_COMPONENT)) {
            receiver.onReceive(isolated, result(type).putExtra(Intent.EXTRA_CHOSEN_COMPONENT, destination))
        }
        assertTrue(prefs.all.isEmpty())
        receiver.onReceive(isolated, result(ChooserResult.CHOOSER_RESULT_SELECTED_COMPONENT, destination))
        assertTrue(SupportHistory(isolated).hasShared)
        assertEquals(listOf(true), prefs.all.values.toList())
    }
}
