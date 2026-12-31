package com.evertrail.gymcoach.capture

import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.evertrail.gymcoach.pose.AccelMode
import com.evertrail.gymcoach.pose.BackendKind
import com.evertrail.gymcoach.pose.MediaPipePoseBackend
import com.evertrail.gymcoach.trainer.BackOutline
import com.evertrail.gymcoach.pose.ModelDownloader
import com.evertrail.gymcoach.pose.PoseBackend
import com.evertrail.gymcoach.pose.PoseFrame
import com.evertrail.gymcoach.pose.RtmPoseOnnxBackend
import com.evertrail.gymcoach.profile.BodyProfile
import com.evertrail.gymcoach.trainer.Exercises
import com.evertrail.gymcoach.trainer.KP
import com.evertrail.gymcoach.trainer.TrainingStyle
import com.evertrail.gymcoach.reference.StandardGate
import com.evertrail.gymcoach.ui.components.*
import com.evertrail.gymcoach.ui.screens.coachGateQualifier
import com.evertrail.gymcoach.ui.screens.rememberCoachGate
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymTokens
import com.evertrail.gymcoach.ui.theme.GymMono
import com.evertrail.gymcoach.ui.theme.GymMotion
import com.evertrail.gymcoach.video.WorkoutRunOutput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.acos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

private const val AUTO_START_HOLD_MS = 1500L
private const val AUTO_START_GRACE_MS = 350L
private const val PROMPT_COOLDOWN_MS = 3500L

private data class LiveAngleBadge(
    val label: String,
    val deg: Int,
    val jointX: Float,
    val jointY: Float
)

private fun computeJointAngleDeg(pf: PoseFrame, a: Int, b: Int, c: Int): Double? {
    if (pf.conf[a] < 0.3 || pf.conf[b] < 0.3 || pf.conf[c] < 0.3) return null
    val ax = pf.x[a] - pf.x[b]
    val ay = pf.y[a] - pf.y[b]
    val cx = pf.x[c] - pf.x[b]
    val cy = pf.y[c] - pf.y[b]
    val la = hypot(ax, ay)
    val lc = hypot(cx, cy)
    if (!la.isFinite() || !lc.isFinite() || la < 4.0 || lc < 4.0) return null
    val cos = ((ax * cx + ay * cy) / (la * lc)).coerceIn(-1.0, 1.0)
    return Math.toDegrees(acos(cos))
}

private fun computePrimaryAngleBadge(pf: PoseFrame, exerciseKey: String, side: String): LiveAngleBadge? {
    val (a, b, c) = when (exerciseKey) {
        "squat", "squat_front", "lunge" -> Triple(KP.sideJoint(side, "hip"), KP.sideJoint(side, "knee"), KP.sideJoint(side, "ank"))
        "deadlift" -> Triple(KP.sideJoint(side, "sho"), KP.sideJoint(side, "hip"), KP.sideJoint(side, "knee"))
        "lateral_raise" -> Triple(KP.sideJoint(side, "hip"), KP.sideJoint(side, "sho"), KP.sideJoint(side, "elb"))
        else -> Triple(KP.sideJoint(side, "sho"), KP.sideJoint(side, "elb"), KP.sideJoint(side, "wri"))
    }
    val deg = computeJointAngleDeg(pf, a, b, c) ?: return null
    val label = when (exerciseKey) {
        "squat", "squat_front", "lunge" -> "Knee"
        "deadlift" -> "Hip"
        "lateral_raise" -> "Shoulder"
        else -> "Elbow"
    }
    return LiveAngleBadge(
        label = label,
        deg = deg.roundToInt(),
        jointX = pf.x[b].toFloat(),
        jointY = pf.y[b].toFloat()
    )
}

