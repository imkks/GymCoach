package com.evertrail.gymcoach.platform.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Copies user-picked exercise media into app-private storage.
 * Photos are re-encoded from Bitmap to strip all EXIF / GPS / device metadata.
 */
object LocalMediaHelper {

    private const val DIR_NAME = "custom_media"
    private const val MAX_IMAGE_DIM = 1280

    suspend fun copyImageStrippingExif(context: Context, uri: Uri, exerciseId: String): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                } ?: return@withContext null

                val maxSide = max(raw.width, raw.height)
                val scaled = if (maxSide > MAX_IMAGE_DIM) {
                    val ratio = MAX_IMAGE_DIM.toFloat() / maxSide.toFloat()
                    Bitmap.createScaledBitmap(
                        raw,
                        (raw.width * ratio).roundToInt().coerceAtLeast(1),
                        (raw.height * ratio).roundToInt().coerceAtLeast(1),
                        true
                    )
                } else raw

                val dir = File(context.filesDir, DIR_NAME).apply { mkdirs() }
                val safeId = exerciseId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
                val outFile = File(dir, "${safeId}_${System.currentTimeMillis()}.jpg")
                FileOutputStream(outFile).use { fos ->
                    scaled.compress(Bitmap.CompressFormat.JPEG, 90, fos)
                }
                if (scaled !== raw) scaled.recycle()
                raw.recycle()
                outFile.absolutePath
            }.getOrNull()
        }

    suspend fun copyVideo(context: Context, uri: Uri, exerciseId: String): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(context.filesDir, DIR_NAME).apply { mkdirs() }
                val safeId = exerciseId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
                val outFile = File(dir, "${safeId}_${System.currentTimeMillis()}.mp4")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(outFile).use { output ->
                        input.copyTo(output)
                    }
                } ?: return@withContext null
                outFile.absolutePath
            }.getOrNull()
        }
}
