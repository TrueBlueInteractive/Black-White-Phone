/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat

data class Palette(val paper: Color, val ink: Color) {
    val surface get() = ink.copy(alpha = .07f).compositeOver(paper)
    val muted get() = ink.copy(alpha = .7f).compositeOver(paper)
    val stroke get() = ink.copy(alpha = .18f).compositeOver(paper)
}
val LocalPalette = staticCompositionLocalOf { Palette(Color.Black, Color.White) }

fun Modifier.contentMargins(): Modifier = widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = 24.dp)

@Composable
fun Copy(text: String, modifier: Modifier = Modifier, size: Int = 16, weight: FontWeight = FontWeight.Normal,
    color: Color = if (size <= 14) LocalPalette.current.muted else LocalPalette.current.ink) {
    BasicText(text, modifier, style = TextStyle(color = color, fontSize = size.sp,
        lineHeight = (size * if (size >= 24) 1.2 else 1.4).sp,
        letterSpacing = (if (size >= 24) size * -.015 else 0.0).sp,
        fontFamily = FontFamily.SansSerif, fontWeight = weight))
}

@Composable
fun Action(text: String, modifier: Modifier = Modifier, selected: Boolean = false, enabled: Boolean = true, isSelection: Boolean = false,
    symbol: UiSymbol? = null, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var focused by remember { mutableStateOf(false) }
    val inverted = enabled && selected
    val iconOnly = symbol == UiSymbol.BACK || symbol == UiSymbol.CLOSE || symbol == UiSymbol.MICROPHONE
    val transparentIcon = symbol == UiSymbol.MICROPHONE || symbol == UiSymbol.CLOSE
    Box(modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
        .background(when {
            inverted -> palette.ink
            pressed || focused -> if (transparentIcon) palette.stroke else palette.surface
            transparentIcon -> Color.Transparent
            else -> palette.paper
        }, RoundedCornerShape(24.dp))
        .then(if (focused) Modifier.border(2.dp, palette.ink, RoundedCornerShape(24.dp)) else Modifier)
        .onFocusChanged { focused = it.isFocused }
        .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
        .semantics {
            if (!enabled) stateDescription = "Unavailable"
            if (isSelection) this.selected = selected
            if (iconOnly) contentDescription = text
        }
        .padding(horizontal = if (symbol == UiSymbol.BACK) 14.dp else 16.dp,
            vertical = if (symbol == UiSymbol.BACK) 14.dp else 8.dp), contentAlignment = Alignment.Center) {
        CompositionLocalProvider(LocalPalette provides if (inverted) Palette(palette.ink, palette.paper) else palette) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (symbol != null) UiIcon(symbol, size = 20.dp)
                if (!iconOnly) Copy(text, size = 15, weight = FontWeight.Medium,
                    color = LocalPalette.current.ink.copy(alpha = if (enabled) 1f else .45f))
            }
        }
    }
}

@Composable
fun SwitchRow(label: String, checked: Boolean, description: String? = null, enabled: Boolean = true,
    onRequestAccess: (() -> Unit)? = null, onChange: (Boolean) -> Unit) {
    val p = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    var focused by remember { mutableStateOf(false) }
    val position = if (checked) 1f else 0f
    Row(Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp)
        .onFocusChanged { focused = it.isFocused }
        .then(if (focused) Modifier.border(1.dp, p.ink) else Modifier)
        .then(if (!enabled && onRequestAccess != null) Modifier.clickable(interactionSource = interaction, indication = null,
            role = Role.Button, onClickLabel = "Allow access", onClick = onRequestAccess).semantics { stateDescription = "Access required" }
            else Modifier.toggleable(checked, interactionSource = interaction, indication = null, enabled = enabled, role = Role.Switch, onValueChange = onChange))
        .alpha(if (enabled) 1f else .45f)
        .padding(8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Copy(label, size = 18)
            if (description != null) Copy(description, size = 13)
        }
        Canvas(Modifier.size(44.dp, 26.dp)) {
            val stroke = 1.5.dp.toPx()
            drawRoundRect(if (checked) p.ink else p.surface, cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2))
            if (!checked) drawRoundRect(p.muted, cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2),
                style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
            val radius = 9.dp.toPx()
            val inset = 4.dp.toPx() + radius
            drawCircle(if (checked) p.paper else p.ink, radius, Offset(inset + (size.width - 2 * inset) * position, size.height / 2))
        }
    }
}

