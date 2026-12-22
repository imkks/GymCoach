package com.evertrail.gymcoach.data.repo

import android.content.Context
import androidx.room.withTransaction
import com.evertrail.gymcoach.core.modules.ModuleConfig
import com.evertrail.gymcoach.core.units.AppThemeMode
import com.evertrail.gymcoach.core.units.LengthUnit
import com.evertrail.gymcoach.core.units.WeightUnit
import com.evertrail.gymcoach.data.db.EntityMappers.toDomain
import com.evertrail.gymcoach.data.db.EntityMappers.toEntities
import com.evertrail.gymcoach.data.db.EntityMappers.toEntity
import com.evertrail.gymcoach.data.db.FormAnalysisMapper
import com.evertrail.gymcoach.data.db.GymCoachDatabase
import com.evertrail.gymcoach.data.db.LegacyJsonMigrator
import com.evertrail.gymcoach.data.db.entity.BodyWeighInEntity
import com.evertrail.gymcoach.data.db.entity.ExerciseAliasEntity
import com.evertrail.gymcoach.data.prefs.AppPreferences
import com.evertrail.gymcoach.data.prefs.AppPreferencesStore
import com.evertrail.gymcoach.domain.planning.ProgrammeEngine
import com.evertrail.gymcoach.domain.planning.ScheduleEngine
import com.evertrail.gymcoach.domain.planning.StarterProgram
import com.evertrail.gymcoach.domain.planning.TrainingProgramme
import com.evertrail.gymcoach.domain.planning.TrainingSchedule
import com.evertrail.gymcoach.domain.progression.PrRecomputer
import com.evertrail.gymcoach.llm.LlmCoachResponse
import com.evertrail.gymcoach.pose.AccelMode
import com.evertrail.gymcoach.pose.BackendKind
import com.evertrail.gymcoach.profile.BodyProfile
import com.evertrail.gymcoach.profile.BodyProfileStore
import com.evertrail.gymcoach.reference.ReferenceTemplate
import com.evertrail.gymcoach.tracker.ActiveRestTimer
import com.evertrail.gymcoach.tracker.CloudflareMediaConfig
import com.evertrail.gymcoach.tracker.ExerciseCatalog
import com.evertrail.gymcoach.tracker.ExerciseDef
import com.evertrail.gymcoach.tracker.GymPlace
import com.evertrail.gymcoach.tracker.LlmProviderConfig
import com.evertrail.gymcoach.tracker.RestAlarmMode
import com.evertrail.gymcoach.tracker.RoutineFolder
import com.evertrail.gymcoach.tracker.RoutineTemplate
import com.evertrail.gymcoach.tracker.TrackerState
import com.evertrail.gymcoach.tracker.WorkoutSession
import com.evertrail.gymcoach.trainer.AnalysisQuality
import com.evertrail.gymcoach.trainer.TrainingStyle
import com.evertrail.gymcoach.ui.models.AnalyzedSetRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * Single repository coordinating Room SQLite (WAL) and DataStore Preferences off the main thread.
 * Eliminates full-state JSON serialization during workout logging and persists form analyses durably.
 */
