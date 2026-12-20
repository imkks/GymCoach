package com.evertrail.gymcoach.video

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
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
import com.evertrail.gymcoach.pose.RtmPoseOnnxBackend
import com.evertrail.gymcoach.profile.BodyProfile
import com.evertrail.gymcoach.reference.DtwAligner
import com.evertrail.gymcoach.reference.DtwAnalysisResult
import com.evertrail.gymcoach.reference.ReferenceTemplate
import com.evertrail.gymcoach.trainer.PoseTrack
import com.evertrail.gymcoach.trainer.VideoMeta
import com.evertrail.gymcoach.trainer.WorkoutAnalyzer
import com.evertrail.gymcoach.trainer.WorkoutResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.Executors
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
    val snapshots: List<KeyframeSnapshot>
)

data class CustomWorkoutOutput(
    val benchmark: BenchmarkMetrics,
    val dtw: DtwAnalysisResult,
    val jsonString: String,
    val snapshots: List<KeyframeSnapshot>
)

private data class ExtractResult(
    val track: PoseTrack,
    val activeAccel: String,
    val decodeMs: Long,
    val poseMs: Long,
    val snapshots: List<KeyframeSnapshot>
)

object VideoBenchmarkRunner {

    private const val MAX_SAMPLED_FRAMES = 360
    private val mainHandler = Handler(Looper.getMainLooper())

