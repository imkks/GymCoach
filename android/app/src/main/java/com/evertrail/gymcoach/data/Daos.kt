package com.evertrail.gymcoach.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Basic CRUD + observable queries. Soft-deleted rows are hidden by default. */

@Dao
interface ExerciseDao {
    @Upsert suspend fun upsert(exercise: ExerciseEntity)
    @Upsert suspend fun upsertAll(exercises: List<ExerciseEntity>)

    @Query("SELECT * FROM exercises WHERE deletedAt IS NULL ORDER BY name")
    fun observeAll(): Flow<List<ExerciseEntity>>

    @Query("SELECT * FROM exercises WHERE id = :id AND deletedAt IS NULL")
    suspend fun getById(id: String): ExerciseEntity?

    /** Every row including soft-deleted, for lossless export. */
    @Query("SELECT * FROM exercises ORDER BY createdAt, id")
    suspend fun getAllIncludingDeleted(): List<ExerciseEntity>

    @Query("UPDATE exercises SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)
}

@Dao
interface WorkoutDao {
    @Upsert suspend fun upsert(workout: WorkoutEntity)
    @Upsert suspend fun upsertAll(workouts: List<WorkoutEntity>)

    @Query("SELECT * FROM workouts WHERE deletedAt IS NULL ORDER BY startedAt DESC")
    fun observeAll(): Flow<List<WorkoutEntity>>

    /** Finished workouts only (history), newest first. */
    @Query(
        "SELECT * FROM workouts WHERE deletedAt IS NULL AND endedAt IS NOT NULL " +
            "ORDER BY startedAt DESC"
    )
    fun observeFinished(): Flow<List<WorkoutEntity>>

    /** The in-progress workout, if any — restored after process death. */
    @Query(
        "SELECT * FROM workouts WHERE deletedAt IS NULL AND endedAt IS NULL " +
            "ORDER BY startedAt DESC LIMIT 1"
    )
    fun observeActive(): Flow<WorkoutEntity?>

    @Query(
        "SELECT * FROM workouts WHERE deletedAt IS NULL AND endedAt IS NULL " +
            "ORDER BY startedAt DESC LIMIT 1"
    )
    suspend fun getActive(): WorkoutEntity?

    @Query("SELECT * FROM workouts WHERE id = :id AND deletedAt IS NULL")
    suspend fun getById(id: String): WorkoutEntity?

    /** Every row including soft-deleted, for lossless export. */
    @Query("SELECT * FROM workouts ORDER BY createdAt, id")
    suspend fun getAllIncludingDeleted(): List<WorkoutEntity>

    @Query("UPDATE workouts SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)
}

@Dao
interface RoutineDao {
    @Upsert suspend fun upsert(routine: RoutineEntity)
    @Upsert suspend fun upsertAll(routines: List<RoutineEntity>)

    @Query("SELECT * FROM routines WHERE deletedAt IS NULL ORDER BY orderIndex, name")
    fun observeAll(): Flow<List<RoutineEntity>>

    @Query("SELECT * FROM routines WHERE id = :id AND deletedAt IS NULL")
    suspend fun getById(id: String): RoutineEntity?

    @Query("SELECT COUNT(*) FROM routines WHERE isTemplate = 1 AND deletedAt IS NULL")
    suspend fun templateCount(): Int

    /** Every row including soft-deleted, for lossless export. */
    @Query("SELECT * FROM routines ORDER BY createdAt, id")
    suspend fun getAllIncludingDeleted(): List<RoutineEntity>

    @Query("UPDATE routines SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)
}

@Dao
interface RoutineExerciseDao {
    @Upsert suspend fun upsert(routineExercise: RoutineExerciseEntity)
    @Upsert suspend fun upsertAll(routineExercises: List<RoutineExerciseEntity>)

    @Query(
        "SELECT * FROM routine_exercises WHERE routineId = :routineId " +
            "AND deletedAt IS NULL ORDER BY orderIndex"
    )
    fun observeForRoutine(routineId: String): Flow<List<RoutineExerciseEntity>>

    @Query(
        "SELECT * FROM routine_exercises WHERE routineId = :routineId " +
            "AND deletedAt IS NULL ORDER BY orderIndex"
    )
    suspend fun getForRoutine(routineId: String): List<RoutineExerciseEntity>

    /** Every row including soft-deleted, for lossless export. */
    @Query("SELECT * FROM routine_exercises ORDER BY createdAt, id")
    suspend fun getAllIncludingDeleted(): List<RoutineExerciseEntity>

