/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import dev.blackwhite.phone.domain.*
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun HomeScreen(
    apps: List<AppTarget>, settings: LauncherSettings, active: Boolean, catalogReady: Boolean,
    onLaunch: (AppTarget) -> Unit, onApps: () -> Unit, onHomeAction: (SwipeDirection) -> Unit,
    onFavorites: () -> Unit = onApps, isLoading: Boolean = false,
    doNotDisturbEnabled: Boolean? = null, doNotDisturbBusy: Boolean = false,
    onDoNotDisturbChange: (Boolean) -> Unit = {}, onDoNotDisturbSettings: () -> Unit = onApps,
    doNotDisturbAccessGranted: Boolean = true, onDoNotDisturbAccess: () -> Unit = {},
    onAlarms: () -> Unit = {},
    onAppOptions: (AppTarget) -> Unit = {}, onSearchDrag: (Float) -> Unit = {},
) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val clock by produceState(initialValue = Date(), active) {
        while (active && isActive) {
            value = Date()
            delay(60_000L - System.currentTimeMillis() % 60_000L)
        }
    }
    var savedFavorites by rememberSaveable(stateSaver = HomeFavoritesSaver) {
        mutableStateOf<List<AppTarget>?>(null)
    }
    val favorites = remember(apps, settings.favoriteComponents, settings.hiddenApps, catalogReady, savedFavorites) {
        homeFavoriteRows(apps, settings, catalogReady, savedFavorites)
    }
    SideEffect { if (catalogReady) savedFavorites = favorites }
    val installed = remember(apps) { apps.map { it.componentString }.toSet() }
    val unavailable = if (catalogReady) settings.favorites.count { it !in installed && it !in settings.hiddenApps } else 0
    val homeAction = rememberUpdatedState(onHomeAction)
    val dragAction = rememberUpdatedState(onSearchDrag)
    val listState = rememberLazyListState()
    var homeFocused by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val swipeDistance = with(density) { 72.dp.toPx() }
    val flingVelocity = with(density) { 800.dp.toPx() }
    val gestures = Modifier.pointerInput(active, swipeDistance, flingVelocity,
        settings.swipeLeft, settings.swipeRight, settings.swipeUp, settings.swipeDown) {
        if (!active) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val velocity = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
            var travel = Offset.Zero
            var horizontal: Boolean? = null
            var verticalDistance = 0f
            var capturedVertical: SwipeDirection? = null
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (event.changes.count { it.pressed } > 1) break
                    velocity.addPosition(change.uptimeMillis, change.position)
                    if (!change.pressed) {
                        val release = velocity.calculateVelocity()
                        homeSwipeDirection(if (horizontal == true) travel.x else 0f, verticalDistance,
                            release.x, release.y, swipeDistance, flingVelocity)
                            ?.takeUnless { settings.homeAction(it) == HomeAction.NONE }?.let(homeAction.value)
                        break
                    }
                    val delta = change.position - change.previousPosition
                    travel += delta
                    if (horizontal == null && travel.getDistance() > viewConfiguration.touchSlop) {
                        horizontal = abs(travel.x) > abs(travel.y)
                    }
                    if (horizontal == true) {
                        val direction = if (travel.x < 0f) SwipeDirection.LEFT else SwipeDirection.RIGHT
                        if (settings.homeAction(direction) == HomeAction.APPS) dragAction.value(abs(travel.x))
                        else dragAction.value(0f)
                        change.consume()
                    } else if (horizontal == false) {
                        // Favorites scroll first; Home gestures start only at the corresponding edge.
                        if (capturedVertical == null) {
                            capturedVertical = when {
                                delta.y < 0f && !listState.canScrollForward -> SwipeDirection.UP
                                delta.y > 0f && !listState.canScrollBackward -> SwipeDirection.DOWN
                                else -> null
                            }?.takeUnless { settings.homeAction(it) == HomeAction.NONE }
                        }
                        capturedVertical?.let { direction ->
                            verticalDistance = if (direction == SwipeDirection.UP)
                                (verticalDistance + delta.y).coerceAtMost(0f) else (verticalDistance + delta.y).coerceAtLeast(0f)
                            dragAction.value(if (settings.homeAction(direction) == HomeAction.APPS) abs(verticalDistance) else 0f)
                            change.consume()
                        }
                    }
                }
            } finally {
                dragAction.value(0f)
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()
        .onFocusChanged { homeFocused = it.isFocused }
        .onPreviewKeyEvent { event ->
            if (active && homeFocused) {
                val direction = when (event.key) {
                    Key.DirectionLeft -> SwipeDirection.LEFT
                    Key.DirectionRight -> SwipeDirection.RIGHT
                    Key.DirectionUp -> SwipeDirection.UP
                    Key.DirectionDown -> SwipeDirection.DOWN
                    else -> null
                }
                val openApps = event.key in listOf(Key.Enter, Key.NumPadEnter, Key.DirectionCenter, Key.Spacebar)
                val action = direction?.let(settings::homeAction)
                if (openApps || action != null && action != HomeAction.NONE) {
                    if (event.type == KeyEventType.KeyUp) {
                        if (openApps) onApps() else onHomeAction(direction!!)
                    }
                    true
                } else false
            } else false
        }
        .focusable()
        .then(if (homeFocused) Modifier.border(1.dp, palette.ink) else Modifier)
        .semantics {
        onClick(label = "Open apps") { onApps(); true }
        customActions = listOf(CustomAccessibilityAction("Open apps") { onApps(); true }) +
            SwipeDirection.entries.filter { settings.homeAction(it) !in setOf(HomeAction.NONE, HomeAction.APPS) }
            .distinctBy { if (settings.homeAction(it) == HomeAction.APP) it.name else settings.homeAction(it).name }
            .map { direction ->
                val action = settings.homeAction(direction)
                val label = if (action == HomeAction.APP) {
                    val app = apps.firstOrNull { it.componentString == settings.swipeApps[direction] }
                    "${direction.label}: Open ${app?.label ?: "unavailable app"}"
                } else action.actionLabel
                CustomAccessibilityAction(label) {
                    onHomeAction(direction)
                    true
                }
            }
    }, contentAlignment = Alignment.TopCenter) {
        val header: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val time = android.text.format.DateFormat.getTimeFormat(context).format(clock)
                val interaction = remember { MutableInteractionSource() }
                val pressed by interaction.collectIsPressedAsState()
                var focused by remember { mutableStateOf(false) }
                Box(Modifier.fillMaxWidth().padding(horizontal = 56.dp), contentAlignment = Alignment.Center) {
                    BasicText(time, Modifier.sizeIn(minHeight = 48.dp)
                        .background(if (pressed || focused) palette.ink else palette.paper, RoundedCornerShape(12.dp))
                        .onFocusChanged { focused = it.isFocused }
                        .clickable(interactionSource = interaction, indication = null, role = Role.Button,
                            onClickLabel = "Open alarms", onClick = onAlarms)
                        .semantics { contentDescription = "$time · Open alarms" },
                        style = TextStyle(color = if (pressed || focused) palette.paper else palette.ink,
                            fontFamily = FontFamily.SansSerif, fontSize = 48.sp, lineHeight = 56.sp,
                            fontWeight = FontWeight.Normal, letterSpacing = (-1).sp, fontFeatureSettings = "tnum",
                            textAlign = TextAlign.Center))
                }
                Box(Modifier.fillMaxWidth().padding(horizontal = 56.dp), contentAlignment = Alignment.Center) {
                    Copy(java.text.SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(clock),
                        size = 15, color = palette.ink.copy(alpha = .7f))
                }
            }
        }
        SubcomposeLayout(Modifier.fillMaxSize().then(gestures)) { bounds ->
            val measuredHeader = subcompose("header", header).single()
                .measure(bounds.copy(minWidth = 0, minHeight = 0))
            val scrollHeader = bounds.maxHeight - measuredHeader.height * 2 < 96.dp.roundToPx()
            val listPadding = if (scrollHeader) PaddingValues(bottom = 24.dp)
                else PaddingValues(vertical = measuredHeader.height.toDp())
            val list = subcompose("favorites") {
                LazyColumn(Modifier.contentMargins(), state = listState,
                    contentPadding = listPadding, verticalArrangement = Arrangement.Center) {
                    if (scrollHeader) item(key = "clock") { header() }
                    if (favorites.isEmpty()) item(key = "empty-favorites") {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            val status = homeFavoritesNotice(isLoading, catalogReady, savedFavorites != null, unavailable)
                            if (status != null) Copy(status, color = palette.ink.copy(alpha = .7f))
                        }
                    }
                    items(favorites, key = { "app:${it.componentString}" }) { target ->
                        AppSearchRow(target, onLongClick = { onAppOptions(target) }) { onLaunch(target) }
                    }
                    if (unavailable > 0 && favorites.isNotEmpty()) item(key = "unavailable-favorites") {
                        Action("$unavailable unavailable favorite${if (unavailable == 1) "" else "s"}", onClick = onFavorites)
                    }
                }
            }.single().measure(bounds.copy(minWidth = 0))
            layout(bounds.maxWidth, bounds.maxHeight) {
                list.placeRelative((bounds.maxWidth - list.width) / 2, 0)
                if (!scrollHeader) measuredHeader.placeRelative(0, 0)
            }
        }
        val switchX = if (settings.silenceSwitchRight) (constraints.maxWidth - with(density) { 48.dp.roundToPx() }).coerceAtLeast(0) else 0
        val travel = (constraints.maxHeight - with(density) { 56.dp.roundToPx() }).coerceAtLeast(0)
        val switchY = (travel * settings.silenceSwitchHeight.coerceIn(0f, 1f)).roundToInt()
        if (settings.showInterruptionsOnHome) {
            Box(Modifier.align(AbsoluteAlignment.TopLeft).absoluteOffset {
                IntOffset(switchX, switchY)
            }) {
                HomeDoNotDisturbSwitch(doNotDisturbEnabled, doNotDisturbBusy || !active, onDoNotDisturbChange, onDoNotDisturbSettings,
                    doNotDisturbAccessGranted, onDoNotDisturbAccess)
            }
        }
    }
}

