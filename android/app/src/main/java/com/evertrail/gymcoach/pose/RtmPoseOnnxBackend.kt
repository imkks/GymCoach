package com.evertrail.gymcoach.pose

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.min

/**
 * RTMPose-s (COCO-17, 256x192 SimCC) running via ONNX Runtime Mobile on NNAPI (NPU/GPU) or CPU.
 * Uses automatic previous-frame keypoint bounding-box tracking (single-person guided gym setup)
 * so we don't pay for a heavy person detector on every frame.
 */
class RtmPoseOnnxBackend(
    modelFile: File,
    accel: AccelMode
) : PoseBackend {

    companion object {
        private const val IN_W = 192
        private const val IN_H = 256
        private const val SPLIT_RATIO = 2.0f
        // MMPose ImageNet normalization (pipeline.json specifies to_rgb = true)
        private const val MEAN_R = 123.675f
        private const val MEAN_G = 116.28f
        private const val MEAN_B = 103.53f
        private const val STD_R = 58.395f
        private const val STD_G = 57.12f
        private const val STD_B = 57.375f

        /**
         * Decodes SimCC outputs matching MMPose / rtmlib get_simcc_maximum.
         * OpenMMLab rtmpose-s_simcc-body7 emits peak values roughly in 0..1 (visible ~0.4-1.0, occluded < 0.25).
         */
        internal fun decodeSimcc(
            simccX: Array<FloatArray>,
            simccY: Array<FloatArray>,
            boxLeft: Float,
            boxTop: Float,
            boxWidth: Float,
            boxHeight: Float
        ): PoseFrame {
            val xs = DoubleArray(17)
            val ys = DoubleArray(17)
            val cs = DoubleArray(17)
            val scaleX = boxWidth / IN_W
            val scaleY = boxHeight / IN_H
            var validKpts = 0
            for (j in 0 until 17) {
                val xArr = simccX[j]; val yArr = simccY[j]
                var bx = 0; var vx = Float.NEGATIVE_INFINITY
                for (k in xArr.indices) if (xArr[k] > vx) { vx = xArr[k]; bx = k }
                var by = 0; var vy = Float.NEGATIVE_INFINITY
                for (k in yArr.indices) if (yArr[k] > vy) { vy = yArr[k]; by = k }

                val ox = boxLeft + (bx / SPLIT_RATIO) * scaleX
                val oy = boxTop + (by / SPLIT_RATIO) * scaleY
                val conf = min(vx, vy).coerceIn(0f, 1f).toDouble()

                xs[j] = ox.toDouble()
                ys[j] = oy.toDouble()
                cs[j] = conf
                if (conf >= 0.3) validKpts++
            }
            return PoseFrame(xs, ys, cs, valid = validKpts >= 5)
        }
    }

    private val env: OrtEnvironment = OrtEnvironment.getEnvironment()
    private val session: OrtSession
    private val inputName: String
    override val activeAccel: String

    private val cropBmp = Bitmap.createBitmap(IN_W, IN_H, Bitmap.Config.ARGB_8888)
    private val cropCanvas = Canvas(cropBmp)
    private val cropPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val pixels = IntArray(IN_W * IN_H)
    private val chw = FloatArray(3 * IN_H * IN_W)
    private var prevBox: RectF? = null

    init {
        val (s, used) = createSession(modelFile, accel)
        session = s
        activeAccel = used
        inputName = session.inputNames.first()
    }

    private fun createSession(modelFile: File, accel: AccelMode): Pair<OrtSession, String> {
        fun makeOpts(useNnapi: Boolean): OrtSession.SessionOptions = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(4)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            if (useNnapi) addNnapi()
        }
        return if (accel == AccelMode.GPU) {
            try {
                env.createSession(modelFile.absolutePath, makeOpts(true)) to "NNAPI (NPU/GPU)"
            } catch (t: Throwable) {
                env.createSession(modelFile.absolutePath, makeOpts(false)) to "CPU (NNAPI fallback: ${t.javaClass.simpleName})"
            }
        } else {
            env.createSession(modelFile.absolutePath, makeOpts(false)) to "CPU (XNNPACK 4T)"
        }
    }

    private fun computeCropBox(imgW: Int, imgH: Int): RectF {
        val base = prevBox ?: RectF(0f, 0f, imgW.toFloat(), imgH.toFloat())
        // Fit to 192:256 (0.75) aspect ratio preserving center
        val targetAspect = IN_W.toFloat() / IN_H.toFloat()
        var bw = base.width().coerceAtLeast(64f)
        var bh = base.height().coerceAtLeast(64f)
        if (bw / bh > targetAspect) {
            bh = bw / targetAspect
        } else {
            bw = bh * targetAspect
        }
        val cx = base.centerX()
        val cy = base.centerY()
        return RectF(cx - bw / 2f, cy - bh / 2f, cx + bw / 2f, cy + bh / 2f)
    }

    override fun extract(bitmap: Bitmap, timestampMs: Long): PoseFrame {
        val box = computeCropBox(bitmap.width, bitmap.height)
        cropCanvas.drawColor(Color.BLACK)
        // Map source box into 192x256 canvas (clipping out-of-bounds cleanly)
        val scaleX = IN_W / box.width()
        val scaleY = IN_H / box.height()
        val srcRect = Rect(
            max(0, box.left.toInt()),
            max(0, box.top.toInt()),
            min(bitmap.width, box.right.toInt()),
            min(bitmap.height, box.bottom.toInt())
        )
        val dstRect = RectF(
            (srcRect.left - box.left) * scaleX,
            (srcRect.top - box.top) * scaleY,
            (srcRect.right - box.left) * scaleX,
            (srcRect.bottom - box.top) * scaleY
        )
        cropCanvas.drawBitmap(bitmap, srcRect, dstRect, cropPaint)
        cropBmp.getPixels(pixels, 0, IN_W, 0, 0, IN_W, IN_H)

        // HWC ARGB -> CHW RGB normalized (matches OpenMMLab pipeline.json to_rgb = true)
        val plane = IN_H * IN_W
        for (i in 0 until plane) {
            val px = pixels[i]
            val r = ((px shr 16) and 0xFF).toFloat()
            val g = ((px shr 8) and 0xFF).toFloat()
            val b = (px and 0xFF).toFloat()
            chw[i] = (r - MEAN_R) / STD_R
            chw[plane + i] = (g - MEAN_G) / STD_G
            chw[2 * plane + i] = (b - MEAN_B) / STD_B
        }

        val shape = longArrayOf(1, 3, IN_H.toLong(), IN_W.toLong())

        return OnnxTensor.createTensor(env, FloatBuffer.wrap(chw), shape).use { inputTensor ->
            session.run(mapOf(inputName to inputTensor)).use { outputs ->
                @Suppress("UNCHECKED_CAST")
                val simccX = (outputs[0].value as Array<Array<FloatArray>>)[0] // [17][384]
                @Suppress("UNCHECKED_CAST")
                val simccY = (outputs[1].value as Array<Array<FloatArray>>)[0] // [17][512]

                val frame = decodeSimcc(simccX, simccY, box.left, box.top, box.width(), box.height())

                var minX = Float.POSITIVE_INFINITY; var maxX = Float.NEGATIVE_INFINITY
                var minY = Float.POSITIVE_INFINITY; var maxY = Float.NEGATIVE_INFINITY
                var validKpts = 0
                for (j in 0 until 17) {
                    if (frame.conf[j] >= 0.3) {
                        val ox = frame.x[j].toFloat()
                        val oy = frame.y[j].toFloat()
                        minX = min(minX, ox); maxX = max(maxX, ox)
                        minY = min(minY, oy); maxY = max(maxY, oy)
                        validKpts++
                    }
                }
                if (validKpts >= 6 && maxX > minX + 20f && maxY > minY + 20f) {
                    val padX = 0.30f * (maxX - minX)
                    val padY = 0.25f * (maxY - minY)
                    val imgW = bitmap.width.toFloat()
                    val imgH = bitmap.height.toFloat()
                    val nextBox = RectF(
                        (minX - padX).coerceIn(0f, imgW),
                        (minY - padY).coerceIn(0f, imgH),
                        (maxX + padX).coerceIn(0f, imgW),
                        (maxY + padY).coerceIn(0f, imgH)
                    )
                    val old = prevBox
                    prevBox = if (old != null) {
                        RectF(
                            0.7f * old.left + 0.3f * nextBox.left,
                            0.7f * old.top + 0.3f * nextBox.top,
                            0.7f * old.right + 0.3f * nextBox.right,
                            0.7f * old.bottom + 0.3f * nextBox.bottom
                        )
                    } else {
                        nextBox
                    }
                } else {
                    prevBox = null
                }
                frame
            }
        }
    }

    override fun close() {
        runCatching { session.close() }
        runCatching { if (!cropBmp.isRecycled) cropBmp.recycle() }
    }
}