    @Query("UPDATE routine_exercises SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)

    @Query(
        "UPDATE routine_exercises SET deletedAt = :now, updatedAt = :now WHERE routineId = :routineId"
    )
    suspend fun softDeleteForRoutine(routineId: String, now: Long)
}

@Dao
interface WorkoutExerciseDao {
    @Upsert suspend fun upsert(workoutExercise: WorkoutExerciseEntity)
    @Upsert suspend fun upsertAll(workoutExercises: List<WorkoutExerciseEntity>)

    /** All non-deleted workout exercises (progress joins). */
    @Query("SELECT * FROM workout_exercises WHERE deletedAt IS NULL ORDER BY orderIndex")
    fun observeAll(): Flow<List<WorkoutExerciseEntity>>

    @Query(
        "SELECT * FROM workout_exercises WHERE workoutId = :workoutId " +
            "AND deletedAt IS NULL ORDER BY orderIndex"
    )
    fun observeForWorkout(workoutId: String): Flow<List<WorkoutExerciseEntity>>

    @Query(
        "SELECT * FROM workout_exercises WHERE workoutId = :workoutId " +
            "AND deletedAt IS NULL ORDER BY orderIndex"
    )
    suspend fun getForWorkout(workoutId: String): List<WorkoutExerciseEntity>

    @Query("SELECT * FROM workout_exercises WHERE id = :id AND deletedAt IS NULL")
    suspend fun getById(id: String): WorkoutExerciseEntity?

    /** Every row including soft-deleted, for lossless export. */
    @Query("SELECT * FROM workout_exercises ORDER BY createdAt, id")
    suspend fun getAllIncludingDeleted(): List<WorkoutExerciseEntity>

    @Query("UPDATE workout_exercises SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)
}

@Dao
interface SetEntryDao {
    @Upsert suspend fun upsert(setEntry: SetEntryEntity)
    @Upsert suspend fun upsertAll(setEntries: List<SetEntryEntity>)

    /** All non-deleted sets (progress joins). */
    @Query("SELECT * FROM set_entries WHERE deletedAt IS NULL ORDER BY orderIndex")
    fun observeAll(): Flow<List<SetEntryEntity>>

    @Query(
        "SELECT * FROM set_entries WHERE workoutExerciseId = :workoutExerciseId " +
            "AND deletedAt IS NULL ORDER BY orderIndex"
    )
    fun observeForWorkoutExercise(workoutExerciseId: String): Flow<List<SetEntryEntity>>

    @Query(
        "SELECT * FROM set_entries WHERE workoutExerciseId = :workoutExerciseId " +
            "AND deletedAt IS NULL ORDER BY orderIndex"
    )
    suspend fun getForWorkoutExercise(workoutExerciseId: String): List<SetEntryEntity>

    /** All completed sets of an exercise across finished workouts (PRs, previous performance). */
    @Query(
        "SELECT s.* FROM set_entries s " +
            "JOIN workout_exercises we ON s.workoutExerciseId = we.id " +
            "JOIN workouts w ON we.workoutId = w.id " +
            "WHERE we.exerciseId = :exerciseId AND s.deletedAt IS NULL " +
            "AND we.deletedAt IS NULL AND w.deletedAt IS NULL AND w.endedAt IS NOT NULL " +
            "AND s.completedAt IS NOT NULL " +
            "ORDER BY w.startedAt DESC, s.orderIndex"
    )
    suspend fun getCompletedForExercise(exerciseId: String): List<SetEntryEntity>

    /** Completed sets from the most recent finished workout containing this exercise. */
    @Query(
        "SELECT s.* FROM set_entries s " +
            "JOIN workout_exercises we ON s.workoutExerciseId = we.id " +
            "JOIN workouts w ON we.workoutId = w.id " +
            "WHERE we.exerciseId = :exerciseId AND s.deletedAt IS NULL " +
            "AND we.deletedAt IS NULL AND w.deletedAt IS NULL AND w.endedAt IS NOT NULL " +
            "AND s.completedAt IS NOT NULL AND w.id != :excludeWorkoutId " +
            "AND w.startedAt = (SELECT MAX(w2.startedAt) FROM workouts w2 " +
            "JOIN workout_exercises we2 ON we2.workoutId = w2.id " +
            "WHERE we2.exerciseId = :exerciseId AND w2.deletedAt IS NULL " +
            "AND we2.deletedAt IS NULL AND w2.endedAt IS NOT NULL " +
            "AND w2.id != :excludeWorkoutId) " +
            "ORDER BY s.orderIndex"
    )
    suspend fun getPreviousSets(exerciseId: String, excludeWorkoutId: String): List<SetEntryEntity>

