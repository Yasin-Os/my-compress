package com.yasin.mycompress.engine.archive

import android.content.Context
import android.net.Uri
import com.github.luben.zstd.ZstdInputStream
import com.github.luben.zstd.ZstdOutputStream
import com.yasin.mycompress.ui.contract.ArchiveFormat
import kotlinx.coroutines.CancellationException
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
        // Cap the effective level at 13 for every size: levels 14-19 use
        // very large windows/hash tables (hundreds of MB native RAM) and
        // are extremely slow on a phone, and the encoder allocates those
        // tables even for small files, for a negligible size gain over 13.
        // The returned label reports the level actually used.
        val requestedLevel = zstdLevel.coerceIn(1, 19)
        val levelCap = 13
        val level = minOf(requestedLevel, levelCap)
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
                        val entry = ZipEntry(sanitizeEntryName(originalName))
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
                expectedDecodedBytes = expectedOriginalBytes
            )
            ArchiveFormat.TAR_ZSTD -> verifyTarZstdStream(
                archiveFile = archiveFile,
                expectedOriginalBytes = expectedOriginalBytes
            )
            ArchiveFormat.ZIP_FALLBACK -> verifyZipStream(
                archiveFile = archiveFile,
                expectedOriginalBytes = expectedOriginalBytes
            )
        }
    }

    private fun verifyZstdStream(
        archiveFile: File,
        expectedDecodedBytes: Long
    ): Boolean {
        return try {
            // Full-stream decode is deliberate delete-safety verification
            // (frame checksum + exact size) and is not weakened; a larger
            // discard buffer just reduces syscall/JNI overhead.
            ZstdInputStream(BufferedInputStream(FileInputStream(archiveFile), VERIFY_BUFFER_BYTES)).use { zstdIn ->
                val discard = ByteArray(VERIFY_BUFFER_BYTES)
                var totalDecoded = 0L
                while (true) {
                    val read = zstdIn.read(discard)
                    if (read < 0) break
                    totalDecoded += read.toLong()
                }
                expectedDecodedBytes < 0L ||
                    totalDecoded == expectedOriginalOrAny(expectedDecodedBytes, totalDecoded)
            }
        } catch (c: CancellationException) {
            // P1-29 remainder: cancellation is not a verification failure.
            throw c
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Full TAR verification: decompresses the whole stream and walks every
     * 512-byte block. Each header's ustar magic, header checksum and declared
     * entry size are validated, entry data + padding must be fully present,
     * the two zero end-blocks must exist, and nothing but zero padding may
     * follow. When the original size is known, the sum of declared entry
     * sizes must equal it exactly — a truncated archive can never pass.
     */
    private fun verifyTarZstdStream(archiveFile: File, expectedOriginalBytes: Long): Boolean {
        return try {
            ZstdInputStream(BufferedInputStream(FileInputStream(archiveFile), BUFFER_BYTES)).use { zstdIn ->
                val block = ByteArray(TarStreamWriter.BLOCK_SIZE)
                var totalEntryBytes = 0L
                var entryCount = 0
                var zeroBlocksSeen = 0
                while (true) {
                    val filled = readFully(zstdIn, block)
                    if (filled == 0) break // clean EOF at a block boundary
                    if (filled < TarStreamWriter.BLOCK_SIZE) return false // truncated block
                    if (block.all { it == 0.toByte() }) {
                        zeroBlocksSeen++
                        continue
                    }
                    // Any non-zero block after the end-of-archive marker is corrupt.
                    if (zeroBlocksSeen > 0) return false
                    if (String(block, 257, 5, StandardCharsets.US_ASCII) != "ustar") return false
                    if (!isValidTarHeaderChecksum(block)) return false
                    val entrySize = parseTarSizeField(block) ?: return false
                    // Skip entry data rounded up to a whole number of blocks.
                    val paddedSize = ((entrySize + TarStreamWriter.BLOCK_SIZE - 1) /
                        TarStreamWriter.BLOCK_SIZE) * TarStreamWriter.BLOCK_SIZE
                    if (!skipFully(zstdIn, paddedSize)) return false
                    // GNU longname ('L') and pax ('x'/'g') headers carry
                    // metadata, not file data: they must not count toward
                    // the expected original size.
                    val typeFlag = block[156].toInt().toChar()
                    if (typeFlag != 'L' && typeFlag != 'x' && typeFlag != 'g') {
                        totalEntryBytes += entrySize
                        entryCount++
                    }
                }
                entryCount > 0 && zeroBlocksSeen >= 2 &&
                    (expectedOriginalBytes <= 0L || totalEntryBytes == expectedOriginalBytes)
            }
        } catch (c: CancellationException) {
            // P1-29 remainder: cancellation is not a verification failure.
            throw c
        } catch (_: Exception) {
            false
        }
    }

    /** Reads until [buf] is full or EOF; returns the number of bytes read. */
    private fun readFully(input: InputStream, buf: ByteArray): Int {
        var filled = 0
        while (filled < buf.size) {
            val read = input.read(buf, filled, buf.size - filled)
            if (read < 0) break
            filled += read
        }
        return filled
    }

    /** Consumes exactly [bytes] from [input]; false if EOF comes first. */
    private fun skipFully(input: InputStream, bytes: Long): Boolean {
        val discard = ByteArray(VERIFY_BUFFER_BYTES)
        var remaining = bytes
        while (remaining > 0L) {
            val read = input.read(discard, 0, minOf(discard.size.toLong(), remaining).toInt())
            if (read < 0) return false
            remaining -= read.toLong()
        }
        return true
    }

    private fun isValidTarHeaderChecksum(block: ByteArray): Boolean {
        val stored = parseTarOctal(block, 148, 8) ?: return false
        var sum = 0L
        for (i in block.indices) {
            // The checksum field itself counts as ASCII spaces.
            sum += if (i in 148 until 156) ' '.code.toLong() else (block[i].toInt() and 0xFF).toLong()
        }
        return sum == stored
    }

    /** Parses the 12-byte size field at offset 124 (octal, or base-256 for >8 GiB). */
    private fun parseTarSizeField(block: ByteArray): Long? {
        if ((block[124].toInt() and 0x80) != 0) {
            var value = (block[124].toInt() and 0x7F).toLong()
            for (i in 125 until 136) {
                value = (value shl 8) or (block[i].toInt() and 0xFF).toLong()
                if (value < 0L) return null // overflow: corrupt header
            }
            return value
        }
        return parseTarOctal(block, 124, 12)
    }

    private fun parseTarOctal(block: ByteArray, offset: Int, length: Int): Long? {
        var value = 0L
        var sawDigit = false
        for (i in offset until offset + length) {
            val c = block[i].toInt() and 0xFF
            when {
                c == 0 || c == ' '.code -> if (sawDigit) return value
                c in '0'.code..'7'.code -> {
                    value = value * 8L + (c - '0'.code)
                    sawDigit = true
                }
                else -> return null
            }
        }
        return if (sawDigit) value else null
    }

    private fun expectedOriginalOrAny(expected: Long, actual: Long): Long =
        if (expected > 0L) expected else actual

    private fun verifyZipStream(archiveFile: File, expectedOriginalBytes: Long): Boolean {
        return try {
            ZipInputStream(BufferedInputStream(FileInputStream(archiveFile), BUFFER_BYTES)).use { zipIn ->
                // Verify EVERY entry (the old code stopped after the first,
                // so a corrupt later entry passed): full read + CRC32 each,
                // and the summed uncompressed size must match exactly.
                val buf = ByteArray(BUFFER_BYTES)
                var total = 0L
                var entryCount = 0
                while (true) {
                    val entry = zipIn.nextEntry ?: break
                    entryCount++
                    val crc = CRC32()
                    var entryBytes = 0L
                    while (true) {
                        val read = zipIn.read(buf)
                        if (read < 0) break
                        crc.update(buf, 0, read)
                        entryBytes += read.toLong()
                    }
                    val declaredCrc = entry.crc
                    if (declaredCrc != -1L && declaredCrc != crc.value) return false
                    if (entry.size != -1L && entry.size != entryBytes) return false
                    total += entryBytes
                    zipIn.closeEntry()
                }
                entryCount > 0 &&
                    (expectedOriginalBytes <= 0L || total == expectedOriginalBytes)
            }
        } catch (c: CancellationException) {
            // P1-29 remainder: cancellation is not a verification failure.
            throw c
        } catch (_: Exception) {
            false
        }
    }

    /** Zip-slip guard: no absolute roots, no "." / ".." segments. */
    private fun sanitizeEntryName(name: String): String =
        name.replace('\\', '/')
            .split('/')
            .filter { it.isNotEmpty() && it != "." && it != ".." }
            .joinToString("/")
            .ifBlank { "file" }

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
        private const val VERIFY_BUFFER_BYTES = 256 * 1024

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
