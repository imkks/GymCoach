package com.evertrail.gymcoach.data.transfer

import android.content.Context
import androidx.room.withTransaction
import com.evertrail.gymcoach.data.BodyMetricEntity
import com.evertrail.gymcoach.data.ExerciseEntity
import com.evertrail.gymcoach.data.FormAnalysisEntity
import com.evertrail.gymcoach.data.GymCoachDatabase
import com.evertrail.gymcoach.data.ReadinessCheckInEntity
import com.evertrail.gymcoach.data.RoutineEntity
import com.evertrail.gymcoach.data.RoutineExerciseEntity
import com.evertrail.gymcoach.data.SetEntryEntity
import com.evertrail.gymcoach.data.SettingsRepository
import com.evertrail.gymcoach.data.WorkoutEntity
import com.evertrail.gymcoach.data.WorkoutExerciseEntity
import com.evertrail.gymcoach.data.accelModeOrDefault
import com.evertrail.gymcoach.data.analysisQualityOrDefault
import com.evertrail.gymcoach.data.backendKindOrDefault
import com.evertrail.gymcoach.data.trainingStyleOrDefault
import com.evertrail.gymcoach.data.equipmentAccessOrNull
import com.evertrail.gymcoach.data.experienceLevelOrNull
import com.evertrail.gymcoach.data.trainingGoalOrNull
import com.evertrail.gymcoach.data.unitSystemOrDefault
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Lossless export/import for Batch 5. A bundle carries every row of every
 * table (including soft-deleted rows, so deletions propagate on merge)
 * plus the app settings as a string map.
 *
 * Settings keys: `exercise`, `backend`, `accel`, `trainingStyle`,
 * `analysisQuality` (enum names), `heightText`, `overridesText`.
 * `heightPersisted` is not exported; importing a `heightText` marks the
 * height as explicitly set.
 */
data class ExportBundle(
    val schemaVersion: Int = 1,
    val exportedAt: Long,
    val settings: Map<String, String> = emptyMap(),
    val exercises: List<ExerciseEntity> = emptyList(),
    val routines: List<RoutineEntity> = emptyList(),
    val routineExercises: List<RoutineExerciseEntity> = emptyList(),
    val workouts: List<WorkoutEntity> = emptyList(),
    val workoutExercises: List<WorkoutExerciseEntity> = emptyList(),
    val sets: List<SetEntryEntity> = emptyList(),
    val bodyMetrics: List<BodyMetricEntity> = emptyList(),
    val formAnalyses: List<FormAnalysisEntity> = emptyList(),
    val readinessCheckIns: List<ReadinessCheckInEntity> = emptyList()
)

/** Row counts from a merge/import. Settings are not counted. */
data class ImportResult(val inserted: Int, val updated: Int, val skipped: Int)

object ExportImport {

    const val CURRENT_SCHEMA_VERSION: Int = 1

    // ---- JSON ----

    fun toJson(bundle: ExportBundle): String {
        val root = JSONObject()
        root.put("schemaVersion", bundle.schemaVersion)
        root.put("exportedAt", bundle.exportedAt)
        root.put("settings", JSONObject().apply {
            for ((key, value) in bundle.settings) put(key, value)
        })
        root.put("exercises", bundle.exercises.toJsonArray { it.toJson() })
        root.put("routines", bundle.routines.toJsonArray { it.toJson() })
        root.put("routineExercises", bundle.routineExercises.toJsonArray { it.toJson() })
        root.put("workouts", bundle.workouts.toJsonArray { it.toJson() })
        root.put("workoutExercises", bundle.workoutExercises.toJsonArray { it.toJson() })
        root.put("sets", bundle.sets.toJsonArray { it.toJson() })
        root.put("bodyMetrics", bundle.bodyMetrics.toJsonArray { it.toJson() })
        root.put("formAnalyses", bundle.formAnalyses.toJsonArray { it.toJson() })
        root.put("readinessCheckIns", bundle.readinessCheckIns.toJsonArray { it.toJson() })
        return root.toString(2)
    }

