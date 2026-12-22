package com.evertrail.gymcoach.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

/**
 * Batch 0 foundation schema (v1). Entities for the upcoming catalog/logging
 * batches. Conventions from the product plan: UUID String ids, epoch-millis
 * createdAt/updatedAt, soft-delete via [deletedAt] so a future cloud sync
 * does not need a schema rewrite. Weights are stored in kg; units are a
 * display concern.
 */
object Ids {
    fun newId(): String = UUID.randomUUID().toString()
}

@Entity(tableName = "exercises", indices = [Index("slug")])
data class ExerciseEntity(
    /** Catalog rows use their slug as id (stable across seed versions); custom rows use a UUID. */
    @PrimaryKey val id: String,
    val slug: String = "",
    val name: String,
    /** Comma-separated search aliases. */
    val aliases: String = "",
    val primaryMuscle: String,
    /** Comma-separated secondary muscle names. */
    val secondaryMuscles: String = "",
    val equipment: String = "",
    val difficulty: String = "",
    val movementPattern: String = "",
    /** weight_reps | reps | time | distance */
    val loggingType: String = "weight_reps",
    /** Legacy Batch-1 tier (A = preset set, B/C = none). UI capability
     *  labels derive from preset/standard evidence, not this column. */
    val formTier: String = "C",
    /** Key into trainer.Exercises.PRESETS when form-supported. */
    val formPresetKey: String? = null,
    /** Newline-separated coaching cues. */
    val cues: String = "",
    /** Newline-separated common mistakes. */
    val commonMistakes: String = "",
    /** Comma-separated slugs of alternative exercises. */
    val alternatives: String = "",
    val defaultRestSec: Int = 90,
    val incrementKg: Double = 2.5,
    /** Seed catalog version this row came from; 0 for custom exercises. */
    val catalogVersion: Int = 0,
    val isCustom: Boolean = false,
    val isFavorite: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null
)

@Entity(tableName = "workouts")
data class WorkoutEntity(
    @PrimaryKey val id: String,
    val name: String = "",
    val startedAt: Long,
    val endedAt: Long? = null,
    val notes: String = "",
    /** Routine this workout was started from, if any (routines land in Batch 2). */
    val routineId: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null
)

@Entity(
    tableName = "workout_exercises",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutEntity::class,
            parentColumns = ["id"],
            childColumns = ["workoutId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ExerciseEntity::class,
            parentColumns = ["id"],
            childColumns = ["exerciseId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [Index("workoutId"), Index("exerciseId")]
)
data class WorkoutExerciseEntity(
    @PrimaryKey val id: String,
    val workoutId: String,
    val exerciseId: String,
    val orderIndex: Int,
    /** Exercises sharing a non-null group id are performed as a superset. */
    val supersetGroupId: String? = null,
    val notes: String = "",
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null
)

@Entity(tableName = "routines")
data class RoutineEntity(
    @PrimaryKey val id: String,
    val name: String,
    val notes: String = "",
    /** True for seeded starter templates (Push/Pull/Legs etc.). */
    val isTemplate: Boolean = false,
    val orderIndex: Int = 0,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null
)

@Entity(
    tableName = "routine_exercises",
    foreignKeys = [
        ForeignKey(
            entity = RoutineEntity::class,
            parentColumns = ["id"],
            childColumns = ["routineId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ExerciseEntity::class,
            parentColumns = ["id"],
            childColumns = ["exerciseId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [Index("routineId"), Index("exerciseId")]
)
data class RoutineExerciseEntity(
    @PrimaryKey val id: String,
    val routineId: String,
    val exerciseId: String,
    val orderIndex: Int,
    val targetSets: Int = 3,
    val targetRepsMin: Int? = null,
    val targetRepsMax: Int? = null,
    /** Null = use the exercise's default rest. */
    val restSec: Int? = null,
    val supersetGroupId: String? = null,
    val notes: String = "",
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null
)

@Entity(
    tableName = "set_entries",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutExerciseEntity::class,
            parentColumns = ["id"],
            childColumns = ["workoutExerciseId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("workoutExerciseId")]
)
data class SetEntryEntity(
    @PrimaryKey val id: String,
    val workoutExerciseId: String,
    val orderIndex: Int,
    /** warmup | working | drop | failure */
    val setType: String = "working",
    val weightKg: Double? = null,
    val reps: Int? = null,
    val durationSec: Int? = null,
    val distanceM: Double? = null,
    val rpe: Double? = null,
    val rir: Int? = null,
    val tempo: String? = null,
    val notes: String = "",
    val completedAt: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null
)

@Entity(
    tableName = "form_analyses",
    foreignKeys = [
        ForeignKey(
            entity = SetEntryEntity::class,
            parentColumns = ["id"],
            childColumns = ["setEntryId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index("setEntryId"), Index("exerciseId")]
)
data class FormAnalysisEntity(
    @PrimaryKey val id: String,
    /** Logged set this analysis belongs to, when launched from a workout. */
    val setEntryId: String? = null,
    val exerciseId: String? = null,
    /** Trainer preset key, e.g. "squat". */
    val exerciseKey: String,
    /** live | upload | custom */
    val source: String,
    val score: Int? = null,
    val repCount: Int = 0,
    val topFault: String? = null,
    /** 0..1 analysis confidence; null when not computed. */
    val confidence: Double? = null,
    /** Compact per-rep result JSON from the trainer (never raw video). */
    val resultJson: String = "",
    val videoUri: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null
)

@Entity(tableName = "body_metrics")
data class BodyMetricEntity(
    @PrimaryKey val id: String,
    /** weight | waist | chest | arm | thigh | ... */
    val type: String,
    val value: Double,
    val unit: String,
    val recordedAt: Long,
    val notes: String = "",
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null
)

/** Batch 7 daily readiness check-in; one row per local day (dateMillis = day start). */
@Entity(tableName = "readiness_checkins", indices = [Index("dateMillis")])
data class ReadinessCheckInEntity(
    @PrimaryKey val id: String,
    val dateMillis: Long,
    /** 1..5, 5 = best sleep. */
    val sleep: Int,
    /** 1..5, 5 = very sore. */
    val soreness: Int,
    /** 1..5, 5 = highest energy. */
    val energy: Int,
    val notes: String = "",
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null
)
