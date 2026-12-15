/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.content.res.Configuration
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.blackwhite.phone.platform.QuietGlobalState
import dev.blackwhite.phone.platform.QuietOwnedState
import dev.blackwhite.phone.platform.QuietSnapshot
import dev.blackwhite.phone.ui.doNotDisturbFeedback
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocalizedInterruptionsNoticeTest {
    @Test fun feedbackUsesTheRequestedLocaleAndObservedStateWithoutChangingPhoneSettings() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val originalLocales = context.resources.configuration.locales.toLanguageTags()
        val translations = listOf(
            listOf("en", "Do Not Disturb on", "Do Not Disturb off", "Setting updated"),
            listOf("nl", "Niet storen aan", "Niet storen uit", "Instelling bijgewerkt"),
        )
        for ((language, on, off, updated) in translations) {
            val localized = context.createConfigurationContext(Configuration(context.resources.configuration).apply {
                setLocale(Locale.forLanguageTag(language))
            })
            assertEquals(language, localized.resources.configuration.locales[0].language)
            assertEquals(on, localized.getString(R.string.do_not_disturb_on))
            assertEquals(off, localized.getString(R.string.do_not_disturb_off))
            assertEquals(updated, localized.getString(R.string.interruptions_setting_updated))

            // Deliberately different rule/global states verify that feedback describes the observed phone state.
            assertEquals(off, localized.doNotDisturbFeedback(QuietSnapshot(
                accessGranted = true, globalDnd = QuietGlobalState.OFF, ownedRule = QuietOwnedState.ACTIVE)))
            for (state in listOf(QuietGlobalState.PRIORITY, QuietGlobalState.ALARMS, QuietGlobalState.NONE)) {
                assertEquals(on, localized.doNotDisturbFeedback(QuietSnapshot(
                    accessGranted = true, globalDnd = state, ownedRule = QuietOwnedState.DISABLED)))
            }
            assertEquals(updated, localized.doNotDisturbFeedback(QuietSnapshot(
                accessGranted = true, globalDnd = QuietGlobalState.UNKNOWN, ownedRule = QuietOwnedState.ACTIVE)))
            assertEquals("Resolving notice text does not change the app's locale", originalLocales,
                context.resources.configuration.locales.toLanguageTags())
        }
    }
}
