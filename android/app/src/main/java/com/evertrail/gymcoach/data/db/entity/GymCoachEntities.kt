package com.evertrail.gymcoach.data.db.entity

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(tableName = "gym_places")
data class GymPlaceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val barWeightKg: Double,
    val equipmentJson: String,
    val platesJson: String,
    val dumbbellsJson: String,
    val isDefault: Boolean,
    val barDefaultsJson: String = "{}",
    val stackWeightsJson: String = "{}"
)

@Entity(
    tableName = "exercises",
    indices = [Index("primaryMuscle"), Index("equipment"), Index("isCustom"), Index("isRemote")]
)
data class ExerciseEntity(
    @PrimaryKey val id: String,
    val name: String,
    val primaryMuscle: String,
    val secondaryMusclesJson: String,
    val equipment: String,
    val isCompound: Boolean,
    val isBodyweight: Boolean,
    val isUnilateral: Boolean,
    val isPairedDumbbell: Boolean,
    val posePresetKey: String?,
    val defaultIncrementKg: Double,
    val aliasesJson: String,
    val isCustom: Boolean,
    val isRemote: Boolean,
    val instructionsJson: String,
    val mediaPath: String?,
    val videoPath: String?,
    val stickyNote: String,
    val isFavorite: Boolean = false,
    val unitOverride: String? = null,
    val isAssisted: Boolean = false,
    val logMode: String = "REPS",
    val level: String = "Intermediate"
)

@Entity(
    tableName = "exercise_aliases",
    indices = [Index("exerciseId")]
)
data class ExerciseAliasEntity(
    @PrimaryKey val normalizedAlias: String,
    val exerciseId: String,
    val source: String
)

@Entity(tableName = "routine_folders")
data class RoutineFolderEntity(
    @PrimaryKey val id: String,
    val name: String,
    val orderIndex: Int = 0
)

@Entity(tableName = "programmes")
data class ProgrammeEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val durationWeeks: Int,
    val routineIdsJson: String,
    val weeksJson: String,
    val currentWeek: Int,
    val isPaused: Boolean,
    val completedCycles: Int,
    val isActive: Boolean,
    val startedAtMs: Long
)

@Entity(
    tableName = "routines",
    indices = [Index("orderIndex")]
)
data class RoutineEntity(
    @PrimaryKey val id: String,
    val name: String,
    val splitTag: String,
    val folderId: String? = null,
    val routineType: String = "REGULAR",
    val orderIndex: Int = 0
)

