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
import kotlin.math.min
import kotlin.math.sqrt

/** Outcome of a PDF recompress attempt; the original is kept unless SUCCESS. */
enum class PdfCompressResult {
    SUCCESS,

    /** User-password protected: PdfRenderer cannot open it, no decrypt path. */
    PASSWORD_PROTECTED,
    FAILED
}

/**
 * Real PDF shrink by RASTERIZING: each page is rendered to an image and the
 * PDF is rebuilt from JPEG-compressed page images.
 *
 * WARNING — this is lossy in a way size alone does not show: selectable /
 * searchable text, links, form fields, bookmarks and vector graphics are
 * permanently LOST; every page becomes a flat picture. It only makes sense
 * for scanned-book PDFs (the common big ones). Never claim text is preserved.
 * The caller keeps the original when the result is not truly smaller
 * (never-commit-bigger gate), and verification requires the exact page count.
 */
object PdfCompressor {

    // ~212 dpi on A4 (595pt wide -> 1754px): readable text, unlike the old
    // 72 dpi render. Hard caps below keep a huge/long page from OOM-crashing.
    private const val MAX_PAGE_WIDTH_PX = 1754
    private const val MAX_PAGE_HEIGHT_PX = 4096
    private const val MAX_PAGE_PIXELS = 4_400_000L // ~4.4 MP ≈ 17.6 MB ARGB_8888
    private const val ENCRYPT_SCAN_TAIL_BYTES = 256 * 1024

    /** Source page count, or -1 if unreadable. Used for exact verify. */
    fun probePageCount(context: Context, sourceUri: Uri): Int {
        return runCatching {
            val pfd = context.contentResolver.openFileDescriptor(sourceUri, "r")
                ?: return -1
            pfd.use { descriptor ->
                PdfRenderer(descriptor).use { it.pageCount }
            }
        }.getOrDefault(-1)
    }

