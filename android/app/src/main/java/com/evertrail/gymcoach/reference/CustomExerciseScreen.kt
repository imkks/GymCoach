package com.evertrail.gymcoach.reference

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.gymcoach.llm.LlmCoachClient
import com.evertrail.gymcoach.llm.LlmCoachResponse
import com.evertrail.gymcoach.pose.AccelMode
import com.evertrail.gymcoach.pose.BackendKind
import com.evertrail.gymcoach.profile.BodyProfile
import com.evertrail.gymcoach.video.CustomWorkoutOutput
import com.evertrail.gymcoach.video.VideoBenchmarkRunner
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomExerciseScreen(
    heightCm: Double,
    backendKind: BackendKind,
    accelMode: AccelMode,
    profile: BodyProfile?,
    deepseekKey: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var templates by remember { mutableStateOf<List<ReferenceTemplate>>(emptyList()) }
    var selectedTemplate by remember { mutableStateOf<ReferenceTemplate?>(null) }

    var exName by remember { mutableStateOf("") }
    var viewMode by remember { mutableStateOf("auto") }
    var toleranceDeg by remember { mutableStateOf(14f) }
    var refVideoUri by remember { mutableStateOf<Uri?>(null) }
    var refBusy by remember { mutableStateOf(false) }
    var refStatus by remember { mutableStateOf("Pick a clean 2–5 rep demo clip to create a custom exercise.") }

    var userVideoUri by remember { mutableStateOf<Uri?>(null) }
    var cmpBusy by remember { mutableStateOf(false) }
    var cmpProgress by remember { mutableStateOf(0f) }
    var cmpStatus by remember { mutableStateOf("") }
    var cmpOutput by remember { mutableStateOf<CustomWorkoutOutput?>(null) }

    var llmBusy by remember { mutableStateOf(false) }
    var llmResp by remember { mutableStateOf<LlmCoachResponse?>(null) }
    var localKey by remember(deepseekKey) { mutableStateOf(deepseekKey) }

    LaunchedEffect(Unit) {
        val loaded = ReferenceTemplateStore.listAll(context)
        templates = loaded
        selectedTemplate = loaded.firstOrNull()
    }

    val refPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) { refVideoUri = uri; refStatus = "Reference clip selected." }
    }
    val userPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) { userVideoUri = uri; cmpStatus = "User set clip selected." }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Custom Exercises (DTW)", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(
            "Add any exercise from 1 clean demo video — compared via Sakoe-Chiba DTW with ±tolerance band.",
            fontSize = 12.sp, color = Color.LightGray
        )

        // 1. Create Reference Template
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("1. Create Reference Template", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                OutlinedTextField(
                    value = exName,
                    onValueChange = { exName = it },
                    label = { Text("Exercise name (e.g. Face Pull)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("View:", fontSize = 12.sp, color = Color.LightGray)
                    listOf("auto", "side", "front").forEach { v ->
                        FilterChip(
                            selected = viewMode == v,
                            onClick = { viewMode = v },
                            label = { Text(v, fontSize = 12.sp) }
                        )
                    }
                }
                Text(
                    String.format(Locale.US, "Body-proportion tolerance: ±%.0f°", toleranceDeg),
                    fontSize = 12.sp, color = Color.LightGray
                )
                Slider(
                    value = toleranceDeg,
                    onValueChange = { toleranceDeg = it },
                    valueRange = 10f..20f
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { refPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                        enabled = !refBusy && !cmpBusy
                    ) {
                        Text(if (refVideoUri == null) "Pick Reference Video" else "Ref Video ✓")
                    }
                    Button(
                        onClick = {
                            val uri = refVideoUri ?: return@Button
                            refBusy = true
                            refStatus = "Extracting reference template..."
                            scope.launch {
                                try {
                                    val tr = VideoBenchmarkRunner.extractTrackOnly(
                                        context, uri, backendKind, accelMode
                                    ) { msg, _ -> refStatus = msg }
                                    val tpl = TemplateExtractor.extract(
                                        raw = tr,
                                        name = exName,
                                        heightCm = heightCm,
                                        profile = profile,
                                        cameraViewOverride = viewMode.takeIf { it != "auto" },
                                        toleranceDeg = toleranceDeg.toDouble()
                                    )
                                    ReferenceTemplateStore.save(context, tpl)
                                    templates = ReferenceTemplateStore.listAll(context)
                                    selectedTemplate = tpl
                                    refStatus = "Saved '${tpl.name}' (${tpl.refRepCount} ref reps, primary joint: ${tpl.primaryJoint})."
                                } catch (e: Exception) {
                                    refStatus = "Error: ${e.message}"
                                } finally {
                                    refBusy = false
                                }
                            }
                        },
                        enabled = refVideoUri != null && exName.isNotBlank() && !refBusy && !cmpBusy
                    ) {
                        Text(if (refBusy) "Extracting..." else "Extract & Save")
                    }
                }
                Text(refStatus, fontSize = 11.sp, color = Color.LightGray)
            }
        }

        // 2. Saved Templates
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("2. Saved Custom Templates (${templates.size})", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                if (templates.isEmpty()) {
                    Text("No custom templates saved yet.", fontSize = 12.sp, color = Color.LightGray)
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        templates.forEach { tpl ->
                            FilterChip(
                                selected = selectedTemplate?.id == tpl.id,
                                onClick = { selectedTemplate = tpl; cmpOutput = null; llmResp = null },
                                label = { Text(tpl.name, fontSize = 12.sp) }
                            )
                        }
                    }
                    selectedTemplate?.let { tpl ->
                        Text(
                            String.format(
                                Locale.US,
                                "View: %s | Joint: %s | Start: %s | Ref: %d reps (%.1fs up / %.1fs down) | ±%.0f°",
                                tpl.cameraView, tpl.primaryJoint, tpl.start,
                                tpl.refRepCount, tpl.avgLiftS, tpl.avgLowerS, tpl.toleranceDeg
                            ),
                            fontSize = 11.sp, color = Color.LightGray
                        )
                        Text(
                            "Top weights: ${tpl.topWeightedSummary()}",
                            fontSize = 11.sp, color = Color(0xFF90CAF9)
                        )
                        TextButton(
                            onClick = {
                                ReferenceTemplateStore.delete(context, tpl.id)
                                val updated = ReferenceTemplateStore.listAll(context)
                                templates = updated
                                selectedTemplate = updated.firstOrNull()
                                cmpOutput = null
                            }
                        ) {
                            Text("Delete '${tpl.name}'", color = Color(0xFFFF6B6B), fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // 3. Compare Your Set Against Selected Template
        selectedTemplate?.let { tpl ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("3. Compare Your Set vs '${tpl.name}'", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { userPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                            enabled = !cmpBusy && !refBusy
                        ) {
                            Text(if (userVideoUri == null) "Pick Your Video" else "Your Video ✓")
                        }
                        Button(
                            onClick = {
                                val uri = userVideoUri ?: return@Button
                                cmpBusy = true; cmpProgress = 0.02f; llmResp = null
                                scope.launch {
                                    try {
                                        val out = VideoBenchmarkRunner.runCustomTemplate(
                                            context = context,
                                            videoUri = uri,
                                            heightCm = heightCm,
                                            template = tpl,
                                            backendKind = backendKind,
                                            accelMode = accelMode,
                                            profile = profile,
                                            onProgress = { msg, p -> cmpStatus = msg; cmpProgress = p }
                                        )
                                        cmpOutput = out
                                    } catch (e: Exception) {
                                        cmpStatus = "Error: ${e.message}"
                                    } finally {
                                        cmpBusy = false
                                    }
                                }
                            },
                            enabled = userVideoUri != null && !cmpBusy && !refBusy
                        ) {
                            Text(if (cmpBusy) "Comparing..." else "Run DTW Compare")
                        }
                    }
                    if (cmpBusy) LinearProgressIndicator(progress = { cmpProgress }, modifier = Modifier.fillMaxWidth())
                    if (cmpStatus.isNotBlank()) Text(cmpStatus, fontSize = 11.sp, color = Color.LightGray)
                }
            }
        }

        // 4. DTW Results + DeepSeek Coach
        cmpOutput?.let { out ->
            val dtw = out.dtw
            val b = out.benchmark
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "${dtw.template.name.uppercase(Locale.US)} — ${dtw.reps.size} reps | Score: ${dtw.setScore ?: "--"}/100",
                        fontWeight = FontWeight.Bold, fontSize = 16.sp
                    )
                    Text(
                        String.format(
                            Locale.US,
                            "Pose: %.1f ms/f | DTW Math: %d ms | Angles: %s | Tol: ±%.0f°",
                            b.avgPoseMsPerFrame, b.mathMs, dtw.angleMode, dtw.template.toleranceDeg
                        ),
                        fontSize = 11.sp, color = Color.LightGray
                    )
                    dtw.topRepeatedFix?.let {
                        Text("Fix first: $it", color = Color(0xFFFFD166), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    dtw.notMeasured.forEach { nm ->
                        Text("• Not measured: ${nm.label} (${nm.reason})", fontSize = 11.sp, color = Color(0xFF90CAF9))
                    }
                    dtw.warnings.forEach { w ->
                        Text("⚠ $w", fontSize = 12.sp, color = Color(0xFFFF9F1C))
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    dtw.reps.forEach { r ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0x18FFFFFF), RoundedCornerShape(8.dp))
                                .padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                String.format(
                                    Locale.US,
                                    "Rep %d: %d/100 | Tempo %.2fx up / %.2fx down | Mean diff %.1f°",
                                    r.repIndex, r.score, r.tempoLiftRatio, r.tempoLowerRatio, r.dtwMeanErrorDeg
                                ),
                                fontWeight = FontWeight.SemiBold, fontSize = 12.sp
                            )
                            Text(
                                r.topFix ?: "Within tolerance of reference!",
                                fontSize = 11.sp,
                                color = if (r.topFix != null) Color(0xFFFFD166) else Color(0xFF69F0AE)
                            )
                            val badDiffs = r.keyDiffs.filter { it.outsideTolerance }.take(3)
                            badDiffs.forEach { kd ->
                                val s = if (kd.diffDeg >= 0) "+" else ""
                                Text(
                                    String.format(
                                        Locale.US,
                                        "   %s @ %s: %.0f° vs ref %.0f° (%s%.0f°)",
                                        kd.joint, kd.phase.replace('_', ' '), kd.userDeg, kd.refDeg, s, kd.diffDeg
                                    ),
                                    fontSize = 10.sp,
                                    color = Color(0xFFFFAB40),
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }

                    if (deepseekKey.isBlank()) {
                        OutlinedTextField(
                            value = localKey,
                            onValueChange = { localKey = it },
                            label = { Text("DeepSeek API Key") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                        Button(
                            onClick = {
                                llmBusy = true
                                scope.launch {
                                    try {
                                        llmResp = LlmCoachClient.askDeepSeek(localKey, out.jsonString)
                                    } finally {
                                        llmBusy = false
                                    }
                                }
                            },
                            enabled = localKey.isNotBlank() && !llmBusy
                        ) {
                            Text(if (llmBusy) "Asking..." else "Ask DeepSeek Coach")
                        }
                        OutlinedButton(onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("dtw_json", out.jsonString))
                            Toast.makeText(context, "Copied DTW JSON (${out.jsonString.length} chars)", Toast.LENGTH_SHORT).show()
                        }) {
                            Text("Copy JSON")
                        }
                    }
                    llmResp?.let { resp ->
                        val ok = resp.validationProblems.isEmpty() && !resp.usedFallback
                        Text(
                            if (ok) "✓ All numbers verified (${resp.latencyMs} ms)"
                            else "⚠ ${resp.validationProblems.joinToString("; ")}",
                            fontSize = 11.sp,
                            color = if (ok) Color(0xFF69F0AE) else Color(0xFFFFD166)
                        )
                        Text(resp.report.summary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        resp.report.fixes.forEachIndexed { idx, fx ->
                            Text("${idx + 1}. ${fx.title} — Cue: ${fx.cue}", fontSize = 12.sp)
                        }
                        if (resp.report.safetyNote.isNotBlank()) {
                            Text(resp.report.safetyNote, fontSize = 11.sp, fontStyle = FontStyle.Italic, color = Color.LightGray)
                        }
                    }
                }
            }
        }
    }
}
