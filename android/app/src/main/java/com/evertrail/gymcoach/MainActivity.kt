package com.evertrail.gymcoach

import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.evertrail.gymcoach.capture.LiveBodyScanScreen
import com.evertrail.gymcoach.capture.LiveCaptureScreen
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import com.evertrail.gymcoach.llm.LlmCoachClient
import com.evertrail.gymcoach.llm.SessionCoachEngine
import com.evertrail.gymcoach.llm.SessionDebriefResult
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.window.Dialog
import com.evertrail.gymcoach.pose.AccelMode
import com.evertrail.gymcoach.pose.BackendKind
import com.evertrail.gymcoach.pose.MediaPipePoseBackend
import com.evertrail.gymcoach.profile.BodyProfile
import com.evertrail.gymcoach.profile.BodyProfileStore
import com.evertrail.gymcoach.profile.BodyScanProcessor
import com.evertrail.gymcoach.reference.CustomExerciseScreen
import com.evertrail.gymcoach.tracker.*
import com.evertrail.gymcoach.trainer.AnalysisQuality
import com.evertrail.gymcoach.trainer.Exercises
import com.evertrail.gymcoach.trainer.TrainingStyle
import com.evertrail.gymcoach.ui.components.ActiveWorkoutDock
import com.evertrail.gymcoach.ui.components.AppTab
import com.evertrail.gymcoach.ui.components.GymBottomNavBar
import com.evertrail.gymcoach.ui.models.AnalyzedSetRecord
import com.evertrail.gymcoach.ui.models.HistoryRow
import com.evertrail.gymcoach.ui.screens.BodyScanScreen
import com.evertrail.gymcoach.ui.screens.CoachHomeScreen
import com.evertrail.gymcoach.ui.screens.ProfileEngineLabScreen
import com.evertrail.gymcoach.ui.screens.ProgressScreen
import com.evertrail.gymcoach.ui.screens.SetAnalysisScreen
import com.evertrail.gymcoach.ui.screens.TrainScreen
import kotlinx.coroutines.delay
import com.evertrail.gymcoach.ui.theme.GymCoachTheme
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMotion
import com.evertrail.gymcoach.video.VideoBenchmarkRunner
import com.evertrail.gymcoach.video.WorkoutRunOutput
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class AppRoute {
    HOME,
    TRAIN,
    LIVE,
    PROGRESS,
    CUSTOM,
    PROFILE,
    SET_ANALYSIS,
    BODY_SCAN,
    LIVE_BODY_SCAN
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        setContent {
            GymCoachTheme {
                GymCoachApp()
            }
        }
    }
}

