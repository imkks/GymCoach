package com.evertrail.gymcoach.pose

import android.content.Context
import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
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
    val wz: DoubleArray? = null,
    val backOutlinePct: Double = Double.NaN
)

interface PoseBackend : AutoCloseable {
    val activeAccel: String
    fun extract(bitmap: Bitmap, timestampMs: Long): PoseFrame
}

object ModelDownloader {
    // Serialize downloads: concurrent ensureModel calls (e.g. a double
    // tap, or live + upload flows) would otherwise write the same .part
    // file and truncate each other, failing validation.
    private val downloadMutex = Mutex()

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

    // Plausible minimum sizes (real models are ~9/~30/~20 MB). The
    // MediaPipe URLs track "latest", so a pinned SHA-256 would break on
    // every upstream update; instead downloads are structurally
    // validated (see isValidModelFile) before being trusted.
    private fun minModelBytes(kind: BackendKind): Long = when (kind) {
        BackendKind.MEDIAPIPE_FULL -> 1_000_000L
        BackendKind.MEDIAPIPE_HEAVY -> 5_000_000L
        BackendKind.RTMPOSE_S -> 1_000_000L
    }

    /**
     * Structural validation of a model file:
     * - MediaPipe .task bundles are zip archives containing a .tflite,
     *   but with a 2-byte prefix before the first PK signature, which
     *   Android's ZipFile (libziparchive) rejects even though desktop
     *   JVMs accept it. So validate by signature scan instead: a local
     *   file header near the start, a .tflite entry name, and the
     *   end-of-central-directory record at the tail (absent when the
     *   download was truncated).
     * - ONNX files are protobufs whose first field (ir_version, field 1
     *   varint) starts with tag byte 0x08.
     * Plus a per-model minimum size. Catches truncated downloads and
     * HTML error pages saved as models.
     */
    internal fun isValidModelFile(file: File, kind: BackendKind): Boolean {
        if (!file.isFile || file.length() < minModelBytes(kind)) return false
        return try {
            when (kind) {
                BackendKind.MEDIAPIPE_FULL, BackendKind.MEDIAPIPE_HEAVY -> {
                    val head = ByteArray(65_536)
                    val headLen = file.inputStream().use { it.read(head) }
                    val tail = ByteArray(65_536)
                    val tailLen = java.io.RandomAccessFile(file, "r").use { raf ->
                        raf.seek(maxOf(0L, file.length() - tail.size))
                        raf.read(tail)
                    }
                    fun ByteArray.containsAscii(needle: String, len: Int): Boolean {
                        val n = needle.toByteArray(Charsets.US_ASCII)
                        if (len < n.size) return false
                        outer@ for (i in 0..len - n.size) {
                            for (j in n.indices) if (this[i + j] != n[j]) continue@outer
                            return true
                        }
                        return false
                    }
                    val localHeader = byteArrayOf(0x50, 0x4B, 0x03, 0x04) // PK\x03\x04
                    val eocd = byteArrayOf(0x50, 0x4B, 0x05, 0x06) // PK\x05\x06
                    fun ByteArray.containsBytes(needle: ByteArray, len: Int): Boolean {
                        if (len < needle.size) return false
                        outer@ for (i in 0..len - needle.size) {
                            for (j in needle.indices) if (this[i + j] != needle[j]) continue@outer
                            return true
                        }
                        return false
                    }
                    head.containsBytes(localHeader, minOf(headLen, 64)) &&
                        (head.containsAscii(".tflite", headLen) ||
                            tail.containsAscii(".tflite", tailLen)) &&
                        tail.containsBytes(eocd, tailLen)
                }
                BackendKind.RTMPOSE_S ->
                    file.inputStream().use { it.read() == 0x08 }
            }
        } catch (_: Exception) {
            false
        }
    }

    /** Move [tmp] onto [target] atomically where the filesystem allows. */
    private fun moveIntoPlace(tmp: File, target: File) {
        try {
            Files.move(tmp.toPath(), target.toPath(),
                StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    suspend fun ensureModel(
        context: Context,
        kind: BackendKind,
        onStatus: (String) -> Unit
    ): File = withContext(Dispatchers.IO) {
        downloadMutex.withLock { ensureModelLocked(context, kind, onStatus) }
    }

    private fun ensureModelLocked(
        context: Context,
        kind: BackendKind,
        onStatus: (String) -> Unit
    ): File {
        val dir = File(context.filesDir, "models").apply { mkdirs() }
        val target = when (kind) {
            BackendKind.MEDIAPIPE_FULL -> File(dir, "pose_landmarker_full.task")
            BackendKind.MEDIAPIPE_HEAVY -> File(dir, "pose_landmarker_heavy.task")
            BackendKind.RTMPOSE_S -> File(dir, "rtmpose_s_coco17.onnx")
        }
        // Trust an existing file only if it is structurally a model;
        // a corrupt/truncated one is deleted and re-downloaded instead
        // of being trusted forever.
        if (isValidModelFile(target, kind)) return target
        if (target.exists()) target.delete()

        val url = when (kind) {
            BackendKind.MEDIAPIPE_FULL -> MP_FULL_URL
            BackendKind.MEDIAPIPE_HEAVY -> MP_HEAVY_URL
            BackendKind.RTMPOSE_S -> RTMPOSE_S_ZIP_URL
        }
        val part = File(dir, target.name + ".part")
        val tmpZip = File(dir, "rtmpose_tmp.zip.part")
        var lastError: Exception? = null
        var expectedBytes = -1L
        // A truncated transfer must not be a dead end: retry the whole
        // download a few times before surfacing the failure.
        repeat(3) { attempt ->
          try {
            onStatus(
                if (attempt == 0) "Downloading ${kind.label} (one-time)..."
                else "Download interrupted, retrying (${attempt + 1}/3)..."
            )
            val req = Request.Builder().url(url).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Model download failed (HTTP ${resp.code}): $url")
                val body = resp.body ?: error("Empty model download body")
                expectedBytes = body.contentLength()
                if (kind == BackendKind.RTMPOSE_S) {
                    // Download + extract to .part files only; the target
                    // appears via atomic rename once fully validated.
                    FileOutputStream(tmpZip).use { out ->
                        body.byteStream().copyTo(out)
                        out.fd.sync()
                    }
                    var found = false
                    ZipInputStream(tmpZip.inputStream()).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null) {
                            if (!entry.isDirectory && entry.name.endsWith(".onnx")) {
                                FileOutputStream(part).use { out ->
                                    zis.copyTo(out)
                                    out.fd.sync()
                                }
                                found = true
                                break
                            }
                            entry = zis.nextEntry
                        }
                    }
                    if (!found) error("No .onnx model found inside OpenMMLab archive")
                } else {
                    FileOutputStream(part).use { out ->
                        body.byteStream().copyTo(out)
                        out.fd.sync()
                    }
                }
            }
            if (kind != BackendKind.RTMPOSE_S && expectedBytes > 0 &&
                part.length() != expectedBytes
            ) {
                error(
                    "Downloaded ${kind.label} truncated " +
                        "(${part.length()} of $expectedBytes bytes); please retry"
                )
            }
            if (!isValidModelFile(part, kind)) {
                error(
                    "Downloaded ${kind.label} failed validation " +
                        "(${part.length()} bytes on disk); please retry"
                )
            }
            moveIntoPlace(part, target)
            return target
          } catch (e: Exception) {
            lastError = e
            part.delete()
            tmpZip.delete()
          }
        }
        throw lastError ?: IllegalStateException("Model download failed")
    }
}
