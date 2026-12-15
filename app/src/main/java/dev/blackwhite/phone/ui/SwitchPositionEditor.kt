/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt

@Composable
internal fun SwitchPositionEditor(initialRight: Boolean, initialHeight: Float,
    onSave: (Boolean, Float) -> Unit, onDismiss: () -> Unit) {
    var right by rememberSaveable { mutableStateOf(initialRight) }
    var height by rememberSaveable { mutableFloatStateOf(initialHeight) }
    val density = LocalDensity.current
    BackHandler(onBack = onDismiss)
    BoxWithConstraints(Modifier.fillMaxSize().background(LocalPalette.current.paper)) {
        val travel = (constraints.maxHeight - with(density) { 56.dp.roundToPx() }).coerceAtLeast(0).toFloat()
        val edge = (constraints.maxWidth - with(density) { 48.dp.roundToPx() }).coerceAtLeast(0)
        Column(Modifier.fillMaxSize().zIndex(1f)) {
            BackToolbar(onBack = onDismiss) { Action("Save") { onSave(right, height) } }
            // Leave the draggable edge target clear at every saved height.
            Column(Modifier.weight(1f).widthIn(max = 600.dp).fillMaxWidth().align(Alignment.CenterHorizontally)
                .padding(start = 56.dp, end = 56.dp, top = 12.dp, bottom = 20.dp).verticalScroll(rememberScrollState())) {
                Copy("Drag the switch to line up with your volume buttons.", Modifier.padding(8.dp))
                FlowRow(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Action("Left", selected = !right, isSelection = true) { right = false }
                    Action("Right", selected = right, isSelection = true) { right = true }
                }
                FlowRow(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Action("Higher", enabled = height > 0f) { height = (height - .02f).coerceAtLeast(0f) }
                    Action("Lower", enabled = height < 1f) { height = (height + .02f).coerceAtMost(1f) }
                }
            }
        }
        Box(Modifier.align(AbsoluteAlignment.TopLeft).absoluteOffset {
            IntOffset(if (right) edge else 0, (travel * height).roundToInt())
        }.clearAndSetSemantics {
            contentDescription = "Switch position"
            progressBarRangeInfo = ProgressBarRangeInfo(height, 0f..1f)
            setProgress { requested ->
                if (requested.isFinite()) { height = requested.coerceIn(0f, 1f); true } else false
            }
            customActions = listOf(
                CustomAccessibilityAction("Move higher") { height = (height - .02f).coerceAtLeast(0f); true },
                CustomAccessibilityAction("Move lower") { height = (height + .02f).coerceAtMost(1f); true },
            )
        }.pointerInput(travel) {
            detectVerticalDragGestures { change, amount ->
                change.consume()
                if (travel > 0f) height = (height + amount / travel).coerceIn(0f, 1f)
            }
        }) {
            HomeDoNotDisturbSwitch(true, false, {}, {})
        }
    }
}
