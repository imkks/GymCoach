package com.evertrail.gymcoach.pose

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import androidx.core.graphics.createBitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.evertrail.gymcoach.trainer.BackOutline
import com.google.mediapipe.framework.image.ByteBufferExtractor
import com.google.mediapipe.framework.image.MPImage
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarkerResult
import java.nio.ByteOrder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import java.io.File
import java.nio.ByteBuffer

/**
 * MediaPipe Pose Landmarker (VIDEO mode) mapped to COCO-17, supporting Adreno GPU or CPU delegate.
 *
 * Hardening for Android 14-16 GPU drivers:
 * - Strong reference to direct ByteBuffer model bytes
 * - Output segmentation masks disabled on GPU (prevents known shader failures)
 * - 2-slot ping-pong Bitmap + delayed MPImage.close() so pixel memory is never freed
 *   while an in-flight GPU texture upload is reading it
 * - Persistent native-crash GPU circuit breaker via SharedPreferences so a fatal
 *   SIGSEGV/SIGABRT inside the GPU driver automatically falls back to CPU on the next run
 */
class MediaPipePoseBackend(
    context: Context,
    modelFile: File,
    accel: AccelMode,
    collectBackOutline: Boolean = false
) : PoseBackend {

    companion object {
        // Maps MediaPipe 33 landmarks -> COCO-17 (matches engine/pose.py)
        private val MAP = intArrayOf(0, 2, 5, 7, 8, 11, 12, 13, 14, 15, 16, 23, 24, 25, 26, 27, 28)

        private const val PREFS_NAME = "gymcoach_pose_guard"
        private const val KEY_GPU_IN_FLIGHT = "gpu_in_flight"
        private const val KEY_GPU_UNSTABLE = "gpu_unstable"

        /** Clears the persistent GPU crash circuit breaker so the user can retry GPU explicitly. */
        fun resetGpuGuard(context: Context) {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_GPU_IN_FLIGHT, false)
                .putBoolean(KEY_GPU_UNSTABLE, false)
                .apply()
        }
    }

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private var modelBuffer: ByteBuffer? = null
    private var landmarker: PoseLandmarker
    private var masksEnabled = collectBackOutline
    private var usingGpu: Boolean = false
    private var gpuFlagSet: Boolean = false
    override var activeAccel: String
        private set
    private var lastTsMs: Long = -1L

    // 2-slot ping-pong bitmap buffer + cached canvases + delayed MPImage close for GPU safety
    private val pingPong = arrayOfNulls<Bitmap>(2)
    private val pingPongCanvas = arrayOfNulls<Canvas>(2)
    private var slotIdx = 0
    private var heldMpImage: MPImage? = null

    // Letterbox padding geometry of the most recent inference frame.
    // BlazePose crops an ROI around the detected person; joints near the
    // frame edge (ankles cut off by a high camera, knees at the bottom
    // of frame) sit at the ROI boundary and get low visibility / jitter,
    // especially with the Heavy model. Padding the input gives the ROI
    // room to expand past the body. Coordinates are un-projected in
    // extract() so callers still see original-frame pixels.
    private var padX = 0
    private var padY = 0
    private var paddedW = 0
    private var paddedH = 0

    init {
        val bytes = modelFile.readBytes()
        val buf = ByteBuffer.allocateDirect(bytes.size).apply {
            put(bytes)
            rewind()
        }
        modelBuffer = buf

        val (lm, used, gpuActive) = createLandmarker(accel)
        landmarker = lm
        activeAccel = used
        usingGpu = gpuActive
    }

    private fun createLandmarker(accel: AccelMode): Triple<PoseLandmarker, String, Boolean> {
        if (accel != AccelMode.GPU) {
            return Triple(build(Delegate.CPU), "CPU (XNNPACK)", false)
        }

        // Check persistent circuit breaker: if a prior GPU run died natively before close(), mark unstable
        if (prefs.getBoolean(KEY_GPU_IN_FLIGHT, false)) {
            prefs.edit()
                .putBoolean(KEY_GPU_UNSTABLE, true)
                .putBoolean(KEY_GPU_IN_FLIGHT, false)
                .commit()
        }
        if (prefs.getBoolean(KEY_GPU_UNSTABLE, false)) {
            return Triple(build(Delegate.CPU), "CPU (GPU auto-disabled after crash)", false)
        }

        // Synchronously persist in-flight flag BEFORE touching Delegate.GPU native code
        prefs.edit().putBoolean(KEY_GPU_IN_FLIGHT, true).commit()
        gpuFlagSet = true

        return try {
            val lm = build(Delegate.GPU)
            Triple(lm, "GPU (OpenGL/Adreno)", true)
        } catch (t: Throwable) {
            prefs.edit().putBoolean(KEY_GPU_IN_FLIGHT, false).commit()
            gpuFlagSet = false
            Triple(
                build(Delegate.CPU),
                "CPU (GPU fallback: ${t.javaClass.simpleName})",
                false
            )
        }
    }

    private fun build(delegate: Delegate): PoseLandmarker = try {
        createDetector(delegate)
    } catch (e: RuntimeException) {
        // Some model bundles cannot supply a mask. Keep pose analysis available.
        if (delegate != Delegate.CPU || !masksEnabled) throw e
        masksEnabled = false
        createDetector(delegate)
    }

    private fun createDetector(delegate: Delegate): PoseLandmarker {
        val buf = modelBuffer ?: error("Model buffer has been released")
        buf.rewind()
        val base = BaseOptions.builder()
            .setModelAssetBuffer(buf)
            .setDelegate(delegate)
            .build()
        val opts = PoseLandmarker.PoseLandmarkerOptions.builder()
            .setBaseOptions(base)
            .setRunningMode(RunningMode.VIDEO)
            .setNumPoses(1)
            .setOutputSegmentationMasks(masksEnabled && delegate == Delegate.CPU)
            .setMinPoseDetectionConfidence(0.5f)
            .setMinPosePresenceConfidence(0.45f)
            .setMinTrackingConfidence(0.35f)
            .build()
        return PoseLandmarker.createFromOptions(appContext, opts)
    }

    private fun copyIntoPingPongSlot(source: Bitmap): Bitmap {
        val sw = source.width.coerceAtLeast(16)
        val sh = source.height.coerceAtLeast(16)
        // 10% margin on every side (see padX comment).
        padX = (sw * 0.10).toInt()
        padY = (sh * 0.10).toInt()
        val w = sw + 2 * padX
        val h = sh + 2 * padY
        paddedW = w
        paddedH = h
        val existing = pingPong[slotIdx]
        val slot = if (existing != null && !existing.isRecycled && existing.width == w && existing.height == h) {
            existing
        } else {
            runCatching { existing?.recycle() }
            pingPongCanvas[slotIdx] = null
            createBitmap(w, h, Bitmap.Config.ARGB_8888).also { pingPong[slotIdx] = it }
        }
        val canvas = pingPongCanvas[slotIdx] ?: Canvas(slot).also { pingPongCanvas[slotIdx] = it }
        // Edge-replicate the border rows/columns into the margin instead
        // of leaving black bars: a hard black edge reads as a silhouette
        // boundary to the detector, replicated background does not.
        canvas.drawBitmap(source, Rect(0, 0, source.width, 1), Rect(0, 0, w, padY), null)
        canvas.drawBitmap(source, Rect(0, source.height - 1, source.width, source.height), Rect(0, padY + sh, w, h), null)
        canvas.drawBitmap(source, Rect(0, 0, 1, source.height), Rect(0, padY, padX, padY + sh), null)
        canvas.drawBitmap(source, Rect(source.width - 1, 0, source.width, source.height), Rect(padX + sw, padY, w, padY + sh), null)
        canvas.drawBitmap(source, Rect(0, 0, source.width, source.height), Rect(padX, padY, padX + sw, padY + sh), null)
        slotIdx = 1 - slotIdx
        return slot
    }

    private fun detectWithFallback(bitmap: Bitmap, ts: Long): PoseLandmarkerResult = try {
        val slotBmp = copyIntoPingPongSlot(bitmap)
        // Close the previous frame's MPImage only AFTER copying into the next slot
        runCatching { heldMpImage?.close() }
        val mpImage = BitmapImageBuilder(slotBmp).build()
        heldMpImage = mpImage
        val result = landmarker.detectForVideo(mpImage, ts)
        if (usingGpu && gpuFlagSet) {
            prefs.edit().putBoolean(KEY_GPU_IN_FLIGHT, false).apply()
            gpuFlagSet = false
        }
        result
    } catch (t: Throwable) {
        if (usingGpu || (masksEnabled && t is RuntimeException)) {
            if (!usingGpu) masksEnabled = false
            runCatching { landmarker.close() }
            runCatching { heldMpImage?.close() }
            heldMpImage = null
            if (gpuFlagSet) {
                prefs.edit().putBoolean(KEY_GPU_IN_FLIGHT, false).commit()
                gpuFlagSet = false
            }
            landmarker = build(Delegate.CPU)
            if (usingGpu) activeAccel = "CPU (runtime GPU fallback)"
            usingGpu = false
            detectWithFallback(bitmap, ts)
        } else {
            throw t
        }
    }

    override fun extract(bitmap: Bitmap, timestampMs: Long): PoseFrame {
        val ts = if (timestampMs <= lastTsMs) lastTsMs + 1 else timestampMs
        lastTsMs = ts
        val res = detectWithFallback(bitmap, ts)
        val masks = res.segmentationMasks().orElse(emptyList())
        return try {
            toFrame(res, masks.firstOrNull())
        } finally {
            masks.forEach { it.close() }
        }
    }

    private fun toFrame(res: PoseLandmarkerResult, mask: MPImage?): PoseFrame {
        val poses = res.landmarks()
        if (poses.isEmpty()) {
            return PoseFrame(
                DoubleArray(17) { Double.NaN },
                DoubleArray(17) { Double.NaN },
                DoubleArray(17),
                false,
                DoubleArray(17) { Double.NaN },
                DoubleArray(17) { Double.NaN },
                DoubleArray(17) { Double.NaN }
            )
        }
        val lm = poses[0]
        // Landmarks are normalized to the padded frame; un-project back
        // to original-frame pixels (may legitimately fall slightly
        // outside the frame for estimated out-of-frame joints).
        val w = paddedW.toDouble()
        val h = paddedH.toDouble()
        val xs = DoubleArray(17)
        val ys = DoubleArray(17)
        val cs = DoubleArray(17)
        for (i in 0 until 17) {
            val pt = lm[MAP[i]]
            xs[i] = pt.x() * w - padX
            ys[i] = pt.y() * h - padY
            cs[i] = pt.visibility().orElse(1.0f).toDouble()
        }
        val worldPoses = res.worldLandmarks()
        val (wx, wy, wz) = if (worldPoses.isNotEmpty()) {
            val wlm = worldPoses[0]
            val wxArr = DoubleArray(17)
            val wyArr = DoubleArray(17)
            val wzArr = DoubleArray(17)
            for (i in 0 until 17) {
                val pt = wlm[MAP[i]]
                wxArr[i] = pt.x().toDouble()
                wyArr[i] = pt.y().toDouble()
                wzArr[i] = pt.z().toDouble()
            }
            Triple(wxArr, wyArr, wzArr)
        } else {
            Triple(
                DoubleArray(17) { Double.NaN },
                DoubleArray(17) { Double.NaN },
                DoubleArray(17) { Double.NaN }
            )
        }
        val outline = if (mask == null) Double.NaN else try {
            val pixels = ByteBufferExtractor.extract(mask).order(ByteOrder.nativeOrder()).asFloatBuffer()
            BackOutline.measure(pixels, mask.width, mask.height, paddedW, paddedH, padX, padY, xs, ys, cs)
        } catch (_: RuntimeException) {
            Double.NaN
        }
        return PoseFrame(xs, ys, cs, true, wx, wy, wz, outline)
    }

    override fun close() {
        // Close landmarker FIRST before releasing MPImage/ping-pong buffers/modelBuffer
        runCatching { landmarker.close() }
        runCatching { heldMpImage?.close() }
        heldMpImage = null
        for (i in pingPong.indices) {
            pingPongCanvas[i] = null
            runCatching { pingPong[i]?.recycle() }
            pingPong[i] = null
        }
        modelBuffer = null
        if (gpuFlagSet) {
            prefs.edit().putBoolean(KEY_GPU_IN_FLIGHT, false).commit()
            gpuFlagSet = false
        }
    }
}
