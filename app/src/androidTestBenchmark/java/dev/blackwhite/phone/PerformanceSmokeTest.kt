/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.accessibilityservice.AccessibilityService
import android.app.ActivityManager
import android.app.KeyguardManager
import android.app.UiAutomation
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.PowerManager
import android.os.SystemClock
import android.view.FrameMetrics
import android.view.Window
import android.view.accessibility.AccessibilityNodeInfo
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import dev.blackwhite.phone.platform.FocusPermissions
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Native in-process measurements, deliberately separate from debug functional tests. */
@RunWith(AndroidJUnit4::class)
class PerformanceSmokeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val automation get() = requireNotNull(instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES))
    private val controls = LauncherTestUi()
    private val touchNavigation = InstrumentationRegistry.getArguments().getString("touchNavigation") == "true"

    @Test fun warmNavigationFrameDurations() {
        val report = environment()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            prepareHome(scenario)
            val destinations = listOf("Apps", "Detox", "Progress", "Settings", "Home")
            var warmupTransitions = 0
            repeat(2) { destinations.forEach { warmupTransitions += navigate(it) } }
            val samples = ConcurrentLinkedQueue<FrameSample>()
            val firstDraws = AtomicInteger()
            val droppedReports = AtomicInteger()
            val thread = HandlerThread("frame-metrics-smoke").apply { start() }
            val handler = Handler(thread.looper)
            var refreshRate = 0f
            var attached = false
            val listener = Window.OnFrameMetricsAvailableListener { _, metrics, dropped ->
                droppedReports.addAndGet(dropped)
                if (metrics.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 1L) firstDraws.incrementAndGet()
                else samples.add(FrameSample(
                    metrics.getMetric(FrameMetrics.TOTAL_DURATION),
                    if (Build.VERSION.SDK_INT >= 31) metrics.getMetric(FrameMetrics.DEADLINE) else -1L,
                    metrics.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION),
                    metrics.getMetric(FrameMetrics.DRAW_DURATION),
                    if (Build.VERSION.SDK_INT >= 31) metrics.getMetric(FrameMetrics.GPU_DURATION) else -1L,
                ))
            }
            try {
                scenario.onActivity {
                    refreshRate = it.window.decorView.display?.refreshRate ?: 0f
                    it.window.addOnFrameMetricsAvailableListener(listener, handler)
                    attached = true
                }
                val started = SystemClock.elapsedRealtime()
                var measuredTransitions = 0
                repeat(10) { destinations.forEach { measuredTransitions += navigate(it) } }
                instrumentation.waitForIdleSync()
                scenario.onActivity { it.window.removeOnFrameMetricsAvailableListener(listener) }
                attached = false
                val flushed = CountDownLatch(1)
                handler.post { flushed.countDown() }
                assertTrue("Frame callbacks must finish", flushed.await(5, TimeUnit.SECONDS))
                val frames = samples.toList().filter { it.totalNs > 0 }
                val durations = frames.map { it.totalNs }.sorted()
                val periodNs = if (refreshRate > 0) (1_000_000_000.0 / refreshRate).toLong() else 0L
                report.put("measurement", "50 destination visits through public Home/Settings routes after 10 warmup visits")
                    .put("destinationVisits", 50).put("routeTransitions", measuredTransitions)
                    .put("warmupDestinationVisits", 10).put("warmupRouteTransitions", warmupTransitions)
                    .put("destinations", JSONArray(destinations))
                    .put("wallDurationMs", SystemClock.elapsedRealtime() - started)
                    .put("refreshRateHz", refreshRate.toDouble()).put("frameCount", frames.size)
                    .put("excludedFirstDrawFrames", firstDraws.get()).put("droppedMetricReports", droppedReports.get())
                    .put("totalDurationMs", JSONObject().put("p50", percentile(durations, 0.50))
                        .put("p90", percentile(durations, 0.90)).put("p95", percentile(durations, 0.95))
                        .put("p99", percentile(durations, 0.99)).put("max", durations.lastOrNull()?.div(1_000_000.0)))
                    .put("framesAtOrOverDeadline", frames.count { it.deadlineNs > 0 && it.totalNs >= it.deadlineNs })
                    .put("framesWithDeadline", frames.count { it.deadlineNs > 0 })
                    .put("framesOverRefreshPeriod", frames.count { periodNs > 0 && it.totalNs > periodNs })
                    .put("samples", JSONArray(frames.map { JSONObject().put("totalNs", it.totalNs)
                        .put("deadlineNs", it.deadlineNs).put("layoutNs", it.layoutNs)
                        .put("drawNs", it.drawNs).put("gpuNs", it.gpuNs) }))
                    .put("limitations", "One warmed physical device under instrumentation; not cold startup, a cross-device SLA, or compositor/energy measurement.")
                writeReport("warm-navigation", report)
                assertTrue("Navigation must produce enough measured frames", frames.size >= 30)
            } finally {
                if (attached) scenario.onActivity { it.window.removeOnFrameMetricsAvailableListener(listener) }
                thread.quitSafely()
                thread.join(5_000)
            }
        }
    }

    @Test fun stoppedActivityTwoMinuteProcessCpuObservation() {
        val report = environment()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            prepareHome(scenario)
            assertFalse("CPU observation must return to the existing default Home", FocusPermissions(context).snapshot().isDefaultHome)
            lateinit var observedActivity: MainActivity
            scenario.onActivity { observedActivity = it }
            try {
                assertTrue("Use Android's normal Home action", automation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME))
                controls.await("Benchmark Activity stops behind the existing default Home") { scenario.state == Lifecycle.State.CREATED }
                instrumentation.waitForIdleSync()
                SystemClock.sleep(2_000)
                val importanceBefore = processImportance()
                val interactiveBefore = context.getSystemService(PowerManager::class.java).isInteractive
                val started = SystemClock.elapsedRealtime()
                val cpuBefore = Process.getElapsedCpuTime()
                SystemClock.sleep(120_000)
                val cpuMs = Process.getElapsedCpuTime() - cpuBefore
                val elapsedMs = SystemClock.elapsedRealtime() - started
                report.put("measurement", "process CPU after normal Home action stops the app Activity; test thread sleeps for 120 seconds")
                    .put("wallDurationMs", elapsedMs).put("processCpuMs", cpuMs)
                    .put("cpuPercentOfOneCore", cpuMs * 100.0 / elapsedMs)
                    .put("activityState", scenario.state.name).put("processImportanceBefore", importanceBefore)
                    .put("processImportanceAfter", processImportance())
                    .put("screenInteractiveBefore", interactiveBefore)
                    .put("screenInteractiveAfter", context.getSystemService(PowerManager::class.java).isInteractive)
                    .put("limitations", "Includes instrumentation overhead; instrumentation keeps the process alive. The original default Home stays selected and is not captured. Screen state is observed, not controlled, and normal OS background eviction is not tested. CPU time is not battery percent/hour or an energy measurement. Focus permission state is recorded, not enabled by this test.")
                writeReport("stopped-activity-cpu", report)
                assertEquals(Lifecycle.State.CREATED, scenario.state)
                assertTrue("Observation must cover two minutes", elapsedMs >= 120_000)
                assertTrue("Process CPU clock must be monotonic", cpuMs >= 0)
            } finally {
                instrumentation.runOnMainSync { if (!observedActivity.isDestroyed) observedActivity.finish() }
                controls.await("The stopped benchmark Activity is destroyed before Scenario cleanup") {
                    scenario.state == Lifecycle.State.DESTROYED
                }
            }
        }
    }

    private fun environment(): JSONObject {
        assertTrue("Use -Pbwp.testBuildType=benchmark, not the debug build", context.packageName.endsWith(".benchmark"))
        assertEquals("Optimized target must be nondebuggable", 0, context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE)
        val permissions = FocusPermissions(context).snapshot()
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        return JSONObject().put("capturedAtMillis", System.currentTimeMillis()).put("model", Build.MODEL)
            .put("manufacturer", Build.MANUFACTURER).put("sdk", Build.VERSION.SDK_INT)
            .put("package", context.packageName).put("buildType", "benchmark")
            .put("navigationInput", if (touchNavigation) "Home Open apps accessibility action; UiAutomation touchscreen DOWN/UP through other public routes; native accessibility scrolling when required"
                else "Home Open apps accessibility action; Accessibility ACTION_CLICK through other public routes; native accessibility scrolling when required")
            .put("verifiedExclusiveScreenLandmarks", true)
            .put("debuggable", false).put("r8AndResourceShrinking", "inherits release build configuration")
            .put("fontScale", context.resources.configuration.fontScale.toDouble())
            .put("widthDp", context.resources.configuration.screenWidthDp)
            .put("heightDp", context.resources.configuration.screenHeightDp)
            .put("batteryPlugged", battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1))
            .put("batteryStatus", battery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1))
            .put("batteryTemperatureTenthsC", battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1))
            .put("usageAccess", permissions.usageAccess).put("accessibilityEnabled", permissions.accessibilityEnabled)
            .put("focusServiceConnected", permissions.serviceConnected).put("defaultHome", permissions.isDefaultHome)
    }

    private fun prepareHome(scenario: ActivityScenario<MainActivity>) {
        instrumentation.waitForIdleSync()
        val deadline = SystemClock.elapsedRealtime() + 10_000
        while (!onboardingVisible() && !listOf("Home", "Apps", "Settings", "Detox", "Progress").any(controls::isPage)) {
            if (SystemClock.elapsedRealtime() >= deadline) {
                val readiness = readinessFailure(scenario)
                writeReport("startup-readiness-failure", readiness)
                fail("First app frame must expose onboarding or Home; own-device state: $readiness")
            }
            SystemClock.sleep(100)
        }
        if (onboardingVisible()) controls.click("Start with an empty home")
        navigate("Home")
        SystemClock.sleep(1_500)
    }

    private fun onboardingVisible() = findText("Make room.") != null ||
        findText("Start with an empty home") != null

    /** Device flags and our own window only; never reads another app's text. */
    private fun readinessFailure(scenario: ActivityScenario<MainActivity>): JSONObject {
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        val root = automation.rootInActiveWindow
        val report = JSONObject().put("capturedAtMillis", System.currentTimeMillis())
            .put("model", Build.MODEL).put("sdk", Build.VERSION.SDK_INT)
            .put("package", context.packageName)
            .put("deviceLocked", keyguard.isDeviceLocked)
            .put("keyguardLocked", keyguard.isKeyguardLocked)
            .put("keyguardSecure", keyguard.isKeyguardSecure)
            .put("screenInteractive", context.getSystemService(PowerManager::class.java).isInteractive)
            .put("activeRootAvailable", root != null)
            .put("activeRootIsTarget", root?.packageName?.toString() == context.packageName)
        try {
            report.put("scenarioState", scenario.state.name)
        } catch (error: RuntimeException) {
            report.put("scenarioStateError", error.javaClass.name)
        }
        val activities = JSONArray()
        try {
            instrumentation.runOnMainSync {
                val monitor = ActivityLifecycleMonitorRegistry.getInstance()
                for (stage in Stage.values()) {
                    for (activity in monitor.getActivitiesInStage(stage)) {
                        if (activity is MainActivity && activity.packageName == context.packageName) {
                            activities.put(JSONObject().put("class", activity.javaClass.name)
                                .put("lifecycle", stage.name).put("windowFocus", activity.hasWindowFocus())
                                .put("decorAttached", activity.window.decorView.isAttachedToWindow)
                                .put("decorShown", activity.window.decorView.isShown)
                                .put("finishing", activity.isFinishing).put("destroyed", activity.isDestroyed))
                        }
                    }
                }
            }
        } catch (error: RuntimeException) {
            report.put("activityDiagnosticError", error.javaClass.name)
        }
        return report.put("ownActivities", activities)
    }

    private fun navigate(destination: String): Int {
        val transitions = controls.navigate(destination, useTouch = touchNavigation)
        SystemClock.sleep(350)
        controls.awaitPage(destination)
        return transitions
    }

    private fun findText(text: String): AccessibilityNodeInfo? {
        val ui = automation
        if (Build.VERSION.SDK_INT >= 34) ui.clearCache()
        val root = ui.rootInActiveWindow ?: return null
        if (root.packageName?.toString() != context.packageName) return null
        return descendants(root).firstOrNull { node ->
            node.isVisibleToUser && (node.text?.toString() == text || node.contentDescription?.toString() == text)
        }
    }

    private fun descendants(node: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
        yield(node)
        for (index in 0 until node.childCount) node.getChild(index)?.let { yieldAll(descendants(it)) }
    }

    private fun percentile(sorted: List<Long>, fraction: Double): Double? =
        sorted.getOrNull((kotlin.math.ceil(sorted.size * fraction).toInt() - 1).coerceAtLeast(0))?.div(1_000_000.0)

    private fun processImportance() = ActivityManager.RunningAppProcessInfo().also(ActivityManager::getMyMemoryState).importance

    private fun writeReport(name: String, report: JSONObject) {
        val supplied = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        val directory = if (supplied != null) File(supplied, "performance-smoke") else
            requireNotNull(context.getExternalFilesDir("performance-smoke"))
        assertTrue(directory.isDirectory || directory.mkdirs())
        val file = File(directory, "$name.json")
        file.writeText(report.toString(2))
        instrumentation.sendStatus(0, Bundle().apply { putString("performance_smoke_$name", file.absolutePath) })
    }

    private data class FrameSample(val totalNs: Long, val deadlineNs: Long, val layoutNs: Long, val drawNs: Long, val gpuNs: Long)
}
