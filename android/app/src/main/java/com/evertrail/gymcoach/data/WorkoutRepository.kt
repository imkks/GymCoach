package com.evertrail.gymcoach.data

import android.content.Context
import androidx.room.withTransaction
import com.evertrail.gymcoach.domain.NextTarget
import kotlinx.coroutines.flow.Flow

/**
 * Workout logging repository (Batch 2). Owns the active-workout invariant:
 * at most one non-deleted workout with `endedAt == null` exists, and
 * [startWorkout] / [startFromRoutine] return the existing active workout
 * instead of creating a second one.
 *
 * Conventions: weights in kg, soft-delete via `deletedAt` (DAO queries hide
 * deleted rows), `updatedAt` bumped on every mutation. Multi-row writes run
 * in a Room transaction.
 */
class WorkoutRepository(private val db: GymCoachDatabase) {

    private val workoutDao = db.workoutDao()
    private val workoutExerciseDao = db.workoutExerciseDao()
    private val setEntryDao = db.setEntryDao()

    /** The in-progress workout, restored after process death; null if none. */
    val activeWorkout: Flow<WorkoutEntity?> = workoutDao.observeActive()

    /** Finished workouts (history), newest first. */
    val finishedWorkouts: Flow<List<WorkoutEntity>> = workoutDao.observeFinished()

    fun observeWorkoutExercises(workoutId: String): Flow<List<WorkoutExerciseEntity>> =
        workoutExerciseDao.observeForWorkout(workoutId)

    fun observeSets(workoutExerciseId: String): Flow<List<SetEntryEntity>> =
        setEntryDao.observeForWorkoutExercise(workoutExerciseId)

    /**
     * Starts an empty workout. If one is already active, returns it
     * unchanged (its name/routine are not overwritten).
     */
    suspend fun startWorkout(name: String = "", routineId: String? = null): WorkoutEntity =
        db.withTransaction {
            workoutDao.getActive()?.let { return@withTransaction it }
            val now = System.currentTimeMillis()
            val workout = WorkoutEntity(
                id = Ids.newId(),
                name = name.trim(),
                startedAt = now,
                endedAt = null,
                routineId = routineId,
                createdAt = now,
                updatedAt = now
            )
            workoutDao.upsert(workout)
            workout
        }

    /**
     * Starts a workout from a routine: copies its exercises in order
     * (including superset grouping and notes) and pre-creates
     * [RoutineExerciseEntity.targetSets] empty working sets per exercise
     * (at least one). If a workout is already active, returns it unchanged
     * instead of creating a second active workout.
     */
    suspend fun startFromRoutine(
        routine: RoutineEntity,
        items: List<RoutineExerciseEntity>,
        /** Batch 7 adaptation targets by exerciseId; pre-fills set weight/reps. */
        targets: Map<String, NextTarget> = emptyMap()
    ): WorkoutEntity = db.withTransaction {
        workoutDao.getActive()?.let { return@withTransaction it }
        val now = System.currentTimeMillis()
        val workout = WorkoutEntity(
            id = Ids.newId(),
            name = routine.name,
            startedAt = now,
            endedAt = null,
            routineId = routine.id,
            createdAt = now,
            updatedAt = now
        )
        workoutDao.upsert(workout)
        items.sortedBy { it.orderIndex }.forEachIndexed { index, item ->
            val workoutExercise = WorkoutExerciseEntity(
                id = Ids.newId(),
                workoutId = workout.id,
                exerciseId = item.exerciseId,
                orderIndex = index,
                supersetGroupId = item.supersetGroupId,
                notes = item.notes,
                createdAt = now,
                updatedAt = now
            )
            workoutExerciseDao.upsert(workoutExercise)
            val target = targets[item.exerciseId]
            // Cap pre-created sets: a corrupt/imported routine must not
            // spawn hundreds of empty rows to scroll past mid-workout.
            repeat((target?.targetSets ?: item.targetSets).coerceIn(1, 20)) { setIndex ->
                setEntryDao.upsert(
                    emptySet(workoutExercise.id, setIndex, now).copy(
                        weightKg = target?.targetWeightKg,
                        reps = target?.targetRepsMin
                    )
                )
            }
        }
        workout
    }

