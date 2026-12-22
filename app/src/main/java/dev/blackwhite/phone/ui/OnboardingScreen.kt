/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.blackwhite.phone.R
import dev.blackwhite.phone.domain.OnboardingGoal
import dev.blackwhite.phone.domain.SetupPermission
import dev.blackwhite.phone.domain.wakingDaysPerYear
import dev.blackwhite.phone.platform.PermissionStatus
import kotlin.math.roundToInt

private enum class IntroStep { USAGE, RESULT, GOAL }

/**
 * First run: how long, what it adds up to, and what for. The time is [measured] (minutes a day, from
 * Android's own records) once the person allows Usage access, and their own guess when they do not.
 * [onFinish] gets the chosen goals in the order picked.
 */
@Composable
fun OnboardingIntro(busy: Boolean, usageAccess: Boolean, measured: Int?, loading: Boolean,
    onAllowUsage: () -> Unit, onFinish: (List<OnboardingGoal>) -> Unit) {
    var step by rememberSaveable { mutableStateOf(IntroStep.USAGE) }
    var guessing by rememberSaveable { mutableStateOf(false) }
    var hours by rememberSaveable { mutableIntStateOf(4) }
    var goals by rememberSaveable { mutableStateOf(listOf<OnboardingGoal>()) }
    // A measured time leaves nothing to ask, so its answer becomes the first page.
    LaunchedEffect(measured) { if (measured != null && step == IntroStep.USAGE) step = IntroStep.RESULT }
    val asking = step == IntroStep.USAGE && !usageAccess && !guessing
    val canGoBack = when (step) {
        IntroStep.USAGE -> guessing && !usageAccess
        IntroStep.RESULT -> measured == null
        IntroStep.GOAL -> true
    }
    val back = {
        when (step) {
            IntroStep.USAGE -> guessing = false
            IntroStep.RESULT -> step = IntroStep.USAGE
            IntroStep.GOAL -> step = IntroStep.RESULT
        }
    }
    BackHandler(enabled = canGoBack, onBack = back)
    Column(Modifier.fillMaxSize().background(LocalPalette.current.paper).pointerInput(Unit) { detectTapGestures { } }
        .semantics { contentDescription = "Setup screen" }) {
        if (canGoBack) BackToolbar("Back", back) else Spacer(Modifier.height(48.dp))
        CenteredBody(step) {
            when (step) {
                // Nothing shows while Android's records are being read: the answer follows at once.
                IntroStep.USAGE -> if (!usageAccess || !loading && measured == null) {
                    Copy("How long are you on your phone each day?", Modifier.padding(8.dp).semantics { heading() },
                        size = 26, weight = FontWeight.Medium)
                    if (asking) Copy("Reads Android's screen time. It stays on this phone.", Modifier.padding(8.dp), size = 14)
                    else listOf(2, 4, 6, 8).forEach { choice ->
                        TextRow(if (choice == 8) "8 or more" else "$choice hours") {
                            hours = choice
                            step = IntroStep.RESULT
                        }
                    }
                }
                IntroStep.GOAL -> {
                    Copy("What do you want?", Modifier.padding(8.dp).semantics { heading() },
                        size = 26, weight = FontWeight.Medium)
                    OnboardingGoal.entries.forEach { choice ->
                        GoalRow(choice, choice in goals) {
                            goals = if (choice in goals) goals - choice else goals + choice
                        }
                    }
                }
                IntroStep.RESULT -> UsageResult(measured ?: (hours * 60))
            }
        }
        Column(Modifier.contentMargins().align(Alignment.CenterHorizontally).padding(bottom = 12.dp)) {
            when {
                asking -> {
                    Action("Show my real number", Modifier.fillMaxWidth(), selected = true, onClick = onAllowUsage)
                    Action("Guess instead", Modifier.fillMaxWidth()) { guessing = true }
                }
                step == IntroStep.RESULT -> Action("Continue", Modifier.fillMaxWidth(), selected = true) { step = IntroStep.GOAL }
                // Continue keeps its place and shows once a goal is ticked, so nothing has to explain a disabled button.
                else -> Action("Continue", Modifier.fillMaxWidth().alpha(if (goals.isEmpty()) 0f else 1f),
                    selected = true, enabled = goals.isNotEmpty() && !busy) { onFinish(goals) }
            }
        }
    }
}

