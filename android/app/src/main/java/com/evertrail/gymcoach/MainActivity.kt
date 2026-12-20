package com.evertrail.gymcoach

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.gymcoach.capture.LiveCaptureScreen
import com.evertrail.gymcoach.llm.LlmCoachClient
import com.evertrail.gymcoach.llm.LlmCoachResponse
import com.evertrail.gymcoach.pose.AccelMode
import com.evertrail.gymcoach.pose.BackendKind
import com.evertrail.gymcoach.profile.BodyProfile
import com.evertrail.gymcoach.profile.BodyProfileStore
import com.evertrail.gymcoach.profile.BodyScanProcessor
import com.evertrail.gymcoach.reference.CustomExerciseScreen
import com.evertrail.gymcoach.trainer.Exercises
import com.evertrail.gymcoach.video.BenchmarkMetrics
import com.evertrail.gymcoach.video.WorkoutRunOutput
import com.evertrail.gymcoach.video.VideoBenchmarkRunner
import kotlinx.coroutines.launch
import java.util.Locale

private val SKELETON_BONES = listOf(
    5 to 6, 5 to 7, 7 to 9, 6 to 8, 8 to 10,
    5 to 11, 6 to 12, 11 to 12,
    11 to 13, 13 to 15, 12 to 14, 14 to 16,
    0 to 5, 0 to 6
)

