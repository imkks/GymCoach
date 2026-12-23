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
import com.evertrail.gymcoach.data.AppSettings
import com.evertrail.gymcoach.data.SettingsRepository
import com.evertrail.gymcoach.data.encodeReminderDays
import com.evertrail.gymcoach.data.reminderDaysOrDefault
import com.evertrail.gymcoach.data.WorkoutEntity
import com.evertrail.gymcoach.data.WorkoutExerciseEntity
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
 * Settings keys cover every persisted [AppSettings] field (onboarding
 * picks, units, height + `heightPersisted`, bodyweight, reminders,
 * deload). Session-only picks (exercise/backend/accel/style/quality/
 * overrides) are deliberately not exported: they are never persisted,
 * so exporting their defaults would fake a restore. Nullable picks
 * export as "" so a restore can also *clear* a value; a missing key
 * (older/partial bundle) leaves the current value untouched.
 *
 * Import is validate-first: [ExportImport.validate] rejects duplicate
 * or blank ids, impossible values and unknown settings values before
 * anything is written, referential integrity is checked against the
 * merged snapshot inside the write transaction, and only inserted /
 * updated rows are upserted. A corrupt file therefore changes nothing.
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
        // Fail loudly on a corrupt in-memory bundle (e.g. a NaN weight,
        // which JSON cannot represent) instead of writing a backup file
        // that can never be restored.
        validate(bundle)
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
        ).also { validate(it) }
    }

    /**
     * Structural validation of a bundle, run on parse, on export, and
     * again on the merged snapshot before an import writes anything.
     * Rejects duplicate/blank ids, blank required names, negative or
     * non-finite measurements, out-of-range scores/check-ins, unknown
     * settings enum values, and (when [checkReferences]) child rows
     * whose parent exists in neither the bundle nor — for a merged
     * snapshot — the database. Optional references with no foreign key
     * (workout.routineId, formAnalysis.exerciseId) are allowed to dangle:
     * history must survive its routine/exercise being gone.
     *
     * Deliberately NOT rejected: soft-deleted rows (they carry
     * deletions), future timestamps (clock skew), endedAt < startedAt
     * and other cosmetic oddities a legacy row might hold. Refusing a
     * whole backup over those would lose more data than it protects.
     */
    fun validate(bundle: ExportBundle, checkReferences: Boolean = false) {
        fun fail(message: String): Nothing =
            throw IllegalArgumentException("Invalid GymCoach export: $message")
        fun <T> ids(name: String, rows: List<T>, id: (T) -> String): Set<String> {
            val seen = HashSet<String>(rows.size)
            for (row in rows) {
                val value = id(row)
                if (value.isBlank()) fail("$name row with a blank id")
                if (!seen.add(value)) fail("duplicate $name id \"$value\"")
            }
            return seen
        }
        fun nonNegative(name: String, value: Double?) {
            if (value != null && (!value.isFinite() || value < 0.0)) {
                fail("$name must be a finite number >= 0, was $value")
            }
        }
        fun nonNegative(name: String, value: Int?) {
            if (value != null && value < 0) fail("$name must be >= 0, was $value")
        }
        if (bundle.schemaVersion != CURRENT_SCHEMA_VERSION) {
            fail("unsupported schemaVersion ${bundle.schemaVersion}")
        }
        val exerciseIds = ids("exercise", bundle.exercises) { it.id }
        val routineIds = ids("routine", bundle.routines) { it.id }
        ids("routineExercise", bundle.routineExercises) { it.id }
        val workoutIds = ids("workout", bundle.workouts) { it.id }
        val workoutExerciseIds = ids("workoutExercise", bundle.workoutExercises) { it.id }
        val setIds = ids("set", bundle.sets) { it.id }
        ids("bodyMetric", bundle.bodyMetrics) { it.id }
        ids("formAnalysis", bundle.formAnalyses) { it.id }
        ids("readinessCheckIn", bundle.readinessCheckIns) { it.id }

        for (e in bundle.exercises) {
            if (e.name.isBlank()) fail("exercise ${e.id} has a blank name")
            if (e.defaultRestSec < 0) fail("exercise ${e.id} defaultRestSec < 0")
            if (!e.incrementKg.isFinite() || e.incrementKg < 0.0) {
                fail("exercise ${e.id} incrementKg must be >= 0")
            }
        }
        for (r in bundle.routines) {
            if (r.name.isBlank()) fail("routine ${r.id} has a blank name")
        }
        for (item in bundle.routineExercises) {
            if (item.targetSets < 1) fail("routineExercise ${item.id} targetSets < 1")
            nonNegative("routineExercise ${item.id} targetRepsMin", item.targetRepsMin)
            nonNegative("routineExercise ${item.id} targetRepsMax", item.targetRepsMax)
            nonNegative("routineExercise ${item.id} restSec", item.restSec)
            val min = item.targetRepsMin
            val max = item.targetRepsMax
            if (min != null && max != null && min > max) {
                fail("routineExercise ${item.id} targetRepsMin > targetRepsMax")
            }
            if (checkReferences) {
                if (item.routineId !in routineIds) {
                    fail("routineExercise ${item.id} references missing routine ${item.routineId}")
                }
                if (item.exerciseId !in exerciseIds) {
                    fail("routineExercise ${item.id} references missing exercise ${item.exerciseId}")
                }
            }
        }
        if (checkReferences) {
            for (we in bundle.workoutExercises) {
                if (we.workoutId !in workoutIds) {
                    fail("workoutExercise ${we.id} references missing workout ${we.workoutId}")
                }
                if (we.exerciseId !in exerciseIds) {
                    fail("workoutExercise ${we.id} references missing exercise ${we.exerciseId}")
                }
            }
        }
        for (set in bundle.sets) {
            nonNegative("set ${set.id} weightKg", set.weightKg)
            nonNegative("set ${set.id} reps", set.reps)
            nonNegative("set ${set.id} durationSec", set.durationSec)
            nonNegative("set ${set.id} distanceM", set.distanceM)
            nonNegative("set ${set.id} rir", set.rir)
            val rpe = set.rpe
            if (rpe != null && (!rpe.isFinite() || rpe < 0.0 || rpe > 10.0)) {
                fail("set ${set.id} rpe must be within 0..10, was $rpe")
            }
            if (checkReferences && set.workoutExerciseId !in workoutExerciseIds) {
                fail("set ${set.id} references missing workoutExercise ${set.workoutExerciseId}")
            }
        }
        for (metric in bundle.bodyMetrics) {
            if (metric.type.isBlank() || metric.unit.isBlank()) {
                fail("bodyMetric ${metric.id} has a blank type/unit")
            }
            if (!metric.value.isFinite() || metric.value <= 0.0) {
                fail("bodyMetric ${metric.id} value must be > 0")
            }
            if (metric.recordedAt <= 0L) fail("bodyMetric ${metric.id} recordedAt <= 0")
        }
        for (analysis in bundle.formAnalyses) {
            if (analysis.exerciseKey.isBlank()) {
                fail("formAnalysis ${analysis.id} has a blank exerciseKey")
            }
            if (analysis.repCount < 0) fail("formAnalysis ${analysis.id} repCount < 0")
            val score = analysis.score
            if (score != null && score !in 0..100) {
                fail("formAnalysis ${analysis.id} score must be within 0..100")
            }
            val confidence = analysis.confidence
            if (confidence != null &&
                (!confidence.isFinite() || confidence < 0.0 || confidence > 1.0)
            ) {
                fail("formAnalysis ${analysis.id} confidence must be within 0..1")
            }
            if (checkReferences && analysis.setEntryId != null &&
                analysis.setEntryId !in setIds
            ) {
                fail(
                    "formAnalysis ${analysis.id} references missing set ${analysis.setEntryId}"
                )
            }
        }
        for (checkIn in bundle.readinessCheckIns) {
            if (checkIn.sleep !in 1..5 || checkIn.soreness !in 1..5 ||
                checkIn.energy !in 1..5
            ) {
                fail("readinessCheckIn ${checkIn.id} scores must be within 1..5")
            }
        }
        validateSettings(bundle.settings)
    }

    /** Settings values are validated strictly: an unknown enum or a
     *  non-numeric bodyweight in a backup is corruption, and silently
     *  falling back to defaults would quietly reset the user's profile. */
    fun validateSettings(settings: Map<String, String>) {
        fun fail(message: String): Nothing =
            throw IllegalArgumentException("Invalid GymCoach export settings: $message")
        fun enumOrEmpty(key: String, valid: (String) -> Boolean) {
            val value = settings[key] ?: return
            if (value.isNotEmpty() && !valid(value)) fail("$key=\"$value\" is not a known value")
        }
        enumOrEmpty("goal") { trainingGoalOrNull(it) != null }
        enumOrEmpty("experience") { experienceLevelOrNull(it) != null }
        enumOrEmpty("equipment") { equipmentAccessOrNull(it) != null }
        enumOrEmpty("units") { unitSystemOrDefault(it).name == it }
        for (key in listOf("onboardingCompleted", "heightPersisted", "reminderEnabled", "deloadActive")) {
            val value = settings[key] ?: continue
            if (value.toBooleanStrictOrNull() == null) fail("$key=\"$value\" is not a boolean")
        }
        settings["bodyweightKg"]?.takeIf { it.isNotEmpty() }?.let {
            val parsed = it.toDoubleOrNull()
            if (parsed == null || !parsed.isFinite() || parsed <= 0.0) {
                fail("bodyweightKg=\"$it\" is not a positive number")
            }
        }
        settings["heightText"]?.takeIf { it.isNotEmpty() }?.let {
            val parsed = it.toDoubleOrNull()
            if (parsed == null || !parsed.isFinite() || parsed <= 0.0) {
                fail("heightText=\"$it\" is not a positive number")
            }
        }
        settings["reminderDays"]?.let {
            if (it.isNotBlank() && it.split(',').any { day ->
                    day.trim().toIntOrNull() !in 1..7
                }
            ) {
                fail("reminderDays=\"$it\" must be comma-separated days 1..7")
            }
        }
        settings["reminderHour"]?.let {
            if (it.toIntOrNull() !in 0..23) fail("reminderHour=\"$it\" must be 0..23")
        }
        settings["reminderMinute"]?.let {
            if (it.toIntOrNull() !in 0..59) fail("reminderMinute=\"$it\" must be 0..59")
        }
        settings["deloadUntilMillis"]?.takeIf { it.isNotEmpty() }?.let {
            val parsed = it.toLongOrNull()
            if (parsed == null || parsed <= 0L) fail("deloadUntilMillis=\"$it\" is invalid")
        }
    }

    /** Every persisted setting, losslessly. Nullable picks encode as ""
     *  (explicit clear) vs. a missing key in older bundles (leave as-is). */
    fun settingsToMap(settings: AppSettings): Map<String, String> = linkedMapOf(
        "onboardingCompleted" to settings.onboardingCompleted.toString(),
        "goal" to (settings.goal?.name ?: ""),
        "experience" to (settings.experience?.name ?: ""),
        "equipment" to (settings.equipment?.name ?: ""),
        "units" to settings.units.name,
        "onboardingRoutineId" to (settings.onboardingRoutineId ?: ""),
        "onboardingRoutineName" to (settings.onboardingRoutineName ?: ""),
        "bodyweightKg" to (settings.bodyweightKg?.toString() ?: ""),
        // Only an explicitly set height is exported as a value; the
        // "178" default must not come back as a measured height.
        "heightPersisted" to settings.heightPersisted.toString(),
        "heightText" to if (settings.heightPersisted) settings.heightText else "",
        "reminderEnabled" to settings.reminderEnabled.toString(),
        "reminderDays" to encodeReminderDays(settings.reminderDays),
        "reminderHour" to settings.reminderHour.toString(),
        "reminderMinute" to settings.reminderMinute.toString(),
        "deloadActive" to settings.deloadActive.toString(),
        "deloadUntilMillis" to (settings.deloadUntilMillis?.toString() ?: "")
    )

    /**
     * Applies an imported settings map over [current]. Pure and total:
     * call [validateSettings] first (import does). Legacy session-only
     * keys (exercise/backend/accel/trainingStyle/analysisQuality/
     * overridesText) are accepted and ignored — they were never
     * persisted, so there is nothing to restore.
     */
    fun applySettingsMap(
        current: AppSettings,
        imported: Map<String, String>
    ): AppSettings {
        if (imported.isEmpty()) return current
        fun present(key: String): String? = imported[key]
        val heightPersisted = present("heightPersisted")?.toBooleanStrictOrNull()
        return current.copy(
            onboardingCompleted = present("onboardingCompleted")
                ?.toBooleanStrictOrNull()
                ?: if (imported.keys.any {
                        it in setOf("goal", "experience", "equipment", "units")
                    }
                ) true else current.onboardingCompleted,
            goal = when (val v = present("goal")) {
                null -> current.goal
                "" -> null
                else -> trainingGoalOrNull(v) ?: current.goal
            },
            experience = when (val v = present("experience")) {
                null -> current.experience
                "" -> null
                else -> experienceLevelOrNull(v) ?: current.experience
            },
            equipment = when (val v = present("equipment")) {
                null -> current.equipment
                "" -> null
                else -> equipmentAccessOrNull(v) ?: current.equipment
            },
            units = present("units")?.takeIf { it.isNotEmpty() }
                ?.let { unitSystemOrDefault(it) } ?: current.units,
            onboardingRoutineId = when (val v = present("onboardingRoutineId")) {
                null -> current.onboardingRoutineId
                "" -> null
                else -> v
            },
            onboardingRoutineName = when (val v = present("onboardingRoutineName")) {
                null -> current.onboardingRoutineName
                "" -> null
                else -> v
            },
            bodyweightKg = when (val v = present("bodyweightKg")) {
                null -> current.bodyweightKg
                "" -> null
                else -> v.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
                    ?: current.bodyweightKg
            },
            heightPersisted = heightPersisted
                ?: ("heightText" in imported || current.heightPersisted),
            heightText = when {
                // New bundles: heightText only counts when persisted.
                heightPersisted == true ->
                    present("heightText")?.takeIf { it.isNotEmpty() } ?: current.heightText
                heightPersisted == false -> current.heightText
                // Legacy bundle (no heightPersisted key): it always
                // carried a heightText, so keep the old behavior.
                else -> present("heightText")?.takeIf { it.isNotEmpty() }
                    ?: current.heightText
            },
            reminderEnabled = present("reminderEnabled")?.toBooleanStrictOrNull()
                ?: current.reminderEnabled,
            reminderDays = present("reminderDays")
                ?.let { reminderDaysOrDefault(it) } ?: current.reminderDays,
            reminderHour = present("reminderHour")?.toIntOrNull()
                ?.coerceIn(0, 23) ?: current.reminderHour,
            reminderMinute = present("reminderMinute")?.toIntOrNull()
                ?.coerceIn(0, 59) ?: current.reminderMinute,
            deloadActive = present("deloadActive")?.toBooleanStrictOrNull()
                ?: current.deloadActive,
            deloadUntilMillis = when (val v = present("deloadUntilMillis")) {
                null -> current.deloadUntilMillis
                "" -> null
                else -> v.toLongOrNull()?.takeIf { it > 0L } ?: current.deloadUntilMillis
            }
        )
    }

    // ---- CSV ----

    /**
     * One row per live set, joined with its workout and exercise names,
     * sorted by workout start then exercise/set order. Soft-deleted
     * sets/workout-exercises/workouts are excluded: a CSV is a history
     * report, and deleted rows must not reappear as logged training
     * (the JSON backup is the lossless format and keeps them). A live
     * set whose exercise was soft-deleted keeps its row and name.
     * RFC 4180 quoting; timestamps are epoch millis; empty fields are
     * nulls. Text fields starting with = + - @ are apostrophe-prefixed
     * so a note can never execute as a spreadsheet formula.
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

        val rows = bundle.sets.filter { it.deletedAt == null }.map { set ->
            val workoutExercise = workoutExerciseById[set.workoutExerciseId]
            Row(
                workout = workoutExercise?.let { workoutById[it.workoutId] },
                workoutExercise = workoutExercise,
                exercise = workoutExercise?.let { exerciseById[it.exerciseId] },
                set = set
            )
        }.filter { row ->
            row.workoutExercise?.deletedAt == null && row.workout?.deletedAt == null
        }.sortedWith(
            compareBy<Row> { it.workout?.startedAt ?: Long.MAX_VALUE }
                .thenBy { it.workout?.id ?: "" }
                .thenBy { it.workoutExercise?.orderIndex ?: Int.MAX_VALUE }
                .thenBy { it.set.orderIndex }
                .thenBy { it.set.id }
        )

        val out = StringBuilder()
        out.append(CSV_HEADER).append('\n')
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

    private fun csvField(value: String): String {
        val safe = if (value.firstOrNull() in setOf('=', '+', '-', '@', '\t', '\r')) {
            "'$value"
        } else {
            value
        }
        return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + safe.replace("\"", "\"\"") + "\""
        } else {
            safe
        }
    }

    const val CSV_HEADER: String =
        "workout_id,workout_name,workout_started_at,workout_ended_at," +
            "exercise_id,exercise_name,set_id,set_order_index,set_type," +
            "weight_kg,reps,duration_sec,distance_m,rpe,rir,completed_at,notes"

    /**
     * Parses a CSV in exactly the [workoutsCsv] format back into a
     * bundle (workouts + workout-exercises + sets only; no routines,
     * metrics or settings — CSV never carried them). Safe by
     * construction:
     * - the header must match [CSV_HEADER] exactly and every row is
     *   range-validated; any bad row rejects the whole file before a
     *   single write (see [TransferRepository.importWorkoutsCsv]);
     * - ids come from the file, so re-importing the same CSV merges
     *   as a no-op instead of duplicating history, and timestamps are
     *   the workout's own start, so a CSV can never overwrite a newer
     *   in-app edit of the same set;
     * - exercises are NOT created from names: a row whose exercise_id
     *   is unknown to the database rejects the import (checked by the
     *   repository), rather than inventing placeholder exercises.
     * Known CSV limits (JSON is the lossless path): empty workouts,
     * tempo, superset groups and per-exercise notes are not in the
     * format, and the same exercise appearing in two blocks of one
     * workout merges into one block.
     */
    fun fromWorkoutsCsv(text: String): ExportBundle {
        fun fail(message: String): Nothing =
            throw IllegalArgumentException("Invalid GymCoach CSV: $message")
        val records = parseCsvRecords(text.removePrefix("\uFEFF"))
        if (records.isEmpty()) fail("file is empty")
        if (records.first().joinToString(",") != CSV_HEADER) {
            fail("header does not match the GymCoach workout CSV format")
        }
        val workouts = LinkedHashMap<String, WorkoutEntity>()
        val workoutExercises = LinkedHashMap<String, WorkoutExerciseEntity>()
        val sets = ArrayList<SetEntryEntity>()
        val setIds = HashSet<String>()
        for ((index, fields) in records.drop(1).withIndex()) {
            val line = index + 2
            if (fields.size == 1 && fields[0].isBlank()) continue
            if (fields.size != 17) fail("line $line has ${fields.size} fields, expected 17")
            fun reqLong(field: Int, name: String): Long =
                fields[field].toLongOrNull() ?: fail("line $line: $name is not a number")
            fun optLong(field: Int, name: String): Long? =
                if (fields[field].isEmpty()) null else reqLong(field, name)
            fun optInt(field: Int, name: String): Int? =
                if (fields[field].isEmpty()) null
                else fields[field].toIntOrNull() ?: fail("line $line: $name is not a number")
            fun optDouble(field: Int, name: String): Double? =
                if (fields[field].isEmpty()) null
                else fields[field].toDoubleOrNull()?.takeIf { it.isFinite() }
                    ?: fail("line $line: $name is not a finite number")
            val workoutId = fields[0]
            val exerciseId = fields[4]
            val setId = fields[6]
            if (workoutId.isBlank() || exerciseId.isBlank() || setId.isBlank()) {
                fail("line $line: workout_id, exercise_id and set_id are required")
            }
            if (!setIds.add(setId)) fail("line $line: duplicate set_id \"$setId\"")
            val startedAt = reqLong(2, "workout_started_at")
            val endedAt = optLong(3, "workout_ended_at")
            val existingWorkout = workouts[workoutId]
            if (existingWorkout == null) {
                workouts[workoutId] = WorkoutEntity(
                    id = workoutId,
                    name = fields[1],
                    startedAt = startedAt,
                    endedAt = endedAt,
                    createdAt = startedAt,
                    updatedAt = endedAt ?: startedAt
                )
            } else if (existingWorkout.name != fields[1] ||
                existingWorkout.startedAt != startedAt ||
                existingWorkout.endedAt != endedAt
            ) {
                fail("line $line: conflicting workout fields for workout_id \"$workoutId\"")
            }
            val workoutExerciseId = "csv-we-$workoutId-$exerciseId"
            if (workoutExerciseId !in workoutExercises) {
                workoutExercises[workoutExerciseId] = WorkoutExerciseEntity(
                    id = workoutExerciseId,
                    workoutId = workoutId,
                    exerciseId = exerciseId,
                    orderIndex = workoutExercises.values.count { it.workoutId == workoutId },
                    createdAt = startedAt,
                    updatedAt = startedAt
                )
            }
            sets += SetEntryEntity(
                id = setId,
                workoutExerciseId = workoutExerciseId,
                orderIndex = optInt(7, "set_order_index")
                    ?: fail("line $line: set_order_index is required"),
                setType = fields[8].ifBlank { "working" },
                weightKg = optDouble(9, "weight_kg"),
                reps = optInt(10, "reps"),
                durationSec = optInt(11, "duration_sec"),
                distanceM = optDouble(12, "distance_m"),
                rpe = optDouble(13, "rpe"),
                rir = optInt(14, "rir"),
                notes = fields[16],
                completedAt = optLong(15, "completed_at"),
                createdAt = startedAt,
                updatedAt = startedAt
            )
        }
        return ExportBundle(
            exportedAt = workouts.values.maxOfOrNull { it.updatedAt } ?: 0L,
            workouts = workouts.values.toList(),
            workoutExercises = workoutExercises.values.toList(),
            sets = sets
        ).also { validate(it) }
    }

    /** RFC 4180 record parser: quoted fields may contain commas,
     *  doubled quotes and newlines. Unterminated quotes are an error. */
    private fun parseCsvRecords(text: String): List<List<String>> {
        val records = ArrayList<List<String>>()
        var field = StringBuilder()
        var record = ArrayList<String>()
        var inQuotes = false
        var i = 0
        fun endField() {
            record.add(field.toString())
            field = StringBuilder()
        }
        fun endRecord() {
            endField()
            records.add(record)
            record = ArrayList()
        }
        while (i < text.length) {
            val c = text[i]
            when {
                inQuotes && c == '"' && i + 1 < text.length && text[i + 1] == '"' -> {
                    field.append('"')
                    i++
                }
                c == '"' && (inQuotes || field.isEmpty()) -> inQuotes = !inQuotes
                !inQuotes && c == ',' -> endField()
                !inQuotes && (c == '\n' || c == '\r') -> {
                    if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                    endRecord()
                }
                else -> field.append(c)
            }
            i++
        }
        if (inQuotes) {
            throw IllegalArgumentException("Invalid GymCoach CSV: unterminated quoted field")
        }
        if (field.isNotEmpty() || record.isNotEmpty()) endRecord()
        return records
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
 *
 * Export reads every table inside one Room transaction, so a workout
 * being logged concurrently can never tear the bundle (a set without
 * its workout-exercise would make the backup unrestorable).
 *
 * Import is validate-first and atomic for the database: the bundle and
 * its settings are validated before any write, the current snapshot is
 * read and merged *inside* the write transaction (no lost update from
 * a concurrent edit), referential integrity of the merged snapshot is
 * checked before upserting, and only inserted/updated rows are
 * written. Settings are applied after the database commits; if that
 * write fails the import throws and re-importing the same file is a
 * safe no-op for rows while retrying the settings.
 */
class TransferRepository(
    private val db: GymCoachDatabase,
    private val settingsRepository: SettingsRepository
) {

    suspend fun exportBundle(): ExportBundle {
        val settings = settingsRepository.settings.first()
        val snapshot = db.withTransaction { readAllRows() }
        return snapshot.copy(
            schemaVersion = ExportImport.CURRENT_SCHEMA_VERSION,
            exportedAt = System.currentTimeMillis(),
            settings = ExportImport.settingsToMap(settings)
        )
    }

    suspend fun importBundle(bundle: ExportBundle): ImportResult {
        // Nothing is written until the whole file is known-good.
        ExportImport.validate(bundle)
        val result = db.withTransaction {
            val existing = readAllRows()
            val (merged, mergeResult) = ExportImport.merge(existing, bundle)
            ExportImport.validate(merged, checkReferences = true)
            upsertChanged(existing, merged)
            mergeResult
        }
        if (bundle.settings.isNotEmpty()) {
            settingsRepository.update { current ->
                ExportImport.applySettingsMap(current, bundle.settings)
            }
        }
        return result
    }

    /**
     * Imports a workout-history CSV in the [ExportImport.workoutsCsv]
     * format. The file is fully parsed and validated first, and every
     * exercise_id must already exist (catalog or custom): unknown ids
     * reject the whole import rather than inventing placeholder
     * exercises or dropping sets silently.
     */
    suspend fun importWorkoutsCsv(text: String): ImportResult {
        val bundle = ExportImport.fromWorkoutsCsv(text)
        val knownExerciseIds = db.exerciseDao().getAllIncludingDeleted()
            .mapTo(HashSet()) { it.id }
        val unknown = bundle.workoutExercises.map { it.exerciseId }
            .filter { it !in knownExerciseIds }.distinct()
        if (unknown.isNotEmpty()) {
            throw IllegalArgumentException(
                "CSV references exercises this app does not have: " +
                    unknown.joinToString(", ") +
                    ". Restore the JSON backup (which carries custom " +
                    "exercises) or create them first; nothing was imported."
            )
        }
        // CSV has no workout-exercise id, so the parser synthesizes
        // one. If this database already has a block for the same
        // workout+exercise (the usual case when re-importing a CSV
        // this device exported), point the sets at that block instead
        // of inserting a duplicate empty block next to it.
        val existingBlocks = db.workoutExerciseDao().getAllIncludingDeleted()
            .sortedWith(compareBy({ it.deletedAt != null }, { it.orderIndex }))
            .associateBy { it.workoutId to it.exerciseId }
        val remap = bundle.workoutExercises.mapNotNull { block ->
            existingBlocks[block.workoutId to block.exerciseId]
                ?.let { block.id to it.id }
        }.toMap()
        if (remap.isEmpty()) return importBundle(bundle)
        return importBundle(
            bundle.copy(
                workoutExercises = bundle.workoutExercises
                    .filter { it.id !in remap },
                sets = bundle.sets.map { set ->
                    remap[set.workoutExerciseId]
                        ?.let { set.copy(workoutExerciseId = it) } ?: set
                }
            )
        )
    }

    private suspend fun readAllRows(): ExportBundle = ExportBundle(
        exportedAt = 0L,
        exercises = db.exerciseDao().getAllIncludingDeleted()
            .map { exercise ->
                // A legacy non-finite increment must not block backup.
                if (exercise.incrementKg.isFinite()) exercise
                else exercise.copy(incrementKg = 2.5)
            },
        routines = db.routineDao().getAllIncludingDeleted(),
        routineExercises = db.routineExerciseDao().getAllIncludingDeleted(),
        workouts = db.workoutDao().getAllIncludingDeleted(),
        workoutExercises = db.workoutExerciseDao().getAllIncludingDeleted(),
        sets = db.setEntryDao().getAllIncludingDeleted().map { set ->
            // Older builds could store NaN weights (typed "NaN" in the
            // set editor). JSON cannot represent NaN; exporting it as
            // "no weight logged" keeps the rest of the log backup-able
            // instead of failing the whole export forever.
            set.copy(
                weightKg = set.weightKg?.takeIf { it.isFinite() },
                distanceM = set.distanceM?.takeIf { it.isFinite() },
                rpe = set.rpe?.takeIf { it.isFinite() }
            )
        },
        bodyMetrics = db.bodyMetricDao().getAllIncludingDeleted()
            .filter { it.value.isFinite() && it.value > 0.0 },
        formAnalyses = db.formAnalysisDao().getAllIncludingDeleted().map { analysis ->
            analysis.copy(confidence = analysis.confidence?.takeIf { it.isFinite() })
        },
        readinessCheckIns = db.readinessDao().getAllIncludingDeleted()
    )

    /** Upserts only rows the merge inserted or updated, in FK order.
     *  Rewriting untouched rows would needlessly churn updatedAt-free
     *  rows and widen the window for clobbering a concurrent edit. */
    private suspend fun upsertChanged(existing: ExportBundle, merged: ExportBundle) {
        fun <T> changed(old: List<T>, new: List<T>, id: (T) -> String): List<T> {
            val oldById = old.associateBy(id)
            return new.filter { oldById[id(it)] != it }
        }
        db.exerciseDao().upsertAll(changed(existing.exercises, merged.exercises) { it.id })
        db.routineDao().upsertAll(changed(existing.routines, merged.routines) { it.id })
        db.workoutDao().upsertAll(changed(existing.workouts, merged.workouts) { it.id })
        db.routineExerciseDao().upsertAll(
            changed(existing.routineExercises, merged.routineExercises) { it.id }
        )
        db.workoutExerciseDao().upsertAll(
            changed(existing.workoutExercises, merged.workoutExercises) { it.id }
        )
        db.setEntryDao().upsertAll(changed(existing.sets, merged.sets) { it.id })
        db.bodyMetricDao().upsertAll(
            changed(existing.bodyMetrics, merged.bodyMetrics) { it.id }
        )
        db.formAnalysisDao().upsertAll(
            changed(existing.formAnalyses, merged.formAnalyses) { it.id }
        )
        db.readinessDao().upsertAll(
            changed(existing.readinessCheckIns, merged.readinessCheckIns) { it.id }
        )
    }

    companion object {
        fun create(context: Context): TransferRepository = TransferRepository(
            db = GymCoachDatabase.get(context),
            settingsRepository = SettingsRepository(context)
        )
    }
}