class GymCoachRepository(
    private val context: Context,
    private val database: GymCoachDatabase,
    private val preferences: AppPreferencesStore
) {
    private val placeDao = database.gymPlaceDao()
    private val exerciseDao = database.exerciseDao()
    private val routineDao = database.routineDao()
    private val folderDao = database.routineFolderDao()
    private val programmeDao = database.programmeDao()
    private val workoutDao = database.workoutDao()
    private val formDao = database.formAnalysisDao()
    private val bodyProfileDao = database.bodyProfileDao()
    private val templateDao = database.referenceTemplateDao()
    private val weighInDao = database.bodyWeighInDao()

    val preferencesFlow: Flow<AppPreferences> = preferences.preferencesFlow

    val programmesFlow: Flow<List<TrainingProgramme>> = programmeDao.observeAll()
        .map { list -> list.map { it.toDomain() } }
        .flowOn(Dispatchers.IO)

    val bodyProfileFlow: Flow<BodyProfile?> = bodyProfileDao.observePrimary()
        .map { it?.toDomain() }
        .flowOn(Dispatchers.IO)

    val recentFormAnalysesFlow: Flow<List<AnalyzedSetRecord>> = formDao.observeRecent(limit = 50)
        .map { list -> list.mapNotNull(FormAnalysisMapper::toRecord) }
        .flowOn(Dispatchers.IO)

    val trackerStateFlow: Flow<TrackerState> = combine(
        combine(
            placeDao.observeAll(),
            routineDao.observeAllWithSlots(),
            workoutDao.observeHistoryWithExercises(),
            workoutDao.observeActiveSession()
        ) { places, routines, history, active ->
            QuadState(
                places = places.map { it.toDomain() }.ifEmpty {
                    listOf(GymPlace.COMMERCIAL_DEFAULT, GymPlace.HOME_RACK_DEFAULT)
                },
                routines = routines.map { it.toDomain() }.ifEmpty { ExerciseCatalog.STARTER_ROUTINES },
                history = history.map { it.toDomain() },
                active = active?.toDomain()
            )
        },
        combine(
            exerciseDao.observeCustomExercises(),
            exerciseDao.observeRemoteCatalog(),
            exerciseDao.observeStickyNotes(),
            preferences.preferencesFlow
        ) { custom, remote, noted, prefs ->
            MetaState(
                customExercises = custom.map { it.toDomain() },
                remoteCatalog = remote.map { it.toDomain() },
                stickyNotes = noted.associate { it.id to it.stickyNote }.filterValues { it.isNotBlank() },
                prefs = prefs
            )
        },
        combine(
            folderDao.observeAll(),
            exerciseDao.observeFavoriteIds()
        ) { folders, favIds ->
            folders.map { it.toDomain() } to favIds.toSet()
        }
    ) { q, m, (folders, favIds) ->
        TrackerState(
            places = q.places,
            routines = q.routines,
            history = q.history,
            activeSession = q.active,
            activeRestTimer = m.prefs.activeRestTimer,
            activePlaceId = m.prefs.activePlaceId,
            bodyweightKg = m.prefs.bodyweightKg,
            customExercises = m.customExercises,
            exerciseNotes = m.stickyNotes,
            restAlarmMode = m.prefs.restAlarmMode,
            mediaConfig = m.prefs.mediaConfig,
            llmConfig = m.prefs.llmConfig,
            remoteCatalog = m.remoteCatalog,
            folders = folders,
            favoriteExerciseIds = favIds
        )
    }.flowOn(Dispatchers.IO)

    suspend fun initialize() {
        LegacyJsonMigrator.migrateIfNeeded(context, database, preferences)
    }

    suspend fun nextFormAnalysisId(): Long = withContext(Dispatchers.IO) {
        (formDao.maxId() ?: 0L) + 1L
    }

    suspend fun saveFormAnalysis(
        record: AnalyzedSetRecord,
        trainingStyle: TrainingStyle,
        analysisQuality: AnalysisQuality
    ) = withContext(Dispatchers.IO) {
        formDao.upsert(
            FormAnalysisMapper.toEntity(
                record = record,
                trainingStyle = trainingStyle.name,
                analysisQuality = analysisQuality.name
            )
        )
    }

    suspend fun updateFormCoachResponse(recordId: Long, resp: LlmCoachResponse) = withContext(Dispatchers.IO) {
        formDao.updateCoachResponse(recordId, FormAnalysisMapper.serializeCoachResponse(resp))
    }

    // --- Workouts ---
    suspend fun saveActiveSession(session: WorkoutSession?) = withContext(Dispatchers.IO) {
        if (session == null) {
            workoutDao.clearActiveSessions()
        } else {
            val (se, exs, sets) = session.toEntities(isActive = true)
            workoutDao.saveSessionGraph(se, exs, sets)
        }
    }

    suspend fun finishSession(session: WorkoutSession) = withContext(Dispatchers.IO) {
        val (se, exs, sets) = session.toEntities(isActive = false)
        database.withTransaction {
            workoutDao.clearActiveSessions()
            workoutDao.saveSessionGraph(se, exs, sets)
        }
    }

    suspend fun importHistorySessions(sessions: List<WorkoutSession>) = withContext(Dispatchers.IO) {
        if (sessions.isEmpty()) return@withContext
        workoutDao.insertHistorySessions(sessions.map { it.toEntities(isActive = false) })
    }

    // --- Routines & Folders ---
    suspend fun saveRoutine(routine: RoutineTemplate, orderIndex: Int = 0) = withContext(Dispatchers.IO) {
        val (re, slots) = routine.toEntities(orderIndex)
        routineDao.saveRoutineWithSlots(re, slots)
    }

    suspend fun deleteRoutine(routineId: String) = withContext(Dispatchers.IO) {
        routineDao.deleteById(routineId)
    }

    suspend fun reorderRoutines(orderedIds: List<String>) = withContext(Dispatchers.IO) {
        routineDao.reorder(orderedIds)
    }

    suspend fun duplicateRoutine(routine: RoutineTemplate, orderIndex: Int = 0) = withContext(Dispatchers.IO) {
        val copy = routine.copy(
            id = "rt_${System.currentTimeMillis()}",
            name = "${routine.name} (Copy)"
        )
        saveRoutine(copy, orderIndex)
    }

    suspend fun saveFolder(folder: RoutineFolder) = withContext(Dispatchers.IO) {
        folderDao.upsert(folder.toEntity())
    }

    suspend fun deleteFolder(folderId: String) = withContext(Dispatchers.IO) {
        database.withTransaction {
            routineDao.clearFolderReferences(folderId)
            folderDao.deleteById(folderId)
        }
    }

    suspend fun installStarterProgram(program: StarterProgram, applyToSchedule: Boolean = true) =
        withContext(Dispatchers.IO) {
            val stamp = System.currentTimeMillis()
            val folderId = "fld_${program.id}_$stamp"
            val createdIds = mutableListOf<String>()
            database.withTransaction {
                folderDao.upsert(RoutineFolder(folderId, program.name, orderIndex = 0).toEntity())
                program.routines.forEachIndexed { idx, rt ->
                    val uniqueId = "${rt.id}_$stamp"
                    createdIds.add(uniqueId)
                    val (re, slots) = rt.copy(id = uniqueId, folderId = folderId).toEntities(orderIndex = idx)
                    routineDao.saveRoutineWithSlots(re, slots)
                }
            }
            if (applyToSchedule && createdIds.isNotEmpty()) {
                val wkMap = linkedMapOf<Int, String?>()
                program.weekdayPreset.forEach { (day, rIdx) ->
                    wkMap[day] = createdIds.getOrNull(rIdx)
                }
                val newSched = TrainingSchedule(
                    mode = program.scheduleMode,
                    weekdayMap = wkMap,
                    rotationIds = createdIds,
                    rotationIndex = 0,
                    deloadEveryWeeks = 6,
                    deloadAnchorEpochDay = ScheduleEngine.currentEpochDay()
                )
                preferences.setTrainingSchedule(newSched)
            }
        }

    // --- Programmes ---
    suspend fun saveProgramme(programme: TrainingProgramme) = withContext(Dispatchers.IO) {
        programmeDao.upsert(programme.toEntity())
    }

    suspend fun deleteProgramme(programmeId: String) = withContext(Dispatchers.IO) {
        programmeDao.deleteById(programmeId)
    }

    suspend fun activateProgramme(programmeId: String) = withContext(Dispatchers.IO) {
        programmeDao.setActive(programmeId)
    }

    suspend fun advanceProgrammeWeek(programme: TrainingProgramme) = withContext(Dispatchers.IO) {
        programmeDao.upsert(ProgrammeEngine.advanceWeek(programme).toEntity())
    }

    suspend fun toggleProgrammePause(programme: TrainingProgramme) = withContext(Dispatchers.IO) {
        programmeDao.upsert(ProgrammeEngine.togglePause(programme).toEntity())
    }

    // --- History Editing & PR Recomputation ---
    suspend fun updateHistorySession(session: WorkoutSession) = withContext(Dispatchers.IO) {
        val (se, exs, sets) = session.toEntities(isActive = false)
        workoutDao.saveSessionGraph(se, exs, sets)
        recomputeAndPersistAllHistoryPrs()
    }

    suspend fun deleteHistorySession(sessionId: String) = withContext(Dispatchers.IO) {
        workoutDao.deleteSessionById(sessionId)
        recomputeAndPersistAllHistoryPrs()
    }

    suspend fun backfillHistorySession(session: WorkoutSession) = withContext(Dispatchers.IO) {
        val (se, exs, sets) = session.toEntities(isActive = false)
        workoutDao.saveSessionGraph(se, exs, sets)
        recomputeAndPersistAllHistoryPrs()
    }

    suspend fun mergeHistorySessions(primaryId: String, secondaryId: String) = withContext(Dispatchers.IO) {
        if (primaryId == secondaryId) return@withContext
        val all = workoutDao.getAllHistoryWithExercisesOnce().map { it.toDomain() }
        val primary = all.firstOrNull { it.id == primaryId } ?: return@withContext
        val secondary = all.firstOrNull { it.id == secondaryId } ?: return@withContext
        val offset = primary.exercises.size
        val mergedExs = primary.exercises + secondary.exercises.mapIndexed { i, ex ->
            ex.copy(orderIndex = offset + i)
        }
        val merged = primary.copy(
            exercises = mergedExs,
            notes = listOf(primary.notes, secondary.notes).filter { it.isNotBlank() }.joinToString("\n")
        )
        database.withTransaction {
            val (se, exs, sets) = merged.toEntities(isActive = false)
            workoutDao.saveSessionGraph(se, exs, sets)
            workoutDao.deleteSessionById(secondaryId)
        }
        recomputeAndPersistAllHistoryPrs()
    }

    suspend fun recomputeAndPersistAllHistoryPrs() = withContext(Dispatchers.IO) {
        val current = workoutDao.getAllHistoryWithExercisesOnce().map { it.toDomain() }
        if (current.isEmpty()) return@withContext
        val recomputed = PrRecomputer.recomputeHistoryPrs(current)
        val oldById = current.associateBy { it.id }
        val changed = recomputed.filter { oldById[it.id] != it }
        if (changed.isNotEmpty()) {
            workoutDao.insertHistorySessions(changed.map { it.toEntities(isActive = false) })
        }
    }

    // --- Places ---
    suspend fun savePlace(place: GymPlace) = withContext(Dispatchers.IO) {
        placeDao.upsert(place.toEntity())
    }

    suspend fun deletePlace(placeId: String) = withContext(Dispatchers.IO) {
        placeDao.deleteById(placeId)
    }

    suspend fun selectPlace(placeId: String) = preferences.setActivePlaceId(placeId)

    // --- Exercises & Catalog ---
    suspend fun saveStickyNote(exerciseId: String, note: String) = withContext(Dispatchers.IO) {
        val existing = exerciseDao.getById(exerciseId)
        if (existing != null) {
            exerciseDao.updateStickyNote(exerciseId, note)
        } else {
            val builtIn = ExerciseCatalog.findById(exerciseId) ?: return@withContext
            exerciseDao.upsert(builtIn.toEntity(isRemote = false, stickyNote = note))
        }
    }

    suspend fun toggleExerciseFavorite(exerciseId: String) = withContext(Dispatchers.IO) {
        val existing = exerciseDao.getById(exerciseId)
        if (existing != null) {
            exerciseDao.updateFavorite(exerciseId, !existing.isFavorite)
        } else {
            val builtIn = ExerciseCatalog.findById(exerciseId) ?: return@withContext
            exerciseDao.upsert(builtIn.toEntity(isRemote = false, isFavorite = true))
        }
    }

    suspend fun saveCustomExercise(def: ExerciseDef) = withContext(Dispatchers.IO) {
        val existing = exerciseDao.getById(def.id)
        exerciseDao.upsert(
            def.copy(isCustom = true).toEntity(
                isRemote = false,
                stickyNote = existing?.stickyNote.orEmpty(),
                isFavorite = existing?.isFavorite ?: def.isFavorite
            )
        )
    }

    suspend fun deleteCustomExercise(exerciseId: String) = withContext(Dispatchers.IO) {
        exerciseDao.deleteCustomById(exerciseId)
    }

    suspend fun mergeExercises(sourceId: String, targetId: String, sourceName: String) = withContext(Dispatchers.IO) {
        if (sourceId == targetId) return@withContext
        val normalized = sourceName.trim().lowercase().replace(Regex("[^a-z0-9]+"), " ").trim().ifBlank { sourceId }
        exerciseDao.mergeExercise(
            fromId = sourceId,
            toId = targetId,
            alias = ExerciseAliasEntity(normalizedAlias = normalized, exerciseId = targetId, source = "MERGE")
        )
        recomputeAndPersistAllHistoryPrs()
    }

    suspend fun replaceRemoteCatalog(exercises: List<ExerciseDef>, syncTimestampMs: Long) = withContext(Dispatchers.IO) {
        val entities = exercises.map { def ->
            val existingNote = exerciseDao.getStickyNote(def.id).orEmpty()
            def.toEntity(isRemote = true, stickyNote = existingNote)
        }
        exerciseDao.replaceRemoteCatalog(entities)
        val current = preferencesFlow.let {
            var cfg = CloudflareMediaConfig()
            it.collectOnce { p -> cfg = p.mediaConfig }
            cfg
        }
        preferences.setMediaConfig(current.copy(lastCatalogSyncMs = syncTimestampMs))
    }

    // --- Body Profile & Weigh-ins ---
    suspend fun saveBodyProfile(profile: BodyProfile) = withContext(Dispatchers.IO) {
        bodyProfileDao.upsert(profile.toEntity())
        BodyProfileStore.save(context, profile)
        preferences.setHeightText(profile.heightCm.toInt().toString())
    }

    suspend fun clearBodyProfile() = withContext(Dispatchers.IO) {
        bodyProfileDao.clear()
        BodyProfileStore.clear(context)
    }

    suspend fun updateBodyweight(kg: Double, source: String = "MANUAL", note: String = "") = withContext(Dispatchers.IO) {
        preferences.setBodyweightKg(kg)
        weighInDao.upsert(
            BodyWeighInEntity(
                id = "bw_${System.currentTimeMillis()}",
                recordedAtMs = System.currentTimeMillis(),
                weightKg = kg,
                source = source,
                note = note
            )
        )
    }

    suspend fun saveReferenceTemplate(template: ReferenceTemplate) = withContext(Dispatchers.IO) {
        templateDao.upsert(template.toEntity())
    }

    // --- Preferences ---
    suspend fun setRestTimer(timer: ActiveRestTimer?) = preferences.setActiveRestTimer(timer)
    suspend fun setRestAlarmMode(mode: RestAlarmMode) = preferences.setRestAlarmMode(mode)
    suspend fun setMediaConfig(cfg: CloudflareMediaConfig) = preferences.setMediaConfig(cfg)
    suspend fun setLlmConfig(cfg: LlmProviderConfig) = preferences.setLlmConfig(cfg)
    suspend fun setModules(cfg: ModuleConfig) = preferences.setModules(cfg)
    suspend fun setWeightUnit(unit: WeightUnit) = preferences.setWeightUnit(unit)
    suspend fun setLengthUnit(unit: LengthUnit) = preferences.setLengthUnit(unit)
    suspend fun setThemeMode(mode: AppThemeMode) = preferences.setThemeMode(mode)
    suspend fun setBackendKind(kind: BackendKind) = preferences.setBackendKind(kind)
    suspend fun setAccelMode(mode: AccelMode) = preferences.setAccelMode(mode)
    suspend fun setTrainingStyle(style: TrainingStyle) = preferences.setTrainingStyle(style)
    suspend fun setAnalysisQuality(quality: AnalysisQuality) = preferences.setAnalysisQuality(quality)
    suspend fun setOverridesText(text: String) = preferences.setOverridesText(text)
    suspend fun setHeightText(text: String) = preferences.setHeightText(text)
    suspend fun setTrainingSchedule(schedule: TrainingSchedule) = preferences.setTrainingSchedule(schedule)

    private data class QuadState(
        val places: List<GymPlace>,
        val routines: List<RoutineTemplate>,
        val history: List<WorkoutSession>,
        val active: WorkoutSession?
    )

    private data class MetaState(
        val customExercises: List<ExerciseDef>,
        val remoteCatalog: List<ExerciseDef>,
        val stickyNotes: Map<String, String>,
        val prefs: AppPreferences
    )
}

private suspend fun <T> Flow<T>.collectOnce(block: (T) -> Unit) {
    var done = false
    try {
        collect { value ->
            if (!done) {
                done = true
                block(value)
                throw StopCollectException
            }
        }
    } catch (_: StopCollectException) {
    }
}

private object StopCollectException : RuntimeException()
