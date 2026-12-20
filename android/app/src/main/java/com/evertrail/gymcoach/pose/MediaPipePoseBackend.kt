package com.evertrail.gymcoach.pose

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import java.io.File
import java.nio.ByteBuffer

/**
 * MediaPipe Pose Landmarker (VIDEO mode) mapped to COCO-17, supporting Adreno GPU or CPU delegate.
 * Holds a strong reference to a direct ByteBuffer, always closes MPImage instances, and
 * falls back cleanly from GPU to CPU on both initialization and runtime failures.
 */
class MediaPipePoseBackend(
    private val context: Context,
    private val modelFile: File,
    accel: AccelMode
) : PoseBackend {

    companion object {
        // Maps MediaPipe 33 landmarks -> COCO-17 (matches engine/pose.py)
        private val MAP = intArrayOf(0, 2, 5, 7, 8, 11, 12, 13, 14, 15, 16, 23, 24, 25, 26, 27, 28)
    }

    private var modelBuffer: ByteBuffer? = null
    private var landmarker: PoseLandmarker
    private var usingGpu: Boolean = false
    override var activeAccel: String
        private set
    private var lastTsMs: Long = -1L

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
        val wantedDelegate = if (accel == AccelMode.GPU) Delegate.GPU else Delegate.CPU
        return try {
            val lm = build(wantedDelegate)
            val label = if (wantedDelegate == Delegate.GPU) "GPU (OpenGL/Adreno)" else "CPU (XNNPACK)"
            Triple(lm, label, wantedDelegate == Delegate.GPU)
        } catch (t: Throwable) {
            if (wantedDelegate == Delegate.GPU) {
                Triple(
                    build(Delegate.CPU),
                    "CPU (GPU fallback: ${t.javaClass.simpleName})",
                    false
                )
            } else {
                throw t
            }
        }
    }

    private fun build(delegate: Delegate): PoseLandmarker {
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
            .setMinPoseDetectionConfidence(0.5f)
            .setMinPosePresenceConfidence(0.5f)
            .setMinTrackingConfidence(0.5f)
            .build()
        return PoseLandmarker.createFromOptions(context.applicationContext, opts)
    }

    private fun detectWithFallback(bitmap: Bitmap, ts: Long) = try {
        val mpImage = BitmapImageBuilder(bitmap).build()
        try {
            landmarker.detectForVideo(mpImage, ts)
        } finally {
            mpImage.close()
        }
    } catch (t: Throwable) {
        if (usingGpu) {
            runCatching { landmarker.close() }
            landmarker = build(Delegate.CPU)
            usingGpu = false
            activeAccel = "CPU (runtime GPU fallback)"
            val retryImage = BitmapImageBuilder(bitmap).build()
            try {
                landmarker.detectForVideo(retryImage, ts)
            } finally {
                retryImage.close()
            }
        } else {
            throw t
        }
    }

    override fun extract(bitmap: Bitmap, timestampMs: Long): PoseFrame {
        val ts = if (timestampMs <= lastTsMs) lastTsMs + 1 else timestampMs
        lastTsMs = ts
        val res = detectWithFallback(bitmap, ts)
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
        val w = bitmap.width.toDouble()
        val h = bitmap.height.toDouble()
        val xs = DoubleArray(17)
        val ys = DoubleArray(17)
        val cs = DoubleArray(17)
        for (i in 0 until 17) {
            val pt = lm[MAP[i]]
            xs[i] = pt.x() * w
            ys[i] = pt.y() * h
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
        return PoseFrame(xs, ys, cs, true, wx, wy, wz)
    }

    override fun close() {
        runCatching { landmarker.close() }
        modelBuffer = null
    }
}