@Composable
fun GymCoachApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val hasEnvKey = remember { BuildConfig.DEEPSEEK_API_KEY.isNotBlank() }
    var deepseekKey by remember { mutableStateOf(BuildConfig.DEEPSEEK_API_KEY) }

    // Navigation state
    var selectedTab by remember { mutableStateOf(AppTab.HOME) }
    var activeAnalysisId by remember { mutableStateOf<Long?>(null) }
    var showBodyScan by remember { mutableStateOf(false) }
    var showLiveBodyScan by remember { mutableStateOf(false) }
    var showCustomStudio by remember { mutableStateOf(false) }
    var openPlanBridgeSignal by remember { mutableIntStateOf(0) }

    // Tracker state (persisted atomically via WorkoutStore)
    var trackerState by remember { mutableStateOf(TrackerState()) }
    var pendingFormTarget by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var dockTickMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var lastDebrief by remember { mutableStateOf<Pair<WorkoutSession, SessionDebriefResult>?>(null) }

    fun updateTracker(transform: (TrackerState) -> TrackerState) {
        val next = transform(trackerState)
        trackerState = next
        WorkoutStore.save(context, next)
    }

    LaunchedEffect(Unit) {
        RestTimerBus.updates.collect { (_, updatedTimer) ->
            updateTracker { it.copy(activeRestTimer = updatedTimer) }
        }
    }

    LaunchedEffect(trackerState.activeRestTimer, trackerState.restAlarmMode) {
        RestTimerService.sync(context, trackerState.activeRestTimer, trackerState.restAlarmMode)
    }

    // Body profile & scan state
    var bodyProfile by remember { mutableStateOf<BodyProfile?>(null) }
    var heightText by remember { mutableStateOf("178") }
    var splitScanMode by remember { mutableStateOf(false) }
    var scanFullUri by remember { mutableStateOf<Uri?>(null) }
    var scanUpperUri by remember { mutableStateOf<Uri?>(null) }
    var scanLowerUri by remember { mutableStateOf<Uri?>(null) }
    var scanRunning by remember { mutableStateOf(false) }
    var scanStatus by remember { mutableStateOf("") }

    // Workout & engine settings state (CPU XNNPACK is crash-free across all arm64 devices)
    var exercise by remember { mutableStateOf("auto") }
    var backend by remember { mutableStateOf(BackendKind.MEDIAPIPE_FULL) }
    var accel by remember { mutableStateOf(AccelMode.CPU) }
    var trainingStyle by remember { mutableStateOf(TrainingStyle.BALANCED) }
    var analysisQuality by remember { mutableStateOf(AnalysisQuality.BALANCED) }
    var overridesText by remember { mutableStateOf("") }

    // Video analysis state
    var lastVideoUri by remember { mutableStateOf<Uri?>(null) }
    var analyzing by remember { mutableStateOf(false) }
    var analyzeStatus by remember { mutableStateOf("") }
    var analyzeProgress by remember { mutableFloatStateOf(0f) }
    var analyzeError by remember { mutableStateOf<String?>(null) }

    // History & analyzed sets
    val recentSets = remember { mutableStateListOf<AnalyzedSetRecord>() }
    val benchmarkHistory = remember { mutableStateListOf<HistoryRow>() }
    var nextRecordId by remember { mutableLongStateOf(1L) }
    var llmLoading by remember { mutableStateOf(false) }

    val exerciseOptions = remember { listOf("auto") + Exercises.PRESETS.keys.toList() }

    LaunchedEffect(Unit) {
        val loaded = BodyProfileStore.load(context)
        if (loaded != null) {
            bodyProfile = loaded
            heightText = loaded.heightCm.toInt().toString()
        }
        trackerState = WorkoutStore.load(context)
    }

    LaunchedEffect(trackerState.activeSession != null, trackerState.activeRestTimer != null) {
        while (trackerState.activeSession != null || trackerState.activeRestTimer != null) {
            dockTickMs = System.currentTimeMillis()
            delay(1000L)
        }
    }

    val readyMuscleCount = remember(trackerState.history, trackerState.customExercises) {
        MuscleFatigueEngine.computeRecovery(trackerState.history, trackerState.fullCatalog()).readyCount
    }

    fun recordOutput(out: WorkoutRunOutput, sourceLabel: String) {
        val id = nextRecordId++
        recentSets.add(0, AnalyzedSetRecord(id = id, output = out, sourceLabel = sourceLabel))
        while (recentSets.size > 10) {
            recentSets.removeAt(recentSets.lastIndex)
        }
        for (i in 5 until recentSets.size) {
            val old = recentSets[i]
            if (old.id != activeAnalysisId && old.output.snapshots.isNotEmpty()) {
                recentSets[i] = old.copy(output = old.output.copy(snapshots = emptyList()))
            }
        }
        benchmarkHistory.add(
            0,
            HistoryRow(
                bench = out.benchmark,
                exercise = out.result.exercise,
                angleMode = out.result.angleMode,
                reps = out.result.reps.size,
                score = out.result.summary.score
            )
        )

        // Auto-link analyzed set back into the active workout set row if launched from TrainScreen
        val target = pendingFormTarget
        val activeSess = trackerState.activeSession
        if (target != null && activeSess != null) {
            val (wExId, setIdx) = target
            val velLoss = out.result.summary.velocityLossPct
            val estRir = velLoss?.let { VelocityRirEstimator.estimateRir(it, trainingStyle) }
            val linked = LinkedFormMetrics(
                recordId = id,
                setScore = out.result.summary.score,
                repCount = out.result.reps.size,
                velocityLossPct = velLoss,
                scoreTrendDelta = out.result.summary.scoreTrendDelta,
                estimatedRir = estRir,
                topFix = out.result.summary.fixFirst,
                trainingStyle = trainingStyle.name,
                angleMode = out.result.angleMode
            )
            updateTracker { st ->
                val curSess = st.activeSession ?: return@updateTracker st
                val exIdx = curSess.exercises.indexOfFirst { it.id == wExId }
                if (exIdx < 0) return@updateTracker st
                val ex = curSess.exercises[exIdx]
                if (setIdx !in ex.sets.indices) return@updateTracker st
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
                    ex.exerciseId, updatedSet, ex.isUnilateral, ex.isPairedDumbbell, st.history, ex.sets
                )
                val sets = ex.sets.toMutableList()
                sets[setIdx] = updatedSet.copy(prBadges = prs)
                val exs = curSess.exercises.toMutableList()
                exs[exIdx] = ex.copy(sets = sets)
                val defName = ExerciseCatalog.findById(ex.exerciseId, st.customExercises)?.name ?: ex.exerciseId
                st.copy(
                    activeSession = curSess.copy(exercises = exs),
                    activeRestTimer = if (!s.setType.isWarmup) {
                        ActiveRestTimer(
                            endsAtEpochMs = System.currentTimeMillis() + ex.restSeconds * 1000L,
                            totalSeconds = ex.restSeconds,
                            exerciseName = defName
                        )
                    } else st.activeRestTimer
                )
            }
            pendingFormTarget = null
        }

        activeAnalysisId = id
    }

    fun runVideoAnalysis(uri: Uri) {
        lastVideoUri = uri
        val h = heightText.toDoubleOrNull() ?: 178.0
        analyzing = true
        analyzeError = null
        analyzeProgress = 0.02f
        analyzeStatus = "Preparing video analysis..."
        scope.launch {
            try {
                val res = VideoBenchmarkRunner.run(
                    context = context,
                    videoUri = uri,
                    heightCm = h,
                    exercise = exercise,
                    backendKind = backend,
                    accelMode = accel,
                    maxDimension = analysisQuality.maxDimension,
                    overridesJson = overridesText.takeIf { it.isNotBlank() },
                    profile = bodyProfile,
                    targetMaxFps = analysisQuality.maxFps,
                    trainingStyle = trainingStyle,
                    onProgress = { msg, p ->
                        analyzeStatus = msg
                        analyzeProgress = p
                    }
                )
                recordOutput(res, sourceLabel = "Video")
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                analyzeError = "${t.javaClass.simpleName}: ${t.message ?: "Unexpected error"}"
            } finally {
                analyzing = false
            }
        }
    }

    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            runVideoAnalysis(uri)
        }
    }

    val scanFullPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scanFullUri = uri
            scanStatus = "Full-body scan clip selected."
        }
    }
    val scanUpperPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scanUpperUri = uri
            scanStatus = "Upper-body clip selected."
        }
    }
    val scanLowerPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scanLowerUri = uri
            scanStatus = "Lower-body clip selected."
        }
    }

    BackHandler(enabled = showLiveBodyScan || showBodyScan || showCustomStudio || activeAnalysisId != null || selectedTab == AppTab.LIVE) {
        when {
            showLiveBodyScan -> showLiveBodyScan = false
            showBodyScan -> showBodyScan = false
            showCustomStudio -> showCustomStudio = false
            activeAnalysisId != null -> activeAnalysisId = null
            selectedTab == AppTab.LIVE -> selectedTab = AppTab.HOME
        }
    }

    val activeRecord = activeAnalysisId?.let { id -> recentSets.firstOrNull { it.id == id } }
    val currentRoute = when {
        showLiveBodyScan -> AppRoute.LIVE_BODY_SCAN
        showBodyScan -> AppRoute.BODY_SCAN
        showCustomStudio -> AppRoute.CUSTOM
        activeRecord != null -> AppRoute.SET_ANALYSIS
        selectedTab == AppTab.TRAIN -> AppRoute.TRAIN
        selectedTab == AppTab.LIVE -> AppRoute.LIVE
        selectedTab == AppTab.PROGRESS -> AppRoute.PROGRESS
        selectedTab == AppTab.PROFILE -> AppRoute.PROFILE
        else -> AppRoute.HOME
    }
    val showBottomBar = currentRoute == AppRoute.HOME ||
        currentRoute == AppRoute.TRAIN ||
        currentRoute == AppRoute.PROGRESS ||
        currentRoute == AppRoute.PROFILE
    val showWorkoutDock = trackerState.activeSession != null &&
        currentRoute != AppRoute.TRAIN &&
        showBottomBar

    Scaffold(
        containerColor = GymColors.Background,
        bottomBar = {
            if (showBottomBar) {
                Column {
                    if (showWorkoutDock) {
                        val s = trackerState.activeSession!!
                        val rem = trackerState.activeRestTimer?.remainingSeconds(dockTickMs)
                        ActiveWorkoutDock(
                            sessionName = s.name,
                            elapsedMinutes = s.durationMinutes(dockTickMs),
                            restRemainingSec = rem,
                            onResume = {
                                activeAnalysisId = null
                                showBodyScan = false
                                showLiveBodyScan = false
                                showCustomStudio = false
                                selectedTab = AppTab.TRAIN
                            }
                        )
                    }
                    GymBottomNavBar(
                        selectedTab = selectedTab,
                        onSelectTab = { tab ->
                            activeAnalysisId = null
                            showBodyScan = false
                            showLiveBodyScan = false
                            showCustomStudio = false
                            selectedTab = tab
                        }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = if (showBottomBar) innerPadding.calculateBottomPadding() else 0.dp)
        ) {
            AnimatedContent(
                targetState = currentRoute,
                transitionSpec = {
                    val isOverlay = targetState == AppRoute.SET_ANALYSIS ||
                        targetState == AppRoute.BODY_SCAN ||
                        targetState == AppRoute.LIVE_BODY_SCAN
                    val enter = if (isOverlay) {
                        fadeIn(tween(GymMotion.SURFACE_ENTER_MS, easing = GymMotion.EaseSurfaceEnter)) +
                            slideInHorizontally(tween(GymMotion.SURFACE_ENTER_MS, easing = GymMotion.EaseSurfaceEnter)) { it / 14 }
                    } else {
                        fadeIn(tween(GymMotion.SURFACE_ENTER_MS, easing = GymMotion.EaseSurfaceEnter))
                    }
                    val exit = if (initialState == AppRoute.SET_ANALYSIS ||
                        initialState == AppRoute.BODY_SCAN ||
                        initialState == AppRoute.LIVE_BODY_SCAN
                    ) {
                        fadeOut(tween(GymMotion.SURFACE_EXIT_MS, easing = GymMotion.EaseSurfaceExit)) +
                            slideOutHorizontally(tween(GymMotion.SURFACE_EXIT_MS, easing = GymMotion.EaseSurfaceExit)) { it / 14 }
                    } else {
                        fadeOut(tween(GymMotion.SURFACE_EXIT_MS, easing = GymMotion.EaseSurfaceExit))
                    }
                    enter togetherWith exit
                },
                label = "gymRouteTransition"
            ) { route ->
                when (route) {
                    AppRoute.LIVE_BODY_SCAN -> {
                        LiveBodyScanScreen(
                            heightCm = heightText.toDoubleOrNull() ?: 178.0,
                            splitMode = splitScanMode,
                            backendKind = backend,
                            accelMode = accel,
                            onScanComplete = { prof ->
                                BodyProfileStore.save(context, prof)
                                bodyProfile = prof
                                scanStatus = "Live body scan saved!"
                                showLiveBodyScan = false
                            },
                            onBack = { showLiveBodyScan = false }
                        )
                    }

                    AppRoute.BODY_SCAN -> {
                        BodyScanScreen(
                            bodyProfile = bodyProfile,
                            heightText = heightText,
                            splitScanMode = splitScanMode,
                            scanFullUri = scanFullUri,
                            scanUpperUri = scanUpperUri,
                            scanLowerUri = scanLowerUri,
                            scanRunning = scanRunning,
                            scanStatus = scanStatus,
                            onHeightChange = { heightText = it },
                            onModeChange = { splitScanMode = it },
                            onStartLiveScan = { showLiveBodyScan = true },
                            onPickFullClip = {
                                try {
                                    scanFullPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                                } catch (t: Throwable) {
                                    scanStatus = "Could not open picker: ${t.message}"
                                }
                            },
                            onPickUpperClip = {
                                try {
                                    scanUpperPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                                } catch (t: Throwable) {
                                    scanStatus = "Could not open picker: ${t.message}"
                                }
                            },
                            onPickLowerClip = {
                                try {
                                    scanLowerPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                                } catch (t: Throwable) {
                                    scanStatus = "Could not open picker: ${t.message}"
                                }
                            },
                            onRunScanFromClips = {
                                val h = heightText.toDoubleOrNull() ?: 178.0
                                scanRunning = true
                                scanStatus = "Starting body scan..."
                                scope.launch {
                                    try {
                                        val prof = if (!splitScanMode) {
                                            val tr = VideoBenchmarkRunner.extractTrackOnly(
                                                context, scanFullUri!!, backend, accel
                                            ) { msg, _ -> scanStatus = msg }
                                            BodyScanProcessor.scanFromFullClip(tr, h)
                                        } else {
                                            val uTr = VideoBenchmarkRunner.extractTrackOnly(
                                                context, scanUpperUri!!, backend, accel
                                            ) { msg, _ -> scanStatus = "Upper: $msg" }
                                            val lTr = VideoBenchmarkRunner.extractTrackOnly(
                                                context, scanLowerUri!!, backend, accel
                                            ) { msg, _ -> scanStatus = "Lower: $msg" }
                                            BodyScanProcessor.scanFromSplitClips(uTr, lTr, h)
                                        }
                                        BodyProfileStore.save(context, prof)
                                        bodyProfile = prof
                                        scanStatus = "Body scan saved!"
                                    } catch (ce: CancellationException) {
                                        throw ce
                                    } catch (t: Throwable) {
                                        scanStatus = "Scan failed: ${t.javaClass.simpleName}: ${t.message}"
                                    } finally {
                                        scanRunning = false
                                    }
                                }
                            },
                            onClearProfile = {
                                BodyProfileStore.clear(context)
                                bodyProfile = null
                                scanStatus = "Body profile cleared."
                            },
                            onBack = { showBodyScan = false }
                        )
                    }

                    AppRoute.SET_ANALYSIS -> {
                        activeRecord?.let { rec ->
                            SetAnalysisScreen(
                                record = rec,
                                deepseekKey = deepseekKey,
                                hasEnvKey = hasEnvKey,
                                llmLoading = llmLoading,
                                onDeepSeekKeyChange = { deepseekKey = it },
                                onAskCoach = {
                                    if (llmLoading || deepseekKey.isBlank()) return@SetAnalysisScreen
                                    val recId = rec.id
                                    llmLoading = true
                                    scope.launch {
                                        try {
                                            val resp = LlmCoachClient.askDeepSeek(
                                                apiKey = deepseekKey,
                                                workoutJsonString = rec.output.jsonString,
                                                model = trackerState.llmConfig.model,
                                                baseUrl = trackerState.llmConfig.baseUrl
                                            )
                                            val idx = recentSets.indexOfFirst { it.id == recId }
                                            if (idx >= 0) {
                                                recentSets[idx] = recentSets[idx].copy(llmResp = resp)
                                            }
                                        } finally {
                                            llmLoading = false
                                        }
                                    }
                                },
                                onOpenProfileLab = {
                                    activeAnalysisId = null
                                    selectedTab = AppTab.PROFILE
                                },
                                onBack = { activeAnalysisId = null }
                            )
                        }
                    }

                    AppRoute.TRAIN -> {
                        TrainScreen(
                            state = trackerState,
                            deepseekKey = deepseekKey,
                            onSelectPlace = { pid -> updateTracker { it.copy(activePlaceId = pid) } },
                            onSavePlace = { newPlace ->
                                updateTracker { st ->
                                    val others = st.places.filter { it.id != newPlace.id }
                                    st.copy(places = others + newPlace, activePlaceId = newPlace.id)
                                }
                            },
                            onSaveRoutine = { routine ->
                                updateTracker { st ->
                                    val idx = st.routines.indexOfFirst { it.id == routine.id }
                                    val updated = if (idx >= 0) {
                                        st.routines.toMutableList().apply { set(idx, routine) }
                                    } else {
                                        listOf(routine) + st.routines
                                    }
                                    st.copy(routines = updated)
                                }
                            },
                            onDeleteRoutine = { rid ->
                                updateTracker { st -> st.copy(routines = st.routines.filter { it.id != rid }) }
                            },
                            onSaveStickyNote = { exId, note ->
                                updateTracker { st ->
                                    val m = st.exerciseNotes.toMutableMap()
                                    if (note.isBlank()) m.remove(exId) else m[exId] = note
                                    st.copy(exerciseNotes = m)
                                }
                            },
                            onStartRoutine = { routine, deload ->
                                val place = trackerState.activePlace()
                                val now = System.currentTimeMillis()
                                val exs = routine?.slots?.mapIndexed { idx, slot ->
                                    val def = ExerciseCatalog.findById(slot.exerciseId, trackerState.customExercises)
                                    val count = if (deload) (slot.targetSets * 0.6).toInt().coerceAtLeast(1) else slot.targetSets
                                    val prevSets = trackerState.history.sortedByDescending { it.startedAtMs }
                                        .firstNotNullOfOrNull { s -> s.exercises.firstOrNull { it.exerciseId == slot.exerciseId } }
                                        ?.workingSets().orEmpty()
                                    val sets = (0 until count).map { sIdx ->
                                        val ghost = prevSets.getOrNull(sIdx)
                                        WorkoutSet(
                                            id = "ws_${now}_${idx}_$sIdx",
                                            setIndex = sIdx,
                                            weightKg = ghost?.weightKg ?: 0.0,
                                            reps = ghost?.reps ?: slot.targetRepMin,
                                            rir = slot.targetRir
                                        )
                                    }
                                    WorkoutExercise(
                                        id = "we_${now}_$idx",
                                        exerciseId = slot.exerciseId,
                                        orderIndex = idx,
                                        routineSlotIndex = idx,
                                        supersetGroupId = slot.supersetGroupId,
                                        isUnilateral = def?.isUnilateral ?: false,
                                        isPairedDumbbell = def?.isPairedDumbbell ?: false,
                                        targetSets = count,
                                        targetRepMin = slot.targetRepMin,
                                        targetRepMax = slot.targetRepMax,
                                        targetRir = slot.targetRir,
                                        restSeconds = slot.restSeconds,
                                        progressionPolicy = slot.progressionPolicy,
                                        sets = sets
                                    )
                                } ?: emptyList()
                                val newSess = WorkoutSession(
                                    id = "sess_$now",
                                    routineId = routine?.id,
                                    gymPlaceId = place.id,
                                    name = routine?.name ?: if (deload) "Deload Session" else "Freestyle Workout",
                                    startedAtMs = now,
                                    bodyweightKg = trackerState.bodyweightKg,
                                    isDeload = deload,
                                    noProg = deload,
                                    exercises = exs
                                )
                                updateTracker { it.copy(activeSession = newSess, activeRestTimer = null) }
                            },
                            onUpdateActiveSession = { updated ->
                                updateTracker { it.copy(activeSession = updated) }
                            },
                            onFinishWorkout = { sleep, energy ->
                                val finishing = trackerState.activeSession?.copy(
                                    finishedAtMs = System.currentTimeMillis(),
                                    sleepScore = sleep,
                                    energyScore = energy
                                )
                                if (finishing != null) {
                                    val prevSame = trackerState.history.sortedByDescending { it.startedAtMs }
                                        .firstOrNull { it.routineId != null && it.routineId == finishing.routineId }
                                    val catalogSnap = trackerState.fullCatalog()
                                    val llmCfg = trackerState.llmConfig
                                    updateTracker { st ->
                                        st.copy(
                                            history = listOf(finishing) + st.history,
                                            activeSession = null,
                                            activeRestTimer = null
                                        )
                                    }
                                    lastDebrief = finishing to SessionCoachEngine.offlineDebrief(finishing, catalogSnap)
                                    if (deepseekKey.isNotBlank()) {
                                        scope.launch {
                                            val ai = SessionCoachEngine.askSessionDebrief(
                                                deepseekKey, llmCfg, finishing, prevSame, catalogSnap
                                            )
                                            lastDebrief = finishing to ai
                                        }
                                    }
                                }
                            },
                            onDiscardWorkout = {
                                updateTracker { it.copy(activeSession = null, activeRestTimer = null) }
                            },
                            onUpdateRestTimer = { t ->
                                updateTracker { it.copy(activeRestTimer = t) }
                            },
                            onLaunchFormCheck = { wExId, setIdx, presetKey, live ->
                                exercise = presetKey
                                pendingFormTarget = wExId to setIdx
                                if (live) {
                                    selectedTab = AppTab.LIVE
                                } else {
                                    try {
                                        videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                                    } catch (t: Throwable) {
                                        pendingFormTarget = null
                                        analyzeError = "Could not open video picker: ${t.message}"
                                    }
                                }
                            },
                            onOpenLinkedAnalysis = { id ->
                                activeAnalysisId = id
                            },
                            onOpenOfflinePlanBridge = {
                                openPlanBridgeSignal++
                                selectedTab = AppTab.PROGRESS
                            }
                        )
                    }

                    AppRoute.PROGRESS -> {
                        ProgressScreen(
                            state = trackerState,
                            bodyProfile = bodyProfile,
                            deepseekKey = deepseekKey,
                            openPlanBridgeSignal = openPlanBridgeSignal,
                            onImportSessions = { imported ->
                                updateTracker { it.copy(history = it.history + imported) }
                            },
                            onAddRoutine = { routine ->
                                updateTracker { it.copy(routines = listOf(routine) + it.routines) }
                                selectedTab = AppTab.TRAIN
                            },
                            onUpdateBodyweight = { bw ->
                                updateTracker { it.copy(bodyweightKg = bw) }
                            }
                        )
                    }

                    AppRoute.LIVE -> {
                        LiveCaptureScreen(
                            exerciseKey = exercise,
                            heightCm = heightText.toDoubleOrNull() ?: 178.0,
                            backendKind = backend,
                            accelMode = accel,
                            profile = bodyProfile,
                            overridesJson = overridesText.takeIf { it.isNotBlank() },
                            trainingStyle = trainingStyle,
                            onExerciseChange = { exercise = it },
                            onSetFinished = { res ->
                                selectedTab = AppTab.HOME
                                recordOutput(res, sourceLabel = "Live")
                            },
                            onBack = { selectedTab = AppTab.HOME }
                        )
                    }

                    AppRoute.CUSTOM -> {
                        CustomExerciseScreen(
                            heightCm = heightText.toDoubleOrNull() ?: 178.0,
                            backendKind = backend,
                            accelMode = accel,
                            profile = bodyProfile,
                            deepseekKey = deepseekKey,
                            onBack = { showCustomStudio = false }
                        )
                    }

                    AppRoute.PROFILE -> {
                        ProfileEngineLabScreen(
                            bodyProfile = bodyProfile,
                            backend = backend,
                            accel = accel,
                            trainingStyle = trainingStyle,
                            analysisQuality = analysisQuality,
                            benchmarkHistory = benchmarkHistory,
                            hasEnvKey = hasEnvKey,
                            deepseekKey = deepseekKey,
                            overridesText = overridesText,
                            lastJsonBytes = recentSets.firstOrNull()?.output?.jsonString?.toByteArray()?.size,
                            restAlarmMode = trackerState.restAlarmMode,
                            mediaConfig = trackerState.mediaConfig,
                            llmConfig = trackerState.llmConfig,
                            catalog = trackerState.fullCatalog(),
                            remoteCatalogCount = trackerState.remoteCatalog.size,
                            onOpenBodyScan = { showBodyScan = true },
                            onBackendChange = { backend = it },
                            onAccelChange = { mode ->
                                if (mode == AccelMode.GPU) {
                                    MediaPipePoseBackend.resetGpuGuard(context)
                                }
                                accel = mode
                            },
                            onTrainingStyleChange = { trainingStyle = it },
                            onAnalysisQualityChange = { analysisQuality = it },
                            onClearBenchmarks = { benchmarkHistory.clear() },
                            onDeepSeekKeyChange = { deepseekKey = it },
                            onOverridesChange = { overridesText = it },
                            onRestAlarmModeChange = { mode -> updateTracker { it.copy(restAlarmMode = mode) } },
                            onMediaConfigChange = { cfg -> updateTracker { it.copy(mediaConfig = cfg) } },
                            onRemoteCatalogSynced = { list, ts ->
                                updateTracker {
                                    it.copy(
                                        remoteCatalog = list,
                                        mediaConfig = it.mediaConfig.copy(lastCatalogSyncMs = ts)
                                    )
                                }
                            },
                            onLlmConfigChange = { cfg -> updateTracker { it.copy(llmConfig = cfg) } }
                        )
                    }

                    AppRoute.HOME -> {
                        CoachHomeScreen(
                            bodyProfile = bodyProfile,
                            selectedExercise = exercise,
                            exerciseOptions = exerciseOptions,
                            recentSets = recentSets,
                            analyzing = analyzing,
                            analyzeProgress = analyzeProgress,
                            analyzeStatus = analyzeStatus,
                            analyzeError = analyzeError,
                            onSelectExercise = { exercise = it },
                            onStartLiveCoaching = { selectedTab = AppTab.LIVE },
                            onAnalyzeVideo = {
                                try {
                                    videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                                } catch (t: Throwable) {
                                    analyzeError = "Could not open video picker: ${t.message}"
                                }
                            },
                            hasLastVideo = lastVideoUri != null,
                            onRerunLastVideo = { lastVideoUri?.let { runVideoAnalysis(it) } },
                            onOpenBodyScan = { showBodyScan = true },
                            onOpenSet = { id -> activeAnalysisId = id },
                            hasActiveWorkout = trackerState.activeSession != null,
                            readyMuscleCount = readyMuscleCount,
                            onOpenTrain = { selectedTab = AppTab.TRAIN },
                            onOpenCustomStudio = { showCustomStudio = true }
                        )
                    }
                }
            }
        }
    }

    lastDebrief?.let { (sess, debrief) ->
        AlertDialog(
            onDismissRequest = { lastDebrief = null },
            containerColor = com.evertrail.gymcoach.ui.theme.GymColors.SurfaceContainer,
            title = {
                Text(
                    text = "Session Debrief • ${debrief.score}/10",
                    color = com.evertrail.gymcoach.ui.theme.GymColors.OnSurface
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(debrief.summary, color = com.evertrail.gymcoach.ui.theme.GymColors.OnSurface)
                    debrief.highlights.forEach {
                        Text("✓ $it", style = MaterialTheme.typography.bodySmall, color = com.evertrail.gymcoach.ui.theme.GymColors.Success)
                    }
                    debrief.watch.forEach {
                        Text("⚠ $it", style = MaterialTheme.typography.bodySmall, color = com.evertrail.gymcoach.ui.theme.GymColors.Warning)
                    }
                    debrief.nextTime.forEach {
                        Text("→ $it", style = MaterialTheme.typography.bodySmall, color = com.evertrail.gymcoach.ui.theme.GymColors.Primary)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { lastDebrief = null },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = com.evertrail.gymcoach.ui.theme.GymColors.Primary,
                        contentColor = com.evertrail.gymcoach.ui.theme.GymColors.OnPrimary
                    )
                ) { Text("Done") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        val recap = SessionCoachEngine.formatShareableRecap(sess, trackerState.fullCatalog())
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("gymcoach_recap", recap))
                        Toast.makeText(context, "Workout recap copied!", Toast.LENGTH_SHORT).show()
                    }
                ) { Text("Copy Recap", color = com.evertrail.gymcoach.ui.theme.GymColors.Primary) }
            }
        )
    }
}
