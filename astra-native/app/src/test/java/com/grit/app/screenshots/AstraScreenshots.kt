package com.grit.app.screenshots

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.printToString
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.grit.app.AppLimits
import com.grit.app.nativepreview.MainActivity
import com.grit.app.nativepreview.TimesUpActivity
import com.grit.app.nativepreview.data.AppState
import com.grit.app.nativepreview.data.AstraStore
import com.grit.app.nativepreview.data.LocalPrefs
import com.grit.app.nativepreview.data.NewCommitment
import com.grit.app.nativepreview.data.TrackingType
import com.grit.app.nativepreview.data.todayKey
import com.grit.app.nativepreview.ui.AppLoading
import com.grit.app.nativepreview.ui.AstraDark
import com.grit.app.nativepreview.ui.AstraLight
import com.grit.app.nativepreview.ui.LaunchGate
import com.grit.app.nativepreview.ui.LocalAstraColors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

/**
 * Visual baseline capture (not an assertion suite). Drives the real app through its screens and
 * states and records full-window screenshots, including sheets and dialogs. Opt-in only:
 * `./gradlew :app:testPreviewDebugUnitTest -Pscreenshots=baseline` writes to `screenshots/baseline/`.
 *
 * Data and dates come from the real clock, so day labels differ between runs.
 * Robolectric renders on the JVM: fonts, blur and shadows can differ from a physical device, and
 * Glass Effect is captured off (see captureScreens).
 */
private val outRoot get() = File(System.getProperty("astra.screenshots.dir") ?: "build/astra-screenshots")

@OptIn(ExperimentalRoborazziApi::class)
private fun capture(dir: File, name: String) {
    val density = ApplicationProvider.getApplicationContext<Application>().resources.displayMetrics.density
    // Normalise every set to 1.5 px per dp so images stay comparable and reasonably small.
    val options = RoborazziOptions(recordOptions = RoborazziOptions.RecordOptions(resizeScale = (1.5 / density).coerceAtMost(1.0)))
    dir.mkdirs()
    captureScreenRoboImage(File(dir, "$name.png").path, options)
}

