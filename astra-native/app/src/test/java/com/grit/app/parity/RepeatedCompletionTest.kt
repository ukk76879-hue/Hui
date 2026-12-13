package com.grit.app.parity

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.grit.app.nativepreview.MainActivity
import com.grit.app.nativepreview.data.*
import com.grit.app.nativepreview.data.db.AstraDatabase
import java.io.File
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class RepeatedCompletionTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Application>()

    @Test fun fiveCheckInsWalkFiveStepsAndTheSameButtonRemainsAvailable() {
        val store = AstraStore.get(context)
        fun step(done: Int, total: Int = 5) {
            val card = hasContentDescription("Completion journey: $done of $total complete")
            rule.waitUntil(15_000) { rule.onAllNodes(card).fetchSemanticsNodes().isNotEmpty() }
            rule.onNode(card).assertIsDisplayed()
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            rule.waitForIdle()
            rule.waitUntil(15_000) { rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
            rule.onNode(hasSetTextAction()).performTextInput("Alex")
            rule.onNodeWithContentDescription("Continue").performClick()
            rule.waitUntil(15_000) { rule.onAllNodesWithText("New commitment").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("New commitment").performScrollTo().performClick()
            val frequency = hasSetTextAction() and hasContentDescription("Times per day")
            rule.onNode(frequency).assertDoesNotExist()
            rule.onNodeWithContentDescription("Commitment Name").performTextInput("Water")
            rule.onNodeWithText("COMPLETION").performScrollTo().performClick()
            rule.onNode(frequency).assertTextEquals("1").performTextReplacement("5")
            rule.onNodeWithText("Start Commitment").performScrollTo().performClick()
            step(0)
            val water = store.state.value.commitments.single()
            assertEquals(5, water.timesPerDay)
            val day = water.startDate
            for (i in 1..4) rule.onNodeWithText("CP$i").assertExists()
            rule.onNodeWithText("CP5").assertDoesNotExist()
            rule.onNodeWithText("Aim").assertExists()
            for (i in 1..5) {
                rule.onNodeWithText("Complete · ${i - 1}/5").assertIsEnabled().performClick()
                step(i)
                val record = store.state.value.recordFor(water.id, day)!!
                assertEquals(i, record.completionCount)
                assertEquals(if (i == 5) RecordStatus.DONE else RecordStatus.PARTIAL, record.status)
                assertEquals(i == 5, record.completedAt != null)
                assertEquals(0, store.state.value.recordFor(water.id, addDays(day, 1))!!.completionCount)
                if (i == 2) {
                    val dao = AstraDatabase.get(context).dao()
                    assertEquals(5, runBlocking { dao.commitments().single().toModel().timesPerDay })
                    assertEquals(record, runBlocking { dao.dayRecords().single { it.id == record.id }.toModel() })
                    scenario.recreate()
                    step(2)
                }
            }
            rule.onNodeWithText("Completed · 5/5").performClick()
            step(4)
            rule.onNodeWithText("Complete · 4/5").assertIsEnabled()
            val stretch = runBlocking {
                store.createCommitment(NewCommitment("Read", 600, 1, day, TrackingType.DURATION))
                store.createCommitment(NewCommitment("Stretch", 0, 1, day, TrackingType.COMPLETION, 3))
            }
            step(4, 8)
            runBlocking {
                repeat(2) { launch { store.logCompletion(stretch.id, day, undo = false) } }
            }
            step(6, 8)
            runBlocking {
                repeat(8) { launch { store.logCompletion(stretch.id, day, undo = false) } }
            }
            step(7, 8)
            assertEquals(3, store.state.value.recordFor(stretch.id, day)!!.completionCount)
            rule.onNodeWithText("Duration").performClick()
            rule.onNodeWithContentDescription("Duration journey: 0 of 1 complete").assertExists()
            rule.onNodeWithText("Completion").performClick()
            step(7, 8)
        }
    }

    @Test fun oldDatabaseRetainsCompletionsDurationAndTimerAfterUpgrade() {
        val name = "check-in-migration.db"
        val path = "schemas/${AstraDatabase::class.java.name}/1.json"
        val schema = JSONObject(File(path).readText()).getJSONObject("database")
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val e = entities.getJSONObject(i)
                fun create(sql: String) = db.execSQL(sql.replace("\${TABLE_NAME}", e.getString("tableName")))
                create(e.getString("createSql"))
                val indices = e.getJSONArray("indices")
                for (j in 0 until indices.length()) create(indices.getJSONObject(j).getString("createSql"))
            }
            db.execSQL("INSERT INTO commitments VALUES ('w','Water',0,1,'COMPLETION','2026-12-13','2026-12-13',100)")
            db.execSQL("INSERT INTO commitments VALUES ('d','Read',600,1,'DURATION','2026-12-13','2026-12-13',110)")
            db.execSQL("INSERT INTO dayRecords VALUES ('w_2026-12-13','w','2026-12-13',0,0,'DONE',123)")
            db.execSQL("INSERT INTO dayRecords VALUES ('d_2026-12-13','d','2026-12-13',600,12.5,'PARTIAL',null)")
            db.execSQL("INSERT INTO timerState VALUES ('current','d','2026-12-13','paused',12.5,0,null)")
            db.version = 1
        }
        val migrated = Room.databaseBuilder(context, AstraDatabase::class.java, name)
            .addMigrations(AstraDatabase.migration1To2).build()
        try {
            runBlocking {
                val dao = migrated.dao()
                val water = dao.commitments().single { it.id == "w" }.toModel()
                val records = dao.dayRecords().map { it.toModel() }
                val done = records.single { it.commitmentId == "w" }
                assertEquals(1, water.timesPerDay)
                assertEquals(1, water.completedSteps(done))
                assertEquals(123L, done.completedAt)
                assertEquals(RecordStatus.NOT_STARTED, water.checkIn(done, true, 300).status)
                assertEquals(12.5, records.single { it.commitmentId == "d" }.elapsedSeconds, 0.0)
                assertEquals("paused", dao.timer()!!.status)
            }
        } finally { migrated.close() }
    }

    @Test fun validationOnlyAffectsCompletionAndKeepsTheExistingDefault() {
        fun errors(type: TrackingType, count: String) =
            validateNewCommitment("Walk", type, "1", "0", "20", "2026-12-13", count)
        for (count in listOf("", "-1", "0", "1.5", "101", "999999999999")) {
            assertTrue("timesPerDay" in errors(TrackingType.COMPLETION, count))
            assertTrue(errors(TrackingType.DURATION, count).isEmpty())
        }
        for (count in listOf("1", "5", "100")) assertTrue(errors(TrackingType.COMPLETION, count).isEmpty())
        val duration = NewCommitment("Read", 1800, 1, "2026-12-13", TrackingType.DURATION, 5)
        assertEquals(1, buildCommitment(duration).first.timesPerDay)
        assertEquals(1, NewCommitment("Walk", 0, 1, "2026-12-13", TrackingType.COMPLETION).timesPerDay)
    }
}
