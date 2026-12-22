/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import dev.blackwhite.phone.platform.FocusAccessibilityService
import dev.blackwhite.phone.ui.LauncherApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class MainActivity : ComponentActivity() {
    private val _resumes = MutableStateFlow(0)
    private val _homeRequests = MutableStateFlow(0)
    private val _foreground = MutableStateFlow(false)
    private val _quietRequests = MutableStateFlow(0)
    private val _feedSupportUntil = MutableStateFlow(0L)
    internal val feedSupportUntil = _feedSupportUntil.asStateFlow()
    internal fun takeFeedSupport(until: Long): Boolean =
        _feedSupportUntil.compareAndSet(until, 0L) && SystemClock.elapsedRealtime() < until

    val resumes = _resumes.asStateFlow()
    val homeRequests = _homeRequests.asStateFlow()
    val foreground = _foreground.asStateFlow()
    val quietRequests = _quietRequests.asStateFlow()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) _feedSupportUntil.value = FocusAccessibilityService.receiveFeedSupport(intent)
        if (savedInstanceState == null && intent.action == android.app.NotificationManager.ACTION_AUTOMATIC_ZEN_RULE) _quietRequests.value++
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent { LauncherApp(this) }
    }

    override fun onResume() {
        super.onResume()
        _foreground.value = true
        _resumes.value++
    }

    override fun onPause() {
        _foreground.value = false
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        _feedSupportUntil.value = FocusAccessibilityService.receiveFeedSupport(intent)
        if (intent.action == android.app.NotificationManager.ACTION_AUTOMATIC_ZEN_RULE) _quietRequests.value++
        if (intent.action == Intent.ACTION_MAIN &&
            (intent.hasCategory(Intent.CATEGORY_HOME) || intent.hasCategory(Intent.CATEGORY_LAUNCHER))) {
            _homeRequests.value++
        }
    }
}