    /**
     * Parses a bundle. Missing optional arrays/settings default to empty,
     * and entity fields with entity-level defaults fall back to those
     * defaults. Throws [IllegalArgumentException] on malformed JSON, an
     * unsupported [ExportBundle.schemaVersion], or a missing/mistyped
     * required field.
     */
    fun fromJson(text: String): ExportBundle {
        val root = try {
            JSONObject(text)
        } catch (e: JSONException) {
            throw IllegalArgumentException("Not a valid GymCoach export: ${e.message}", e)
        }
        val schemaVersion = root.reqInt("schemaVersion")
        if (schemaVersion != CURRENT_SCHEMA_VERSION) {
            throw IllegalArgumentException(
                "Unsupported export schemaVersion $schemaVersion " +
                    "(this app reads version $CURRENT_SCHEMA_VERSION)"
            )
        }
        return ExportBundle(
            schemaVersion = schemaVersion,
            exportedAt = root.reqLong("exportedAt"),
            settings = root.optSettings(),
            exercises = root.optEntityArray("exercises") { it.toExercise() },
            routines = root.optEntityArray("routines") { it.toRoutine() },
            routineExercises = root.optEntityArray("routineExercises") {
                it.toRoutineExercise()
            },
            workouts = root.optEntityArray("workouts") { it.toWorkout() },
            workoutExercises = root.optEntityArray("workoutExercises") {
                it.toWorkoutExercise()
            },
            sets = root.optEntityArray("sets") { it.toSetEntry() },
            bodyMetrics = root.optEntityArray("bodyMetrics") { it.toBodyMetric() },
            formAnalyses = root.optEntityArray("formAnalyses") { it.toFormAnalysis() },
            readinessCheckIns = root.optEntityArray("readinessCheckIns") { it.toReadinessCheckIn() }
        )
    }

    // ---- CSV ----

    /**
     * One row per set, joined with its workout and exercise names, sorted
     * by workout start then exercise/set order. Sets whose join rows are
     * missing still get a row with blank joined fields. RFC 4180 quoting;
     * timestamps are epoch millis; empty fields are nulls.
     */
    fun workoutsCsv(bundle: ExportBundle): String {
        val workoutById = bundle.workouts.associateBy { it.id }
        val exerciseById = bundle.exercises.associateBy { it.id }
        val workoutExerciseById = bundle.workoutExercises.associateBy { it.id }

        data class Row(
            val workout: WorkoutEntity?,
            val workoutExercise: WorkoutExerciseEntity?,
            val exercise: ExerciseEntity?,
            val set: SetEntryEntity
        )

        val rows = bundle.sets.map { set ->
            val workoutExercise = workoutExerciseById[set.workoutExerciseId]
            Row(
                workout = workoutExercise?.let { workoutById[it.workoutId] },
                workoutExercise = workoutExercise,
                exercise = workoutExercise?.let { exerciseById[it.exerciseId] },
                set = set
            )
        }.sortedWith(
            compareBy<Row> { it.workout?.startedAt ?: Long.MAX_VALUE }
                .thenBy { it.workout?.id ?: "" }
                .thenBy { it.workoutExercise?.orderIndex ?: Int.MAX_VALUE }
                .thenBy { it.set.orderIndex }
                .thenBy { it.set.id }
        )

        val out = StringBuilder()
        out.append(
            "workout_id,workout_name,workout_started_at,workout_ended_at," +
                "exercise_id,exercise_name,set_id,set_order_index,set_type," +
                "weight_kg,reps,duration_sec,distance_m,rpe,rir,completed_at,notes\n"
        )
        for (row in rows) {
            val set = row.set
            val fields = listOf(
                row.workout?.id ?: "",
                row.workout?.name ?: "",
                row.workout?.startedAt?.toString() ?: "",
                row.workout?.endedAt?.toString() ?: "",
                row.exercise?.id ?: "",
                row.exercise?.name ?: "",
                set.id,
                set.orderIndex.toString(),
                set.setType,
                set.weightKg?.let { formatCsvDouble(it) } ?: "",
                set.reps?.toString() ?: "",
                set.durationSec?.toString() ?: "",
                set.distanceM?.let { formatCsvDouble(it) } ?: "",
                set.rpe?.let { formatCsvDouble(it) } ?: "",
                set.rir?.toString() ?: "",
                set.completedAt?.toString() ?: "",
                set.notes
            )
            out.append(fields.joinToString(",") { csvField(it) }).append('\n')
        }
        return out.toString()
    }

