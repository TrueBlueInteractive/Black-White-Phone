/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.setContent
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.app.ActivityOptionsCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.blackwhite.phone.data.SettingsStore
import dev.blackwhite.phone.domain.*
import dev.blackwhite.phone.platform.*
import dev.blackwhite.phone.ui.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class VoiceSearchTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val store get() = SettingsStore.get(context)
    private val ui = LauncherTestUi()
    private val camera = AppTarget("sample.camera/.Main", "sample.camera", "Camera")
    private val calendar = AppTarget("sample.calendar/.Main", "sample.calendar", "Calendar")
    private val otherCamera = AppTarget("sample.other/.Main", "sample.other", "Camera")

    private class FakeVoiceInput : VoiceInput {
        override val available = true
        override var permissionGranted = true
        var starts = 0
        var cancels = 0
        var listener: RecognitionListener? = null
        var failure: RuntimeException? = null
        override fun start(listener: RecognitionListener) {
            failure?.let { throw it }
            starts++
            this.listener = listener
            listener.onReadyForSpeech(Bundle.EMPTY)
        }
        override fun cancel() { cancels++; listener = null }
    }

    private class MicrophonePermissions : ActivityResultRegistry() {
        var requests = 0
        var requestCode = 0
        override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I,
            options: ActivityOptionsCompat?) {
            assertEquals(Manifest.permission.RECORD_AUDIO, input)
            requests++
            this.requestCode = requestCode
        }
    }

    private class Screen {
        val voice = FakeVoiceInput()
        val permissions = MicrophonePermissions()
        val permissionOwner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = permissions
        }
        val loading = mutableStateOf(false)
        val catalogReady = mutableStateOf(true)
        val active = mutableStateOf(true)
        val entry = mutableIntStateOf(0)
        val launches = mutableListOf<AppTarget>()
        val searches = mutableListOf<String>()
        val automaticWebSearch = mutableStateOf(false)
        var microphoneSettingsOpens = 0
    }

    private fun render(scenario: ActivityScenario<MainActivity>, screen: Screen, appearance: Appearance = Appearance.DARK,
        automatic: Boolean = false) {
        scenario.onActivity { activity ->
            activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity.setContent {
                val settings by store.state.collectAsState()
                val scope = rememberCoroutineScope()
                val palette = if (appearance == Appearance.DARK) Palette(Color.Black, Color.White) else Palette(Color.White, Color.Black)
                CompositionLocalProvider(LocalPalette provides palette,
                    LocalActivityResultRegistryOwner provides screen.permissionOwner) {
                    Column(Modifier.fillMaxSize().background(palette.paper).systemBarsPadding()
                        .semantics {
                            contentDescription = "Apps screen"
                            stateDescription = if (screen.active.value) "Active" else "Inactive"
                        }) {
                        BackToolbar("Home", {}) { Action("Settings") {} }
                        Box(Modifier.weight(1f).contentMargins().padding(vertical = 12.dp)) {
                            AppsScreen(if (screen.catalogReady.value) listOf(camera, calendar, otherCamera) else emptyList(),
                                settings.copy(voiceWebSearchEnabled = screen.automaticWebSearch.value), screen.loading.value, screen.entry.intValue,
                                onLaunch = { screen.launches += it }, onOptions = {}, onWebSearch = { screen.searches += it },
                                onVoiceInputConsent = { scope.launch { store.update { it.copy(voiceInputConsent = true) } } },
                                onMicrophoneSettings = { screen.microphoneSettingsOpens++ },
                                initiallySearching = automatic, autoVoiceSearch = automatic, active = screen.active.value,
                                catalogReady = screen.catalogReady.value,
                                voiceInputFactory = { screen.voice })
                        }
                    }
                }
            }
        }
        if (automatic && !store.state.value.voiceInputConsent) ui.text(context.getString(R.string.voice_input_disclosure_title))
        else ui.awaitPage("Apps")
    }

    private fun withScreen(appearance: Appearance = Appearance.DARK, automatic: Boolean = false,
        consented: Boolean = true, microphoneGranted: Boolean = true,
        action: (ActivityScenario<MainActivity>, Screen) -> Unit) {
        val before = store.state.value
        try {
            assertTrue(runBlocking { store.update { it.withSetupHandled().copy(voiceInputConsent = consented) } })
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var original: Intent
                scenario.onActivity { original = Intent(it.intent) }
                try {
                    val screen = Screen()
                    screen.voice.permissionGranted = microphoneGranted
                    render(scenario, screen, appearance, automatic)
                    action(scenario, screen)
                } finally { ui.restoreScenarioForClose(scenario, original) }
            }
        } finally { assertTrue(runBlocking { store.update { before } }) }
    }

    @Test fun firstVoiceUseRequiresDisclosureBeforeMicrophonePermissionAndRemembersAcceptance() =
        withScreen(consented = false, microphoneGranted = false) { scenario, screen ->
            val title = context.getString(R.string.voice_input_disclosure_title)
            ui.click("Voice search")
            ui.text(title)
            assertEquals(0, screen.permissions.requests)
            assertEquals(0, screen.voice.starts)
            ui.click(context.getString(R.string.voice_input_not_now))
            ui.setText("Search apps or web", "cal")
            assertFalse(store.state.value.voiceInputConsent)
            ui.click("Voice search")
            ui.text(title)
            ui.click("Close")
            ui.click("Voice search")
            ui.text(title)
            ui.automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
            ui.await("Back dismisses without consent") { !ui.hasText(title) }
            assertEquals(0, screen.permissions.requests)
            assertEquals(0, screen.voice.starts)
            ui.await("The drawer regains focus after Back") {
                var focused = false
                scenario.onActivity { focused = it.window.decorView.hasWindowFocus() }
                focused
            }
            ui.click("Voice search")
            ui.click(context.getString(R.string.voice_input_continue))
            ui.await("Only saved consent requests the microphone") { screen.permissions.requests == 1 }
            assertTrue(store.state.value.voiceInputConsent)
            assertEquals(0, screen.voice.starts)
            scenario.onActivity { screen.permissions.dispatchResult(screen.permissions.requestCode, false) }
            instrumentation.waitForIdleSync()
            assertEquals(0, screen.voice.starts)
            ui.control(context.getString(R.string.voice_search_open_permissions))
            ui.click(context.getString(R.string.voice_search_keep_typing))
            ui.click("Voice search")
            ui.await("Retry requests microphone access without repeating the disclosure") { screen.permissions.requests == 2 }
            assertFalse(ui.hasText(title))
            scenario.onActivity {
                screen.voice.permissionGranted = true
                screen.permissions.dispatchResult(screen.permissions.requestCode, true)
            }
            ui.await("Permission starts one voice session") { screen.voice.starts == 1 }
            ui.click("Cancel voice search")
            scenario.recreate()
            render(scenario, screen)
            assertEquals(1, screen.voice.starts)
            ui.click("Voice search")
            ui.await("Saved consent survives recreation") { screen.voice.starts == 2 }
            assertFalse(ui.hasText(title))
            assertEquals(2, screen.permissions.requests)
            ui.click("Cancel voice search")
        }

    @Test fun swipeVoiceAlsoRequiresConsentAndLeavingTheDisclosureNeverStartsListening() {
        for (appearance in Appearance.entries) withScreen(appearance, automatic = true, consented = false) { scenario, screen ->
            val title = context.getString(R.string.voice_input_disclosure_title)
            ui.text(title)
            assertEquals(0, screen.voice.starts)
            ui.capture(scenario, "voice-input-disclosure-${appearance.name.lowercase()}", appearance)
            ui.click(context.getString(R.string.voice_input_not_now))
            ui.setText("Search apps or web", "cal")
            assertFalse(store.state.value.voiceInputConsent)
            assertEquals(0, screen.voice.starts)
            ui.click("Voice search")
            ui.text(title)
            scenario.moveToState(Lifecycle.State.CREATED)
            scenario.moveToState(Lifecycle.State.RESUMED)
            ui.await("Backgrounding closes the pending disclosure") { !ui.hasText(title) }
            assertEquals(0, screen.voice.starts)
            ui.await("The resumed window can receive input") {
                var focused = false
                scenario.onActivity { focused = it.window.decorView.hasWindowFocus() }
                focused
            }
            ui.click("Voice search")
            ui.text(title)
            ui.click(context.getString(R.string.voice_input_continue))
            ui.await("Existing microphone access still needs disclosure consent") { screen.voice.starts == 1 }
            assertEquals(0, screen.permissions.requests)
            ui.click("Cancel voice search")
            scenario.onActivity { screen.entry.intValue++ }
            ui.await("Later swipe openings reuse saved consent") { screen.voice.starts == 2 }
            ui.click("Cancel voice search")
        }
    }

    private fun result(text: String) = Bundle().apply {
        putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(text))
    }

    private fun queryIs(value: String) = generateSequence(ui.text("Search apps or web")) { it.parent }.take(6)
        .any { it.isEditable && it.text?.toString() == value }

    private fun speak(scenario: ActivityScenario<MainActivity>, screen: Screen, text: String) {
        ui.click("Voice search")
        ui.control("Cancel voice search")
        scenario.onActivity { requireNotNull(screen.voice.listener).onResults(result(text)) }
    }

    @Test fun clearSearchResetsTextAndCancelsVoice() = withScreen { scenario, screen ->
        ui.setText("Search apps or web", "cal")
        ui.click("Voice search")
        ui.control("Cancel voice search")
        val listener = requireNotNull(screen.voice.listener)
        ui.click("Clear search")
        ui.await("Clear search resets the field") { queryIs("") }
        ui.control("Voice search")
        assertNull(screen.voice.listener)
        scenario.onActivity { listener.onResults(result("Calendar")) }
        ui.await("A cancelled result leaves search empty") { queryIs("") }
        assertTrue(screen.searches.isEmpty())
        assertFalse(ui.hasText("Clear search"))
    }

    @Test fun nativeContractAndAvailabilityCanBeCheckedWithoutRecording() {
        val intent = voiceSearchIntent()
        assertEquals(RecognizerIntent.ACTION_RECOGNIZE_SPEECH, intent.action)
        assertEquals(RecognizerIntent.LANGUAGE_MODEL_FREE_FORM, intent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL))
        assertEquals(1, intent.getIntExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 0))
        assertTrue(intent.getBooleanExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false))
        assertEquals("Camera", voiceSearchText(result("  Camera  ")))
        assertNull(voiceSearchText(null))
        assertNull(voiceSearchText(result(" ")))
        val voice = AndroidVoiceInput(context)
        assertEquals(SpeechRecognizer.isRecognitionAvailable(context), voice.available)
        assertEquals(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
            voice.permissionGranted)
        instrumentation.runOnMainSync { voice.cancel() }
    }

    @Test fun nativeVoiceSearchAllowsPhoneLanguageAndEnglishWhenAndroidSupportsSwitching() {
        val dutch = voiceSearchIntent(Locale.forLanguageTag("nl-NL"))
        val english = voiceSearchIntent(Locale.UK)
        assertFalse(english.hasExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH))
        assertFalse(english.hasExtra(RecognizerIntent.EXTRA_LANGUAGE))

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val languages = listOf("nl-NL", "en-US")
            assertEquals("nl-NL", dutch.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
            assertEquals(RecognizerIntent.LANGUAGE_SWITCH_BALANCED,
                dutch.getStringExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH))
            assertEquals(languages, dutch.getStringArrayListExtra(RecognizerIntent.EXTRA_LANGUAGE_DETECTION_ALLOWED_LANGUAGES))
            assertEquals(languages, dutch.getStringArrayListExtra(RecognizerIntent.EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES))
        } else {
            assertFalse(dutch.hasExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH))
            assertFalse(dutch.hasExtra(RecognizerIntent.EXTRA_LANGUAGE))
        }
    }

    @Test fun inlineSpeechKeepsExactPartialUnmatchedAndDuplicateActions() = withScreen { scenario, screen ->
        scenario.onActivity { screen.automaticWebSearch.value = true }
        ui.setText("Search apps or web", "Camera")
        speak(scenario, screen, "  cAlEnDaR  ")
        ui.await("The unique exact app opens") { screen.launches == listOf(calendar) }
        assertTrue(screen.searches.isEmpty())
        speak(scenario, screen, "cal")
        ui.await("Partial recognition stays in the field") { queryIs("cal") }
        assertEquals(listOf(calendar), screen.launches)
        assertTrue(screen.searches.isEmpty())
        speak(scenario, screen, "weather tomorrow")
        ui.await("Unmatched speech submits a web search") { screen.searches == listOf("weather tomorrow") }
        speak(scenario, screen, "Camera")
        ui.text("Camera: ${camera.componentString}")
        ui.text("Camera: ${otherCamera.componentString}")
        assertEquals(listOf(calendar), screen.launches)
        assertEquals(listOf("weather tomorrow"), screen.searches)
        scenario.onActivity { screen.loading.value = true }
        speak(scenario, screen, "Calendar")
        ui.await("The recognized query waits for the catalog") { queryIs("Calendar") }
        ui.click("Voice search")
        ui.click("Cancel voice search")
        scenario.onActivity { screen.loading.value = false }
        instrumentation.waitForIdleSync()
        ui.automation.waitForIdle(300, 5_000)
        assertEquals("A cancelled replacement must not run the old spoken action", listOf(calendar), screen.launches)
    }

    @Test fun liveSpeechUpdatesTheFieldWithoutActingUntilTheFinalResult() = withScreen { scenario, screen ->
        ui.setText("Search apps or web", "Camera")
        ui.click("Voice search")
        ui.control("Cancel voice search")
        val listener = requireNotNull(screen.voice.listener)
        scenario.onActivity { listener.onPartialResults(result("  Cal  ")) }
        ui.await("The first live words appear") { queryIs("Cal") }
        scenario.onActivity { listener.onPartialResults(result("Calendar")) }
        ui.await("Live words update as recognition improves") { queryIs("Calendar") }
        assertTrue("An exact interim app name must not launch", screen.launches.isEmpty())
        scenario.onActivity { listener.onPartialResults(result("weather tomorrow")) }
        ui.await("An unmatched live phrase is visible") { queryIs("weather tomorrow") }
        assertTrue("Interim phrases must not search Google", screen.searches.isEmpty())
        scenario.onActivity { listener.onPartialResults(Bundle.EMPTY) }
        assertTrue(queryIs("weather tomorrow"))
        scenario.onActivity { listener.onResults(result("Calendar")) }
        ui.await("Only the final result opens the exact app") { screen.launches == listOf(calendar) }
        assertTrue(screen.searches.isEmpty())
        scenario.onActivity { screen.automaticWebSearch.value = true }
        ui.click("Voice search")
        ui.control("Cancel voice search")
        val cancelled = requireNotNull(screen.voice.listener)
        scenario.onActivity { cancelled.onPartialResults(result("weather today")) }
        ui.await("The replacement live phrase is visible") { queryIs("weather today") }
        ui.click("Cancel voice search")
        scenario.onActivity {
            cancelled.onPartialResults(result("late words"))
            cancelled.onResults(result("late search"))
        }
        assertTrue(queryIs("weather today"))
        assertEquals(listOf(calendar), screen.launches)
        assertTrue(screen.searches.isEmpty())
        ui.automation.waitForIdle(1_000, 5_000)
        assertTrue("Cancel must not dispatch a retained speech draft, even with automatic search enabled", screen.searches.isEmpty())
        ui.setText("Search apps or web", "weather today amended")
        ui.automation.waitForIdle(1_000, 5_000)
        assertTrue("Editing cancelled speech must not dispatch it", screen.searches.isEmpty())
        ui.click("Search web")
        ui.await("An explicit search can submit the cancelled draft") { screen.searches == listOf("weather today amended") }
    }

    @Test fun unmatchedSpeechWaitsForSubmissionUnlessAutomaticWebSearchWasEnabled() = withScreen { scenario, screen ->
        speak(scenario, screen, "weather tomorrow")
        ui.text("Search web")
        ui.automation.waitForIdle(1_000, 5_000)
        assertTrue(screen.searches.isEmpty())
        ui.click("Search web")
        ui.await("The visible action submits the final speech") { screen.searches == listOf("weather tomorrow") }
        scenario.onActivity { screen.automaticWebSearch.value = true }
        speak(scenario, screen, "weather next week")
        ui.await("Opted-in speech can search automatically") { screen.searches == listOf("weather tomorrow", "weather next week") }
        scenario.onActivity { screen.automaticWebSearch.value = false }
        speak(scenario, screen, "weather next month")
        ui.automation.waitForIdle(1_000, 5_000)
        assertEquals(2, screen.searches.size)
    }

    @Test fun failedCatalogKeepsSpeechInTheFieldWithoutLaunchingOrSearching() = withScreen { scenario, screen ->
        scenario.onActivity { screen.loading.value = true; screen.catalogReady.value = false }
        speak(scenario, screen, "Calendar")
        ui.await("Speech waits for the catalog") { queryIs("Calendar") }
        scenario.onActivity { screen.loading.value = false }
        instrumentation.waitForIdleSync()
        ui.automation.waitForIdle(1_000, 5_000)
        assertTrue(screen.launches.isEmpty())
        assertTrue("A failed load must not turn an app request into a web search", screen.searches.isEmpty())
        speak(scenario, screen, "weather tomorrow")
        ui.await("Unmatched speech stays editable while the catalog is unavailable") { queryIs("weather tomorrow") }
        ui.automation.waitForIdle(1_000, 5_000)
        assertTrue(screen.searches.isEmpty())
        ui.setText("Search apps or web", "cal")
        scenario.onActivity { screen.catalogReady.value = true }
        ui.text("Calendar: ${calendar.componentString}")
        assertTrue("Recovery must not dispatch the cancelled speech", screen.searches.isEmpty())
        speak(scenario, screen, "Calendar")
        ui.await("Speech can open the app after catalog recovery") { screen.launches == listOf(calendar) }
    }

    @Test fun inlineMicStatesRenderWithoutAudioInBothAppearances() {
        for (appearance in Appearance.entries) withScreen(appearance) { scenario, screen ->
            // Let a previous error-case toast finish before capturing the field.
            ui.automation.waitForIdle(4_000, 6_000)
            ui.setText("Search apps or web", "cal")
            ui.click("Voice search")
            assertEquals("Listening", AccessibilityNodeInfoCompat.wrap(ui.control("Cancel voice search")).stateDescription?.toString())
            assertEquals(1, screen.voice.starts)
            ui.capture(scenario, "inline-mic-listening-${appearance.name.lowercase()}", appearance)
            scenario.onActivity { requireNotNull(screen.voice.listener).onEndOfSpeech() }
            ui.await("The ring reports processing") {
                AccessibilityNodeInfoCompat.wrap(ui.control("Cancel voice search")).stateDescription?.toString() == "Processing speech"
            }
            ui.click("Cancel voice search")
            ui.control("Voice search")
            assertTrue(queryIs("cal"))
            assertTrue(screen.launches.isEmpty())
            assertTrue(screen.searches.isEmpty())
            ui.capture(scenario, "inline-mic-idle-${appearance.name.lowercase()}", appearance)
        }
    }

    @Test fun leavingOrBackgroundingCancelsAndLateCallbacksAreIgnored() = withScreen { scenario, screen ->
        scenario.onActivity { screen.automaticWebSearch.value = true }
        ui.setText("Search apps or web", "cal")
        ui.click("Voice search")
        val callback = requireNotNull(screen.voice.listener)
        scenario.onActivity { screen.active.value = false }
        ui.control("Voice search")
        scenario.onActivity { callback.onResults(result("Calendar")) }
        assertTrue(queryIs("cal"))
        assertTrue(screen.launches.isEmpty())
        scenario.onActivity { screen.active.value = true }
        ui.await("The active screen has recomposed") {
            AccessibilityNodeInfoCompat.wrap(ui.text("Apps screen")).stateDescription?.toString() == "Active"
        }
        ui.await("The reactivated screen accepts a new session") {
            if (screen.voice.starts < 2) ui.click("Voice search")
            screen.voice.starts == 2
        }
        ui.control("Cancel voice search")
        val stopped = requireNotNull(screen.voice.listener)
        scenario.moveToState(Lifecycle.State.CREATED)
        assertNull(screen.voice.listener)
        scenario.moveToState(Lifecycle.State.RESUMED)
        ui.await("The resumed window has focus") {
            var focused = false
            scenario.onActivity { focused = it.window.decorView.hasWindowFocus() }
            focused
        }
        scenario.onActivity { stopped.onResults(result("weather tomorrow")) }
        ui.control("Voice search")
        ui.await("The resumed input retains its query after a late callback") { queryIs("cal") }
        assertTrue(screen.searches.isEmpty())
        scenario.onActivity { screen.loading.value = true }
        speak(scenario, screen, "Calendar")
        ui.await("A final result is queued while the catalog loads") { queryIs("Calendar") }
        val cancels = screen.voice.cancels
        lateinit var dialog: android.app.Dialog
        scenario.onActivity { activity ->
            dialog = android.app.Dialog(activity).apply {
                setContentView(android.widget.TextView(activity).apply { text = "Synthetic focus overlay" })
                show()
            }
        }
        try {
            ui.await("Window focus loss cancels a queued final result") { screen.voice.cancels > cancels }
        } finally { scenario.onActivity { dialog.dismiss(); screen.loading.value = false } }
        ui.control("Voice search")
        assertTrue(screen.launches.isEmpty())
    }

    @Test fun errorsReturnToIdleWithoutDispatchingOrClearingTheQuery() = withScreen { scenario, screen ->
        ui.setText("Search apps or web", "cal")
        ui.click("Voice search")
        ui.control("Cancel voice search")
        ui.expectToast(context.getString(R.string.voice_search_no_match)) {
            scenario.onActivity { requireNotNull(screen.voice.listener).onError(SpeechRecognizer.ERROR_NO_MATCH) }
        }
        ui.control("Voice search")
        assertTrue(queryIs("cal"))
        scenario.onActivity { screen.voice.failure = SecurityException("Permission revoked fixture") }
        ui.click("Voice search")
        ui.click(context.getString(R.string.voice_search_keep_typing))
        ui.control("Voice search")
        assertTrue(queryIs("cal"))
        assertTrue(screen.launches.isEmpty())
        assertTrue(screen.searches.isEmpty())
        scenario.onActivity { screen.voice.failure = null }
        ui.click("Voice search")
        ui.click("Cancel voice search")
    }

    @Test fun deniedMicrophoneLinksToSettingsAndWaitsForAnotherVoiceTap() = withScreen(microphoneGranted = false) { scenario, screen ->
        ui.setText("Search apps or web", "cal")
        ui.click("Voice search")
        scenario.onActivity { screen.permissions.dispatchResult(screen.permissions.requestCode, false) }
        ui.click(context.getString(R.string.voice_search_open_permissions))
        assertEquals(1, screen.microphoneSettingsOpens)
        scenario.onActivity { screen.voice.permissionGranted = true }
        ui.control("Voice search")
        assertTrue(queryIs("cal"))
        assertEquals("Returning from settings never starts listening", 0, screen.voice.starts)
        ui.click("Voice search")
        ui.await("A new tap starts voice search") { screen.voice.starts == 1 }
        scenario.onActivity { requireNotNull(screen.voice.listener).onError(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) }
        ui.click(context.getString(R.string.voice_search_keep_typing))
        assertTrue(queryIs("cal"))
        assertTrue(screen.launches.isEmpty())
        assertTrue(screen.searches.isEmpty())
    }

    @Test fun automaticVoiceStartsOncePerOpeningAndDoesNotRestartAfterRecreation() = withScreen(automatic = true) { scenario, screen ->
        ui.await("Automatic opening starts one session") { screen.voice.starts == 1 }
        ui.click("Cancel voice search")
        scenario.recreate()
        render(scenario, screen, automatic = true)
        ui.control("Voice search")
        assertEquals("Recreation must not restart a consumed opening", 1, screen.voice.starts)
        scenario.onActivity { screen.entry.intValue++ }
        ui.await("A fresh opening can start a new session") { screen.voice.starts == 2 }
        ui.click("Cancel voice search")
    }
}