@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class AstraScreens(private val size: String, private val dark: Boolean, private val fontScale: Float = 1f,
    /** Landscape: Today never reaches idle in Robolectric after switching to the Duration tab (baseline finding), so timer shots are skipped. */
    private val skipTimer: Boolean = false) {
    @get:Rule val rule = createEmptyComposeRule()
    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()
    private val store get() = AstraStore.get(ctx)
    private val prefs get() = LocalPrefs.get(ctx)
    private val dir get() = File(outRoot, "$size-${if (dark) "deep" else "daylight"}")
    private var index = 0

    private fun shot(name: String) {
        rule.waitForIdle()
        index++
        capture(dir, "%02d-%s".format(index, name))
    }

    // Navigation helpers mirror AppRegressionTest.
    private fun waitFor(ms: Long = 15_000, cond: () -> Boolean) {
        try { rule.waitUntil(ms) { cond() } } catch (e: Throwable) { println(rule.onRoot().printToString(Int.MAX_VALUE)); throw e }
    }
    private fun waitText(t: String) = waitFor { rule.onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun SemanticsNodeInteraction.scrollIfNested(): SemanticsNodeInteraction {
        var p = fetchSemanticsNode().parent
        while (p != null) { if (SemanticsActions.ScrollBy in p.config) return performScrollTo(); p = p.parent }
        return this
    }
    // Semantic click, not touch injection: content scrolled under the floating nav would otherwise send the tap to a tab.
    private fun click(t: String) = action(hasText(t, substring = true))
    private fun action(m: SemanticsMatcher) {
        waitFor { rule.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(m)[0].scrollIfNested().performSemanticsAction(SemanticsActions.OnClick); rule.waitForIdle()
    }
    private fun desc(d: String, substring: Boolean = false) = action(hasContentDescription(d, substring = substring))
    private fun role(label: String, r: Role) = hasText(label).and(SemanticsMatcher.expectValue(SemanticsProperties.Role, r))
    private fun go(label: String) = action(role(label, Role.Tab))
    private fun button(label: String) {
        val m = role(label, Role.Button)
        waitFor { rule.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(m)[0].scrollIfNested().performSemanticsAction(SemanticsActions.OnClick); rule.waitForIdle()
    }
    /** Scrolls a button into view with the clock running, then taps it with the clock paused (for mid-animation shots). */
    private fun tapPaused(label: String) {
        val m = role(label, Role.Button)
        waitFor { rule.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(m)[0].scrollIfNested(); rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.onAllNodes(m)[0].performSemanticsAction(SemanticsActions.OnClick)
    }
    private fun scrollTo(t: String) { waitText(t); rule.onAllNodesWithText(t, substring = true)[0].scrollIfNested(); rule.waitForIdle() }

    @Test fun captureScreens() {
        if (fontScale != 1f) RuntimeEnvironment.setFontScale(fontScale)
        if (dark) prefs.themeCache = "dark"
        // Robolectric's native Skia cannot compile the Kyant lens shader ("cannot swizzle value of type
        // 'shader'"), so every set is captured with Glass Effect off. Glass-on rendering is device-only.
        prefs.setAppearance(prefs.appearance.value.copy(glassEnabled = false))

        // ---- launch overlay, captured mid-animation
        rule.mainClock.autoAdvance = false
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        rule.mainClock.advanceTimeBy(900)
        shot("launch")
        rule.mainClock.autoAdvance = true
        waitFor { LaunchGate.finished }
        runBlocking { store.awaitLoaded(); if (dark) store.updateSettings { it.copy(theme = "dark") } }

        // ---- onboarding
        waitFor { rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
        shot("welcome")
        rule.onNode(hasSetTextAction()).performTextInput("Avery")
        shot("welcome-name-entered")
        desc("Continue"); waitText("Avery,")

        // ---- empty states
        waitText("Begin your journey."); shot("today-empty")
        go("Commitments"); shot("commitments-empty")
        go("Progress"); shot("progress-empty")
        go("Shield"); waitText("DISTRACTION BLOCKERS"); shot("shield-permissions-missing")
        scrollTo("Add app limit"); shot("shield-app-limits-empty")

        // ---- settings
        desc("Settings"); waitText("APPEARANCE"); shot("settings")
        click("APPEARANCE"); shot("settings-appearance")
        click("REMINDERS"); scrollTo("REMINDERS"); shot("settings-reminders")
        click("DAILY REFRESH"); scrollTo("DAILY REFRESH"); shot("settings-daily-refresh")

        // ---- new commitment form, validation, creation toast
        go("Today"); click("New commitment")
        waitFor { rule.onAllNodes(hasContentDescription("Commitment Name")).fetchSemanticsNodes().isNotEmpty() }
        shot("new-commitment")
        button("Start Commitment"); shot("new-commitment-validation")
        rule.onNode(hasSetTextAction().and(hasContentDescription("Commitment Name"))).performTextInput("Study")
        tapPaused("Start Commitment")
        waitFor { rule.waitForIdle(); store.state.value.commitments.any { it.name == "Study" } }
        rule.mainClock.advanceTimeBy(600)
        shot("today-toast-created")
        rule.mainClock.advanceTimeBy(3_000)
        rule.mainClock.autoAdvance = true

        // ---- seed history: duration and completion commitments with past days
        val today = todayKey(store.state.value.settings.dailyResetHour)
        fun past(d: Long) = LocalDate.parse(today).minusDays(d).toString()
        val water = runBlocking {
            store.createCommitment(NewCommitment("Read", 1_800, 21, today, TrackingType.DURATION, 1))
            val water = store.createCommitment(NewCommitment("Water", 0, 30, past(6), TrackingType.COMPLETION, 10))
            val walk = store.createCommitment(NewCommitment("Walk", 0, 14, past(3), TrackingType.COMPLETION, 1))
            listOf(6L to 10, 5L to 10, 4L to 4, 2L to 10, 1L to 7, 0L to 4).forEach { (d, n) -> repeat(n) { store.logCompletion(water.id, past(d), false) } }
            listOf(3L, 1L, 0L).forEach { store.logCompletion(walk.id, past(it), false) }
            water
        }
        rule.waitForIdle()

        // ---- Today, populated
        go("Today"); action(role("Duration", Role.Tab)); waitText("Read"); shot("today-duration")
        action(role("Completion", Role.Tab)); waitText("Water"); shot("today-completion")
        tapPaused("Complete · 4/10")
        waitFor { rule.waitForIdle(); store.state.value.recordFor(water.id, today)?.completionCount == 5 }
        rule.mainClock.advanceTimeBy(48); shot("today-checkin-pulse")
        rule.mainClock.advanceTimeBy(350); shot("today-checkin-confetti")
        rule.mainClock.advanceTimeBy(2_500)
        rule.mainClock.autoAdvance = true

        if (!skipTimer) {
            // ---- timer states
            action(role("Duration", Role.Tab)); button("Start"); waitText("IN PROGRESS"); shot("today-timer-running")
            click("Lens"); waitText("FLOWING"); shot("timer-running")
            click("Pause"); waitText("Resume"); shot("timer-paused")
            click("Stop"); waitText("Confirm stop"); shot("timer-stop-confirm")
            click("Confirm stop"); waitText("Go to Today"); shot("timer-empty")

            // ---- error state of Today
            go("Today")
            @Suppress("UNCHECKED_CAST")
            val state = AstraStore::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(store) as MutableStateFlow<AppState>
            state.value = state.value.copy(error = "Failed to load your data. Please refresh the page.")
            shot("today-error")
            store.dismissError()
        }

        // ---- commitments, delete confirmation, detail
        go("Commitments"); waitText("Water"); shot("commitments")
        desc("Delete Read"); waitText("Delete permanently"); shot("commitments-delete-confirm")
        click("Cancel")
        // Rows and calendar days expose their names as click labels, not content descriptions.
        // Past days logged now count as COMPLETED_LATE.
        val recorded = Regex(": (DONE|COMPLETED_LATE|PARTIAL)$")
        val doneDay = SemanticsMatcher("recorded calendar day") { n -> n.config.getOrNull(SemanticsActions.OnClick)?.label?.let { recorded.containsMatchIn(it) } == true }
        click("Water"); waitFor { rule.onAllNodes(doneDay).fetchSemanticsNodes().isNotEmpty() }
        shot("commitment-detail")
        action(doneDay); shot("commitment-detail-day")

        // ---- progress
        go("Progress"); waitText("CONSISTENCY"); shot("progress")
        scrollTo("SCHEDULED DAYS"); shot("progress-chart")
        desc("Filter by commitment: Overall progress"); waitText("Water"); shot("progress-filter-sheet")
        click("Water"); waitFor { rule.onAllNodes(hasContentDescription("Filter by commitment: Water")).fetchSemanticsNodes().isNotEmpty() }
        shot("progress-filtered")

        // ---- shield app limits
        listOf("com.example.alpha", "com.example.beta").forEach { pkg ->
            val cn = ComponentName(pkg, "$pkg.Main"); val pm = shadowOf(ctx.packageManager)
            pm.addActivityIfNotPresent(cn); pm.addIntentFilterForActivity(cn, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        }
        go("Shield"); click("+ Add app limit"); scrollTo("Choose an app"); waitText("com.example.beta"); shot("shield-app-picker")
        click("com.example.alpha"); waitText("Save limit"); shot("shield-limit-editor")
        click("Save limit"); waitFor { AppLimits.limits(ctx).has("com.example.alpha") }
        scrollTo("com.example.alpha"); shot("shield-limit-card")
        scenario.close()

        // ---- Time's up (separate activity)
        val pkg = "com.example.alpha"
        AppLimits.put(ctx, pkg, 1, true)
        val until = AppLimits.nextReset(ctx, System.currentTimeMillis()); val k = AppLimits::class.java
        @Suppress("UNCHECKED_CAST")
        (k.getDeclaredField("blockedUntil").apply { isAccessible = true }.get(null) as MutableMap<String, Long>)[pkg] = until
        @Suppress("UNCHECKED_CAST")
        (k.getDeclaredField("usedFloor").apply { isAccessible = true }.get(null) as MutableMap<String, LongArray>)[pkg] = longArrayOf(until, 120_000L, 120_000L)
        ActivityScenario.launch<TimesUpActivity>(TimesUpActivity.intent(ctx, pkg)).use {
            waitText("Time's up"); shot("times-up")
        }
    }
}

@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class Phone411Daylight : AstraScreens("phone411", false)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class Phone411Deep : AstraScreens("phone411", true)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi")
class Compact360Daylight : AstraScreens("compact360", false)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi")
class Compact360Deep : AstraScreens("compact360", true)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi")
class Font130Daylight : AstraScreens("compact360-font130", false, 1.3f)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi")
class Font130Deep : AstraScreens("compact360-font130", true, 1.3f)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "w600dp-h960dp-xhdpi")
class Tablet600Daylight : AstraScreens("tablet600", false)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "w600dp-h960dp-xhdpi")
class Tablet600Deep : AstraScreens("tablet600", true)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "w914dp-h411dp-land-xxhdpi")
class LandscapeDaylight : AstraScreens("landscape914", false, skipTimer = true)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "w914dp-h411dp-land-xxhdpi")
class LandscapeDeep : AstraScreens("landscape914", true, skipTimer = true)

/** App loading state (shown while Room loads), rendered directly because it is too brief to catch in the app. */
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LoadingState {
    @get:Rule val rule = createComposeRule()
    @Test fun captureLoading() {
        val dark = androidx.compose.runtime.mutableStateOf(false)
        rule.setContent { CompositionLocalProvider(LocalAstraColors provides if (dark.value) AstraDark else AstraLight) { AppLoading() } }
        rule.waitForIdle(); capture(File(outRoot, "phone411-daylight"), "00-loading")
        dark.value = true
        rule.waitForIdle(); capture(File(outRoot, "phone411-deep"), "00-loading")
    }
}
