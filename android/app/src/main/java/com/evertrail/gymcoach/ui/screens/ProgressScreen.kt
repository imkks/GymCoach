package com.evertrail.gymcoach.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.evertrail.gymcoach.llm.SessionCoachEngine
import com.evertrail.gymcoach.llm.WeeklyBlockReview
import com.evertrail.gymcoach.profile.BodyProfile
import com.evertrail.gymcoach.tracker.*
import com.evertrail.gymcoach.ui.components.*
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProgressScreen(
    state: TrackerState,
    bodyProfile: BodyProfile?,
    deepseekKey: String = "",
    openPlanBridgeSignal: Int = 0,
    onImportSessions: (List<WorkoutSession>) -> Unit,
    onAddRoutine: (RoutineTemplate) -> Unit,
    onUpdateBodyweight: (Double) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val catalog = remember(state.customExercises, state.remoteCatalog) { state.fullCatalog() }
    val recovery = remember(state.history, catalog) {
        MuscleFatigueEngine.computeRecovery(state.history, catalog)
    }
    val deloadAdvice = remember(state.history) {
        MuscleFatigueEngine.evaluateDeload(state.history)
    }
    val balances = remember(state.history, catalog, bodyProfile) {
        StructuralBalanceEngine.evaluate(state.history, catalog, bodyProfile)
    }

    var showFront by remember { mutableStateOf(true) }
    var selectedMuscle by remember { mutableStateOf(MuscleGroup.CHEST) }
    var showCsvDialog by remember { mutableStateOf(false) }
    var showPlanBridge by remember { mutableStateOf(false) }
    var bwText by remember(state.bodyweightKg) { mutableStateOf(fmtWeight(state.bodyweightKg)) }
    var weeklyReview by remember { mutableStateOf<WeeklyBlockReview?>(null) }
    var weeklyBusy by remember { mutableStateOf(false) }
    var selectedChartExId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(openPlanBridgeSignal) {
        if (openPlanBridgeSignal > 0) showPlanBridge = true
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GymColors.Background)
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(top = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Progress & Recovery", style = MaterialTheme.typography.headlineLarge, color = GymColors.OnSurface)

        // Deload Readiness Banner
        StatusBanner(
            text = deloadAdvice.reason,
            title = if (deloadAdvice.shouldDeload) "Auto-Deload Recommended" else "Fatigue Check • ACWR ${recovery.acwr}",
            tone = if (deloadAdvice.shouldDeload) BannerTone.WARNING else BannerTone.SUCCESS,
            icon = if (deloadAdvice.shouldDeload) GymIcons.Warning else GymIcons.CheckCircle
        )

        // Weekly AI Block Review Card
        GymCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(GymIcons.AiSparkle, contentDescription = null, tint = GymColors.Primary, modifier = Modifier.size(18.dp))
                    Text("Weekly AI Block Review", style = MaterialTheme.typography.titleMedium, color = GymColors.OnSurface)
                }
                GymPillChip(
                    label = if (weeklyBusy) "Reviewing..." else "Run Review",
                    selected = true,
                    enabled = !weeklyBusy,
                    onClick = {
                        weeklyBusy = true
                        scope.launch {
                            try {
                                weeklyReview = SessionCoachEngine.askWeeklyReview(
                                    deepseekKey, state.llmConfig, state.history, recovery, deloadAdvice, catalog
                                )
                            } finally {
                                weeklyBusy = false
                            }
                        }
                    }
                )
            }
            weeklyReview?.let { wr ->
                Text(wr.summary, style = MaterialTheme.typography.bodyMedium, color = GymColors.OnSurface)
                Text(
                    listOf(wr.volumeNote, wr.recoveryNote, wr.formTrendNote).filter { it.isNotBlank() }.joinToString("\n"),
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant
                )
                wr.actionItems.forEach { a ->
                    Text("• $a", style = MaterialTheme.typography.bodySmall, color = GymColors.Primary)
                }
            }
        }

        // 12-Week Workout Consistency Heatmap Calendar
        ConsistencyHeatmapCard(history = state.history)

        // Dual-Axis e1RM + Form Score Line Chart
        val chartExOptions = remember(state.history, catalog) {
            val catMap = catalog.associateBy { it.id }
            state.history.flatMap { it.exercises }.map { it.exerciseId }.distinct()
                .map { id -> id to (catMap[id]?.name ?: id) }
        }
        if (chartExOptions.isNotEmpty()) {
            val activeExId = selectedChartExId?.takeIf { id -> chartExOptions.any { it.first == id } }
                ?: chartExOptions.first().first
            val points = remember(state.history, activeExId) {
                state.history.sortedBy { it.startedAtMs }.mapNotNull { s ->
                    val ex = s.exercises.firstOrNull { it.exerciseId == activeExId } ?: return@mapNotNull null
                    val work = ex.completedWorkingSets()
                    val best = work.mapNotNull {
                        RpeE1rm.estimate1Rm(it.weightKg, it.reps, it.rpe, it.rir, ex.isUnilateral, it.leftReps, it.rightReps)
                    }.maxOrNull() ?: return@mapNotNull null
                    val form = work.mapNotNull { it.linkedForm?.setScore }.takeIf { it.isNotEmpty() }?.average()?.toInt()
                    best to form
                }
            }
            GymCard {
                Text("Strength & Form Trend", style = MaterialTheme.typography.titleMedium, color = GymColors.OnSurface)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    chartExOptions.take(6).forEach { (id, name) ->
                        GymPillChip(label = name, selected = id == activeExId, onClick = { selectedChartExId = id })
                    }
                }
                DualAxisTrendChart(points = points)
            }
        }

        // Interactive Front/Back Muscle Readiness Heatmap
        GymCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Muscle Readiness Map", style = MaterialTheme.typography.titleMedium, color = GymColors.OnSurface)
                    Text(
                        "${recovery.readyCount} Ready • ${recovery.fatiguedCount} Fatigued (24h/30h/48h half-lives)",
                        style = GymMono.XSmall,
                        color = GymColors.OnSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GymPillChip("Front", selected = showFront, onClick = {
                        showFront = true
                        if (!selectedMuscle.isFront) selectedMuscle = MuscleGroup.CHEST
                    })
                    GymPillChip("Back", selected = !showFront, onClick = {
                        showFront = false
                        if (selectedMuscle.isFront) selectedMuscle = MuscleGroup.LATS
                    })
                }
            }

            MuscleBodyCanvas(
                showFront = showFront,
                recovery = recovery,
                selectedMuscle = selectedMuscle
            )

            val visibleMuscles = MuscleGroup.entries.filter { it.isFront == showFront }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                visibleMuscles.forEach { m ->
                    val mr = recovery.byMuscle[m]
                    val dotColor = recoveryColor(mr?.status ?: RecoveryStatus.READY)
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (selectedMuscle == m) GymColors.SurfaceContainerHighest else GymColors.SurfaceContainerLow)
                            .border(1.dp, if (selectedMuscle == m) dotColor else GymColors.OutlineVariant, CircleShape)
                            .clickable { selectedMuscle = m }
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(dotColor))
                        Text(m.label, style = MaterialTheme.typography.labelSmall, color = GymColors.OnSurface)
                    }
                }
            }

            recovery.byMuscle[selectedMuscle]?.let { mr ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(GymColors.SurfaceContainerHigh)
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            "${mr.muscle.label} • ${mr.status.label}",
                            style = MaterialTheme.typography.titleMedium,
                            color = recoveryColor(mr.status)
                        )
                        Text(
                            "${mr.weeklyEffectiveSets} eff. sets (7d) • Half-life ${mr.muscle.halfLifeHours.toInt()}h" +
                                if (mr.hoursUntilReady > 0) " • ~${mr.hoursUntilReady}h to ready" else "",
                            style = GymMono.XSmall,
                            color = GymColors.OnSurfaceVariant
                        )
                    }
                    Text("${mr.readinessPct}%", style = MaterialTheme.typography.headlineMedium, color = recoveryColor(mr.status))
                }
            }
        }

        // Body Weight Stamp
        GymCard(containerColor = GymColors.SurfaceContainerLow) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Body Weight (for BW Ratios)", style = MaterialTheme.typography.titleMedium, color = GymColors.OnSurface)
                    Text("Stamped on new sessions for dips/pull-ups", style = GymMono.XSmall, color = GymColors.OnSurfaceVariant)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = bwText,
                        onValueChange = { bwText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                        singleLine = true,
                        modifier = Modifier.width(84.dp)
                    )
                    Button(
                        onClick = {
                            bwText.toDoubleOrNull()?.takeIf { it in 30.0..250.0 }?.let {
                                onUpdateBodyweight(it)
                                Toast.makeText(context, "Bodyweight updated (${fmtWeight(it)} kg)", Toast.LENGTH_SHORT).show()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = GymColors.Primary, contentColor = GymColors.OnPrimary),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) { Text("Save") }
                }
            }
        }

        // Structural Balance + BodyProfile Calibration
        if (balances.isNotEmpty()) {
            GymCard {
                Text("Structural Balance", style = MaterialTheme.typography.titleMedium, color = GymColors.OnSurface)
                balances.forEach { b ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(GymColors.SurfaceContainerLow)
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("${b.title} • ${b.status}", style = MaterialTheme.typography.labelLarge, color = GymColors.OnSurface)
                            Text(b.note, style = MaterialTheme.typography.bodySmall, color = GymColors.OnSurfaceVariant)
                        }
                        Text(
                            String.format(Locale.US, "%.2f", b.ratio),
                            style = GymMono.Medium.copy(fontWeight = FontWeight.Bold),
                            color = if (b.status == "Balanced") GymColors.Primary else GymColors.Warning
                        )
                    }
                }
            }
        }

        // Top Lifts: RPE-Adjusted e1RM + Latest Form Score
        val topLifts = remember(state.history, catalog) {
            val catMap = catalog.associateBy { it.id }
            val byEx = mutableMapOf<String, MutableList<Pair<WorkoutSet, WorkoutExercise>>>()
            state.history.forEach { s ->
                s.exercises.forEach { ex ->
                    ex.completedWorkingSets().forEach { set ->
                        byEx.getOrPut(ex.exerciseId) { mutableListOf() }.add(set to ex)
                    }
                }
            }
            byEx.entries.mapNotNull { (id, pairs) ->
                val best = pairs.mapNotNull { (set, ex) ->
                    RpeE1rm.estimate1Rm(set.weightKg, set.reps, set.rpe, set.rir, ex.isUnilateral, set.leftReps, set.rightReps)
                }.maxOrNull() ?: return@mapNotNull null
                val latestForm = pairs.mapNotNull { it.first.linkedForm?.setScore }.lastOrNull()
                Triple(catMap[id]?.name ?: id, best, latestForm)
            }.sortedByDescending { it.second }.take(8)
        }
        GymCard {
            Text("Strength & Form Overview", style = MaterialTheme.typography.titleMedium, color = GymColors.OnSurface)
            if (topLifts.isEmpty()) {
                Text(
                    "Log workouts or import your Hevy / Strong / FitNotes CSV below to populate RPE-adjusted e1RM curves, muscle fatigue, and structural balance.",
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant
                )
            } else {
                topLifts.forEach { (name, e1rm, form) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(GymColors.SurfaceContainerLow)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(name, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = GymColors.OnSurface)
                            Text("Est. 1RM ${fmtWeight(e1rm)} kg", style = GymMono.XSmall, color = GymColors.Primary)
                        }
                        if (form != null) {
                            ScoreRing(score = form, size = 38.dp, strokeWidth = 3.5.dp)
                        }
                    }
                }
            }
        }

        // Data Portability & Offline AI Plan Bridge
        GymCard {
            Text("Import, Backup & Offline AI Plan", style = MaterialTheme.typography.titleMedium, color = GymColors.OnSurface)
            Text(
                "Bring history from Hevy, Strong, FitNotes, or openGym — fuzzy matched to GymCoach's library.",
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
            GymPrimaryButton(
                text = "Import CSV (Hevy / Strong / FitNotes)",
                icon = GymIcons.Add,
                onClick = { showCsvDialog = true },
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GymSecondaryButton(
                    text = "AI Plan Bridge",
                    icon = GymIcons.AiSparkle,
                    onClick = { showPlanBridge = true },
                    modifier = Modifier.weight(1f)
                )
                GymSecondaryButton(
                    text = "Copy Backup",
                    icon = GymIcons.Copy,
                    onClick = {
                        val json = WorkoutStore.exportJson(state)
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("gymcoach_backup", json))
                        Toast.makeText(context, "Copied backup JSON (${json.length} chars)", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    if (showCsvDialog) {
        CsvImportDialog(
            catalog = catalog,
            onDismiss = { showCsvDialog = false },
            onConfirm = { sessions ->
                onImportSessions(sessions)
                showCsvDialog = false
            }
        )
    }

    if (showPlanBridge) {
        OfflinePlanBridgeDialog(
            place = state.activePlace(),
            catalog = catalog,
            onDismiss = { showPlanBridge = false },
            onAddRoutine = {
                onAddRoutine(it)
                showPlanBridge = false
            }
        )
    }
}

private fun recoveryColor(status: RecoveryStatus): Color = when (status) {
    RecoveryStatus.READY -> GymColors.Primary
    RecoveryStatus.RECOVERING -> GymColors.Warning
    RecoveryStatus.FATIGUED -> GymColors.Error
}

@Composable
private fun MuscleBodyCanvas(
    showFront: Boolean,
    recovery: RecoverySnapshot,
    selectedMuscle: MuscleGroup
) {
    fun col(m: MuscleGroup): Color = recoveryColor(recovery.byMuscle[m]?.status ?: RecoveryStatus.READY)
        .copy(alpha = if (m == selectedMuscle) 1f else 0.72f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(210.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(GymColors.SurfaceContainerLowest),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(width = 160.dp, height = 192.dp)) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            // Head silhouette
            drawCircle(color = GymColors.SurfaceContainerHighest, radius = 14f * (w / 160f), center = Offset(cx, h * 0.10f))
            if (showFront) {
                // Chest
                drawRoundRect(col(MuscleGroup.CHEST), Offset(cx - 28, h * 0.21f), Size(56f, 26f), CornerRadius(8f))
                // Front & Side Delts
                drawRoundRect(col(MuscleGroup.FRONT_DELTS), Offset(cx - 46, h * 0.20f), Size(16f, 20f), CornerRadius(6f))
                drawRoundRect(col(MuscleGroup.FRONT_DELTS), Offset(cx + 30, h * 0.20f), Size(16f, 20f), CornerRadius(6f))
                drawRoundRect(col(MuscleGroup.SIDE_DELTS), Offset(cx - 52, h * 0.25f), Size(8f, 16f), CornerRadius(4f))
                drawRoundRect(col(MuscleGroup.SIDE_DELTS), Offset(cx + 44, h * 0.25f), Size(8f, 16f), CornerRadius(4f))
                // Biceps & Forearms
                drawRoundRect(col(MuscleGroup.BICEPS), Offset(cx - 50, h * 0.34f), Size(13f, 24f), CornerRadius(5f))
                drawRoundRect(col(MuscleGroup.BICEPS), Offset(cx + 37, h * 0.34f), Size(13f, 24f), CornerRadius(5f))
                drawRoundRect(col(MuscleGroup.FOREARMS), Offset(cx - 52, h * 0.48f), Size(11f, 24f), CornerRadius(5f))
                drawRoundRect(col(MuscleGroup.FOREARMS), Offset(cx + 41, h * 0.48f), Size(11f, 24f), CornerRadius(5f))
                // Abs
                drawRoundRect(col(MuscleGroup.ABS), Offset(cx - 18, h * 0.37f), Size(36f, 36f), CornerRadius(6f))
                // Quads & Adductors
                drawRoundRect(col(MuscleGroup.QUADS), Offset(cx - 29, h * 0.58f), Size(22f, 40f), CornerRadius(8f))
                drawRoundRect(col(MuscleGroup.QUADS), Offset(cx + 7, h * 0.58f), Size(22f, 40f), CornerRadius(8f))
                drawRoundRect(col(MuscleGroup.ADDUCTORS), Offset(cx - 6, h * 0.59f), Size(12f, 26f), CornerRadius(4f))
                // Tibialis
                drawRoundRect(col(MuscleGroup.TIBIALIS), Offset(cx - 24, h * 0.81f), Size(14f, 30f), CornerRadius(5f))
                drawRoundRect(col(MuscleGroup.TIBIALIS), Offset(cx + 10, h * 0.81f), Size(14f, 30f), CornerRadius(5f))
            } else {
                // Traps & Rear Delts
                drawRoundRect(col(MuscleGroup.TRAPS), Offset(cx - 22, h * 0.18f), Size(44f, 12f), CornerRadius(5f))
                drawRoundRect(col(MuscleGroup.REAR_DELTS), Offset(cx - 46, h * 0.21f), Size(16f, 18f), CornerRadius(6f))
                drawRoundRect(col(MuscleGroup.REAR_DELTS), Offset(cx + 30, h * 0.21f), Size(16f, 18f), CornerRadius(6f))
                // Upper Back & Lats
                drawRoundRect(col(MuscleGroup.UPPER_BACK), Offset(cx - 24, h * 0.25f), Size(48f, 18f), CornerRadius(6f))
                drawRoundRect(col(MuscleGroup.LATS), Offset(cx - 32, h * 0.34f), Size(20f, 24f), CornerRadius(6f))
                drawRoundRect(col(MuscleGroup.LATS), Offset(cx + 12, h * 0.34f), Size(20f, 24f), CornerRadius(6f))
                // Triceps
                drawRoundRect(col(MuscleGroup.TRICEPS), Offset(cx - 50, h * 0.34f), Size(13f, 24f), CornerRadius(5f))
                drawRoundRect(col(MuscleGroup.TRICEPS), Offset(cx + 37, h * 0.34f), Size(13f, 24f), CornerRadius(5f))
                // Lower Back
                drawRoundRect(col(MuscleGroup.LOWER_BACK), Offset(cx - 14, h * 0.43f), Size(28f, 18f), CornerRadius(5f))
                // Glutes
                drawRoundRect(col(MuscleGroup.GLUTES), Offset(cx - 28, h * 0.53f), Size(56f, 22f), CornerRadius(9f))
                // Hamstrings
                drawRoundRect(col(MuscleGroup.HAMSTRINGS), Offset(cx - 28, h * 0.66f), Size(22f, 30f), CornerRadius(7f))
                drawRoundRect(col(MuscleGroup.HAMSTRINGS), Offset(cx + 6, h * 0.66f), Size(22f, 30f), CornerRadius(7f))
                // Calves
                drawRoundRect(col(MuscleGroup.CALVES), Offset(cx - 25, h * 0.82f), Size(16f, 28f), CornerRadius(6f))
                drawRoundRect(col(MuscleGroup.CALVES), Offset(cx + 9, h * 0.82f), Size(16f, 28f), CornerRadius(6f))
            }
        }
    }
}

@Composable
private fun CsvImportDialog(
    catalog: List<ExerciseDef>,
    onDismiss: () -> Unit,
    onConfirm: (List<WorkoutSession>) -> Unit
) {
    var csvText by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<CsvImportResult?>(null) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        GymCard(containerColor = GymColors.SurfaceContainer, modifier = Modifier.fillMaxWidth(0.94f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Import Workout CSV", style = MaterialTheme.typography.titleLarge, color = GymColors.OnSurface)
                GymIconCircleButton(icon = GymIcons.Close, contentDescription = "Close", onClick = onDismiss, size = 32.dp)
            }
            Text("Paste CSV from Hevy, Strong, FitNotes, or openGym:", style = MaterialTheme.typography.bodySmall, color = GymColors.OnSurfaceVariant)
            OutlinedTextField(
                value = csvText,
                onValueChange = { csvText = it; preview = null },
                minLines = 5,
                maxLines = 9,
                placeholder = { Text("Date,Workout Name,Exercise Name,Weight,Reps,RPE") },
                modifier = Modifier.fillMaxWidth()
            )
            GymSecondaryButton(
                text = "Parse Preview",
                onClick = { preview = MultiFormatCsvImporter.parseCsv(csvText, catalog) },
                enabled = csvText.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            )
            preview?.let { res ->
                StatusBanner(
                    text = "Format: ${res.formatDetected} • ${res.sessions.size} workouts • ${res.importedSets} sets matched" +
                        if (res.unmatchedNames.isNotEmpty()) " (${res.unmatchedNames.size} skipped)" else "",
                    tone = if (res.sessions.isNotEmpty()) BannerTone.SUCCESS else BannerTone.WARNING
                )
                if (res.sessions.isNotEmpty()) {
                    GymPrimaryButton(
                        text = "Import ${res.sessions.size} Workouts",
                        onClick = { onConfirm(res.sessions) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun OfflinePlanBridgeDialog(
    place: GymPlace,
    catalog: List<ExerciseDef>,
    onDismiss: () -> Unit,
    onAddRoutine: (RoutineTemplate) -> Unit
) {
    val context = LocalContext.current
    var pasted by remember { mutableStateOf("") }
    var parsed by remember { mutableStateOf<ParsedPlanResult?>(null) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        GymCard(containerColor = GymColors.SurfaceContainer, modifier = Modifier.fillMaxWidth(0.94f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Offline AI Plan Bridge", style = MaterialTheme.typography.titleLarge, color = GymColors.OnSurface)
                GymIconCircleButton(icon = GymIcons.Close, contentDescription = "Close", onClick = onDismiss, size = 32.dp)
            }
            Text(
                "Zero API key needed: copy your equipment prompt, ask ChatGPT / Claude / Gemini, and paste the routine back here.",
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
            GymSecondaryButton(
                text = "1. Copy Equipment Prompt",
                icon = GymIcons.Copy,
                onClick = {
                    val prompt = OfflinePlanBridge.buildPrompt(place, catalog)
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("gymcoach_ai_prompt", prompt))
                    Toast.makeText(context, "Prompt copied — paste into any AI chat!", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = pasted,
                onValueChange = { pasted = it; parsed = null },
                minLines = 5,
                maxLines = 9,
                label = { Text("2. Paste Routine Reply") },
                placeholder = { Text("Routine: Upper A\n- Barbell Bench Press | 3x6-10\n- Pull-Up | 3x6-12") },
                modifier = Modifier.fillMaxWidth()
            )
            GymSecondaryButton(
                text = "Parse Routine",
                onClick = { parsed = OfflinePlanBridge.parsePastedPlan(pasted, catalog) },
                enabled = pasted.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            )
            parsed?.let { p ->
                val r = p.routine
                if (r != null) {
                    StatusBanner(
                        text = "Matched ${p.matchedCount} exercise(s) for \"${r.name}\"" +
                            if (p.unmatchedNames.isNotEmpty()) " • Unmatched: ${p.unmatchedNames.joinToString(", ")}" else "",
                        tone = BannerTone.SUCCESS
                    )
                    GymPrimaryButton(
                        text = "Add Routine to Train",
                        onClick = { onAddRoutine(r) },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    StatusBanner(
                        text = "Could not match any exercises. Try lines like: - Barbell Squat | 3x5-8",
                        tone = BannerTone.WARNING
                    )
                }
            }
        }
    }
}

@Composable
private fun ConsistencyHeatmapCard(history: List<WorkoutSession>) {
    val now = System.currentTimeMillis()
    val dayMs = 86_400_000L
    val countsByDayAgo = remember(history) {
        val map = mutableMapOf<Int, Int>()
        history.forEach { s ->
            val daysAgo = ((now - s.startedAtMs) / dayMs).toInt()
            if (daysAgo in 0..83) map[daysAgo] = (map[daysAgo] ?: 0) + 1
        }
        map
    }
    val trainedDays = countsByDayAgo.keys.size
    GymCard(containerColor = GymColors.SurfaceContainerLow) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("12-Week Consistency", style = MaterialTheme.typography.titleMedium, color = GymColors.OnSurface)
            Text("$trainedDays active days", style = GymMono.XSmall, color = GymColors.Primary)
        }
        // 12 columns (weeks) x 7 rows (days)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (week in 11 downTo 0) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (day in 6 downTo 0) {
                        val daysAgo = week * 7 + day
                        val count = countsByDayAgo[daysAgo] ?: 0
                        val cellColor = when {
                            count >= 2 -> GymColors.Primary
                            count == 1 -> GymColors.Primary.copy(alpha = 0.65f)
                            else -> GymColors.SurfaceContainerHighest
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(3.dp))
                                .background(cellColor)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DualAxisTrendChart(points: List<Pair<Double, Int?>>) {
    if (points.size < 2) {
        Text(
            "Log at least 2 sessions of this lift to render e1RM + Form curves.",
            style = MaterialTheme.typography.bodySmall,
            color = GymColors.OnSurfaceVariant
        )
        return
    }
    val minW = points.minOf { it.first }
    val maxW = points.maxOf { it.first }.let { if (it - minW < 1.0) minW + 10.0 else it }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("● e1RM (${fmtWeight(minW)}–${fmtWeight(maxW)} kg)", style = GymMono.XSmall, color = GymColors.Primary)
            Text("● Form (0–100)", style = GymMono.XSmall, color = GymColors.Warning)
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(GymColors.SurfaceContainerLowest)
                .padding(12.dp)
        ) {
            val w = size.width
            val h = size.height
            val stepX = w / (points.size - 1).coerceAtLeast(1)

            val ePath = Path()
            points.forEachIndexed { i, (e1rm, _) ->
                val x = i * stepX
                val y = h - (((e1rm - minW) / (maxW - minW)).toFloat() * h)
                if (i == 0) ePath.moveTo(x, y) else ePath.lineTo(x, y)
                drawCircle(GymColors.Primary, radius = 4f, center = Offset(x, y))
            }
            drawPath(ePath, color = GymColors.Primary, style = Stroke(width = 3f))

            val fPts = points.mapIndexedNotNull { i, (_, f) -> f?.let { i to it } }
            if (fPts.size >= 2) {
                val fPath = Path()
                fPts.forEachIndexed { k, (i, score) ->
                    val x = i * stepX
                    val y = h - ((score.coerceIn(0, 100) / 100f) * h)
                    if (k == 0) fPath.moveTo(x, y) else fPath.lineTo(x, y)
                    drawCircle(GymColors.Warning, radius = 3.5f, center = Offset(x, y))
                }
                drawPath(fPath, color = GymColors.Warning, style = Stroke(width = 2.5f))
            }
        }
    }
}
