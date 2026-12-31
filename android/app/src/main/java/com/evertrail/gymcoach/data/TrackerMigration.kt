package com.evertrail.gymcoach.data

import androidx.sqlite.db.SupportSQLiteDatabase
import com.evertrail.gymcoach.reference.BundledStandards
import org.json.JSONArray

/**
 * The tracker builds (Room v1–v3) also used gymcoach.db. Their exercises
 * belong to workout_sessions and routine_slots, with no workouts table.
 * Retain the original tables for fields the current model cannot represent.
 */
internal object TrackerMigration {
    fun isTracker(db: SupportSQLiteDatabase): Boolean =
        db.query("PRAGMA table_info(workout_exercises)").use { cursor ->
            val name = cursor.getColumnIndexOrThrow("name")
            while (cursor.moveToNext()) {
                if (cursor.getString(name) == "sessionId") return true
            }
            false
        }

    /** Recreate the original foundation v1, then reuse the regular catalog and routine upgrades. */
    fun prepareFoundation(db: SupportSQLiteDatabase) {
        for (table in listOf("exercises", "routines", "workout_exercises", "form_analyses")) {
            db.execSQL("ALTER TABLE $table RENAME TO tracker_$table")
        }
        // SQLite keeps index names on rename. Free the one name shared by both layouts.
        db.execSQL("DROP INDEX IF EXISTS index_workout_exercises_exerciseId")
        db.execSQL("""CREATE TABLE exercises (
            id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, primaryMuscle TEXT NOT NULL,
            secondaryMuscles TEXT NOT NULL, equipment TEXT NOT NULL, difficulty TEXT NOT NULL,
            movementPattern TEXT NOT NULL, loggingType TEXT NOT NULL, formTier TEXT NOT NULL,
            formPresetKey TEXT, isCustom INTEGER NOT NULL, isFavorite INTEGER NOT NULL,
            createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, deletedAt INTEGER)""")
        db.execSQL("""CREATE TABLE workouts (
            id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, startedAt INTEGER NOT NULL,
            endedAt INTEGER, notes TEXT NOT NULL, routineId TEXT, createdAt INTEGER NOT NULL,
            updatedAt INTEGER NOT NULL, deletedAt INTEGER)""")
        db.execSQL("""CREATE TABLE workout_exercises (
            id TEXT NOT NULL PRIMARY KEY, workoutId TEXT NOT NULL, exerciseId TEXT NOT NULL,
            orderIndex INTEGER NOT NULL, notes TEXT NOT NULL, createdAt INTEGER NOT NULL,
            updatedAt INTEGER NOT NULL, deletedAt INTEGER,
            FOREIGN KEY(workoutId) REFERENCES workouts(id) ON DELETE CASCADE,
            FOREIGN KEY(exerciseId) REFERENCES exercises(id) ON DELETE RESTRICT)""")
        db.execSQL("CREATE INDEX index_workout_exercises_workoutId ON workout_exercises(workoutId)")
        db.execSQL("CREATE INDEX index_workout_exercises_exerciseId ON workout_exercises(exerciseId)")
        db.execSQL("""CREATE TABLE set_entries (
            id TEXT NOT NULL PRIMARY KEY, workoutExerciseId TEXT NOT NULL, orderIndex INTEGER NOT NULL,
            setType TEXT NOT NULL, weightKg REAL, reps INTEGER, durationSec INTEGER, distanceM REAL,
            rpe REAL, rir INTEGER, tempo TEXT, notes TEXT NOT NULL, completedAt INTEGER,
            createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, deletedAt INTEGER,
            FOREIGN KEY(workoutExerciseId) REFERENCES workout_exercises(id) ON DELETE CASCADE)""")
        db.execSQL("CREATE INDEX index_set_entries_workoutExerciseId ON set_entries(workoutExerciseId)")
        db.execSQL("""CREATE TABLE form_analyses (
            id TEXT NOT NULL PRIMARY KEY, setEntryId TEXT, exerciseId TEXT, exerciseKey TEXT NOT NULL,
            source TEXT NOT NULL, score INTEGER, repCount INTEGER NOT NULL, topFault TEXT,
            confidence REAL, resultJson TEXT NOT NULL, videoUri TEXT, createdAt INTEGER NOT NULL,
            updatedAt INTEGER NOT NULL, deletedAt INTEGER,
            FOREIGN KEY(setEntryId) REFERENCES set_entries(id) ON DELETE SET NULL)""")
        db.execSQL("CREATE INDEX index_form_analyses_setEntryId ON form_analyses(setEntryId)")
        db.execSQL("CREATE INDEX index_form_analyses_exerciseId ON form_analyses(exerciseId)")
        db.execSQL("""CREATE TABLE body_metrics (
            id TEXT NOT NULL PRIMARY KEY, type TEXT NOT NULL, value REAL NOT NULL, unit TEXT NOT NULL,
            recordedAt INTEGER NOT NULL, notes TEXT NOT NULL, createdAt INTEGER NOT NULL,
            updatedAt INTEGER NOT NULL, deletedAt INTEGER)""")
    }

