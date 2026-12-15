/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class NavigationTest {
    @Test fun `back follows the sections actually visited`() {
        var path = listOf(Destination.HOME)
        for (target in listOf(Destination.APPS, Destination.SETTINGS, Destination.FOCUS)) {
            val origin = path.last()
            path = navigationPath(path, target)
            assertEquals(origin, navigationParent(target, path))
        }
        val directFocus = navigationPath(listOf(Destination.HOME), Destination.FOCUS)
        assertEquals(Destination.HOME, navigationParent(Destination.FOCUS, directFocus))
    }

    @Test fun `settings subpages return to Settings before visiting a sibling section`() {
        val settingsPath = listOf(Destination.HOME, Destination.APPS, Destination.SETTINGS)
        for (page in listOf(Destination.HOME_SETTINGS, Destination.PERMISSIONS)) {
            val pagePath = navigationPath(settingsPath, page)
            assertEquals(Destination.SETTINGS, navigationParent(page, pagePath))
            val returned = navigationPath(pagePath, Destination.SETTINGS)
            assertEquals(settingsPath, returned)
            val detoxPath = navigationPath(returned, Destination.FOCUS)
            assertEquals(Destination.SETTINGS, navigationParent(Destination.FOCUS, detoxPath))
            assertEquals(settingsPath + Destination.FOCUS, detoxPath)
        }
    }

    @Test fun `returning to a visited section removes its later history`() {
        val path = listOf(Destination.HOME, Destination.APPS, Destination.SETTINGS, Destination.FOCUS)
        assertEquals(listOf(Destination.HOME, Destination.APPS, Destination.SETTINGS), navigationPath(path, Destination.SETTINGS))
        assertEquals(listOf(Destination.HOME, Destination.APPS), navigationPath(path, Destination.APPS))
    }

    @Test fun `home resets navigation and revisiting the current section adds nothing`() {
        val path = listOf(Destination.HOME, Destination.APPS, Destination.SETTINGS)
        assertEquals(listOf(Destination.HOME), navigationPath(path, Destination.HOME))
        assertEquals(path, navigationPath(path, Destination.SETTINGS))
    }

    @Test fun `back falls home when the destination has no previous section`() {
        assertEquals(Destination.HOME, navigationParent(Destination.HOME, listOf(Destination.HOME)))
        assertEquals(Destination.HOME, navigationParent(Destination.SETTINGS, listOf(Destination.HOME)))
        assertEquals(Destination.HOME, navigationParent(Destination.FOCUS, emptyList()))
    }
}
