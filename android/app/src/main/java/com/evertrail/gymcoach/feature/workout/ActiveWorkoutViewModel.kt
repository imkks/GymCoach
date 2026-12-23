package com.evertrail.gymcoach.feature.workout

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.evertrail.gymcoach.data.ExerciseEntity
import com.evertrail.gymcoach.data.ExerciseRepository
import com.evertrail.gymcoach.data.RoutineEntity
import com.evertrail.gymcoach.data.RoutineRepository
import com.evertrail.gymcoach.data.SetEntryEntity
import com.evertrail.gymcoach.data.SettingsRepository
import com.evertrail.gymcoach.data.UnitSystem
import com.evertrail.gymcoach.data.WorkoutEntity
import com.evertrail.gymcoach.data.WorkoutExerciseEntity
import com.evertrail.gymcoach.data.WorkoutRepository
import com.evertrail.gymcoach.domain.LoggingMath
import com.evertrail.gymcoach.domain.NextTarget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One exercise slot in the active workout, with its sets and history. */
data class ActiveExerciseUi(
    val workoutExercise: WorkoutExerciseEntity,
    /** Null only if the catalog/custom row has vanished underneath us. */
    val exercise: ExerciseEntity?,
    val sets: List<SetEntryEntity> = emptyList(),
    /** Completed sets from the most recent earlier workout with this exercise. */
    val previousSets: List<SetEntryEntity> = emptyList()
) {
    val displayName: String get() = exercise?.name ?: "Exercise"
}

/** In-app rest countdown. [running] is false when idle, skipped, or done. */
data class RestTimerState(
    val remainingSec: Int = 0,
    val totalSec: Int = 0,
    val running: Boolean = false,
    val exerciseName: String = ""
)

/** Post-finish summary, shown until [ActiveWorkoutViewModel.dismissSummary]. */
data class WorkoutSummaryUi(
    val workoutName: String,
    val durationSec: Long,
    val volumeKg: Double,
    /** Completed sets in the finished workout. */
    val totalSets: Int,
    val exerciseCount: Int,
    val prs: List<LoggingMath.PrAchievement> = emptyList()
)

data class ActiveWorkoutUiState(
    val isLoading: Boolean = true,
    /** Null when no workout is in progress (start options are shown). */
    val workout: WorkoutEntity? = null,
    val exercises: List<ActiveExerciseUi> = emptyList(),
    val elapsedSec: Long = 0,
    val rest: RestTimerState = RestTimerState(),
    val summary: WorkoutSummaryUi? = null,
    /** Routines (incl. seeded templates) offered on the start screen. */
    val routines: List<RoutineEntity> = emptyList(),
    val routineExerciseCounts: Map<String, Int> = emptyMap(),
    /** True while a start/finish/discard write is in flight. */
    val isBusy: Boolean = false,
    /** Display/entry units from settings; storage stays kg. */
    val units: UnitSystem = UnitSystem.KG,
    /** Most recently deleted set, while its undo affordance is up. */
    val lastDeletedSet: SetEntryEntity? = null
)

/**
 * Active workout logging (Batch 2). Room is the source of truth: the
 * in-progress workout is observed from [WorkoutRepository.activeWorkout],
 * so it is restored after process death, and every set edit is persisted
 * immediately through the repository. This ViewModel only adds derived
 * state on top: exercise/previous-set resolution, the elapsed ticker,
 * the in-app rest timer, and the finish summary (volume + PRs vs. the
 * history from before this workout).
 */
