package com.evertrail.gymcoach.ui.navigation

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.evertrail.gymcoach.capture.LiveBodyScanScreen
import com.evertrail.gymcoach.capture.LiveCaptureScreen
import com.evertrail.gymcoach.llm.SessionCoachEngine
import com.evertrail.gymcoach.reference.CustomExerciseScreen
import com.evertrail.gymcoach.trainer.Exercises
import com.evertrail.gymcoach.ui.components.ActiveWorkoutDock
import com.evertrail.gymcoach.ui.components.AppTab
import com.evertrail.gymcoach.ui.components.GymBottomNavBar
import com.evertrail.gymcoach.ui.components.RestGlowOverlay
import com.evertrail.gymcoach.domain.planning.ScheduleEngine
import com.evertrail.gymcoach.tracker.WorkoutSession
import com.evertrail.gymcoach.ui.screens.BodyScanScreen
import com.evertrail.gymcoach.ui.screens.train.history.WorkoutDetailScreen
import com.evertrail.gymcoach.ui.screens.train.library.ExerciseDetailScreen
import com.evertrail.gymcoach.ui.screens.CoachHomeScreen
import com.evertrail.gymcoach.ui.screens.GymPlacesScreen
import com.evertrail.gymcoach.ui.screens.ModulesScreen
import com.evertrail.gymcoach.ui.screens.ProfileEngineLabScreen
import com.evertrail.gymcoach.ui.screens.ProfileHubScreen
import com.evertrail.gymcoach.ui.screens.ProgressScreen
import com.evertrail.gymcoach.ui.screens.SetAnalysisScreen
import com.evertrail.gymcoach.ui.screens.TrainScreen
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.viewmodel.GymCoachViewModel
import kotlinx.coroutines.delay

object GymRoutes {
    const val HOME = "home"
    const val TRAIN = "train"
    const val LIVE = "live"
    const val PROGRESS = "progress"
    const val PROFILE = "profile"
    const val ENGINE_LAB = "engine_lab"
    const val MODULES = "modules"
    const val GYM_PLACES = "gym_places"
    const val BODY_SCAN = "body_scan"
    const val LIVE_BODY_SCAN = "live_body_scan"
    const val CUSTOM_STUDIO = "custom_studio"
    const val SET_ANALYSIS = "set_analysis/{recordId}"
    const val EXERCISE_DETAIL = "exercise_detail/{exerciseId}"
    const val WORKOUT_DETAIL = "workout_detail/{sessionId}"

    fun setAnalysis(recordId: Long) = "set_analysis/$recordId"
    fun exerciseDetail(exerciseId: String) = "exercise_detail/$exerciseId"
    fun workoutDetail(sessionId: String) = "workout_detail/$sessionId"
}