@Composable
internal fun HomeDoNotDisturbSwitch(enabled: Boolean?, busy: Boolean, onChange: (Boolean) -> Unit, onSettings: () -> Unit,
    accessGranted: Boolean = true, onRequestAccess: () -> Unit = {}) {
    val palette = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var focused by remember { mutableStateOf(false) }
    val unknown = enabled == null
    val checked = enabled == true
    val needsAccess = !accessGranted && !checked
    val behavior = Modifier.combinedClickable(interactionSource = interaction, indication = null,
        enabled = !busy, role = if (unknown || needsAccess) Role.Button else Role.Switch,
        onClickLabel = when {
            needsAccess -> "Configure Focus switch"
            unknown -> "Check Focus switch status"
            else -> null
        },
        onLongClickLabel = "Focus switch settings", onLongClick = onSettings,
        onClick = { when {
            needsAccess -> onRequestAccess()
            unknown -> onSettings()
            else -> onChange(!checked)
        } })
    Box(Modifier.size(48.dp, 56.dp)
        .onFocusChanged { focused = it.isFocused }
        .background(if (pressed || focused) palette.surface else palette.paper, RoundedCornerShape(12.dp))
        .then(if (focused) Modifier.border(1.dp, palette.ink, RoundedCornerShape(12.dp)) else Modifier)
        .then(behavior).semantics {
            contentDescription = "Focus switch"
            if (!accessGranted) stateDescription = "Access required"
            if (!unknown && !needsAccess) toggleableState = ToggleableState(checked)
        }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(26.dp, 44.dp).alpha(if (busy || !accessGranted) .45f else 1f)) {
            val radius = 13.dp.toPx()
            drawRoundRect(if (checked) palette.ink else palette.surface,
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius))
            if (!checked) drawRoundRect(palette.muted,
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius), style = Stroke(1.5.dp.toPx()))
            drawCircle(if (checked) palette.paper else palette.ink, 9.dp.toPx(),
                Offset(size.width / 2, if (checked) 13.dp.toPx() else size.height - 13.dp.toPx()))
        }
    }
}

