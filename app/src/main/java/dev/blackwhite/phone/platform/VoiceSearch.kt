/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.platform

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import java.util.Locale

interface VoiceInput {
    val available: Boolean
    val permissionGranted: Boolean
    fun start(listener: RecognitionListener)
    fun cancel()
}

class AndroidVoiceInput(context: Context) : VoiceInput {
    private val context = context.applicationContext
    private var recognizer: SpeechRecognizer? = null
    override val available get() = SpeechRecognizer.isRecognitionAvailable(context)
    override val permissionGranted get() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    override fun start(listener: RecognitionListener) {
        cancel()
        val session = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = session
        session.setRecognitionListener(listener)
        session.startListening(voiceSearchIntent())
    }

    override fun cancel() {
        val session = recognizer ?: return
        recognizer = null
        try { session.cancel() } finally { session.destroy() }
    }
}

internal fun voiceSearchIntent(phoneLocale: Locale = Resources.getSystem().configuration.locales[0]): Intent {
    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && phoneLocale.language != Locale.ENGLISH.language) {
        val phoneLanguage = phoneLocale.toLanguageTag()
        val languages = arrayListOf(phoneLanguage, Locale.US.toLanguageTag())
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, phoneLanguage)
        intent.putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH, RecognizerIntent.LANGUAGE_SWITCH_BALANCED)
        intent.putStringArrayListExtra(RecognizerIntent.EXTRA_LANGUAGE_DETECTION_ALLOWED_LANGUAGES, languages)
        intent.putStringArrayListExtra(RecognizerIntent.EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES, languages)
    }
    return intent
}

internal fun voiceSearchText(results: Bundle?): String? = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
    ?.firstOrNull { it.isNotBlank() }?.trim()