/** Every goal, shown when the app is opened without being the Home screen; picking one starts it. [action] is the one other way out. */
@Composable
fun GoalListScreen(title: String, goals: List<OnboardingGoal>, busy: Boolean, onStart: (OnboardingGoal) -> Unit,
    action: String, onAction: () -> Unit, onBack: () -> Unit = onAction) {
    QuestionScreen(title, onBack, Modifier.semantics { contentDescription = "Setup screen" }, backButton = false, busy = busy,
        action = { Action(action, Modifier.fillMaxWidth(), enabled = !busy, onClick = onAction) }) {
        goals.forEach { goal -> TextRow(goal.title, enabled = !busy) { onStart(goal) } }
    }
}

/** A full-screen question: its heading and [choices] centered, [action] fixed below, and Back on top unless [backButton] is off. */
@Composable
fun QuestionScreen(title: String, onBack: () -> Unit, modifier: Modifier = Modifier, backButton: Boolean = true, busy: Boolean = false,
    action: @Composable ColumnScope.() -> Unit, choices: @Composable ColumnScope.() -> Unit) {
    BackHandler(enabled = !busy, onBack = onBack)
    Column(modifier.fillMaxSize().background(LocalPalette.current.paper).pointerInput(Unit) { detectTapGestures { } }) {
        if (backButton) BackToolbar("Back", onBack)
        CenteredBody(title) {
            Copy(title, Modifier.padding(8.dp).semantics { heading() }, size = 26, weight = FontWeight.Medium)
            choices()
        }
        Column(Modifier.contentMargins().align(Alignment.CenterHorizontally).padding(bottom = 12.dp), content = action)
    }
}

/** A scrolling page body that centers short content in the space it has, the way Home centers favorites. */
@Composable
private fun ColumnScope.CenteredBody(page: Any, content: @Composable ColumnScope.() -> Unit) {
    val scroll = key(page) { rememberScrollState() }
    BoxWithConstraints(Modifier.weight(1f).contentMargins().align(Alignment.CenterHorizontally)) {
        Column(Modifier.fillMaxWidth().verticalScroll(scroll).heightIn(min = maxHeight).padding(vertical = 12.dp),
            verticalArrangement = Arrangement.Center, content = content)
    }
}

/** A goal that can be ticked. */
@Composable
private fun GoalRow(goal: OnboardingGoal, picked: Boolean, onToggle: () -> Unit) {
    val p = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    Row(Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp)
        .background(if (pressed || focused) p.surface else p.paper, shape)
        .then(if (focused) Modifier.border(1.dp, p.ink, shape) else Modifier)
        .onFocusChanged { focused = it.isFocused }
        .toggleable(value = picked, interactionSource = interaction, indication = null, role = Role.Checkbox,
            onValueChange = { onToggle() })
        .padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        CheckMark(picked)
        Copy(goal.title, Modifier.weight(1f), size = 18)
    }
}

/**
 * Counts up what this much time a day adds up to. Android's animation scale applies, so with
 * animations off the result shows at once.
 */
@Composable
private fun UsageResult(minutesPerDay: Int) {
    val days = wakingDaysPerYear(minutesPerDay)
    val daily = duration(minutesPerDay * 60_000L)
    val counted = remember { Animatable(0f) }
    LaunchedEffect(days) { counted.animateTo(days.toFloat(), tween(1600, easing = EaseOutCubic)) }
    Column(Modifier.clearAndSetSemantics { contentDescription = "$daily a day is $days waking days a year." }) {
        Copy("$daily a day is", Modifier.padding(8.dp), size = 18)
        Copy(counted.value.roundToInt().toString(), Modifier.padding(horizontal = 8.dp), size = 72, weight = FontWeight.Medium)
        Copy("waking days a year", Modifier.padding(8.dp), size = 26, weight = FontWeight.Medium)
    }
}

