package com.evertrail.gymcoach.capture

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.evertrail.gymcoach.pose.AccelMode
import com.evertrail.gymcoach.pose.BackendKind
import com.evertrail.gymcoach.pose.MediaPipePoseBackend
import com.evertrail.gymcoach.pose.ModelDownloader
import com.evertrail.gymcoach.pose.PoseBackend
import com.evertrail.gymcoach.pose.PoseFrame
import com.evertrail.gymcoach.pose.RtmPoseOnnxBackend
import com.evertrail.gymcoach.profile.BodyProfile
import com.evertrail.gymcoach.trainer.Exercises
import com.evertrail.gymcoach.video.WorkoutRunOutput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.min

private val LIVE_BONES = listOf(
    5 to 6, 5 to 7, 7 to 9, 6 to 8, 8 to 10,
    5 to 11, 6 to 12, 11 to 12,
    11 to 13, 13 to 15, 12 to 14, 14 to 16,
    0 to 5, 0 to 6
)

private const val AUTO_START_HOLD_MS = 1500L
private const val PROMPT_COOLDOWN_MS = 3500L

@Composable
fun LiveCaptureScreen(
    exerciseKey: String,
    heightCm: Double,
    backendKind: BackendKind,
    accelMode: AccelMode,
    profile: BodyProfile?,
    overridesJson: String?,
    onExerciseChange: (String) -> Unit,
    onSetFinished: (WorkoutRunOutput) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var hasCamPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCamPerm = granted
    }

    if (!hasCamPerm) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Camera Permission Needed", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(
                "Live Guided Capture shows a real-time green/red skeleton overlay and counts reps locally on your phone.",
                fontSize = 13.sp, color = Color.LightGray
            )
            Spacer(Modifier.height(16.dp))
            Button(onClick = { permLauncher.launch(Manifest.permission.CAMERA) }) {
                Text("Grant Camera Permission")
            }
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onBack) { Text("Back to Gallery") }
        }
        return
    }

    // Active preset (if "auto", use squat as default preflight template while allowing user override)
    val effectiveExercise = remember(exerciseKey) {
        if (exerciseKey == "auto" || exerciseKey !in Exercises.PRESETS) "squat" else exerciseKey
    }
    val preset = remember(effectiveExercise) { Exercises.PRESETS[effectiveExercise]!! }

    var useFrontCamera by remember { mutableStateOf(true) }
    var voiceEnabled by remember { mutableStateOf(true) }
    var autoStartEnabled by remember { mutableStateOf(true) }
    var recording by remember { mutableStateOf(false) }
    var scoring by remember { mutableStateOf(false) }

    var modelStatus by remember { mutableStateOf("Loading ${backendKind.label}...") }
    var activeBackend by remember { mutableStateOf<PoseBackend?>(null) }
    var activeAccelName by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var latestFrame by remember { mutableStateOf<PoseFrame?>(null) }
    var frameW by remember { mutableStateOf(0) }
    var frameH by remember { mutableStateOf(0) }
    var preflight by remember { mutableStateOf<PreflightState?>(null) }
    var readyHoldProgress by remember { mutableStateOf(0f) }
    var liveReps by remember { mutableStateOf(0) }
    var liveFps by remember { mutableStateOf(0.0) }
    var liveMsPerFrame by remember { mutableStateOf(0.0) }
    var recElapsedSec by remember { mutableStateOf(0) }

    val tracker = remember { LiveRepTracker() }
    val readySinceRef = remember { mutableStateOf<Long?>(null) }
    val recStartMsRef = remember { mutableStateOf(0L) }
    val lastSpokenMsRef = remember { mutableStateOf(0L) }
    val lastSpokenTextRef = remember { mutableStateOf("") }
    val lastRepAnnouncedRef = remember { mutableStateOf(0) }

    // Text-to-Speech setup
    val ttsRef = remember { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(context) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                engine?.language = Locale.US
            }
        }
        ttsRef.value = engine
        onDispose {
            engine?.stop()
            engine?.shutdown()
            ttsRef.value = null
        }
    }

    fun speak(text: String, force: Boolean = false) {
        if (!voiceEnabled) return
        val now = SystemClock.elapsedRealtime()
        if (!force && text == lastSpokenTextRef.value && now - lastSpokenMsRef.value < PROMPT_COOLDOWN_MS * 2) return
        if (!force && now - lastSpokenMsRef.value < PROMPT_COOLDOWN_MS) return
        lastSpokenMsRef.value = now
        lastSpokenTextRef.value = text
        ttsRef.value?.speak(text, if (force) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "gym_tts_$now")
    }

    // Load pose backend asynchronously
    LaunchedEffect(backendKind, accelMode) {
        activeBackend?.close()
        activeBackend = null
        errorMsg = null
        try {
            modelStatus = "Preparing ${backendKind.label}..."
            val file = ModelDownloader.ensureModel(context, backendKind) { msg -> modelStatus = msg }
            val be = withContext(Dispatchers.Default) {
                when (backendKind) {
                    BackendKind.MEDIAPIPE_FULL, BackendKind.MEDIAPIPE_HEAVY ->
                        MediaPipePoseBackend(context, file, accelMode)
                    BackendKind.RTMPOSE_S ->
                        RtmPoseOnnxBackend(file, accelMode)
                }
            }
            activeBackend = be
            activeAccelName = be.activeAccel
            modelStatus = "${be.activeAccel} ready"
        } catch (e: Exception) {
            errorMsg = "Model load failed: ${e.message}"
            modelStatus = "Error"
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            activeBackend?.close()
        }
    }

    val curBackend by rememberUpdatedState(activeBackend)
    val curPreset by rememberUpdatedState(preset)
    val curRecording by rememberUpdatedState(recording)
    val curAutoStart by rememberUpdatedState(autoStartEnabled)
    val curFront by rememberUpdatedState(useFrontCamera)
    val curHeight by rememberUpdatedState(heightCm)
    val curProfile by rememberUpdatedState(profile)
    val curScoring by rememberUpdatedState(scoring)

    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) {
        onDispose { analysisExecutor.shutdown() }
    }

    fun startRecording() {
        tracker.reset()
        liveReps = 0
        lastRepAnnouncedRef.value = 0
        recStartMsRef.value = SystemClock.elapsedRealtime()
        recElapsedSec = 0
        readySinceRef.value = null
        readyHoldProgress = 0f
        recording = true
        speak("Starting set", force = true)
    }

    fun stopAndScore() {
        if (!recording || scoring) return
        recording = false
        scoring = true
        speak("Set complete", force = true)
        val exToPass = if (exerciseKey == "auto") "auto" else effectiveExercise
        scope.launch {
            try {
                val out = withContext(Dispatchers.Default) {
                    tracker.finish(
                        heightCm = curHeight,
                        exerciseKey = exToPass,
                        backendLabel = backendKind.label,
                        activeAccel = activeAccelName.ifBlank { accelMode.label },
                        profile = curProfile,
                        overridesJson = overridesJson
                    )
                }
                onSetFinished(out)
            } catch (e: Exception) {
                errorMsg = "Scoring failed: ${e.message}"
            } finally {
                scoring = false
            }
        }
    }

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FIT_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    LaunchedEffect(useFrontCamera, lifecycleOwner) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            val cameraProvider = providerFuture.get()
            val selector = if (useFrontCamera) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }
            val resSelector = ResolutionSelector.Builder()
                .setResolutionStrategy(ResolutionStrategy(Size(480, 640), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                .build()
            val analysis = ImageAnalysis.Builder()
                .setResolutionSelector(resSelector)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .build()

            var smoothMs = 0.0
            analysis.setAnalyzer(analysisExecutor) { proxy ->
                try {
                    val be = curBackend
                    if (be == null || curScoring) return@setAnalyzer
                    val bmp = imageProxyRgbaToBitmap(proxy, mirrorX = curFront)
                    val nowMs = SystemClock.elapsedRealtime()
                    val t0 = System.nanoTime()
                    val pf = be.extract(bmp, nowMs)
                    val poseNs = System.nanoTime() - t0
                    val ms = poseNs / 1_000_000.0
                    smoothMs = if (smoothMs == 0.0) ms else 0.8 * smoothMs + 0.2 * ms
                    val w = bmp.width; val h = bmp.height
                    bmp.recycle()

                    val eval = if (!curRecording) {
                        PreflightEvaluator.evaluate(pf, w, h, curPreset, curProfile)
                    } else null

                    var repsAfter = tracker.liveRepCount
                    if (curRecording) {
                        repsAfter = tracker.addFrame(pf, nowMs, poseNs, w, h, curPreset, curHeight, curProfile)
                    }

                    ContextCompat.getMainExecutor(context).execute {
                        latestFrame = pf
                        frameW = w
                        frameH = h
                        liveMsPerFrame = smoothMs
                        liveFps = if (smoothMs > 0.1) 1000.0 / smoothMs else 0.0
                        if (curRecording) {
                            recElapsedSec = ((nowMs - recStartMsRef.value) / 1000L).toInt()
                            liveReps = repsAfter
                            if (repsAfter > lastRepAnnouncedRef.value) {
                                lastRepAnnouncedRef.value = repsAfter
                                speak("$repsAfter", force = true)
                            }
                        } else if (eval != null) {
                            preflight = eval
                            if (curAutoStart && eval.ready) {
                                val start = readySinceRef.value ?: nowMs.also { readySinceRef.value = it }
                                val held = nowMs - start
                                readyHoldProgress = (held.toFloat() / AUTO_START_HOLD_MS).coerceIn(0f, 1f)
                                if (held >= AUTO_START_HOLD_MS) {
                                    startRecording()
                                }
                            } else {
                                readySinceRef.value = null
                                readyHoldProgress = 0f
                                if (!eval.ready) speak(eval.prompt)
                            }
                        }
                    }
                } catch (_: Exception) {
                    // Keep stream alive on transient frame errors
                } finally {
                    proxy.close()
                }
            }

            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
            } catch (e: Exception) {
                errorMsg = "Camera bind failed: ${e.message}"
            }
        }, ContextCompat.getMainExecutor(context))
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        // Live camera feed
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())

        // Skeleton + Green/Red Required-Joint Overlay
        Canvas(modifier = Modifier.fillMaxSize()) {
            val pf = latestFrame ?: return@Canvas
            if (!pf.valid || frameW <= 0 || frameH <= 0) return@Canvas
            val scale = min(size.width / frameW.toFloat(), size.height / frameH.toFloat())
            val drawW = frameW * scale
            val drawH = frameH * scale
            val ox = (size.width - drawW) * 0.5f
            val oy = (size.height - drawH) * 0.5f

            for ((a, b) in LIVE_BONES) {
                if (pf.conf[a] >= 0.3 && pf.conf[b] >= 0.3 &&
                    pf.x[a].isFinite() && pf.y[a].isFinite() &&
                    pf.x[b].isFinite() && pf.y[b].isFinite()
                ) {
                    drawLine(
                        color = Color.Cyan,
                        start = Offset(ox + pf.x[a].toFloat() * scale, oy + pf.y[a].toFloat() * scale),
                        end = Offset(ox + pf.x[b].toFloat() * scale, oy + pf.y[b].toFloat() * scale),
                        strokeWidth = 5f
                    )
                }
            }

            val st = preflight
            if (!recording && st != null && st.jointStatuses.isNotEmpty()) {
                for (js in st.jointStatuses) {
                    val x = pf.x[js.index]; val y = pf.y[js.index]
                    if (!x.isFinite() || !y.isFinite()) continue
                    val center = Offset(ox + x.toFloat() * scale, oy + y.toFloat() * scale)
                    if (js.required) {
                        drawCircle(
                            color = if (js.ok) Color(0xFF00E676) else Color(0xFFFF5252),
                            radius = 12f,
                            center = center
                        )
                        drawCircle(color = Color.White, radius = 12f, center = center, style = Stroke(width = 3f))
                    } else {
                        drawCircle(
                            color = if (js.ok) Color(0xCCFFE082) else Color(0x889E9E9E),
                            radius = 6f,
                            center = center
                        )
                    }
                }
            } else {
                for (j in 0 until 17) {
                    if (pf.conf[j] >= 0.3 && pf.x[j].isFinite() && pf.y[j].isFinite()) {
                        drawCircle(
                            color = Color.Yellow,
                            radius = 7f,
                            center = Offset(ox + pf.x[j].toFloat() * scale, oy + pf.y[j].toFloat() * scale)
                        )
                    }
                }
            }
        }

        // Top HUD bar
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(Color(0xAA000000))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (recording) "● REC  ${recElapsedSec}s  |  REP $liveReps"
                    else "${preset.label} (${preset.view.uppercase(Locale.US)})",
                    color = if (recording) Color(0xFFFF5252) else Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (recording) 18.sp else 14.sp
                )
                Text(
                    String.format(Locale.US, "%.1f fps (%.0f ms)", liveFps, liveMsPerFrame),
                    color = Color(0xFF69F0AE),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (!recording) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Exercises.PRESETS.keys.forEach { ex ->
                        FilterChip(
                            selected = effectiveExercise == ex,
                            onClick = { onExerciseChange(ex) },
                            label = { Text(ex, fontSize = 11.sp) }
                        )
                    }
                }
                val pf = preflight
                val bannerColor = when {
                    errorMsg != null -> Color(0xFFFF5252)
                    activeBackend == null -> Color(0xFFFFD166)
                    pf?.ready == true -> Color(0xFF00E676)
                    else -> Color(0xFFFF9F1C)
                }
                Text(
                    errorMsg ?: if (activeBackend == null) modelStatus else (pf?.prompt ?: "Looking for body..."),
                    color = bannerColor,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                if (autoStartEnabled && readyHoldProgress > 0f) {
                    LinearProgressIndicator(
                        progress = { readyHoldProgress },
                        color = Color(0xFF00E676),
                        modifier = Modifier.fillMaxWidth().height(6.dp)
                    )
                }
            } else {
                Text(
                    "Frames captured: ${tracker.frameCount} | ${activeAccelName.ifBlank { accelMode.label }}",
                    color = Color.LightGray,
                    fontSize = 11.sp
                )
            }
        }

        // Bottom Controls
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color(0xBB000000), RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                FilterChip(
                    selected = autoStartEnabled,
                    onClick = { autoStartEnabled = !autoStartEnabled },
                    label = { Text(if (autoStartEnabled) "Auto-Start ON" else "Auto-Start OFF", fontSize = 11.sp) }
                )
                FilterChip(
                    selected = voiceEnabled,
                    onClick = { voiceEnabled = !voiceEnabled },
                    label = { Text(if (voiceEnabled) "Voice ON" else "Voice OFF", fontSize = 11.sp) }
                )
                OutlinedButton(
                    onClick = { useFrontCamera = !useFrontCamera },
                    enabled = !recording,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(if (useFrontCamera) "Front Cam" else "Back Cam", fontSize = 11.sp)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (recording) {
                    Button(
                        onClick = { stopAndScore() },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF5252)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Stop & Score Set", fontWeight = FontWeight.Bold)
                    }
                } else {
                    Button(
                        onClick = { startRecording() },
                        enabled = activeBackend != null && !scoring,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (scoring) "Scoring..." else "Start Set Now", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

private fun imageProxyRgbaToBitmap(proxy: ImageProxy, mirrorX: Boolean): Bitmap {
    val plane = proxy.planes[0]
    val width = proxy.width
    val height = proxy.height
    val pixelStride = plane.pixelStride
    val rowStride = plane.rowStride
    val rowPadding = rowStride - pixelStride * width
    val buf: ByteBuffer = plane.buffer
    buf.rewind()

    val rawBmp = if (rowPadding == 0) {
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
            it.copyPixelsFromBuffer(buf)
        }
    } else {
        // Handle Snapdragon/Adreno row padding cleanly
        val tight = ByteBuffer.allocateDirect(width * height * 4)
        val rowBytes = ByteArray(width * 4)
        for (y in 0 until height) {
            buf.position(y * rowStride)
            buf.get(rowBytes, 0, width * 4)
            tight.put(rowBytes)
        }
        tight.rewind()
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
            it.copyPixelsFromBuffer(tight)
        }
    }

    val rot = proxy.imageInfo.rotationDegrees
    if (rot == 0 && !mirrorX) return rawBmp
    val matrix = Matrix().apply {
        if (rot != 0) postRotate(rot.toFloat())
        if (mirrorX) postScale(-1f, 1f)
    }
    val out = Bitmap.createBitmap(rawBmp, 0, 0, rawBmp.width, rawBmp.height, matrix, true)
    rawBmp.recycle()
    return out
}
