package com.evertrail.gymcoach.data.transfer

import com.evertrail.gymcoach.data.BodyMetricEntity
import com.evertrail.gymcoach.data.ExerciseEntity
import com.evertrail.gymcoach.data.FormAnalysisEntity
import com.evertrail.gymcoach.data.RoutineEntity
import com.evertrail.gymcoach.data.RoutineExerciseEntity
import com.evertrail.gymcoach.data.SetEntryEntity
import com.evertrail.gymcoach.data.WorkoutEntity
import com.evertrail.gymcoach.data.WorkoutExerciseEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportImportTest {

    private val tricky = "Quotes \"here\", comma, newline\nsecond line, emoji 🏋️, ünïcödé"

    private fun fullBundle(): ExportBundle = ExportBundle(
        schemaVersion = 1,
        exportedAt = 1_767_225_600_000L,
        settings = linkedMapOf(
            "exercise" to "squat",
            "backend" to "MEDIAPIPE_FULL",
            "accel" to "GPU",
            "trainingStyle" to "POWERLIFTING",
            "analysisQuality" to "HIGH",
            "heightText" to "181",
            "overridesText" to tricky
        ),
        exercises = listOf(
            ExerciseEntity(
                id = "barbell-bench-press",
                slug = "barbell-bench-press",
                name = "Barbell Bench Press",
                aliases = "bench,bb bench",
                primaryMuscle = "Chest",
                secondaryMuscles = "Triceps,Shoulders",
                equipment = "Barbell",
                difficulty = "Intermediate",
                movementPattern = "Horizontal Push",
                loggingType = "weight_reps",
                formTier = "A",
                formPresetKey = "bench_press",
                cues = "Retract scapula\nFeet planted",
                commonMistakes = tricky,
                alternatives = "dumbbell-bench-press",
                defaultRestSec = 120,
                incrementKg = 2.5,
                catalogVersion = 1,
                isCustom = false,
                isFavorite = true,
                createdAt = 1_000L,
                updatedAt = 2_000L,
                deletedAt = null
            ),
            ExerciseEntity(
                id = "custom-1",
                name = tricky,
                primaryMuscle = "Back",
                formPresetKey = null,
                incrementKg = 0.25,
                isCustom = true,
                createdAt = 3_000L,
                updatedAt = 4_000L,
                deletedAt = 5_000L
            )
        ),
        routines = listOf(
            RoutineEntity(
                id = "routine-push",
                name = "Push \"A\"",
                notes = tricky,
                isTemplate = true,
                orderIndex = 0,
                createdAt = 1_000L,
                updatedAt = 2_000L,
                deletedAt = null
            ),
            RoutineEntity(
                id = "routine-old",
                name = "Old",
                createdAt = 1_000L,
                updatedAt = 2_000L,
                deletedAt = 9_000L
            )
        ),
        routineExercises = listOf(
            RoutineExerciseEntity(
                id = "re-1",
                routineId = "routine-push",
                exerciseId = "barbell-bench-press",
                orderIndex = 0,
                targetSets = 4,
                targetRepsMin = 6,
                targetRepsMax = 8,
                restSec = 150,
                supersetGroupId = "ss-1",
                notes = tricky,
                createdAt = 1_000L,
                updatedAt = 2_000L,
                deletedAt = null
            ),
            RoutineExerciseEntity(
                id = "re-2",
                routineId = "routine-push",
                exerciseId = "custom-1",
                orderIndex = 1,
                targetSets = 3,
                targetRepsMin = null,
                targetRepsMax = null,
                restSec = null,
                supersetGroupId = null,
                createdAt = 1_000L,
                updatedAt = 2_000L,
                deletedAt = 3_000L
            )
        ),
        workouts = listOf(
            WorkoutEntity(
                id = "workout-1",
                name = "Push, heavy \"day\"",
                startedAt = 1_700_000_000_000L,
                endedAt = 1_700_003_600_000L,
                notes = tricky,
                routineId = "routine-push",
                createdAt = 1_700_000_000_000L,
                updatedAt = 1_700_003_600_000L,
                deletedAt = null
            ),
            WorkoutEntity(
                id = "workout-2",
                startedAt = 1_700_100_000_000L,
                endedAt = null,
                routineId = null,
                createdAt = 1_700_100_000_000L,
                updatedAt = 1_700_100_000_000L,
                deletedAt = 1_700_200_000_000L
            )
        ),
        workoutExercises = listOf(
            WorkoutExerciseEntity(
                id = "we-1",
                workoutId = "workout-1",
                exerciseId = "barbell-bench-press",
                orderIndex = 0,
                supersetGroupId = "ss-1",
                notes = tricky,
                createdAt = 1_000L,
                updatedAt = 2_000L,
                deletedAt = null
            ),
            WorkoutExerciseEntity(
                id = "we-2",
                workoutId = "workout-1",
                exerciseId = "custom-1",
                orderIndex = 1,
                supersetGroupId = null,
                createdAt = 1_000L,
                updatedAt = 2_000L,
                deletedAt = null
            )
        ),
        sets = listOf(
            SetEntryEntity(
                id = "set-1",
                workoutExerciseId = "we-1",
                orderIndex = 0,
                setType = "working",
                weightKg = 102.5,
                reps = 5,
                durationSec = null,
                distanceM = null,
                rpe = 8.5,
                rir = 2,
                tempo = "3-1-1",
                notes = tricky,
                completedAt = 1_700_000_600_000L,
                createdAt = 1_000L,
                updatedAt = 2_000L,
                deletedAt = null
            ),
            SetEntryEntity(
                id = "set-2",
                workoutExerciseId = "we-2",
                orderIndex = 0,
                setType = "warmup",
                weightKg = null,
                reps = null,
                durationSec = 60,
                distanceM = 400.25,
                rpe = null,
                rir = null,
                tempo = null,
                completedAt = null,
                createdAt = 1_000L,
                updatedAt = 2_000L,
                deletedAt = 3_000L
            )
        ),
        bodyMetrics = listOf(
            BodyMetricEntity(
                id = "bm-1",
                type = "weight",
                value = 82.35,
                unit = "kg",
                recordedAt = 1_700_000_000_000L,
                notes = tricky,
                createdAt = 1_000L,
                updatedAt = 2_000L,
                deletedAt = null
            ),
            BodyMetricEntity(
                id = "bm-2",
                type = "waist",
                value = 84.0,
                unit = "cm",
                recordedAt = 1_700_100_000_000L,
                createdAt = 1_000L,
                updatedAt = 2_000L,
                deletedAt = 3_000L
            )
        ),
        formAnalyses = listOf(
            FormAnalysisEntity(
                id = "fa-1",
                setEntryId = "set-1",
                exerciseId = "barbell-bench-press",
                exerciseKey = "bench_press",
                source = "live",
                score = 88,
                repCount = 5,
                topFault = tricky,
                confidence = 0.875,
                resultJson = "{\"reps\":[1,2],\"note\":\"a,b\"}",
                videoUri = "content://media/external/video/42",
                createdAt = 1_000L,
                updatedAt = 2_000L,
                deletedAt = null
            ),
            FormAnalysisEntity(
                id = "fa-2",
                setEntryId = null,
                exerciseId = null,
                exerciseKey = "squat",
                source = "upload",
                score = null,
                repCount = 0,
                topFault = null,
                confidence = null,
                resultJson = "",
                videoUri = null,
                createdAt = 1_000L,
                updatedAt = 2_000L,
                deletedAt = 3_000L
            )
        )
    )

    // ---- JSON round trip ----

    @Test
    fun jsonRoundTripsEveryCollectionIncludingNullsAndTrickyStrings() {
        val bundle = fullBundle()
        val parsed = ExportImport.fromJson(ExportImport.toJson(bundle))
        assertEquals(bundle, parsed)
    }

    @Test
    fun jsonRoundTripsEmptyBundle() {
        val bundle = ExportBundle(exportedAt = 42L)
        assertEquals(bundle, ExportImport.fromJson(ExportImport.toJson(bundle)))
    }

    @Test
    fun fromJsonToleratesMissingOptionalArraysAndSettings() {
        val parsed = ExportImport.fromJson(
            """{"schemaVersion":1,"exportedAt":123}"""
        )
        assertEquals(ExportBundle(exportedAt = 123L), parsed)
    }

    @Test
    fun fromJsonRejectsGarbage() {
        assertThrows(IllegalArgumentException::class.java) {
            ExportImport.fromJson("not json at all")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ExportImport.fromJson("[1,2,3]")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ExportImport.fromJson("")
        }
    }

    @Test
    fun fromJsonRejectsUnsupportedSchemaVersion() {
        assertThrows(IllegalArgumentException::class.java) {
            ExportImport.fromJson("""{"schemaVersion":99,"exportedAt":1}""")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ExportImport.fromJson("""{"exportedAt":1}""")
        }
    }

    @Test
    fun fromJsonRejectsMissingRequiredEntityFields() {
        // Exercise without a name.
        assertThrows(IllegalArgumentException::class.java) {
            ExportImport.fromJson(
                """{"schemaVersion":1,"exportedAt":1,"exercises":[
                    {"id":"x","primaryMuscle":"Chest","createdAt":1,"updatedAt":2}
                ]}"""
            )
        }
        // Mistyped required field.
        assertThrows(IllegalArgumentException::class.java) {
            ExportImport.fromJson(
                """{"schemaVersion":1,"exportedAt":1,"workouts":[
                    {"id":"w","startedAt":"soon","createdAt":1,"updatedAt":2}
                ]}"""
            )
        }
        // Settings values must be strings.
        assertThrows(IllegalArgumentException::class.java) {
            ExportImport.fromJson(
                """{"schemaVersion":1,"exportedAt":1,"settings":{"accel":3}}"""
            )
        }
    }

    // ---- Merge ----

    @Test
    fun mergeWithItselfIsIdempotent() {
        val bundle = fullBundle()
        val (merged, result) = ExportImport.merge(bundle, bundle)
        val rowCount = bundle.exercises.size + bundle.routines.size +
            bundle.routineExercises.size + bundle.workouts.size +
            bundle.workoutExercises.size + bundle.sets.size +
            bundle.bodyMetrics.size + bundle.formAnalyses.size
        assertEquals(ImportResult(inserted = 0, updated = 0, skipped = rowCount), result)
        assertEquals(bundle, merged)
    }

    @Test
    fun mergeNewerWinsOlderAndEqualSkippedNewInserted() {
        val existing = ExportBundle(
            exportedAt = 1_000L,
            settings = mapOf("accel" to "CPU", "exercise" to "squat"),
            exercises = listOf(
                ExerciseEntity(
                    id = "bench", name = "Bench", primaryMuscle = "Chest",
                    createdAt = 100L, updatedAt = 500L
                ),
                ExerciseEntity(
                    id = "squat", name = "Squat", primaryMuscle = "Quads",
                    createdAt = 100L, updatedAt = 500L
                ),
                ExerciseEntity(
                    id = "row", name = "Row", primaryMuscle = "Back",
                    createdAt = 100L, updatedAt = 500L
                )
            )
        )
        val imported = ExportBundle(
            exportedAt = 2_000L,
            settings = mapOf("accel" to "GPU"),
            exercises = listOf(
                // Newer: wins.
                ExerciseEntity(
                    id = "bench", name = "Bench Press", primaryMuscle = "Chest",
                    isFavorite = true, createdAt = 100L, updatedAt = 600L
                ),
                // Older: skipped.
                ExerciseEntity(
                    id = "squat", name = "Old Squat", primaryMuscle = "Quads",
                    createdAt = 100L, updatedAt = 400L
                ),
                // Equal updatedAt: skipped even though content differs.
                ExerciseEntity(
                    id = "row", name = "Changed Row", primaryMuscle = "Back",
                    createdAt = 100L, updatedAt = 500L
                ),
                // New id: inserted.
                ExerciseEntity(
                    id = "deadlift", name = "Deadlift", primaryMuscle = "Back",
                    createdAt = 700L, updatedAt = 700L
                )
            )
        )
        val (merged, result) = ExportImport.merge(existing, imported)
        assertEquals(ImportResult(inserted = 1, updated = 1, skipped = 2), result)
        assertEquals(
            listOf("bench", "squat", "row", "deadlift"),
            merged.exercises.map { it.id }
        )
        assertEquals("Bench Press", merged.exercises[0].name)
        assertTrue(merged.exercises[0].isFavorite)
        assertEquals("Squat", merged.exercises[1].name)
        assertEquals("Row", merged.exercises[2].name)
        // Imported settings win per key; untouched keys survive.
        assertEquals(mapOf("accel" to "GPU", "exercise" to "squat"), merged.settings)
        assertEquals(2_000L, merged.exportedAt)
    }

    @Test
    fun mergePropagatesSoftDeletes() {
        val existing = ExportBundle(
            exportedAt = 1_000L,
            workouts = listOf(
                WorkoutEntity(
                    id = "w1", startedAt = 100L, endedAt = 200L,
                    createdAt = 100L, updatedAt = 200L, deletedAt = null
                )
            )
        )
        val imported = ExportBundle(
            exportedAt = 2_000L,
            workouts = listOf(
                WorkoutEntity(
                    id = "w1", startedAt = 100L, endedAt = 200L,
                    createdAt = 100L, updatedAt = 900L, deletedAt = 900L
                )
            )
        )
        val (merged, result) = ExportImport.merge(existing, imported)
        assertEquals(ImportResult(inserted = 0, updated = 1, skipped = 0), result)
        assertEquals(900L, merged.workouts.single().deletedAt)
    }

    // ---- CSV ----

    @Test
    fun workoutsCsvHeaderQuotingAndRowCount() {
        val bundle = ExportBundle(
            exportedAt = 1L,
            exercises = listOf(
                ExerciseEntity(
                    id = "bench", name = "Bench, \"Press\"", primaryMuscle = "Chest",
                    createdAt = 1L, updatedAt = 1L
                )
            ),
            workouts = listOf(
                WorkoutEntity(
                    id = "w1", name = "Push day", startedAt = 1_700_000_000_000L,
                    endedAt = 1_700_003_600_000L, createdAt = 1L, updatedAt = 1L
                )
            ),
            workoutExercises = listOf(
                WorkoutExerciseEntity(
                    id = "we1", workoutId = "w1", exerciseId = "bench",
                    orderIndex = 0, createdAt = 1L, updatedAt = 1L
                )
            ),
            sets = listOf(
                SetEntryEntity(
                    id = "s1", workoutExerciseId = "we1", orderIndex = 0,
                    setType = "working", weightKg = 100.0, reps = 5,
                    rpe = 8.5, rir = 2, notes = "felt \"strong\", ok",
                    completedAt = 1_700_000_600_000L, createdAt = 1L, updatedAt = 1L
                ),
                SetEntryEntity(
                    id = "s2", workoutExerciseId = "we1", orderIndex = 1,
                    setType = "working", weightKg = 102.5, reps = 3,
                    createdAt = 1L, updatedAt = 1L
                )
            )
        )
        val csv = ExportImport.workoutsCsv(bundle)
        val lines = csv.trimEnd('\n').split('\n')
        assertEquals(3, lines.size) // header + 2 sets
        assertEquals(
            "workout_id,workout_name,workout_started_at,workout_ended_at," +
                "exercise_id,exercise_name,set_id,set_order_index,set_type," +
                "weight_kg,reps,duration_sec,distance_m,rpe,rir,completed_at,notes",
            lines[0]
        )
        assertEquals(
            "w1,Push day,1700000000000,1700003600000,bench,\"Bench, \"\"Press\"\"\"," +
                "s1,0,working,100,5,,,8.5,2,1700000600000,\"felt \"\"strong\"\", ok\"",
            lines[1]
        )
        // Nulls are empty fields; 102.5 keeps its fraction.
        assertEquals(
            "w1,Push day,1700000000000,1700003600000,bench,\"Bench, \"\"Press\"\"\"," +
                "s2,1,working,102.5,3,,,,,,",
            lines[2]
        )
    }

    @Test
    fun workoutsCsvQuotesNewlinesAndHandlesEmptyBundle() {
        val empty = ExportImport.workoutsCsv(ExportBundle(exportedAt = 1L))
        assertEquals(1, empty.trimEnd('\n').split('\n').size)

        val bundle = fullBundle()
        val csv = ExportImport.workoutsCsv(bundle)
        // The tricky set note contains a newline and must be quoted, so the
        // raw text holds the quoted multi-line field.
        assertTrue(csv.contains("\"" + tricky.replace("\"", "\"\"") + "\""))
        assertTrue(csv.startsWith("workout_id,workout_name,"))
    }
}