    /**
     * Appends an exercise to a workout (after the current last one) with one
     * empty working set ready to fill in.
     */
    suspend fun addExercise(
        workoutId: String,
        exerciseId: String,
        supersetGroupId: String? = null
    ): WorkoutExerciseEntity = db.withTransaction {
        val now = System.currentTimeMillis()
        val existing = workoutExerciseDao.getForWorkout(workoutId)
        val workoutExercise = WorkoutExerciseEntity(
            id = Ids.newId(),
            workoutId = workoutId,
            exerciseId = exerciseId,
            orderIndex = (existing.maxOfOrNull { it.orderIndex } ?: -1) + 1,
            supersetGroupId = supersetGroupId,
            createdAt = now,
            updatedAt = now
        )
        workoutExerciseDao.upsert(workoutExercise)
        setEntryDao.upsert(emptySet(workoutExercise.id, 0, now))
        workoutExercise
    }

    /** Soft-deletes a workout exercise and all of its sets. */
    suspend fun removeWorkoutExercise(id: String) {
        db.withTransaction {
            val now = System.currentTimeMillis()
            setEntryDao.getForWorkoutExercise(id).forEach { set ->
                setEntryDao.softDelete(set.id, now)
            }
            workoutExerciseDao.softDelete(id, now)
        }
    }

    /**
     * Appends a set after the current last one, copying weight / reps from
     * that last set (empty working set when there is none). The type only
     * carries over for warmups — a set after a drop/failure set is a
     * normal working set again. The new set is never completed. Runs in a
     * transaction so a double-tap cannot mint two sets with the same
     * orderIndex.
     */
    suspend fun addSet(workoutExerciseId: String): SetEntryEntity =
        db.withTransaction {
            val now = System.currentTimeMillis()
            val existing = setEntryDao.getForWorkoutExercise(workoutExerciseId)
            val last = existing.maxByOrNull { it.orderIndex }
            val set = SetEntryEntity(
                id = Ids.newId(),
                workoutExerciseId = workoutExerciseId,
                orderIndex = (last?.orderIndex ?: -1) + 1,
                setType = if (last?.setType == "warmup") "warmup" else "working",
                weightKg = last?.weightKg,
                reps = last?.reps,
                completedAt = null,
                createdAt = now,
                updatedAt = now
            )
            setEntryDao.upsert(set)
            set
        }

