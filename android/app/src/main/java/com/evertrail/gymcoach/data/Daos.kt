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

    @Query("UPDATE exercises SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)
}

@Dao
interface WorkoutDao {
    @Upsert suspend fun upsert(workout: WorkoutEntity)

    @Query("SELECT * FROM workouts WHERE deletedAt IS NULL ORDER BY startedAt DESC")
    fun observeAll(): Flow<List<WorkoutEntity>>

    @Query("SELECT * FROM workouts WHERE id = :id AND deletedAt IS NULL")
    suspend fun getById(id: String): WorkoutEntity?

    @Query("UPDATE workouts SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)
}

@Dao
interface WorkoutExerciseDao {
    @Upsert suspend fun upsert(workoutExercise: WorkoutExerciseEntity)

    @Query(
        "SELECT * FROM workout_exercises WHERE workoutId = :workoutId " +
            "AND deletedAt IS NULL ORDER BY orderIndex"
    )
    fun observeForWorkout(workoutId: String): Flow<List<WorkoutExerciseEntity>>

    @Query("UPDATE workout_exercises SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)
}

@Dao
interface SetEntryDao {
    @Upsert suspend fun upsert(setEntry: SetEntryEntity)

    @Query(
        "SELECT * FROM set_entries WHERE workoutExerciseId = :workoutExerciseId " +
            "AND deletedAt IS NULL ORDER BY orderIndex"
    )
    fun observeForWorkoutExercise(workoutExerciseId: String): Flow<List<SetEntryEntity>>

    @Query("UPDATE set_entries SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)
}

@Dao
interface FormAnalysisDao {
    @Upsert suspend fun upsert(analysis: FormAnalysisEntity)

    @Query("SELECT * FROM form_analyses WHERE deletedAt IS NULL ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<FormAnalysisEntity>>

    @Query(
        "SELECT * FROM form_analyses WHERE exerciseKey = :exerciseKey " +
            "AND deletedAt IS NULL ORDER BY createdAt DESC"
    )
    fun observeForExercise(exerciseKey: String): Flow<List<FormAnalysisEntity>>

    @Query("UPDATE form_analyses SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)
}

@Dao
interface BodyMetricDao {
    @Upsert suspend fun upsert(metric: BodyMetricEntity)

    @Query(
        "SELECT * FROM body_metrics WHERE type = :type AND deletedAt IS NULL " +
            "ORDER BY recordedAt DESC"
    )
    fun observeForType(type: String): Flow<List<BodyMetricEntity>>

    @Query("UPDATE body_metrics SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)
}