    // ---- Merge ----

    /**
     * Merges [imported] into [existing] by id per collection: unknown ids
     * are inserted, rows with a newer `updatedAt` replace the existing
     * row, and older-or-equal rows are skipped (so merging a bundle with
     * itself is a no-op). Imported settings win per key. Existing row
     * order is preserved; inserted rows append in imported order.
     */
    fun merge(existing: ExportBundle, imported: ExportBundle): Pair<ExportBundle, ImportResult> {
        val exercises = mergeRows(existing.exercises, imported.exercises, { it.id }, { it.updatedAt })
        val routines = mergeRows(existing.routines, imported.routines, { it.id }, { it.updatedAt })
        val routineExercises = mergeRows(
            existing.routineExercises, imported.routineExercises, { it.id }, { it.updatedAt }
        )
        val workouts = mergeRows(existing.workouts, imported.workouts, { it.id }, { it.updatedAt })
        val workoutExercises = mergeRows(
            existing.workoutExercises, imported.workoutExercises, { it.id }, { it.updatedAt }
        )
        val sets = mergeRows(existing.sets, imported.sets, { it.id }, { it.updatedAt })
        val bodyMetrics = mergeRows(
            existing.bodyMetrics, imported.bodyMetrics, { it.id }, { it.updatedAt }
        )
        val formAnalyses = mergeRows(
            existing.formAnalyses, imported.formAnalyses, { it.id }, { it.updatedAt }
        )
        val readinessCheckIns = mergeRows(
            existing.readinessCheckIns, imported.readinessCheckIns, { it.id }, { it.updatedAt }
        )
        val outcomes = listOf(
            exercises, routines, routineExercises, workouts,
            workoutExercises, sets, bodyMetrics, formAnalyses, readinessCheckIns
        )
        val merged = ExportBundle(
            schemaVersion = existing.schemaVersion,
            exportedAt = maxOf(existing.exportedAt, imported.exportedAt),
            settings = existing.settings + imported.settings,
            exercises = exercises.rows,
            routines = routines.rows,
            routineExercises = routineExercises.rows,
            workouts = workouts.rows,
            workoutExercises = workoutExercises.rows,
            sets = sets.rows,
            bodyMetrics = bodyMetrics.rows,
            formAnalyses = formAnalyses.rows,
            readinessCheckIns = readinessCheckIns.rows
        )
        val result = ImportResult(
            inserted = outcomes.sumOf { it.inserted },
            updated = outcomes.sumOf { it.updated },
            skipped = outcomes.sumOf { it.skipped }
        )
        return merged to result
    }

    private class MergeOutcome<T>(
        val rows: List<T>,
        val inserted: Int,
        val updated: Int,
        val skipped: Int
    )

    private fun <T> mergeRows(
        existing: List<T>,
        imported: List<T>,
        id: (T) -> String,
        updatedAt: (T) -> Long
    ): MergeOutcome<T> {
        val byId = LinkedHashMap<String, T>()
        for (row in existing) byId[id(row)] = row
        var inserted = 0
        var updated = 0
        var skipped = 0
        for (row in imported) {
            val current = byId[id(row)]
            when {
                current == null -> {
                    byId[id(row)] = row
                    inserted++
                }
                updatedAt(row) > updatedAt(current) -> {
                    byId[id(row)] = row
                    updated++
                }
                else -> skipped++
            }
        }
        return MergeOutcome(byId.values.toList(), inserted, updated, skipped)
    }

