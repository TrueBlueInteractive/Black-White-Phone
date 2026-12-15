/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.domain

import org.junit.Assert.*
import org.junit.Test

class LauncherSelectionTest {
    @Test fun `editing and removing controls preserves other rules and launcher selections`() {
        val original = LauncherSettings(
            rules = mapOf("limited" to AppRule(30, 10), "other" to AppRule(pauseSeconds = 5)),
            favorites = setOf("limited/.Main"), hiddenApps = setOf("other/.Main"),
        )
        val edited = original.withAppControls("limited", AppRule(15, 5))
        assertEquals(AppRule(15, 5), edited.rules["limited"])
        val removed = edited.withAppControls("limited", null)
        assertFalse(removed.rules.containsKey("limited"))
        assertEquals(original.rules["other"], removed.rules["other"])
        assertEquals(original.favorites, removed.favorites)
        assertEquals(original.hiddenApps, removed.hiddenApps)
    }

    @Test fun `adding and removing controls changes only the requested package`() {
        val original = LauncherSettings(rules = mapOf("other" to AppRule(pauseSeconds = 5)))
        val added = original.withAppControls("new", AppRule(30, 5))
        assertEquals(AppRule(30, 5), added.rules["new"])
        assertEquals(original.rules["other"], added.rules["other"])
        assertEquals(original, added.withAppControls("new", null))
        assertEquals(original, original.withAppControls("missing", null))
    }

    @Test fun `favorite order drops removed identities and appends new selections without losing hidden or missing apps`() {
        val settings = LauncherSettings(
            favorites = linkedSetOf("first/.Main", "hidden/.Main", "missing/.Main", "new/.Main"),
            favoriteOrder = listOf("missing/.Main", "removed/.Main", "hidden/.Main", "first/.Main"),
            hiddenApps = setOf("hidden/.Main"),
        )
        assertEquals(listOf("missing/.Main", "hidden/.Main", "first/.Main", "new/.Main"), settings.favoriteComponents)
        val first = AppTarget("first/.Main", "first", "First")
        val hidden = AppTarget("hidden/.Main", "hidden", "Hidden")
        val added = AppTarget("new/.Main", "new", "New")
        assertEquals(listOf(first, added), orderedFavorites(listOf(added, hidden, first), settings.favoriteComponents, settings.hiddenApps))
    }

    @Test fun `favorites keep personal order and exact identities through hiding and missing apps`() {
        val first = AppTarget("example/.First", "example", "Same")
        val second = AppTarget("example/.Second", "example", "Same")
        val missing = "missing/.Main"
        val favorites = linkedSetOf(second.componentString, missing, first.componentString)
        assertEquals(listOf(second, first), orderedFavorites(listOf(first, second), favorites, emptySet()))
        assertEquals(listOf(first), orderedFavorites(listOf(first, second), favorites, setOf(second.componentString)))
        assertEquals(listOf(second.componentString, missing, first.componentString), favorites.toList())
    }

}
