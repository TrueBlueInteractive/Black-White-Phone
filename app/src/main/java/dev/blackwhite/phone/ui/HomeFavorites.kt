/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.ui

import androidx.compose.runtime.saveable.Saver
import dev.blackwhite.phone.domain.AppTarget
import dev.blackwhite.phone.domain.LauncherSettings
import dev.blackwhite.phone.domain.orderedFavorites

internal val HomeFavoritesSaver: Saver<List<AppTarget>?, ArrayList<String>> = Saver(
    save = { favorites -> favorites?.flatMapTo(ArrayList()) { listOf(it.componentString, it.packageName, it.label) } },
    restore = { saved ->
        if (saved.size % 3 != 0) null else saved.chunked(3).map { (component, packageName, label) ->
            AppTarget(component, packageName, label)
        }.takeIf { favorites -> favorites.all {
            it.packageName.isNotBlank() && it.label.isNotBlank() &&
                it.componentString.count { character -> character == '/' } == 1 &&
                it.componentString.substringBefore('/') == it.packageName &&
                it.componentString.substringAfter('/').isNotBlank()
        } }
    },
)

internal fun homeFavoriteRows(apps: List<AppTarget>, settings: LauncherSettings, catalogReady: Boolean,
    savedFavorites: List<AppTarget>?): List<AppTarget> {
    val source = if (!catalogReady && apps.isEmpty()) savedFavorites.orEmpty() else apps
    return orderedFavorites(source, settings.favoriteComponents, settings.hiddenApps)
}

internal fun homeFavoritesNotice(isLoading: Boolean, catalogReady: Boolean, hasSnapshot: Boolean, unavailable: Int): String? = when {
    catalogReady && unavailable > 0 -> "$unavailable unavailable favorite${if (unavailable == 1) "" else "s"}"
    catalogReady || hasSnapshot -> null
    isLoading -> "Loading apps…"
    else -> "Favorites unavailable"
}