    private fun csvField(value: String): String =
        if (value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else {
            value
        }

    /** "100" for 100.0, "102.5" for 102.5. */
    private fun formatCsvDouble(value: Double): String =
        if (value.isFinite() && value == value.toLong().toDouble() &&
            kotlin.math.abs(value) < 1e15
        ) {
            value.toLong().toString()
        } else {
            value.toString()
        }

    // ---- Entity serializers ----

    private fun <T> List<T>.toJsonArray(serialize: (T) -> JSONObject): JSONArray =
        JSONArray().apply { for (item in this@toJsonArray) put(serialize(item)) }

    private fun JSONObject.putNullable(key: String, value: Any?) {
        put(key, value ?: JSONObject.NULL)
    }

    private fun ExerciseEntity.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("slug", slug)
        put("name", name)
        put("aliases", aliases)
        put("primaryMuscle", primaryMuscle)
        put("secondaryMuscles", secondaryMuscles)
        put("equipment", equipment)
        put("difficulty", difficulty)
        put("movementPattern", movementPattern)
        put("loggingType", loggingType)
        put("formTier", formTier)
        putNullable("formPresetKey", formPresetKey)
        put("cues", cues)
        put("commonMistakes", commonMistakes)
        put("alternatives", alternatives)
        put("defaultRestSec", defaultRestSec)
        put("incrementKg", incrementKg)
        put("catalogVersion", catalogVersion)
        put("isCustom", isCustom)
        put("isFavorite", isFavorite)
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
        putNullable("deletedAt", deletedAt)
    }

    private fun JSONObject.toExercise(): ExerciseEntity = ExerciseEntity(
        id = reqString("id"),
        slug = optString("slug", ""),
        name = reqString("name"),
        aliases = optString("aliases", ""),
        primaryMuscle = reqString("primaryMuscle"),
        secondaryMuscles = optString("secondaryMuscles", ""),
        equipment = optString("equipment", ""),
        difficulty = optString("difficulty", ""),
        movementPattern = optString("movementPattern", ""),
        loggingType = optString("loggingType", "weight_reps"),
        formTier = optString("formTier", "C"),
        formPresetKey = nullableString("formPresetKey"),
        cues = optString("cues", ""),
        commonMistakes = optString("commonMistakes", ""),
        alternatives = optString("alternatives", ""),
        defaultRestSec = optInt("defaultRestSec", 90),
        incrementKg = optDouble("incrementKg", 2.5),
        catalogVersion = optInt("catalogVersion", 0),
        isCustom = optBoolean("isCustom", false),
        isFavorite = optBoolean("isFavorite", false),
        createdAt = reqLong("createdAt"),
        updatedAt = reqLong("updatedAt"),
        deletedAt = nullableLong("deletedAt")
    )

