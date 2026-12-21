package com.evertrail.gymcoach.data

import android.content.Context
import com.evertrail.gymcoach.domain.FormConfidence
import com.evertrail.gymcoach.trainer.WorkoutResult
import kotlinx.coroutines.flow.Flow
import java.util.UUID

/**
 * Persists trainer form analyses and links them to logged sets / exercises
 * (Batch 4). The compact trainer result JSON is stored verbatim; raw video
 * is never stored, only an optional [FormAnalysisEntity.videoUri] reference.
 */
class FormAnalysisRepository(private val dao: FormAnalysisDao) {

    /**
     * Saves one trainer [result] as a [FormAnalysisEntity] and returns it.
     *
     * Field mapping:
     * - exerciseKey = [WorkoutResult.exercise] (trainer preset key, e.g. "squat")
     * - score = summary.score (null when the trainer could not score the set)
     * - repCount = number of detected reps
     * - topFault = summary.fixFirst, falling back to the repeated mistake's
     *   example fix, then its label; blank strings are treated as absent
     * - confidence = [FormConfidence.derive] over checklist coverage,
     *   not-measured checks and warnings; null when no reps were detected
     * - resultJson is stored exactly as given (caller serializes, e.g.
     *   `result.toJson().toString()`)
     *
     * [setEntryId] links the analysis to a logged set when launched from a
     * workout; [exerciseId] links it to a catalog exercise when known.
     */
    suspend fun saveAnalysis(
        result: WorkoutResult,
        resultJson: String,
        source: String,
        setEntryId: String? = null,
        exerciseId: String? = null,
        videoUri: String? = null,
        now: Long = System.currentTimeMillis()
    ): FormAnalysisEntity {
        val repeated = result.summary.repeated
        val topFault = result.summary.fixFirst?.takeIf { it.isNotBlank() }
            ?: repeated?.exampleFix?.takeIf { it.isNotBlank() }
            ?: repeated?.label?.takeIf { it.isNotBlank() }

        var measuredChecks = 0
        var totalChecks = 0
        for (rep in result.reps) {
            totalChecks += rep.items.size
            measuredChecks += rep.items.count { it.score != null }
        }

        val entity = FormAnalysisEntity(
            id = UUID.randomUUID().toString(),
            setEntryId = setEntryId,
            exerciseId = exerciseId,
            exerciseKey = result.exercise,
            source = source,
            score = result.summary.score,
            repCount = result.reps.size,
            topFault = topFault,
            confidence = FormConfidence.derive(
                repCount = result.reps.size,
                measuredCheckCount = measuredChecks,
                totalCheckCount = totalChecks,
                notMeasuredCount = result.notMeasured.size,
                warningCount = result.warnings.size
            ),
            resultJson = resultJson,
            videoUri = videoUri,
            createdAt = now,
            updatedAt = now,
            deletedAt = null
        )
        dao.upsert(entity)
        return entity
    }

    /** All analyses, newest first. */
    fun observeAll(): Flow<List<FormAnalysisEntity>> = dao.observeAll()

    /** Analyses linked to a catalog exercise, newest first. */
    fun observeForExerciseId(exerciseId: String): Flow<List<FormAnalysisEntity>> =
        dao.observeForExerciseId(exerciseId)

    /** Analyses for a trainer preset key (e.g. "squat"), newest first. */
    fun observeForExerciseKey(exerciseKey: String): Flow<List<FormAnalysisEntity>> =
        dao.observeForExercise(exerciseKey)

    suspend fun softDelete(id: String) {
        dao.softDelete(id, System.currentTimeMillis())
    }

    companion object {
        fun create(context: Context): FormAnalysisRepository =
            FormAnalysisRepository(GymCoachDatabase.get(context).formAnalysisDao())
    }
}
