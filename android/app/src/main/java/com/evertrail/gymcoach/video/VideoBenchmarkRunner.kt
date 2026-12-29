package com.evertrail.gymcoach.video

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import androidx.core.graphics.createBitmap
import com.evertrail.gymcoach.pose.AccelMode
import com.evertrail.gymcoach.pose.BackendKind
import com.evertrail.gymcoach.pose.MediaPipePoseBackend
import com.evertrail.gymcoach.pose.ModelDownloader
import com.evertrail.gymcoach.pose.PoseBackend
import com.evertrail.gymcoach.pose.PoseFrame
import com.evertrail.gymcoach.pose.RtmPoseOnnxBackend
import com.evertrail.gymcoach.profile.BodyProfile
import com.evertrail.gymcoach.reference.BundledStandards
import com.evertrail.gymcoach.reference.DtwAligner
import com.evertrail.gymcoach.reference.DtwAnalysisResult
import com.evertrail.gymcoach.reference.ReferenceTemplate
import com.evertrail.gymcoach.reference.RepCountResult
import com.evertrail.gymcoach.reference.StandardGate
import com.evertrail.gymcoach.reference.StandardRepCounter
import com.evertrail.gymcoach.trainer.AnalysisTypes
import com.evertrail.gymcoach.trainer.BackOutline
import com.evertrail.gymcoach.trainer.CameraViews
import com.evertrail.gymcoach.trainer.NotMeasuredItem
import com.evertrail.gymcoach.trainer.PoseTrack
import com.evertrail.gymcoach.trainer.Rep
import com.evertrail.gymcoach.trainer.ScoredItem
import com.evertrail.gymcoach.trainer.ScoredRep
import com.evertrail.gymcoach.trainer.SetSummary
import com.evertrail.gymcoach.trainer.TrainingStyle
import com.evertrail.gymcoach.trainer.VideoMeta
import com.evertrail.gymcoach.trainer.WorkoutAnalyzer
import com.evertrail.gymcoach.trainer.WorkoutResult
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class BenchmarkMetrics(
    val backendLabel: String,
    val activeAccel: String,
    val framesProcessed: Int,
    val videoWidth: Int,
    val videoHeight: Int,
    val decodeMs: Long,
    val poseMs: Long,
    val mathMs: Long,
    val totalMs: Long
) {
    val avgPoseMsPerFrame: Double get() = if (framesProcessed > 0) poseMs.toDouble() / framesProcessed else 0.0
    val effectivePoseFps: Double get() = if (poseMs > 0) framesProcessed * 1000.0 / poseMs else 0.0
}

data class KeyframeSnapshot(
    val label: String,
    val frameIndex: Int,
    val bitmap: Bitmap
)

data class WorkoutRunOutput(
    val benchmark: BenchmarkMetrics,
    val result: WorkoutResult,
    val jsonString: String,
    val snapshots: List<KeyframeSnapshot>,
    val recording: PoseRecording? = null
)

/** In memory only. The user explicitly chooses whether to create a file. */
data class PoseRecording(
    val raw: PoseTrack,
    val liveTimeMs: LongArray? = null,
    val trainingStyle: TrainingStyle? = null,
    val customThresholds: Boolean = false,
    val referenceCount: RepCountResult? = null,
    val id: String = UUID.randomUUID().toString()
)

data class CustomWorkoutOutput(
    val benchmark: BenchmarkMetrics,
    val dtw: DtwAnalysisResult,
    val jsonString: String,
    val snapshots: List<KeyframeSnapshot>,
    val recording: PoseRecording? = null
)

private data class ExtractResult(
    val track: PoseTrack,
    val activeAccel: String,
    val decodeMs: Long,
    val poseMs: Long,
    val snapshots: List<KeyframeSnapshot>,
    /** Source frame numbers for indexed decodes. Timed decodes use the sampled FPS. */
    val sourceIndices: IntArray
)

object VideoBenchmarkRunner {