    private fun WorkoutEntity.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("startedAt", startedAt)
        putNullable("endedAt", endedAt)
        put("notes", notes)
        putNullable("routineId", routineId)
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
        putNullable("deletedAt", deletedAt)
    }

    private fun JSONObject.toWorkout(): WorkoutEntity = WorkoutEntity(
        id = reqString("id"),
        name = optString("name", ""),
        startedAt = reqLong("startedAt"),
        endedAt = nullableLong("endedAt"),
        notes = optString("notes", ""),
        routineId = nullableString("routineId"),
        createdAt = reqLong("createdAt"),
        updatedAt = reqLong("updatedAt"),
        deletedAt = nullableLong("deletedAt")
    )

    private fun WorkoutExerciseEntity.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("workoutId", workoutId)
        put("exerciseId", exerciseId)
        put("orderIndex", orderIndex)
        putNullable("supersetGroupId", supersetGroupId)
        put("notes", notes)
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
        putNullable("deletedAt", deletedAt)
    }

    private fun JSONObject.toWorkoutExercise(): WorkoutExerciseEntity =
        WorkoutExerciseEntity(
            id = reqString("id"),
            workoutId = reqString("workoutId"),
            exerciseId = reqString("exerciseId"),
            orderIndex = reqInt("orderIndex"),
            supersetGroupId = nullableString("supersetGroupId"),
            notes = optString("notes", ""),
            createdAt = reqLong("createdAt"),
            updatedAt = reqLong("updatedAt"),
            deletedAt = nullableLong("deletedAt")
        )

    private fun RoutineEntity.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("notes", notes)
        put("isTemplate", isTemplate)
        put("orderIndex", orderIndex)
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
        putNullable("deletedAt", deletedAt)
    }

    private fun JSONObject.toRoutine(): RoutineEntity = RoutineEntity(
        id = reqString("id"),
        name = reqString("name"),
        notes = optString("notes", ""),
        isTemplate = optBoolean("isTemplate", false),
        orderIndex = optInt("orderIndex", 0),
        createdAt = reqLong("createdAt"),
        updatedAt = reqLong("updatedAt"),
        deletedAt = nullableLong("deletedAt")
    )

    private fun RoutineExerciseEntity.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("routineId", routineId)
        put("exerciseId", exerciseId)
        put("orderIndex", orderIndex)
        put("targetSets", targetSets)
        putNullable("targetRepsMin", targetRepsMin)
        putNullable("targetRepsMax", targetRepsMax)
        putNullable("restSec", restSec)
        putNullable("supersetGroupId", supersetGroupId)
        put("notes", notes)
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
        putNullable("deletedAt", deletedAt)
    }

    private fun JSONObject.toRoutineExercise(): RoutineExerciseEntity =
        RoutineExerciseEntity(
            id = reqString("id"),
            routineId = reqString("routineId"),
            exerciseId = reqString("exerciseId"),
            orderIndex = reqInt("orderIndex"),
            targetSets = optInt("targetSets", 3),
            targetRepsMin = nullableInt("targetRepsMin"),
            targetRepsMax = nullableInt("targetRepsMax"),
            restSec = nullableInt("restSec"),
            supersetGroupId = nullableString("supersetGroupId"),
            notes = optString("notes", ""),
            createdAt = reqLong("createdAt"),
            updatedAt = reqLong("updatedAt"),
            deletedAt = nullableLong("deletedAt")
        )

    private fun SetEntryEntity.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("workoutExerciseId", workoutExerciseId)
        put("orderIndex", orderIndex)
        put("setType", setType)
        putNullable("weightKg", weightKg)
        putNullable("reps", reps)
        putNullable("durationSec", durationSec)
        putNullable("distanceM", distanceM)
        putNullable("rpe", rpe)
        putNullable("rir", rir)
        putNullable("tempo", tempo)
        put("notes", notes)
        putNullable("completedAt", completedAt)
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
        putNullable("deletedAt", deletedAt)
    }

    private fun JSONObject.toSetEntry(): SetEntryEntity = SetEntryEntity(
        id = reqString("id"),
        workoutExerciseId = reqString("workoutExerciseId"),
        orderIndex = reqInt("orderIndex"),
        setType = optString("setType", "working"),
        weightKg = nullableDouble("weightKg"),
        reps = nullableInt("reps"),
        durationSec = nullableInt("durationSec"),
        distanceM = nullableDouble("distanceM"),
        rpe = nullableDouble("rpe"),
        rir = nullableInt("rir"),
        tempo = nullableString("tempo"),
        notes = optString("notes", ""),
        completedAt = nullableLong("completedAt"),
        createdAt = reqLong("createdAt"),
        updatedAt = reqLong("updatedAt"),
        deletedAt = nullableLong("deletedAt")
    )

    private fun FormAnalysisEntity.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        putNullable("setEntryId", setEntryId)
        putNullable("exerciseId", exerciseId)
        put("exerciseKey", exerciseKey)
        put("source", source)
        putNullable("score", score)
        put("repCount", repCount)
        putNullable("topFault", topFault)
        putNullable("confidence", confidence)
        put("resultJson", resultJson)
        putNullable("videoUri", videoUri)
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
        putNullable("deletedAt", deletedAt)
    }

    private fun JSONObject.toFormAnalysis(): FormAnalysisEntity = FormAnalysisEntity(
        id = reqString("id"),
        setEntryId = nullableString("setEntryId"),
        exerciseId = nullableString("exerciseId"),
        exerciseKey = reqString("exerciseKey"),
        source = reqString("source"),
        score = nullableInt("score"),
        repCount = optInt("repCount", 0),
        topFault = nullableString("topFault"),
        confidence = nullableDouble("confidence"),
        resultJson = optString("resultJson", ""),
        videoUri = nullableString("videoUri"),
        createdAt = reqLong("createdAt"),
        updatedAt = reqLong("updatedAt"),
        deletedAt = nullableLong("deletedAt")
    )

    private fun BodyMetricEntity.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("type", type)
        put("value", value)
        put("unit", unit)
        put("recordedAt", recordedAt)
        put("notes", notes)
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
        putNullable("deletedAt", deletedAt)
    }

    private fun JSONObject.toBodyMetric(): BodyMetricEntity = BodyMetricEntity(
        id = reqString("id"),
        type = reqString("type"),
        value = reqDouble("value"),
        unit = reqString("unit"),
        recordedAt = reqLong("recordedAt"),
        notes = optString("notes", ""),
        createdAt = reqLong("createdAt"),
        updatedAt = reqLong("updatedAt"),
        deletedAt = nullableLong("deletedAt")
    )

    private fun ReadinessCheckInEntity.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("dateMillis", dateMillis)
        put("sleep", sleep)
        put("soreness", soreness)
        put("energy", energy)
        put("notes", notes)
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
        putNullable("deletedAt", deletedAt)
    }

    private fun JSONObject.toReadinessCheckIn(): ReadinessCheckInEntity =
        ReadinessCheckInEntity(
            id = reqString("id"),
            dateMillis = reqLong("dateMillis"),
            sleep = reqInt("sleep"),
            soreness = reqInt("soreness"),
            energy = reqInt("energy"),
            notes = optString("notes", ""),
            createdAt = reqLong("createdAt"),
            updatedAt = reqLong("updatedAt"),
            deletedAt = nullableLong("deletedAt")
        )

    // ---- Typed field access (strict types, explicit nulls) ----

    private object Missing

    private fun JSONObject.raw(key: String): Any? =
        if (has(key)) get(key) else Missing

    private fun invalid(key: String, expected: String): Nothing =
        throw IllegalArgumentException("Export field \"$key\" is missing or not $expected")

    private fun JSONObject.reqString(key: String): String =
        raw(key) as? String ?: invalid(key, "a string")

    private fun JSONObject.optString(key: String, default: String): String =
        when (val value = raw(key)) {
            Missing, JSONObject.NULL -> default
            is String -> value
            else -> invalid(key, "a string")
        }

    private fun JSONObject.nullableString(key: String): String? =
        when (val value = raw(key)) {
            Missing, JSONObject.NULL -> null
            is String -> value
            else -> invalid(key, "a string or null")
        }

    private fun JSONObject.reqLong(key: String): Long =
        (raw(key) as? Number)?.toExactLong(key) ?: invalid(key, "a number")

    private fun JSONObject.nullableLong(key: String): Long? =
        when (val value = raw(key)) {
            Missing, JSONObject.NULL -> null
            is Number -> value.toExactLong(key)
            else -> invalid(key, "a number or null")
        }

    private fun JSONObject.reqInt(key: String): Int =
        (raw(key) as? Number)?.toExactInt(key) ?: invalid(key, "a number")

    private fun JSONObject.optInt(key: String, default: Int): Int =
        when (val value = raw(key)) {
            Missing, JSONObject.NULL -> default
            is Number -> value.toExactInt(key)
            else -> invalid(key, "a number")
        }

    private fun JSONObject.nullableInt(key: String): Int? =
        when (val value = raw(key)) {
            Missing, JSONObject.NULL -> null
            is Number -> value.toExactInt(key)
            else -> invalid(key, "a number or null")
        }

    private fun JSONObject.reqDouble(key: String): Double =
        (raw(key) as? Number)?.toFiniteDouble(key) ?: invalid(key, "a number")

    private fun JSONObject.optDouble(key: String, default: Double): Double =
        when (val value = raw(key)) {
            Missing, JSONObject.NULL -> default
            is Number -> value.toFiniteDouble(key)
            else -> invalid(key, "a number")
        }

    private fun JSONObject.nullableDouble(key: String): Double? =
        when (val value = raw(key)) {
            Missing, JSONObject.NULL -> null
            is Number -> value.toFiniteDouble(key)
            else -> invalid(key, "a number or null")
        }

    private fun JSONObject.optBoolean(key: String, default: Boolean): Boolean =
        when (val value = raw(key)) {
            Missing, JSONObject.NULL -> default
            is Boolean -> value
            else -> invalid(key, "a boolean")
        }

    private fun Number.toExactLong(key: String): Long = when (this) {
        is Double, is Float -> {
            val d = toDouble()
            if (!d.isFinite() || d % 1.0 != 0.0) invalid(key, "an integer")
            d.toLong()
        }
        else -> toLong()
    }

    private fun Number.toExactInt(key: String): Int {
        val long = toExactLong(key)
        if (long < Int.MIN_VALUE || long > Int.MAX_VALUE) invalid(key, "a 32-bit integer")
        return long.toInt()
    }

    private fun Number.toFiniteDouble(key: String): Double {
        val d = toDouble()
        if (!d.isFinite()) invalid(key, "a finite number")
        return d
    }

    private fun JSONObject.optSettings(): Map<String, String> =
        when (val value = raw("settings")) {
            Missing, JSONObject.NULL -> emptyMap()
            is JSONObject -> {
                val settings = LinkedHashMap<String, String>()
                val keys = value.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    settings[key] = value.raw(key) as? String
                        ?: invalid("settings.$key", "a string")
                }
                settings
            }
            else -> invalid("settings", "an object")
        }

    private fun <T> JSONObject.optEntityArray(
        key: String,
        parse: (JSONObject) -> T
    ): List<T> =
        when (val value = raw(key)) {
            Missing, JSONObject.NULL -> emptyList()
            is JSONArray -> List(value.length()) { index ->
                val item = value.opt(index)
                if (item !is JSONObject) invalid("$key[$index]", "an object")
                parse(item)
            }
            else -> invalid(key, "an array")
        }
}

