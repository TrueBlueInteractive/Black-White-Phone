/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.domain

import android.content.SharedPreferences
import java.lang.reflect.Proxy

internal class MemoryPreferences {
    val values = mutableMapOf<String, Any>()
    var failNextCommit = false
    val preferences = Proxy.newProxyInstance(SharedPreferences::class.java.classLoader, arrayOf(SharedPreferences::class.java)) { _, method, args ->
        when (method.name) {
            "getAll" -> values.toMap()
            "contains" -> values.containsKey(args!![0])
            "getBoolean", "getLong", "getStringSet" -> values[args!![0]] ?: args[1]
            "edit" -> editor()
            else -> error("Unexpected preference operation ${method.name}")
        }
    } as SharedPreferences

    private fun editor(): SharedPreferences.Editor {
        val pending = mutableMapOf<String, Any?>()
        return Proxy.newProxyInstance(SharedPreferences.Editor::class.java.classLoader, arrayOf(SharedPreferences.Editor::class.java)) { self, method, args ->
            when (method.name) {
                "putString", "putBoolean", "putLong" -> { pending[args!![0] as String] = args[1]; self }
                "putStringSet" -> { pending[args!![0] as String] = (args[1] as Set<*>?)?.toSet(); self }
                "remove" -> { pending[args!![0] as String] = null; self }
                "commit", "apply" -> if (method.name == "commit" && failNextCommit) {
                    failNextCommit = false
                    false
                } else {
                    pending.forEach { (key, value) -> if (value == null) values.remove(key) else values[key] = value }
                    pending.clear()
                    if (method.name == "commit") true else null
                }
                else -> error("Unexpected preference edit ${method.name}")
            }
        } as SharedPreferences.Editor
    }
}
