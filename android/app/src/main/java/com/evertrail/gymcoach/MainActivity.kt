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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.evertrail.gymcoach.data.SettingsRepository
import com.evertrail.gymcoach.feature.adaptation.AdaptationViewModel
import com.evertrail.gymcoach.feature.readiness.ReadinessViewModel
import com.evertrail.gymcoach.feature.reminders.WorkoutReminders
import com.evertrail.gymcoach.ui.components.ReadinessCard
import com.evertrail.gymcoach.ui.components.ReminderSettingsCard
import com.evertrail.gymcoach.capture.LiveBodyScanScreen
import com.evertrail.gymcoach.feature.body.BodyMetricsViewModel
import com.evertrail.gymcoach.feature.library.LibraryViewModel
import com.evertrail.gymcoach.feature.train.TrainViewModel
import com.evertrail.gymcoach.data.transfer.ExportImport
import com.evertrail.gymcoach.data.transfer.TransferRepository
import com.evertrail.gymcoach.feature.progress.ProgressViewModel
import com.evertrail.gymcoach.feature.today.TodayViewModel
import com.evertrail.gymcoach.feature.workout.ActiveWorkoutViewModel
import com.evertrail.gymcoach.capture.LiveCaptureScreen
import com.evertrail.gymcoach.data.FormAnalysisRepository
import com.evertrail.gymcoach.feature.onboarding.OnboardingViewModel
import com.evertrail.gymcoach.ui.screens.OnboardingScreen
import com.evertrail.gymcoach.domain.FormHistory
import com.evertrail.gymcoach.feature.form.FormHistoryViewModel
import com.evertrail.gymcoach.llm.CoachChatFacts
import com.evertrail.gymcoach.llm.LlmCoachClient
import com.evertrail.gymcoach.llm.buildCoachContextMessage
import com.evertrail.gymcoach.llm.buildOfflineCoachSummary
import com.evertrail.gymcoach.pose.AccelMode
import com.evertrail.gymcoach.pose.MediaPipePoseBackend
import com.evertrail.gymcoach.profile.BodyProfile
import com.evertrail.gymcoach.profile.BodyProfileStore
import com.evertrail.gymcoach.profile.BodyScanProcessor
import com.evertrail.gymcoach.reference.CustomExerciseScreen
import com.evertrail.gymcoach.trainer.ExerciseNotIdentifiedException
import com.evertrail.gymcoach.trainer.Exercises
import com.evertrail.gymcoach.ui.components.ActiveWorkoutDock
import com.evertrail.gymcoach.ui.components.AppTab
import com.evertrail.gymcoach.ui.components.ExerciseDisplayNames
import com.evertrail.gymcoach.ui.components.GymBottomNavBar
import com.evertrail.gymcoach.ui.models.AnalyzedSetRecord
import com.evertrail.gymcoach.ui.models.HistoryRow
import com.evertrail.gymcoach.ui.screens.ActiveWorkoutScreen
import com.evertrail.gymcoach.ui.screens.BodyMetricsScreen
import com.evertrail.gymcoach.ui.screens.BodyScanScreen
import com.evertrail.gymcoach.ui.screens.CalculatorsScreen
import com.evertrail.gymcoach.ui.screens.TrainScreen
import com.evertrail.gymcoach.ui.screens.CoachChatScreen
import com.evertrail.gymcoach.ui.screens.CoachHomeScreen
import com.evertrail.gymcoach.ui.screens.ExerciseDetailScreen
import com.evertrail.gymcoach.ui.screens.ExerciseLibraryScreen
import com.evertrail.gymcoach.ui.screens.FormHistoryScreen
import com.evertrail.gymcoach.ui.screens.ProfileEngineLabScreen
import com.evertrail.gymcoach.ui.screens.ProgressScreen
import com.evertrail.gymcoach.ui.screens.TodayScreen
import com.evertrail.gymcoach.ui.screens.SetAnalysisScreen
import com.evertrail.gymcoach.ui.screens.StandardsLibraryScreen
import com.evertrail.gymcoach.ui.theme.GymCoachTheme
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMotion
import com.evertrail.gymcoach.video.VideoBenchmarkRunner
import com.evertrail.gymcoach.video.WorkoutRunOutput
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class AppRoute {
    TODAY,
    PROGRESS,
    HOME,
    LIBRARY,
    EXERCISE_DETAIL,
    TRAIN,
    ACTIVE_WORKOUT,
    LIVE,
    CUSTOM,
    STANDARDS,
    PROFILE,
    SET_ANALYSIS,
    CALCULATORS,
    BODY_METRICS,
    FORM_HISTORY,
    COACH_CHAT,
    BODY_SCAN,
    LIVE_BODY_SCAN
}

