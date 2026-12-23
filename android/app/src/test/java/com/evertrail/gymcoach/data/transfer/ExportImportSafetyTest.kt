package com.evertrail.gymcoach.data.transfer

import com.evertrail.gymcoach.data.AppSettings
import com.evertrail.gymcoach.data.BodyMetricEntity
import com.evertrail.gymcoach.data.EquipmentAccess
import com.evertrail.gymcoach.data.ExerciseEntity
import com.evertrail.gymcoach.data.ExperienceLevel
import com.evertrail.gymcoach.data.ReadinessCheckInEntity
import com.evertrail.gymcoach.data.RoutineEntity
import com.evertrail.gymcoach.data.RoutineExerciseEntity
import com.evertrail.gymcoach.data.SetEntryEntity
import com.evertrail.gymcoach.data.TrainingGoal
import com.evertrail.gymcoach.data.UnitSystem
import com.evertrail.gymcoach.data.WorkoutEntity
import com.evertrail.gymcoach.data.WorkoutExerciseEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Data-safety tests: validate-first import, settings completeness,
 * CSV history integrity. Room in-memory tests are not set up in this
 * project (no robolectric/room-testing, no androidTest source set),
 * so these cover the serialization/mapping/merge layer that
 * TransferRepository runs inside its transaction.
 */
class ExportImportSafetyTest {

    private fun bundle() = ExportBundle(
        exportedAt = 1_700_000_000_000L,
        exercises = listOf(
            ExerciseEntity(
                id = "bench", name = "Bench", primaryMuscle = "Chest",
                createdAt = 1L, updatedAt = 2L
            ),
            ExerciseEntity(
                id = "custom-1", name = "My Move", primaryMuscle = "Back",
                isCustom = true, isFavorite = true, createdAt = 1L, updatedAt = 2L
            )
        ),
        routines = listOf(
            RoutineEntity(id = "r1", name = "Push", createdAt = 1L, updatedAt = 2L)
        ),
        routineExercises = listOf(
            RoutineExerciseEntity(
                id = "re1", routineId = "r1", exerciseId = "custom-1",
                orderIndex = 0, targetSets = 4, targetRepsMin = 6,
                targetRepsMax = 8, restSec = 120, createdAt = 1L, updatedAt = 2L
            )
        ),
        workouts = listOf(
            WorkoutEntity(
                id = "w1", name = "Push day", startedAt = 1_700_000_000_000L,
                endedAt = 1_700_003_600_000L, routineId = "r1",
                createdAt = 1_700_000_000_000L, updatedAt = 1_700_003_600_000L
            )
        ),
        workoutExercises = listOf(
            WorkoutExerciseEntity(
                id = "we1", workoutId = "w1", exerciseId = "bench",
                orderIndex = 0, createdAt = 1L, updatedAt = 2L
            )
        ),
        sets = listOf(
            SetEntryEntity(
                id = "s1", workoutExerciseId = "we1", orderIndex = 0,
                weightKg = 100.0, reps = 5, rpe = 8.5,
                completedAt = 1_700_000_600_000L, createdAt = 1L, updatedAt = 2L
            )
        ),
        bodyMetrics = listOf(
            BodyMetricEntity(
                id = "bm1", type = "weight", value = 82.5, unit = "kg",
                recordedAt = 1_700_000_000_000L, createdAt = 1L, updatedAt = 2L
            )
        ),
        readinessCheckIns = listOf(
            ReadinessCheckInEntity(
                id = "rc1", dateMillis = 1_699_920_000_000L,
                sleep = 4, soreness = 2, energy = 5, createdAt = 1L, updatedAt = 2L
            )
        )
    )

    @Test
    fun exportImportRoundTripIsLosslessAndReimportIsNoOp() {
        val original = bundle()
        val restored = ExportImport.fromJson(ExportImport.toJson(original))
        assertEquals(original, restored)
        // Restoring into an empty database, then restoring the same
        // file again, must not duplicate a single row.
        val (once, first) = ExportImport.merge(ExportBundle(exportedAt = 0L), restored)
        assertEquals(original.exercises, once.exercises)
        assertEquals(original.sets, once.sets)
        assertTrue(first.inserted > 0)
        val (twice, second) = ExportImport.merge(once, restored)
        assertEquals(once, twice)
        assertEquals(0, second.inserted)
        assertEquals(0, second.updated)
    }

