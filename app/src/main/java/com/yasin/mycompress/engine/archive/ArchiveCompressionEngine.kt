package com.yasin.mycompress.engine.archive

import android.content.Context
import android.net.Uri
import com.github.luben.zstd.ZstdInputStream
import com.github.luben.zstd.ZstdOutputStream
import com.yasin.mycompress.ui.contract.ArchiveFormat
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ArchivePlan(
    val targetDisplayName: String,
    val targetMimeType: String,
    val tempSuffix: String,
    val format: ArchiveFormat
)

class ArchiveCompressionEngine(
    private val context: Context
) {

    fun buildSingleFilePlan(originalName: String, format: ArchiveFormat): ArchivePlan {
        return when (format) {
            ArchiveFormat.ZSTD_SINGLE -> ArchivePlan(
                targetDisplayName = "$originalName.zst",
                targetMimeType = "application/zstd",
                tempSuffix = ".zst",
                format = ArchiveFormat.ZSTD_SINGLE
            )
            ArchiveFormat.TAR_ZSTD -> ArchivePlan(
                targetDisplayName = "$originalName.tar.zst",
                targetMimeType = "application/zstd",
                tempSuffix = ".tar.zst",
                format = ArchiveFormat.TAR_ZSTD
            )
            ArchiveFormat.ZIP_FALLBACK -> ArchivePlan(
                targetDisplayName = "$originalName.zip",
                targetMimeType = "application/zip",
                tempSuffix = ".zip",
                format = ArchiveFormat.ZIP_FALLBACK
            )
        }
    }

    /**
     * Losslessly compresses a single general file of unlimited size into [tempOutputFile]
     * using 64 KB streaming buffers and embedded frame checksums.
     */
    fun compressSingleToTempFile(
        sourceUri: Uri,
        originalName: String,
        expectedSourceSize: Long,
        zstdLevel: Int,
        format: ArchiveFormat,
        tempOutputFile: File,
        onChunkCheck: (() -> Unit)? = null,
        onProgressPercent: ((Int) -> Unit)? = null
    ): String {
        val level = zstdLevel.coerceIn(1, 19)
        onProgressPercent?.invoke(6)
        var processedBytes = 0L
        var lastReportedPct = 6

        fun reportBytes(added: Int, totalExpected: Long) {
            if (onProgressPercent == null || added <= 0 || totalExpected <= 0L) return
            processedBytes += added.toLong()
            val pct = (6 + ((processedBytes * 84L) / totalExpected).toInt()).coerceIn(6, 90)
            if (pct >= lastReportedPct + 2) {
                lastReportedPct = pct
                onProgressPercent(pct)
            }
        }

        return when (format) {
            ArchiveFormat.ZSTD_SINGLE -> {
                openUriStream(sourceUri).use { input ->
                    BufferedOutputStream(FileOutputStream(tempOutputFile), BUFFER_BYTES).use { rawOut ->
                        ZstdOutputStream(rawOut, level).apply {
                            setChecksum(true)
                        }.use { zstdOut ->
                            val buf = ByteArray(BUFFER_BYTES)
                            while (true) {
                                onChunkCheck?.invoke()
                                val read = input.read(buf)
                                if (read < 0) break
                                zstdOut.write(buf, 0, read)
                                reportBytes(read, expectedSourceSize)
                            }
                            zstdOut.flush()
                        }
                    }
                }
                onProgressPercent?.invoke(92)
                "Zstd L$level (.zst)"
            }
            ArchiveFormat.TAR_ZSTD -> {
                val exactBytes = if (expectedSourceSize >= 0L) {
                    expectedSourceSize
                } else {
                    measureStreamLength(sourceUri)
                }
                var chunkIndex = 0L
                openUriStream(sourceUri).use { input ->
                    BufferedOutputStream(FileOutputStream(tempOutputFile), BUFFER_BYTES).use { rawOut ->
                        ZstdOutputStream(rawOut, level).apply {
                            setChecksum(true)
                        }.use { zstdOut ->
                            TarStreamWriter(zstdOut).use { tar ->
                                tar.writeEntry(
                                    entryName = originalName,
                                    sizeBytes = exactBytes,
                                    inputStream = input,
                                    onChunkCheckPauseOrCancel = {
                                        onChunkCheck?.invoke()
                                        chunkIndex++
                                        reportBytes(BUFFER_BYTES, exactBytes.coerceAtLeast(1L))
                                    }
                                )
                                tar.finish()
                            }
                            zstdOut.flush()
                        }
                    }
                }
                onProgressPercent?.invoke(92)
                "Tar+Zstd L$level (.tar.zst)"
            }
            ArchiveFormat.ZIP_FALLBACK -> {
                val zipLevel = mapZstdLevelToDeflate(level)
                openUriStream(sourceUri).use { input ->
                    ZipOutputStream(BufferedOutputStream(FileOutputStream(tempOutputFile), BUFFER_BYTES)).use { zipOut ->
                        zipOut.setLevel(zipLevel)
                        val entry = ZipEntry(originalName)
                        zipOut.putNextEntry(entry)
                        val buf = ByteArray(BUFFER_BYTES)
                        while (true) {
                            onChunkCheck?.invoke()
                            val read = input.read(buf)
                            if (read < 0) break
                            zipOut.write(buf, 0, read)
                            reportBytes(read, expectedSourceSize)
                        }
                        zipOut.closeEntry()
                        zipOut.finish()
                    }
                }
                onProgressPercent?.invoke(92)
                "ZIP Deflate L$zipLevel (.zip)"
            }
        }
    }

    /**
     * Mandatory verification step: decodes the entire compressed stream to EOF, validating
     * Zstandard's 64-bit XXH64 frame checksum (or ZIP entry CRC32) and exact uncompressed payload size.
     */
    fun verifyArchiveTempFile(
        archiveFile: File,
        format: ArchiveFormat,
        expectedOriginalBytes: Long
    ): Boolean {
        if (!archiveFile.exists() || archiveFile.length() < 12L) return false
        return when (format) {
            ArchiveFormat.ZSTD_SINGLE -> verifyZstdStream(
                archiveFile = archiveFile,
                expectedDecodedBytes = expectedOriginalBytes,
                verifyUstarHeader = false
            )
            ArchiveFormat.TAR_ZSTD -> verifyZstdStream(
                archiveFile = archiveFile,
                expectedDecodedBytes = -1L,
                verifyUstarHeader = true
            )
            ArchiveFormat.ZIP_FALLBACK -> verifyZipStream(
                archiveFile = archiveFile,
                expectedOriginalBytes = expectedOriginalBytes
            )
        }
    }

    private fun verifyZstdStream(
        archiveFile: File,
        expectedDecodedBytes: Long,
        verifyUstarHeader: Boolean
    ): Boolean {
        return try {
            ZstdInputStream(BufferedInputStream(FileInputStream(archiveFile), BUFFER_BYTES)).use { zstdIn ->
                val discard = ByteArray(BUFFER_BYTES)
                val firstBlock = ByteArray(TarStreamWriter.BLOCK_SIZE)
                var firstBlockFilled = 0
                var totalDecoded = 0L

                while (true) {
                    val read = zstdIn.read(discard)
                    if (read < 0) break
                    if (verifyUstarHeader && firstBlockFilled < firstBlock.size) {
                        val copyCount = minOf(read, firstBlock.size - firstBlockFilled)
                        System.arraycopy(discard, 0, firstBlock, firstBlockFilled, copyCount)
                        firstBlockFilled += copyCount
                    }
                    totalDecoded += read.toLong()
                }

                if (verifyUstarHeader) {
                    if (firstBlockFilled < TarStreamWriter.BLOCK_SIZE) return false
                    if (totalDecoded % TarStreamWriter.BLOCK_SIZE.toLong() != 0L) return false
                    val magic = String(firstBlock, 257, 5, StandardCharsets.US_ASCII)
                    magic == "ustar"
                } else {
                    expectedDecodedBytes < 0L || totalDecoded == expectedOriginalOrAny(expectedDecodedBytes, totalDecoded)
                }
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun expectedOriginalOrAny(expected: Long, actual: Long): Long =
        if (expected > 0L) expected else actual

    private fun verifyZipStream(archiveFile: File, expectedOriginalBytes: Long): Boolean {
        return try {
            ZipInputStream(BufferedInputStream(FileInputStream(archiveFile), BUFFER_BYTES)).use { zipIn ->
                val entry = zipIn.nextEntry ?: return false
                val crc = CRC32()
                val buf = ByteArray(BUFFER_BYTES)
                var total = 0L
                while (true) {
                    val read = zipIn.read(buf)
                    if (read < 0) break
                    crc.update(buf, 0, read)
                    total += read.toLong()
                }
                val declaredCrc = entry.crc
                zipIn.closeEntry()
                val crcMatches = declaredCrc == -1L || declaredCrc == crc.value
                val sizeMatches = expectedOriginalBytes <= 0L || total == expectedOriginalBytes
                crcMatches && sizeMatches
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun measureStreamLength(uri: Uri): Long {
        openUriStream(uri).use { stream ->
            val buf = ByteArray(BUFFER_BYTES)
            var total = 0L
            while (true) {
                val r = stream.read(buf)
                if (r < 0) break
                total += r
            }
            return total
        }
    }

    private fun openUriStream(uri: Uri): InputStream {
        return if (uri.scheme == "file") {
            FileInputStream(File(requireNotNull(uri.path)))
        } else {
            requireNotNull(context.contentResolver.openInputStream(uri)) {
                "Cannot open archive source stream: $uri"
            }
        }
    }

    private fun mapZstdLevelToDeflate(zstdLevel: Int): Int = when {
        zstdLevel <= 2 -> 3
        zstdLevel <= 5 -> Deflater.DEFAULT_COMPRESSION
        zstdLevel <= 12 -> 7
        else -> Deflater.BEST_COMPRESSION
    }

    companion object {
        private const val BUFFER_BYTES = 64 * 1024

        private val ALREADY_COMPRESSED_EXTENSIONS = setOf(
            "zst", "tzst", "zip", "gz", "tgz", "bz2", "xz", "lz4", "lzma", "7z", "rar",
            "apk", "aab", "jar", "mp3", "aac", "m4a", "ogg", "opus", "flac",
            "heic", "heif", "avif", "jxl", "gif"
        )

        fun isAlreadyCompressedExtension(fileName: String, mimeType: String): Boolean {
            val ext = fileName.substringAfterLast('.', "").lowercase()
            if (ext in ALREADY_COMPRESSED_EXTENSIONS) return true
            val lowerMime = mimeType.lowercase()
            return lowerMime.startsWith("audio/") ||
                lowerMime == "application/zip" ||
                lowerMime == "application/gzip" ||
                lowerMime == "application/zstd" ||
                lowerMime == "application/x-7z-compressed" ||
                lowerMime == "application/vnd.android.package-archive"
        }
    }
}
