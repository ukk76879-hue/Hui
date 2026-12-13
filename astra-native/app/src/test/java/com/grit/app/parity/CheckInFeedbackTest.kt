package com.grit.app.parity

import android.app.Application
import android.provider.Settings
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.grit.app.nativepreview.MainActivity
import com.grit.app.nativepreview.data.*
import com.grit.app.nativepreview.ui.shouldCelebrateAfter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class CheckInFeedbackTest {
    @get:Rule val rule = createEmptyComposeRule()

    @Test fun everyAdvanceCelebratesButUndoLoadingAndTimerTicksAreQuiet() {
        val day = "2026-12-13"
        val (water, days) = buildCommitment(NewCommitment("Water", 0, 1, day, TrackingType.COMPLETION, 10))
        var record = days.single()
        repeat(10) { i ->
            val next = water.checkIn(record, false, 100L)
            assertTrue("tap ${i + 1}", next.shouldCelebrateAfter(record))
            assertEquals(i == 9, next.status == RecordStatus.DONE)
            assertFalse(next.shouldCelebrateAfter(null))
            assertFalse(next.shouldCelebrateAfter(next))
            record = next
        }
        val undone = water.checkIn(record, true, 110L)
        assertFalse(undone.shouldCelebrateAfter(record))
        assertTrue(water.checkIn(undone, false, 120L).shouldCelebrateAfter(undone))
        val timer = days.single().copy(targetSeconds = 60)
        val partial = timer.copy(status = RecordStatus.PARTIAL, elapsedSeconds = 15.0)
        assertFalse(partial.shouldCelebrateAfter(timer))
        assertTrue(partial.copy(status = RecordStatus.DONE, elapsedSeconds = 60.0).shouldCelebrateAfter(partial))
        assertTrue(markDone(days.single(), 100L).shouldCelebrateAfter(days.single()))
    }

    @Test fun tenTapsPulseTheButtonAndDisplayOneParticleLayerEach() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        val store = AstraStore.get(context)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            // Let Robolectric drain the UI looper while Room loads in the background.
            rule.waitForIdle()
            rule.waitUntil(15_000) { rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
            val day = todayKey(store.state.value.settings.dailyResetHour)
            val water = runBlocking {
                store.updateSettings { it.copy(hasOnboarded = true) }
                store.createCommitment(NewCommitment("Water", 0, 1, day, TrackingType.COMPLETION, 10))
            }
            rule.waitForIdle()
            rule.onNodeWithText("Completion").performClick()
            fun button(i: Int) = rule.onNodeWithText(if (i == 10) "Completed · 10/10" else "Complete · $i/10")
            val particles = rule.onNodeWithTag("check-in-confetti")
            val width = button(0).fetchSemanticsNode().boundsInRoot.width
            particles.assertDoesNotExist()
            rule.mainClock.autoAdvance = false
            fun awaitCount(i: Int) {
                rule.waitUntil(10_000) {
                    rule.waitForIdle()
                    store.state.value.recordFor(water.id, day)?.completionCount == i
                }
                rule.mainClock.advanceTimeBy(48)
            }
            for (i in 1..10) {
                button(i - 1).assertIsEnabled().performClick()
                awaitCount(i)
                val during = button(i).fetchSemanticsNode().boundsInRoot.width
                assertTrue("tap $i expected compression, got $during vs $width", during < width)
                rule.mainClock.advanceTimeBy(300)
                particles.assertIsDisplayed()
                assertEquals(width, button(i).fetchSemanticsNode().boundsInRoot.width, 1f)
                rule.mainClock.advanceTimeBy(2200)
                particles.assertDoesNotExist()
            }
            button(10).performClick()
            awaitCount(9)
            rule.mainClock.advanceTimeBy(300)
            particles.assertDoesNotExist()
            rule.mainClock.autoAdvance = true
            Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
            scenario.recreate()
            rule.waitForIdle()
            rule.mainClock.autoAdvance = false
            button(9).performClick()
            awaitCount(10)
            assertEquals(width, button(10).fetchSemanticsNode().boundsInRoot.width, 1f)
            rule.mainClock.advanceTimeBy(300)
            particles.assertDoesNotExist()
            rule.mainClock.autoAdvance = true
        }
    }
}