    fun compressPdfToTempFile(
        context: Context,
        sourceUri: Uri,
        tempOutputFile: File,
        jpegQuality: Int,
        maxPageWidthPx: Int = MAX_PAGE_WIDTH_PX,
        onProgressPercent: ((Int) -> Unit)? = null,
        onChunkCheck: (() -> Unit)? = null
    ): PdfCompressResult {
        val pfd: ParcelFileDescriptor = try {
            context.contentResolver.openFileDescriptor(sourceUri, "r")
                ?: return PdfCompressResult.FAILED
        } catch (_: SecurityException) {
            return PdfCompressResult.FAILED
        } catch (_: java.io.IOException) {
            return PdfCompressResult.FAILED
        }
        var sourcePageCount = -1
        // True once PdfRenderer has opened the document: a failure after
        // this point is not a password problem (an owner-password PDF with
        // an empty user password opens and renders fine).
        var rendererOpened = false
        try {
            pfd.use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    val pageCount = renderer.pageCount
                    if (pageCount <= 0) return PdfCompressResult.FAILED
                    rendererOpened = true
                    sourcePageCount = pageCount
                    val document = PdfDocument()
                    try {
                        for (index in 0 until pageCount) {
                            onChunkCheck?.invoke()
                            renderer.openPage(index).use { page ->
                                if (page.width <= 0 || page.height <= 0) {
                                    throw IllegalStateException("Invalid PDF page size")
                                }
                                // Scale UP small pages (points are 72 dpi) to
                                // the target width, but never past the
                                // width/height/pixel caps — a long receipt
                                // page must not allocate a giant bitmap.
                                val pixelCapScale = sqrt(
                                    MAX_PAGE_PIXELS.toDouble() /
                                        (page.width.toDouble() * page.height.toDouble())
                                ).toFloat()
                                val scale = min(
                                    min(
                                        maxPageWidthPx.toFloat() / page.width,
                                        MAX_PAGE_HEIGHT_PX.toFloat() / page.height
                                    ),
                                    pixelCapScale
                                )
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
                                    var encodeOk = false
                                    val jpegBytes = ByteArrayOutputStream().use { baos ->
                                        encodeOk = bitmap.compress(
                                            Bitmap.CompressFormat.JPEG,
                                            jpegQuality.coerceIn(40, 92),
                                            baos
                                        )
                                        baos.toByteArray()
                                    }
                                    if (!encodeOk || jpegBytes.isEmpty()) {
                                        throw IllegalStateException("PDF page JPEG encode failed")
                                    }
                                    val decoded = android.graphics.BitmapFactory
                                        .decodeByteArray(jpegBytes, 0, jpegBytes.size)
                                        ?: throw IllegalStateException(
                                            "PDF page JPEG decode failed"
                                        )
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
                                        decoded.recycle()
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
        } catch (oom: OutOfMemoryError) {
            // Fail the job (original kept) instead of crashing the app.
            System.gc()
            runCatching { tempOutputFile.delete() }
            return PdfCompressResult.FAILED
        } catch (_: SecurityException) {
            // PdfRenderer throws SecurityException for a user-password PDF
            // it cannot open; there is no decrypt fallback, so report that
            // specifically (original kept) instead of a generic failure.
            runCatching { tempOutputFile.delete() }
            return if (!rendererOpened && hasEncryptDictionary(context, sourceUri)) {
                PdfCompressResult.PASSWORD_PROTECTED
            } else {
                PdfCompressResult.FAILED
            }
        } catch (_: java.io.IOException) {
            // Corrupt/unreadable PDF: same clean failure, original kept.
            // Some Android versions surface the password case as
            // IOException from the PdfRenderer constructor instead, so an
            // open failure on an encrypted document is reported as
            // password-protected too. (CancellationException from
            // onChunkCheck is deliberately not caught here so
            // cancel/watchdog still propagates.)
            runCatching { tempOutputFile.delete() }
            return if (!rendererOpened && hasEncryptDictionary(context, sourceUri)) {
                PdfCompressResult.PASSWORD_PROTECTED
            } else {
                PdfCompressResult.FAILED
            }
        }
        // Self-verify before reporting success: exact page-count match.
        return if (tempOutputFile.length() > 0L &&
            verifyPdf(tempOutputFile, expectedPageCount = sourcePageCount)
        ) {
            PdfCompressResult.SUCCESS
        } else {
            PdfCompressResult.FAILED
        }
    }

    /**
     * True when the PDF trailer carries an /Encrypt entry (the document is
     * encrypted). Only consulted after PdfRenderer failed to open the file,
     * so an owner-password PDF with an empty user password — which opens
     * and renders normally — is never misreported as password-protected.
     * The trailer (or xref-stream dictionary) sits at the end of the file,
     * so only a bounded tail is scanned.
     */
    private fun hasEncryptDictionary(context: Context, sourceUri: Uri): Boolean {
        val marker = "/Encrypt".toByteArray(Charsets.US_ASCII)
        return runCatching {
            val pfd = context.contentResolver.openFileDescriptor(sourceUri, "r")
                ?: return false
            pfd.use { descriptor ->
                val tail = java.io.FileInputStream(descriptor.fileDescriptor).use { input ->
                    val channel = input.channel
                    val size = channel.size()
                    val tailBytes = minOf(size, ENCRYPT_SCAN_TAIL_BYTES.toLong()).toInt()
                    if (tailBytes <= 0) return@use ByteArray(0)
                    channel.position(size - tailBytes)
                    val buf = ByteArray(tailBytes)
                    var filled = 0
                    while (filled < tailBytes) {
                        val read = input.read(buf, filled, tailBytes - filled)
                        if (read < 0) break
                        filled += read
                    }
                    if (filled == tailBytes) buf else buf.copyOf(filled)
                }
                indexOfSubarray(tail, marker) >= 0
            }
        }.getOrDefault(false)
    }

    private fun indexOfSubarray(haystack: ByteArray, needle: ByteArray): Int {
        if (needle.isEmpty() || haystack.size < needle.size) return -1
        outer@ for (start in 0..haystack.size - needle.size) {
            for (offset in needle.indices) {
                if (haystack[start + offset] != needle[offset]) continue@outer
            }
            return start
        }
        return -1
    }

    /**
     * Opens the PDF and EVERY page (not just the header), requiring sane
     * page dimensions and, when [expectedPageCount] is known, an exact
     * page-count match with the source before any original is touched.
     */
    fun verifyPdf(file: File, expectedPageCount: Int = -1): Boolean {
        if (file.length() <= 0L) return false
        return runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val count = renderer.pageCount
                    if (count <= 0) return@use false
                    if (expectedPageCount > 0 && count != expectedPageCount) return@use false
                    var allPagesValid = true
                    for (index in 0 until count) {
                        renderer.openPage(index).use { page ->
                            if (page.width <= 0 || page.height <= 0) allPagesValid = false
                        }
                        if (!allPagesValid) break
                    }
                    allPagesValid
                }
            }
        }.getOrDefault(false)
    }
}