    private fun postProgress(onProgress: (String, Float) -> Unit, msg: String, frac: Float) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            onProgress(msg, frac)
        } else {
            mainHandler.post { onProgress(msg, frac) }
        }
    }

    /**
     * Converts any decoded Bitmap (including HARDWARE / HDR RGBA_1010102) into a
     * software ARGB_8888 Bitmap scaled to at most (targetW, targetH).
     */
    private fun toSoftwareArgb8888(rawBmp: Bitmap, targetW: Int, targetH: Int): Bitmap {
        val srcW = rawBmp.width.coerceAtLeast(1)
        val srcH = rawBmp.height.coerceAtLeast(1)
        val scale = min(1.0, min(targetW.toDouble() / srcW, targetH.toDouble() / srcH))
        val dstW = (srcW * scale).roundToInt().coerceAtLeast(16)
        val dstH = (srcH * scale).roundToInt().coerceAtLeast(16)

        val needsScale = srcW > dstW + 4 || srcH > dstH + 4
        if (rawBmp.config == Bitmap.Config.ARGB_8888 && !needsScale) {
            return rawBmp
        }

        // Drawing via Canvas handles HARDWARE / RGBA_1010102 / RGB_565 cleanly without copy() nulls
        return try {
            val out = createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            canvas.drawBitmap(rawBmp, Rect(0, 0, srcW, srcH), Rect(0, 0, dstW, dstH), null)
            rawBmp.recycle()
            out
        } catch (_: Throwable) {
            // Fallback via copy(ARGB_8888, false)
            val copied = rawBmp.copy(Bitmap.Config.ARGB_8888, false)
            rawBmp.recycle()
            copied ?: error("Failed to convert decoded video frame to ARGB_8888")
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
            // Fall through to CLOSEST_SYNC
        }
        try {
            val sync = retriever.getScaledFrameAtTime(
                timeUs,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                outW,
                outH
            )
            if (sync != null) return sync
        } catch (_: Throwable) {
            // Fall through to getFrameAtTime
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

                val xs = ArrayList<DoubleArray>()
                val ys = ArrayList<DoubleArray>()
                val cs = ArrayList<DoubleArray>()
                val valids = ArrayList<Boolean>()
                val wxs = ArrayList<DoubleArray>()
                val wys = ArrayList<DoubleArray>()
                val wzs = ArrayList<DoubleArray>()
                var any3d = false
                var decodeNs = 0L
                var poseNs = 0L
                var outW = 0
                var outH = 0
                val cachedBitmaps = HashMap<Int, Bitmap>()

                try {
                    backend = when (backendKind) {
                        BackendKind.MEDIAPIPE_FULL, BackendKind.MEDIAPIPE_HEAVY ->
                            MediaPipePoseBackend(appContext, modelFile, accelMode)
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
                    outW = (dispW * scale).roundToInt().coerceAtLeast(16)
                    outH = (dispH * scale).roundToInt().coerceAtLeast(16)

                    val durationSec = if (durationMs > 0L) durationMs / 1000.0 else 0.0
                    val sourceFps = if (durationSec > 0.05 && totalFramesMeta != null && totalFramesMeta > 0) {
                        (totalFramesMeta / durationSec).coerceIn(10.0, 120.0)
                    } else 30.0

                    val rawSampleCount = when {
                        durationSec > 0.05 -> (durationSec * min(sourceFps, 30.0)).roundToInt().coerceAtLeast(1)
                        totalFramesMeta != null && totalFramesMeta > 0 -> totalFramesMeta
                        else -> 300
                    }
                    val totalToProcess = rawSampleCount.coerceAtMost(MAX_SAMPLED_FRAMES)
                    val effectiveFps = if (durationSec > 0.05) {
                        (totalToProcess / durationSec).coerceIn(1.0, 30.0)
                    } else {
                        min(sourceFps, 30.0)
                    }
                    val maxTimeUs = if (durationMs > 20L) (durationMs - 10L) * 1000L else Long.MAX_VALUE
                    val snapStride = max(1, totalToProcess / 8)

                    var processed = 0
                    for (i in 0 until totalToProcess) {
                        val tUs = ((i * 1_000_000.0) / effectiveFps).toLong().coerceAtMost(maxTimeUs)
                        val td0 = System.nanoTime()
                        val rawBmp = decodeSingleScaledFrame(retriever, tUs, outW, outH)
                        decodeNs += (System.nanoTime() - td0)
                        if (rawBmp == null) continue

                        val bmp = toSoftwareArgb8888(rawBmp, outW, outH)
                        outW = bmp.width
                        outH = bmp.height

                        val tp0 = System.nanoTime()
                        val pf = backend.extract(bmp, (processed * 1000.0 / effectiveFps).toLong())
                        poseNs += (System.nanoTime() - tp0)

                        xs.add(pf.x)
                        ys.add(pf.y)
                        cs.add(pf.conf)
                        valids.add(pf.valid)
                        if (pf.wx != null && pf.wy != null && pf.wz != null) {
                            any3d = true
                            wxs.add(pf.wx)
                            wys.add(pf.wy)
                            wzs.add(pf.wz)
                        } else {
                            wxs.add(DoubleArray(17) { Double.NaN })
                            wys.add(DoubleArray(17) { Double.NaN })
                            wzs.add(DoubleArray(17) { Double.NaN })
                        }

                        if (keepSnapshots && processed % snapStride == 0 && cachedBitmaps.size < 8) {
                            cachedBitmaps[processed] = bmp
                        } else {
                            bmp.recycle()
                        }
                        processed++

                        if (processed % 4 == 0 || i == totalToProcess - 1) {
                            val frac = 0.1f + 0.85f * (processed.toFloat() / max(1, totalToProcess))
                            postProgress(
                                onProgress,
                                "Frame $processed / ~$totalToProcess (${backend.activeAccel})",
                                frac.coerceIn(0.1f, 0.95f)
                            )
                        }
                    }

                    if (xs.isEmpty()) {
                        cachedBitmaps.values.forEach { if (!it.isRecycled) it.recycle() }
                        cachedBitmaps.clear()
                        throw IllegalStateException("Could not decode any video frames. Try a standard MP4 clip.")
                    }

                    val meta = VideoMeta(videoUri.toString(), effectiveFps, outW, outH, xs.size)
                    val rawTrack = PoseTrack(
                        meta = meta,
                        x = xs.toTypedArray(),
                        y = ys.toTypedArray(),
                        conf = cs.toTypedArray(),
                        valid = valids.toBooleanArray(),
                        wx = if (any3d) wxs.toTypedArray() else null,
                        wy = if (any3d) wys.toTypedArray() else null,
                        wz = if (any3d) wzs.toTypedArray() else null
                    )
                    val snaps = cachedBitmaps.entries.sortedBy { it.key }.map { (idx, bmp) ->
                        KeyframeSnapshot(
                            label = "Frame $idx (${String.format(Locale.US, "%.1fs", idx / effectiveFps)})",
                            frameIndex = idx,
                            bitmap = bmp
                        )
                    }
                    ExtractResult(rawTrack, backend.activeAccel, decodeNs / 1_000_000, poseNs / 1_000_000, snaps)
                } finally {
                    runCatching { backend?.close() }
                    runCatching { retriever.release() }
                    runCatching { pfd?.close() }
                }
            }
        } finally {
            singleDispatcher.close()
            executor.shutdown()
        }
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
        onProgress: (String, Float) -> Unit
    ): WorkoutRunOutput {
        val tStart = System.nanoTime()
        val ext = extractInternal(
            context, videoUri, backendKind, accelMode, maxDimension, keepSnapshots = true, onProgress = onProgress
        )
        postProgress(onProgress, "Running rep counting & form scoring...", 0.97f)
        return withContext(Dispatchers.Default) {
            val tm0 = System.nanoTime()
            val result = WorkoutAnalyzer.analyze(
                raw = ext.track,
                heightCm = heightCm,
                exerciseOverride = exercise,
                overridesJson = overridesJson,
                profile = profile
            )
            val jsonStr = result.toJson().toString(2)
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
            WorkoutRunOutput(bench, result, jsonStr, ext.snapshots)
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
            CustomWorkoutOutput(bench, dtw, jsonStr, ext.snapshots)
        }
    }
}