@Composable
fun OnboardingScreen(step: SetupPermission, restoring: Boolean, busy: Boolean,
    onAllow: () -> Unit, onSkip: () -> Unit,
    focusConsent: Boolean = false, permissions: PermissionStatus? = null) {
    val recovering = step == SetupPermission.APP_LIMITS && focusConsent
    val connected = permissions?.serviceConnected == true
    val title = when (step) {
        SetupPermission.HOME -> "A simpler Home"
        SetupPermission.USAGE -> "See where your time goes"
        SetupPermission.APP_LIMITS -> when {
            !recovering -> "Time for other things"
            connected -> "App blocking is ready"
            permissions?.accessibilityEnabled == true -> "Reconnect app blocking"
            else -> "Restore app blocking"
        }
        SetupPermission.DO_NOT_DISTURB -> "A little quiet"
    }
    val purpose = when (step) {
        SetupPermission.HOME -> "Your everyday apps, without the clutter."
        SetupPermission.USAGE -> "See how long you spend in each app."
        SetupPermission.APP_LIMITS -> if (recovering) "Your app limits, schedules and Focus choices are saved." else "Stop distracting apps when your time is up."
        SetupPermission.DO_NOT_DISTURB -> "Fewer interruptions when you need to focus."
    }
    val instruction = when (step) {
        SetupPermission.HOME -> "You can switch back anytime."
        SetupPermission.USAGE -> "Allow Usage access. Your usage data stays on this phone."
        SetupPermission.APP_LIMITS -> when {
            recovering && connected -> "Accessibility is connected. Your saved app blocking choices can work again."
            recovering && permissions?.accessibilityEnabled == true -> "Accessibility access is allowed, but Android has not connected the service. Open Accessibility settings and turn Black&White off and on again to reconnect."
            recovering -> "Accessibility access is off. Allow Black&White in Android Accessibility settings to resume app blocking."
            else -> "Uses Android Accessibility to read foreground app and window identifiers on this phone. These identifiers are processed locally and are not sent anywhere.\n\nWhen a daily limit, schedule or Focus app block applies, it leaves that app and opens Black&White with an explanation. Return home opens your chosen Android home app. Daily limits and schedules also work with Focus off.\n\nScreen content is not read for app limits. Feed blocking asks separately. You can turn Accessibility access off anytime."
        }
        SetupPermission.DO_NOT_DISTURB -> "Allowed calls still ring. Notifications stay on until you use the Focus switch."
    }
    val action = when (step) {
        SetupPermission.HOME -> "Choose Black&White as your launcher"
        SetupPermission.USAGE -> "Open usage access settings"
        SetupPermission.APP_LIMITS -> when {
            recovering && connected -> "Continue"
            recovering -> "Open Accessibility settings"
            connected -> "I agree · Continue"
            else -> "I agree · Open system settings"
        }
        SetupPermission.DO_NOT_DISTURB -> "Open Do Not Disturb access"
    }
    val illustration = when (step) {
        SetupPermission.HOME -> R.drawable.onboarding_home
        SetupPermission.USAGE -> R.drawable.onboarding_usage
        SetupPermission.APP_LIMITS -> R.drawable.onboarding_limits
        SetupPermission.DO_NOT_DISTURB -> R.drawable.onboarding_quiet
    }
    PermissionSetupScreen(title, purpose, action, illustration, restoring && step != SetupPermission.APP_LIMITS, busy, onAllow, onSkip,
        showAccessibilityTutorial = step == SetupPermission.APP_LIMITS && !connected) {
        Copy(instruction, Modifier.padding(8.dp), size = 14)
    }
}