class ActiveWorkoutViewModel(
    application: Application,
    private val workoutRepository: WorkoutRepository,
    private val routineRepository: RoutineRepository,
    private val exerciseRepository: ExerciseRepository,
    private val settingsRepository: SettingsRepository
) : AndroidViewModel(application) {

    private val _state = MutableStateFlow(ActiveWorkoutUiState())
    val state: StateFlow<ActiveWorkoutUiState> = _state.asStateFlow()

    // Latest raw inputs; publish() derives ActiveExerciseUi from these,
    // mirroring LibraryViewModel's publish pattern.
    private var exerciseById: Map<String, ExerciseEntity> = emptyMap()
    private var workoutExercises: List<WorkoutExerciseEntity> = emptyList()
    private var setsByWorkoutExerciseId: Map<String, List<SetEntryEntity>> = emptyMap()
    private var previousByWorkoutExerciseId: Map<String, List<SetEntryEntity>> = emptyMap()

    private var workoutJob: Job? = null
    private var observedWorkoutId: String? = null
    private var restJob: Job? = null
    private var restEndsAtMs: Long = 0L
    private var undoJob: Job? = null

    init {
        viewModelScope.launch {
            settingsRepository.settings.collect { settings ->
                if (settings.units != _state.value.units) {
                    _state.update { it.copy(units = settings.units) }
                }
            }
        }
        restoreRest()
        viewModelScope.launch {
            try {
                exerciseRepository.ensureSeeded()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Observe whatever is stored rather than blocking the screen.
            }
            exerciseRepository.exercises.collect { exercises ->
                exerciseById = exercises.associateBy { it.id }
                publish()
            }
        }
        viewModelScope.launch {
            try {
                // Catalog first: template rows FK-reference catalog exercises,
                // so seeding templates before the catalog can fail on fresh install.
                exerciseRepository.ensureSeeded()
                routineRepository.ensureTemplatesSeeded()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Templates are a nicety; user routines still load below.
            }
            routineRepository.routines.collect { routines ->
                _state.update { it.copy(routines = routines) }
                observeRoutineCounts(routines)
            }
        }
        viewModelScope.launch {
            workoutRepository.activeWorkout.collect { workout ->
                onActiveWorkoutChanged(workout)
            }
        }
        viewModelScope.launch {
            while (true) {
                val workout = _state.value.workout
                if (workout != null) {
                    val elapsed = ((System.currentTimeMillis() - workout.startedAt) / 1000L)
                        .coerceAtLeast(0L)
                    if (elapsed != _state.value.elapsedSec) {
                        _state.update { it.copy(elapsedSec = elapsed) }
                    }
                }
                delay(500L)
            }
        }
    }

    // ---- Start / finish / discard ----

    fun startEmpty() {
        if (_state.value.workout != null || _state.value.isBusy) return
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true, summary = null) }
            try {
                workoutRepository.startWorkout("Workout", null)
            } finally {
                _state.update { it.copy(isBusy = false) }
            }
        }
    }

    fun startFromRoutine(
        routine: RoutineEntity,
        targets: Map<String, NextTarget> = emptyMap()
    ) {
        if (_state.value.workout != null || _state.value.isBusy) return
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true, summary = null) }
            try {
                val routineExercises = try {
                    routineRepository.observeRoutineExercises(routine.id).first()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    emptyList()
                }
                // Copies exercises (with superset groups) and pre-creates
                // targetSets empty sets per exercise.
                workoutRepository.startFromRoutine(routine, routineExercises, targets)
            } finally {
                _state.update { it.copy(isBusy = false) }
            }
        }
    }

    /**
     * Computes the summary (PRs are judged against completed history
     * from before this workout), then finishes the workout. The summary
     * stays in state until [dismissSummary]; the active workout itself
     * clears via the repository flow.
     */
    fun finish() {
        val workout = _state.value.workout ?: return
        if (_state.value.isBusy) return
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true) }
            try {
                val exercises = _state.value.exercises
                val currentWeIds = exercises.map { it.workoutExercise.id }.toSet()
                val completedThisWorkout =
                    workoutRepository.completedSetsForWorkout(workout.id)
                val prs = mutableListOf<LoggingMath.PrAchievement>()
                exercises.forEach { active ->
                    val workoutSets = active.sets.filter { it.completedAt != null }
                    if (workoutSets.isEmpty()) return@forEach
                    val historyBefore = workoutRepository
                        .completedSetsForExercise(active.workoutExercise.exerciseId)
                        .filter { it.workoutExerciseId !in currentWeIds }
                    prs += LoggingMath.newPrs(
                        historyBefore,
                        workoutSets,
                        active.displayName
                    )
                }
                val summary = WorkoutSummaryUi(
                    workoutName = workout.name.ifBlank { "Workout" },
                    durationSec = ((System.currentTimeMillis() - workout.startedAt) / 1000L)
                        .coerceAtLeast(0L),
                    volumeKg = LoggingMath.workoutVolumeKg(completedThisWorkout),
                    totalSets = completedThisWorkout.size,
                    exerciseCount = exercises.size,
                    prs = prs
                )
                stopRest()
                workoutRepository.finishWorkout(workout.id)
                _state.update { it.copy(summary = summary) }
            } finally {
                _state.update { it.copy(isBusy = false) }
            }
        }
    }

    fun discard() {
        val workout = _state.value.workout ?: return
        if (_state.value.isBusy) return
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true) }
            try {
                stopRest()
                workoutRepository.discardWorkout(workout.id)
            } finally {
                _state.update { it.copy(isBusy = false) }
            }
        }
    }

    fun dismissSummary() {
        _state.update { it.copy(summary = null) }
    }

    // ---- Exercises & sets (persisted immediately) ----

    fun addExercise(exerciseId: String) {
        val workout = _state.value.workout ?: return
        viewModelScope.launch {
            // Repository pre-creates one empty working set.
            workoutRepository.addExercise(workout.id, exerciseId, null)
        }
    }

    fun removeExercise(workoutExerciseId: String) {
        viewModelScope.launch {
            workoutRepository.removeWorkoutExercise(workoutExerciseId)
        }
    }

    fun addSet(workoutExerciseId: String) {
        viewModelScope.launch { workoutRepository.addSet(workoutExerciseId) }
    }

    /**
     * Deletes a set but keeps it restorable for a few seconds — set
     * delete has no confirmation (speed), so undo is the safety net.
     */
    fun deleteSet(set: SetEntryEntity) {
        val current = currentSet(set)
        viewModelScope.launch { workoutRepository.deleteSet(current.id) }
        _state.update { it.copy(lastDeletedSet = current) }
        undoJob?.cancel()
        undoJob = viewModelScope.launch {
            delay(UNDO_WINDOW_MS)
            _state.update { state ->
                if (state.lastDeletedSet?.id == current.id) {
                    state.copy(lastDeletedSet = null)
                } else {
                    state
                }
            }
        }
    }

    fun undoDeleteSet() {
        val deleted = _state.value.lastDeletedSet ?: return
        undoJob?.cancel()
        _state.update { it.copy(lastDeletedSet = null) }
        viewModelScope.launch { workoutRepository.restoreSet(deleted) }
    }

    fun dismissDeletedSet() {
        undoJob?.cancel()
        _state.update { it.copy(lastDeletedSet = null) }
    }

    fun updateWeight(set: SetEntryEntity, weightKg: Double?) {
        persist(
            currentSet(set).copy(
                weightKg = SetLoggingGuard.sanitizeWeightKg(weightKg)
            )
        )
    }

    fun updateReps(set: SetEntryEntity, reps: Int?) {
        persist(currentSet(set).copy(reps = SetLoggingGuard.sanitizeReps(reps)))
    }

    fun updateRpe(set: SetEntryEntity, rpe: Double?) {
        persist(currentSet(set).copy(rpe = SetLoggingGuard.sanitizeRpe(rpe)))
    }

    fun updateRir(set: SetEntryEntity, rir: Int?) {
        persist(currentSet(set).copy(rir = rir))
    }

    /** Cycles warmup -> working -> drop -> failure -> warmup. */
    fun cycleSetType(set: SetEntryEntity) {
        val current = currentSet(set)
        val next = when (current.setType) {
            SET_TYPE_WARMUP -> SET_TYPE_WORKING
            SET_TYPE_WORKING -> SET_TYPE_DROP
            SET_TYPE_DROP -> SET_TYPE_FAILURE
            else -> SET_TYPE_WARMUP
        }
        persist(current.copy(setType = next))
    }

    /**
     * Latest known version of [set] from state. Edits merge one field
     * onto this instead of the caller's possibly-stale copy, so rapid
     * edits to different fields of the same set don't clobber each other
     * while Room emissions catch up.
     */
    private fun currentSet(set: SetEntryEntity): SetEntryEntity =
        _state.value.exercises
            .firstOrNull { it.workoutExercise.id == set.workoutExerciseId }
            ?.sets?.firstOrNull { it.id == set.id }
            ?: set

    /**
     * Marks a set done/undone. Completing fills blank weight/reps from
     * the previous performance's same-index set (the ghost values shown
     * as placeholders), then starts the rest timer from the exercise's
     * default rest — except between superset partners, where the lifter
     * moves straight to the next exercise.
     */
    fun toggleComplete(set: SetEntryEntity) {
        val current = currentSet(set)
        val completing = current.completedAt == null
        val active = _state.value.exercises
            .firstOrNull { it.workoutExercise.id == set.workoutExerciseId }
        val toPersist = if (completing && active != null) {
            val index = active.sets.indexOfFirst { it.id == current.id }
            val ghost = active.previousSets.getOrNull(index)
            val (weightKg, reps) = SetLoggingGuard.fillBlanksFromGhost(
                current.weightKg, current.reps, ghost?.weightKg, ghost?.reps
            )
            current.copy(weightKg = weightKg, reps = reps)
        } else {
            current
        }
        viewModelScope.launch {
            workoutRepository.setCompleted(toPersist, completing)
        }
        if (completing) {
            val groupId = active?.workoutExercise?.supersetGroupId
            val groupMembers = groupId?.let { id ->
                _state.value.exercises
                    .filter { it.workoutExercise.supersetGroupId == id }
                    .map { it.workoutExercise.id }
            }
            val restSec = active?.exercise?.defaultRestSec ?: DEFAULT_REST_SEC
            if (restSec > 0 && SetLoggingGuard.shouldStartRest(
                    set.workoutExerciseId, groupMembers
                )
            ) {
                startRest(restSec, active?.displayName ?: "")
            }
        }
    }

    private fun persist(set: SetEntryEntity) {
        viewModelScope.launch {
            workoutRepository.updateSet(
                set.copy(updatedAt = System.currentTimeMillis())
            )
        }
    }

    // ---- Rest timer ----

    fun adjustRest(deltaSec: Int) {
        if (!_state.value.rest.running) return
        restEndsAtMs += deltaSec * 1000L
        val remaining = remainingRestSec()
        if (remaining <= 0) {
            finishRest(alert = false)
        } else {
            _state.update { state ->
                state.copy(
                    rest = state.rest.copy(
                        remainingSec = remaining,
                        totalSec = (state.rest.totalSec + deltaSec)
                            .coerceAtLeast(remaining)
                    )
                )
            }
            persistRest()
        }
    }

    fun skipRest() {
        stopRest()
    }

    private fun startRest(durationSec: Int, exerciseName: String) {
        cancelRestNotification()
        restEndsAtMs = System.currentTimeMillis() + durationSec * 1000L
        _state.update {
            it.copy(
                rest = RestTimerState(
                    remainingSec = durationSec,
                    totalSec = durationSec,
                    running = true,
                    exerciseName = exerciseName
                )
            )
        }
        persistRest()
        runRestCountdown()
    }

    private fun runRestCountdown() {
        restJob?.cancel()
        restJob = viewModelScope.launch {
            while (true) {
                delay(250L)
                val remaining = remainingRestSec()
                if (remaining <= 0) {
                    finishRest(alert = true)
                    break
                }
                if (remaining != _state.value.rest.remainingSec) {
                    _state.update {
                        it.copy(rest = it.rest.copy(remainingSec = remaining))
                    }
                }
            }
        }
    }

    /**
     * Rest survives process death: the end time is persisted when the
     * timer starts/adjusts and restored here. A timer that expired
     * while the process was dead is dropped silently (no stale buzz);
     * if no workout turns out to be active, [onActiveWorkoutChanged]
     * clears the restored timer via [stopRest].
     */
    private fun restoreRest() {
        val prefs = restPrefs()
        val endsAt = prefs.getLong(KEY_REST_ENDS_AT, 0L)
        val remaining = SetLoggingGuard.remainingRestSec(
            endsAt, System.currentTimeMillis()
        )
        if (endsAt <= 0L || remaining <= 0) {
            if (endsAt > 0L) clearPersistedRest()
            return
        }
        restEndsAtMs = endsAt
        _state.update {
            it.copy(
                rest = RestTimerState(
                    remainingSec = remaining,
                    totalSec = prefs.getInt(KEY_REST_TOTAL_SEC, remaining)
                        .coerceAtLeast(remaining),
                    running = true,
                    exerciseName = prefs.getString(KEY_REST_EXERCISE, "") ?: ""
                )
            )
        }
        runRestCountdown()
    }

    private fun persistRest() {
        restPrefs().edit()
            .putLong(KEY_REST_ENDS_AT, restEndsAtMs)
            .putInt(KEY_REST_TOTAL_SEC, _state.value.rest.totalSec)
            .putString(KEY_REST_EXERCISE, _state.value.rest.exerciseName)
            .apply()
    }

    private fun clearPersistedRest() {
        restPrefs().edit().clear().apply()
    }

    private fun restPrefs() = getApplication<Application>()
        .getSharedPreferences(REST_PREFS, Context.MODE_PRIVATE)

    private fun remainingRestSec(): Int = SetLoggingGuard.remainingRestSec(
        restEndsAtMs, System.currentTimeMillis()
    )

    private fun finishRest(alert: Boolean) {
        val exerciseName = _state.value.rest.exerciseName
        restJob?.cancel()
        restJob = null
        clearPersistedRest()
        _state.update { it.copy(rest = RestTimerState()) }
        if (alert) {
            vibrate()
            notifyRestOver(exerciseName)
        }
    }

    private fun stopRest() {
        restJob?.cancel()
        restJob = null
        clearPersistedRest()
        if (_state.value.rest.running) {
            _state.update { it.copy(rest = RestTimerState()) }
        }
    }

    /**
     * "Rest over" notification so the timer is heard with the phone in a
     * pocket / another app in front. Best-effort: silently skipped when
     * notifications are off or the runtime permission was not granted.
     */
    private fun notifyRestOver(exerciseName: String) {
        try {
            val context = getApplication<Application>()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    context, Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
            val manager = NotificationManagerCompat.from(context)
            if (!manager.areNotificationsEnabled()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    REST_CHANNEL_ID,
                    "Rest timer",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Alerts when a rest period ends"
                }
                context.getSystemService(NotificationManager::class.java)
                    ?.createNotificationChannel(channel)
            }
            val notification = NotificationCompat.Builder(context, REST_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("Rest over")
                .setContentText(
                    if (exerciseName.isBlank()) {
                        "Time for your next set"
                    } else {
                        "Next set: $exerciseName"
                    }
                )
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .build()
            manager.notify(REST_NOTIFICATION_ID, notification)
        } catch (_: Exception) {
            // Best-effort only; vibration + timer UI already signalled.
        }
    }

    private fun cancelRestNotification() {
        try {
            NotificationManagerCompat.from(getApplication<Application>())
                .cancel(REST_NOTIFICATION_ID)
        } catch (_: Exception) {
            // Nothing to cancel.
        }
    }

    private fun vibrate() {
        try {
            val context = getApplication<Application>()
            val vibrator: Vibrator? =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val manager = context.getSystemService(
                        Context.VIBRATOR_MANAGER_SERVICE
                    ) as? VibratorManager
                    manager?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                }
            vibrator?.vibrate(
                VibrationEffect.createOneShot(400L, VibrationEffect.DEFAULT_AMPLITUDE)
            )
        } catch (_: Exception) {
            // Best-effort only (e.g. missing VIBRATE permission); the
            // timer UI already shows rest is over.
        }
    }

    // ---- Observation plumbing ----

    private fun onActiveWorkoutChanged(workout: WorkoutEntity?) {
        if (workout?.id == observedWorkoutId) {
            // Same workout, refreshed row (e.g. rename): just republish.
            _state.update { it.copy(workout = workout, isLoading = false) }
            return
        }
        observedWorkoutId = workout?.id
        workoutJob?.cancel()
        workoutExercises = emptyList()
        setsByWorkoutExerciseId = emptyMap()
        previousByWorkoutExerciseId = emptyMap()
        if (workout == null) {
            stopRest()
            _state.update {
                it.copy(workout = null, exercises = emptyList(), elapsedSec = 0L, isLoading = false)
            }
            return
        }
        _state.update {
            it.copy(
                workout = workout,
                exercises = emptyList(),
                elapsedSec = ((System.currentTimeMillis() - workout.startedAt) / 1000L)
                    .coerceAtLeast(0L),
                isLoading = false
            )
        }
        workoutJob = viewModelScope.launch {
            workoutRepository.observeWorkoutExercises(workout.id).collect { wes ->
                workoutExercises = wes.sortedBy { it.orderIndex }
                fetchPreviousSets(workout.id, workoutExercises)
                publish()
                observeSetsFor(workoutExercises)
            }
        }
    }

    private var setsJob: Job? = null

    private fun observeSetsFor(wes: List<WorkoutExerciseEntity>) {
        setsJob?.cancel()
        if (wes.isEmpty()) {
            setsByWorkoutExerciseId = emptyMap()
            publish()
            return
        }
        setsJob = viewModelScope.launch {
            combine(wes.map { we -> workoutRepository.observeSets(we.id) }) { arrays ->
                wes.mapIndexed { index, we ->
                    we.id to arrays[index].sortedBy { it.orderIndex }
                }.toMap()
            }.collect { setsByWe ->
                setsByWorkoutExerciseId = setsByWe
                publish()
            }
        }
    }

    private fun fetchPreviousSets(
        workoutId: String,
        wes: List<WorkoutExerciseEntity>
    ) {
        wes.filter { it.id !in previousByWorkoutExerciseId }.forEach { we ->
            // Placeholder prevents duplicate fetches on re-emission.
            previousByWorkoutExerciseId =
                previousByWorkoutExerciseId + (we.id to emptyList())
            viewModelScope.launch {
                val previous = try {
                    workoutRepository.previousSets(we.exerciseId, workoutId)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    emptyList()
                }
                if (observedWorkoutId == workoutId) {
                    previousByWorkoutExerciseId =
                        previousByWorkoutExerciseId + (we.id to previous)
                    publish()
                }
            }
        }
    }

    private var routineCountsJob: Job? = null

    private fun observeRoutineCounts(routines: List<RoutineEntity>) {
        routineCountsJob?.cancel()
        if (routines.isEmpty()) {
            _state.update { it.copy(routineExerciseCounts = emptyMap()) }
            return
        }
        routineCountsJob = viewModelScope.launch {
            combine(
                routines.map { routine ->
                    routineRepository.observeRoutineExercises(routine.id)
                }
            ) { arrays ->
                routines.mapIndexed { index, routine ->
                    routine.id to arrays[index].size
                }.toMap()
            }.collect { counts ->
                _state.update { it.copy(routineExerciseCounts = counts) }
            }
        }
    }

    private fun publish() {
        val exercises = workoutExercises.map { we ->
            ActiveExerciseUi(
                workoutExercise = we,
                exercise = exerciseById[we.exerciseId],
                sets = setsByWorkoutExerciseId[we.id] ?: emptyList(),
                previousSets = previousByWorkoutExerciseId[we.id] ?: emptyList()
            )
        }
        _state.update { it.copy(exercises = exercises) }
    }

    companion object {
        const val SET_TYPE_WARMUP = "warmup"
        const val SET_TYPE_WORKING = "working"
        const val SET_TYPE_DROP = "drop"
        const val SET_TYPE_FAILURE = "failure"
        private const val DEFAULT_REST_SEC = 90
        private const val UNDO_WINDOW_MS = 6_000L
        private const val REST_PREFS = "rest_timer"
        private const val KEY_REST_ENDS_AT = "ends_at_ms"
        private const val KEY_REST_TOTAL_SEC = "total_sec"
        private const val KEY_REST_EXERCISE = "exercise_name"
        private const val REST_CHANNEL_ID = "rest_timer"
        private const val REST_NOTIFICATION_ID = 4201

        fun factory(context: Context): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    require(modelClass.isAssignableFrom(ActiveWorkoutViewModel::class.java)) {
                        "Unknown ViewModel class: ${modelClass.name}"
                    }
                    val appContext = context.applicationContext
                    return ActiveWorkoutViewModel(
                        application = appContext as Application,
                        workoutRepository = WorkoutRepository.create(appContext),
                        routineRepository = RoutineRepository.create(appContext),
                        exerciseRepository = ExerciseRepository.create(appContext),
                        settingsRepository = SettingsRepository(appContext)
                    ) as T
                }
            }
    }
}
