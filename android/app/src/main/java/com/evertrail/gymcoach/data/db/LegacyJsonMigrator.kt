package com.evertrail.gymcoach.data.db

import android.content.Context
import androidx.room.withTransaction
import com.evertrail.gymcoach.data.db.EntityMappers.toEntities
import com.evertrail.gymcoach.data.db.EntityMappers.toEntity
import com.evertrail.gymcoach.data.db.entity.BodyWeighInEntity
import com.evertrail.gymcoach.data.prefs.AppPreferencesStore
import com.evertrail.gymcoach.profile.BodyProfileStore
import com.evertrail.gymcoach.reference.ReferenceTemplateStore
import com.evertrail.gymcoach.tracker.CloudflareMediaConfig
import com.evertrail.gymcoach.tracker.ExerciseCatalog
import com.evertrail.gymcoach.tracker.GymPlace
import com.evertrail.gymcoach.tracker.TrackerState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * One-time atomic migration from legacy flat JSON files (`gymcoach_tracker_v1.json`,
 * `body_profile.json`, and template JSON files in `templates/`) into Room SQLite + DataStore.
 * Preserves `gymcoach_tracker_v1.json.bak` as a non-destructive safety copy.
 */
object LegacyJsonMigrator {
    private const val LEGACY_TRACKER_FILE = "gymcoach_tracker_v1.json"

    suspend fun migrateIfNeeded(
        context: Context,
        db: GymCoachDatabase,
        prefs: AppPreferencesStore
    ) = withContext(Dispatchers.IO) {
        if (prefs.isLegacyMigrated()) return@withContext

        val legacyFile = File(context.filesDir, LEGACY_TRACKER_FILE)
        val parsedState: TrackerState? = if (legacyFile.exists()) {
            // Create an untouched backup copy before reading/migrating.
            runCatching {
                val backup = File(context.filesDir, "$LEGACY_TRACKER_FILE.bak")
                if (!backup.exists()) legacyFile.copyTo(backup, overwrite = false)
            }
            runCatching { TrackerState.fromJson(JSONObject(legacyFile.readText())) }.getOrNull()
        } else null

        val legacyProfile = runCatching { BodyProfileStore.load(context) }.getOrNull()
        val legacyTemplates = runCatching { ReferenceTemplateStore.listAll(context) }.getOrElse { emptyList() }

        db.withTransaction {
            val placeDao = db.gymPlaceDao()
            val routineDao = db.routineDao()
            val workoutDao = db.workoutDao()
            val exerciseDao = db.exerciseDao()
            val bodyProfileDao = db.bodyProfileDao()
            val templateDao = db.referenceTemplateDao()
            val weighInDao = db.bodyWeighInDao()

            if (parsedState != null) {
                // 1. Places
                val places = parsedState.places.ifEmpty {
                    listOf(GymPlace.COMMERCIAL_DEFAULT, GymPlace.HOME_RACK_DEFAULT)
                }
                placeDao.upsertAll(places.map { it.toEntity() })

                // 2. Routines
                val routines = parsedState.routines.ifEmpty { ExerciseCatalog.STARTER_ROUTINES }
                routines.forEachIndexed { idx, r ->
                    val (re, slots) = r.toEntities(idx)
                    routineDao.saveRoutineWithSlots(re, slots)
                }

                // 3. History + active session
                if (parsedState.history.isNotEmpty()) {
                    workoutDao.insertHistorySessions(parsedState.history.map { it.toEntities(isActive = false) })
                }
                parsedState.activeSession?.let { active ->
                    val (se, exs, sets) = active.toEntities(isActive = true)
                    workoutDao.saveSessionGraph(se, exs, sets)
                }

                // 4. Custom exercises + remote catalog + sticky notes
                val notes = parsedState.exerciseNotes
                val customEntities = parsedState.customExercises.map {
                    it.toEntity(isRemote = false, stickyNote = notes[it.id].orEmpty())
                }
                if (customEntities.isNotEmpty()) exerciseDao.upsertAll(customEntities)

                val remoteEntities = parsedState.remoteCatalog.map {
                    it.toEntity(isRemote = true, stickyNote = notes[it.id].orEmpty())
                }
                if (remoteEntities.isNotEmpty()) exerciseDao.upsertAll(remoteEntities)

                val existingIds = (parsedState.customExercises + parsedState.remoteCatalog).map { it.id }.toSet()
                notes.forEach { (exId, note) ->
                    if (exId !in existingIds && note.isNotBlank()) {
                        val builtIn = ExerciseCatalog.findById(exId)
                        if (builtIn != null) {
                            exerciseDao.upsert(builtIn.toEntity(isRemote = false, stickyNote = note))
                        }
                    }
                }

                // 5. Initial bodyweight entry
                weighInDao.upsert(
                    BodyWeighInEntity(
                        id = "bw_migrated",
                        recordedAtMs = System.currentTimeMillis(),
                        weightKg = parsedState.bodyweightKg,
                        source = "MIGRATED",
                        note = "Migrated from tracker v1"
                    )
                )
            } else {
                // Fresh install: seed defaults if empty.
                if (placeDao.count() == 0) {
                    placeDao.upsertAll(
                        listOf(GymPlace.COMMERCIAL_DEFAULT.toEntity(), GymPlace.HOME_RACK_DEFAULT.toEntity())
                    )
                }
                if (routineDao.count() == 0) {
                    ExerciseCatalog.STARTER_ROUTINES.forEachIndexed { idx, r ->
                        val (re, slots) = r.toEntities(idx)
                        routineDao.saveRoutineWithSlots(re, slots)
                    }
                }
            }

            // 6. BodyProfile
            if (legacyProfile != null && bodyProfileDao.getPrimary() == null) {
                bodyProfileDao.upsert(legacyProfile.toEntity())
            }

            // 7. Custom DTW ReferenceTemplates
            legacyTemplates.forEach { tpl ->
                templateDao.upsert(tpl.toEntity())
            }
        }

        // Persist preferences only after Room transaction succeeds.
        if (parsedState != null) {
            val mediaCfg = if (parsedState.mediaConfig.baseUrl.isBlank()) {
                parsedState.mediaConfig.copy(baseUrl = CloudflareMediaConfig.DEFAULT_BASE_URL)
            } else parsedState.mediaConfig
            prefs.setActivePlaceId(parsedState.activePlaceId)
            prefs.setBodyweightKg(parsedState.bodyweightKg)
            prefs.setRestAlarmMode(parsedState.restAlarmMode)
            prefs.setActiveRestTimer(parsedState.activeRestTimer)
            prefs.setMediaConfig(mediaCfg)
            prefs.setLlmConfig(parsedState.llmConfig)
        }
        if (legacyProfile != null) {
            prefs.setHeightText(legacyProfile.heightCm.toInt().toString())
        }
        prefs.markLegacyMigrated()
    }
}