@Composable
fun GymCoachNavHost(viewModel: GymCoachViewModel) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: GymRoutes.HOME

    var openPlanBridgeSignal by remember { mutableIntStateOf(0) }
    var dockTickMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val exerciseOptions = remember { listOf("auto") + Exercises.PRESETS.keys.toList() }

    LaunchedEffect(state.trackerState.activeSession != null, state.trackerState.activeRestTimer != null) {
        while (state.trackerState.activeSession != null || state.trackerState.activeRestTimer != null) {
            dockTickMs = System.currentTimeMillis()
            delay(1000L)
        }
    }

    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            viewModel.runVideoAnalysis(uri) { recordId ->
                navController.navigate(GymRoutes.setAnalysis(recordId))
            }
        }
    }

    val scanFullPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.setScanFullUri(uri)
    }
    val scanUpperPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.setScanUpperUri(uri)
    }
    val scanLowerPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.setScanLowerUri(uri)
    }

    fun navigateTopTab(tab: AppTab) {
        val route = when (tab) {
            AppTab.HOME -> GymRoutes.HOME
            AppTab.TRAIN -> GymRoutes.TRAIN
            AppTab.LIVE -> GymRoutes.LIVE
            AppTab.PROGRESS -> GymRoutes.PROGRESS
            AppTab.PROFILE -> GymRoutes.PROFILE
        }
        navController.navigate(route) {
            popUpTo(GymRoutes.HOME) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val selectedTab = when (currentRoute) {
        GymRoutes.TRAIN -> AppTab.TRAIN
        GymRoutes.LIVE -> AppTab.LIVE
        GymRoutes.PROGRESS -> AppTab.PROGRESS
        GymRoutes.PROFILE, GymRoutes.ENGINE_LAB, GymRoutes.MODULES, GymRoutes.GYM_PLACES -> AppTab.PROFILE
        else -> AppTab.HOME
    }

    val showBottomBar = currentRoute == GymRoutes.HOME ||
        currentRoute == GymRoutes.TRAIN ||
        currentRoute == GymRoutes.PROGRESS ||
        currentRoute == GymRoutes.PROFILE

    val showWorkoutDock = state.trackerState.activeSession != null &&
        currentRoute != GymRoutes.TRAIN &&
        showBottomBar

    Scaffold(
        containerColor = GymColors.Background,
        bottomBar = {
            if (showBottomBar) {
                Column {
                    if (showWorkoutDock) {
                        val s = state.trackerState.activeSession!!
                        val rem = state.trackerState.activeRestTimer?.remainingSeconds(dockTickMs)
                        ActiveWorkoutDock(
                            sessionName = s.name,
                            elapsedMinutes = s.durationMinutes(dockTickMs),
                            restRemainingSec = rem,
                            onResume = { navigateTopTab(AppTab.TRAIN) }
                        )
                    }
                    GymBottomNavBar(
                        selectedTab = selectedTab,
                        onSelectTab = ::navigateTopTab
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
            NavHost(
                navController = navController,
                startDestination = GymRoutes.HOME
            ) {
                composable(GymRoutes.HOME) {
                    val todayPlan = remember(state.prefs.trainingSchedule, state.trackerState.routines) {
                        ScheduleEngine.resolveDay(state.prefs.trainingSchedule, state.trackerState.routines)
                    }
                    CoachHomeScreen(
                        bodyProfile = state.bodyProfile,
                        selectedExercise = state.selectedExercise,
                        exerciseOptions = exerciseOptions,
                        recentSets = state.recentSets,
                        analyzing = state.analyzing,
                        analyzeProgress = state.analyzeProgress,
                        analyzeStatus = state.analyzeStatus,
                        analyzeError = state.analyzeError,
                        onSelectExercise = viewModel::selectExercise,
                        onStartLiveCoaching = { navigateTopTab(AppTab.LIVE) },
                        onAnalyzeVideo = {
                            try {
                                videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                            } catch (t: Throwable) {
                                viewModel.setAnalyzeError("Could not open video picker: ${t.message}")
                            }
                        },
                        hasLastVideo = state.lastVideoUri != null,
                        onRerunLastVideo = {
                            viewModel.rerunLastVideo { recordId ->
                                navController.navigate(GymRoutes.setAnalysis(recordId))
                            }
                        },
                        onOpenBodyScan = { navController.navigate(GymRoutes.BODY_SCAN) },
                        onOpenSet = { id -> navController.navigate(GymRoutes.setAnalysis(id)) },
                        hasActiveWorkout = state.trackerState.activeSession != null,
                        readyMuscleCount = state.readyMuscleCount,
                        onOpenTrain = { navigateTopTab(AppTab.TRAIN) },
                        onOpenCustomStudio = { navController.navigate(GymRoutes.CUSTOM_STUDIO) },
                        todayPlanLabel = todayPlan.routine?.let { todayPlan.label },
                        todayPlanIsDeload = todayPlan.isDeloadWeek,
                        onStartTodayWorkout = todayPlan.routine?.let { rt ->
                            {
                                viewModel.startRoutine(rt, todayPlan.isDeloadWeek)
                                navigateTopTab(AppTab.TRAIN)
                            }
                        }
                    )
                }

                composable(GymRoutes.TRAIN) {
                    TrainScreen(
                        state = state.trackerState,
                        deepseekKey = state.activeApiKey,
                        modules = state.prefs.modules,
                        weightUnit = state.prefs.weightUnit,
                        schedule = state.prefs.trainingSchedule,
                        programmes = state.programmes,
                        onOpenGymPlaces = { navController.navigate(GymRoutes.GYM_PLACES) },
                        onTogglePause = viewModel::togglePauseWorkout,
                        onSelectPlace = viewModel::selectPlace,
                        onSavePlace = viewModel::savePlace,
                        onSaveRoutine = viewModel::saveRoutine,
                        onDeleteRoutine = viewModel::deleteRoutine,
                        onDuplicateRoutine = viewModel::duplicateRoutine,
                        onReorderRoutines = viewModel::reorderRoutines,
                        onSaveFolder = { name -> viewModel.saveFolder(name) },
                        onDeleteFolder = viewModel::deleteFolder,
                        onUpdateSchedule = viewModel::setTrainingSchedule,
                        onMoveScheduleDay = viewModel::moveScheduleDay,
                        onShiftDeload = viewModel::shiftDeload,
                        onSkipDeloadWeek = viewModel::skipDeloadWeek,
                        onInstallStarterProgram = { prog -> viewModel.installStarterProgram(prog) },
                        onSaveProgramme = viewModel::saveProgramme,
                        onActivateProgramme = viewModel::activateProgramme,
                        onAdvanceProgrammeWeek = viewModel::advanceProgrammeWeek,
                        onToggleProgrammePause = viewModel::toggleProgrammePause,
                        onDeleteProgramme = viewModel::deleteProgramme,
                        onOpenExerciseDetail = { exId -> navController.navigate(GymRoutes.exerciseDetail(exId)) },
                        onToggleExerciseFavorite = viewModel::toggleExerciseFavorite,
                        onSaveCustomExercise = viewModel::saveCustomExercise,
                        onMergeExercises = viewModel::mergeExercises,
                        onOpenDtwStudio = { navController.navigate(GymRoutes.CUSTOM_STUDIO) },
                        onOpenWorkoutDetail = { sId -> navController.navigate(GymRoutes.workoutDetail(sId)) },
                        onBackfillWorkout = {
                            val now = System.currentTimeMillis()
                            val sessId = "backfill_$now"
                            viewModel.backfillHistorySession(
                                WorkoutSession(
                                    id = sessId,
                                    name = "Backfilled Workout",
                                    startedAtMs = now - 86_400_000L,
                                    finishedAtMs = now - 86_400_000L + 3_600_000L,
                                    gymPlaceId = state.trackerState.activePlaceId,
                                    bodyweightKg = state.trackerState.bodyweightKg
                                )
                            )
                            navController.navigate(GymRoutes.workoutDetail(sessId))
                        },
                        onSaveStickyNote = viewModel::saveStickyNote,
                        onStartRoutine = viewModel::startRoutine,
                        onUpdateActiveSession = viewModel::updateActiveSession,
                        onFinishWorkout = { sleep, energy, overrideEnd, updatedRoutine ->
                            viewModel.finishWorkout(sleep, energy, overrideEnd, updatedRoutine)
                        },
                        onDiscardWorkout = viewModel::discardWorkout,
                        onUpdateRestTimer = viewModel::updateRestTimer,
                        onLaunchFormCheck = { wExId, setIdx, presetKey, live ->
                            viewModel.selectExercise(presetKey)
                            viewModel.setPendingFormTarget(wExId, setIdx)
                            if (live) {
                                navigateTopTab(AppTab.LIVE)
                            } else {
                                try {
                                    videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                                } catch (t: Throwable) {
                                    viewModel.clearPendingFormTarget()
                                    viewModel.setAnalyzeError("Could not open video picker: ${t.message}")
                                }
                            }
                        },
                        onOpenLinkedAnalysis = { id -> navController.navigate(GymRoutes.setAnalysis(id)) },
                        onOpenOfflinePlanBridge = {
                            openPlanBridgeSignal++
                            navigateTopTab(AppTab.PROGRESS)
                        }
                    )
                }

                composable(GymRoutes.EXERCISE_DETAIL) { entry ->
                    val exId = entry.arguments?.getString("exerciseId").orEmpty()
                    val def = state.trackerState.fullCatalog().firstOrNull { it.id == exId }
                    if (def != null) {
                        ExerciseDetailScreen(
                            def = def,
                            mediaConfig = state.trackerState.mediaConfig,
                            stickyNote = state.trackerState.exerciseNotes[def.id].orEmpty(),
                            history = state.trackerState.history,
                            weightUnit = state.prefs.weightUnit,
                            onToggleFavorite = { viewModel.toggleExerciseFavorite(def.id) },
                            onSaveStickyNote = { note -> viewModel.saveStickyNote(def.id, note) },
                            onOpenDtwStudio = { navController.navigate(GymRoutes.CUSTOM_STUDIO) },
                            onOpenSession = { sId -> navController.navigate(GymRoutes.workoutDetail(sId)) },
                            onBack = { navController.popBackStack() }
                        )
                    }
                }

                composable(GymRoutes.WORKOUT_DETAIL) { entry ->
                    val sId = entry.arguments?.getString("sessionId").orEmpty()
                    val sess = state.trackerState.history.firstOrNull { it.id == sId }
                    if (sess != null) {
                        WorkoutDetailScreen(
                            initialSession = sess,
                            allHistory = state.trackerState.history,
                            catalog = state.trackerState.fullCatalog(),
                            weightUnit = state.prefs.weightUnit,
                            onSave = viewModel::updateHistorySession,
                            onDelete = viewModel::deleteHistorySession,
                            onRepeat = { s ->
                                viewModel.repeatWorkout(s)
                                navigateTopTab(AppTab.TRAIN)
                            },
                            onMergeWith = viewModel::mergeHistorySessions,
                            onOpenLinkedAnalysis = { id -> navController.navigate(GymRoutes.setAnalysis(id)) },
                            onBack = { navController.popBackStack() }
                        )
                    }
                }

                composable(GymRoutes.LIVE) {
                    LiveCaptureScreen(
                        exerciseKey = state.selectedExercise,
                        heightCm = state.prefs.heightText.toDoubleOrNull() ?: 178.0,
                        backendKind = state.prefs.backendKind,
                        accelMode = state.prefs.accelMode,
                        profile = state.bodyProfile,
                        overridesJson = state.prefs.overridesText.takeIf { it.isNotBlank() },
                        trainingStyle = state.prefs.trainingStyle,
                        onExerciseChange = viewModel::selectExercise,
                        onSetFinished = { res ->
                            viewModel.recordLiveOutput(res) { id ->
                                navController.navigate(GymRoutes.setAnalysis(id)) {
                                    popUpTo(GymRoutes.HOME)
                                }
                            }
                        },
                        onBack = { navigateTopTab(AppTab.HOME) }
                    )
                }

                composable(GymRoutes.PROGRESS) {
                    ProgressScreen(
                        state = state.trackerState,
                        bodyProfile = state.bodyProfile,
                        deepseekKey = state.activeApiKey,
                        openPlanBridgeSignal = openPlanBridgeSignal,
                        onImportSessions = viewModel::importSessions,
                        onAddRoutine = { routine ->
                            viewModel.saveRoutine(routine)
                            navigateTopTab(AppTab.TRAIN)
                        },
                        onUpdateBodyweight = viewModel::updateBodyweight
                    )
                }

                composable(GymRoutes.PROFILE) {
                    val activePlace = state.trackerState.activePlace()
                    ProfileHubScreen(
                        bodyProfile = state.bodyProfile,
                        modules = state.prefs.modules,
                        weightUnit = state.prefs.weightUnit,
                        lengthUnit = state.prefs.lengthUnit,
                        themeMode = state.prefs.themeMode,
                        restAlarmMode = state.prefs.restAlarmMode,
                        providerName = state.prefs.llmConfig.providerName,
                        hasApiKey = state.activeApiKey.isNotBlank(),
                        remoteCatalogCount = state.trackerState.remoteCatalog.size,
                        activePlaceSummary = "${activePlace.name} • ${activePlace.plateInventory.values.sum()} plates • ${activePlace.ownedDumbbells.size} DB pairs",
                        onOpenBodyScan = { navController.navigate(GymRoutes.BODY_SCAN) },
                        onOpenModules = { navController.navigate(GymRoutes.MODULES) },
                        onOpenEngineLab = { navController.navigate(GymRoutes.ENGINE_LAB) },
                        onOpenGymPlaces = { navController.navigate(GymRoutes.GYM_PLACES) },
                        onWeightUnitChange = viewModel::setWeightUnit,
                        onLengthUnitChange = viewModel::setLengthUnit,
                        onThemeModeChange = viewModel::setThemeMode,
                        onRestAlarmModeChange = viewModel::setRestAlarmMode
                    )
                }

                composable(GymRoutes.GYM_PLACES) {
                    GymPlacesScreen(
                        places = state.trackerState.places,
                        activePlaceId = state.trackerState.activePlaceId,
                        catalog = state.trackerState.fullCatalog(),
                        onSelectPlace = viewModel::selectPlace,
                        onSavePlace = viewModel::savePlace,
                        onDeletePlace = viewModel::deletePlace,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(GymRoutes.MODULES) {
                    ModulesScreen(
                        modules = state.prefs.modules,
                        onApplyPreset = viewModel::applyModulePreset,
                        onToggleModule = viewModel::toggleModule,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(GymRoutes.ENGINE_LAB) {
                    ProfileEngineLabScreen(
                        bodyProfile = state.bodyProfile,
                        backend = state.prefs.backendKind,
                        accel = state.prefs.accelMode,
                        trainingStyle = state.prefs.trainingStyle,
                        analysisQuality = state.prefs.analysisQuality,
                        benchmarkHistory = state.benchmarkHistory,
                        hasEnvKey = state.hasEnvKey,
                        deepseekKey = state.activeApiKey,
                        overridesText = state.prefs.overridesText,
                        lastJsonBytes = state.recentSets.firstOrNull()?.output?.jsonString?.toByteArray()?.size,
                        restAlarmMode = state.prefs.restAlarmMode,
                        mediaConfig = state.trackerState.mediaConfig,
                        llmConfig = state.trackerState.llmConfig,
                        catalog = state.trackerState.fullCatalog(),
                        remoteCatalogCount = state.trackerState.remoteCatalog.size,
                        onOpenBodyScan = { navController.navigate(GymRoutes.BODY_SCAN) },
                        onBackendChange = viewModel::setBackendKind,
                        onAccelChange = viewModel::setAccelMode,
                        onTrainingStyleChange = viewModel::setTrainingStyle,
                        onAnalysisQualityChange = viewModel::setAnalysisQuality,
                        onClearBenchmarks = viewModel::clearBenchmarks,
                        onDeepSeekKeyChange = viewModel::setApiKey,
                        onOverridesChange = viewModel::setOverridesText,
                        onRestAlarmModeChange = viewModel::setRestAlarmMode,
                        onMediaConfigChange = viewModel::setMediaConfig,
                        onRemoteCatalogSynced = viewModel::replaceRemoteCatalog,
                        onLlmConfigChange = viewModel::setLlmConfig,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(
                    route = GymRoutes.SET_ANALYSIS,
                    arguments = listOf(navArgument("recordId") { type = NavType.LongType })
                ) { entry ->
                    val recId = entry.arguments?.getLong("recordId") ?: -1L
                    val record = state.recentSets.firstOrNull { it.id == recId }
                    if (record != null) {
                        SetAnalysisScreen(
                            record = record,
                            deepseekKey = state.activeApiKey,
                            hasEnvKey = state.hasEnvKey,
                            llmLoading = state.llmLoading,
                            onDeepSeekKeyChange = viewModel::setApiKey,
                            onAskCoach = { viewModel.askSetCoach(recId) },
                            onOpenProfileLab = { navController.navigate(GymRoutes.ENGINE_LAB) },
                            onBack = { navController.popBackStack() }
                        )
                    } else {
                        LaunchedEffect(Unit) { navController.popBackStack() }
                    }
                }

                composable(GymRoutes.BODY_SCAN) {
                    BodyScanScreen(
                        bodyProfile = state.bodyProfile,
                        heightText = state.prefs.heightText,
                        splitScanMode = state.splitScanMode,
                        scanFullUri = state.scanFullUri,
                        scanUpperUri = state.scanUpperUri,
                        scanLowerUri = state.scanLowerUri,
                        scanRunning = state.scanRunning,
                        scanStatus = state.scanStatus,
                        onHeightChange = viewModel::setHeightText,
                        onModeChange = viewModel::setSplitScanMode,
                        onStartLiveScan = { navController.navigate(GymRoutes.LIVE_BODY_SCAN) },
                        onPickFullClip = {
                            try {
                                scanFullPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                            } catch (t: Throwable) {
                                viewModel.setScanStatus("Could not open picker: ${t.message}")
                            }
                        },
                        onPickUpperClip = {
                            try {
                                scanUpperPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                            } catch (t: Throwable) {
                                viewModel.setScanStatus("Could not open picker: ${t.message}")
                            }
                        },
                        onPickLowerClip = {
                            try {
                                scanLowerPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                            } catch (t: Throwable) {
                                viewModel.setScanStatus("Could not open picker: ${t.message}")
                            }
                        },
                        onRunScanFromClips = viewModel::runScanFromClips,
                        onClearProfile = viewModel::clearBodyProfile,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(GymRoutes.LIVE_BODY_SCAN) {
                    LiveBodyScanScreen(
                        heightCm = state.prefs.heightText.toDoubleOrNull() ?: 178.0,
                        splitMode = state.splitScanMode,
                        backendKind = state.prefs.backendKind,
                        accelMode = state.prefs.accelMode,
                        onScanComplete = { prof ->
                            viewModel.saveBodyProfile(prof)
                            navController.popBackStack()
                        },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(GymRoutes.CUSTOM_STUDIO) {
                    CustomExerciseScreen(
                        heightCm = state.prefs.heightText.toDoubleOrNull() ?: 178.0,
                        backendKind = state.prefs.backendKind,
                        accelMode = state.prefs.accelMode,
                        profile = state.bodyProfile,
                        deepseekKey = state.activeApiKey,
                        onBack = { navController.popBackStack() }
                    )
                }
            }
            RestGlowOverlay(triggerTick = state.restCompletedTick)
        }
    }

    state.lastDebrief?.let { (sess, debrief) ->
        AlertDialog(
            onDismissRequest = viewModel::dismissDebrief,
            containerColor = GymColors.SurfaceContainer,
            title = {
                Text(
                    text = "Session Debrief • ${debrief.score}/10",
                    color = GymColors.OnSurface
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(debrief.summary, color = GymColors.OnSurface)
                    debrief.highlights.forEach {
                        Text("✓ $it", style = MaterialTheme.typography.bodySmall, color = GymColors.Success)
                    }
                    debrief.watch.forEach {
                        Text("⚠ $it", style = MaterialTheme.typography.bodySmall, color = GymColors.Warning)
                    }
                    debrief.nextTime.forEach {
                        Text("→ $it", style = MaterialTheme.typography.bodySmall, color = GymColors.Primary)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = viewModel::dismissDebrief,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GymColors.Primary,
                        contentColor = GymColors.OnPrimary
                    )
                ) { Text("Done") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        val recap = SessionCoachEngine.formatShareableRecap(sess, state.trackerState.fullCatalog())
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("gymcoach_recap", recap))
                        Toast.makeText(context, "Workout recap copied!", Toast.LENGTH_SHORT).show()
                    }
                ) { Text("Copy Recap", color = GymColors.Primary) }
            }
        )
    }
}
