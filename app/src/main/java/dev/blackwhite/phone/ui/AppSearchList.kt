/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick as accessibilityClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import dev.blackwhite.phone.domain.AppTarget
import dev.blackwhite.phone.domain.searchApps

@Composable
fun AppSearchList(
    apps: List<AppTarget>,
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    searchInputModifier: Modifier = Modifier,
    usageMillis: Map<String, Long> = emptyMap(),
    loading: Boolean = false,
    onWebSearch: ((String) -> Unit)? = null,
    onVoiceSearch: (() -> Unit)? = null,
    voiceActive: Boolean = false,
    processingSpeech: Boolean = false,
    beforeSearch: LazyListScope.() -> Unit = {},
    beforeResults: LazyListScope.() -> Unit = {},
    afterResults: LazyListScope.() -> Unit = {},
    row: @Composable (AppTarget) -> Unit,
) {
    val filtered = remember(apps, query, usageMillis) { searchApps(apps, query, usageMillis) }
    var lastQuery by rememberSaveable { mutableStateOf(query) }
    LaunchedEffect(query) {
        if (query != lastQuery) {
            listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "search" }?.let {
                listState.scrollToItem(it.index)
            }
            lastQuery = query
        }
    }
    LazyColumn(modifier.fillMaxWidth(), state = listState, contentPadding = PaddingValues(bottom = 20.dp)) {
        beforeSearch()
        item(key = "search") {
            Box(Modifier.padding(bottom = 12.dp)) {
                Field(if (onWebSearch != null) "Search apps or web" else "Search apps", query, onQueryChange,
                    hint = "Search", clearable = true,
                    inputModifier = searchInputModifier, showLabel = false, onVoice = onVoiceSearch,
                    voiceActive = voiceActive, processingSpeech = processingSpeech,
                    onSearch = onWebSearch?.let { search -> { if (query.isNotBlank()) search(query.trim()) } })
            }
        }
        if (onWebSearch != null && query.isNotBlank() && filtered.isEmpty() && !voiceActive && !loading) {
            item(key = "web-search") { TextRow("Search web", query.trim()) { onWebSearch(query.trim()) } }
        }
        beforeResults()
        if (loading && apps.isEmpty()) item(key = "loading") { Copy("Loading apps…", Modifier.padding(horizontal = 8.dp)) }
        else if (filtered.isEmpty() && onWebSearch == null) item(key = "empty") {
            Copy(if (query.isBlank()) "No apps available." else "No apps match “$query”.", Modifier.padding(horizontal = 8.dp))
        }
        items(filtered, key = { "app:${it.componentString}" }) { row(it) }
        afterResults()
    }
}

/** The tick box of a row that can be picked. */
@Composable
internal fun CheckMark(checked: Boolean) {
    val p = LocalPalette.current
    Box(Modifier.size(24.dp).border(1.dp, if (checked) p.ink else p.muted, RoundedCornerShape(6.dp))
        .background(if (checked) p.ink else p.paper, RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
        if (checked) Canvas(Modifier.size(14.dp)) {
            drawLine(p.paper, Offset(size.width * .1f, size.height * .5f), Offset(size.width * .4f, size.height * .8f), 2.dp.toPx())
            drawLine(p.paper, Offset(size.width * .4f, size.height * .8f), Offset(size.width * .9f, size.height * .2f), 2.dp.toPx())
        }
    }
}

@Composable
fun AppSearchRow(
    target: AppTarget,
    modifier: Modifier = Modifier,
    checked: Boolean? = null,
    description: String? = null,
    contentDescription: String = "${target.label}: ${target.componentString}",
    onClickLabel: String = "Open app",
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val p = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    val behavior = if (checked == null) Modifier.combinedClickable(
        interactionSource = interaction, indication = null, role = Role.Button,
        onClickLabel = onClickLabel, onClick = onClick,
        onLongClickLabel = if (onLongClick != null) "App options" else null, onLongClick = onLongClick,
    ) else Modifier.toggleable(
        value = checked, interactionSource = interaction, indication = null,
        role = Role.Checkbox, onValueChange = { onClick() },
    )
    Row(modifier.fillMaxWidth().sizeIn(minHeight = 48.dp)
        .background(if (pressed || focused) p.surface else p.paper, shape)
        .then(if (focused) Modifier.border(1.dp, p.ink, shape) else Modifier)
        .onFocusChanged { focused = it.isFocused }
        .then(behavior)
        .semantics {
            this.contentDescription = contentDescription
            if (checked != null) {
                stateDescription = if (checked) "Selected" else "Not selected"
                accessibilityClick(label = onClickLabel) { onClick(); true }
            }
        }
        .padding(vertical = 8.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        if (checked != null) CheckMark(checked)
        Column(Modifier.weight(1f)) {
            Copy(target.label, size = 18)
            if (description != null) Copy(description, size = 13)
        }
    }
}
