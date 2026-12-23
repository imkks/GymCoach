package com.evertrail.gymcoach.data

import android.content.Context
import com.evertrail.gymcoach.domain.ProgressMath
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/**
 * Snapshot of everything the Progress / Today surfaces need (Batch 5).
 * Lists hold non-deleted rows only, as emitted by the DAOs. The derived
 * views join sets to their exercise and finished workout for
 * [ProgressMath]; set-level filtering (completed / non-warmup) is left to
 * [ProgressMath] so callers can also inspect raw sets.
 */
data class ProgressData(
    val exercises: List<ExerciseEntity>,
    val routines: List<RoutineEntity>,
    val workouts: List<WorkoutEntity>,
    val workoutExercises: List<WorkoutExerciseEntity>,
    val sets: List<SetEntryEntity>,
    val bodyMetrics: List<BodyMetricEntity>,
    val formAnalyses: List<FormAnalysisEntity>
) {
    /** Finished workouts, newest first. */
    val finishedWorkouts: List<WorkoutEntity> by lazy {
        workouts
            .filter { it.endedAt != null && it.deletedAt == null }
            .sortedByDescending { it.startedAt }
    }

    /** The in-progress workout, if any (most recently started wins). */
    val activeWorkout: WorkoutEntity? by lazy {
        workouts
            .filter { it.endedAt == null && it.deletedAt == null }
            .maxByOrNull { it.startedAt }
    }

    /**
     * Sets from finished workouts only, joined with their exercise and the
     * workout's start time. Sets whose workout exercise or exercise row is
     * missing (or soft-deleted) are dropped.
     */
    val timedSets: List<ProgressMath.TimedSet> by lazy {
        val finishedStartedAt: Map<String, Long> =
            finishedWorkouts.associate { it.id to it.startedAt }
        val exerciseById: Map<String, ExerciseEntity> =
            exercises.filter { it.deletedAt == null }.associateBy { it.id }
        val workoutExerciseById: Map<String, WorkoutExerciseEntity> =
            workoutExercises.filter { it.deletedAt == null }.associateBy { it.id }
        // distinctBy guards the aggregates against a duplicated set row
        // ever double-counting volume / muscle sets.
        sets.distinctBy { it.id }.mapNotNull { set ->
            val workoutExercise = workoutExerciseById[set.workoutExerciseId]
                ?: return@mapNotNull null
            val startedAt = finishedStartedAt[workoutExercise.workoutId]
                ?: return@mapNotNull null
            val exercise = exerciseById[workoutExercise.exerciseId]
                ?: return@mapNotNull null
            ProgressMath.TimedSet(
                workoutStartedAt = startedAt,
                exercise = exercise,
                set = set,
                workoutId = workoutExercise.workoutId
            )
        }
    }
}

/**
 * Observable progress data: combines the non-deleted rows of every table
 * the Progress / Today screens read into one [ProgressData] flow.
 */
class ProgressRepository(private val db: GymCoachDatabase) {

    @Suppress("UNCHECKED_CAST")
    val data: Flow<ProgressData> = combine(
        db.exerciseDao().observeAll(),
        db.routineDao().observeAll(),
        db.workoutDao().observeAll(),
        db.workoutExerciseDao().observeAll(),
        db.setEntryDao().observeAll(),
        db.bodyMetricDao().observeAll(),
        db.formAnalysisDao().observeAll()
    ) { values: Array<*> ->
        ProgressData(
            exercises = values[0] as List<ExerciseEntity>,
            routines = values[1] as List<RoutineEntity>,
            workouts = values[2] as List<WorkoutEntity>,
            workoutExercises = values[3] as List<WorkoutExerciseEntity>,
            sets = values[4] as List<SetEntryEntity>,
            bodyMetrics = values[5] as List<BodyMetricEntity>,
            formAnalyses = values[6] as List<FormAnalysisEntity>
        )
    }

    companion object {
        fun create(context: Context): ProgressRepository =
            ProgressRepository(GymCoachDatabase.get(context))
    }
}