    /** Completed sets in one workout (summary / PR check at finish). */
    @Query(
        "SELECT s.* FROM set_entries s " +
            "JOIN workout_exercises we ON s.workoutExerciseId = we.id " +
            "WHERE we.workoutId = :workoutId AND s.deletedAt IS NULL " +
            "AND we.deletedAt IS NULL AND s.completedAt IS NOT NULL"
    )
    suspend fun getCompletedForWorkout(workoutId: String): List<SetEntryEntity>

    /** Every row including soft-deleted, for lossless export. */
    @Query("SELECT * FROM set_entries ORDER BY createdAt, id")
    suspend fun getAllIncludingDeleted(): List<SetEntryEntity>

    @Query("UPDATE set_entries SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)
}

@Dao
interface FormAnalysisDao {
    @Upsert suspend fun upsert(analysis: FormAnalysisEntity)
    @Upsert suspend fun upsertAll(analyses: List<FormAnalysisEntity>)

    @Query("SELECT * FROM form_analyses WHERE deletedAt IS NULL ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<FormAnalysisEntity>>

    @Query(
        "SELECT * FROM form_analyses WHERE exerciseKey = :exerciseKey " +
            "AND deletedAt IS NULL ORDER BY createdAt DESC"
    )
    fun observeForExercise(exerciseKey: String): Flow<List<FormAnalysisEntity>>

    @Query(
        "SELECT * FROM form_analyses WHERE exerciseId = :exerciseId " +
            "AND deletedAt IS NULL ORDER BY createdAt DESC"
    )
    fun observeForExerciseId(exerciseId: String): Flow<List<FormAnalysisEntity>>

    /** Every row including soft-deleted, for lossless export. */
    @Query("SELECT * FROM form_analyses ORDER BY createdAt, id")
    suspend fun getAllIncludingDeleted(): List<FormAnalysisEntity>

    @Query("UPDATE form_analyses SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)
}

@Dao
interface BodyMetricDao {
    @Upsert suspend fun upsert(metric: BodyMetricEntity)
    @Upsert suspend fun upsertAll(metrics: List<BodyMetricEntity>)

    @Query(
        "SELECT * FROM body_metrics WHERE deletedAt IS NULL " +
            "ORDER BY recordedAt DESC"
    )
    fun observeAll(): Flow<List<BodyMetricEntity>>

    @Query(
        "SELECT * FROM body_metrics WHERE type = :type AND deletedAt IS NULL " +
            "ORDER BY recordedAt DESC"
    )
    fun observeForType(type: String): Flow<List<BodyMetricEntity>>

    /** Every row including soft-deleted, for lossless export. */
    @Query("SELECT * FROM body_metrics ORDER BY createdAt, id")
    suspend fun getAllIncludingDeleted(): List<BodyMetricEntity>

    @Query("UPDATE body_metrics SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)
}

@Dao
interface ReadinessDao {
    @Upsert suspend fun upsert(checkIn: ReadinessCheckInEntity)
    @Upsert suspend fun upsertAll(checkIns: List<ReadinessCheckInEntity>)

    @Query(
        "SELECT * FROM readiness_checkins WHERE dateMillis = :dateMillis " +
            "AND deletedAt IS NULL LIMIT 1"
    )
    fun observeForDay(dateMillis: Long): Flow<ReadinessCheckInEntity?>

    @Query(
        "SELECT * FROM readiness_checkins WHERE dateMillis = :dateMillis " +
            "AND deletedAt IS NULL LIMIT 1"
    )
    suspend fun getForDay(dateMillis: Long): ReadinessCheckInEntity?

    @Query(
        "SELECT * FROM readiness_checkins WHERE deletedAt IS NULL " +
            "ORDER BY dateMillis DESC LIMIT :limit"
    )
    fun observeRecent(limit: Int): Flow<List<ReadinessCheckInEntity>>

    /** Every row including soft-deleted, for lossless export. */
    @Query("SELECT * FROM readiness_checkins ORDER BY createdAt, id")
    suspend fun getAllIncludingDeleted(): List<ReadinessCheckInEntity>

    @Query("UPDATE readiness_checkins SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)
}