/**
 * Batch 4: a form check launched from a logged set. Carried through the
 * live/upload flow so the finished analysis persists against that set
 * and navigation returns to the workout afterwards.
 */
private data class PendingFormLink(
    val exerciseId: String,
    val setEntryId: String?,
    val presetKey: String
)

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
fun GymCoachApp(viewModel: GymCoachViewModel = viewModel()) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Onboarding (Batch 6): gate first launch until completed/skipped.
    // initialValue=null avoids flashing onboarding for returning users.
    val onboardingDone by remember(context) {
        SettingsRepository(context).onboardingCompleted
    }.collectAsStateWithLifecycle(initialValue = null)
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* result handled by live flow's own permission state */ }
    when (onboardingDone) {
        null -> {
            Box(Modifier.fillMaxSize())
            return
        }
        false -> {
            val onboardingViewModel: OnboardingViewModel =
                viewModel(factory = OnboardingViewModel.factory(context))
            OnboardingScreen(
                viewModel = onboardingViewModel,
                onFinish = { /* flow flips onboardingDone; Today suggests routine */ },
                onSkip = { /* partial picks persisted; flow flips onboardingDone */ },
                onRequestCamera = {
                    cameraPermissionLauncher.launch(android.Manifest.permission.CAMERA)
                }
            )
            return
        }
        true -> Unit
    }

    // Persisted app/engine settings (Batch 0: DataStore via ViewModel).
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val exercise = settings.exercise
    val backend = settings.backend
    val accel = settings.accel
    val trainingStyle = settings.trainingStyle
    val analysisQuality = settings.analysisQuality
    val overridesText = settings.overridesText
    val heightText = settings.heightText

    val hasEnvKey = remember { BuildConfig.DEEPSEEK_API_KEY.isNotBlank() }
    var deepseekKey by remember { mutableStateOf(BuildConfig.DEEPSEEK_API_KEY) }

    // Exercise library (Batch 1): seeded catalog, favorites, custom exercises.
    val libraryViewModel: LibraryViewModel =
        viewModel(factory = LibraryViewModel.factory(context))
    val libraryState by libraryViewModel.state.collectAsStateWithLifecycle()

    // Logging core (Batch 2): routines/history + active workout, Room-backed.
    val trainViewModel: TrainViewModel = viewModel()
    val trainState by trainViewModel.state.collectAsStateWithLifecycle()
    val activeWorkoutViewModel: ActiveWorkoutViewModel =
        viewModel(factory = ActiveWorkoutViewModel.factory(context))
    var showActiveWorkout by remember { mutableStateOf(false) }
    val activeWorkoutState by activeWorkoutViewModel.state.collectAsStateWithLifecycle()
    var showStandards by remember { mutableStateOf(false) }
    var standardsInitialBaseId by remember { mutableStateOf<String?>(null) }

    // Form <-> log link (Batch 4): persisted analyses are the source of
    // truth for badges/history; recentSets remains session UI only.
    val formAnalysisRepository = remember { FormAnalysisRepository.create(context) }
    val formAnalyses by remember(formAnalysisRepository) { formAnalysisRepository.observeAll() }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val formScores = remember(formAnalyses) { FormHistory.latestScoreBySet(formAnalyses) }
    var pendingFormLink by remember { mutableStateOf<PendingFormLink?>(null) }
    var showFormHistory by remember { mutableStateOf(false) }

    // Progress + Today (Batch 5): aggregation, streaks, export/import.
    val todayViewModel: TodayViewModel = viewModel(factory = TodayViewModel.factory(context))
    val progressViewModel: ProgressViewModel =
        viewModel(factory = ProgressViewModel.factory(context))
    var transferStatus by remember { mutableStateOf<String?>(null) }
    val transferRepository = remember { TransferRepository.create(context) }

    // Navigation state
    var selectedTab by remember { mutableStateOf(AppTab.TODAY) }
    var activeAnalysisId by remember { mutableStateOf<Long?>(null) }
    var showBodyScan by remember { mutableStateOf(false) }
    var showCalculators by remember { mutableStateOf(false) }
    var showBodyMetrics by remember { mutableStateOf(false) }
    val bodyMetricsViewModel: BodyMetricsViewModel = viewModel()

    // Adaptation + readiness (Batch 7): deterministic targets tuned by
    // today's check-in; reminders scheduled from persisted settings.
    val adaptationViewModel: AdaptationViewModel =
        viewModel(factory = AdaptationViewModel.factory(context))
    val adaptationTargets by adaptationViewModel.targets.collectAsStateWithLifecycle()
    val adaptationTargetsById by adaptationViewModel.targetsByExerciseId.collectAsStateWithLifecycle()
    val deloadActive by adaptationViewModel.deloadActive.collectAsStateWithLifecycle()
    val readinessViewModel: ReadinessViewModel = viewModel()
    val readinessState by readinessViewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(readinessState.score) {
        adaptationViewModel.setReadinessScore(readinessState.score)
    }
    val settingsRepository = remember { SettingsRepository(context) }
    // Coach chat (LLM backend plug): config lives in its own on-device
    // store (never backed up/exported); null = still loading.
    var showCoachChat by remember { mutableStateOf(false) }
    val coachBackendConfig by remember(settingsRepository) {
        settingsRepository.coachBackendConfig
    }.collectAsStateWithLifecycle(initialValue = null)
    LaunchedEffect(Unit) { WorkoutReminders.sync(context, settings) }
    fun updateReminderSettings(transform: (com.evertrail.gymcoach.data.AppSettings) -> com.evertrail.gymcoach.data.AppSettings) {
        val updated = transform(settings)
        scope.launch {
            settingsRepository.update { transform(it) }
            WorkoutReminders.sync(context, updated)
        }
    }
    var showLiveBodyScan by remember { mutableStateOf(false) }

    // Body profile & scan state
    var bodyProfile by remember { mutableStateOf<BodyProfile?>(null) }
    var splitScanMode by remember { mutableStateOf(false) }
    var scanFullUri by remember { mutableStateOf<Uri?>(null) }
    var scanUpperUri by remember { mutableStateOf<Uri?>(null) }
    var scanLowerUri by remember { mutableStateOf<Uri?>(null) }
    var scanRunning by remember { mutableStateOf(false) }
    var scanStatus by remember { mutableStateOf("") }

    // Workout & engine settings now live in GymCoachViewModel (persisted).
    // CPU XNNPACK default is crash-free across all arm64 devices.

    // Video analysis state
    var lastVideoUri by remember { mutableStateOf<Uri?>(null) }
    var analyzing by remember { mutableStateOf(false) }
    var analyzeStatus by remember { mutableStateOf("") }
    var analyzeProgress by remember { mutableFloatStateOf(0f) }
    var analyzeError by remember { mutableStateOf<String?>(null) }
    // Auto-ID failure is not an error dump: plain-words reason, and the
    // Coach screen offers one-tap preset picks that re-run lastVideoUri.
    var autoDetectWhy by remember { mutableStateOf<String?>(null) }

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
            viewModel.applyProfileHeight(loaded.heightCm)
        }
    }

    fun recordOutput(
        out: WorkoutRunOutput,
        sourceLabel: String,
        source: String,
        link: PendingFormLink? = null,
        videoUri: String? = null
    ) {
        // Persist every analysis (Batch 4). Standalone checks resolve the
        // catalog exercise only when the preset maps to exactly one row
        // (deadlift/RDL share a preset, so those stay unlinked by id and
        // are found via exerciseKey in form history).
        val resolvedExerciseId = link?.exerciseId ?: libraryState.allExercises
            .filter { it.formPresetKey == out.result.exercise }
            .singleOrNull()?.id
        scope.launch {
            runCatching {
                formAnalysisRepository.saveAnalysis(
                    result = out.result,
                    resultJson = out.jsonString,
                    source = source,
                    setEntryId = link?.setEntryId,
                    exerciseId = resolvedExerciseId,
                    videoUri = videoUri
                )
            }
        }
        // Form-check from a set row (Phase 2): a finished analysis
        // auto-completes its target set, which starts the rest timer
        // (toggleComplete owns both). Only an explicit link can do
        // this — standalone analyses never touch the workout — and
        // an already-completed set is left alone, so re-running or
        // re-picking can never toggle it back off.
        val targetSetId = link?.setEntryId
        if (targetSetId != null) {
            val targetSet = activeWorkoutState.exercises
                .flatMap { it.sets }
                .firstOrNull { it.id == targetSetId }
            if (targetSet != null && targetSet.completedAt == null) {
                activeWorkoutViewModel.toggleComplete(targetSet)
            }
        }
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
        activeAnalysisId = id
    }

    fun runVideoAnalysis(
        uri: Uri,
        link: PendingFormLink? = pendingFormLink,
        exerciseOverride: String? = null
    ) {
        lastVideoUri = uri
        val h = heightText.toDoubleOrNull() ?: 178.0
        analyzing = true
        analyzeError = null
        autoDetectWhy = null
        analyzeProgress = 0.02f
        analyzeStatus = "Preparing video analysis..."
        scope.launch {
            try {
                val res = VideoBenchmarkRunner.run(
                    context = context,
                    videoUri = uri,
                    heightCm = h,
                    exercise = exerciseOverride ?: exercise,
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
                recordOutput(res, sourceLabel = "Video", source = "upload", link = link, videoUri = uri.toString())
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: ExerciseNotIdentifiedException) {
                // Friendly fallback (preset picker on Coach), never a
                // raw exception name. pendingFormLink stays set so a
                // pick re-runs linked to the same workout set.
                autoDetectWhy = e.identWhy
            } catch (t: Throwable) {
                analyzeError = t.message ?: "Something went wrong analyzing that video."
            } finally {
                analyzing = false
            }
        }
    }

    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            runVideoAnalysis(uri)
        } else if (pendingFormLink != null) {
            // Picker cancelled mid-workout: go back to the workout.
            pendingFormLink = null
            showActiveWorkout = true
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

    // Export/import (Batch 5): user picks the file; data never leaves the
    // device except into the document they chose.
    val exportJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            transferStatus = "Exporting…"
            scope.launch {
                transferStatus = try {
                    val json = withContext(Dispatchers.IO) {
                        ExportImport.toJson(transferRepository.exportBundle())
                    }
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(json.toByteArray(Charsets.UTF_8))
                        } ?: error("Could not open the selected file")
                    }
                    "Exported JSON backup."
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    "Export failed: ${t.message ?: t.javaClass.simpleName}"
                }
            }
        }
    }
    val exportCsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            transferStatus = "Exporting…"
            scope.launch {
                transferStatus = try {
                    val csv = withContext(Dispatchers.IO) {
                        ExportImport.workoutsCsv(transferRepository.exportBundle())
                    }
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(csv.toByteArray(Charsets.UTF_8))
                        } ?: error("Could not open the selected file")
                    }
                    "Exported workout CSV."
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    "Export failed: ${t.message ?: t.javaClass.simpleName}"
                }
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            transferStatus = "Importing…"
            scope.launch {
                transferStatus = try {
                    val result = withContext(Dispatchers.IO) {
                        val text = context.contentResolver.openInputStream(uri)
                            ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                            ?: error("Could not open the selected file")
                        // Sniff format: our CSV export header vs JSON bundle.
                        if (text.lineSequence().firstOrNull()?.trim() == ExportImport.CSV_HEADER) {
                            transferRepository.importWorkoutsCsv(text)
                        } else {
                            transferRepository.importBundle(ExportImport.fromJson(text))
                        }
                    }
                    "Import done: ${result.inserted} added, ${result.updated} updated, " +
                        "${result.skipped} unchanged."
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    "Import failed: ${t.message ?: t.javaClass.simpleName}"
                }
            }
        }
    }

    BackHandler(enabled = showCoachChat || showLiveBodyScan || showBodyScan || showCalculators || showBodyMetrics || showActiveWorkout || showFormHistory || showStandards || activeAnalysisId != null || selectedTab == AppTab.LIVE || selectedTab == AppTab.CUSTOM || libraryState.selectedExercise != null) {
        when {
            showCoachChat -> showCoachChat = false
            showStandards -> showStandards = false
            showLiveBodyScan -> showLiveBodyScan = false
            showCalculators -> showCalculators = false
            showBodyMetrics -> showBodyMetrics = false
            showFormHistory -> showFormHistory = false
            activeAnalysisId != null -> {
                activeAnalysisId = null
                if (pendingFormLink != null) {
                    pendingFormLink = null
                    showActiveWorkout = true
                }
            }
            showActiveWorkout -> showActiveWorkout = false
            showBodyScan -> showBodyScan = false
            libraryState.selectedExercise != null -> libraryViewModel.selectExercise(null)
            selectedTab == AppTab.LIVE -> {
                selectedTab = AppTab.HOME
                if (pendingFormLink != null) {
                    pendingFormLink = null
                    showActiveWorkout = true
                }
            }
            selectedTab == AppTab.CUSTOM -> selectedTab = AppTab.HOME
        }
    }

    val activeRecord = activeAnalysisId?.let { id -> recentSets.firstOrNull { it.id == id } }
    val currentRoute = when {
        showLiveBodyScan -> AppRoute.LIVE_BODY_SCAN
        showBodyScan -> AppRoute.BODY_SCAN
        showCalculators -> AppRoute.CALCULATORS
        showBodyMetrics -> AppRoute.BODY_METRICS
        showActiveWorkout -> AppRoute.ACTIVE_WORKOUT
        showStandards -> AppRoute.STANDARDS
        showCoachChat -> AppRoute.COACH_CHAT
        activeRecord != null -> AppRoute.SET_ANALYSIS
        showFormHistory && libraryState.selectedExercise != null -> AppRoute.FORM_HISTORY
        selectedTab == AppTab.LIBRARY && libraryState.selectedExercise != null -> AppRoute.EXERCISE_DETAIL
        selectedTab == AppTab.LIBRARY -> AppRoute.LIBRARY
        selectedTab == AppTab.TRAIN -> AppRoute.TRAIN
        selectedTab == AppTab.TODAY -> AppRoute.TODAY
        selectedTab == AppTab.PROGRESS -> AppRoute.PROGRESS
        selectedTab == AppTab.LIVE -> AppRoute.LIVE
        selectedTab == AppTab.CUSTOM -> AppRoute.CUSTOM
        selectedTab == AppTab.PROFILE -> AppRoute.PROFILE
        else -> AppRoute.HOME
    }
    val showBottomBar = currentRoute == AppRoute.TODAY ||
        currentRoute == AppRoute.HOME ||
        currentRoute == AppRoute.LIBRARY ||
        currentRoute == AppRoute.TRAIN ||
        currentRoute == AppRoute.PROGRESS ||
        currentRoute == AppRoute.PROFILE

    Scaffold(
        containerColor = GymColors.Background,
        bottomBar = {
            if (showBottomBar) {
                androidx.compose.foundation.layout.Column {
                    // Active-workout dock above the bottom nav: elapsed +
                    // rest countdown stay visible on every tab, one tap
                    // returns to the workout.
                    val dockWorkout = activeWorkoutState.workout
                    if (dockWorkout != null) {
                        ActiveWorkoutDock(
                            workoutName = dockWorkout.name,
                            elapsedSec = activeWorkoutState.elapsedSec,
                            restRunning = activeWorkoutState.rest.running,
                            restRemainingSec = activeWorkoutState.rest.remainingSec,
                            onResume = { showActiveWorkout = true }
                        )
                    }
                    GymBottomNavBar(
                    selectedTab = selectedTab,
                    onSelectTab = { tab ->
                        activeAnalysisId = null
                        libraryViewModel.selectExercise(null)
                        showBodyScan = false
                        showCalculators = false
                        showBodyMetrics = false
                        showLiveBodyScan = false
                        showActiveWorkout = false
                        showFormHistory = false
                        showStandards = false
                        showCoachChat = false
                        pendingFormLink = null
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
                            onHeightChange = { viewModel.setHeightText(it) },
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
                                            val resp = LlmCoachClient.askDeepSeek(deepseekKey, rec.output.jsonString)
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
                                onBack = {
                                    activeAnalysisId = null
                                    if (pendingFormLink != null) {
                                        pendingFormLink = null
                                        showActiveWorkout = true
                                    }
                                }
                            )
                        }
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
                            onExerciseChange = { viewModel.setExercise(it) },
                            onSetFinished = { res ->
                                selectedTab = AppTab.HOME
                                recordOutput(
                                    res,
                                    sourceLabel = "Live",
                                    source = "live",
                                    link = pendingFormLink
                                )
                            },
                            onBack = {
                                selectedTab = AppTab.HOME
                                if (pendingFormLink != null) {
                                    pendingFormLink = null
                                    showActiveWorkout = true
                                }
                            }
                        )
                    }

                    AppRoute.LIBRARY -> {
                        ExerciseLibraryScreen(
                            state = libraryState,
                            onQueryChange = libraryViewModel::onQueryChange,
                            onMuscleChange = libraryViewModel::onMuscleChange,
                            onEquipmentChange = libraryViewModel::onEquipmentChange,
                            onDifficultyChange = libraryViewModel::onDifficultyChange,
                            onFavoritesOnlyChange = libraryViewModel::onFavoritesOnlyChange,
                            onToggleFavorite = libraryViewModel::toggleFavorite,
                            onOpenExercise = { libraryViewModel.selectExercise(it) },
                            onCreateCustom = libraryViewModel::createCustom
                        )
                    }

                    AppRoute.EXERCISE_DETAIL -> {
                        libraryState.selectedExercise?.let { selected ->
                            val alternativeSlugs = selected.alternatives
                                .split(',').map { it.trim() }.filter { it.isNotEmpty() }
                            ExerciseDetailScreen(
                                exercise = selected,
                                alternatives = libraryState.allExercises
                                    .filter { it.slug in alternativeSlugs },
                                onToggleFavorite = { libraryViewModel.toggleFavorite(selected.id) },
                                onOpenAlternative = { libraryViewModel.selectExercise(it) },
                                onBack = { libraryViewModel.selectExercise(null) },
                                onStartFormCheck = { presetKey ->
                                    viewModel.setExercise(presetKey)
                                    libraryViewModel.selectExercise(null)
                                    selectedTab = AppTab.LIVE
                                },
                                onOpenStandardCheck = { standardBaseId ->
                                    standardsInitialBaseId = standardBaseId
                                    libraryViewModel.selectExercise(null)
                                    showStandards = true
                                },
                                formSummary = FormHistory.summarize(
                                    formAnalyses.filter {
                                        it.exerciseId == selected.id ||
                                            (selected.formPresetKey != null &&
                                                it.exerciseKey == selected.formPresetKey)
                                    }
                                ),
                                onOpenFormHistory = { showFormHistory = true }
                            )
                        }
                    }

                    AppRoute.FORM_HISTORY -> {
                        libraryState.selectedExercise?.let { selected ->
                            val formHistoryViewModel: FormHistoryViewModel = viewModel(
                                key = "formHistory-" + selected.id,
                                factory = FormHistoryViewModel.factory(
                                    context,
                                    selected.id,
                                    selected.formPresetKey
                                )
                            )
                            val formHistoryState by formHistoryViewModel.state
                                .collectAsStateWithLifecycle()
                            FormHistoryScreen(
                                state = formHistoryState,
                                exerciseName = selected.name,
                                onBack = { showFormHistory = false },
                                onStartFormCheck = selected.formPresetKey?.let { presetKey ->
                                    {
                                        viewModel.setExercise(presetKey)
                                        showFormHistory = false
                                        libraryViewModel.selectExercise(null)
                                        selectedTab = AppTab.LIVE
                                    }
                                }
                            )
                        }
                    }

                    AppRoute.TRAIN -> {
                        TrainScreen(
                            viewModel = trainViewModel,
                            onStartRoutine = { showActiveWorkout = true },
                            onResumeActive = { showActiveWorkout = true },
                            hasActiveWorkout = trainState.activeWorkout != null
                        )
                    }

                    AppRoute.ACTIVE_WORKOUT -> {
                        ActiveWorkoutScreen(
                            viewModel = activeWorkoutViewModel,
                            onFinished = {
                                showActiveWorkout = false
                                selectedTab = AppTab.TRAIN
                            },
                            onOpenLibrary = {
                                showActiveWorkout = false
                                selectedTab = AppTab.LIBRARY
                            },
                            formScores = formScores,
                            onLaunchLiveFormCheck = { exerciseId, setEntryId, presetKey ->
                                pendingFormLink = PendingFormLink(exerciseId, setEntryId, presetKey)
                                viewModel.setExercise(presetKey)
                                showActiveWorkout = false
                                selectedTab = AppTab.LIVE
                            },
                            onLaunchStandardCheck = { standardBaseId ->
                                standardsInitialBaseId = standardBaseId
                                showActiveWorkout = false
                                showStandards = true
                            },
                            onLaunchUploadFormCheck = { exerciseId, setEntryId, presetKey ->
                                pendingFormLink = PendingFormLink(exerciseId, setEntryId, presetKey)
                                viewModel.setExercise(presetKey)
                                showActiveWorkout = false
                                selectedTab = AppTab.HOME
                                try {
                                    videoPicker.launch(
                                        PickVisualMediaRequest(
                                            ActivityResultContracts.PickVisualMedia.VideoOnly
                                        )
                                    )
                                } catch (t: Throwable) {
                                    analyzeError =
                                        "Could not open video picker: ${t.message}"
                                    pendingFormLink = null
                                    showActiveWorkout = true
                                }
                            }
                        )
                    }

                    AppRoute.STANDARDS -> {
                        StandardsLibraryScreen(
                            heightCm = heightText.toDoubleOrNull() ?: 178.0,
                            backendKind = backend,
                            accelMode = accel,
                            profile = bodyProfile,
                            onBack = {
                                showStandards = false
                                standardsInitialBaseId = null
                            },
                            initialStandardBaseId = standardsInitialBaseId
                        )
                    }

                    AppRoute.CUSTOM -> {
                        CustomExerciseScreen(
                            heightCm = heightText.toDoubleOrNull() ?: 178.0,
                            backendKind = backend,
                            accelMode = accel,
                            profile = bodyProfile,
                            deepseekKey = deepseekKey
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
                            onOpenBodyScan = { showBodyScan = true },
                            onOpenCalculators = { showCalculators = true },
                            onOpenBodyMetrics = { showBodyMetrics = true },
                            onBackendChange = { viewModel.setBackend(it) },
                            onAccelChange = { mode ->
                                if (mode == AccelMode.GPU) {
                                    MediaPipePoseBackend.resetGpuGuard(context)
                                }
                                viewModel.setAccel(mode)
                            },
                            onTrainingStyleChange = { viewModel.setTrainingStyle(it) },
                            onAnalysisQualityChange = { viewModel.setAnalysisQuality(it) },
                            onClearBenchmarks = { benchmarkHistory.clear() },
                            onDeepSeekKeyChange = { deepseekKey = it },
                            onOverridesChange = { viewModel.setOverridesText(it) },
                            extraContent = {
                                ReminderSettingsCard(
                                    enabled = settings.reminderEnabled,
                                    days = settings.reminderDays,
                                    hour = settings.reminderHour,
                                    minute = settings.reminderMinute,
                                    onEnabledChange = { enabled ->
                                        updateReminderSettings { it.copy(reminderEnabled = enabled) }
                                    },
                                    onDaysChange = { days ->
                                        updateReminderSettings { it.copy(reminderDays = days) }
                                    },
                                    onTimeChange = { hour, minute ->
                                        updateReminderSettings {
                                            it.copy(reminderHour = hour, reminderMinute = minute)
                                        }
                                    }
                                )
                            }
                        )
                    }

                    AppRoute.CALCULATORS -> {
                        CalculatorsScreen()
                    }

                    AppRoute.BODY_METRICS -> {
                        BodyMetricsScreen(viewModel = bodyMetricsViewModel)
                    }

                    AppRoute.TODAY -> {
                        TodayScreen(
                            viewModel = todayViewModel,
                            onStartEmpty = {
                                activeWorkoutViewModel.startEmpty()
                                showActiveWorkout = true
                            },
                            onStartRoutine = { routine ->
                                activeWorkoutViewModel.startFromRoutine(routine, adaptationTargetsById)
                                showActiveWorkout = true
                            },
                            onResumeActive = { showActiveWorkout = true },
                            onOpenTrain = { selectedTab = AppTab.TRAIN },
                            onOpenProgress = { selectedTab = AppTab.PROGRESS },
                            onOpenLiveCoach = { selectedTab = AppTab.HOME },
                            onOpenCalculators = { showCalculators = true },
                            onOpenBodyMetrics = { showBodyMetrics = true },
                            onExportJson = {
                                runCatching { exportJsonLauncher.launch("gymcoach-export.json") }
                                    .onFailure { transferStatus = "Could not open file picker: ${it.message}" }
                            },
                            onExportCsv = {
                                runCatching { exportCsvLauncher.launch("gymcoach-workouts.csv") }
                                    .onFailure { transferStatus = "Could not open file picker: ${it.message}" }
                            },
                            onImport = {
                                runCatching {
                                    importLauncher.launch(
                                        arrayOf("application/json", "text/plain", "*/*")
                                    )
                                }.onFailure {
                                    transferStatus = "Could not open file picker: ${it.message}"
                                }
                            },
                            transferStatus = transferStatus,
                            targets = adaptationTargets,
                            deloadActive = deloadActive,
                            onToggleDeload = adaptationViewModel::toggleDeload,
                            showNextTargets = true,
                            readinessContent = {
                                ReadinessCard(
                                    state = readinessState,
                                    onSave = readinessViewModel::save
                                )
                            }
                        )
                    }

                    AppRoute.PROGRESS -> {
                        ProgressScreen(viewModel = progressViewModel)
                    }

                    AppRoute.COACH_CHAT -> {
                        // Factual context from real on-device data only:
                        // logged workouts, persisted form analyses
                        // (newest first), onboarding picks.
                        val latestAnalysis = formAnalyses.firstOrNull {
                            it.deletedAt == null
                        }
                        val chatFacts = CoachChatFacts(
                            loggedWorkoutCount = trainState.history
                                .sumOf { it.workouts.size },
                            formCheckCount = formAnalyses.count {
                                it.deletedAt == null
                            },
                            lastFormExerciseLabel = latestAnalysis?.let {
                                ExerciseDisplayNames.labelFor(it.exerciseKey)
                            },
                            lastFormScore = latestAnalysis?.score,
                            lastFormFixFirst = latestAnalysis?.topFault,
                            goalLabel = settings.goal?.name?.lowercase()
                                ?.replace('_', ' '),
                            experienceLabel = settings.experience?.name
                                ?.lowercase(),
                            equipmentLabel = settings.equipment?.name
                                ?.lowercase()?.replace('_', ' '),
                            unitsLabel = settings.units.name.lowercase()
                        )
                        CoachChatScreen(
                            config = coachBackendConfig,
                            onSaveConfig = { url, key ->
                                scope.launch {
                                    settingsRepository.setCoachBackendConfig(url, key)
                                }
                            },
                            resolveUserId = { settingsRepository.coachUserId() },
                            contextMessage = buildCoachContextMessage(chatFacts),
                            offlineSummary = buildOfflineCoachSummary(chatFacts),
                            onOpenFormCheck = {
                                showCoachChat = false
                                selectedTab = AppTab.LIVE
                            },
                            onBack = { showCoachChat = false }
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
                            autoDetectWhy = autoDetectWhy,
                            onPickExerciseForLastVideo = { key ->
                                viewModel.setExercise(key)
                                lastVideoUri?.let {
                                    runVideoAnalysis(it, exerciseOverride = key)
                                }
                            },
                            onSelectExercise = { viewModel.setExercise(it) },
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
                            onOpenCustom = { selectedTab = AppTab.CUSTOM },
                            onOpenChat = { showCoachChat = true },
                            onOpenStandards = {
                                standardsInitialBaseId = null
                                showStandards = true
                            }
                        )
                    }
                }
            }
        }
    }
}