    fun copyRecords(db: SupportSQLiteDatabase, version: Int) {
        val now = System.currentTimeMillis()
        copyExercises(db, version, now)
        // Namespace routine IDs so starter template seeding cannot overwrite user edits.
        db.execSQL("""INSERT INTO routines (id, name, notes, isTemplate, orderIndex, createdAt, updatedAt)
            SELECT 'tracker:' || id, name, splitTag, 0, orderIndex, $now, $now FROM tracker_routines""")
        db.execSQL("""INSERT INTO routine_exercises
            (id, routineId, exerciseId, orderIndex, targetSets, targetRepsMin, targetRepsMax,
             restSec, supersetGroupId, notes, createdAt, updatedAt)
            SELECT 'tracker:' || s.id, 'tracker:' || s.routineId, m.newId, s.orderIndex,
                   s.targetSets, s.targetRepMin, s.targetRepMax, s.restSeconds, s.supersetGroupId, '', $now, $now
            FROM routine_slots s JOIN tracker_ids m ON m.oldId = s.exerciseId""")
        db.execSQL("""INSERT INTO workouts (id, name, startedAt, endedAt, notes, routineId, createdAt, updatedAt)
            SELECT id, name, startedAtMs, CASE WHEN isActive = 0 THEN COALESCE(finishedAtMs, startedAtMs) END,
                   notes, 'tracker:' || routineId, startedAtMs, COALESCE(finishedAtMs, startedAtMs)
            FROM workout_sessions""")
        db.execSQL("""INSERT INTO workout_exercises
            (id, workoutId, exerciseId, orderIndex, supersetGroupId, notes, createdAt, updatedAt)
            SELECT e.id, e.sessionId, m.newId, e.orderIndex, e.supersetGroupId, e.notes, w.createdAt, w.updatedAt
            FROM tracker_workout_exercises e JOIN workouts w ON w.id = e.sessionId
            JOIN tracker_ids m ON m.oldId = e.exerciseId""")
        db.execSQL("DROP TABLE temp.tracker_ids")

        val extra = if (version >= 2) "s.durationSec, s.distanceKm * 1000.0, s.note" else "NULL, NULL, ''"
        db.execSQL("""INSERT INTO set_entries
            (id, workoutExerciseId, orderIndex, setType, weightKg, reps, rpe, rir, durationSec,
             distanceM, notes, completedAt, createdAt, updatedAt)
            SELECT s.id, s.workoutExerciseId, s.setIndex,
                   CASE WHEN lower(s.setType) IN ('warmup','drop','failure') THEN lower(s.setType) ELSE 'working' END,
                   s.weightKg, s.reps, s.rpe, CAST(round(s.rir) AS INTEGER), $extra,
                   CASE WHEN s.completed = 1 THEN COALESCE(s.completedAtMs, e.updatedAt) END,
                   e.createdAt, COALESCE(s.completedAtMs, e.updatedAt)
            FROM workout_sets s JOIN workout_exercises e ON s.workoutExerciseId = e.id""")
        db.execSQL("""INSERT INTO form_analyses
            (id, setEntryId, exerciseId, exerciseKey, source, score, repCount, topFault, resultJson, createdAt, updatedAt)
            SELECT 'tracker:' || a.id, s.id, e.exerciseId, a.exerciseKey,
                   CASE WHEN lower(a.sourceLabel) LIKE '%live%' THEN 'live' ELSE 'upload' END,
                   a.setScore, a.repCount, a.topFix, a.reportJson, a.createdAtMs, a.createdAtMs
            FROM tracker_form_analyses a
            LEFT JOIN workout_sets s ON s.id = (SELECT min(id) FROM workout_sets WHERE formAnalysisId = a.id)
            LEFT JOIN workout_exercises e ON e.id = s.workoutExerciseId""")
        db.execSQL("""INSERT INTO body_metrics (id, type, value, unit, recordedAt, notes, createdAt, updatedAt)
            SELECT id, 'weight', weightKg, 'kg', recordedAtMs, note, recordedAtMs, recordedAtMs FROM body_weighins""")
    }

