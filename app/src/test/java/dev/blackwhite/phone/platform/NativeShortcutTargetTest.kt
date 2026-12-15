/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.platform

import dev.blackwhite.phone.domain.AppTarget
import org.junit.Assert.*
import org.junit.Test

class NativeShortcutTargetTest {
    @Test fun `native handler that is launchable keeps its exact component identity`() {
        val alias = AppTarget("camera/.Alias", "camera", "Camera")
        val main = AppTarget("camera/.Main", "camera", "Camera")
        assertEquals(alias, nativeLauncherTarget(listOf(main, alias), "camera", alias.componentString, main.componentString))
    }

    @Test fun `nonlauncher native handler selects the package main launcher component`() {
        val alias = AppTarget("phone/.Alias", "phone", "Phone")
        val main = AppTarget("phone/.Main", "phone", "Phone")
        assertEquals(main, nativeLauncherTarget(listOf(alias, main), "phone", "phone/.DialHandler", main.componentString))
    }

    @Test fun `fallback identity is stable across ordering and never substitutes another package`() {
        val first = AppTarget("camera/.First", "camera", "Camera")
        val second = AppTarget("camera/.Second", "camera", "Camera")
        val other = AppTarget("other/.First", "other", "Camera")
        assertEquals(first, nativeLauncherTarget(listOf(second, other, first), "camera", "camera/.Handler", null))
        assertEquals(first, nativeLauncherTarget(listOf(first, second, other), "camera", null, null))
        assertNull(nativeLauncherTarget(listOf(other), "camera", null, null))
        assertNull(nativeLauncherTarget(emptyList(), "camera", null, null))
    }
}