data class HistoryRow(
    val bench: BenchmarkMetrics,
    val exercise: String,
    val angleMode: String,
    val reps: Int,
    val score: Int?
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    GymCoachScreen()
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GymCoachScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val hasEnvKey = remember { BuildConfig.DEEPSEEK_API_KEY.isNotBlank() }
    var bodyProfile by remember { mutableStateOf<BodyProfile?>(null) }
    var showScanPanel by remember { mutableStateOf(false) }
    var splitScanMode by remember { mutableStateOf(false) }
    var scanFullUri by remember { mutableStateOf<Uri?>(null) }
    var scanUpperUri by remember { mutableStateOf<Uri?>(null) }
    var scanLowerUri by remember { mutableStateOf<Uri?>(null) }
    var scanRunning by remember { mutableStateOf(false) }
    var scanStatus by remember { mutableStateOf("") }

    var videoUri by remember { mutableStateOf<Uri?>(null) }
    var heightText by remember { mutableStateOf("175") }
    var exercise by remember { mutableStateOf("auto") }
    var backend by remember { mutableStateOf(BackendKind.MEDIAPIPE_FULL) }
    var accel by remember { mutableStateOf(AccelMode.GPU) }

    LaunchedEffect(Unit) {
        val loaded = BodyProfileStore.load(context)
        if (loaded != null) {
            bodyProfile = loaded
            heightText = loaded.heightCm.toInt().toString()
        }
    }

    val scanFullPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) { scanFullUri = uri; scanStatus = "Full-body scan clip selected." }
    }
    val scanUpperPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) { scanUpperUri = uri; scanStatus = "Upper-body clip selected." }
    }
    val scanLowerPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) { scanLowerUri = uri; scanStatus = "Lower-body clip selected." }
    }

    var showOverrides by remember { mutableStateOf(false) }
    var overridesText by remember { mutableStateOf("") }

    var running by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("Pick a gym video from your gallery to benchmark.") }
    var progress by remember { mutableStateOf(0f) }
    var errorText by remember { mutableStateOf<String?>(null) }

    var output by remember { mutableStateOf<WorkoutRunOutput?>(null) }
    val history = remember { mutableStateListOf<HistoryRow>() }
    var snapIndex by remember { mutableStateOf(0) }

    var deepseekKey by remember { mutableStateOf(BuildConfig.DEEPSEEK_API_KEY) }
    var llmLoading by remember { mutableStateOf(false) }
    var llmResp by remember { mutableStateOf<LlmCoachResponse?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            videoUri = uri
            errorText = null
            statusText = "Video selected. Pick a backend & tap Run Benchmark."
        }
    }

    val exerciseOptions = remember { listOf("auto") + Exercises.PRESETS.keys.toList() }
    var selectedTab by remember { mutableStateOf(0) }

    Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
        TabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Gallery", fontWeight = FontWeight.SemiBold, fontSize = 13.sp) }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Live Camera", fontWeight = FontWeight.SemiBold, fontSize = 13.sp) }
            )
            Tab(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                text = { Text("Custom (DTW)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp) }
            )
        }

        if (selectedTab == 2) {
            CustomExerciseScreen(
                heightCm = heightText.toDoubleOrNull() ?: 175.0,
                backendKind = backend,
                accelMode = accel,
                profile = bodyProfile,
                deepseekKey = deepseekKey
            )
        } else if (selectedTab == 1) {
            LiveCaptureScreen(
                exerciseKey = exercise,
                heightCm = heightText.toDoubleOrNull() ?: 175.0,
                backendKind = backend,
                accelMode = accel,
                profile = bodyProfile,
                overridesJson = overridesText.takeIf { it.isNotBlank() },
                onExerciseChange = { exercise = it },
                onSetFinished = { res ->
                    output = res
                    snapIndex = 0
                    llmResp = null
                    history.add(
                        0,
                        HistoryRow(
                            bench = res.benchmark,
                            exercise = res.result.exercise,
                            angleMode = res.result.angleMode,
                            reps = res.result.reps.size,
                            score = res.result.summary.score
                        )
                    )
                    statusText = "Live set scored! (${res.result.reps.size} reps)"
                    selectedTab = 0
                },
                onBack = { selectedTab = 0 }
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("GymCoach", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(
                    "On-device biomechanics • Body Scan • 10 Lifts • Custom DTW • AI Coach",
                    fontSize = 12.sp, color = Color.LightGray
                )

        // 0. One-Time Body Scan Card
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val activeProf = bodyProfile
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showScanPanel = !showScanPanel },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (activeProf != null) "Body Profile Active ✓" else "One-Time Body Scan (recommended)",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = if (activeProf != null) Color(0xFF69F0AE) else Color(0xFFFFD166)
                    )
                    Text(if (showScanPanel) "Hide" else if (activeProf != null) "Re-scan" else "Setup", fontSize = 12.sp, color = Color(0xFF90CAF9))
                }
                if (activeProf != null) {
                    Text(activeProf.summaryLine(), fontSize = 11.sp, color = Color.LightGray)
                }
                if (showScanPanel) {
                    Text(
                        "Stand facing front (~2s) then sideways (~2s). Stores numbers only — no photos saved.",
                        fontSize = 11.sp, color = Color.LightGray
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !splitScanMode,
                            onClick = { splitScanMode = false },
                            label = { Text("Full Body (5s)", fontSize = 12.sp) }
                        )
                        FilterChip(
                            selected = splitScanMode,
                            onClick = { splitScanMode = true },
                            label = { Text("Small-Room Split", fontSize = 12.sp) }
                        )
                    }
                    if (!splitScanMode) {
                        OutlinedButton(
                            onClick = { scanFullPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                            enabled = !scanRunning && !running
                        ) {
                            Text(if (scanFullUri == null) "Pick Full-Body Clip" else "Full-Body Clip ✓")
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { scanUpperPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                                enabled = !scanRunning && !running
                            ) {
                                Text(if (scanUpperUri == null) "Upper Clip" else "Upper ✓")
                            }
                            OutlinedButton(
                                onClick = { scanLowerPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                                enabled = !scanRunning && !running
                            ) {
                                Text(if (scanLowerUri == null) "Lower Clip" else "Lower ✓")
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val canRunScan = if (!splitScanMode) scanFullUri != null else (scanUpperUri != null && scanLowerUri != null)
                        Button(
                            onClick = {
                                val h = heightText.toDoubleOrNull() ?: 175.0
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
                                        showScanPanel = false
                                    } catch (e: Exception) {
                                        scanStatus = "Scan failed: ${e.message}"
                                    } finally {
                                        scanRunning = false
                                    }
                                }
                            },
                            enabled = canRunScan && !scanRunning && !running
                        ) {
                            Text(if (scanRunning) "Scanning..." else "Run Body Scan")
                        }
                        if (activeProf != null) {
                            TextButton(
                                onClick = {
                                    BodyProfileStore.clear(context)
                                    bodyProfile = null
                                    scanStatus = "Body profile cleared."
                                },
                                enabled = !scanRunning
                            ) {
                                Text("Clear")
                            }
                        }
                    }
                    if (scanStatus.isNotBlank()) {
                        Text(scanStatus, fontSize = 11.sp, color = Color.LightGray)
                    }
                }
            }
        }

        // 1. Video Picker + Height
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                enabled = !running
            ) {
                Text(if (videoUri == null) "Pick Gym Video" else "Change Video")
            }
            OutlinedTextField(
                value = heightText,
                onValueChange = { heightText = it },
                label = { Text("Height (cm)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.width(120.dp)
            )
        }

        // 2. Exercise Selector (all 10 exercises + auto)
        Text("Exercise (${Exercises.PRESETS.size} presets)", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            exerciseOptions.forEach { ex ->
                FilterChip(
                    selected = exercise == ex,
                    onClick = { exercise = ex },
                    label = { Text(ex, fontSize = 12.sp) }
                )
            }
        }

        // 3. Pose Backend + Hardware Accelerator
        Text("Pose Model", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            BackendKind.entries.forEach { kind ->
                FilterChip(
                    selected = backend == kind,
                    onClick = { backend = kind },
                    label = { Text(kind.label, fontSize = 13.sp) }
                )
            }
        }

        Text("Hardware Accelerator", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AccelMode.entries.forEach { m ->
                FilterChip(
                    selected = accel == m,
                    onClick = { accel = m },
                    label = { Text(m.label) }
                )
            }
        }

        // Collapsible Advanced Parameter Overrides (JSON)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp)) {
                Text(
                    if (showOverrides) "▼ Advanced Overrides (JSON)" else "▶ Advanced Overrides (JSON)",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showOverrides = !showOverrides }
                        .padding(vertical = 2.dp)
                )
                if (showOverrides) {
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = overridesText,
                        onValueChange = { overridesText = it },
                        label = { Text("Optional threshold overrides") },
                        placeholder = { Text("""{"curl": {"items": {"no_swing": {"good": 3, "bad": 10}}}}""", fontSize = 11.sp) },
                        minLines = 3,
                        maxLines = 6,
                        textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // 4. Run Button + Progress
        Button(
            onClick = {
                val uri = videoUri ?: return@Button
                val h = heightText.toDoubleOrNull() ?: 175.0
                running = true
                errorText = null
                llmResp = null
                progress = 0.02f
                scope.launch {
                    try {
                        val res = VideoBenchmarkRunner.run(
                            context = context,
                            videoUri = uri,
                            heightCm = h,
                            exercise = exercise,
                            backendKind = backend,
                            accelMode = accel,
                            overridesJson = overridesText.takeIf { it.isNotBlank() },
                            profile = bodyProfile,
                            onProgress = { msg, p -> statusText = msg; progress = p }
                        )
                        output = res
                        snapIndex = 0
                        history.add(
                            0,
                            HistoryRow(
                                bench = res.benchmark,
                                exercise = res.result.exercise,
                                angleMode = res.result.angleMode,
                                reps = res.result.reps.size,
                                score = res.result.summary.score
                            )
                        )
                    } catch (e: Exception) {
                        errorText = "${e.javaClass.simpleName}: ${e.message}"
                        statusText = "Failed"
                    } finally {
                        running = false
                    }
                }
            },
            enabled = videoUri != null && !running,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (running) "Running..." else "Run On-Device Benchmark")
        }

        if (running) {
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        }
        Text(statusText, fontSize = 12.sp, color = Color.LightGray)
        errorText?.let {
            Text(it, color = Color(0xFFFF6B6B), fontSize = 13.sp)
        }

        // 5. Side-by-side Benchmark Comparison History
        if (history.isNotEmpty()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Benchmark Comparison (Same Video)", fontWeight = FontWeight.Bold)
                    history.forEach { row ->
                        val b = row.bench
                        Text(
                            String.format(
                                Locale.US,
                                "• %s | %s | %s\n   Pose: %.1f ms/f (%.1f fps) | Decode: %dms | Math: %dms | Total: %.1fs | %s: %d reps (%s/100)",
                                b.backendLabel.substringBefore(" ("),
                                b.activeAccel,
                                row.angleMode,
                                b.avgPoseMsPerFrame,
                                b.effectivePoseFps,
                                b.decodeMs,
                                b.mathMs,
                                b.totalMs / 1000.0,
                                row.exercise,
                                row.reps,
                                row.score?.toString() ?: "--"
                            ),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }

        // 6. Latest Workout Results + Skeleton Preview + DeepSeek Coach
        output?.let { out ->
            val r = out.result
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "${r.label} — ${r.reps.size} reps | Set Score: ${r.summary.score ?: "--"}/100",
                        fontWeight = FontWeight.Bold, fontSize = 16.sp
                    )
                    Text(
                        "View: ${r.view} | Side: ${r.side} | Angles: ${r.angleMode} | Scale: ${String.format(Locale.US, "%.3f", r.calibration.cmPerPx)} cm/px (${r.calibration.method})",
                        fontSize = 12.sp, color = Color.LightGray
                    )
                    val yawTxt = r.cameraYawErrorDeg?.let { String.format(Locale.US, "~%.0f°", it) } ?: "--"
                    val yawColor = if ((r.cameraYawErrorDeg ?: 0.0) <= 25.0) Color(0xFF69F0AE) else Color(0xFFFF9F1C)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            "Profile: ${if (r.profileUsed) "Active ✓" else "Off"}",
                            fontSize = 11.sp,
                            color = if (r.profileUsed) Color(0xFF69F0AE) else Color.LightGray
                        )
                        Text("Yaw off ${r.view}: $yawTxt", fontSize = 11.sp, color = yawColor)
                        Text("Outliers fixed: ${r.sanitizedOutliers}", fontSize = 11.sp, color = Color.LightGray)
                    }
                    r.anatomyAdjustments.forEach { adj ->
                        Text("↳ $adj", fontSize = 11.sp, color = Color(0xFF69F0AE))
                    }
                    r.summary.fixFirst?.let {
                        Text("Fix first: $it", color = Color(0xFFFFD166), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    if (r.notMeasured.isNotEmpty()) {
                        Text("Not measured (skipped safely):", fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = Color(0xFF90CAF9))
                        r.notMeasured.forEach { nm ->
                            Text("  • ${nm.label}: ${nm.reason}", fontSize = 11.sp, color = Color(0xFF90CAF9))
                        }
                    }
                    r.warnings.forEach { w ->
                        Text("⚠ $w", color = Color(0xFFFF9F1C), fontSize = 12.sp)
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    r.reps.forEachIndexed { idx, rep ->
                        val lift = rep.metrics["lift_s"]?.let { String.format(Locale.US, "%.1fs", it) } ?: "--"
                        val lower = rep.metrics["lower_s"]?.let { String.format(Locale.US, "%.1fs", it) } ?: "--"
                        Text(
                            "Rep ${idx + 1}: ${rep.score ?: "--"}/100 (lift $lift, lower $lower) — ${rep.topFix ?: "Good rep"}",
                            fontSize = 12.sp
                        )
                    }
                }
            }

            // Skeleton preview scrubber
            if (out.snapshots.isNotEmpty()) {
                val safeIdx = snapIndex.coerceIn(0, out.snapshots.lastIndex)
                val snap = out.snapshots[safeIdx]
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Skeleton Alignment Check — ${snap.label}", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        val aspect = snap.bitmap.width.toFloat() / snap.bitmap.height.toFloat().coerceAtLeast(1f)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(aspect.coerceIn(0.45f, 1.8f))
                                .background(Color.Black, RoundedCornerShape(8.dp))
                        ) {
                            Image(
                                bitmap = snap.bitmap.asImageBitmap(),
                                contentDescription = "Pose frame",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val t = snap.frameIndex.coerceIn(0, r.track.size - 1)
                                val sx = size.width / snap.bitmap.width.toFloat()
                                val sy = size.height / snap.bitmap.height.toFloat()
                                val xs = r.track.x[t]; val ys = r.track.y[t]
                                for ((a, b) in SKELETON_BONES) {
                                    if (xs[a].isFinite() && ys[a].isFinite() && xs[b].isFinite() && ys[b].isFinite()) {
                                        drawLine(
                                            color = Color.Cyan,
                                            start = Offset(xs[a].toFloat() * sx, ys[a].toFloat() * sy),
                                            end = Offset(xs[b].toFloat() * sx, ys[b].toFloat() * sy),
                                            strokeWidth = 5f
                                        )
                                    }
                                }
                                for (j in 0 until 17) {
                                    if (xs[j].isFinite() && ys[j].isFinite()) {
                                        drawCircle(
                                            color = Color.Yellow,
                                            radius = 7f,
                                            center = Offset(xs[j].toFloat() * sx, ys[j].toFloat() * sy)
                                        )
                                    }
                                }
                            }
                        }
                        if (out.snapshots.size > 1) {
                            Slider(
                                value = safeIdx.toFloat(),
                                onValueChange = { snapIndex = it.toInt() },
                                valueRange = 0f..out.snapshots.lastIndex.toFloat(),
                                steps = (out.snapshots.size - 2).coerceAtLeast(0)
                            )
                        }
                    }
                }
            }

            // DeepSeek AI Coach Card + Number Hallucination Validator
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val kb = out.jsonString.toByteArray().size / 1024.0
                    Text(
                        String.format(Locale.US, "DeepSeek AI Coach (%.1f KB local JSON)", kb),
                        fontWeight = FontWeight.Bold
                    )
                    if (hasEnvKey) {
                        Text(
                            "API key loaded from DEEPSEEK_API_KEY env ✓",
                            fontSize = 12.sp,
                            color = Color(0xFF69F0AE)
                        )
                    } else {
                        OutlinedTextField(
                            value = deepseekKey,
                            onValueChange = { deepseekKey = it },
                            label = { Text("DeepSeek API Key") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            "Tip: export DEEPSEEK_API_KEY=... before building to bake it in via BuildConfig.",
                            fontSize = 11.sp,
                            color = Color.LightGray
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                llmLoading = true
                                scope.launch {
                                    try {
                                        llmResp = LlmCoachClient.askDeepSeek(deepseekKey, out.jsonString)
                                    } finally {
                                        llmLoading = false
                                    }
                                }
                            },
                            enabled = deepseekKey.isNotBlank() && !llmLoading
                        ) {
                            Text(if (llmLoading) "Asking..." else "Ask DeepSeek Coach")
                        }
                        OutlinedButton(onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("workout_json", out.jsonString))
                            Toast.makeText(context, "Copied JSON (${out.jsonString.length} chars)", Toast.LENGTH_SHORT).show()
                        }) {
                            Text("Copy JSON")
                        }
                    }

                    llmResp?.let { resp ->
                        val badgeColor = if (resp.validationProblems.isEmpty() && !resp.usedFallback) {
                            Color(0xFF69F0AE)
                        } else Color(0xFFFFD166)
                        val badgeText = when {
                            resp.usedFallback -> "Fallback template report (LLM unavailable)"
                            resp.validationProblems.isEmpty() -> "✓ All numbers verified"
                            else -> "⚠ Validator flags: ${resp.validationProblems.joinToString("; ")}"
                        }
                        Text(
                            "Latency: ${resp.latencyMs} ms | Payload: ${resp.payloadBytes} bytes",
                            fontSize = 11.sp, color = Color.LightGray
                        )
                        Text(badgeText, fontSize = 12.sp, color = badgeColor, fontWeight = FontWeight.SemiBold)
                        HorizontalDivider()
                        val cr = resp.report
                        if (cr.summary.isNotBlank()) {
                            Text(cr.summary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        }
                        cr.fixes.forEachIndexed { idx, fx ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color(0x22FFFFFF), RoundedCornerShape(8.dp))
                                    .padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text("${idx + 1}. ${fx.title}", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                if (fx.why.isNotBlank()) Text(fx.why, fontSize = 12.sp)
                                if (fx.cue.isNotBlank()) Text("Cue: ${fx.cue}", fontSize = 12.sp, color = Color(0xFFFFD166))
                                if (fx.drill.isNotBlank()) Text("Drill: ${fx.drill}", fontSize = 12.sp, color = Color(0xFF90CAF9))
                                if (fx.evidence.isNotEmpty()) {
                                    val evStr = fx.evidence.joinToString(", ") { "${it.metric}=${it.value}" }
                                    Text("Evidence: $evStr", fontSize = 10.sp, color = Color.LightGray, fontFamily = FontFamily.Monospace)
                                }
                            }
                        }
                        if (cr.goodNews.isNotBlank()) {
                            Text("Good news: ${cr.goodNews}", fontSize = 12.sp, color = Color(0xFF69F0AE))
                        }
                        if (cr.notMeasuredNote.isNotBlank()) {
                            Text("Not measured: ${cr.notMeasuredNote}", fontSize = 12.sp, color = Color(0xFF90CAF9))
                        }
                        if (cr.safetyNote.isNotBlank()) {
                            Text(cr.safetyNote, fontSize = 11.sp, fontStyle = FontStyle.Italic, color = Color.LightGray)
                        }
                    }
                }
            }
        }
            }
        }
    }
}
