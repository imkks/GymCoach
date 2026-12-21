package com.evertrail.gymcoach.form

import com.evertrail.gymcoach.data.FormAnalysisDao
import com.evertrail.gymcoach.data.FormAnalysisEntity
import com.evertrail.gymcoach.data.FormAnalysisRepository
import com.evertrail.gymcoach.trainer.Calibration
import com.evertrail.gymcoach.trainer.NotMeasuredItem
import com.evertrail.gymcoach.trainer.PoseTrack
import com.evertrail.gymcoach.trainer.Rep
import com.evertrail.gymcoach.trainer.RepeatedMistake
import com.evertrail.gymcoach.trainer.ScoredItem
import com.evertrail.gymcoach.trainer.ScoredRep
import com.evertrail.gymcoach.trainer.SetSummary
import com.evertrail.gymcoach.trainer.VideoMeta
import com.evertrail.gymcoach.trainer.WorkoutResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FormAnalysisRepositoryTest {

    private class FakeDao : FormAnalysisDao {
        val upserted = mutableListOf<FormAnalysisEntity>()
        var softDeletedId: String? = null

        override suspend fun upsert(analysis: FormAnalysisEntity) {
            upserted += analysis
        }

        override suspend fun upsertAll(analyses: List<FormAnalysisEntity>) {
            upserted += analyses
        }

        override suspend fun getAllIncludingDeleted(): List<FormAnalysisEntity> =
            upserted.toList()

        override fun observeAll(): Flow<List<FormAnalysisEntity>> = flowOf(upserted)
        override fun observeForExercise(exerciseKey: String): Flow<List<FormAnalysisEntity>> =
            flowOf(upserted.filter { it.exerciseKey == exerciseKey })
        override fun observeForExerciseId(exerciseId: String): Flow<List<FormAnalysisEntity>> =
            flowOf(upserted.filter { it.exerciseId == exerciseId })

        override suspend fun softDelete(id: String, now: Long) {
            softDeletedId = id
        }
    }

    private fun scoredRep(score: Int?, measuredItems: Int, totalItems: Int): ScoredRep {
        val items = (0 until totalItems).map { i ->
            ScoredItem(
                id = "check-$i",
                label = "Check $i",
                at = "mid",
                value = if (i < measuredItems) 90.0 else null,
                score = if (i < measuredItems) 0.9 else null,
                passed = if (i < measuredItems) true else null,
                weight = 1.0,
                fix = null
            )
        }
        return ScoredRep(
            rep = Rep(t0 = 0, tMid = 10, t1 = 20, start = "bottom", holdLo = 0, holdHi = 0, e0 = 0, e1 = 20),
            metrics = emptyMap(),
            items = items,
            score = score,
            topFix = null,
            topItem = null
        )
    }

    private fun result(
        reps: List<ScoredRep>,
        summary: SetSummary,
        warnings: List<String> = emptyList(),
        notMeasured: List<NotMeasuredItem> = emptyList()
    ): WorkoutResult = WorkoutResult(
        exercise = "squat",
        label = "Squat",
        view = "side",
        side = "l",
        calibration = Calibration(
            cmPerPx = 0.5, floorY = 900.0, heightPx = 800.0,
            heightCm = 175.0, nFrames = 30, method = "height"
        ),
        reps = reps,
        summary = summary,
        warnings = warnings,
        fps = 30.0,
        track = PoseTrack(
            meta = VideoMeta(path = "", fps = 30.0, width = 720, height = 1280, nFrames = 0),
            x = emptyArray(), y = emptyArray(), conf = emptyArray(), valid = BooleanArray(0)
        ),
        notMeasured = notMeasured
    )

    @Test
    fun `saveAnalysis maps result fields and stores json verbatim`() = runBlocking {
        val dao = FakeDao()
        val repo = FormAnalysisRepository(dao)
        val reps = List(4) { scoredRep(score = 80, measuredItems = 4, totalItems = 4) }
        val entity = repo.saveAnalysis(
            result = result(
                reps = reps,
                summary = SetSummary(
                    score = 78,
                    repeated = RepeatedMistake("knees", "Knees cave in", 3, 4, "Push knees out"),
                    nReps = 4, bestRep = 1, worstRep = 4,
                    fixFirst = "Brace your core"
                )
            ),
            resultJson = """{"set":{"score":78}}""",
            source = "upload",
            setEntryId = "set-1",
            exerciseId = "ex-squat",
            videoUri = "content://video/1",
            now = 1_700_000_000_000L
        )

        assertEquals(listOf(entity), dao.upserted)
        assertTrue(entity.id.isNotBlank())
        assertEquals("set-1", entity.setEntryId)
        assertEquals("ex-squat", entity.exerciseId)
        assertEquals("squat", entity.exerciseKey)
        assertEquals("upload", entity.source)
        assertEquals(78, entity.score)
        assertEquals(4, entity.repCount)
        assertEquals("Brace your core", entity.topFault) // fixFirst wins
        assertEquals(1.0, entity.confidence!!, 1e-9)    // full coverage, no penalties
        assertEquals("""{"set":{"score":78}}""", entity.resultJson)
        assertEquals("content://video/1", entity.videoUri)
        assertEquals(1_700_000_000_000L, entity.createdAt)
        assertEquals(1_700_000_000_000L, entity.updatedAt)
        assertNull(entity.deletedAt)
    }

    @Test
    fun `topFault falls back to repeated example fix then label`() = runBlocking {
        val repo = FormAnalysisRepository(FakeDao())
        val reps = List(3) { scoredRep(score = 60, measuredItems = 2, totalItems = 2) }

        val withFix = repo.saveAnalysis(
            result = result(
                reps = reps,
                summary = SetSummary(
                    score = 60,
                    repeated = RepeatedMistake("knees", "Knees cave in", 2, 3, "Push knees out"),
                    nReps = 3, bestRep = 1, worstRep = 3, fixFirst = null
                )
            ),
            resultJson = "{}", source = "live", now = 1L
        )
        assertEquals("Push knees out", withFix.topFault)

        val labelOnly = repo.saveAnalysis(
            result = result(
                reps = reps,
                summary = SetSummary(
                    score = 60,
                    repeated = RepeatedMistake("knees", "Knees cave in", 2, 3, ""),
                    nReps = 3, bestRep = 1, worstRep = 3, fixFirst = "  "
                )
            ),
            resultJson = "{}", source = "live", now = 2L
        )
        assertEquals("Knees cave in", labelOnly.topFault)

        val none = repo.saveAnalysis(
            result = result(
                reps = reps,
                summary = SetSummary(
                    score = 95, repeated = null,
                    nReps = 3, bestRep = 1, worstRep = 3, fixFirst = null
                )
            ),
            resultJson = "{}", source = "live", now = 3L
        )
        assertNull(none.topFault)
    }

    @Test
    fun `confidence reflects coverage, not-measured and warnings`() = runBlocking {
        val repo = FormAnalysisRepository(FakeDao())
        // 2 reps, half the checklist measured: 0.5 * 0.9 - 0.05 - 0.03 = 0.37
        val reps = List(2) { scoredRep(score = 70, measuredItems = 2, totalItems = 4) }
        val entity = repo.saveAnalysis(
            result = result(
                reps = reps,
                summary = SetSummary(
                    score = 70, repeated = null,
                    nReps = 2, bestRep = 1, worstRep = 2, fixFirst = null
                ),
                warnings = listOf("Camera angle may skew depth"),
                notMeasured = listOf(NotMeasuredItem("depth", "Depth", "hips occluded"))
            ),
            resultJson = "{}", source = "upload", now = 1L
        )
        assertEquals(0.37, entity.confidence!!, 1e-9)
    }

    @Test
    fun `no reps means null score passthrough and null confidence`() = runBlocking {
        val repo = FormAnalysisRepository(FakeDao())
        val entity = repo.saveAnalysis(
            result = result(
                reps = emptyList(),
                summary = SetSummary(
                    score = null, repeated = null,
                    nReps = 0, bestRep = null, worstRep = null, fixFirst = null
                ),
                warnings = listOf("No reps detected")
            ),
            resultJson = "{}", source = "live", now = 1L
        )
        assertEquals(0, entity.repCount)
        assertNull(entity.score)
        assertNull(entity.confidence)
    }

    @Test
    fun `softDelete delegates to dao`() = runBlocking {
        val dao = FakeDao()
        FormAnalysisRepository(dao).softDelete("fa-9")
        assertEquals("fa-9", dao.softDeletedId)
    }
}