    private fun copyExercises(db: SupportSQLiteDatabase, version: Int, now: Long) {
        db.execSQL("CREATE TEMP TABLE tracker_ids (oldId TEXT PRIMARY KEY, newId TEXT NOT NULL UNIQUE)")
        // The tracker did not enforce exercise foreign keys. Preserve routine slots and
        // history even if a referenced exercise was removed from its catalog.
        db.query("""SELECT ids.exerciseId AS oldId, e.* FROM (
            SELECT id AS exerciseId FROM tracker_exercises
            UNION SELECT exerciseId FROM routine_slots
            UNION SELECT exerciseId FROM tracker_workout_exercises
            ) ids LEFT JOIN tracker_exercises e ON e.id = ids.exerciseId""").use { c ->
            fun field(key: String): String? = c.getString(c.getColumnIndexOrThrow(key))
            fun joined(key: String, separator: String): String {
                val json = field(key) ?: return ""
                val list = runCatching { JSONArray(json) }.getOrNull() ?: return json
                return (0 until list.length()).joinToString(separator) { list.optString(it) }
            }
            while (c.moveToNext()) {
                val oldId = c.getString(0)
                val custom = field("isCustom") == "1"
                val slug = if (custom) null else BundledStandards.CATALOG_SLUGS[oldId]
                val id = slug ?: "tracker:$oldId"
                db.execSQL("INSERT INTO tracker_ids VALUES (?,?)", arrayOf(oldId, id))
                val mode = when (if (version >= 2) field("logMode") else null) {
                    "TIME" -> "time"
                    "CARDIO" -> "distance"
                    else -> if (field("isBodyweight") == "1") "reps" else "weight_reps"
                }
                // Leave catalogVersion at zero. CatalogSeeder fills the current metadata
                // for recognized IDs while retaining the original favorite flag.
                db.execSQL("""INSERT INTO exercises
                    (id, slug, name, primaryMuscle, secondaryMuscles, equipment, difficulty,
                     movementPattern, loggingType, formTier, isCustom, isFavorite, createdAt,
                     updatedAt, aliases, cues, incrementKg)
                    VALUES (?, ?, ?, ?, ?, ?, ?, '', ?, 'C', ?, ?, ?, ?, ?, ?, ?)""",
                    arrayOf(id, slug ?: id, field("name") ?: oldId, field("primaryMuscle") ?: "Other",
                        joined("secondaryMusclesJson", ", "), field("equipment").orEmpty(),
                        if (version >= 3) field("level").orEmpty() else "", mode,
                        if (custom || field("name") == null) 1 else 0, field("isFavorite")?.toIntOrNull() ?: 0,
                        now, now, joined("aliasesJson", ", "), joined("instructionsJson", "\n"),
                        field("defaultIncrementKg")?.toDoubleOrNull() ?: 2.5))
            }
        }
    }
}
