package com.evertrail.gymcoach.capture

import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import com.evertrail.gymcoach.profile.BodyScanProcessor
import com.evertrail.gymcoach.trainer.PoseTrack
import com.evertrail.gymcoach.trainer.VideoMeta
import com.evertrail.gymcoach.ui.components.*
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMotion
import com.evertrail.gymcoach.ui.theme.GymTokens
import com.evertrail.gymcoach.ui.theme.tabular
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.min

private const val FULL_FRONT_MS = 2500L
private const val FULL_SIDE_MS = 2500L
private const val SPLIT_CAPTURE_MS = 3500L

private enum class ScanPhase {
    IDLE,
    COUNTDOWN,
    FULL_FRONT,
    FULL_SIDE,
    SPLIT_UPPER,
    SPLIT_WAIT_LOWER,
    SPLIT_LOWER,
    PROCESSING
}

private class FrameBuffer {
    val xs = ArrayList<DoubleArray>()
    val ys = ArrayList<DoubleArray>()
    val cs = ArrayList<DoubleArray>()
    val valids = ArrayList<Boolean>()
    var width = 480
    var height = 640
    var firstMs = 0L
    var lastMs = 0L

    fun clear() {
        xs.clear()
        ys.clear()
        cs.clear()
        valids.clear()
        firstMs = 0L
        lastMs = 0L
    }

    fun add(pf: PoseFrame, nowMs: Long, w: Int, h: Int) {
        if (firstMs == 0L) firstMs = nowMs
        lastMs = nowMs
        width = w
        height = h
        xs.add(pf.x.copyOf())
        ys.add(pf.y.copyOf())
        cs.add(pf.conf.copyOf())
        valids.add(pf.valid)
    }

    fun toTrack(tag: String): PoseTrack {
        val elapsedS = ((lastMs - firstMs).coerceAtLeast(100L)) / 1000.0
        val fps = (xs.size / elapsedS).coerceIn(5.0, 60.0)
        return PoseTrack(
            meta = VideoMeta(tag, fps, width, height, xs.size),
            x = xs.toTypedArray(),
            y = ys.toTypedArray(),
            conf = cs.toTypedArray(),
            valid = valids.toBooleanArray()
        )
    }
}

