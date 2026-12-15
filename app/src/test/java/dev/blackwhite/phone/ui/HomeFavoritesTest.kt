/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.ui

import androidx.compose.runtime.saveable.SaverScope
import dev.blackwhite.phone.domain.AppTarget
import dev.blackwhite.phone.domain.LauncherSettings
import org.junit.Assert.*
import org.junit.Test

class HomeFavoritesTest {
    private val first = AppTarget("messages.app/.Personal", "messages.app", "Messages")
    private val second = AppTarget("messages.app/.Work", "messages.app", "Messages")
    private val third = AppTarget("clock.app/.Clock", "clock.app", "Clock")
    private val selected = LauncherSettings(favorites = setOf(first.componentString, second.componentString, third.componentString),
        favoriteOrder = listOf(third.componentString, second.componentString, first.componentString))
    private val saveScope = object : SaverScope {
        override fun canBeSaved(value: Any): Boolean = value is String || value is ArrayList<*>
    }

    @Test fun `recreation retains exact favorite names identities and order until discovery completes`() {
        val visible = homeFavoriteRows(listOf(first, second, third), selected, catalogReady = true, savedFavorites = null)
        assertEquals(listOf(third, second, first), visible)
        val restored = roundTrip(visible)
        assertEquals(visible, restored)

        assertEquals(visible, homeFavoriteRows(emptyList(), selected, catalogReady = false, savedFavorites = restored))
        assertNull(homeFavoritesNotice(isLoading = true, catalogReady = false, hasSnapshot = restored != null, unavailable = 0))
    }

    @Test fun `known empty and hidden favorites do not flash loading during refresh`() {
        for (settings in listOf(LauncherSettings(), selected.copy(hiddenApps = selected.favorites))) {
            val restored = roundTrip(homeFavoriteRows(listOf(first, second, third), settings, true, null))
            assertEquals(emptyList<AppTarget>(), restored)
            assertEquals(emptyList<AppTarget>(), homeFavoriteRows(emptyList(), settings, false, restored))
            assertNull(homeFavoritesNotice(isLoading = true, catalogReady = false, hasSnapshot = restored != null, unavailable = 0))
        }
        assertNull(homeFavoritesNotice(isLoading = true, catalogReady = true, hasSnapshot = false, unavailable = 0))
    }

    @Test fun `current selection hiding and order constrain restored rows immediately`() {
        val restored = roundTrip(listOf(third, second, first))
        val changed = selected.copy(favorites = setOf(first.componentString, second.componentString),
            favoriteOrder = listOf(first.componentString, second.componentString), hiddenApps = setOf(second.componentString))
        assertEquals(listOf(first), homeFavoriteRows(emptyList(), changed, false, restored))
        assertTrue(homeFavoriteRows(emptyList(), LauncherSettings(), false, restored).isEmpty())
    }

    @Test fun `authoritative discovery replaces saved labels and drops removed apps including an empty catalog`() {
        val restored = roundTrip(listOf(third, second, first))
        val renamed = first.copy(label = "Personal messages")
        assertEquals(listOf(renamed), homeFavoriteRows(listOf(renamed), selected, true, restored))
        assertTrue(homeFavoriteRows(emptyList(), selected, true, restored).isEmpty())
        assertEquals(emptyList<AppTarget>(), roundTrip(homeFavoriteRows(emptyList(), selected, true, restored)))
        assertEquals(listOf(renamed), homeFavoriteRows(listOf(renamed), selected, false, restored))
    }

    @Test fun `unknown and valid empty saved state remain distinct and malformed triples are ignored`() {
        assertNull(with(HomeFavoritesSaver) { saveScope.save(null) })
        assertNull(roundTrip(null))
        assertEquals(arrayListOf<String>(), with(HomeFavoritesSaver) { saveScope.save(emptyList()) })
        assertEquals(emptyList<AppTarget>(), HomeFavoritesSaver.restore(arrayListOf()))
        for (payload in listOf(
            arrayListOf("messages.app/.Personal"), arrayListOf("messages.app/.Personal", "messages.app"),
            arrayListOf("", "messages.app", "Messages"), arrayListOf("messages.app/.Personal", "", "Messages"),
            arrayListOf("messages.app/.Personal", "messages.app", " "), arrayListOf("messages.app/", "messages.app", "Messages"),
            arrayListOf("messages.app/.Personal", "other.app", "Messages"), arrayListOf("messages.app/.One/.Two", "messages.app", "Messages"),
        )) assertNull("An invalid saved row cannot replace Home", HomeFavoritesSaver.restore(payload))
    }

    @Test fun `initial loading failure and verified missing favorites retain honest notices`() {
        assertEquals("Loading apps…", homeFavoritesNotice(true, false, false, 0))
        assertEquals("Favorites unavailable", homeFavoritesNotice(false, false, false, 0))
        assertNull(homeFavoritesNotice(false, true, false, 0))
        assertEquals("1 unavailable favorite", homeFavoritesNotice(false, true, true, 1))
        assertEquals("2 unavailable favorites", homeFavoritesNotice(true, true, true, 2))
        assertNull(homeFavoritesNotice(false, false, true, 0))
    }

    private fun roundTrip(favorites: List<AppTarget>?): List<AppTarget>? =
        with(HomeFavoritesSaver) { saveScope.save(favorites) }?.let(HomeFavoritesSaver::restore)
}