@Entity(
    tableName = "routine_slots",
    foreignKeys = [
        ForeignKey(
            entity = RoutineEntity::class,
            parentColumns = ["id"],
            childColumns = ["routineId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("routineId"), Index("exerciseId")]
)
data class RoutineSlotEntity(
    @PrimaryKey val id: String,
    val routineId: String,
    val orderIndex: Int,
    val exerciseId: String,
    val targetSets: Int,
    val targetRepMin: Int,
    val targetRepMax: Int,
    val targetRir: Double,
    val restSeconds: Int,
    val progressionPolicy: String,
    val supersetGroupId: String?,
    val backupExerciseIdsJson: String = "[]",
    val setScheme: String = "STRAIGHT",
    val targetDurationSec: Int? = null,
    val rpeCap: Double? = null,
    val trainingMaxKg: Double? = null
)

@Entity(
    tableName = "workout_sessions",
    indices = [Index("startedAtMs"), Index("isActive"), Index("routineId")]
)
data class WorkoutSessionEntity(
    @PrimaryKey val id: String,
    val routineId: String?,
    val gymPlaceId: String,
    val name: String,
    val startedAtMs: Long,
    val finishedAtMs: Long?,
    val bodyweightKg: Double,
    val isDeload: Boolean,
    val noProg: Boolean,
    val sleepScore: Int?,
    val energyScore: Int?,
    val notes: String,
    val isActive: Boolean,
    val debriefJson: String? = null,
    val pausedAtMs: Long? = null,
    val pausedTotalMs: Long = 0L
)

@Entity(
    tableName = "workout_exercises",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sessionId"), Index("exerciseId")]
)
data class WorkoutExerciseEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val exerciseId: String,
    val orderIndex: Int,
    val supersetGroupId: String?,
    val swappedFromExerciseId: String?,
    val routineSlotIndex: Int?,
    val isUnilateral: Boolean,
    val isPairedDumbbell: Boolean,
    val targetSets: Int,
    val targetRepMin: Int,
    val targetRepMax: Int,
    val targetRir: Double,
    val restSeconds: Int,
    val progressionPolicy: String,
    val notes: String,
    val backupExerciseIdsJson: String = "[]",
    val logMode: String = "REPS",
    val unitOverride: String? = null,
    val setScheme: String = "STRAIGHT",
    val rpeCap: Double? = null,
    val trainingMaxKg: Double? = null
)

@Entity(
    tableName = "workout_sets",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutExerciseEntity::class,
            parentColumns = ["id"],
            childColumns = ["workoutExerciseId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("workoutExerciseId"), Index("formAnalysisId")]
)
data class WorkoutSetEntity(
    @PrimaryKey val id: String,
    val workoutExerciseId: String,
    val setIndex: Int,
    val setType: String,
    val weightKg: Double,
    val reps: Int,
    val leftReps: Int?,
    val rightReps: Int?,
    val warmupPct: Int?,
    val isBareBar: Boolean,
    val rir: Double?,
    val rpe: Double?,
    val completed: Boolean,
    val completedAtMs: Long?,
    val formAnalysisId: Long?,
    val linkedFormJson: String?,
    val prBadgesJson: String,
    val durationSec: Int? = null,
    val distanceKm: Double? = null,
    val inclinePct: Double? = null,
    val note: String = ""
)

@Entity(
    tableName = "form_analyses",
    indices = [Index("createdAtMs"), Index("exerciseKey")]
)
data class FormAnalysisEntity(
    @PrimaryKey val id: Long,
    val sourceLabel: String,
    val exerciseKey: String,
    val trainingStyle: String,
    val analysisQuality: String,
    val angleMode: String,
    val setScore: Int?,
    val repCount: Int,
    val velocityLossPct: Double?,
    val scoreTrendDelta: Int?,
    val topFix: String?,
    val reportJson: String,
    val coachResponseJson: String?,
    val benchmarkJson: String,
    val createdAtMs: Long
)

@Entity(tableName = "body_profiles")
data class BodyProfileEntity(
    @PrimaryKey val id: String = "primary",
    val heightCm: Double,
    val neckCm: Double,
    val torsoCm: Double,
    val upperArmCm: Double,
    val forearmCm: Double,
    val thighCm: Double,
    val shinCm: Double,
    val shoulderWidthCm: Double,
    val scanMethod: String,
    val scannedAtMs: Long
)

@Entity(tableName = "reference_templates")
data class ReferenceTemplateEntity(
    @PrimaryKey val id: String,
    val name: String,
    val cameraView: String,
    val primaryJoint: String,
    val toleranceDeg: Double,
    val templateJson: String,
    val createdAtMs: Long
)

@Entity(
    tableName = "body_weighins",
    indices = [Index("recordedAtMs")]
)
data class BodyWeighInEntity(
    @PrimaryKey val id: String,
    val recordedAtMs: Long,
    val weightKg: Double,
    val source: String,
    val note: String
)

// --- Relation projections ---

data class RoutineWithSlots(
    @Embedded val routine: RoutineEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "routineId"
    )
    val slots: List<RoutineSlotEntity>
)

data class WorkoutExerciseWithSets(
    @Embedded val exercise: WorkoutExerciseEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "workoutExerciseId"
    )
    val sets: List<WorkoutSetEntity>
)

data class WorkoutSessionWithExercises(
    @Embedded val session: WorkoutSessionEntity,
    @Relation(
        entity = WorkoutExerciseEntity::class,
        parentColumn = "id",
        entityColumn = "sessionId"
    )
    val exercises: List<WorkoutExerciseWithSets>
)