    @Test
    fun validateRejectsDuplicateAndBlankIds() {
        val dup = bundle().copy(
            workouts = bundle().workouts + bundle().workouts.single()
        )
        assertThrows(IllegalArgumentException::class.java) {
            ExportImport.validate(dup)
        }
        val blank = bundle().copy(
            sets = listOf(bundle().sets.single().copy(id = " "))
        )
        assertThrows(IllegalArgumentException::class.java) {
            ExportImport.fromJson(ExportImport.toJson(bundle()).replace("\"s1\"", "\" \""))
        }
        assertThrows(IllegalArgumentException::class.java) {
            ExportImport.validate(blank)
        }
    }

    @Test
    fun validateRejectsImpossibleValues() {
        fun bad(mutated: ExportBundle) =
            assertThrows(IllegalArgumentException::class.java) {
                ExportImport.validate(mutated)
            }
        bad(bundle().copy(sets = listOf(bundle().sets.single().copy(weightKg = -5.0))))
        bad(bundle().copy(sets = listOf(bundle().sets.single().copy(weightKg = Double.NaN))))
        bad(bundle().copy(sets = listOf(bundle().sets.single().copy(rpe = 42.0))))
        bad(bundle().copy(bodyMetrics = listOf(bundle().bodyMetrics.single().copy(value = 0.0))))
        bad(
            bundle().copy(
                readinessCheckIns = listOf(bundle().readinessCheckIns.single().copy(sleep = 9))
            )
        )
        bad(
            bundle().copy(
                routineExercises = listOf(
                    bundle().routineExercises.single().copy(targetRepsMin = 10, targetRepsMax = 5)
                )
            )
        )
    }

    @Test
    fun validateReferencesCatchesOrphansOnlyWhenAsked() {
        val orphan = bundle().copy(
            sets = listOf(bundle().sets.single().copy(workoutExerciseId = "missing"))
        )
        // A partial bundle may legitimately reference rows already in
        // the database, so plain validation passes...
        ExportImport.validate(orphan)
        // ...but the merged snapshot must be referentially complete.
        assertThrows(IllegalArgumentException::class.java) {
            ExportImport.validate(orphan, checkReferences = true)
        }
        // Dangling optional references (routine deleted since) are fine.
        val danglingRoutine = bundle().copy(
            workouts = listOf(bundle().workouts.single().copy(routineId = "gone"))
        )
        ExportImport.validate(danglingRoutine, checkReferences = true)
    }

    @Test
    fun settingsRoundTripCoversRemindersDeloadAndClears() {
        val settings = AppSettings(
            onboardingCompleted = true,
            goal = TrainingGoal.MUSCLE,
            experience = ExperienceLevel.INTERMEDIATE,
            equipment = EquipmentAccess.FULL_GYM,
            units = UnitSystem.LB,
            onboardingRoutineId = "r1",
            onboardingRoutineName = "Push",
            bodyweightKg = 82.5,
            heightText = "181",
            heightPersisted = true,
            reminderEnabled = true,
            reminderDays = setOf(2, 4, 6),
            reminderHour = 6,
            reminderMinute = 15,
            deloadActive = true,
            deloadUntilMillis = 1_700_604_800_000L
        )
        val map = ExportImport.settingsToMap(settings)
        val restored = ExportImport.applySettingsMap(AppSettings(), map)
        assertEquals(map, ExportImport.settingsToMap(restored))
        assertEquals(settings.goal, restored.goal)
        assertEquals(settings.reminderDays, restored.reminderDays)
        assertEquals(settings.deloadUntilMillis, restored.deloadUntilMillis)

        // Explicit clears: a backup with no goal/bodyweight/routine
        // must clear them on restore, not leave the old profile.
        val cleared = ExportImport.applySettingsMap(
            settings, ExportImport.settingsToMap(AppSettings(onboardingCompleted = true))
        )
        assertNull(cleared.goal)
        assertNull(cleared.bodyweightKg)
        assertNull(cleared.onboardingRoutineId)
        assertFalse(cleared.reminderEnabled)
        assertNull(cleared.deloadUntilMillis)
    }

