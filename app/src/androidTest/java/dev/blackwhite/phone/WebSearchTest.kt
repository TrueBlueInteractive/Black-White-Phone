/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.app.SearchManager
import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.pm.ResolveInfo
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.blackwhite.phone.data.SettingsStore
import dev.blackwhite.phone.domain.AppTarget
import dev.blackwhite.phone.ui.AppsScreen
import dev.blackwhite.phone.ui.LocalPalette
import dev.blackwhite.phone.ui.Palette
import dev.blackwhite.phone.platform.webSearchIntent
import dev.blackwhite.phone.platform.googleSearchUrlIntent
import dev.blackwhite.phone.platform.AppCatalog
import dev.blackwhite.phone.platform.resolveWebSearch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WebSearchTest {
    @Test fun missingGoogleUsesAnotherSearchHandlerOrBrowserAndExplicitChoicesNeverSwitchApps() {
        val query = "café & tea? #☕ +/"
        val handler = ResolveInfo()
        val attempts = mutableListOf<Intent>()
        val native = requireNotNull(resolveWebSearch(query, null) { intent ->
            attempts += intent
            handler.takeIf { intent.action == Intent.ACTION_WEB_SEARCH && intent.`package` == null }
        })
        assertEquals(2, attempts.size)
        assertEquals("com.google.android.googlequicksearchbox", attempts.first().`package`)
        assertEquals(query, native.first.getStringExtra(SearchManager.QUERY))
        assertNull(native.first.`package`)

        val browser = requireNotNull(resolveWebSearch(query, null) { intent ->
            handler.takeIf { intent.action == Intent.ACTION_VIEW }
        }).first
        assertEquals(query, browser.data?.getQueryParameter("q"))
        assertNull(browser.`package`)

        val chosen = requireNotNull(resolveWebSearch(query, "org.example.search") { intent ->
            assertEquals("org.example.search", intent.`package`)
            handler.takeIf { intent.action == Intent.ACTION_WEB_SEARCH }
        }).first
        assertEquals(Intent.ACTION_WEB_SEARCH, chosen.action)
        assertEquals(query, chosen.getStringExtra(SearchManager.QUERY))

        val chosenBrowser = requireNotNull(resolveWebSearch(query, "org.example.browser") { intent ->
            assertEquals("org.example.browser", intent.`package`)
            handler.takeIf { intent.action == Intent.ACTION_VIEW }
        }).first
        assertEquals(query, chosenBrowser.data?.getQueryParameter("q"))
        assertNull(chosenBrowser.extras)
        assertNull(resolveWebSearch(query, "org.example.removed") { intent ->
            assertEquals("A missing explicit choice never leaks the query to another app", "org.example.removed", intent.`package`)
            null
        })
        assertNull(resolveWebSearch(query, null) { null })
        assertNull(resolveWebSearch(" \n ", null) { error("Blank queries must not resolve apps") })
    }

    @Test fun launcherCannotMakeAutocompleteNetworkRequests() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val permissions = context.packageManager.getPackageInfo(context.packageName,
            android.content.pm.PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
        assertFalse("The installed app must not request direct Internet access", android.Manifest.permission.INTERNET in permissions)
    }

    @Test fun searchAppChoicePersistsAndMissingChoiceKeepsTheDraft() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val store = SettingsStore.get(context)
        val before = store.state.value
        val catalog = AppCatalog(context)
        val choices = runBlocking { catalog.webSearchApps() }
        val selected = requireNotNull(choices.firstOrNull { it.packageName != "com.google.android.googlequicksearchbox" }) {
            "Install a browser to verify selecting a search app other than Google"
        }
        assertEquals("One choice per app", choices.size, choices.map { it.packageName }.distinct().size)
        val observed = java.util.concurrent.CopyOnWriteArrayList<Intent>()
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.component?.packageName == context.packageName || intent.`package` == context.packageName) return null
                observed += Intent(intent)
                return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
            }
        }
        val ui = LauncherTestUi()
        instrumentation.addMonitor(monitor)
        try {
            assertTrue(runBlocking { store.update { it.withSetupHandled().copy(onboarded = true,
                rules = emptyMap(), schedules = emptyList(), focusSwitchPackages = emptySet(),
                voiceSearchOnSwipeUp = false, voiceWebSearchEnabled = false,
                searchAppPackage = "dev.blackwhite.missing.search") } })
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var original: Intent
                scenario.onActivity {
                    original = Intent(it.intent)
                    it.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                try {
                    ui.navigate("Home settings")
                    ui.text("App unavailable")
                    ui.navigate("Apps")
                    val query = "weather zqxv phone search"
                    ui.setText("Search apps or web", query)
                    ui.click("Search web")
                    ui.text("Automatic uses Google when available, otherwise your default search app or browser.")
                    assertTrue("A missing preference never opens a different app", observed.isEmpty())
                    ui.click("Close")
                    ui.text(query)

                    ui.navigate("Home settings")
                    ui.click("Search app")
                    ui.click(selected.label)
                    ui.await("The selected package is saved") { store.state.value.searchAppPackage == selected.packageName }
                    assertFalse("Choosing an app does not enable automatic voice web searches", store.state.value.voiceWebSearchEnabled)
                    scenario.recreate()
                    ui.awaitPage("Home settings")
                    ui.text(selected.label)
                    assertEquals(selected.packageName, store.state.value.searchAppPackage)
                    ui.click("Search app")
                    ui.click("Close")
                    assertEquals("Dismissing keeps the chosen app", selected.packageName, store.state.value.searchAppPackage)
                    assertTrue("Settings and recreation never submit a search", observed.isEmpty())

                    ui.navigate("Apps")
                    ui.setText("Search apps or web", query)
                    ui.click("Search web")
                    ui.await("The explicit search uses the selected app") { observed.size == 1 }
                    val intent = observed.single()
                    assertEquals(selected.packageName, intent.component?.packageName)
                    assertEquals(query, intent.getStringExtra(SearchManager.QUERY) ?: intent.data?.getQueryParameter("q"))
                    assertNull(intent.clipData)
                    val missing = runBlocking { catalog.webSearch(catalog.load(), query, "dev.blackwhite.missing.search") }
                    assertNull(missing)

                    ui.navigate("Home settings")
                    ui.click("Search app")
                    ui.click("Automatic")
                    ui.await("Automatic can be restored") { store.state.value.searchAppPackage == null }
                } finally { ui.restoreScenarioForClose(scenario, original) }
            }
        } finally {
            instrumentation.removeMonitor(monitor)
            assertTrue(runBlocking { store.update { before } })
        }
    }

    @Test fun queryGoesDirectlyToGoogleAndTheBrowserFallbackKeepsTheQuery() {
        assertNull(webSearchIntent(" \n\t "))
        val query = "café & tea? #☕ +/"
        val intent = requireNotNull(webSearchIntent("  $query  "))
        assertEquals(Intent.ACTION_WEB_SEARCH, intent.action)
        assertEquals(query, intent.getStringExtra(SearchManager.QUERY))
        assertEquals(setOf(SearchManager.QUERY), intent.extras?.keySet())
        assertEquals("com.google.android.googlequicksearchbox", intent.`package`)
        assertNull(intent.component)
        assertNull(intent.data)
        assertNull(googleSearchUrlIntent(" \n "))
        val fallback = requireNotNull(googleSearchUrlIntent("  $query  "))
        assertEquals(Intent.ACTION_VIEW, fallback.action)
        assertEquals("https", fallback.data?.scheme)
        assertEquals("www.google.com", fallback.data?.host)
        assertEquals("/search", fallback.data?.path)
        assertEquals(query, fallback.data?.getQueryParameter("q"))
        assertEquals(setOf("q"), fallback.data?.queryParameterNames)
    }

    @Test fun automaticSearchResolvesAnExplicitActivityWithoutAChooser() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val catalog = AppCatalog(context)
        val search = requireNotNull(runBlocking { catalog.webSearch(catalog.load(), "weather tomorrow") })
        assertNotNull(search.intent.component)
        assertEquals(search.target.packageName, search.intent.component?.packageName)
        val google = context.packageManager.resolveActivity(requireNotNull(webSearchIntent("weather tomorrow")), 0)
        if (google != null) {
            assertEquals("com.google.android.googlequicksearchbox", search.target.packageName)
            assertEquals(Intent.ACTION_WEB_SEARCH, search.intent.action)
        }
        if (search.intent.action == Intent.ACTION_WEB_SEARCH) {
            assertEquals("weather tomorrow", search.intent.getStringExtra(SearchManager.QUERY))
        } else {
            assertEquals("www.google.com", search.intent.data?.host)
            assertEquals("weather tomorrow", search.intent.data?.getQueryParameter("q"))
        }
        val requests = java.util.concurrent.CopyOnWriteArrayList<Intent>()
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.component?.packageName != search.target.packageName) return null
                requests += Intent(intent)
                return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
            }
        }
        instrumentation.addMonitor(monitor)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { assertTrue(catalog.launch(it, search.target, search.intent)) }
                assertEquals(1, requests.size)
                assertEquals(search.intent.component, requests.single().component)
                assertEquals(search.intent.action, requests.single().action)
                assertEquals(search.intent.data, requests.single().data)
                assertEquals(search.intent.getStringExtra(SearchManager.QUERY), requests.single().getStringExtra(SearchManager.QUERY))
            }
        } finally { instrumentation.removeMonitor(monitor) }
    }

    @Test fun typingFiltersAppsAndOnlyAnExplicitActionSubmitsTheQuery() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val store = SettingsStore.get(instrumentation.targetContext)
        val before = store.state.value
        val ui = LauncherTestUi()
        val camera = AppTarget("sample.camera/.Main", "sample.camera", "Camera")
        val calendar = AppTarget("sample.calendar/.Main", "sample.calendar", "Calendar")
        val searches = mutableListOf<String>()
        val launches = mutableListOf<AppTarget>()
        try {
            assertTrue(runBlocking { store.update { it.withSetupHandled() } })
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var originalIntent: Intent
                scenario.onActivity { activity ->
                    activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    originalIntent = Intent(activity.intent)
                    activity.setContent {
                        CompositionLocalProvider(LocalPalette provides Palette(Color.Black, Color.White)) {
                            AppsScreen(listOf(camera, calendar), before, false, 0,
                                onLaunch = { launches += it }, onOptions = {}, onWebSearch = { searches += it },
                                onVoiceInputConsent = {}, onMicrophoneSettings = {})
                        }
                    }
                }
                try {
                    ui.setText("Search apps or web", "  cam  ")
                    ui.text("Camera: ${camera.componentString}")
                    assertFalse(ui.hasText("Calendar: ${calendar.componentString}"))
                    assertTrue("Typing never submits a web query", searches.isEmpty())
                    assertFalse(ui.hasText("Search the web for “cam”"))
                    ui.click("Camera: ${camera.componentString}")
                    assertEquals(listOf(camera), launches)
                    assertTrue("Opening an app never submits a search", searches.isEmpty())
                    ui.setText("Search apps or web", "weather tomorrow")
                    assertFalse(ui.hasText("Search the web for “weather tomorrow”"))
                    assertFalse(ui.hasText("No apps match “weather tomorrow”."))
                    assertTrue("Typing an unmatched query never submits it", searches.isEmpty())
                    ui.automation.waitForIdle(1_000, 5_000)
                    assertTrue("An unmatched draft remains local after a typing pause", searches.isEmpty())
                    ui.click("Search web")
                    ui.await("The visible web action submits the query") { searches == listOf("weather tomorrow") }
                    ui.click("Search apps or web")
                    scenario.onActivity { activity ->
                        val input = requireNotNull(activity.currentFocus?.onCreateInputConnection(android.view.inputmethod.EditorInfo()))
                        assertTrue(input.performEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH))
                    }
                    ui.await("Keyboard Search submits the query") { searches == listOf("weather tomorrow", "weather tomorrow") }
                    ui.setText("Search apps or web", " ")
                    assertFalse(ui.hasText("Search the web for “”"))
                    assertEquals(listOf("weather tomorrow", "weather tomorrow"), searches)
                } finally { ui.restoreScenarioForClose(scenario, originalIntent) }
            }
        } finally {
            assertTrue(runBlocking { store.update { before } })
            assertEquals(before, store.state.value)
        }
    }
}
