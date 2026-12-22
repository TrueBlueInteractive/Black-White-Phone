/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class UiSymbol { BACK, CHEVRON, UP, DOWN, CLOSE, MICROPHONE, PLAY }

@Composable
fun UiIcon(symbol: UiSymbol, modifier: Modifier = Modifier, size: Dp = 24.dp) {
    val ink = LocalPalette.current.ink
    Canvas(modifier.size(size)) {
        withTransform({ scale(this@Canvas.size.width / 24f, this@Canvas.size.height / 24f, Offset.Zero) }) {
            val stroke = Stroke(1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
                drawLine(ink, Offset(x1, y1), Offset(x2, y2), stroke.width, StrokeCap.Round)
            fun path(points: List<Offset>) {
                drawPath(Path().apply {
                    moveTo(points.first().x, points.first().y)
                    points.drop(1).forEach { lineTo(it.x, it.y) }
                }, ink, style = stroke)
            }
            when (symbol) {
                UiSymbol.BACK -> {
                    path(listOf(Offset(10f, 5f), Offset(3f, 12f), Offset(10f, 19f)))
                    line(3f, 12f, 21f, 12f)
                }
                UiSymbol.CHEVRON -> path(listOf(Offset(9f, 5f), Offset(16f, 12f), Offset(9f, 19f)))
                UiSymbol.PLAY -> {
                    drawCircle(ink, 10f, Offset(12f, 12f), style = stroke)
                    drawPath(Path().apply {
                        moveTo(10f, 7.5f)
                        lineTo(17f, 12f)
                        lineTo(10f, 16.5f)
                        close()
                    }, ink)
                }
                UiSymbol.UP -> path(listOf(Offset(5f, 15f), Offset(12f, 8f), Offset(19f, 15f)))
                UiSymbol.DOWN -> path(listOf(Offset(5f, 9f), Offset(12f, 16f), Offset(19f, 9f)))
                UiSymbol.CLOSE -> { line(5f, 5f, 19f, 19f); line(19f, 5f, 5f, 19f) }
                UiSymbol.MICROPHONE -> {
                    drawRoundRect(ink, Offset(9f, 3f), androidx.compose.ui.geometry.Size(6f, 11f),
                        androidx.compose.ui.geometry.CornerRadius(3f), style = stroke)
                    drawArc(ink, 0f, 180f, false, Offset(6f, 10f), androidx.compose.ui.geometry.Size(12f, 8f), style = stroke)
                    line(6f, 10f, 6f, 14f); line(18f, 10f, 18f, 14f)
                    line(12f, 18f, 12f, 21f); line(9f, 21f, 15f, 21f)
                }
            }
        }
    }
}

@Composable
fun SectionCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth(), content = content)
}
