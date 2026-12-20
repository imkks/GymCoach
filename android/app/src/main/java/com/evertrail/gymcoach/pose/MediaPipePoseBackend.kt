package com.evertrail.gymcoach.pose

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import java.io.File
import java.io.FileInputStream
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel

/**
 * MediaPipe Pose Landmarker (VIDEO mode) mapped to COCO-17, supporting Adreno GPU or CPU delegate.
 */
class MediaPipePoseBackend(
    context: Context,
    modelFile: File,
    accel: AccelMode
) : PoseBackend {

    companion object {
        // Maps MediaPipe 33 landmarks -> COCO-17 (matches engine/pose.py)
        private val MAP = intArrayOf(0, 2, 5, 7, 8, 11, 12, 13, 14, 15, 16, 23, 24, 25, 26, 27, 28)
    }

    private val landmarker: PoseLandmarker
    override val activeAccel: String
    private var lastTsMs: Long = -1L

    init {
        val (lm, used) = createLandmarker(context, modelFile, accel)
        landmarker = lm
        activeAccel = used
    }

    private fun mapFile(file: File): MappedByteBuffer =
        FileInputStream(file).use { fis ->
            fis.channel.map(FileChannel.MapMode.READ_ONLY, 0, file.length())
        }

    private fun createLandmarker(context: Context, modelFile: File, accel: AccelMode): Pair<PoseLandmarker, String> {
        val wantedDelegate = if (accel == AccelMode.GPU) Delegate.GPU else Delegate.CPU
        return try {
            build(context, modelFile, wantedDelegate) to (if (wantedDelegate == Delegate.GPU) "GPU (OpenGL/Adreno)" else "CPU (XNNPACK)")
        } catch (e: Exception) {
            if (wantedDelegate == Delegate.GPU) {
                build(context, modelFile, Delegate.CPU) to "CPU (GPU fallback: ${e.javaClass.simpleName})"
            } else throw e
        }
    }

    private fun build(context: Context, modelFile: File, delegate: Delegate): PoseLandmarker {
        val base = BaseOptions.builder()
            .setModelAssetBuffer(mapFile(modelFile))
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
        return PoseLandmarker.createFromOptions(context, opts)
    }

    override fun extract(bitmap: Bitmap, timestampMs: Long): PoseFrame {
        val ts = if (timestampMs <= lastTsMs) lastTsMs + 1 else timestampMs
        lastTsMs = ts
        val mpImage = BitmapImageBuilder(bitmap).build()
        val res = landmarker.detectForVideo(mpImage, ts)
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
        landmarker.close()
    }
}