@Composable
fun Disclosure(label: String, expanded: Boolean, onToggle: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var focused by remember { mutableStateOf(false) }
    val ink = p.ink
    val angle = if (expanded) 90f else 0f
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp)
            .onFocusChanged { focused = it.isFocused }
            .then(if (focused) Modifier.border(1.dp, p.ink) else Modifier)
            .background(if (pressed || focused) p.surface else p.paper, RoundedCornerShape(12.dp))
            .clickable(interactionSource = interaction, indication = null, role = Role.Button,
                onClickLabel = if (expanded) "Collapse $label" else "Expand $label", onClick = onToggle)
            .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
            .padding(8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Copy(label, Modifier.weight(1f), size = 18, color = ink)
            Canvas(Modifier.size(16.dp)) {
                rotate(angle) {
                    val stroke = 1.5.dp.toPx()
                    drawLine(ink, Offset(size.width * .3f, size.height * .15f), Offset(size.width * .7f, size.height * .5f), stroke)
                    drawLine(ink, Offset(size.width * .7f, size.height * .5f), Offset(size.width * .3f, size.height * .85f), stroke)
                }
            }
        }
        if (expanded) Column(Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
fun Field(label: String, value: String, onValueChange: (String) -> Unit, numeric: Boolean = false, hint: String = "",
    inputModifier: Modifier = Modifier, showLabel: Boolean = true, onSearch: (() -> Unit)? = null,
    onVoice: (() -> Unit)? = null, voiceActive: Boolean = false, processingSpeech: Boolean = false,
    clearable: Boolean = false) {
    val p = LocalPalette.current
    val showClear = clearable && value.isNotEmpty()
    val hasActions = showClear || onVoice != null
    var focused by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    LaunchedEffect(value) {
        if (editing.text != value) editing = TextFieldValue(value, TextRange(editing.selection.end.coerceIn(0, value.length)))
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showLabel) Copy(label, Modifier.padding(horizontal = 8.dp), size = 13)
        CompositionLocalProvider(LocalTextSelectionColors provides TextSelectionColors(handleColor = p.ink, backgroundColor = p.ink)) {
        Row(Modifier.fillMaxWidth().background(p.surface, RoundedCornerShape(16.dp))
            .then(if (focused) Modifier.border(1.5.dp, p.ink, RoundedCornerShape(16.dp)) else Modifier)
            .padding(end = if (hasActions) 4.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(value = editing, onValueChange = { editing = it; onValueChange(it.text) }, singleLine = true,
                textStyle = TextStyle(color = p.ink, fontFamily = FontFamily.SansSerif, fontSize = 18.sp),
                keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text,
                    imeAction = if (onSearch != null) ImeAction.Search else ImeAction.Default),
                keyboardActions = KeyboardActions(onSearch = { onSearch?.invoke() }),
                cursorBrush = SolidColor(p.ink),
                visualTransformation = VisualTransformation { text ->
                    val styled = AnnotatedString.Builder(text)
                    val selection = editing.selection
                    if (focused && !selection.collapsed) styled.addStyle(SpanStyle(color = p.paper), selection.min.coerceAtMost(text.length), selection.max.coerceAtMost(text.length))
                    TransformedText(styled.toAnnotatedString(), OffsetMapping.Identity)
                },
                modifier = inputModifier.weight(1f).onFocusChanged { focused = it.isFocused }
                    .semantics { contentDescription = label }
                    .padding(start = 16.dp, end = if (hasActions) 8.dp else 16.dp, top = 16.dp, bottom = 16.dp),
                decorationBox = { inner -> Box {
                    if (value.isEmpty() && hint.isNotEmpty()) Copy(hint, size = 18, color = p.muted)
                    inner()
                } })
            if (showClear) Action("Clear search", Modifier.size(48.dp), symbol = UiSymbol.CLOSE) {
                editing = TextFieldValue("")
                onValueChange("")
            }
            onVoice?.let { VoiceSearchAction(voiceActive, processingSpeech, it) }
        }
        }
    }
}