@Composable
fun LiveCaptureScreen(
    exerciseKey: String,
    heightCm: Double,
    backendKind: BackendKind,
    accelMode: AccelMode,
    profile: BodyProfile?,
    overridesJson: String?,
    trainingStyle: TrainingStyle = TrainingStyle.BALANCED,
    onExerciseChange: (String) -> Unit,
    onSetFinished: (WorkoutRunOutput) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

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
                    imageVector = GymIcons.Videocam,
                    contentDescription = null,
                    tint = GymColors.Primary,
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
                text = "Live Guided Capture tracks a 17-keypoint skeleton locally on your phone with green/red lock markers and real-time rep counting.",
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
                text = "Back to home",
                icon = GymIcons.ArrowBack,
                onClick = onBack,
                modifier = Modifier.fillMaxWidth()
            )
        }
        return
    }

    val effectiveExercise = remember(exerciseKey) {
        if (exerciseKey == "auto" || exerciseKey !in Exercises.PRESETS) "squat" else exerciseKey
    }
    val preset = remember(effectiveExercise) { Exercises.PRESETS[effectiveExercise]!! }
    // Real audit gate for this exercise (catalog -> bundled standard);
    // null when unmapped, in which case no capability claim is shown.
    val gate = rememberCoachGate(effectiveExercise)

    var useFrontCamera by remember { mutableStateOf(true) }
    var voiceEnabled by remember { mutableStateOf(true) }
    var autoStartEnabled by remember { mutableStateOf(true) }
    var showExercisePicker by remember { mutableStateOf(false) }
    var recording by remember { mutableStateOf(false) }
    var scoring by remember { mutableStateOf(false) }

    var modelStatus by remember { mutableStateOf("Loading ${backendKind.label}...") }
    var backendReady by remember { mutableStateOf(false) }
    var activeAccelName by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val analysisDispatcher = remember(analysisExecutor) { analysisExecutor.asCoroutineDispatcher() }
    val backendRef = remember { AtomicReference<PoseBackend?>(null) }
    val cameraProviderRef = remember { mutableStateOf<ProcessCameraProvider?>(null) }

    var latestFrame by remember { mutableStateOf<PoseFrame?>(null) }
    var frameW by remember { mutableIntStateOf(0) }
    var frameH by remember { mutableIntStateOf(0) }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    var preflight by remember { mutableStateOf<PreflightState?>(null) }
    var readyHoldProgress by remember { mutableFloatStateOf(0f) }
    var liveReps by remember { mutableIntStateOf(0) }
    var repPulse by remember { mutableStateOf(false) }
    val reducedMotion = rememberReducedMotion()
    var recElapsedSec by remember { mutableIntStateOf(0) }

    val tracker = remember { LiveRepTracker() }
    val readySinceRef = remember { mutableStateOf<Long?>(null) }
    val notReadySinceRef = remember { mutableStateOf<Long?>(null) }
    val smoothedYawRef = remember { mutableStateOf<Double?>(null) }
    val recStartMsRef = remember { mutableLongStateOf(0L) }
    val lastSpokenMsRef = remember { mutableLongStateOf(0L) }
    val lastSpokenTextRef = remember { mutableStateOf("") }
    val lastRepAnnouncedRef = remember { mutableIntStateOf(0) }

    LaunchedEffect(effectiveExercise) {
        smoothedYawRef.value = null
        readySinceRef.value = null
        notReadySinceRef.value = null
        readyHoldProgress = 0f
    }

    // Brief mechanical pop on rep increment: 160ms up, 160ms back,
    // no bounce; suppressed entirely under reduced motion.
    LaunchedEffect(liveReps, reducedMotion) {
        if (liveReps > 0 && !reducedMotion) {
            repPulse = true
            delay(160)
            repPulse = false
        }
    }
    val repScale by animateFloatAsState(
        targetValue = if (repPulse && !reducedMotion) 1.14f else 1f,
        animationSpec = tween(durationMillis = 160, easing = GymMotion.EaseStateChange),
        label = "repPop"
    )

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
        if (!force && text == lastSpokenTextRef.value && now - lastSpokenMsRef.longValue < PROMPT_COOLDOWN_MS * 2) return
        if (!force && now - lastSpokenMsRef.longValue < PROMPT_COOLDOWN_MS) return
        lastSpokenMsRef.longValue = now
        lastSpokenTextRef.value = text
        ttsRef.value?.speak(text, if (force) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "gym_tts_$now")
    }

    val collectOutline = BackOutline.supports(effectiveExercise)
    LaunchedEffect(backendKind, accelMode, collectOutline) {
        backendReady = false
        errorMsg = null
        withContext(analysisDispatcher) {
            runCatching { backendRef.getAndSet(null)?.close() }
        }
        try {
            modelStatus = "Preparing pose engine..."
            val file = ModelDownloader.ensureModel(context, backendKind) { msg -> modelStatus = msg }
            val accelName = withContext(analysisDispatcher) {
                val be = when (backendKind) {
                    BackendKind.MEDIAPIPE_FULL, BackendKind.MEDIAPIPE_HEAVY ->
                        MediaPipePoseBackend(context, file, accelMode, collectBackOutline = collectOutline)
                    BackendKind.RTMPOSE_S ->
                        RtmPoseOnnxBackend(file, accelMode)
                }
                backendRef.set(be)
                be.activeAccel
            }
            activeAccelName = accelName
            backendReady = true
            modelStatus = "$accelName ready"
        } catch (e: Exception) {
            errorMsg = "Model load failed: ${e.message}"
            modelStatus = "Error"
        }
    }

    val curPreset by rememberUpdatedState(preset)
    val curRecording by rememberUpdatedState(recording)
    val curAutoStart by rememberUpdatedState(autoStartEnabled)
    val curFront by rememberUpdatedState(useFrontCamera)
    val curHeight by rememberUpdatedState(heightCm)
    val curProfile by rememberUpdatedState(profile)
    val curScoring by rememberUpdatedState(scoring)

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

    fun startRecording() {
        showExercisePicker = false
        tracker.reset()
        liveReps = 0
        lastRepAnnouncedRef.intValue = 0
        recStartMsRef.longValue = SystemClock.elapsedRealtime()
        recElapsedSec = 0
        smoothedYawRef.value = null
        readySinceRef.value = null
        notReadySinceRef.value = null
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
                        overridesJson = overridesJson,
                        trainingStyle = trainingStyle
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
                    val be = backendRef.get()
                    if (be == null || curScoring) return@setAnalyzer
                    val bmp = imageProxyRgbaToBitmap(proxy, mirrorX = curFront)
                    val nowMs = SystemClock.elapsedRealtime()
                    val t0 = System.nanoTime()
                    val pf = be.extract(bmp, nowMs)
                    val poseNs = System.nanoTime() - t0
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
                        if (recording) {
                            recElapsedSec = ((nowMs - recStartMsRef.longValue) / 1000L).toInt()
                            liveReps = repsAfter
                            if (repsAfter > lastRepAnnouncedRef.intValue) {
                                lastRepAnnouncedRef.intValue = repsAfter
                                speak("$repsAfter", force = true)
                            }
                        } else if (eval != null) {
                            val rawYaw = eval.yawErrorDeg
                            val smoothedYaw = if (rawYaw != null) {
                                val prev = smoothedYawRef.value
                                val next = if (prev == null) rawYaw else 0.75 * prev + 0.25 * rawYaw
                                smoothedYawRef.value = next
                                next
                            } else {
                                smoothedYawRef.value = null
                                null
                            }
                            val effectiveReady = eval.missingRequired.isEmpty() && (smoothedYaw == null || smoothedYaw <= 25.0)
                            val effectiveEval = eval.copy(
                                ready = effectiveReady,
                                yawErrorDeg = smoothedYaw,
                                prompt = when {
                                    eval.missingRequired.isNotEmpty() -> eval.prompt
                                    smoothedYaw != null && smoothedYaw > 25.0 ->
                                        if (curPreset.view == "side") "Turn more sideways"
                                        else "Face the camera"
                                    else -> "Position locked. Hold steady…"
                                }
                            )
                            preflight = effectiveEval
                            if (curAutoStart && effectiveEval.ready) {
                                notReadySinceRef.value = null
                                val start = readySinceRef.value ?: nowMs.also { readySinceRef.value = it }
                                val held = nowMs - start
                                readyHoldProgress = (held.toFloat() / AUTO_START_HOLD_MS).coerceIn(0f, 1f)
                                if (held >= AUTO_START_HOLD_MS) {
                                    startRecording()
                                }
                            } else {
                                if (!curAutoStart || readySinceRef.value == null) {
                                    readySinceRef.value = null
                                    notReadySinceRef.value = null
                                    readyHoldProgress = 0f
                                } else {
                                    val nrStart = notReadySinceRef.value ?: nowMs.also { notReadySinceRef.value = it }
                                    if (nowMs - nrStart >= AUTO_START_GRACE_MS) {
                                        readySinceRef.value = null
                                        notReadySinceRef.value = null
                                        readyHoldProgress = 0f
                                    }
                                }
                                if (!effectiveEval.ready) speak(effectiveEval.prompt)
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(GymColors.SurfaceContainerLowest)
            .onSizeChanged { viewSize = it }
    ) {
        // Full-bleed live CameraX feed
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())

        // Kinetic Volt 17-keypoint skeleton overlay + Emerald/Crimson joint lock markers
        Canvas(modifier = Modifier.fillMaxSize()) {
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
                        color = GymColors.Primary,
                        start = Offset(ox + pf.x[a].toFloat() * scale, oy + pf.y[a].toFloat() * scale),
                        end = Offset(ox + pf.x[b].toFloat() * scale, oy + pf.y[b].toFloat() * scale),
                        strokeWidth = 6f,
                        cap = StrokeCap.Round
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
                            color = if (js.ok) GymColors.Success else GymColors.Error,
                            radius = 12f,
                            center = center
                        )
                        drawCircle(color = Color.White, radius = 12f, center = center, style = Stroke(width = 3f))
                    } else {
                        drawCircle(
                            color = if (js.ok) GymColors.Primary.copy(alpha = 0.8f) else GymColors.Outline.copy(alpha = 0.6f),
                            radius = 6f,
                            center = center
                        )
                    }
                }
            } else {
                for (j in 0 until 17) {
                    if (pf.conf[j] >= 0.3 && pf.x[j].isFinite() && pf.y[j].isFinite()) {
                        val center = Offset(ox + pf.x[j].toFloat() * scale, oy + pf.y[j].toFloat() * scale)
                        drawCircle(color = GymColors.Primary, radius = 8f, center = center)
                        drawCircle(color = Color.White, radius = 8f, center = center, style = Stroke(width = 2.5f))
                    }
                }
            }
        }

        // Live Primary Joint Angle Pill near the active joint (matches Stitch "92°" HUD callout)
        val pfAngle = latestFrame
        if (recording && gate == StandardGate.A_CUE_READY && pfAngle != null && pfAngle.valid && frameW > 0 && frameH > 0 && viewSize.width > 0 && viewSize.height > 0) {
            val activeSide = preflight?.side ?: "l"
            val badge = computePrimaryAngleBadge(pfAngle, effectiveExercise, activeSide)
            if (badge != null) {
                val scale = min(viewSize.width / frameW.toFloat(), viewSize.height / frameH.toFloat())
                val ox = (viewSize.width - frameW * scale) * 0.5f
                val oy = (viewSize.height - frameH * scale) * 0.5f
                val marginPx = with(density) { 12.dp.roundToPx() }
                val offsetX = with(density) { 18.dp.roundToPx() }
                val offsetY = with(density) { 14.dp.roundToPx() }
                val px = (ox + badge.jointX * scale - offsetX - 36f)
                    .roundToInt()
                    .coerceIn(marginPx, (viewSize.width - 160).coerceAtLeast(marginPx))
                val py = (oy + badge.jointY * scale - offsetY)
                    .roundToInt()
                    .coerceIn(220, (viewSize.height - 260).coerceAtLeast(220))

                Box(
                    modifier = Modifier
                        .offset { IntOffset(px, py) }
                        .clip(RoundedCornerShape(8.dp))
                        .background(GymColors.Scrim.copy(alpha = 0.78f))
                        .border(1.dp, GymColors.Primary.copy(alpha = 0.85f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "${badge.label} ${badge.deg}°",
                        style = GymMono.Small.copy(fontWeight = FontWeight.SemiBold),
                        color = GymColors.Primary
                    )
                }
            }
        }

        // Top & Bottom gradient scrims (keeps center lifter completely unobstructed)
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(180.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(GymColors.Scrim.copy(alpha = 0.85f), GymColors.Scrim.copy(alpha = 0.38f), Color.Transparent)
                    )
                )
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(200.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, GymColors.Scrim.copy(alpha = 0.55f), GymColors.Scrim.copy(alpha = 0.90f))
                    )
                )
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
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GymIconCircleButton(
                    icon = GymIcons.ArrowBack,
                    contentDescription = "Back to home",
                    onClick = onBack,
                    size = 48.dp,
                    containerColor = GymColors.Scrim.copy(alpha = 0.7f),
                    iconTint = GymColors.OnSurface,
                    borderColor = GymColors.OutlineVariant
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clickable(enabled = !recording) {
                            showExercisePicker = !showExercisePicker
                        }
                        .padding(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = ExerciseDisplayNames.labelFor(effectiveExercise),
                        style = MaterialTheme.typography.titleLarge,
                        color = GymColors.OnSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    // Real gate qualifier; never a hardcoded tier claim.
                    Text(
                        text = "${coachGateQualifier(gate)} · ${preset.view} view",
                        style = MaterialTheme.typography.bodyMedium,
                        color = GymColors.OnSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Animated inline exercise selector strip
            AnimatedVisibility(
                visible = !recording && showExercisePicker,
                enter = if (reducedMotion) {
                    EnterTransition.None
                } else {
                    fadeIn(tween(GymMotion.SURFACE_ENTER_MS)) + expandVertically()
                },
                exit = if (reducedMotion) {
                    ExitTransition.None
                } else {
                    fadeOut(tween(GymMotion.SURFACE_EXIT_MS)) + shrinkVertically()
                }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Exercises.PRESETS.keys.forEach { ex ->
                        GymPillChip(
                            label = ExerciseDisplayNames.labelFor(ex),
                            selected = effectiveExercise == ex,
                            onClick = {
                                onExerciseChange(ex)
                                showExercisePicker = false
                            }
                        )
                    }
                }
            }

            // One framing banner (or REC) and, while recording, the rep counter
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f).padding(end = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AnimatedContent(
                        targetState = recording,
                        transitionSpec = {
                            if (reducedMotion) {
                                EnterTransition.None togetherWith
                                    ExitTransition.None
                            } else {
                                val enterSpec = tween<IntOffset>(
                                    GymMotion.SURFACE_ENTER_MS,
                                    easing = GymMotion.EaseSurfaceEnter
                                )
                                val exitSpec = tween<IntOffset>(
                                    GymMotion.SURFACE_EXIT_MS,
                                    easing = GymMotion.EaseSurfaceExit
                                )
                                (fadeIn(
                                    tween(
                                        GymMotion.SURFACE_ENTER_MS,
                                        easing = GymMotion.EaseSurfaceEnter
                                    )
                                ) + slideInVertically(enterSpec) { it / 4 }
                                ) togetherWith (fadeOut(
                                    tween(
                                        GymMotion.SURFACE_EXIT_MS,
                                        easing = GymMotion.EaseSurfaceExit
                                    )
                                ) + slideOutVertically(exitSpec) { it / 4 })
                            }
                        },
                        label = "hudBanner"
                    ) { isRecording ->
                    if (isRecording) {
                        val mm = recElapsedSec / 60
                        val ss = recElapsedSec % 60
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(GymColors.Scrim.copy(alpha = 0.78f))
                                .border(1.dp, GymColors.Primary, CircleShape)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(GymColors.Primary)
                            )
                            Text(
                                text = String.format(Locale.US, "REC %02d:%02d", mm, ss),
                                style = GymMono.Small,
                                color = GymColors.OnSurface
                            )
                        }
                    } else {
                        val pf = preflight
                        val isError = errorMsg != null
                        val msg = when {
                            isError -> errorMsg!!
                            !backendReady -> modelStatus
                            pf?.ready == true -> "Ready — hold position"
                            else -> pf?.prompt ?: "Step back until your whole body is in frame"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (isError) GymColors.ErrorContainer.copy(alpha = 0.92f)
                                    else GymColors.Scrim.copy(alpha = 0.72f)
                                )
                                .border(
                                    1.dp,
                                    if (isError) GymColors.Error else GymColors.OutlineVariant,
                                    RoundedCornerShape(12.dp)
                                )
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = GymIcons.BodyScan,
                                contentDescription = null,
                                tint = if (isError) GymColors.OnErrorContainer
                                else GymColors.OnSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (isError) GymColors.OnErrorContainer
                                else GymColors.OnSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    }
                }

                // Rep counter only once the set has started.
                AnimatedVisibility(
                    visible = recording,
                    enter = if (reducedMotion) {
                        EnterTransition.None
                    } else {
                        fadeIn(
                            tween(
                                GymMotion.SURFACE_ENTER_MS,
                                easing = GymMotion.EaseSurfaceEnter
                            )
                        ) + slideInVertically(
                            tween(
                                GymMotion.SURFACE_ENTER_MS,
                                easing = GymMotion.EaseSurfaceEnter
                            )
                        ) { full -> full / 4 }
                    },
                    exit = if (reducedMotion) {
                        ExitTransition.None
                    } else {
                        fadeOut(
                            tween(
                                GymMotion.SURFACE_EXIT_MS,
                                easing = GymMotion.EaseSurfaceExit
                            )
                        ) + slideOutVertically(
                            tween(
                                GymMotion.SURFACE_EXIT_MS,
                                easing = GymMotion.EaseSurfaceExit
                            )
                        ) { full -> full / 4 }
                    }
                ) {
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(GymColors.Scrim.copy(alpha = 0.78f))
                        .border(1.dp, GymColors.OutlineVariant, RoundedCornerShape(16.dp))
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    Text(
                        text = "Reps",
                        style = MaterialTheme.typography.bodyMedium,
                        color = GymColors.OnSurfaceVariant
                    )
                    Text(
                        text = String.format(Locale.US, "%d", liveReps),
                        style = GymTokens.Type.StatNumber.copy(fontSize = 64.sp, lineHeight = 64.sp),
                        color = GymColors.Primary,
                        modifier = Modifier.graphicsLayer {
                            scaleX = repScale
                            scaleY = repScale
                        }
                    )
                }
                }
            }

            AnimatedVisibility(
                visible = !recording && autoStartEnabled &&
                    readyHoldProgress > 0f,
                enter = if (reducedMotion) {
                    EnterTransition.None
                } else {
                    fadeIn(
                        tween(
                            GymMotion.SURFACE_ENTER_MS,
                            easing = GymMotion.EaseSurfaceEnter
                        )
                    )
                },
                exit = if (reducedMotion) {
                    ExitTransition.None
                } else {
                    fadeOut(
                        tween(
                            GymMotion.SURFACE_EXIT_MS,
                            easing = GymMotion.EaseSurfaceExit
                        )
                    )
                }
            ) {
                LinearProgressIndicator(
                    progress = { readyHoldProgress },
                    color = GymColors.Primary,
                    trackColor = GymColors.Scrim.copy(alpha = 0.5f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape)
                )
            }
        }

        // Fixed control area (no scroll): Start set in the thumb zone,
        // flip / voice / auto-start as quiet icons below it.
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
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
                    text = "Analysis runs on your phone. Only set measurements are " +
                        "sent if you use the AI coach.",
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant
                )
            }
            if (recording) {
                GymPrimaryButton(
                    text = "Stop and finish set",
                    onClick = { stopAndScore() },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp)
                )
            } else {
                GymPrimaryButton(
                    text = if (scoring) "Scoring..." else "Start set",
                    onClick = { startRecording() },
                    enabled = backendReady && !scoring,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                HudTogglePill(
                    label = if (autoStartEnabled) "Auto-start on" else "Auto-start off",
                    icon = GymIcons.Bolt,
                    active = autoStartEnabled,
                    onClick = { autoStartEnabled = !autoStartEnabled }
                )
                Spacer(Modifier.width(16.dp))
                GymIconCircleButton(
                    icon = GymIcons.FlipCamera,
                    contentDescription = if (useFrontCamera) {
                        "Flip to back camera"
                    } else {
                        "Flip to front camera"
                    },
                    onClick = { if (!recording) useFrontCamera = !useFrontCamera },
                    size = 48.dp,
                    containerColor = GymColors.Scrim.copy(alpha = 0.72f),
                    iconTint = if (recording) {
                        GymColors.OnSurfaceVariant.copy(alpha = 0.4f)
                    } else {
                        GymColors.OnSurface
                    },
                    borderColor = GymColors.OutlineVariant
                )
                Spacer(Modifier.width(16.dp))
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
                        GymColors.Primary
                    } else {
                        GymColors.OnSurfaceVariant
                    },
                    borderColor = GymColors.OutlineVariant
                )
            }
        }
    }
}

@Composable
private fun HudTogglePill(
    label: String,
    icon: ImageVector,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val bg = GymColors.Scrim.copy(alpha = 0.72f)
    val animSpec = tween<Color>(GymMotion.STATE_CHANGE_MS, easing = GymMotion.EaseStateChange)
    val border by animateColorAsState(
        targetValue = if (active) GymColors.Primary else GymColors.OutlineVariant,
        animationSpec = animSpec,
        label = "hudBorder"
    )
    val fg by animateColorAsState(
        targetValue = when {
            !enabled -> GymColors.OnSurfaceVariant.copy(alpha = 0.4f)
            active -> GymColors.Primary
            else -> GymColors.OnSurface
        },
        animationSpec = animSpec,
        label = "hudFg"
    )
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, border, CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = GymTokens.Size.MinTouchTarget)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(14.dp)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            ),
            color = fg,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}