/**
 * Reads/writes [ExportBundle]s against the database and settings store.
 * Export is lossless (soft-deleted rows included). Import merges against
 * the current snapshot and upserts the merged rows in foreign-key order
 * inside one transaction, then applies any settings present in the
 * bundle; a bundle whose child rows reference parents present in neither
 * the bundle nor the database fails the transaction and imports nothing.
 */
class TransferRepository(
    private val db: GymCoachDatabase,
    private val settingsRepository: SettingsRepository
) {

    suspend fun exportBundle(): ExportBundle {
        val settings = settingsRepository.settings.first()
        return ExportBundle(
            schemaVersion = ExportImport.CURRENT_SCHEMA_VERSION,
            exportedAt = System.currentTimeMillis(),
            settings = linkedMapOf(
                "exercise" to settings.exercise,
                "backend" to settings.backend.name,
                "accel" to settings.accel.name,
                "trainingStyle" to settings.trainingStyle.name,
                "analysisQuality" to settings.analysisQuality.name,
                "heightText" to settings.heightText,
                "overridesText" to settings.overridesText,
                // Onboarding profile (Batch 6)
                "onboardingCompleted" to settings.onboardingCompleted.toString(),
                "units" to settings.units.name,
                *listOfNotNull(
                    settings.goal?.let { "goal" to it.name },
                    settings.experience?.let { "experience" to it.name },
                    settings.equipment?.let { "equipment" to it.name },
                    settings.onboardingRoutineId?.let { "onboardingRoutineId" to it },
                    settings.onboardingRoutineName?.let { "onboardingRoutineName" to it },
                    settings.bodyweightKg?.let { "bodyweightKg" to it.toString() }
                ).toTypedArray()
            ),
            exercises = db.exerciseDao().getAllIncludingDeleted(),
            routines = db.routineDao().getAllIncludingDeleted(),
            routineExercises = db.routineExerciseDao().getAllIncludingDeleted(),
            workouts = db.workoutDao().getAllIncludingDeleted(),
            workoutExercises = db.workoutExerciseDao().getAllIncludingDeleted(),
            sets = db.setEntryDao().getAllIncludingDeleted(),
            bodyMetrics = db.bodyMetricDao().getAllIncludingDeleted(),
            formAnalyses = db.formAnalysisDao().getAllIncludingDeleted(),
            readinessCheckIns = db.readinessDao().getAllIncludingDeleted()
        )
    }

    suspend fun importBundle(bundle: ExportBundle): ImportResult {
        val (merged, result) = ExportImport.merge(exportBundle(), bundle)
        db.withTransaction {
            db.exerciseDao().upsertAll(merged.exercises)
            db.routineDao().upsertAll(merged.routines)
            db.workoutDao().upsertAll(merged.workouts)
            db.routineExerciseDao().upsertAll(merged.routineExercises)
            db.workoutExerciseDao().upsertAll(merged.workoutExercises)
            db.setEntryDao().upsertAll(merged.sets)
            db.bodyMetricDao().upsertAll(merged.bodyMetrics)
            db.formAnalysisDao().upsertAll(merged.formAnalyses)
            db.readinessDao().upsertAll(merged.readinessCheckIns)
        }
        if (bundle.settings.isNotEmpty()) {
            settingsRepository.update { current ->
                current.copy(
                    exercise = bundle.settings["exercise"] ?: current.exercise,
                    backend = bundle.settings["backend"]
                        ?.let { backendKindOrDefault(it) } ?: current.backend,
                    accel = bundle.settings["accel"]
                        ?.let { accelModeOrDefault(it) } ?: current.accel,
                    trainingStyle = bundle.settings["trainingStyle"]
                        ?.let { trainingStyleOrDefault(it) } ?: current.trainingStyle,
                    analysisQuality = bundle.settings["analysisQuality"]
                        ?.let { analysisQualityOrDefault(it) }
                        ?: current.analysisQuality,
                    heightText = bundle.settings["heightText"] ?: current.heightText,
                    heightPersisted = if ("heightText" in bundle.settings) {
                        true
                    } else {
                        current.heightPersisted
                    },
                    overridesText = bundle.settings["overridesText"]
                        ?: current.overridesText,
                    // Onboarding profile (Batch 6). Importing any backup
                    // with onboarding keys marks onboarding done so a
                    // restore never re-runs first-launch setup.
                    onboardingCompleted = bundle.settings["onboardingCompleted"]
                        ?.toBooleanStrictOrNull()
                        ?: if (bundle.settings.keys.any {
                                it in setOf("goal", "experience", "equipment", "units")
                            }
                        ) true else current.onboardingCompleted,
                    goal = trainingGoalOrNull(bundle.settings["goal"]) ?: current.goal,
                    experience = experienceLevelOrNull(bundle.settings["experience"])
                        ?: current.experience,
                    equipment = equipmentAccessOrNull(bundle.settings["equipment"])
                        ?: current.equipment,
                    units = bundle.settings["units"]
                        ?.let { unitSystemOrDefault(it) } ?: current.units,
                    onboardingRoutineId = bundle.settings["onboardingRoutineId"]
                        ?: current.onboardingRoutineId,
                    onboardingRoutineName = bundle.settings["onboardingRoutineName"]
                        ?: current.onboardingRoutineName,
                    bodyweightKg = bundle.settings["bodyweightKg"]?.toDoubleOrNull()
                        ?: current.bodyweightKg
                )
            }
        }
        return result
    }

    companion object {
        fun create(context: Context): TransferRepository = TransferRepository(
            db = GymCoachDatabase.get(context),
            settingsRepository = SettingsRepository(context)
        )
    }
}
