package com.evertrail.gymcoach.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.evertrail.gymcoach.BuildConfig
import com.evertrail.gymcoach.GymCoachApplication
import com.evertrail.gymcoach.core.modules.AppModule
import com.evertrail.gymcoach.core.modules.ModuleConfig
import com.evertrail.gymcoach.core.modules.ModulePreset
import com.evertrail.gymcoach.core.units.AppThemeMode
import com.evertrail.gymcoach.core.units.LengthUnit
import com.evertrail.gymcoach.core.units.WeightUnit
import com.evertrail.gymcoach.data.prefs.AppPreferences
import com.evertrail.gymcoach.domain.planning.ProgrammeEngine
import com.evertrail.gymcoach.domain.planning.ScheduleEngine
import com.evertrail.gymcoach.domain.planning.ScheduleMode
import com.evertrail.gymcoach.domain.planning.StarterProgram
import com.evertrail.gymcoach.domain.planning.TrainingProgramme
import com.evertrail.gymcoach.domain.planning.TrainingSchedule
import com.evertrail.gymcoach.domain.progression.FullProgressionEngine
import com.evertrail.gymcoach.domain.progression.SetSchemeBuilder
import com.evertrail.gymcoach.llm.LlmCoachClient
import com.evertrail.gymcoach.llm.SessionCoachEngine
import com.evertrail.gymcoach.llm.SessionDebriefResult
import com.evertrail.gymcoach.media.CloudflareMediaManager
import com.evertrail.gymcoach.platform.audio.VoiceCoach
import com.evertrail.gymcoach.platform.media.LocalMediaHelper
import com.evertrail.gymcoach.pose.AccelMode
import com.evertrail.gymcoach.pose.BackendKind
import com.evertrail.gymcoach.pose.MediaPipePoseBackend
import com.evertrail.gymcoach.profile.BodyProfile
import com.evertrail.gymcoach.profile.BodyScanProcessor
import com.evertrail.gymcoach.tracker.ActiveRestTimer
import com.evertrail.gymcoach.tracker.CloudflareMediaConfig
import com.evertrail.gymcoach.tracker.ExerciseCatalog
import com.evertrail.gymcoach.tracker.ExerciseDef
import com.evertrail.gymcoach.tracker.GymPlace
import com.evertrail.gymcoach.tracker.LinkedFormMetrics
import com.evertrail.gymcoach.tracker.LlmProviderConfig
import com.evertrail.gymcoach.tracker.MuscleFatigueEngine
import com.evertrail.gymcoach.tracker.PrDetector
import com.evertrail.gymcoach.tracker.RestAlarmMode
import com.evertrail.gymcoach.tracker.RestTimerBus
import com.evertrail.gymcoach.tracker.RestTimerService
import com.evertrail.gymcoach.tracker.RoutineFolder
import com.evertrail.gymcoach.tracker.RoutineTemplate
import com.evertrail.gymcoach.tracker.TrackerState
import com.evertrail.gymcoach.tracker.VelocityRirEstimator
import com.evertrail.gymcoach.tracker.WorkoutExercise
import com.evertrail.gymcoach.tracker.WorkoutSession
import com.evertrail.gymcoach.tracker.WorkoutSet
import com.evertrail.gymcoach.trainer.AnalysisQuality
import com.evertrail.gymcoach.trainer.TrainingStyle
import com.evertrail.gymcoach.ui.models.AnalyzedSetRecord
import com.evertrail.gymcoach.ui.models.HistoryRow
import com.evertrail.gymcoach.video.KeyframeSnapshot
import com.evertrail.gymcoach.video.VideoBenchmarkRunner
import com.evertrail.gymcoach.video.WorkoutRunOutput
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class GymCoachUiState(
    val ready: Boolean = false,
    val trackerState: TrackerState = TrackerState(),
    val prefs: AppPreferences = AppPreferences(),
    val bodyProfile: BodyProfile? = null,
    val recentSets: List<AnalyzedSetRecord> = emptyList(),
    val benchmarkHistory: List<HistoryRow> = emptyList(),
    val selectedExercise: String = "auto",
    val activeApiKey: String = "",
    val hasEnvKey: Boolean = false,
    val lastVideoUri: Uri? = null,
    val analyzing: Boolean = false,
    val analyzeProgress: Float = 0f,
    val analyzeStatus: String = "",
    val analyzeError: String? = null,
    val llmLoading: Boolean = false,
    val scanRunning: Boolean = false,
    val scanStatus: String = "",
    val splitScanMode: Boolean = false,
    val scanFullUri: Uri? = null,
    val scanUpperUri: Uri? = null,
    val scanLowerUri: Uri? = null,
    val lastDebrief: Pair<WorkoutSession, SessionDebriefResult>? = null,
    val readyMuscleCount: Int = 18,
    val restCompletedTick: Long = 0L,
    val lastCompletedRestExercise: String = "",
    val programmes: List<TrainingProgramme> = emptyList()
)

class GymCoachViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as GymCoachApplication
    private val repo = app.container.repository
    private val keyStore = app.container.secureKeys
    private val voiceCoach: VoiceCoach by lazy { VoiceCoach(app) }

    // In-memory cache of live keyframe bitmaps for the current session (never persisted to SQLite).
    private val snapshotCache = linkedMapOf<Long, List<KeyframeSnapshot>>()
    private var pendingFormTarget: Pair<String, Int>? = null
    private var catalogAutoSyncAttempted = false

    private val hasBuildConfigDeepSeek = BuildConfig.DEEPSEEK_API_KEY.isNotBlank()

    private val _uiState = MutableStateFlow(
        GymCoachUiState(
            hasEnvKey = hasBuildConfigDeepSeek,
            activeApiKey = resolveApiKey(LlmProviderConfig.DEEPSEEK.providerName)
        )
    )
    val uiState: StateFlow<GymCoachUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repo.initialize()
            _uiState.update { it.copy(ready = true) }
        }
        viewModelScope.launch {
            repo.preferencesFlow.collect { p ->
                val resolvedKey = resolveApiKey(p.llmConfig.providerName)
                _uiState.update { st ->
                    st.copy(
                        prefs = p,
                        activeApiKey = resolvedKey,
                        hasEnvKey = p.llmConfig.providerName == "DeepSeek" && hasBuildConfigDeepSeek
                    )
                }
                RestTimerService.sync(app, p.activeRestTimer, p.restAlarmMode)
            }
        }
        viewModelScope.launch {
            repo.bodyProfileFlow.collect { prof ->
                _uiState.update { it.copy(bodyProfile = prof) }
            }
        }
        viewModelScope.launch {
            repo.trackerStateFlow.collect { ts ->
                val readyCount = MuscleFatigueEngine.computeRecovery(ts.history, ts.fullCatalog()).readyCount
                _uiState.update { it.copy(trackerState = ts, readyMuscleCount = readyCount) }
                if (!catalogAutoSyncAttempted && ts.remoteCatalog.isEmpty() && ts.mediaConfig.baseUrl.isNotBlank()) {
                    catalogAutoSyncAttempted = true
                    autoSyncCatalog(ts.mediaConfig)
                }
            }
        }
        viewModelScope.launch {
            repo.programmesFlow.collect { list ->
                _uiState.update { it.copy(programmes = list) }
            }
        }
        viewModelScope.launch {
            repo.recentFormAnalysesFlow.collect { persisted ->
                val merged = persisted.map { rec ->
                    val cachedSnaps = snapshotCache[rec.id]
                    if (cachedSnaps != null) rec.copy(output = rec.output.copy(snapshots = cachedSnaps))
                    else rec
                }
                _uiState.update { it.copy(recentSets = merged) }
            }
        }
        viewModelScope.launch {
            RestTimerBus.updates.collect { (_, timer) ->
                repo.setRestTimer(timer)
            }
        }
        viewModelScope.launch {
            RestTimerBus.completedTicks.collect { (tickMs, exName) ->
                _uiState.update { it.copy(restCompletedTick = tickMs, lastCompletedRestExercise = exName) }
                if (_uiState.value.prefs.modules.isOn(AppModule.VOICE_REST_COACH)) {
                    val cue = if (exName.isNotBlank()) "Rest complete. Time for $exName." else "Rest complete. Time to lift."
                    voiceCoach.speak(cue)
                }
            }
        }
    }

    override fun onCleared() {
        runCatching { voiceCoach.shutdown() }
        super.onCleared()
    }

    private fun resolveApiKey(providerName: String): String {
        val stored = keyStore.getApiKey(providerName)
        if (stored.isNotBlank()) return stored
        return if (providerName == "DeepSeek") BuildConfig.DEEPSEEK_API_KEY else ""
    }

    private fun autoSyncCatalog(cfg: CloudflareMediaConfig) {
        viewModelScope.launch {
            val res = CloudflareMediaManager.syncCatalog(app, cfg)
            if (res.ok) {
                repo.replaceRemoteCatalog(res.exercises, System.currentTimeMillis())
            }
        }
    }

    // --- Navigation / Selection helpers ---
    fun selectExercise(key: String) = _uiState.update { it.copy(selectedExercise = key) }
    fun setPendingFormTarget(wExId: String, setIdx: Int) { pendingFormTarget = wExId to setIdx }
    fun clearPendingFormTarget() { pendingFormTarget = null }
    fun dismissDebrief() = _uiState.update { it.copy(lastDebrief = null) }

    // --- Tracker Actions ---
    fun selectPlace(placeId: String) = viewModelScope.launch { repo.selectPlace(placeId) }
    fun savePlace(place: GymPlace) = viewModelScope.launch {
        repo.savePlace(place)
        repo.selectPlace(place.id)
    }

    fun deletePlace(placeId: String) = viewModelScope.launch {
        val current = _uiState.value.trackerState
        if (current.places.size <= 1) return@launch
        repo.deletePlace(placeId)
        if (current.activePlaceId == placeId) {
            current.places.firstOrNull { it.id != placeId }?.let { repo.selectPlace(it.id) }
        }
    }

    fun saveRoutine(routine: RoutineTemplate) = viewModelScope.launch {
        val idx = _uiState.value.trackerState.routines.indexOfFirst { it.id == routine.id }.takeIf { it >= 0 }
            ?: _uiState.value.trackerState.routines.size
        repo.saveRoutine(routine, idx)
    }

    fun deleteRoutine(routineId: String) = viewModelScope.launch { repo.deleteRoutine(routineId) }

    fun reorderRoutines(orderedIds: List<String>) = viewModelScope.launch {
        repo.reorderRoutines(orderedIds)
    }

    fun duplicateRoutine(routine: RoutineTemplate) = viewModelScope.launch {
        repo.duplicateRoutine(routine, _uiState.value.trackerState.routines.size)
    }

    fun saveFolder(name: String, existingId: String? = null) = viewModelScope.launch {
        if (name.isBlank()) return@launch
        val id = existingId ?: "fld_${System.currentTimeMillis()}"
        val order = _uiState.value.trackerState.folders.size
        repo.saveFolder(RoutineFolder(id = id, name = name.trim(), orderIndex = order))
    }

    fun deleteFolder(folderId: String) = viewModelScope.launch { repo.deleteFolder(folderId) }

    fun installStarterProgram(program: StarterProgram, applyToSchedule: Boolean = true) = viewModelScope.launch {
        repo.installStarterProgram(program, applyToSchedule)
    }

    fun setTrainingSchedule(schedule: TrainingSchedule) = viewModelScope.launch {
        repo.setTrainingSchedule(schedule)
    }

    fun moveScheduleDay(fromDateKey: String, toDateKey: String, routineId: String) = viewModelScope.launch {
        val updated = ScheduleEngine.moveSingleDay(_uiState.value.prefs.trainingSchedule, fromDateKey, toDateKey, routineId)
        repo.setTrainingSchedule(updated)
    }

    fun shiftDeload(deltaWeeks: Int = 1) = viewModelScope.launch {
        val updated = ScheduleEngine.shiftDeload(_uiState.value.prefs.trainingSchedule, deltaWeeks)
        repo.setTrainingSchedule(updated)
    }

    fun skipDeloadWeek(weekNumber: Int) = viewModelScope.launch {
        val updated = ScheduleEngine.skipDeloadWeek(_uiState.value.prefs.trainingSchedule, weekNumber)
        repo.setTrainingSchedule(updated)
    }

    fun saveProgramme(programme: TrainingProgramme) = viewModelScope.launch { repo.saveProgramme(programme) }
    fun deleteProgramme(programmeId: String) = viewModelScope.launch { repo.deleteProgramme(programmeId) }
    fun activateProgramme(programmeId: String) = viewModelScope.launch { repo.activateProgramme(programmeId) }
    fun advanceProgrammeWeek(programme: TrainingProgramme) = viewModelScope.launch { repo.advanceProgrammeWeek(programme) }
    fun toggleProgrammePause(programme: TrainingProgramme) = viewModelScope.launch { repo.toggleProgrammePause(programme) }

    fun saveStickyNote(exerciseId: String, note: String) = viewModelScope.launch { repo.saveStickyNote(exerciseId, note) }
    fun toggleExerciseFavorite(exerciseId: String) = viewModelScope.launch { repo.toggleExerciseFavorite(exerciseId) }

    fun saveCustomExercise(def: ExerciseDef, localImageUri: Uri? = null, localVideoUri: Uri? = null) = viewModelScope.launch {
        val imgPath = if (localImageUri != null) LocalMediaHelper.copyImageStrippingExif(app, localImageUri, def.id) else def.mediaPath
        val vidPath = if (localVideoUri != null) LocalMediaHelper.copyVideo(app, localVideoUri, def.id) else def.videoPath
        repo.saveCustomExercise(def.copy(mediaPath = imgPath, videoPath = vidPath, isCustom = true))
    }

    fun deleteCustomExercise(exerciseId: String) = viewModelScope.launch { repo.deleteCustomExercise(exerciseId) }

    fun mergeExercises(sourceId: String, targetId: String, sourceName: String) = viewModelScope.launch {
        repo.mergeExercises(sourceId, targetId, sourceName)
    }

    fun updateHistorySession(session: WorkoutSession) = viewModelScope.launch { repo.updateHistorySession(session) }
    fun deleteHistorySession(sessionId: String) = viewModelScope.launch { repo.deleteHistorySession(sessionId) }
    fun backfillHistorySession(session: WorkoutSession) = viewModelScope.launch { repo.backfillHistorySession(session) }
    fun mergeHistorySessions(primaryId: String, secondaryId: String) = viewModelScope.launch {
        repo.mergeHistorySessions(primaryId, secondaryId)
    }

    fun repeatWorkout(session: WorkoutSession) = viewModelScope.launch {
        val now = System.currentTimeMillis()
        val st = _uiState.value.trackerState
        val clonedExs = session.exercises.mapIndexed { idx, ex ->
            ex.copy(
                id = "we_${now}_$idx",
                orderIndex = idx,
                sets = ex.sets.mapIndexed { sIdx, s ->
                    s.copy(
                        id = "ws_${now}_${idx}_$sIdx",
                        setIndex = sIdx,
                        completed = false,
                        completedAtMs = null,
                        linkedForm = null,
                        prBadges = emptyList()
                    )
                }
            )
        }
        repo.saveActiveSession(
            WorkoutSession(
                id = "sess_$now",
                routineId = session.routineId,
                gymPlaceId = st.activePlaceId,
                name = session.name,
                startedAtMs = now,
                bodyweightKg = st.bodyweightKg,
                exercises = clonedExs
            )
        )
        repo.setRestTimer(null)
    }

    fun startRoutine(routine: RoutineTemplate?, deload: Boolean) = viewModelScope.launch {
        val fullUi = _uiState.value
        val st = fullUi.trackerState
        val place = st.activePlace()
        val catalog = st.fullCatalog()
        val catMap = catalog.associateBy { it.id }
        val activeProgWeek = fullUi.programmes.firstOrNull { it.isActive && !it.isPaused }
            ?.let { ProgrammeEngine.resolveCurrentWeek(it) }
        val effectiveDeload = deload || (activeProgWeek?.isDeload == true)
        val now = System.currentTimeMillis()
        val exs = routine?.slots?.mapIndexed { idx, slot ->
            val def = catMap[slot.exerciseId]
            val prevSets = st.history.sortedByDescending { it.startedAtMs }
                .firstNotNullOfOrNull { s -> s.exercises.firstOrNull { it.exerciseId == slot.exerciseId } }
                ?.workingSets().orEmpty()
            val stub = WorkoutExercise(
                id = "we_${now}_$idx",
                exerciseId = slot.exerciseId,
                orderIndex = idx,
                routineSlotIndex = idx,
                supersetGroupId = slot.supersetGroupId,
                isUnilateral = def?.isUnilateral ?: false,
                isPairedDumbbell = def?.isPairedDumbbell ?: false,
                targetSets = slot.targetSets,
                targetRepMin = slot.targetRepMin,
                targetRepMax = slot.targetRepMax,
                targetRir = slot.targetRir,
                restSeconds = slot.restSeconds,
                progressionPolicy = slot.progressionPolicy,
                backupExerciseIds = slot.backupExerciseIds,
                logMode = def?.logMode ?: com.evertrail.gymcoach.tracker.LogMode.REPS,
                unitOverride = def?.unitOverride,
                setScheme = slot.setScheme,
                rpeCap = slot.rpeCap,
                trainingMaxKg = slot.trainingMaxKg
            )
            val rec = if (def != null) {
                FullProgressionEngine.recommendNext(
                    exerciseDef = def,
                    config = stub,
                    history = st.history,
                    place = place,
                    targetDurationSec = slot.targetDurationSec
                )
            } else null
            val baseWeight = rec?.nextWeightKg ?: prevSets.maxOfOrNull { it.weightKg } ?: 0.0
            val effectiveSlot = if (rec?.nextSetTarget != null) slot.copy(targetSets = rec.nextSetTarget) else slot
            val sets = SetSchemeBuilder.buildWorkingSets(
                slot = effectiveSlot,
                baseWeightKg = baseWeight,
                def = def,
                place = place,
                sessionNowMs = now,
                exIdx = idx,
                deload = effectiveDeload,
                programmeWeek = activeProgWeek,
                ghostSets = prevSets,
                recommendedReps = rec?.nextRepTarget
            )
            stub.copy(targetSets = sets.size, sets = sets)
        } ?: emptyList()
        val newSess = WorkoutSession(
            id = "sess_$now",
            routineId = routine?.id,
            gymPlaceId = place.id,
            name = routine?.name ?: if (effectiveDeload) "Deload Session" else "Freestyle Workout",
            startedAtMs = now,
            bodyweightKg = st.bodyweightKg,
            isDeload = effectiveDeload,
            noProg = effectiveDeload,
            exercises = exs
        )
        repo.saveActiveSession(newSess)
        repo.setRestTimer(null)
    }

    fun updateActiveSession(updated: WorkoutSession) = viewModelScope.launch {
        repo.saveActiveSession(updated)
    }

    fun togglePauseWorkout() = viewModelScope.launch {
        val active = _uiState.value.trackerState.activeSession ?: return@launch
        val now = System.currentTimeMillis()
        val updated = if (active.pausedAtMs == null) {
            active.copy(pausedAtMs = now)
        } else {
            val extra = (now - active.pausedAtMs).coerceAtLeast(0L)
            active.copy(pausedAtMs = null, pausedTotalMs = active.pausedTotalMs + extra)
        }
        repo.saveActiveSession(updated)
    }

    fun finishWorkout(
        sleepScore: Int?,
        energyScore: Int?,
        finishAtMsOverride: Long? = null,
        updatedRoutineToSave: RoutineTemplate? = null
    ) = viewModelScope.launch {
        val st = _uiState.value
        val active = st.trackerState.activeSession ?: return@launch
        val finishing = active.copy(
            finishedAtMs = finishAtMsOverride ?: System.currentTimeMillis(),
            sleepScore = sleepScore,
            energyScore = energyScore,
            pausedAtMs = null
        )
        val prevSame = st.trackerState.history.sortedByDescending { it.startedAtMs }
            .firstOrNull { it.routineId != null && it.routineId == finishing.routineId }
        val catalogSnap = st.trackerState.fullCatalog()
        val llmCfg = st.prefs.llmConfig
        val key = st.activeApiKey

        if (updatedRoutineToSave != null) {
            val rIdx = st.trackerState.routines.indexOfFirst { it.id == updatedRoutineToSave.id }.takeIf { it >= 0 } ?: 0
            repo.saveRoutine(updatedRoutineToSave, rIdx)
        }
        repo.finishSession(finishing)
        repo.setRestTimer(null)
        if (st.prefs.trainingSchedule.mode == ScheduleMode.ROTATION_QUEUE && !finishing.isDeload) {
            repo.setTrainingSchedule(ScheduleEngine.advanceRotation(st.prefs.trainingSchedule))
        }

        if (st.prefs.modules.isOn(AppModule.AI_COACH)) {
            _uiState.update { it.copy(lastDebrief = finishing to SessionCoachEngine.offlineDebrief(finishing, catalogSnap)) }
            if (key.isNotBlank()) {
                val ai = SessionCoachEngine.askSessionDebrief(key, llmCfg, finishing, prevSame, catalogSnap)
                _uiState.update { it.copy(lastDebrief = finishing to ai) }
            }
        }
    }

    fun discardWorkout() = viewModelScope.launch {
        repo.saveActiveSession(null)
        repo.setRestTimer(null)
    }

    fun updateRestTimer(timer: ActiveRestTimer?) = viewModelScope.launch {
        repo.setRestTimer(timer)
    }

    fun importSessions(sessions: List<WorkoutSession>) = viewModelScope.launch {
        repo.importHistorySessions(sessions)
    }

    fun updateBodyweight(kg: Double) = viewModelScope.launch {
        repo.updateBodyweight(kg)
    }

    // --- Video Analysis & Persistent Form Records ---
    fun runVideoAnalysis(uri: Uri, onCompleted: (Long) -> Unit) {
        val st = _uiState.value
        val p = st.prefs
        val h = p.heightText.toDoubleOrNull() ?: 178.0
        _uiState.update {
            it.copy(
                lastVideoUri = uri,
                analyzing = true,
                analyzeError = null,
                analyzeProgress = 0.02f,
                analyzeStatus = "Preparing video analysis..."
            )
        }
        viewModelScope.launch {
            try {
                val res = VideoBenchmarkRunner.run(
                    context = app,
                    videoUri = uri,
                    heightCm = h,
                    exercise = st.selectedExercise,
                    backendKind = p.backendKind,
                    accelMode = p.accelMode,
                    maxDimension = p.analysisQuality.maxDimension,
                    overridesJson = p.overridesText.takeIf { it.isNotBlank() },
                    profile = st.bodyProfile,
                    targetMaxFps = p.analysisQuality.maxFps,
                    trainingStyle = p.trainingStyle,
                    onProgress = { msg, prog ->
                        _uiState.update { it.copy(analyzeStatus = msg, analyzeProgress = prog) }
                    }
                )
                val id = recordOutputInternal(res, sourceLabel = "Video")
                onCompleted(id)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(analyzeError = "${t.javaClass.simpleName}: ${t.message ?: "Unexpected error"}")
                }
            } finally {
                _uiState.update { it.copy(analyzing = false) }
            }
        }
    }

    fun rerunLastVideo(onCompleted: (Long) -> Unit) {
        val uri = _uiState.value.lastVideoUri ?: return
        runVideoAnalysis(uri, onCompleted)
    }

    fun recordLiveOutput(out: WorkoutRunOutput, onCompleted: (Long) -> Unit) {
        viewModelScope.launch {
            val id = recordOutputInternal(out, sourceLabel = "Live")
            onCompleted(id)
        }
    }

    private suspend fun recordOutputInternal(out: WorkoutRunOutput, sourceLabel: String): Long {
        val id = repo.nextFormAnalysisId()
        val st = _uiState.value
        val record = AnalyzedSetRecord(id = id, output = out, sourceLabel = sourceLabel)

        // Cache keyframe bitmaps in memory (max 5 sets) so skeleton scrubbing works without bloating SQLite.
        if (out.snapshots.isNotEmpty()) {
            snapshotCache[id] = out.snapshots
            while (snapshotCache.size > 5) {
                val oldestKey = snapshotCache.keys.firstOrNull() ?: break
                snapshotCache.remove(oldestKey)
            }
        }
        repo.saveFormAnalysis(record, st.prefs.trainingStyle, st.prefs.analysisQuality)

        _uiState.update { cur ->
            val updatedBench = listOf(
                HistoryRow(
                    bench = out.benchmark,
                    exercise = out.result.exercise,
                    angleMode = out.result.angleMode,
                    reps = out.result.reps.size,
                    score = out.result.summary.score
                )
            ) + cur.benchmarkHistory
            cur.copy(benchmarkHistory = updatedBench)
        }

        // Auto-link analyzed set into active workout row if launched from TrainScreen.
        val target = pendingFormTarget
        val activeSess = _uiState.value.trackerState.activeSession
        if (target != null && activeSess != null) {
            val (wExId, setIdx) = target
            val velLoss = out.result.summary.velocityLossPct
            val estRir = velLoss?.let { VelocityRirEstimator.estimateRir(it, st.prefs.trainingStyle) }
            val linked = LinkedFormMetrics(
                recordId = id,
                setScore = out.result.summary.score,
                repCount = out.result.reps.size,
                velocityLossPct = velLoss,
                scoreTrendDelta = out.result.summary.scoreTrendDelta,
                estimatedRir = estRir,
                topFix = out.result.summary.fixFirst,
                trainingStyle = st.prefs.trainingStyle.name,
                angleMode = out.result.angleMode
            )
            val exIdx = activeSess.exercises.indexOfFirst { it.id == wExId }
            if (exIdx >= 0) {
                val ex = activeSess.exercises[exIdx]
                if (setIdx in ex.sets.indices) {
                    val s = ex.sets[setIdx]
                    val updatedSet = s.copy(
                        reps = if (s.reps == 0) out.result.reps.size else s.reps,
                        rir = s.rir ?: estRir,
                        rpe = s.rpe ?: estRir?.let { 10.0 - it },
                        linkedForm = linked,
                        completed = true,
                        completedAtMs = System.currentTimeMillis()
                    )
                    val prs = PrDetector.detectPrs(
                        ex.exerciseId, updatedSet, ex.isUnilateral, ex.isPairedDumbbell,
                        _uiState.value.trackerState.history, ex.sets
                    )
                    val sets = ex.sets.toMutableList()
                    sets[setIdx] = updatedSet.copy(prBadges = prs)
                    val exs = activeSess.exercises.toMutableList()
                    exs[exIdx] = ex.copy(sets = sets)
                    repo.saveActiveSession(activeSess.copy(exercises = exs))
                    if (!s.setType.isWarmup) {
                        val defName = ExerciseCatalog.findById(ex.exerciseId, _uiState.value.trackerState.customExercises)?.name ?: ex.exerciseId
                        repo.setRestTimer(
                            ActiveRestTimer(
                                endsAtEpochMs = System.currentTimeMillis() + ex.restSeconds * 1000L,
                                totalSeconds = ex.restSeconds,
                                exerciseName = defName
                            )
                        )
                    }
                }
            }
            pendingFormTarget = null
        }
        return id
    }

    fun askSetCoach(recordId: Long) {
        val st = _uiState.value
        val rec = st.recentSets.firstOrNull { it.id == recordId } ?: return
        if (st.llmLoading || st.activeApiKey.isBlank()) return
        _uiState.update { it.copy(llmLoading = true) }
        viewModelScope.launch {
            try {
                val resp = LlmCoachClient.askDeepSeek(
                    apiKey = st.activeApiKey,
                    workoutJsonString = rec.output.jsonString,
                    model = st.prefs.llmConfig.model,
                    baseUrl = st.prefs.llmConfig.baseUrl
                )
                repo.updateFormCoachResponse(recordId, resp)
            } finally {
                _uiState.update { it.copy(llmLoading = false) }
            }
        }
    }

    fun setAnalyzeError(message: String?) = _uiState.update { it.copy(analyzeError = message) }

    // --- Body Scan ---
    fun setHeightText(text: String) = viewModelScope.launch { repo.setHeightText(text) }
    fun setSplitScanMode(enabled: Boolean) = _uiState.update { it.copy(splitScanMode = enabled) }
    fun setScanFullUri(uri: Uri?) = _uiState.update { it.copy(scanFullUri = uri, scanStatus = "Full-body scan clip selected.") }
    fun setScanUpperUri(uri: Uri?) = _uiState.update { it.copy(scanUpperUri = uri, scanStatus = "Upper-body clip selected.") }
    fun setScanLowerUri(uri: Uri?) = _uiState.update { it.copy(scanLowerUri = uri, scanStatus = "Lower-body clip selected.") }
    fun setScanStatus(msg: String) = _uiState.update { it.copy(scanStatus = msg) }

    fun saveBodyProfile(profile: BodyProfile, status: String = "Live body scan saved!") {
        viewModelScope.launch {
            repo.saveBodyProfile(profile)
            _uiState.update { it.copy(scanStatus = status) }
        }
    }

    fun clearBodyProfile() = viewModelScope.launch {
        repo.clearBodyProfile()
        _uiState.update { it.copy(scanStatus = "Body profile cleared.") }
    }

    fun runScanFromClips() {
        val st = _uiState.value
        val p = st.prefs
        val h = p.heightText.toDoubleOrNull() ?: 178.0
        _uiState.update { it.copy(scanRunning = true, scanStatus = "Starting body scan...") }
        viewModelScope.launch {
            try {
                val prof = if (!st.splitScanMode) {
                    val tr = VideoBenchmarkRunner.extractTrackOnly(app, st.scanFullUri!!, p.backendKind, p.accelMode) { msg, _ ->
                        _uiState.update { it.copy(scanStatus = msg) }
                    }
                    BodyScanProcessor.scanFromFullClip(tr, h)
                } else {
                    val uTr = VideoBenchmarkRunner.extractTrackOnly(app, st.scanUpperUri!!, p.backendKind, p.accelMode) { msg, _ ->
                        _uiState.update { it.copy(scanStatus = "Upper: $msg") }
                    }
                    val lTr = VideoBenchmarkRunner.extractTrackOnly(app, st.scanLowerUri!!, p.backendKind, p.accelMode) { msg, _ ->
                        _uiState.update { it.copy(scanStatus = "Lower: $msg") }
                    }
                    BodyScanProcessor.scanFromSplitClips(uTr, lTr, h)
                }
                repo.saveBodyProfile(prof)
                _uiState.update { it.copy(scanStatus = "Body scan saved!") }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update { it.copy(scanStatus = "Scan failed: ${t.javaClass.simpleName}: ${t.message}") }
            } finally {
                _uiState.update { it.copy(scanRunning = false) }
            }
        }
    }

    // --- Settings, Modules, Units & Encrypted Keys ---
    fun setApiKey(key: String) {
        val provider = _uiState.value.prefs.llmConfig.providerName
        keyStore.setApiKey(provider, key)
        _uiState.update { it.copy(activeApiKey = key.trim()) }
    }

    fun setLlmConfig(cfg: LlmProviderConfig) = viewModelScope.launch {
        repo.setLlmConfig(cfg)
    }

    fun setModules(cfg: ModuleConfig) = viewModelScope.launch { repo.setModules(cfg) }
    fun applyModulePreset(preset: ModulePreset) = setModules(ModuleConfig.fromPreset(preset))
    fun toggleModule(module: AppModule, enabled: Boolean) = setModules(_uiState.value.prefs.modules.withToggle(module, enabled))
    fun setWeightUnit(unit: WeightUnit) = viewModelScope.launch { repo.setWeightUnit(unit) }
    fun setLengthUnit(unit: LengthUnit) = viewModelScope.launch { repo.setLengthUnit(unit) }
    fun setThemeMode(mode: AppThemeMode) = viewModelScope.launch { repo.setThemeMode(mode) }
    fun setRestAlarmMode(mode: RestAlarmMode) = viewModelScope.launch { repo.setRestAlarmMode(mode) }
    fun setMediaConfig(cfg: CloudflareMediaConfig) = viewModelScope.launch { repo.setMediaConfig(cfg) }
    fun replaceRemoteCatalog(exercises: List<ExerciseDef>, ts: Long) = viewModelScope.launch { repo.replaceRemoteCatalog(exercises, ts) }
    fun setBackendKind(kind: BackendKind) = viewModelScope.launch { repo.setBackendKind(kind) }
    fun setAccelMode(mode: AccelMode) = viewModelScope.launch {
        if (mode == AccelMode.GPU) MediaPipePoseBackend.resetGpuGuard(app)
        repo.setAccelMode(mode)
    }
    fun setTrainingStyle(style: TrainingStyle) = viewModelScope.launch { repo.setTrainingStyle(style) }
    fun setAnalysisQuality(quality: AnalysisQuality) = viewModelScope.launch { repo.setAnalysisQuality(quality) }
    fun setOverridesText(text: String) = viewModelScope.launch { repo.setOverridesText(text) }
    fun clearBenchmarks() = _uiState.update { it.copy(benchmarkHistory = emptyList()) }
}