@Composable
private fun VoiceSearchAction(active: Boolean, processing: Boolean, onClick: () -> Unit) {
    val ink = LocalPalette.current.ink
    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
        if (active) {
            val pulse by rememberInfiniteTransition(label = "Voice search")
                .animateFloat(.65f, 1f, infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "Listening")
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(ink.copy(alpha = if (processing) .65f else pulse * .65f),
                    radius = (if (processing) 20f else 17f + pulse * 4f).dp.toPx(), style = Stroke(1.5.dp.toPx()))
            }
        }
        Action(if (active) "Cancel voice search" else "Voice search", Modifier.size(48.dp).semantics {
            if (active) stateDescription = if (processing) "Processing speech" else "Listening"
        }, symbol = UiSymbol.MICROPHONE, onClick = onClick)
    }
}

@Composable
fun Page(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 20.dp), content = content)
}

@Composable
fun BackToolbar(label: String = "Back", onBack: () -> Unit, title: String? = null,
    actions: (@Composable RowScope.() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Action(label, Modifier.size(48.dp), symbol = UiSymbol.BACK, onClick = onBack)
        if (title == null) Spacer(Modifier.weight(1f))
        else Copy(title, Modifier.weight(1f).padding(vertical = 8.dp).semantics { heading() }, size = 22, weight = FontWeight.Medium)
        actions?.invoke(this)
    }
}

@Composable
fun Sheet(title: String, onDismiss: () -> Unit, actions: (@Composable () -> Unit)? = null, scrollable: Boolean = true,
    content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    BackHandler(onBack = onDismiss)
    Column(Modifier.fillMaxSize().background(p.paper).pointerInput(Unit) { detectTapGestures { } }.padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BackToolbar(onBack = onDismiss, title = title)
        Column(Modifier.weight(1f).contentMargins().align(Alignment.CenterHorizontally)
            .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier), content = content)
        actions?.let {
            Box(Modifier.contentMargins().align(Alignment.CenterHorizontally)) { it() }
        }
    }
}

@Composable
fun ContextSheet(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    val dismiss = rememberUpdatedState(onDismiss)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { window ->
                window.setDimAmount(.4f)
                window.setWindowAnimations(0)
                @Suppress("DEPRECATION")
                window.statusBarColor = p.paper.toArgb()
                @Suppress("DEPRECATION")
                window.navigationBarColor = p.paper.toArgb()
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = p.paper == Color.White
                    isAppearanceLightNavigationBars = p.paper == Color.White
                }
            }
        }
        Box(Modifier.fillMaxSize().systemBarsPadding().pointerInput(title) {
            detectBackSwipe { dismiss.value() }
        }, contentAlignment = Alignment.BottomCenter) {
            Box(Modifier.matchParentSize().clickable(
                interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss))
            Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().heightIn(max = 640.dp)
                .background(p.paper, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .padding(24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Copy(title, Modifier.weight(1f).semantics { heading() }, size = 22, weight = FontWeight.Medium)
                    Action("Close", symbol = UiSymbol.CLOSE, onClick = onDismiss)
                }
                content()
            }
        }
    }
}

fun duration(millis: Long): String {
    val minutes = (millis.coerceAtLeast(0) / 60_000)
    return when {
        millis > 0 && minutes == 0L -> "<1 min"
        minutes < 60 -> "$minutes min"
        minutes % 60 == 0L -> "${minutes / 60} hr"
        else -> "${minutes / 60} hr ${minutes % 60} min"
    }
}
