package com.yasin.mycompress.engine.image

import android.graphics.Bitmap
import java.io.File

/**
 * JNI bridge to bundled BSD-3 Mozilla MozJPEG (`libmozjpeg.so`).
 * Writes trellis-quantized, progressive JPEG directly to a temp file without copying buffers onto the JVM heap.
 */
object MozJpegNative {

    val isNativeLoaded: Boolean = try {
        System.loadLibrary("mozjpeg")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    } catch (_: SecurityException) {
        false
    }

    fun encodeToFile(bitmap: Bitmap, quality: Int, outputFile: File): Boolean {
        if (!isNativeLoaded) return false
        val argbBitmap = if (bitmap.config == Bitmap.Config.ARGB_8888) {
            bitmap
        } else {
            bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return false
        }
        return try {
            val written = encodeBitmapToFileNative(
                bitmap = argbBitmap,
                quality = quality.coerceIn(1, 100),
                outputPath = outputFile.absolutePath
            )
            written > 0L && outputFile.exists() && outputFile.length() == written
        } finally {
            if (argbBitmap !== bitmap) {
                argbBitmap.recycle()
            }
        }
    }

    @JvmStatic
    private external fun encodeBitmapToFileNative(
        bitmap: Bitmap,
        quality: Int,
        outputPath: String
    ): Long
}
