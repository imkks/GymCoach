package com.evertrail.gymcoach.pose

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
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
        // MMPose BGR ImageNet normalization
        private const val MEAN_B = 103.53f
        private const val MEAN_G = 116.28f
        private const val MEAN_R = 123.675f
        private const val STD_B = 57.375f
        private const val STD_G = 57.12f
        private const val STD_R = 58.395f
    }

    private val env: OrtEnvironment = OrtEnvironment.getEnvironment()
    private val session: OrtSession
    private val inputName: String
    override val activeAccel: String

    private val cropBmp = Bitmap.createBitmap(IN_W, IN_H, Bitmap.Config.ARGB_8888)
    private val cropCanvas = Canvas(cropBmp)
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
        cropCanvas.drawBitmap(bitmap, srcRect, dstRect, null)
        cropBmp.getPixels(pixels, 0, IN_W, 0, 0, IN_W, IN_H)

        // HWC ARGB -> CHW BGR normalized
        val plane = IN_H * IN_W
        for (i in 0 until plane) {
            val px = pixels[i]
            val r = ((px shr 16) and 0xFF).toFloat()
            val g = ((px shr 8) and 0xFF).toFloat()
            val b = (px and 0xFF).toFloat()
            chw[i] = (b - MEAN_B) / STD_B
            chw[plane + i] = (g - MEAN_G) / STD_G
            chw[2 * plane + i] = (r - MEAN_R) / STD_R
        }

        val shape = longArrayOf(1, 3, IN_H.toLong(), IN_W.toLong())
        val xs = DoubleArray(17)
        val ys = DoubleArray(17)
        val cs = DoubleArray(17)

        OnnxTensor.createTensor(env, FloatBuffer.wrap(chw), shape).use { inputTensor ->
            session.run(mapOf(inputName to inputTensor)).use { outputs ->
                @Suppress("UNCHECKED_CAST")
                val simccX = (outputs[0].value as Array<Array<FloatArray>>)[0] // [17][384]
                @Suppress("UNCHECKED_CAST")
                val simccY = (outputs[1].value as Array<Array<FloatArray>>)[0] // [17][512]

                var minX = Float.POSITIVE_INFINITY; var maxX = Float.NEGATIVE_INFINITY
                var minY = Float.POSITIVE_INFINITY; var maxY = Float.NEGATIVE_INFINITY
                var validKpts = 0

                for (j in 0 until 17) {
                    val xArr = simccX[j]; val yArr = simccY[j]
                    var bx = 0; var vx = Float.NEGATIVE_INFINITY
                    for (k in xArr.indices) if (xArr[k] > vx) { vx = xArr[k]; bx = k }
                    var by = 0; var vy = Float.NEGATIVE_INFINITY
                    for (k in yArr.indices) if (yArr[k] > vy) { vy = yArr[k]; by = k }

                    val pxCrop = bx / SPLIT_RATIO
                    val pyCrop = by / SPLIT_RATIO
                    val ox = box.left + pxCrop / scaleX
                    val oy = box.top + pyCrop / scaleY
                    // SimCC raw peak scores are typically ~0..8; normalize gently to 0..1-ish scale
                    val rawConf = min(vx, vy).coerceAtLeast(0f)
                    val normConf = (rawConf / 4.0f).coerceIn(0f, 1f).toDouble()

                    xs[j] = ox.toDouble()
                    ys[j] = oy.toDouble()
                    cs[j] = normConf
                    if (normConf >= 0.3) {
                        minX = min(minX, ox); maxX = max(maxX, ox)
                        minY = min(minY, oy); maxY = max(maxY, oy)
                        validKpts++
                    }
                }
                if (validKpts >= 6 && maxX > minX + 20 && maxY > minY + 20) {
                    val padX = 0.25f * (maxX - minX)
                    val padY = 0.20f * (maxY - minY)
                    prevBox = RectF(minX - padX, minY - padY, maxX + padX, maxY + padY)
                } else {
                    prevBox = null
                }
            }
        }
        return PoseFrame(xs, ys, cs, true)
    }

    override fun close() {
        runCatching { session.close() }
        runCatching { if (!cropBmp.isRecycled) cropBmp.recycle() }
    }
}