@Composable
internal fun FeedPermissionScreen(permissions: PermissionStatus, consented: Boolean, showSupport: Boolean,
    busy: Boolean, onAllow: () -> Unit, onSkip: () -> Unit, onSourceCode: () -> Unit) {
    val connected = permissions.serviceConnected
    val purpose = when {
        connected && consented -> "Android Accessibility is ready to block feeds."
        connected -> "Android Accessibility is on. We need your permission to use it for feed blocking."
        permissions.accessibilityEnabled -> "Android Accessibility is on but disconnected. Reconnect Black&White Phone in settings to block feeds."
        else -> "We need Android Accessibility permission to close feeds for you."
    }
    val action = when {
        connected && consented -> "Enable feed blocking"
        connected -> "I agree · Enable feed blocking"
        consented -> "Open Accessibility settings"
        else -> "I agree · Open system settings"
    }
    PermissionSetupScreen("Block infinite feeds", purpose, action, illustration = null, restoring = false,
        busy = busy, onAllow = onAllow, onSkip = onSkip, showAccessibilityTutorial = !connected) {
        FeedDisclosureSection("Your privacy") {
            Copy("We check app, window and control IDs to spot feeds. These IDs stay on your phone. " +
                "We never read or save messages, feed text or videos.", size = 14)
        }
        TextRow("Our app is open source",
            "Anyone can see how we use this permission and improve the code on GitHub.",
            enabled = !busy, onClick = onSourceCode)
        FeedDisclosureSection("How blocking works") {
            Copy("We use Back or Home to exit Reels, Shorts, Spotlight and supported TikTok feeds. " +
                "App updates can affect detection.", size = 14)
            if (showSupport) {
                Copy("After three active days, a blocked feed may open Support instead. " +
                    "You can skip it. Completed steps stay hidden.", size = 14)
            }
            Copy("To stop blocking, type one passage in the app or turn off Accessibility in Android settings.", size = 14)
        }
    }
}

@Composable
private fun FeedDisclosureSection(title: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Copy(title, Modifier.semantics { heading() }, weight = FontWeight.Medium)
        content()
    }
}

@Composable
private fun PermissionSetupScreen(title: String, purpose: String, action: String,
    illustration: Int?, restoring: Boolean, busy: Boolean, onAllow: () -> Unit, onSkip: () -> Unit,
    showAccessibilityTutorial: Boolean, details: @Composable () -> Unit) {
    val palette = LocalPalette.current
    val scroll = key(title) { rememberScrollState() }
    BackHandler(enabled = !busy, onBack = onSkip)
    Column(Modifier.fillMaxSize().background(palette.paper).pointerInput(title) { detectTapGestures { } }
        .semantics { contentDescription = "Permission setup screen" }) {
        BackToolbar("Back", onSkip)
        Column(Modifier.weight(1f).contentMargins().align(Alignment.CenterHorizontally)
            .verticalScroll(scroll).padding(vertical = 12.dp)) {
            if (illustration != null && !showAccessibilityTutorial) {
                val imageColors = ColorMatrix().apply { setToSaturation(0f) }
                Image(painterResource(illustration), contentDescription = null,
                    modifier = Modifier.fillMaxWidth().height(180.dp), colorFilter = ColorFilter.colorMatrix(imageColors))
            }
            Copy(title, Modifier.padding(8.dp).semantics { heading() }, size = 26, weight = FontWeight.Medium)
            if (restoring) Copy("Access is off. Allow it again to use this feature.", Modifier.padding(8.dp))
            Copy(purpose, Modifier.padding(8.dp))
            if (showAccessibilityTutorial) AccessibilityTutorial(enabled = !busy)
            details()
        }
        Column(Modifier.contentMargins().align(Alignment.CenterHorizontally).padding(bottom = 12.dp)) {
            Action(if (busy) "Please wait…" else action, Modifier.fillMaxWidth(),
                selected = true, enabled = !busy, onClick = onAllow)
            Action("Not now", Modifier.fillMaxWidth(), enabled = !busy, onClick = onSkip)
        }
    }
}
