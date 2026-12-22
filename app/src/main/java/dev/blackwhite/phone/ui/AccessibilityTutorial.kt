/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.ui

import android.media.AudioManager
import android.view.View
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.blackwhite.phone.R

/** Watching the example never runs the permission screen's consent or skip action. */
@Composable
internal fun AccessibilityTutorial(enabled: Boolean = true) {
    var open by rememberSaveable { mutableStateOf(false) }
    TextRow("Watch setup tutorial", "Samsung example · 8 sec", enabled = enabled, symbol = UiSymbol.PLAY) { open = true }
    if (open) {
        Dialog(onDismissRequest = { open = false }, properties = DialogProperties(
            usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            TutorialPlayer { open = false }
        }
    }
}

private enum class Playback { PLAYING, PAUSED, FINISHED, FAILED }

@Composable
private fun TutorialPlayer(onDismiss: () -> Unit) {
    var playback by rememberSaveable { mutableStateOf(Playback.PLAYING) }
    var position by rememberSaveable { mutableIntStateOf(0) }
    var video by remember { mutableStateOf<VideoView?>(null) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    fun pause() {
        video?.let {
            it.pause()
            position = it.currentPosition.coerceAtLeast(0)
        }
        playback = Playback.PAUSED
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE && playback == Playback.PLAYING) pause()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    @Composable fun clip(modifier: Modifier) {
        Box(modifier, contentAlignment = Alignment.Center) {
            if (playback == Playback.FAILED) {
                Copy("Video unavailable. Follow the written steps instead.", Modifier.padding(8.dp))
            } else AndroidView(
                modifier = Modifier.aspectRatio(720f / 1376f),
                factory = { context ->
                    VideoView(context).apply {
                        video = this
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        setAudioFocusRequest(AudioManager.AUDIOFOCUS_NONE)
                        setOnPreparedListener { player ->
                            when (playback) {
                                Playback.PLAYING -> start()
                                Playback.PAUSED -> seekTo(position)
                                Playback.FINISHED -> seekTo((player.duration - 1).coerceAtLeast(0))
                                Playback.FAILED -> Unit
                            }
                        }
                        setOnCompletionListener { playback = Playback.FINISHED }
                        setOnErrorListener { _, _, _ -> playback = Playback.FAILED; true }
                        setVideoURI("android.resource://${context.packageName}/${R.raw.accessibility_tutorial}".toUri())
                    }
                },
                onRelease = { it.stopPlayback() }
            )
        }
    }

    @Composable fun steps(modifier: Modifier) {
        Column(modifier.verticalScroll(rememberScrollState()).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Copy("1. In Accessibility, open Installed apps if shown.", size = 14)
            Copy("2. Select Black&White Phone™ focus controls and turn on the main switch.", size = 14)
            Copy("3. Read Android’s request. Tap Allow if you agree.", size = 14)
        }
    }

    Column(Modifier.fillMaxSize().background(LocalPalette.current.paper).systemBarsPadding()
        .pointerInput(Unit) { detectBackSwipe(onDismiss) }.padding(bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        BackToolbar(onBack = onDismiss, title = "Samsung example")
        BoxWithConstraints(Modifier.weight(1f).contentMargins().padding(vertical = 8.dp)) {
            if (maxWidth > maxHeight) {
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    clip(Modifier.weight(1f).fillMaxHeight())
                    steps(Modifier.weight(1.4f))
                }
            } else {
                val stepsHeight = maxHeight * .35f
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    clip(Modifier.weight(1f).fillMaxWidth())
                    steps(Modifier.fillMaxWidth().heightIn(max = stepsHeight))
                }
            }
        }
        Row(Modifier.contentMargins(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            when (playback) {
                Playback.PLAYING -> Action("Pause", Modifier.weight(1f), onClick = ::pause)
                Playback.PAUSED, Playback.FINISHED -> {
                    val replay = playback == Playback.FINISHED
                    Action(if (replay) "Replay" else "Play", Modifier.weight(1f)) {
                        if (replay) video?.seekTo(0)
                        video?.start()
                        playback = Playback.PLAYING
                    }
                }
                Playback.FAILED -> Unit
            }
            Action("Done", Modifier.weight(1f), selected = true, onClick = onDismiss)
        }
    }
}
