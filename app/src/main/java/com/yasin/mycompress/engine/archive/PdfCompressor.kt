package com.yasin.mycompress.engine.archive

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

/**
 * Real PDF shrink: renders each page and rebuilds the PDF with JPEG-compressed
 * page images. Scanned-book PDFs (the common big ones) shrink a lot; the caller
 * keeps the original when the result is not smaller (never-commit-bigger gate).
 */
object PdfCompressor {

    fun compressPdfToTempFile(
        context: Context,
        sourceUri: Uri,
        tempOutputFile: File,
        jpegQuality: Int,
        maxPageWidthPx: Int = 1240,
        onProgressPercent: ((Int) -> Unit)? = null,
        onChunkCheck: (() -> Unit)? = null
    ): Boolean {
        val pfd: ParcelFileDescriptor = context.contentResolver
            .openFileDescriptor(sourceUri, "r") ?: return false
        pfd.use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                val pageCount = renderer.pageCount
                if (pageCount <= 0) return false
                val document = PdfDocument()
                try {
                    for (index in 0 until pageCount) {
                        onChunkCheck?.invoke()
                        renderer.openPage(index).use { page ->
                            val scale = if (page.width > maxPageWidthPx) {
                                maxPageWidthPx.toFloat() / page.width
                            } else {
                                1f
                            }
                            val renderWidth = (page.width * scale).toInt().coerceAtLeast(1)
                            val renderHeight = (page.height * scale).toInt().coerceAtLeast(1)
                            val bitmap = Bitmap.createBitmap(
                                renderWidth,
                                renderHeight,
                                Bitmap.Config.ARGB_8888
                            )
                            try {
                                bitmap.eraseColor(Color.WHITE)
                                page.render(
                                    bitmap,
                                    null,
                                    null,
                                    PdfRenderer.Page.RENDER_MODE_FOR_PRINT
                                )
                                val jpegBytes = ByteArrayOutputStream().use { baos ->
                                    bitmap.compress(
                                        Bitmap.CompressFormat.JPEG,
                                        jpegQuality.coerceIn(40, 92),
                                        baos
                                    )
                                    baos.toByteArray()
                                }
                                val decoded = android.graphics.BitmapFactory
                                    .decodeByteArray(jpegBytes, 0, jpegBytes.size)
                                try {
                                    val pageInfo = PdfDocument.PageInfo.Builder(
                                        page.width,
                                        page.height,
                                        index + 1
                                    ).create()
                                    val outPage = document.startPage(pageInfo)
                                    outPage.canvas.drawBitmap(
                                        decoded,
                                        null,
                                        android.graphics.Rect(0, 0, page.width, page.height),
                                        null
                                    )
                                    document.finishPage(outPage)
                                } finally {
                                    decoded?.recycle()
                                }
                            } finally {
                                bitmap.recycle()
                            }
                        }
                        onProgressPercent?.invoke(
                            ((index + 1) * 92 / pageCount).coerceIn(1, 92)
                        )
                    }
                    FileOutputStream(tempOutputFile).use { out ->
                        document.writeTo(out)
                    }
                } finally {
                    document.close()
                }
            }
        }
        return tempOutputFile.length() > 0L
    }

    fun verifyPdf(file: File): Boolean {
        if (file.length() <= 0L) return false
        return runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { it.pageCount > 0 }
            }
        }.getOrDefault(false)
    }
}
