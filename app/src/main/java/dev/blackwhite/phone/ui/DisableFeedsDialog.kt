/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.blackwhite.phone.domain.FeedReflection
import dev.blackwhite.phone.domain.FeedReflection.Mark

private val matched = SpanStyle(color = Color(0xFF76E5A0))
private val mistaken = SpanStyle(color = Color(0xFFFF8185), textDecoration = TextDecoration.Underline)

private fun AnnotatedString.highlight(marks: List<Mark>): AnnotatedString {
    val result = AnnotatedString.Builder(this)
    var start = 0
    while (start < length && start < marks.size) {
        val mark = marks[start]
        var end = start + 1
        while (end < length && end < marks.size && marks[end] == mark) end++
        if (mark != Mark.PLAIN) result.addStyle(if (mark == Mark.MATCH) matched else mistaken, start, end)
        start = end
    }
    return result.toAnnotatedString()
}

@Composable
internal fun DisableFeedsDialog(busy: Boolean, onCancel: () -> Unit, onConfirm: () -> Unit) {
    // The draft belongs to this popup only. Closing it leaves the saved switch alone.
    var draft by remember { mutableStateOf(TextFieldValue()) }
    var rejected by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val progress = remember(draft.text) { FeedReflection.progress(draft.text) }
    val palette = LocalPalette.current
    val style = TextStyle(color = palette.ink, fontSize = 16.sp, lineHeight = 23.sp)
    val panel = RoundedCornerShape(24.dp)
    val field = RoundedCornerShape(14.dp)

    Dialog(onDismissRequest = { if (!busy) onCancel() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val focus = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current
        fun moveTo(selection: TextRange) {
            draft = draft.copy(selection = selection, composition = null)
            focus.requestFocus()
            keyboard?.show()
        }
        BoxWithConstraints(Modifier.systemBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 10.dp)
            .widthIn(max = 480.dp).fillMaxWidth()) {
            val passageHeight = (maxHeight - 300.dp).coerceIn(100.dp, 250.dp)
            Column(Modifier.fillMaxWidth().background(palette.paper, panel).border(1.dp, palette.stroke, panel)
                .verticalScroll(rememberScrollState()).padding(20.dp)) {
                Copy("Turn off feed blocking?", Modifier.semantics { heading() }, size = 21, weight = FontWeight.Medium)
                Spacer(Modifier.height(12.dp))
                val caret = if (draft.selection.end == draft.text.length) progress.next
                    else FeedReflection.progress(draft.text.take(draft.selection.end)).next
                Passage(progress, caret, style.copy(color = palette.muted), Modifier.fillMaxWidth().height(passageHeight))
                Spacer(Modifier.height(12.dp))

                BasicTextField(
                    value = draft, onValueChange = { next ->
                        rejected = !FeedReflection.acceptsEdit(draft.text, next.text)
                        if (!rejected) draft = next
                    },
                    minLines = 2, maxLines = 2, enabled = !busy,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
                    textStyle = style, cursorBrush = SolidColor(palette.ink),
                    visualTransformation = remember(progress) {
                        VisualTransformation { text -> TransformedText(text.highlight(progress.typed), OffsetMapping.Identity) }
                    },
                    modifier = Modifier.fillMaxWidth().background(palette.surface, field)
                        .border(if (focused) 1.5.dp else 1.dp, if (focused) palette.ink else palette.stroke, field)
                        .focusRequester(focus).onFocusChanged { focused = it.isFocused }
                        .semantics { contentDescription = "Type the passage" }.padding(12.dp),
                    decorationBox = { input ->
                        Box {
                            if (draft.text.isEmpty()) Copy("Type the passage here", color = palette.muted)
                            input()
                        }
                    }
                )
                val canResume = !rejected && !progress.hasErrors && !progress.complete && draft.selection.end < draft.text.length
                val hint = when {
                    rejected -> "Type a few words at a time."
                    progress.hasErrors -> "Check the underlined letters."
                    progress.complete -> "Passage matches."
                    canResume -> "No mistakes so far."
                    else -> "Capitals and punctuation are optional."
                }
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Copy(hint, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, size = 14)
                    val error = progress.firstError
                    if (error != null && !rejected) Action("Find", enabled = !busy) {
                        // Select an incorrect letter, or put the cursor where a missing one belongs.
                        val end = if (progress.typed[error] == Mark.ERROR) error + 1 else error
                        moveTo(TextRange(error, end))
                    } else if (canResume) Action("Resume", enabled = !busy) {
                        moveTo(TextRange(draft.text.length))
                    }
                }
                Action("Turn off blocking", Modifier.fillMaxWidth(), selected = true,
                    enabled = !busy && progress.complete, onClick = onConfirm)
                Action("Keep blocking", Modifier.fillMaxWidth(), enabled = !busy, onClick = onCancel)
            }
        }
    }
}

@Composable
private fun Passage(progress: FeedReflection.Progress, caret: Int, style: TextStyle, modifier: Modifier) {
    val scroll = rememberScrollState()
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val text = remember(progress) { AnnotatedString(FeedReflection.passage).highlight(progress.reference) }
    val paper = LocalPalette.current.paper
    BasicText(text, modifier.drawWithContent {
        drawContent()
        val fade = 22.dp.toPx().coerceAtMost(size.height / 4)
        if (scroll.canScrollBackward) drawRect(Brush.verticalGradient(listOf(paper, Color.Transparent), endY = fade))
        if (scroll.canScrollForward) drawRect(Brush.verticalGradient(listOf(Color.Transparent, paper), startY = size.height - fade))
    }.verticalScroll(scroll), style = style, onTextLayout = { layout = it })
    // Follow edits without moving the passage when someone scrolls ahead to read.
    LaunchedEffect(caret, layout?.size, scroll.viewportSize) {
        val result = layout ?: return@LaunchedEffect
        val y = result.getCursorRect(caret).center.y
        scroll.scrollTo((y - scroll.viewportSize * .4f).toInt().coerceAtLeast(0))
    }
}