    @Test
    fun unpersistedDefaultHeightIsNotExportedAsMeasured() {
        val map = ExportImport.settingsToMap(AppSettings()) // height 178, not persisted
        assertEquals("false", map["heightPersisted"])
        assertEquals("", map["heightText"])
        val restored = ExportImport.applySettingsMap(
            AppSettings(heightText = "190", heightPersisted = true), map
        )
        assertFalse(restored.heightPersisted)
    }

    @Test
    fun corruptSettingsAreRejectedNotDefaulted() {
        for (bad in listOf(
            mapOf("goal" to "SHREDDED"),
            mapOf("units" to "STONE"),
            mapOf("bodyweightKg" to "NaN"),
            mapOf("reminderHour" to "25"),
            mapOf("reminderDays" to "1,9"),
            mapOf("onboardingCompleted" to "yes")
        )) {
            assertThrows(IllegalArgumentException::class.java) {
                ExportImport.validateSettings(bad)
            }
        }
        // Legacy session-only keys are accepted (and ignored on apply).
        ExportImport.validateSettings(mapOf("backend" to "MEDIAPIPE_FULL"))
    }

    @Test
    fun csvExcludesDeletedRowsAndEscapesFormulas() {
        val withDeleted = bundle().copy(
            sets = bundle().sets + SetEntryEntity(
                id = "s-deleted", workoutExerciseId = "we1", orderIndex = 1,
                weightKg = 999.0, reps = 1, notes = "=SUM(A1:A9)",
                createdAt = 1L, updatedAt = 2L, deletedAt = 3L
            ) + SetEntryEntity(
                id = "s2", workoutExerciseId = "we1", orderIndex = 2,
                weightKg = 60.0, reps = 8, notes = "=cmd",
                completedAt = 1_700_000_700_000L, createdAt = 1L, updatedAt = 2L
            )
        )
        val csv = ExportImport.workoutsCsv(withDeleted)
        assertFalse(csv.contains("s-deleted"))
        assertFalse(csv.contains("999"))
        assertTrue(csv.contains("'=cmd"))
    }

    @Test
    fun csvRoundTripPreservesHistoryAndReimportIsNoOp() {
        val csv = ExportImport.workoutsCsv(bundle())
        val parsed = ExportImport.fromWorkoutsCsv(csv)
        assertEquals(1, parsed.workouts.size)
        assertEquals("Push day", parsed.workouts.single().name)
        val set = parsed.sets.single()
        assertEquals("s1", set.id)
        assertEquals(100.0, set.weightKg!!, 0.0)
        assertEquals(5, set.reps)
        assertEquals(8.5, set.rpe!!, 0.0)
        assertEquals("bench", parsed.workoutExercises.single().exerciseId)
        val (once, _) = ExportImport.merge(ExportBundle(exportedAt = 0L), parsed)
        val (twice, second) = ExportImport.merge(once, ExportImport.fromWorkoutsCsv(csv))
        assertEquals(once, twice)
        assertEquals(0, second.inserted)
    }

    @Test
    fun csvImportRejectsBadFilesWholesale() {
        val csv = ExportImport.workoutsCsv(bundle())
        assertThrows(IllegalArgumentException::class.java) {
            ExportImport.fromWorkoutsCsv("date,exercise,weight\n2024-01-01,Bench,100\n")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ExportImport.fromWorkoutsCsv(csv.replace("100", "-100"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            ExportImport.fromWorkoutsCsv(csv + csv.lines()[1] + "\n") // duplicate set_id
        }
        assertThrows(IllegalArgumentException::class.java) {
            // Same workout_id, conflicting workout name.
            val twoRows = csv.trimEnd('\n') + "\n" +
                csv.lines()[1].replace("Push day", "Other").replace("s1", "s9") + "\n"
            ExportImport.fromWorkoutsCsv(twoRows)
        }
        assertThrows(IllegalArgumentException::class.java) {
            ExportImport.fromWorkoutsCsv(ExportImport.CSV_HEADER + "\n\"unterminated")
        }
    }
}
