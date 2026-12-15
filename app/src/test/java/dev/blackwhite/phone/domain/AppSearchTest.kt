/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.domain

import org.junit.Assert.*
import org.junit.Test

class AppSearchTest {
    @Test fun `search preserves launch identity and order while matching names or packages`() {
        val mail = AppTarget("example.mail/.Inbox", "example.mail", "Mail")
        val workBrowser = AppTarget("example.work/.Browser", "example.work", "Browser")
        val personalBrowser = AppTarget("example.personal/.Browser", "example.personal", "Browser")
        val apps = listOf(workBrowser, personalBrowser, mail)

        assertEquals(apps, searchApps(apps, "  "))
        assertEquals(listOf(workBrowser, personalBrowser), searchApps(apps, "  bRoWsEr "))
        assertEquals(listOf(workBrowser), searchApps(apps, "EXAMPLE.WORK"))
        assertEquals(listOf(mail), searchApps(apps, "mai"))
        assertTrue(searchApps(apps, "uninstalled").isEmpty())
        assertTrue(searchApps(emptyList(), "mail").isEmpty())
        assertEquals(listOf(workBrowser, personalBrowser, mail), apps)
    }

    @Test fun `visibility hides only an exact component among duplicate labels and package aliases`() {
        val first = AppTarget("example.app/.First", "example.app", "Browser")
        val second = AppTarget("example.app/.Second", "example.app", "Browser")
        val other = AppTarget("example.other/.Main", "example.other", "Browser")
        val apps = listOf(first, other, second)

        assertEquals(listOf(other, second), visibleApps(apps, setOf(first.componentString)))
        assertEquals(listOf(other, second), searchApps(visibleApps(apps, setOf(first.componentString)), "browser"))
        assertEquals(apps, visibleApps(apps, setOf("Browser", "example.app", "example.missing/.Main")))
        assertEquals(apps, visibleApps(apps, emptySet()))
        assertTrue(visibleApps(apps, apps.map { it.componentString }.toSet()).isEmpty())
        assertTrue(visibleApps(emptyList(), setOf(first.componentString)).isEmpty())
        assertEquals(listOf(first, other, second), apps)
    }

    @Test fun `search promotes only the most used match and preserves every other position`() {
        val first = AppTarget("first/.Main", "first", "App One")
        val second = AppTarget("second/.Main", "second", "App Two")
        val third = AppTarget("third/.Main", "third", "App Three")
        val fourth = AppTarget("fourth/.Main", "fourth", "App Four")
        val unrelated = AppTarget("other/.Main", "other", "Other")
        val apps = listOf(first, second, third, fourth, unrelated)
        val usage = mapOf("second" to 40L, "third" to 100L, "fourth" to 80L, "other" to 1_000L)

        assertEquals(listOf(third, first, second, fourth), searchApps(apps, "app", usage))
        assertEquals(listOf(first, second, third, fourth, unrelated), apps)
    }

    @Test fun `equal usage promotes the first matching component without moving its aliases`() {
        val first = AppTarget("first/.Main", "first", "Browser")
        val winner = AppTarget("shared/.First", "shared", "Browser")
        val tied = AppTarget("tied/.Main", "tied", "Browser")
        val alias = AppTarget("shared/.Second", "shared", "Browser")
        val apps = listOf(first, winner, tied, alias)

        assertEquals(listOf(winner, first, tied, alias), searchApps(apps, "browser", mapOf("shared" to 100L, "tied" to 100L)))
    }

    @Test fun `blank search ignores usage and missing zero or negative usage keeps order`() {
        val first = AppTarget("first/.Main", "first", "Browser")
        val second = AppTarget("second/.Main", "second", "Browser")
        val third = AppTarget("third/.Main", "third", "Browser")
        val apps = listOf(first, second, third)

        assertSame(apps, searchApps(apps, "  ", mapOf("third" to 100L)))
        assertEquals(apps, searchApps(apps, "browser", mapOf("second" to 0L, "third" to -1L)))
        assertEquals(apps, searchApps(apps, "browser", emptyMap()))
        assertTrue(searchApps(emptyList(), "browser", mapOf("third" to 100L)).isEmpty())
    }

    @Test fun `unhiding restores an existing favorite without rebuilding favorites or focus rules`() {
        val first = AppTarget("example.app/.First", "example.app", "Browser")
        val second = AppTarget("example.app/.Second", "example.app", "Browser")
        val apps = listOf(first, second)
        val original = LauncherSettings(favorites = apps.map { it.componentString }.toSet(),
            rules = mapOf("example.app" to AppRule(30, 5)))
        val hidden = original.copy(hiddenApps = setOf(first.componentString))

        assertEquals(listOf(second), visibleApps(apps.filter { it.componentString in hidden.favorites }, hidden.hiddenApps))
        val restored = hidden.copy(hiddenApps = emptySet())
        assertEquals(original.favorites, hidden.favorites)
        assertEquals(original.rules, hidden.rules)
        assertEquals(original, restored)
        assertEquals(apps, visibleApps(apps.filter { it.componentString in restored.favorites }, restored.hiddenApps))
    }
}
