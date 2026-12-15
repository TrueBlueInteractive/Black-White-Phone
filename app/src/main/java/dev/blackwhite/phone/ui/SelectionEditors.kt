/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.blackwhite.phone.domain.AppTarget
import dev.blackwhite.phone.domain.LauncherSettings
import dev.blackwhite.phone.domain.SwipeDirection
import dev.blackwhite.phone.domain.visibleApps
import kotlinx.coroutines.isActive

@Composable
fun SwipeAppPicker(apps: List<AppTarget>, settings: LauncherSettings, direction: SwipeDirection,
    onDismiss: () -> Unit, onChoose: (AppTarget) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val available = remember(apps, settings.hiddenApps) { visibleApps(apps, settings.hiddenApps) }
    Sheet("${direction.label} · Open app", onDismiss, scrollable = false) {
        AppSearchList(available, query, { query = it }, Modifier.weight(1f)) { target ->
            AppSearchRow(target, description = if (target.componentString == settings.swipeApps[direction]) "Current app" else null,
                onClickLabel = "Choose app") { onChoose(target) }
        }
    }
}

@Composable
fun FavoriteEditor(
    apps: List<AppTarget>,
    settings: LauncherSettings,
    onSave: (Set<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var selected by rememberSaveable { mutableStateOf(settings.favoriteComponents) }
    var query by rememberSaveable { mutableStateOf("") }
    val catalog = remember(apps) { apps.associateBy { it.componentString } }
    val available = remember(apps, settings.hiddenApps, selected) {
        apps.filter { it.componentString !in selected && it.componentString !in settings.hiddenApps }
    }
    val listState = rememberLazyListState()
    var draggedComponent by remember { mutableStateOf<String?>(null) }
    var dragTop by remember { mutableFloatStateOf(0f) }
    var dragHeight by remember { mutableFloatStateOf(0f) }
    var dragPointerY by remember { mutableFloatStateOf(0f) }
    val palette = LocalPalette.current
    val density = LocalDensity.current
    val edge = with(density) { 64.dp.toPx() }
    val scrollSpeed = with(density) { 600.dp.toPx() }

    fun updateDrag() {
        val component = draggedComponent ?: return
        val layout = listState.layoutInfo
        val first = layout.visibleItemsInfo.firstOrNull { it.index == 2 }
        val last = layout.visibleItemsInfo.firstOrNull { it.index == selected.size + 1 }
        val minimum = first?.let { it.offset + (it.size - dragHeight) / 2f } ?: layout.viewportStartOffset.toFloat()
        val maximum = last?.let { it.offset + (it.size - dragHeight) / 2f } ?: (layout.viewportEndOffset - dragHeight)
        dragTop = dragTop.coerceIn(minimum, maximum.coerceAtLeast(minimum))
        val from = selected.indexOf(component)
        // Search and the fixed heading precede favorites; count excludes Add to Home and available apps.
        val to = favoriteDragIndex(from, dragTop + dragHeight / 2, selected.size,
            layout.visibleItemsInfo.map { it.index - 2 to (it.offset + it.size / 2f) })
        if (from != to) {
            listState.requestScrollToItem(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
            selected = moveFavorite(selected, from, to)
        }
    }

    LaunchedEffect(draggedComponent) {
        if (draggedComponent == null) return@LaunchedEffect
        var previousFrame = withFrameNanos { it }
        while (isActive) {
            val frame = withFrameNanos { it }
            val seconds = (frame - previousFrame).coerceAtMost(32_000_000L) / 1_000_000_000f
            previousFrame = frame
            val layout = listState.layoutInfo
            val first = layout.visibleItemsInfo.firstOrNull { it.index == 2 }
            val last = layout.visibleItemsInfo.firstOrNull { it.index == selected.size + 1 }
            val direction = when {
                dragPointerY < layout.viewportStartOffset + edge && (first == null || first.offset < layout.viewportStartOffset) ->
                    ((dragPointerY - layout.viewportStartOffset - edge) / edge).coerceAtLeast(-1f)
                dragPointerY > layout.viewportEndOffset - edge && (last == null || last.offset + last.size > layout.viewportEndOffset) ->
                    ((dragPointerY - layout.viewportEndOffset + edge) / edge).coerceAtMost(1f)
                else -> 0f
            }
            if (direction != 0f) {
                listState.scrollBy(direction * scrollSpeed * seconds)
                updateDrag()
            }
        }
    }

    Sheet("Favorites", onDismiss, scrollable = false, actions = {
        Action("Done", Modifier.fillMaxWidth(), selected = true) { onSave(selected.toCollection(linkedSetOf())) }
    }) {
        AppSearchList(available, query, { query = it }, Modifier.weight(1f).fillMaxWidth(), listState = listState, beforeResults = {
            item(key = "essentials-heading") {
                Copy("On Home · ${selected.size}", Modifier.padding(8.dp), size = 18, weight = FontWeight.Medium)
            }
            if (selected.isEmpty()) item(key = "essentials-empty") {
                Copy("No favorites", Modifier.padding(8.dp), size = 14, color = LocalPalette.current.muted)
            }
            itemsIndexed(selected, key = { _, component -> "app:$component" }) { index, component ->
                val app = catalog[component]
                val target = app ?: AppTarget(component, component.substringBefore('/'), "Unavailable app")
                val status = when {
                    component in settings.hiddenApps -> "Hidden"
                    app == null -> "Unavailable"
                    else -> null
                }
                val dragging = draggedComponent == component
                val itemOffset = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "app:$component" }?.offset ?: 0
                val translation = if (dragging) dragTop - itemOffset else 0f
                fun moveBy(delta: Int): Boolean {
                    val from = selected.indexOf(component)
                    val to = from + delta
                    if (from !in selected.indices || to !in selected.indices) return false
                    selected = moveFavorite(selected, from, to)
                    return true
                }
                Box(Modifier.zIndex(if (dragging) 1f else 0f).graphicsLayer { translationY = translation }
                    .then(if (dragging) Modifier.background(palette.paper).border(1.dp, palette.ink) else Modifier)) {
                    AppSearchRow(target, checked = true, description = status, onClickLabel = "Remove from Home", modifier = Modifier
                        .semantics {
                            customActions = buildList {
                                if (index > 0) add(CustomAccessibilityAction("Move up") { moveBy(-1) })
                                if (index < selected.lastIndex) add(CustomAccessibilityAction("Move down") { moveBy(1) })
                            }
                        }
                        .onKeyEvent { event ->
                            val delta = when (event.key) { Key.DirectionUp -> -1; Key.DirectionDown -> 1; else -> 0 }
                            if (event.isAltPressed && delta != 0) {
                                if (event.type == KeyEventType.KeyUp) moveBy(delta)
                                true
                            } else false
                        }
                        .pointerInput(component) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { position ->
                                    listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "app:$component" }?.let { item ->
                                        draggedComponent = component
                                        dragTop = item.offset.toFloat()
                                        dragHeight = item.size.toFloat()
                                        dragPointerY = item.offset + position.y
                                    }
                                },
                                onDragEnd = { draggedComponent = null },
                                onDragCancel = { draggedComponent = null },
                            ) { change, amount ->
                                change.consume()
                                if (draggedComponent == component) {
                                    dragTop += amount.y
                                    dragPointerY += amount.y
                                    updateDrag()
                                }
                            }
                        }) {
                        if (draggedComponent == null) selected = selected - component
                    }
                }
            }
            item(key = "available-heading") { Copy("Add to Home", Modifier.padding(8.dp), size = 18, weight = FontWeight.Medium) }
        }) { app ->
            AppSearchRow(app, checked = false, onClickLabel = "Add to Home") {
                selected = selected + app.componentString
            }
        }
    }
}

internal fun favoriteDragIndex(current: Int, center: Float, count: Int, rowCenters: List<Pair<Int, Float>>): Int {
    val currentCenter = rowCenters.firstOrNull { it.first == current }?.second ?: return current
    val candidates = rowCenters.filter { it.first in 0 until count }
    return if (center > currentCenter) {
        candidates.filter { it.first > current && it.second <= center }.maxOfOrNull { it.first } ?: current
    } else {
        candidates.filter { it.first < current && it.second >= center }.minOfOrNull { it.first } ?: current
    }
}

internal fun moveFavorite(favorites: List<String>, from: Int, to: Int): List<String> {
    if (from !in favorites.indices || to !in favorites.indices) return favorites
    return favorites.toMutableList().apply { add(to, removeAt(from)) }
}