    /**
     * Persists edits to a set, bumping `updatedAt`. Values are sanitized
     * at this boundary too (non-positive/non-finite weight or reps mean
     * "not entered"; RPE is clamped to its 1..10 half-step scale) so no
     * caller can store a typo'd raw value.
     */
    suspend fun updateSet(set: SetEntryEntity) {
        setEntryDao.upsert(
            set.copy(
                weightKg = set.weightKg?.takeIf { it.isFinite() && it > 0.0 },
                reps = set.reps?.takeIf { it > 0 },
                rpe = set.rpe?.takeIf { it.isFinite() && it > 0.0 }?.let {
                    (kotlin.math.round(it * 2.0) / 2.0).coerceIn(1.0, 10.0)
                },
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    /** Soft-deletes a set. */
    suspend fun deleteSet(id: String) {
        setEntryDao.softDelete(id, System.currentTimeMillis())
    }

    /** Undoes [deleteSet] for a set the caller still holds. */
    suspend fun restoreSet(set: SetEntryEntity) {
        setEntryDao.upsert(
            set.copy(deletedAt = null, updatedAt = System.currentTimeMillis())
        )
    }

    /**
     * Marks a set completed (stamping `completedAt` with now, preserving an
     * existing stamp) or not completed (clearing the stamp).
     */
    suspend fun setCompleted(set: SetEntryEntity, completed: Boolean) {
        val now = System.currentTimeMillis()
        // Same sanitizing as updateSet: completing may carry ghost-filled
        // values that never passed through an edit.
        updateSet(
            set.copy(
                completedAt = if (completed) set.completedAt ?: now else null
            )
        )
    }

    /**
     * Finishes a workout by stamping `endedAt` with now. Returns the updated
     * workout, the workout unchanged if it was already finished, or null if
     * it does not exist (or was deleted).
     */
    suspend fun finishWorkout(id: String): WorkoutEntity? {
        val workout = workoutDao.getById(id) ?: return null
        if (workout.endedAt != null) return workout
        val now = System.currentTimeMillis()
        val finished = workout.copy(endedAt = now, updatedAt = now)
        workoutDao.upsert(finished)
        return finished
    }

    /** Soft-deletes a workout (discard). Its exercises/sets are hidden with it. */
    suspend fun discardWorkout(id: String) {
        workoutDao.softDelete(id, System.currentTimeMillis())
    }

    /**
     * Duplicates a workout as a fresh copy starting now: same name, notes
     * and routine, exercises and sets copied with `completedAt` cleared
     * (superset groups are re-keyed so the copy's groups are independent).
     *
     * If no workout is active the copy becomes the active workout
     * (`endedAt == null`), ready to log. If one is already active, the copy
     * is created already finished (`endedAt == now`) so the one-active
     * invariant holds; its sets stay uncompleted, so it contributes no
     * volume or PRs until edited. Throws [NoSuchElementException] if the
     * source workout does not exist or was deleted.
     */
    suspend fun duplicateWorkout(id: String): WorkoutEntity = db.withTransaction {
        val source = workoutDao.getById(id)
            ?: throw NoSuchElementException("Workout not found: $id")
        val now = System.currentTimeMillis()
        val hasActive = workoutDao.getActive() != null
        val copy = WorkoutEntity(
            id = Ids.newId(),
            name = source.name,
            startedAt = now,
            endedAt = if (hasActive) now else null,
            notes = source.notes,
            routineId = source.routineId,
            createdAt = now,
            updatedAt = now
        )
        workoutDao.upsert(copy)
        val groupIds = mutableMapOf<String, String>()
        workoutExerciseDao.getForWorkout(source.id).forEach { exercise ->
            val exerciseCopy = WorkoutExerciseEntity(
                id = Ids.newId(),
                workoutId = copy.id,
                exerciseId = exercise.exerciseId,
                orderIndex = exercise.orderIndex,
                supersetGroupId = exercise.supersetGroupId?.let { groupId ->
                    groupIds.getOrPut(groupId) { Ids.newId() }
                },
                notes = exercise.notes,
                createdAt = now,
                updatedAt = now
            )
            workoutExerciseDao.upsert(exerciseCopy)
            setEntryDao.getForWorkoutExercise(exercise.id).forEach { set ->
                setEntryDao.upsert(
                    set.copy(
                        id = Ids.newId(),
                        workoutExerciseId = exerciseCopy.id,
                        completedAt = null,
                        createdAt = now,
                        updatedAt = now,
                        deletedAt = null
                    )
                )
            }
        }
        copy
    }

    /** Renames a workout; no-op if it does not exist. */
    suspend fun renameWorkout(id: String, name: String) {
        val workout = workoutDao.getById(id) ?: return
        workoutDao.upsert(
            workout.copy(name = name.trim(), updatedAt = System.currentTimeMillis())
        )
    }

    /** Replaces a workout's notes; no-op if it does not exist. */
    suspend fun updateWorkoutNotes(id: String, notes: String) {
        val workout = workoutDao.getById(id) ?: return
        workoutDao.upsert(
            workout.copy(notes = notes, updatedAt = System.currentTimeMillis())
        )
    }

    /**
     * Completed sets from the most recent finished workout containing
     * [exerciseId], excluding [excludeWorkoutId] (the current workout) —
     * the "previous performance" shown while logging.
     */
    suspend fun previousSets(
        exerciseId: String,
        excludeWorkoutId: String
    ): List<SetEntryEntity> = setEntryDao.getPreviousSets(exerciseId, excludeWorkoutId)

    /** All completed sets of an exercise across finished workouts (PR history). */
    suspend fun completedSetsForExercise(exerciseId: String): List<SetEntryEntity> =
        setEntryDao.getCompletedForExercise(exerciseId)

    /** Completed sets in one workout (finish summary / PR check). */
    suspend fun completedSetsForWorkout(workoutId: String): List<SetEntryEntity> =
        setEntryDao.getCompletedForWorkout(workoutId)

    private fun emptySet(
        workoutExerciseId: String,
        orderIndex: Int,
        now: Long
    ): SetEntryEntity = SetEntryEntity(
        id = Ids.newId(),
        workoutExerciseId = workoutExerciseId,
        orderIndex = orderIndex,
        setType = "working",
        weightKg = null,
        reps = null,
        completedAt = null,
        createdAt = now,
        updatedAt = now
    )

    companion object {
        fun create(context: Context): WorkoutRepository =
            WorkoutRepository(GymCoachDatabase.get(context))
    }
}
