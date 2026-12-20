package com.evertrail.gymcoach.capture

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.camera.core.ImageProxy
import androidx.core.graphics.createBitmap
import java.nio.ByteBuffer

/**
 * Converts an RGBA_8888 CameraX ImageProxy to a rotated/mirrored ARGB_8888 Bitmap,
 * handling Snapdragon/Adreno row padding cleanly.
 */
fun imageProxyRgbaToBitmap(proxy: ImageProxy, mirrorX: Boolean): Bitmap {
    val plane = proxy.planes[0]
    val width = proxy.width
    val height = proxy.height
    val pixelStride = plane.pixelStride
    val rowStride = plane.rowStride
    val rowPadding = rowStride - pixelStride * width
    val buf: ByteBuffer = plane.buffer
    buf.rewind()

    val rawBmp = if (rowPadding == 0) {
        createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
            it.copyPixelsFromBuffer(buf)
        }
    } else {
        val tight = ByteBuffer.allocateDirect(width * height * 4)
        val rowBytes = ByteArray(width * 4)
        for (y in 0 until height) {
            buf.position(y * rowStride)
            buf.get(rowBytes, 0, width * 4)
            tight.put(rowBytes)
        }
        tight.rewind()
        createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
            it.copyPixelsFromBuffer(tight)
        }
    }

    val rot = proxy.imageInfo.rotationDegrees
    if (rot == 0 && !mirrorX) return rawBmp
    val matrix = Matrix().apply {
        if (rot != 0) postRotate(rot.toFloat())
        if (mirrorX) postScale(-1f, 1f)
    }
    val out = Bitmap.createBitmap(rawBmp, 0, 0, rawBmp.width, rawBmp.height, matrix, true)
    rawBmp.recycle()
    return out
}
