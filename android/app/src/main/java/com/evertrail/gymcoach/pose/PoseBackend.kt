package com.evertrail.gymcoach.pose

import android.content.Context
import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

enum class BackendKind(val label: String) {
    MEDIAPIPE_FULL("MediaPipe Full (~9 MB)"),
    MEDIAPIPE_HEAVY("MediaPipe Heavy (~30 MB)"),
    RTMPOSE_S("RTMPose-s ONNX COCO-17 (~20 MB)")
}

enum class AccelMode(val label: String) {
    GPU("GPU / NNAPI"),
    CPU("CPU")
}

data class PoseFrame(
    val x: DoubleArray,
    val y: DoubleArray,
    val conf: DoubleArray,
    val valid: Boolean,
    val wx: DoubleArray? = null,
    val wy: DoubleArray? = null,
    val wz: DoubleArray? = null
)

interface PoseBackend : AutoCloseable {
    val activeAccel: String
    fun extract(bitmap: Bitmap, timestampMs: Long): PoseFrame
}

object ModelDownloader {
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    private const val MP_FULL_URL =
        "https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_full/float16/latest/pose_landmarker_full.task"
    private const val MP_HEAVY_URL =
        "https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_heavy/float16/latest/pose_landmarker_heavy.task"
    private const val RTMPOSE_S_ZIP_URL =
        "https://download.openmmlab.com/mmpose/v1/projects/rtmposev1/onnx_sdk/rtmpose-s_simcc-body7_pt-body7_420e-256x192-acd4a1ef_20230504.zip"

    suspend fun ensureModel(
        context: Context,
        kind: BackendKind,
        onStatus: (String) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "models").apply { mkdirs() }
        val target = when (kind) {
            BackendKind.MEDIAPIPE_FULL -> File(dir, "pose_landmarker_full.task")
            BackendKind.MEDIAPIPE_HEAVY -> File(dir, "pose_landmarker_heavy.task")
            BackendKind.RTMPOSE_S -> File(dir, "rtmpose_s_coco17.onnx")
        }
        if (target.exists() && target.length() > 100_000) return@withContext target

        val url = when (kind) {
            BackendKind.MEDIAPIPE_FULL -> MP_FULL_URL
            BackendKind.MEDIAPIPE_HEAVY -> MP_HEAVY_URL
            BackendKind.RTMPOSE_S -> RTMPOSE_S_ZIP_URL
        }
        onStatus("Downloading ${kind.label} (one-time)...")
        val req = Request.Builder().url(url).build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("Model download failed (HTTP ${resp.code}): $url")
            val body = resp.body ?: error("Empty model download body")
            if (kind == BackendKind.RTMPOSE_S) {
                // Unzip end2end.onnx from the official OpenMMLab archive
                val tmpZip = File(dir, "rtmpose_tmp.zip")
                FileOutputStream(tmpZip).use { body.byteStream().copyTo(it) }
                var found = false
                ZipInputStream(tmpZip.inputStream()).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        if (!entry.isDirectory && entry.name.endsWith(".onnx")) {
                            FileOutputStream(target).use { zis.copyTo(it) }
                            found = true
                            break
                        }
                        entry = zis.nextEntry
                    }
                }
                tmpZip.delete()
                if (!found) error("No .onnx model found inside OpenMMLab archive")
            } else {
                val tmp = File(dir, target.name + ".part")
                FileOutputStream(tmp).use { body.byteStream().copyTo(it) }
                tmp.renameTo(target)
            }
        }
        target
    }
}
