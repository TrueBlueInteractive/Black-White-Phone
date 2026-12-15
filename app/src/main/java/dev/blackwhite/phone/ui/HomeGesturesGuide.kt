/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.ui

import android.animation.ValueAnimator
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.blackwhite.phone.domain.AppTarget
import dev.blackwhite.phone.domain.HomeAction
import dev.blackwhite.phone.domain.LauncherSettings
import dev.blackwhite.phone.domain.SwipeDirection
import kotlin.math.abs

private val guideDirections = listOf(SwipeDirection.UP, SwipeDirection.DOWN, SwipeDirection.LEFT, SwipeDirection.RIGHT)

internal fun homeGestureLabel(settings: LauncherSettings, apps: List<AppTarget>, direction: SwipeDirection): String =
    when (val action = settings.homeAction(direction)) {
        HomeAction.APP -> apps.firstOrNull { it.componentString == settings.swipeApps[direction] }?.label ?: "App unavailable"
        HomeAction.NONE -> "No action"
        else -> action.label
    }

@Composable
internal fun HomeGesturesGuide(settings: LauncherSettings, apps: List<AppTarget>, active: Boolean,
    busy: Boolean = false, onDismiss: () -> Unit) {
    val palette = LocalPalette.current
    val moving = active && LocalWindowInfo.current.isWindowFocused && ValueAnimator.areAnimatorsEnabled()
    val phase: State<Float> = if (moving) {
        rememberInfiniteTransition(label = "Home swipes").animateFloat(0f, 4f,
            infiniteRepeatable(tween(7_200, easing = LinearEasing)), label = "Swipe direction")
    } else remember { mutableFloatStateOf(-1f) }
    BackHandler { if (!busy) onDismiss() }
    Column(Modifier.fillMaxSize().background(palette.paper)
        .pointerInput(Unit) { detectTapGestures { } }
        .semantics { contentDescription = "Home swipe guide" }) {
        BackToolbar(onBack = { if (!busy) onDismiss() })
        Column(Modifier.weight(1f).contentMargins().align(Alignment.CenterHorizontally)
            .verticalScroll(rememberScrollState()).padding(top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Copy("Swipe on Home", Modifier.semantics { heading() }, size = 26, weight = FontWeight.Medium)
                Copy("Your shortcuts, in four directions.")
            }
            BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (LocalDensity.current.fontScale > 1.3f || maxWidth < 280.dp) {
                    Column(Modifier.fillMaxWidth()) {
                        guideDirections.forEachIndexed { index, direction ->
                            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                Canvas(Modifier.size(72.dp, 64.dp)) {
                                    drawSwipe(direction, center, 10.dp.toPx(), 27.dp.toPx(), index, phase.value, palette)
                                }
                                GestureLabel(direction, homeGestureLabel(settings, apps, direction), Modifier.weight(1f))
                            }
                        }
                    }
                } else {
                    Box(Modifier.widthIn(max = 360.dp).fillMaxWidth().aspectRatio(1f)) {
                        Canvas(Modifier.fillMaxSize()) {
                            val phone = Size(28.dp.toPx(), 48.dp.toPx())
                            val top = center - Offset(phone.width / 2, phone.height / 2)
                            drawRoundRect(palette.muted, top, phone, CornerRadius(5.dp.toPx()), style = Stroke(1.5.dp.toPx()))
                            for (line in 0..2) drawLine(palette.muted,
                                center + Offset(-7.dp.toPx(), (-6 + line * 6).dp.toPx()),
                                center + Offset((if (line == 1) 4 else 7).dp.toPx(), (-6 + line * 6).dp.toPx()),
                                1.5.dp.toPx(), StrokeCap.Round)
                            guideDirections.forEachIndexed { index, direction ->
                                drawSwipe(direction, center, 36.dp.toPx(), size.minDimension * .24f, index, phase.value, palette)
                            }
                        }
                        guideDirections.forEach { direction ->
                            val alignment = when (direction) {
                                SwipeDirection.UP -> Alignment.TopCenter
                                SwipeDirection.DOWN -> Alignment.BottomCenter
                                SwipeDirection.LEFT -> Alignment.CenterStart
                                SwipeDirection.RIGHT -> Alignment.CenterEnd
                            }
                            GestureLabel(direction, homeGestureLabel(settings, apps, direction),
                                Modifier.align(alignment).fillMaxWidth(if (direction in listOf(SwipeDirection.UP, SwipeDirection.DOWN)) .7f else .24f),
                                when (direction) {
                                    SwipeDirection.UP, SwipeDirection.DOWN -> Alignment.CenterHorizontally
                                    SwipeDirection.RIGHT -> Alignment.End
                                    SwipeDirection.LEFT -> Alignment.Start
                                })
                        }
                    }
                }
            }
            Copy("Change your swipes in Settings → Home screen.", Modifier.padding(horizontal = 8.dp), size = 14)
        }
        Box(Modifier.contentMargins().align(Alignment.CenterHorizontally).padding(bottom = 12.dp)) {
            Action("Got it", Modifier.fillMaxWidth(), selected = true, enabled = !busy, onClick = onDismiss)
        }
    }
}

@Composable
private fun GestureLabel(direction: SwipeDirection, action: String, modifier: Modifier = Modifier,
    alignment: Alignment.Horizontal = Alignment.Start) {
    Column(modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = alignment) {
        Copy(direction.label, size = 13)
        Copy(action, size = 18)
    }
}

private fun DrawScope.drawSwipe(direction: SwipeDirection, origin: Offset, inner: Float, outer: Float,
    index: Int, phase: Float, palette: Palette) {
    val vector = when (direction) {
        SwipeDirection.UP -> Offset(0f, -1f)
        SwipeDirection.DOWN -> Offset(0f, 1f)
        SwipeDirection.LEFT -> Offset(-1f, 0f)
        SwipeDirection.RIGHT -> Offset(1f, 0f)
    }
    val from = origin + vector * inner
    val to = origin + vector * outer
    val width = 1.5.dp.toPx()
    val wing = 5.dp.toPx()
    val side = Offset(-vector.y, vector.x)
    drawLine(palette.muted, from, to, width, StrokeCap.Round)
    drawLine(palette.muted, to, to - vector * wing + side * wing, width, StrokeCap.Round)
    drawLine(palette.muted, to, to - vector * wing - side * wing, width, StrokeCap.Round)
    val progress = phase - index
    if (progress in 0f..1f) {
        val travel = ((progress - .15f) / .55f).coerceIn(0f, 1f)
        val eased = 1f - (1f - travel) * (1f - travel) * (1f - travel)
        val alpha = (1f - abs(progress - .5f) * 2f).coerceIn(0f, 1f)
        val position = from + (to - from) * eased
        drawLine(palette.ink.copy(alpha = alpha), from, position, width, StrokeCap.Round)
        drawCircle(palette.ink.copy(alpha = alpha), 4.dp.toPx(), position)
    }
}
