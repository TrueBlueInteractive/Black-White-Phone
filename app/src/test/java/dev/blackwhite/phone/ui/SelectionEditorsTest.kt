/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SelectionEditorsTest {
    @Test fun `reordering favorites preserves every identity including unavailable and hidden apps`() {
        val favorites = listOf("installed/.Main", "unavailable/.Main", "hidden/.Alias")
        assertEquals(listOf("hidden/.Alias", "installed/.Main", "unavailable/.Main"), moveFavorite(favorites, 2, 0))
        assertEquals(listOf("unavailable/.Main", "hidden/.Alias", "installed/.Main"), moveFavorite(favorites, 0, 2))
        assertEquals(favorites, moveFavorite(favorites, 0, -1))
        assertEquals(favorites, moveFavorite(favorites, 2, 3))
    }

    @Test fun `drag changes order only after crossing a selected row center`() {
        val centers = listOf(0 to 30f, 1 to 110f, 2 to 175f)
        assertEquals(1, favoriteDragIndex(1, 174f, 3, centers))
        assertEquals(2, favoriteDragIndex(1, 175f, 3, centers))
        assertEquals(1, favoriteDragIndex(1, 31f, 3, centers))
        assertEquals(0, favoriteDragIndex(1, 30f, 3, centers))
    }

    @Test fun `drag ignores search headings and available apps outside the favorites section`() {
        val centers = listOf(-2 to -70f, -1 to -20f, 0 to 30f, 1 to 110f, 2 to 175f, 3 to 230f, 4 to 290f)
        assertEquals(2, favoriteDragIndex(1, 500f, 3, centers))
        assertEquals(0, favoriteDragIndex(1, -500f, 3, centers))
        assertEquals(1, favoriteDragIndex(1, 500f, 3, emptyList()))
    }
}
