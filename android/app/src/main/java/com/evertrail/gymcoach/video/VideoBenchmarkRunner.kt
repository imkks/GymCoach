package com.evertrail.gymcoach.video

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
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
import kotlinx.coroutines.withContext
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

    private suspend fun extractInternal(
        context: Context,
        videoUri: Uri,
        backendKind: BackendKind,
        accelMode: AccelMode,
        maxDimension: Int,
        keepSnapshots: Boolean,
        onProgress: (String, Float) -> Unit
    ): ExtractResult = withContext(Dispatchers.Default) {
        val modelFile = ModelDownloader.ensureModel(context, backendKind) { msg ->
            onProgress(msg, 0.05f)
        }

        onProgress("Initializing ${backendKind.label} (${accelMode.label})...", 0.1f)
        val backend: PoseBackend = when (backendKind) {
            BackendKind.MEDIAPIPE_FULL, BackendKind.MEDIAPIPE_HEAVY ->
                MediaPipePoseBackend(context, modelFile, accelMode)
            BackendKind.RTMPOSE_S ->
                RtmPoseOnnxBackend(modelFile, accelMode)
        }

        val retriever = MediaMetadataRetriever()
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
        var fps = 30.0
        val cachedBitmaps = HashMap<Int, Bitmap>()

        try {
            retriever.setDataSource(context, videoUri)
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

            val estFrames = when {
                totalFramesMeta != null && totalFramesMeta > 0 -> totalFramesMeta
                durationMs > 0 -> ((durationMs / 1000.0) * 30.0).toInt().coerceAtLeast(1)
                else -> 300
            }
            if (durationMs > 0 && totalFramesMeta != null && totalFramesMeta > 0) {
                fps = (totalFramesMeta * 1000.0 / durationMs).coerceIn(10.0, 120.0)
            }
            val step = if (fps > 45.0) 2 else 1
            val effectiveFps = fps / step
            val totalToProcess = (estFrames + step - 1) / step

            val batchSize = 12
            var frameIdx = 0
            var processed = 0
            while (frameIdx < estFrames) {
                val count = min(batchSize, estFrames - frameIdx)
                val td0 = System.nanoTime()
                val batch: List<Bitmap> = try {
                    val params = MediaMetadataRetriever.BitmapParams().apply {
                        preferredConfig = Bitmap.Config.ARGB_8888
                    }
                    retriever.getFramesAtIndex(frameIdx, count, params)
                } catch (_: Exception) {
                    val tUs = (frameIdx * 1_000_000L / fps).toLong()
                    listOfNotNull(retriever.getScaledFrameAtTime(tUs, MediaMetadataRetriever.OPTION_CLOSEST, outW, outH))
                }
                decodeNs += (System.nanoTime() - td0)
                if (batch.isEmpty()) break

                for ((offset, rawBmp) in batch.withIndex()) {
                    val origIdx = frameIdx + offset
                    if (origIdx % step != 0) {
                        rawBmp.recycle()
                        continue
                    }
                    val softBmp = if (rawBmp.config != Bitmap.Config.ARGB_8888) {
                        val copy = rawBmp.copy(Bitmap.Config.ARGB_8888, false)
                        rawBmp.recycle()
                        copy
                    } else rawBmp
                    val bmp = if (softBmp.width > outW + 4 || softBmp.height > outH + 4) {
                        val sBmp = Bitmap.createScaledBitmap(softBmp, outW, outH, true)
                        softBmp.recycle()
                        sBmp
                    } else softBmp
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

                    if (keepSnapshots && processed % max(1, totalToProcess / 8) == 0 && cachedBitmaps.size < 8) {
                        cachedBitmaps[processed] = bmp
                    } else {
                        bmp.recycle()
                    }
                    processed++
                }
                frameIdx += batch.size
                val frac = 0.1f + 0.85f * (processed.toFloat() / max(1, totalToProcess))
                onProgress("Frame $processed / ~$totalToProcess (${backend.activeAccel})", frac.coerceIn(0.1f, 0.95f))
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
                KeyframeSnapshot("Frame $idx (${String.format("%.1fs", idx / effectiveFps)})", idx, bmp)
            }
            ExtractResult(rawTrack, backend.activeAccel, decodeNs / 1_000_000, poseNs / 1_000_000, snaps)
        } finally {
            backend.close()
            retriever.release()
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
    ): WorkoutRunOutput = withContext(Dispatchers.Default) {
        val tStart = System.nanoTime()
        val ext = extractInternal(
            context, videoUri, backendKind, accelMode, maxDimension, keepSnapshots = true, onProgress = onProgress
        )
        onProgress("Running rep counting & form scoring...", 0.97f)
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
        onProgress("Done!", 1.0f)
        WorkoutRunOutput(bench, result, jsonStr, ext.snapshots)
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
    ): CustomWorkoutOutput = withContext(Dispatchers.Default) {
        val tStart = System.nanoTime()
        val ext = extractInternal(
            context, videoUri, backendKind, accelMode, maxDimension, keepSnapshots = true, onProgress = onProgress
        )
        onProgress("Running Sakoe-Chiba DTW alignment...", 0.97f)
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
        onProgress("Done!", 1.0f)
        CustomWorkoutOutput(bench, dtw, jsonStr, ext.snapshots)
    }
}