    private const val MAX_SAMPLED_FRAMES = 900
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    private fun postProgress(onProgress: (String, Float) -> Unit, msg: String, frac: Float) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            onProgress(msg, frac)
        } else {
            mainHandler.post { onProgress(msg, frac) }
        }
    }

    private val scalePaint = Paint(Paint.FILTER_BITMAP_FLAG)

    /**
     * Draws any decoded Bitmap (including HARDWARE / HDR RGBA_1010102) cleanly into
     * a reusable constant-size ARGB_8888 target buffer without mutating frame dimensions.
     */
    private fun drawIntoFixedBuffer(
        rawBmp: Bitmap,
        target: Bitmap,
        canvas: Canvas,
        fixedW: Int,
        fixedH: Int
    ) {
        val srcW = rawBmp.width.coerceAtLeast(1)
        val srcH = rawBmp.height.coerceAtLeast(1)
        canvas.drawColor(Color.BLACK)
        try {
            canvas.drawBitmap(rawBmp, Rect(0, 0, srcW, srcH), Rect(0, 0, fixedW, fixedH), scalePaint)
        } catch (_: Throwable) {
            val copied = rawBmp.copy(Bitmap.Config.ARGB_8888, false)
            if (copied != null) {
                try {
                    canvas.drawBitmap(copied, Rect(0, 0, copied.width, copied.height), Rect(0, 0, fixedW, fixedH), scalePaint)
                } finally {
                    copied.recycle()
                }
            }
        } finally {
            rawBmp.recycle()
        }
    }

    private fun decodeSingleScaledFrame(
        retriever: MediaMetadataRetriever,
        timeUs: Long,
        outW: Int,
        outH: Int
    ): Bitmap? {
        try {
            val scaled = retriever.getScaledFrameAtTime(
                timeUs,
                MediaMetadataRetriever.OPTION_CLOSEST,
                outW,
                outH
            )
            if (scaled != null) return scaled
        } catch (_: Throwable) {
            // Retry at the requested time. A nearby keyframe may be seconds away.
        }
        return try {
            retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
        } catch (_: Throwable) {
            null
        }
    }

    private suspend fun extractInternal(
        context: Context,
        videoUri: Uri,
        backendKind: BackendKind,
        accelMode: AccelMode,
        maxDimension: Int,
        keepSnapshots: Boolean,
        targetMaxFps: Double = 30.0,
        collectBackOutline: Boolean = false,
        onProgress: (String, Float) -> Unit
    ): ExtractResult {
        val appContext = context.applicationContext
        val modelFile = ModelDownloader.ensureModel(appContext, backendKind) { msg ->
            postProgress(onProgress, msg, 0.05f)
        }

        postProgress(onProgress, "Initializing ${backendKind.label} (${accelMode.label})...", 0.1f)

        // Pin backend init, frame inference, and close() onto a single dedicated thread
        // so EGL/OpenGL GPU contexts and JNI state never cross threads.
        val executor = Executors.newSingleThreadExecutor()
        val singleDispatcher = executor.asCoroutineDispatcher()
        return try {
            withContext(singleDispatcher) {
                var backend: PoseBackend? = null
                val retriever = MediaMetadataRetriever()
                var pfd: ParcelFileDescriptor? = null
                var workBmp: Bitmap? = null

                val xs = ArrayList<DoubleArray>()
                val ys = ArrayList<DoubleArray>()
                val cs = ArrayList<DoubleArray>()
                val valids = ArrayList<Boolean>()
                val wxs = ArrayList<DoubleArray>()
                val wys = ArrayList<DoubleArray>()
                val wzs = ArrayList<DoubleArray>()
                val outlines = if (collectBackOutline) ArrayList<Double>() else null
                var any3d = false
                var decodeNs = 0L
                var poseNs = 0L
                var fixedW = 0
                var fixedH = 0
                val cachedBitmaps = HashMap<Int, Bitmap>()

                try {
                    backend = when (backendKind) {
                        BackendKind.MEDIAPIPE_FULL, BackendKind.MEDIAPIPE_HEAVY ->
                            MediaPipePoseBackend(appContext, modelFile, accelMode, collectBackOutline)
                        BackendKind.RTMPOSE_S ->
                            RtmPoseOnnxBackend(modelFile, accelMode)
                    }

                    // Prefer openFileDescriptor for reliable Android 13-16 Photo Picker content:// access
                    pfd = try {
                        appContext.contentResolver.openFileDescriptor(videoUri, "r")
                    } catch (_: Throwable) {
                        null
                    }
                    if (pfd != null) {
                        retriever.setDataSource(pfd.fileDescriptor)
                    } else {
                        retriever.setDataSource(appContext, videoUri)
                    }

                    val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    val totalFramesMeta = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toIntOrNull()
                    val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 720
                    val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 1280
                    val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                    val dispW = if (rot == 90 || rot == 270) rawH else rawW
                    val dispH = if (rot == 90 || rot == 270) rawW else rawH
                    val scale = min(1.0, maxDimension.toDouble() / max(dispW, dispH).toDouble())
                    // Lock constant 4px-aligned dimensions once for optimal OpenGL ES texture alignment
                    fixedW = ((dispW * scale).roundToInt() and 3.inv()).coerceAtLeast(16)
                    fixedH = ((dispH * scale).roundToInt() and 3.inv()).coerceAtLeast(16)

                    val reusableBmp = createBitmap(fixedW, fixedH, Bitmap.Config.ARGB_8888)
                    val reusableCanvas = Canvas(reusableBmp)
                    workBmp = reusableBmp

                    val durationSec = if (durationMs > 0L) durationMs / 1000.0 else 0.0
                    val sourceFps = if (durationSec > 0.05 && totalFramesMeta != null && totalFramesMeta > 0) {
                        (totalFramesMeta / durationSec).coerceIn(10.0, 120.0)
                    } else 30.0

                    val rawSampleCount = when {
                        durationSec > 0.05 -> (durationSec * min(sourceFps, targetMaxFps)).roundToInt().coerceAtLeast(1)
                        totalFramesMeta != null && totalFramesMeta > 0 -> totalFramesMeta
                        else -> 300
                    }
                    val totalToProcess = rawSampleCount.coerceAtMost(MAX_SAMPLED_FRAMES)
                    val effectiveFps = if (durationSec > 0.05) {
                        (totalToProcess / durationSec).coerceIn(1.0, targetMaxFps)
                    } else {
                        min(sourceFps, targetMaxFps)
                    }
                    val maxTimeUs = if (durationMs > 20L) (durationMs - 10L) * 1000L else Long.MAX_VALUE
                    var actualFps = effectiveFps
                    var sampleCount = totalToProcess
                    var decoded = 0
                    val extractor = checkNotNull(backend)

                    val sourceIndices = IntArray(MAX_SAMPLED_FRAMES) { -1 }
                    fun addSample(rawBmp: Bitmap?, timeUs: Long, expected: Int, sourceIndex: Int = -1) {
                        val index = xs.size
                        sourceIndices[index] = sourceIndex
                        val pf = if (rawBmp == null) {
                            // Retain a gap in the original timeline. Dropping the
                            // slot shifts every subsequent rep and shortens pauses.
                            PoseFrame(DoubleArray(17) { Double.NaN }, DoubleArray(17) { Double.NaN },
                                DoubleArray(17), valid = false)
                        } else {
                            drawIntoFixedBuffer(rawBmp, reusableBmp, reusableCanvas, fixedW, fixedH)
                            val tp0 = System.nanoTime()
                            val pose = extractor.extract(reusableBmp, timeUs / 1000L)
                            poseNs += System.nanoTime() - tp0
                            decoded++
                            if (keepSnapshots && index % max(1, expected / 8) == 0 && cachedBitmaps.size < 8) {
                                reusableBmp.copy(Bitmap.Config.ARGB_8888, false)?.let { cachedBitmaps[index] = it }
                            }
                            pose
                        }
                        xs.add(pf.x)
                        ys.add(pf.y)
                        cs.add(pf.conf)
                        valids.add(pf.valid)
                        outlines?.add(pf.backOutlinePct)
                        if (pf.wx != null && pf.wy != null && pf.wz != null) any3d = true
                        wxs.add(pf.wx ?: DoubleArray(17) { Double.NaN })
                        wys.add(pf.wy ?: DoubleArray(17) { Double.NaN })
                        wzs.add(pf.wz ?: DoubleArray(17) { Double.NaN })

                        if (xs.size % 4 == 0 || xs.size == expected) {
                            val frac = 0.1f + 0.85f * xs.size / expected
                            postProgress(onProgress, "Frame ${xs.size} / ~$expected (${extractor.activeAccel})", frac)
                        }
                    }

                    if (totalFramesMeta != null && totalFramesMeta > 0) {
                        val baseStep = if (sourceFps > targetMaxFps * 1.4) {
                            (sourceFps / targetMaxFps).roundToInt().coerceAtLeast(1)
                        } else 1
                        val step = max(baseStep, ceil(totalFramesMeta.toDouble() / MAX_SAMPLED_FRAMES).toInt())
                        if (step <= 4) {
                            val expectedCount = max(1, (totalFramesMeta + step - 1) / step)
                            val batchSize = 12
                            val bitmapParams = MediaMetadataRetriever.BitmapParams().apply {
                                preferredConfig = Bitmap.Config.ARGB_8888
                            }
                            var frameIdx = 0
                            while (frameIdx < totalFramesMeta) {
                                val count = min(batchSize, totalFramesMeta - frameIdx)
                                val td0 = System.nanoTime()
                                val frames: List<Bitmap> = try {
                                    retriever.getFramesAtIndex(frameIdx, count, bitmapParams)
                                } catch (_: Throwable) {
                                    emptyList()
                                }
                                decodeNs += (System.nanoTime() - td0)
                                if (frames.isEmpty()) break
                                for (k in frames.indices) {
                                    val srcIdx = frameIdx + k
                                    val rawBmp = frames[k]
                                    if (srcIdx % step != 0) {
                                        rawBmp.recycle()
                                        continue
                                    }
                                    addSample(rawBmp, (srcIdx * 1_000_000.0 / sourceFps).toLong(), expectedCount, srcIdx)
                                }
                                frameIdx += frames.size
                            }
                            // If the batch decoder stopped mid-clip, resume
                            // with timed requests at the very same stride.
                            if (xs.isNotEmpty()) {
                                actualFps = sourceFps / step
                                sampleCount = expectedCount
                            }
                        }
                    }

                    for (i in xs.size until sampleCount) {
                        val tUs = (i * 1_000_000.0 / actualFps).toLong().coerceAtMost(maxTimeUs)
                        val td0 = System.nanoTime()
                        val rawBmp = decodeSingleScaledFrame(retriever, tUs, fixedW, fixedH)
                        decodeNs += System.nanoTime() - td0
                        addSample(rawBmp, tUs, sampleCount)
                    }

                    if (decoded == 0) {
                        cachedBitmaps.values.forEach { if (!it.isRecycled) it.recycle() }
                        cachedBitmaps.clear()
                        throw IllegalStateException("Could not decode any video frames. Try a standard MP4 clip.")
                    }

                    val meta = VideoMeta(videoUri.toString(), actualFps, fixedW, fixedH, xs.size)
                    val rawTrack = PoseTrack(
                        meta = meta,
                        x = xs.toTypedArray(),
                        y = ys.toTypedArray(),
                        conf = cs.toTypedArray(),
                        valid = valids.toBooleanArray(),
                        wx = if (any3d) wxs.toTypedArray() else null,
                        wy = if (any3d) wys.toTypedArray() else null,
                        wz = if (any3d) wzs.toTypedArray() else null,
                        backOutlinePct = outlines?.toDoubleArray()
                    )
                    val snaps = cachedBitmaps.entries.sortedBy { it.key }.map { (idx, bmp) ->
                        KeyframeSnapshot(
                            label = "Frame $idx (${String.format(Locale.US, "%.1fs", idx / actualFps)})",
                            frameIndex = idx,
                            bitmap = bmp
                        )
                    }
                    ExtractResult(rawTrack, backend.activeAccel, decodeNs / 1_000_000, poseNs / 1_000_000, snaps, sourceIndices)
                } finally {
                    // Close backend FIRST before recycling workBmp
                    runCatching { backend?.close() }
                    runCatching { workBmp?.recycle() }
                    runCatching { retriever.release() }
                    runCatching { pfd?.close() }
                }
            }
        } finally {
            singleDispatcher.close()
            executor.shutdown()
        }
    }

    /** Prioritize the phases actually discussed in the review, within the eight-frame replay budget. */
    internal fun reviewFrames(result: WorkoutResult): Map<Int, String> {
        val frames = linkedMapOf<Int, String>()
        val examples = result.observations.mapNotNull { it.rep }.distinct().toMutableList()
        if (examples.isEmpty() && result.analysisType == AnalysisTypes.REVIEW) {
            val first = result.reps.indexOfFirst { it.trackingNote == null }
            if (first >= 0) examples.add(first + 1)
        }
        for (number in examples) {
            val rep = result.reps.getOrNull(number - 1)?.rep ?: continue
            for ((index, phase) in listOf(rep.t0 to "start", rep.tMid to "turn", rep.t1 to "end")) {
                if (frames.size < 8 && result.track.valid[index]) frames[index] = "Rep $number · $phase"
            }
        }
        return frames
    }

    private fun reviewSnapshots(
        context: Context, uri: Uri, ext: ExtractResult, result: WorkoutResult
    ): List<KeyframeSnapshot> {
        val wanted = reviewFrames(result)
        if (wanted.isEmpty()) return ext.snapshots
        val frames = ext.snapshots.associateBy { it.frameIndex }.toMutableMap()
        val meta = ext.track.meta
        val decoder = MediaMetadataRetriever()
        try {
            decoder.setDataSource(context, uri)
            for ((t, label) in wanted) {
                val existing = frames[t]
                if (existing != null) {
                    frames[t] = existing.copy(label = label)
                    continue
                }
                val source = ext.sourceIndices[t]
                val raw = if (source >= 0) decoder.getFrameAtIndex(source) else
                    decodeSingleScaledFrame(decoder, (t * 1_000_000.0 / meta.fps).toLong(), meta.width, meta.height)
                if (raw == null) continue
                val bmp = createBitmap(meta.width, meta.height, Bitmap.Config.ARGB_8888)
                drawIntoFixedBuffer(raw, bmp, Canvas(bmp), meta.width, meta.height)
                if (frames.size >= 8) {
                    val nearest = frames.keys.filter { it !in wanted }.minBy { kotlin.math.abs(it - t) }
                    frames.remove(nearest)?.bitmap?.recycle()
                }
                frames[t] = KeyframeSnapshot(label, t, bmp)
            }
        } catch (_: Exception) {
            // Some picker providers cannot reopen a video. Keep the available replay frames.
        } finally {
            runCatching { decoder.release() }
        }
        return frames.values.sortedBy { it.frameIndex }
    }

    suspend fun extractTrackOnly(
        context: Context,
        videoUri: Uri,
        backendKind: BackendKind,
        accelMode: AccelMode,
        maxDimension: Int = 720,
        onProgress: (String, Float) -> Unit
    ): PoseTrack = extractInternal(
        context, videoUri, backendKind, accelMode, maxDimension, keepSnapshots = false, onProgress = onProgress
    ).track

    /**
     * Preset (trainer) video analysis. [selectedView]/[analysisType]
     * are the Analyze-a-video setup selections: the view selects the
     * matching preset variant where one exists and the scope withholds
     * score/cues beyond what was asked for (see [WorkoutAnalyzer]).
     * Both null = legacy/auto-detect run, unchanged.
     */
    suspend fun run(
        context: Context,
        videoUri: Uri,
        heightCm: Double,
        exercise: String,
        backendKind: BackendKind,
        accelMode: AccelMode,
        maxDimension: Int = 720,
        overridesJson: String? = null,
        profile: BodyProfile? = null,
        targetMaxFps: Double = 30.0,
        trainingStyle: TrainingStyle = TrainingStyle.BALANCED,
        selectedView: String? = null,
        analysisType: String? = null,
        scopeNote: String? = null,
        requestedAnalysisType: String? = null,
        onProgress: (String, Float) -> Unit
    ): WorkoutRunOutput {
        val tStart = System.nanoTime()
        val ext = extractInternal(
            context, videoUri, backendKind, accelMode, maxDimension, keepSnapshots = true,
            collectBackOutline = BackOutline.shouldCollect(exercise, selectedView, analysisType),
            targetMaxFps = targetMaxFps, onProgress = onProgress
        )
        postProgress(onProgress, "Running rep counting & form scoring...", 0.97f)
        return withContext(Dispatchers.Default) {
            val tm0 = System.nanoTime()
            val result = WorkoutAnalyzer.analyze(
                raw = ext.track,
                heightCm = heightCm,
                exerciseOverride = exercise,
                overridesJson = overridesJson,
                profile = profile,
                trainingStyle = trainingStyle,
                selectedView = selectedView,
                analysisType = analysisType,
                scopeNote = scopeNote,
                requestedAnalysisType = requestedAnalysisType
            )
            val jsonStr = result.toJson().toString(2)
            val mathNs = System.nanoTime() - tm0
            val replayStart = System.nanoTime()
            val snapshots = reviewSnapshots(context, videoUri, ext, result)
            val replayMs = (System.nanoTime() - replayStart) / 1_000_000
            val totalNs = System.nanoTime() - tStart

            val bench = BenchmarkMetrics(
                backendLabel = backendKind.label,
                activeAccel = ext.activeAccel,
                framesProcessed = ext.track.size,
                videoWidth = ext.track.meta.width,
                videoHeight = ext.track.meta.height,
                decodeMs = ext.decodeMs + replayMs,
                poseMs = ext.poseMs,
                mathMs = mathNs / 1_000_000,
                totalMs = totalNs / 1_000_000
            )
            postProgress(onProgress, "Done!", 1.0f)
            WorkoutRunOutput(bench, result, jsonStr, snapshots,
                PoseRecording(ext.track, trainingStyle = trainingStyle, customThresholds = !overridesJson.isNullOrBlank()))
        }
    }

    suspend fun runCustomTemplate(
        context: Context,
        videoUri: Uri,
        heightCm: Double,
        template: ReferenceTemplate,
        backendKind: BackendKind,
        accelMode: AccelMode,
        maxDimension: Int = 720,
        profile: BodyProfile? = null,
        onProgress: (String, Float) -> Unit
    ): CustomWorkoutOutput {
        val tStart = System.nanoTime()
        val ext = extractInternal(
            context, videoUri, backendKind, accelMode, maxDimension, keepSnapshots = true, onProgress = onProgress
        )
        postProgress(onProgress, "Running Sakoe-Chiba DTW alignment...", 0.97f)
        return withContext(Dispatchers.Default) {
            val tm0 = System.nanoTime()
            val dtw = DtwAligner.analyzeAgainstTemplate(
                raw = ext.track,
                template = template,
                heightCm = heightCm,
                profile = profile
            )
            val jsonStr = dtw.toJson().toString(2)
            val mathNs = System.nanoTime() - tm0
            val totalNs = System.nanoTime() - tStart

            val bench = BenchmarkMetrics(
                backendLabel = backendKind.label,
                activeAccel = ext.activeAccel,
                framesProcessed = ext.track.size,
                videoWidth = ext.track.meta.width,
                videoHeight = ext.track.meta.height,
                decodeMs = ext.decodeMs,
                poseMs = ext.poseMs,
                mathMs = mathNs / 1_000_000,
                totalMs = totalNs / 1_000_000
            )
            postProgress(onProgress, "Done!", 1.0f)
            CustomWorkoutOutput(bench, dtw, jsonStr, ext.snapshots, PoseRecording(ext.track, referenceCount = dtw.repCount))
        }
    }

    /**
     * Standards comparison for a catalog exercise with no trainer
     * preset, driven by the Analyze-a-video selections: the declared
     * [selectedView] picks the per-view standard record for
     * [standardBaseId] (exact view wins; otherwise closest record with
     * the mismatch labelled), and [analysisType] scopes the claims to
     * what that record's audit gate supports:
     * - full: only gate A earns score + fix-first cue; a thinner
     *   record downgrades the run to range-and-tempo, labelled.
     * - range_tempo: range differences vs reference (worded as
     *   differences, not faults) plus tempo unless the record
     *   suppresses tempo / is gate C; never a form score or cue.
     * - count_reps: rep count only (StandardRepCounter honesty
     *   gating), no score, cues, or form metrics.
     *
     * Returns the same [WorkoutRunOutput] shape as the preset path so
     * the result screen, persistence, and form history work unchanged.
     */
    suspend fun runStandardComparison(
        context: Context,
        videoUri: Uri,
        heightCm: Double,
        catalogSlug: String,
        exerciseLabel: String,
        standardBaseId: String,
        selectedView: String?,
        analysisType: String?,
        backendKind: BackendKind,
        accelMode: AccelMode,
        maxDimension: Int = 720,
        profile: BodyProfile? = null,
        targetMaxFps: Double = 30.0,
        onProgress: (String, Float) -> Unit
    ): WorkoutRunOutput {
        val tStart = System.nanoTime()
        val declaredView = CameraViews.normalize(selectedView)
        val selection = withContext(Dispatchers.IO) {
            BundledStandards.selectForView(
                BundledStandards.load(context.applicationContext),
                standardBaseId,
                declaredView
            )
        } ?: throw IllegalArgumentException(
            "No reference standard is linked to $exerciseLabel yet, " +
                "so camera analysis is not available for it."
        )
        val standard = selection.standard
        val ext = extractInternal(
            context, videoUri, backendKind, accelMode, maxDimension,
            keepSnapshots = true, targetMaxFps = targetMaxFps,
            onProgress = onProgress
        )
        postProgress(onProgress, "Comparing against the reference standard...", 0.97f)
        return withContext(Dispatchers.Default) {
            val tm0 = System.nanoTime()
            val dtw = DtwAligner.analyzeAgainstTemplate(
                raw = ext.track,
                template = standard.template,
                heightCm = heightCm,
                profile = profile
            )
            val result = standardResult(
                dtw = dtw,
                catalogSlug = catalogSlug,
                exerciseLabel = exerciseLabel,
                standard = standard,
                exactViewMatch = selection.exactViewMatch,
                declaredView = declaredView,
                requestedScope = AnalysisTypes.normalize(analysisType)
                    ?: AnalysisTypes.RANGE_TEMPO,
                heightCm = heightCm
            )
            val jsonStr = scopedStandardJson(dtw, result)
            val mathNs = System.nanoTime() - tm0
            val totalNs = System.nanoTime() - tStart
            val bench = BenchmarkMetrics(
                backendLabel = backendKind.label,
                activeAccel = ext.activeAccel,
                framesProcessed = ext.track.size,
                videoWidth = ext.track.meta.width,
                videoHeight = ext.track.meta.height,
                decodeMs = ext.decodeMs,
                poseMs = ext.poseMs,
                mathMs = mathNs / 1_000_000,
                totalMs = totalNs / 1_000_000
            )
            postProgress(onProgress, "Done!", 1.0f)
            WorkoutRunOutput(bench, result, jsonStr, ext.snapshots, PoseRecording(ext.track, referenceCount = dtw.repCount))
        }
    }

    private fun gateLetter(gate: StandardGate): String = when (gate) {
        StandardGate.A_CUE_READY -> "A"
        StandardGate.B_LIMITED -> "B"
        StandardGate.C_LIMITED -> "C"
    }

    private fun prettyJoint(joint: String): String =
        joint.replace('_', ' ').replaceFirstChar { it.uppercaseChar() }

    /** DTW comparison -> scoped [WorkoutResult]; see [runStandardComparison]. */
    internal fun standardResult(
        dtw: DtwAnalysisResult,
        catalogSlug: String,
        exerciseLabel: String,
        standard: com.evertrail.gymcoach.reference.BundledStandard,
        exactViewMatch: Boolean,
        declaredView: String?,
        requestedScope: String,
        heightCm: Double
    ): WorkoutResult {
        require(requestedScope != AnalysisTypes.REVIEW) { "Use the within-set analyzer for rep review." }
        val gate = standard.gate
        val effectiveScope = if (
            requestedScope == AnalysisTypes.FULL &&
            (gate != StandardGate.A_CUE_READY || !exactViewMatch)
        ) {
            AnalysisTypes.RANGE_TEMPO
        } else {
            requestedScope
        }
        val tempoAllowed = !standard.suppressTempo &&
            gate != StandardGate.C_LIMITED
        val fps = dtw.track.meta.fps

        val warnings = dtw.warnings.toMutableList()
        if (declaredView != null && !exactViewMatch) {
            warnings.add(
                0,
                "You selected a $declaredView view, but no $declaredView-view " +
                    "reference exists for $exerciseLabel. The closest record " +
                    "(${standard.cameraView} view, gate ${gateLetter(gate)}) was " +
                    "used — treat the comparison as approximate and re-film " +
                    "from the ${standard.cameraView} for a matched check."
            )
        }
        if (effectiveScope != requestedScope) {
            warnings.add(
                0,
                "Full form requires an A reference matching your view. Showing a limited comparison."
            )
        }
        when (effectiveScope) {
            AnalysisTypes.COUNT_REPS -> warnings.add(
                0,
                "Rep count only (${declaredView ?: dtw.view} view): " +
                    (dtw.repCount?.let { StandardRepCounter.describe(it) }
                        ?: "${dtw.reps.size} reps detected") +
                    ". No form score or cues were produced."
            )
            AnalysisTypes.RANGE_TEMPO -> {
                warnings.add(
                    0,
                    "Range${if (tempoAllowed) " and tempo" else ""} only " +
                        "(${declaredView ?: dtw.view} view, gate " +
                        "${gateLetter(gate)} reference): differences from the " +
                        "reference are shown as differences, not faults. This " +
                        "is not a full form check and no form score is shown." +
                        if (!tempoAllowed) {
                            " Tempo is not claimed from this reference."
                        } else {
                            ""
                        }
                )
                // Largest range differences, plain wording (the scoped
                // claim itself, visible without expanding anything).
                val topDiffs = dtw.reps.flatMap { it.keyDiffs }
                    .groupBy { "${it.joint}_${it.phase}" }
                    .values
                    .map { group -> group.maxBy { kotlin.math.abs(it.diffDeg) } }
                    .sortedByDescending { kotlin.math.abs(it.diffDeg) }
                    .take(3)
                if (topDiffs.isNotEmpty()) {
                    warnings.add(
                        "Range vs reference: " + topDiffs.joinToString("; ") { kd ->
                            val sign = if (kd.diffDeg >= 0) "+" else ""
                            "${prettyJoint(kd.joint)} at ${kd.phase.replace('_', ' ')} " +
                                String.format(
                                    Locale.US, "%.0f° vs ref %.0f° (%s%.0f°)",
                                    kd.userDeg, kd.refDeg, sign, kd.diffDeg
                                )
                        } + "."
                    )
                }
                if (tempoAllowed && dtw.reps.isNotEmpty()) {
                    warnings.add(
                        String.format(
                            Locale.US,
                            "Tempo vs reference: you %.1fs up / %.1fs down · " +
                                "reference %.1fs up / %.1fs down.",
                            dtw.reps.map { it.liftS }.average(),
                            dtw.reps.map { it.lowerS }.average(),
                            standard.template.avgLiftS,
                            standard.template.avgLowerS
                        )
                    )
                }
            }
            else -> Unit // full, gate A: score + cue below
        }

        val tol = standard.template.toleranceDeg
        // The angle counter can reject shallow or uncertain movements
        // that still produced height cycles for the form comparison.
        val reps = if (effectiveScope == AnalysisTypes.COUNT_REPS && dtw.repCount != null) {
            dtw.repCount.countedWindows.map { window ->
                ScoredRep(window, emptyMap(), emptyList(), null, null, null)
            }
        } else dtw.reps.map { r ->
            val t0 = (r.startS * fps).roundToInt().coerceAtLeast(0)
            val t1 = (r.endS * fps).roundToInt().coerceAtLeast(t0)
            val tMid = r.turnFrame ?: (t0 + t1) / 2
            val items = when (effectiveScope) {
                AnalysisTypes.COUNT_REPS -> emptyList()
                AnalysisTypes.FULL -> r.keyDiffs.map { kd ->
                    val excess = max(
                        0.0,
                        kotlin.math.abs(kd.diffDeg) - tol
                    )
                    ScoredItem(
                        id = "${kd.joint}_${kd.phase}",
                        label = "${prettyJoint(kd.joint)} at " +
                            kd.phase.replace('_', ' '),
                        at = kd.phase,
                        value = kd.userDeg,
                        score = (1.0 - (excess / 30.0).coerceIn(0.0, 1.0)),
                        passed = !kd.outsideTolerance,
                        weight = kd.weight,
                        fix = if (kd.outsideTolerance) {
                            val sign = if (kd.diffDeg >= 0) "+" else ""
                            String.format(
                                Locale.US,
                                "At %s: %s %.0f° vs ref %.0f° (%s%.0f°)",
                                kd.phase.replace('_', ' '),
                                prettyJoint(kd.joint).lowercase(Locale.US),
                                kd.userDeg, kd.refDeg, sign, kd.diffDeg
                            )
                        } else {
                            null
                        }
                    )
                }
                else -> r.keyDiffs.map { kd ->
                    // Range difference only: value vs reference, no
                    // pass/fail, score, or fault wording (gate B/C).
                    ScoredItem(
                        id = "${kd.joint}_${kd.phase}",
                        label = "${prettyJoint(kd.joint)} at " +
                            "${kd.phase.replace('_', ' ')} " +
                            String.format(Locale.US, "(ref %.0f°)", kd.refDeg),
                        at = kd.phase,
                        value = kd.userDeg,
                        score = null,
                        passed = null,
                        weight = kd.weight,
                        fix = null
                    )
                }
            }
            val metrics = when (effectiveScope) {
                AnalysisTypes.COUNT_REPS -> emptyMap()
                else -> buildMap {
                    if (tempoAllowed || effectiveScope == AnalysisTypes.FULL) {
                        put("lift_s", r.liftS)
                        put("lower_s", r.lowerS)
                        put("tempo_lift_ratio", r.tempoLiftRatio)
                        put("tempo_lower_ratio", r.tempoLowerRatio)
                    }
                    if (effectiveScope == AnalysisTypes.FULL) {
                        put("dtw_mean_error_deg", r.dtwMeanErrorDeg)
                    }
                    r.keyDiffs.forEach { kd ->
                        put("${kd.joint}_${kd.phase}_deg", kd.userDeg)
                        put("${kd.joint}_${kd.phase}_diff_deg", kd.diffDeg)
                    }
                }
            }
            ScoredRep(
                rep = Rep(
                    t0 = t0, tMid = tMid, t1 = t1,
                    start = standard.template.start,
                    holdLo = tMid, holdHi = tMid, e0 = t0, e1 = t1
                ),
                metrics = metrics,
                items = items,
                score = if (effectiveScope == AnalysisTypes.FULL) r.score else null,
                topFix = if (effectiveScope == AnalysisTypes.FULL) r.topFix else null,
                topItem = null
            )
        }

        val summary = if (effectiveScope == AnalysisTypes.FULL) {
            val scores = reps.mapNotNull { it.score }
            SetSummary(
                score = dtw.setScore,
                repeated = null,
                nReps = reps.size,
                bestRep = reps.indices.filter { reps[it].score != null }
                    .maxByOrNull { reps[it].score!! }?.plus(1),
                worstRep = reps.indices.filter { reps[it].score != null }
                    .minByOrNull { reps[it].score!! }?.plus(1),
                fixFirst = dtw.topRepeatedFix,
                scoreTrendDelta = if (scores.size >= 2) {
                    scores.last() - scores.first()
                } else {
                    null
                }
            )
        } else {
            SetSummary(
                score = null, repeated = null, nReps = reps.size,
                bestRep = null, worstRep = null, fixFirst = null
            )
        }

        val notMeasured = dtw.notMeasured.toMutableList()
        when (effectiveScope) {
            AnalysisTypes.COUNT_REPS -> notMeasured.add(
                NotMeasuredItem(
                    "form_checks", "Form checks",
                    "Not checked — this was a rep-count-only analysis"
                )
            )
            AnalysisTypes.RANGE_TEMPO -> {
                notMeasured.add(
                    NotMeasuredItem(
                        "form_score", "Full form score and cue",
                        "Not claimed — gate ${gateLetter(gate)} reference " +
                            "supports range${if (tempoAllowed) " and tempo" else ""} only"
                    )
                )
                if (!tempoAllowed) {
                    notMeasured.add(
                        NotMeasuredItem(
                            "tempo", "Tempo",
                            "Not claimed from this reference"
                        )
                    )
                }
            }
            else -> Unit
        }

        return WorkoutResult(
            exercise = catalogSlug,
            label = exerciseLabel.uppercase(Locale.US),
            view = dtw.view,
            side = dtw.side,
            calibration = dtw.calibration
                ?: com.evertrail.gymcoach.trainer.Calibration(
                    cmPerPx = 0.0, floorY = 0.0, heightPx = 0.0,
                    heightCm = heightCm, nFrames = dtw.track.size,
                    method = "reference_dtw"
                ),
            reps = reps,
            summary = summary,
            warnings = warnings,
            fps = fps,
            track = dtw.track,
            notMeasured = notMeasured,
            angleMode = dtw.angleMode,
            cameraYawErrorDeg = dtw.cameraYawErrorDeg,
            profileUsed = dtw.profileUsed,
            analysisType = effectiveScope,
            requestedAnalysisType = requestedScope
                .takeIf { it != effectiveScope },
            selectedView = declaredView,
            standardId = standard.id,
            standardGate = gateLetter(gate)
        )
    }

    /**
     * DTW JSON with the scope applied: scoped runs carry no set/rep
     * score, cue, z-score, or fault flags for any consumer (persistence
     * or the LLM coach) to present as a full form check.
     */
    internal fun scopedStandardJson(
        dtw: DtwAnalysisResult,
        result: WorkoutResult
    ): String {
        if (result.analysisType == AnalysisTypes.COUNT_REPS) {
            val json = result.toJson().put("mode", "reference_dtw")
            dtw.repCount?.let { count ->
                json.getJSONObject("set")
                    .put("counted_reps", count.countedReps)
                    .put("partial_reps", count.partialReps)
                    .put("uncertain_reps", count.uncertainReps)
                    .put("rep_count_feature", count.featureName ?: JSONObject.NULL)
            }
            return json.toString(2)
        }
        val json = dtw.toJson()
        json.put("exercise", result.exercise)
        json.put("analysis_type", result.analysisType ?: JSONObject.NULL)
        json.put(
            "requested_analysis_type",
            result.requestedAnalysisType ?: JSONObject.NULL
        )
        json.put("selected_view", result.selectedView ?: JSONObject.NULL)
        json.put("standard_id", result.standardId ?: JSONObject.NULL)
        json.put("standard_gate", result.standardGate ?: JSONObject.NULL)
        json.put(
            "warnings",
            org.json.JSONArray().apply { result.warnings.forEach { put(it) } }
        )
        if (result.analysisType != AnalysisTypes.FULL) {
            val set = json.optJSONObject("set")
            set?.put("score", JSONObject.NULL)
            set?.put("fix_first", JSONObject.NULL)
            set?.put("rms_z_score", JSONObject.NULL)
            val repsArr = json.optJSONArray("reps")
            if (repsArr != null) {
                for (i in 0 until repsArr.length()) {
                    val rep = repsArr.optJSONObject(i) ?: continue
                    rep.put("score", JSONObject.NULL)
                    rep.put("top_fix", JSONObject.NULL)
                    // Range differences stay; fault/z claims go.
                    val diffs = rep.optJSONArray("key_diffs")
                    if (diffs != null) {
                        for (j in 0 until diffs.length()) {
                            val kd = diffs.optJSONObject(j) ?: continue
                            kd.put("z_score", JSONObject.NULL)
                            kd.put("outside_tolerance", JSONObject.NULL)
                            kd.put("outside_p10_p90", JSONObject.NULL)
                        }
                    }
                    val checklist = rep.optJSONArray("checklist")
                    if (checklist != null) {
                        for (j in 0 until checklist.length()) {
                            checklist.optJSONObject(j)
                                ?.put("passed", JSONObject.NULL)
                        }
                    }
                }
            }
            val traits = json.optJSONArray("trait_comparisons")
            if (traits != null) {
                for (i in 0 until traits.length()) {
                    val tc = traits.optJSONObject(i) ?: continue
                    tc.put("z_score", JSONObject.NULL)
                    tc.put("outside_tolerance", JSONObject.NULL)
                    tc.put("outside_p10_p90", JSONObject.NULL)
                }
            }
        }
        return json.toString(2)
    }
}