@Composable
fun LiveBodyScanScreen(
    heightCm: Double,
    splitMode: Boolean,
    backendKind: BackendKind,
    accelMode: AccelMode,
    onScanComplete: (BodyProfile) -> Unit,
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
                .background(GymColors.Background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(GymColors.SurfaceContainerHigh)
                    .border(1.dp, GymColors.OutlineVariant, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = GymIcons.BodyScan,
                    contentDescription = null,
                    tint = GymColors.OnSurfaceVariant,
                    modifier = Modifier.size(30.dp)
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = "Camera permission needed",
                style = MaterialTheme.typography.headlineMedium,
                color = GymColors.OnSurface,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "The live body scan measures bone-length ratios locally on your phone; cm values are scaled by the height you entered. No photos or videos are saved.",
                style = MaterialTheme.typography.bodyMedium,
                color = GymColors.OnSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(24.dp))
            GymPrimaryButton(
                text = "Grant camera permission",
                icon = GymIcons.Videocam,
                onClick = { permLauncher.launch(Manifest.permission.CAMERA) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            GymSecondaryButton(
                text = "Back to body scan",
                icon = GymIcons.ArrowBack,
                onClick = onBack,
                modifier = Modifier.fillMaxWidth()
            )
        }
        return
    }

    var useFrontCamera by remember { mutableStateOf(true) }
    var voiceEnabled by remember { mutableStateOf(true) }
    var backendReady by remember { mutableStateOf(false) }
    var modelStatus by remember { mutableStateOf("Preparing pose engine…") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val analysisDispatcher = remember(analysisExecutor) { analysisExecutor.asCoroutineDispatcher() }
    val backendRef = remember { AtomicReference<PoseBackend?>(null) }
    val cameraProviderRef = remember { mutableStateOf<ProcessCameraProvider?>(null) }

    var phase by remember { mutableStateOf(ScanPhase.IDLE) }
    var phaseStartMs by remember { mutableLongStateOf(0L) }
    var phaseProgress by remember { mutableFloatStateOf(0f) }
    var countdownElapsedMs by remember { mutableLongStateOf(0L) }
    var countdownForLower by remember { mutableStateOf(false) }
    var latestFrame by remember { mutableStateOf<PoseFrame?>(null) }
    var frameW by remember { mutableIntStateOf(0) }
    var frameH by remember { mutableIntStateOf(0) }

    val primaryBuf = remember { FrameBuffer() }
    val lowerBuf = remember { FrameBuffer() }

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

    fun speak(text: String) {
        if (!voiceEnabled) return
        val now = SystemClock.elapsedRealtime()
        ttsRef.value?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "scan_tts_$now")
    }

    LaunchedEffect(backendKind, accelMode) {
        backendReady = false
        errorMsg = null
        withContext(analysisDispatcher) {
            runCatching { backendRef.getAndSet(null)?.close() }
        }
        try {
            modelStatus = "Preparing pose engine…"
            val file = ModelDownloader.ensureModel(context, backendKind) { msg -> modelStatus = msg }
            withContext(analysisDispatcher) {
                val be = when (backendKind) {
                    BackendKind.MEDIAPIPE_FULL, BackendKind.MEDIAPIPE_HEAVY ->
                        MediaPipePoseBackend(context, file, accelMode)
                    BackendKind.RTMPOSE_S ->
                        RtmPoseOnnxBackend(file, accelMode)
                }
                backendRef.set(be)
            }
            backendReady = true
            modelStatus = "Ready to scan"
        } catch (e: Exception) {
            errorMsg = "Model load failed: ${e.message}"
            modelStatus = "Pose engine unavailable"
        }
    }

    fun finishFullScan() {
        if (phase == ScanPhase.PROCESSING) return
        phase = ScanPhase.PROCESSING
        speak("Processing scan")
        scope.launch {
            try {
                val track = withContext(Dispatchers.Default) { primaryBuf.toTrack("live_body_scan_full") }
                val prof = withContext(Dispatchers.Default) { BodyScanProcessor.scanFromFullClip(track, heightCm) }
                speak("Body scan saved")
                onScanComplete(prof)
            } catch (e: Exception) {
                errorMsg = e.message ?: "Full body scan failed. Step back so head to feet are visible."
                phase = ScanPhase.IDLE
                phaseProgress = 0f
            }
        }
    }

    fun finishSplitScan() {
        if (phase == ScanPhase.PROCESSING) return
        phase = ScanPhase.PROCESSING
        speak("Processing split scan")
        scope.launch {
            try {
                val uTrack = withContext(Dispatchers.Default) { primaryBuf.toTrack("live_body_scan_upper") }
                val lTrack = withContext(Dispatchers.Default) { lowerBuf.toTrack("live_body_scan_lower") }
                val prof = withContext(Dispatchers.Default) { BodyScanProcessor.scanFromSplitClips(uTrack, lTrack, heightCm) }
                speak("Body scan saved")
                onScanComplete(prof)
            } catch (e: Exception) {
                errorMsg = e.message ?: "Split scan failed. Keep shoulders and hips visible in both clips."
                phase = ScanPhase.IDLE
                phaseProgress = 0f
            }
        }
    }

    fun cancelScan() {
        phase = ScanPhase.IDLE
        phaseProgress = 0f
        countdownElapsedMs = 0L
        countdownForLower = false
        primaryBuf.clear()
        lowerBuf.clear()
    }

    fun startScan() {
        if (phase != ScanPhase.IDLE) return
        errorMsg = null
        primaryBuf.clear()
        lowerBuf.clear()
        phaseProgress = 0f
        countdownElapsedMs = 0L
        countdownForLower = false
        phaseStartMs = SystemClock.elapsedRealtime()
        phase = ScanPhase.COUNTDOWN
        speak(if (splitMode) "Get ready for upper body scan" else "Step back into full view")
    }

    fun startLowerSplit() {
        if (phase != ScanPhase.SPLIT_WAIT_LOWER) return
        errorMsg = null
        lowerBuf.clear()
        phaseProgress = 0f
        countdownElapsedMs = 0L
        countdownForLower = true
        phaseStartMs = SystemClock.elapsedRealtime()
        phase = ScanPhase.COUNTDOWN
        speak("Step back for lower body scan")
    }

    // Back during the countdown cancels back to ready instead of leaving the screen,
    // so a mistap doesn't lose the setup. Rotation recreates state -> clean IDLE.
    BackHandler(enabled = phase == ScanPhase.COUNTDOWN) { cancelScan() }

    val curFront by rememberUpdatedState(useFrontCamera)

    DisposableEffect(Unit) {
        onDispose {
            runCatching { cameraProviderRef.value?.unbindAll() }
            runCatching {
                analysisExecutor.execute {
                    runCatching { backendRef.getAndSet(null)?.close() }
                }
            }
            analysisDispatcher.close()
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
            cameraProviderRef.value = cameraProvider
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

            analysis.setAnalyzer(analysisExecutor) { proxy ->
                try {
                    val be = backendRef.get() ?: return@setAnalyzer
                    val bmp = imageProxyRgbaToBitmap(proxy, mirrorX = curFront)
                    val nowMs = SystemClock.elapsedRealtime()
                    val pf = be.extract(bmp, nowMs)
                    val w = bmp.width
                    val h = bmp.height
                    bmp.recycle()

                    ContextCompat.getMainExecutor(context).execute {
                        latestFrame = pf
                        frameW = w
                        frameH = h
                        val p = phase
                        val elapsed = (nowMs - phaseStartMs).coerceAtLeast(0L)
                        when (p) {
                            ScanPhase.COUNTDOWN -> {
                                countdownElapsedMs = elapsed
                                phaseProgress = scanCountdownProgress(elapsed)
                                if (elapsed >= SCAN_COUNTDOWN_MS) {
                                    phaseStartMs = nowMs
                                    phaseProgress = 0f
                                    countdownElapsedMs = 0L
                                    when {
                                        countdownForLower -> {
                                            countdownForLower = false
                                            phase = ScanPhase.SPLIT_LOWER
                                            speak("Capturing lower body")
                                        }
                                        splitMode -> {
                                            phase = ScanPhase.SPLIT_UPPER
                                            speak("Hold still for upper body")
                                        }
                                        else -> {
                                            phase = ScanPhase.FULL_FRONT
                                            speak("Face front")
                                        }
                                    }
                                }
                            }
                            ScanPhase.FULL_FRONT -> {
                                primaryBuf.add(pf, nowMs, w, h)
                                phaseProgress = (elapsed.toFloat() / FULL_FRONT_MS).coerceIn(0f, 1f)
                                if (elapsed >= FULL_FRONT_MS) {
                                    phaseStartMs = nowMs
                                    phaseProgress = 0f
                                    phase = ScanPhase.FULL_SIDE
                                    speak("Now turn sideways")
                                }
                            }
                            ScanPhase.FULL_SIDE -> {
                                primaryBuf.add(pf, nowMs, w, h)
                                phaseProgress = (elapsed.toFloat() / FULL_SIDE_MS).coerceIn(0f, 1f)
                                if (elapsed >= FULL_SIDE_MS) {
                                    finishFullScan()
                                }
                            }
                            ScanPhase.SPLIT_UPPER -> {
                                primaryBuf.add(pf, nowMs, w, h)
                                phaseProgress = (elapsed.toFloat() / SPLIT_CAPTURE_MS).coerceIn(0f, 1f)
                                if (elapsed >= SPLIT_CAPTURE_MS) {
                                    phase = ScanPhase.SPLIT_WAIT_LOWER
                                    phaseProgress = 1f
                                    speak("Upper captured. Now frame shoulders to ankles and tap continue.")
                                }
                            }
                            ScanPhase.SPLIT_LOWER -> {
                                lowerBuf.add(pf, nowMs, w, h)
                                phaseProgress = (elapsed.toFloat() / SPLIT_CAPTURE_MS).coerceIn(0f, 1f)
                                if (elapsed >= SPLIT_CAPTURE_MS) {
                                    finishSplitScan()
                                }
                            }
                            else -> Unit
                        }
                    }
                } catch (_: Exception) {
                    // Keep stream alive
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

    Box(modifier = Modifier.fillMaxSize().background(GymColors.SurfaceContainerLowest)) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())

        // Vertical alignment axis + live skeleton overlay
        Canvas(modifier = Modifier.fillMaxSize()) {
            val dash = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
            val cx = size.width / 2f
            drawLine(
                color = GymColors.OnSurfaceVariant.copy(alpha = 0.35f),
                start = Offset(cx, size.height * 0.16f),
                end = Offset(cx, size.height * 0.80f),
                strokeWidth = 2.5f,
                pathEffect = dash
            )

            // Framing corner guides (visual only)
            val insetX = size.width * 0.10f
            val insetY = size.height * 0.20f
            val len = size.width * 0.09f
            val guide = GymColors.OnSurfaceVariant.copy(alpha = 0.8f)
            drawLine(guide, Offset(insetX, insetY), Offset(insetX + len, insetY), 4f, StrokeCap.Round)
            drawLine(guide, Offset(insetX, insetY), Offset(insetX, insetY + len), 4f, StrokeCap.Round)
            drawLine(guide, Offset(size.width - insetX, insetY), Offset(size.width - insetX - len, insetY), 4f, StrokeCap.Round)
            drawLine(guide, Offset(size.width - insetX, insetY), Offset(size.width - insetX, insetY + len), 4f, StrokeCap.Round)
            drawLine(guide, Offset(insetX, size.height - insetY), Offset(insetX + len, size.height - insetY), 4f, StrokeCap.Round)
            drawLine(guide, Offset(insetX, size.height - insetY), Offset(insetX, size.height - insetY - len), 4f, StrokeCap.Round)
            drawLine(guide, Offset(size.width - insetX, size.height - insetY), Offset(size.width - insetX - len, size.height - insetY), 4f, StrokeCap.Round)
            drawLine(guide, Offset(size.width - insetX, size.height - insetY), Offset(size.width - insetX, size.height - insetY - len), 4f, StrokeCap.Round)

            val pf = latestFrame ?: return@Canvas
            if (!pf.valid || frameW <= 0 || frameH <= 0) return@Canvas
            val scale = min(size.width / frameW.toFloat(), size.height / frameH.toFloat())
            val drawW = frameW * scale
            val drawH = frameH * scale
            val ox = (size.width - drawW) * 0.5f
            val oy = (size.height - drawH) * 0.5f

            for ((a, b) in SKELETON_BONES) {
                if (pf.conf[a] >= 0.3 && pf.conf[b] >= 0.3 &&
                    pf.x[a].isFinite() && pf.y[a].isFinite() &&
                    pf.x[b].isFinite() && pf.y[b].isFinite()
                ) {
                    drawLine(
                        color = GymColors.OnSurface.copy(alpha = 0.9f),
                        start = Offset(ox + pf.x[a].toFloat() * scale, oy + pf.y[a].toFloat() * scale),
                        end = Offset(ox + pf.x[b].toFloat() * scale, oy + pf.y[b].toFloat() * scale),
                        strokeWidth = 6f,
                        cap = StrokeCap.Round
                    )
                }
            }
            for (j in 0 until 17) {
                if (pf.conf[j] >= 0.3 && pf.x[j].isFinite() && pf.y[j].isFinite()) {
                    val center = Offset(ox + pf.x[j].toFloat() * scale, oy + pf.y[j].toFloat() * scale)
                    drawCircle(color = GymColors.OnSurface, radius = 8f, center = center)
                    drawCircle(color = GymColors.Scrim.copy(alpha = 0.6f), radius = 8f, center = center, style = Stroke(width = 2.5f))
                }
            }
        }

        // Top & bottom scrims
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(170.dp)
                .background(Brush.verticalGradient(listOf(GymColors.Scrim.copy(0.85f), Color.Transparent)))
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(200.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, GymColors.Scrim.copy(0.9f))))
        )

        // Top HUD
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GymIconCircleButton(
                        icon = GymIcons.ArrowBack,
                        contentDescription = "Back",
                        onClick = onBack,
                        size = 48.dp,
                        containerColor = GymColors.Scrim.copy(alpha = 0.72f)
                    )
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(GymColors.Scrim.copy(alpha = 0.72f))
                            .border(1.dp, GymColors.OutlineVariant, CircleShape)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = if (splitMode) "Split body scan" else "Body scan",
                            style = MaterialTheme.typography.labelLarge,
                            color = GymColors.OnSurface
                        )
                    }
                }
            }

            val stepIndex = when (phase) {
                ScanPhase.FULL_SIDE, ScanPhase.SPLIT_WAIT_LOWER,
                ScanPhase.SPLIT_LOWER, ScanPhase.PROCESSING -> 1
                else -> 0
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(2) { i ->
                    Box(
                        modifier = Modifier
                            .size(width = 28.dp, height = 4.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    i == stepIndex -> GymColors.Primary
                                    i < stepIndex -> GymColors.OnSurfaceVariant
                                    else -> GymColors.SurfaceContainerHighest
                                }
                            )
                    )
                }
            }

            val instructionText = when (phase) {
                ScanPhase.IDLE -> if (!backendReady) modelStatus
                else if (splitMode) "Frame head to hips to start upper scan"
                else "Step back so head to feet fit in frame"
                ScanPhase.COUNTDOWN -> "Step back and get into position — capture starts at zero"
                ScanPhase.FULL_FRONT -> "Step 1: face front"
                ScanPhase.FULL_SIDE -> "Step 2: turn sideways"
                ScanPhase.SPLIT_UPPER -> "Keep shoulders and hips visible"
                ScanPhase.SPLIT_WAIT_LOWER -> "Upper saved. Now frame hips to ankles"
                ScanPhase.SPLIT_LOWER -> "Keep shoulders, hips and ankles visible"
                ScanPhase.PROCESSING -> "Computing proportions on your phone…"
            }

            StatusBanner(
                text = errorMsg ?: instructionText,
                tone = when {
                    errorMsg != null -> BannerTone.ERROR
                    phase == ScanPhase.IDLE && !backendReady -> BannerTone.WARNING
                    else -> BannerTone.NEUTRAL
                },
                icon = when {
                    errorMsg != null -> GymIcons.Warning
                    phase == ScanPhase.IDLE -> GymIcons.BodyScan
                    else -> GymIcons.CheckCircle
                }
            )

            if (phase == ScanPhase.IDLE || phase == ScanPhase.SPLIT_WAIT_LOWER) {
                Text(
                    text = "Keep your whole body inside the corner marks, arms relaxed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(GymColors.Scrim.copy(alpha = 0.55f))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }

            if (phase != ScanPhase.IDLE && phase != ScanPhase.SPLIT_WAIT_LOWER) {
                LinearProgressIndicator(
                    progress = { phaseProgress },
                    color = GymColors.Primary,
                    trackColor = GymColors.Scrim.copy(alpha = 0.55f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape)
                )
            }
        }

        // 3-2-1 countdown overlay: the one bright element on screen while the
        // user steps back. Tap anywhere on it (or Back / Cancel) to abort.
        if (phase == ScanPhase.COUNTDOWN) {
            val number = scanCountdownNumber(countdownElapsedMs)
            if (number != null) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(24.dp))
                        .background(GymColors.Scrim.copy(alpha = 0.72f))
                        .border(1.5.dp, GymTokens.Palette.Volt, RoundedCornerShape(24.dp))
                        .clickable { cancelScan() }
                        .semantics { contentDescription = "Scan starts in $number. Tap to cancel." }
                        .padding(horizontal = 56.dp, vertical = 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val reducedMotion = rememberReducedMotion()
                    // Genuinely live state: each count lands slightly
                    // large and settles; the ring sweeps the remaining
                    // countdown. Reduced motion keeps the ring as a
                    // plain progress readout, with no scale pulse.
                    val numberScale = remember(number) {
                        Animatable(if (reducedMotion) 1f else 1.18f)
                    }
                    LaunchedEffect(number, reducedMotion) {
                        if (reducedMotion) {
                            numberScale.snapTo(1f)
                        } else {
                            numberScale.snapTo(1.18f)
                            numberScale.animateTo(
                                1f,
                                tween(
                                    450,
                                    easing = GymMotion.EaseSurfaceEnter
                                )
                            )
                        }
                    }
                    Box(contentAlignment = Alignment.Center) {
                        Canvas(modifier = Modifier.size(168.dp)) {
                            val stroke = 4.dp.toPx()
                            val inset = stroke / 2f
                            val arcSize = androidx.compose.ui.geometry.Size(
                                size.width - stroke,
                                size.height - stroke
                            )
                            drawArc(
                                color = GymColors.SurfaceContainerHighest,
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = Offset(inset, inset),
                                size = arcSize,
                                style = Stroke(width = stroke, cap = StrokeCap.Round)
                            )
                            drawArc(
                                color = GymTokens.Palette.Volt,
                                startAngle = -90f,
                                sweepAngle = 360f *
                                    (1f - scanCountdownProgress(
                                        countdownElapsedMs
                                    )),
                                useCenter = false,
                                topLeft = Offset(inset, inset),
                                size = arcSize,
                                style = Stroke(width = stroke, cap = StrokeCap.Round)
                            )
                        }
                        Text(
                            text = number.toString(),
                            style = MaterialTheme.typography.displayLarge.copy(
                                fontSize = 120.sp,
                                lineHeight = 120.sp,
                                fontWeight = FontWeight.Bold
                            ).tabular(),
                            color = GymTokens.Palette.Volt,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.graphicsLayer {
                                scaleX = numberScale.value
                                scaleY = numberScale.value
                            }
                        )
                    }
                    Text(
                        text = "Get into position",
                        style = MaterialTheme.typography.titleMedium,
                        color = GymColors.OnSurface,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Tap to cancel",
                        style = MaterialTheme.typography.labelMedium,
                        color = GymColors.OnSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        // Bottom Controls
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = GymIcons.Lock,
                    contentDescription = null,
                    tint = GymColors.OnSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "On-device only. Ratios measured from scan; cm scaled by entered height. Video never saved.",
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                GymIconCircleButton(
                    icon = if (voiceEnabled) GymIcons.VolumeOn else GymIcons.VolumeOff,
                    contentDescription = if (voiceEnabled) {
                        "Voice cues on. Tap to turn off"
                    } else {
                        "Voice cues off. Tap to turn on"
                    },
                    onClick = { voiceEnabled = !voiceEnabled },
                    size = 48.dp,
                    containerColor = GymColors.Scrim.copy(alpha = 0.72f),
                    iconTint = if (voiceEnabled) {
                        GymColors.OnSurface
                    } else {
                        GymColors.OnSurfaceVariant
                    },
                    borderColor = GymColors.OutlineVariant
                )
                Spacer(Modifier.width(8.dp))
                GymIconCircleButton(
                    icon = GymIcons.FlipCamera,
                    contentDescription = if (useFrontCamera) {
                        "Flip to back camera"
                    } else {
                        "Flip to front camera"
                    },
                    onClick = {
                        if (phase == ScanPhase.IDLE ||
                            phase == ScanPhase.SPLIT_WAIT_LOWER
                        ) {
                            useFrontCamera = !useFrontCamera
                        }
                    },
                    size = 48.dp,
                    containerColor = GymColors.Scrim.copy(alpha = 0.72f),
                    iconTint = GymColors.OnSurface,
                    borderColor = GymColors.OutlineVariant
                )
            }

            when (phase) {
                ScanPhase.IDLE -> {
                    GymPrimaryButton(
                        text = if (!backendReady) "Preparing…" else "Start scan",
                        icon = GymIcons.BodyScan,
                        onClick = { startScan() },
                        enabled = backendReady,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                ScanPhase.SPLIT_WAIT_LOWER -> {
                    GymPrimaryButton(
                        text = "Capture lower body",
                        icon = GymIcons.PlayCircle,
                        onClick = { startLowerSplit() },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                ScanPhase.PROCESSING -> {
                    GymPrimaryButton(
                        text = "Calculating proportions…",
                        onClick = {},
                        enabled = false,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                else -> {
                    GymSecondaryButton(
                        text = "Cancel scan",
                        onClick = { cancelScan() },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}
