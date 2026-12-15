/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone

import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*

/** Only public native UI can change the role; the exact previous component is retained. */
internal class NativeHomeController(private val ui: LauncherTestUi) {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val packageManager get() = context.packageManager
    private val homes = packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
    val original = requireNotNull(resolvedHome()) { "A concrete original default Home is required for reversible testing" }
    val qa = ComponentName(context, MainActivity::class.java)
    private val originalLabel: String
    private val qaLabel: String
    private val role = requireNotNull(context.getSystemService(RoleManager::class.java))
    val settingsPackage = systemHandler(Intent(Settings.ACTION_HOME_SETTINGS))
    val rolePackage = systemHandler(role.createRequestRoleIntent(RoleManager.ROLE_HOME))
    private val positiveLabels = mutableSetOf("Set as default", "Instellen als standaard", "Als standaard instellen", "Standaard instellen")

    init {
        assertTrue("Original Home must be a concrete installed HOME activity", homes.any {
            ComponentName(it.activityInfo.packageName, it.activityInfo.name) == original
        })
        assertNotEquals("QA must not already be the original default Home", qa, original)
        assertEquals("Original Home resolution must be unambiguous", original, resolvedHome())
        originalLabel = uniqueLabel(original)
        qaLabel = uniqueLabel(qa)
        assertTrue("Native Home role request must be available", role.isRoleAvailable(RoleManager.ROLE_HOME))
        val nativeResources = packageManager.getResourcesForApplication(rolePackage)
        val language = nativeResources.configuration.locales[0].language
        assertTrue("Only bounded English/Dutch native confirmation is supported", language in setOf("en", "nl"))
        val nativePositive = nativeResources.getIdentifier("request_role_set_as_default", "string", rolePackage)
        if (nativePositive != 0) positiveLabels += nativeResources.getString(nativePositive)
    }

    fun preflightRestoration() {
        context.startActivity(Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        awaitChoice(settingsPackage, originalLabel)
        assertEquals(original, resolvedHome())
    }

    fun awaitRestorationChoice() { awaitChoice(settingsPackage, originalLabel) }

    fun cancelRequest() {
        awaitChoice(rolePackage, qaLabel)
        awaitPositive(enabled = false)
        ui.await("Cancel the verified native Home request") {
            val matches = visibleNodes(rolePackage).filter { node ->
                node.viewIdResourceName == "android:id/button2" && node.className?.toString()?.endsWith("Button") == true &&
                    node.text?.toString() in setOf("Cancel", "Annuleren") && node.isEnabled && node.isClickable &&
                    node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_CLICK }
            }
            assertTrue("Refuse ambiguous native cancellation", matches.size <= 1)
            matches.singleOrNull()?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        }
        ui.text("A simpler Home")
        ui.click("Not now")
        ui.awaitPage("Home settings")
        assertEquals("Cancelling must retain the previous Home", original, resolvedHome())
        assertFalse(role.isRoleHeld(RoleManager.ROLE_HOME))
    }

    fun confirmRequest() {
        awaitPositive(enabled = false)
        clickChoice(rolePackage, qaLabel)
        val positive = awaitPositive(enabled = true)
        assertTrue("Confirm only the verified native Home role request", positive.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        ui.await("QA must actually become the default Home") { role.isRoleHeld(RoleManager.ROLE_HOME) && resolvedHome() == qa }
    }

    fun restore() {
        if (resolvedHome() != original) {
            context.startActivity(Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            clickChoice(settingsPackage, originalLabel)
            ui.await("Restore the exact original default Home") { resolvedHome() == original }
        }
        assertEquals("The original Home component must be restored", original, resolvedHome())
    }

    fun resolvedHome(): ComponentName? = packageManager.resolveActivity(
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY,
    )?.activityInfo?.let { ComponentName(it.packageName, it.name) }

    fun openQa() {
        context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        ui.await("QA app must be foreground") {
            val automation = ui.automation
            if (Build.VERSION.SDK_INT >= 34) automation.clearCache()
            automation.rootInActiveWindow?.packageName?.toString() == context.packageName
        }
        instrumentation.waitForIdleSync()
    }

    fun addFailureDiagnostics(evidence: JSONObject) {
        val active = ui.automation.rootInActiveWindow?.packageName?.toString()
        evidence.put("failureActivePackage", active)
        if (active in setOf(settingsPackage, rolePackage)) {
            val visible = visibleNodes(active!!)
            evidence.put("nativeButtons", JSONArray(visible.filter { it.className?.toString()?.endsWith("Button") == true }.map {
                JSONObject().put("resourceId", it.viewIdResourceName).put("text", it.text?.toString())
                    .put("enabled", it.isEnabled).put("clickable", it.isClickable)
            })).put("qaChoiceIds", JSONArray(visible.filter { it.text?.toString() == qaLabel || it.contentDescription?.toString() == qaLabel }
                .mapNotNull { it.viewIdResourceName }.distinct()))
        }
    }

    fun visibleNodes(packageName: String): List<AccessibilityNodeInfo> {
        val automation = ui.automation
        if (Build.VERSION.SDK_INT >= 34) automation.clearCache()
        val root = automation.rootInActiveWindow?.takeIf { it.packageName?.toString() == packageName } ?: return emptyList()
        val result = mutableListOf<AccessibilityNodeInfo>()
        fun visit(node: AccessibilityNodeInfo) {
            if (node.isVisibleToUser) result += node
            for (index in 0 until node.childCount) node.getChild(index)?.let(::visit)
        }
        visit(root)
        return result
    }

    private fun uniqueLabel(component: ComponentName): String {
        val own = homes.single { ComponentName(it.activityInfo.packageName, it.activityInfo.name) == component }
        val label = own.loadLabel(packageManager).toString()
        assertEquals("Refuse ambiguous native Home label '$label'", 1, homes.count { it.loadLabel(packageManager).toString() == label })
        return label
    }

    private fun systemHandler(intent: Intent): String {
        val activity = requireNotNull(packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo)
        assertTrue("Native Home controls must resolve to a system app", activity.applicationInfo.flags and
            (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0)
        return activity.packageName
    }

    private fun choice(packageName: String, label: String): AccessibilityNodeInfo? {
        val targets = visibleNodes(packageName).filter { it.text?.toString() == label || it.contentDescription?.toString() == label }
            .mapNotNull { node -> generateSequence(node) { it.parent }.take(6).firstOrNull {
                it.isVisibleToUser && it.isEnabled && it.isClickable && it.actionList.any { action -> action.id == AccessibilityNodeInfo.ACTION_CLICK }
            } }.distinct()
        assertTrue("Refuse ambiguous native Home choice '$label'", targets.size <= 1)
        return targets.singleOrNull()
    }

    private fun awaitChoice(packageName: String, label: String): AccessibilityNodeInfo {
        var result: AccessibilityNodeInfo? = null
        ui.await("Verified native Home choice '$label'") { result = choice(packageName, label); result != null }
        return result!!
    }

    private fun clickChoice(packageName: String, label: String) {
        ui.await("Select verified native Home choice '$label'") {
            choice(packageName, label)?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        }
    }

    private fun awaitPositive(enabled: Boolean): AccessibilityNodeInfo {
        var result: AccessibilityNodeInfo? = null
        ui.await("Recognized native Home confirmation") {
            val matches = visibleNodes(rolePackage).filter { node -> node.className?.toString()?.endsWith("Button") == true &&
                node.text?.toString() in positiveLabels && (!enabled || node.isEnabled) }
            assertTrue("Refuse ambiguous native confirmation", matches.size <= 1)
            result = matches.singleOrNull()
            result != null
        }
        return result!!
    }
}
