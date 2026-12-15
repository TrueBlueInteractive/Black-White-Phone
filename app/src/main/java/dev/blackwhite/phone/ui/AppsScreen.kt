/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.ui

import android.Manifest
import android.content.Context
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.SpeechRecognizer
import android.view.ViewTreeObserver
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.blackwhite.phone.R
import dev.blackwhite.phone.platform.voiceSearchText
import dev.blackwhite.phone.platform.AndroidVoiceInput
import dev.blackwhite.phone.platform.VoiceInput
import dev.blackwhite.phone.domain.*
import kotlinx.coroutines.flow.first

@Composable
fun AppsScreen(apps: List<AppTarget>, settings: LauncherSettings, loading: Boolean, resetKey: Int,
    onLaunch: (AppTarget) -> Unit, onOptions: (AppTarget) -> Unit, onWebSearch: (String) -> Unit,
    onVoiceInputConsent: () -> Unit, onMicrophoneSettings: () -> Unit,
    initiallySearching: Boolean = false, autoVoiceSearch: Boolean = false, active: Boolean = true,
    catalogReady: Boolean = true,
    usageMillis: Map<String, Long> = emptyMap(),
    onVoiceWebSearchSettings: (() -> Unit)? = null,
    onHiddenApps: (() -> Unit)? = null,
    voiceInputFactory: (Context) -> VoiceInput = ::AndroidVoiceInput) {
    var query by rememberSaveable(resetKey) { mutableStateOf("") }
    var speechDraft by rememberSaveable(resetKey) { mutableStateOf(false) }
    var searchRequested by rememberSaveable(resetKey) { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val voice = remember(context, voiceInputFactory) { voiceInputFactory(context) }
    val currentActive by rememberUpdatedState(active)
    val shown = remember(apps, settings.hiddenApps) { visibleApps(apps, settings.hiddenApps) }
    var windowFocused by remember { mutableStateOf(view.hasWindowFocus()) }
    DisposableEffect(view) {
        val listener = ViewTreeObserver.OnWindowFocusChangeListener { windowFocused = it }
        view.viewTreeObserver.addOnWindowFocusChangeListener(listener)
        onDispose { view.viewTreeObserver.takeIf { it.isAlive }?.removeOnWindowFocusChangeListener(listener) }
    }
    var spokenQuery by remember(resetKey) { mutableStateOf<String?>(null) }
    var voiceInFlight by remember { mutableStateOf(false) }
    var processingSpeech by remember { mutableStateOf(false) }
    var voiceGeneration by remember { mutableIntStateOf(0) }
    var permissionRequested by remember { mutableStateOf(false) }
    var permissionReady by remember { mutableStateOf(false) }
    var voiceStartPending by remember { mutableStateOf(false) }
    var voiceDisclosure by remember { mutableStateOf(false) }
    var microphoneRecovery by remember { mutableStateOf(false) }
    var keyboardPending by remember { mutableStateOf(false) }
    fun stopVoice() {
        voiceGeneration++
        voiceInFlight = false
        processingSpeech = false
        voice.cancel()
    }
    fun cancelVoice() {
        permissionRequested = false
        permissionReady = false
        voiceStartPending = false
        voiceDisclosure = false
        microphoneRecovery = false
        keyboardPending = false
        spokenQuery = null
        stopVoice()
    }
    fun notice(message: Int) = Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    fun recoverMicrophone() {
        cancelVoice()
        focusManager.clearFocus()
        keyboard?.hide()
        microphoneRecovery = true
    }
    val microphonePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (permissionRequested) {
            permissionRequested = false
            permissionReady = granted && currentActive
            if (!granted && currentActive) recoverMicrophone()
        }
    }
    fun recognize(): Boolean {
        if (!settings.voiceInputConsent || !currentActive || !view.hasWindowFocus() || voiceInFlight) return false
        spokenQuery = null
        speechDraft = true
        voiceInFlight = true
        processingSpeech = false
        val generation = ++voiceGeneration
        val listener = object : RecognitionListener {
            fun current() = voiceGeneration == generation && voiceInFlight && currentActive && view.hasWindowFocus()
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onPartialResults(partialResults: Bundle?) {
                if (current()) voiceSearchText(partialResults)?.let { query = it }
            }
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
            override fun onEndOfSpeech() { if (current()) processingSpeech = true }
            override fun onResults(results: Bundle?) {
                if (!current()) return
                val text = voiceSearchText(results)
                stopVoice()
                if (text == null) notice(R.string.voice_search_no_match)
                else { query = text; spokenQuery = text }
            }
            override fun onError(error: Int) {
                if (!current()) return
                if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) recoverMicrophone()
                else {
                    stopVoice()
                    notice(when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> R.string.voice_search_no_match
                        else -> R.string.voice_search_failed
                    })
                }
            }
        }
        return try {
            keyboard?.hide()
            voice.start(listener)
            true
        } catch (_: SecurityException) {
            recoverMicrophone(); true
        } catch (_: RuntimeException) {
            stopVoice(); notice(R.string.voice_search_unavailable); false
        }
    }
    val cancelCurrentVoice by rememberUpdatedState(::cancelVoice)
    DisposableEffect(voice, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) cancelCurrentVoice()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); cancelCurrentVoice() }
    }
    LaunchedEffect(spokenQuery, active, windowFocused, loading, catalogReady, voiceInFlight) {
        if (!active) spokenQuery = null
        val spoken = spokenQuery ?: return@LaunchedEffect
        if (!windowFocused || loading || !catalogReady || voiceInFlight) return@LaunchedEffect
        spokenQuery = null
        val matches = searchApps(shown, spoken)
        val exact = matches.filter { it.label.equals(spoken, ignoreCase = true) }.singleOrNull()
        if (exact != null) onLaunch(exact)
        else if (matches.isEmpty() && settings.voiceWebSearchEnabled) onWebSearch(spoken)
    }
    fun startVoice(): Boolean {
        if (!active || voiceInFlight || !view.hasWindowFocus()) return false
        if (!voice.available) { notice(R.string.voice_search_unavailable); return false }
        if (!settings.voiceInputConsent) {
            focusManager.clearFocus()
            keyboard?.hide()
            voiceDisclosure = true
            return true
        }
        if (permissionRequested) return true
        if (!voice.permissionGranted) {
            permissionRequested = true
            keyboard?.hide()
            microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
            return true
        }
        return recognize()
    }
    LaunchedEffect(settings.voiceInputConsent, voiceDisclosure) {
        if (settings.voiceInputConsent && voiceDisclosure) {
            voiceDisclosure = false
            voiceStartPending = true
        }
    }
    LaunchedEffect(active, windowFocused, permissionReady, voiceStartPending, keyboardPending, resetKey) {
        if (!active) cancelVoice()
        else if (!windowFocused && (voiceInFlight || spokenQuery != null)) cancelVoice()
        else if (windowFocused && permissionReady) {
            permissionReady = false
            recognize()
        } else if (windowFocused && voiceStartPending) {
            voiceStartPending = false
            startVoice()
        } else if (windowFocused && keyboardPending) {
            keyboardPending = false
            if (focus.requestFocus(FocusDirection.Enter)) keyboard?.show()
        }
    }
    val list = rememberLazyListState()
    LaunchedEffect(initiallySearching, resetKey, active) {
        if (initiallySearching && active && !searchRequested) {
            list.scrollToItem(0)
            snapshotFlow { list.layoutInfo.visibleItemsInfo.any { it.key == "search" } }.first { it }
            searchRequested = true
            if (!autoVoiceSearch || !startVoice()) {
                if (focus.requestFocus(FocusDirection.Enter)) keyboard?.show()
            }
        }
    }
    AppSearchList(shown, query, {
        cancelVoice()
        query = it
        if (it.isBlank()) speechDraft = false
    }, Modifier.fillMaxSize(), listState = list,
        searchInputModifier = Modifier.focusRequester(focus), usageMillis = usageMillis, loading = loading,
        onWebSearch = { cancelVoice(); onWebSearch(it) }, onVoiceSearch = { if (voiceInFlight) cancelVoice() else startVoice() },
        voiceActive = voiceInFlight, processingSpeech = processingSpeech,
        beforeResults = {
            if (speechDraft && query.isNotBlank() && !voiceInFlight && catalogReady && !loading &&
                searchApps(shown, query).isEmpty() && !settings.voiceWebSearchEnabled && onVoiceWebSearchSettings != null) {
                item(key = "voice-web-choice") {
                    TextRow("Automatic voice web search", "Off") { cancelVoice(); onVoiceWebSearchSettings() }
                }
            }
        },
        afterResults = {
            // Hidden apps are in no list, so the way back to them ends this one.
            if (settings.hiddenApps.isNotEmpty() && onHiddenApps != null) item(key = "hidden-apps") {
                TextRow("Hidden apps", "${settings.hiddenApps.size} hidden") { cancelVoice(); onHiddenApps() }
            }
        }) { target ->
        AppSearchRow(target, onLongClick = { onOptions(target) }) { onLaunch(target) }
    }
    if (voiceDisclosure) {
        val dismiss = { cancelVoice(); keyboardPending = true }
        ContextSheet(stringResource(R.string.voice_input_disclosure_title), dismiss) {
            Copy(stringResource(R.string.voice_input_disclosure))
            Action(stringResource(R.string.voice_input_continue), Modifier.fillMaxWidth(), selected = true,
                onClick = onVoiceInputConsent)
            Action(stringResource(R.string.voice_input_not_now), Modifier.fillMaxWidth(), onClick = dismiss)
        }
    }
    if (microphoneRecovery) {
        val dismiss = { cancelVoice(); keyboardPending = true }
        ContextSheet(stringResource(R.string.voice_search_permission_title), dismiss) {
            Copy(stringResource(R.string.voice_search_permission))
            Action(stringResource(R.string.voice_search_open_permissions), Modifier.fillMaxWidth(), selected = true) {
                cancelVoice()
                onMicrophoneSettings()
            }
            Action(stringResource(R.string.voice_search_keep_typing), Modifier.fillMaxWidth(), onClick = dismiss)
        }
    }
}
