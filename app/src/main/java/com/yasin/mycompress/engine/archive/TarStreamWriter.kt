package com.yasin.mycompress.engine.archive

import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets

/**
 * Lightweight, zero-dependency streaming POSIX.1-1988 (`ustar`) Tar writer.
 * Supports unlimited file counts and unlimited individual file sizes (using base-256 binary length
 * when an entry exceeds 8 GiB) while keeping heap allocations to a single reusable 64 KB buffer.
 */
class TarStreamWriter(
    private val out: OutputStream
) : Closeable {

    private val copyBuffer = ByteArray(64 * 1024)
    private val zeroBlock = ByteArray(BLOCK_SIZE)
    private var finished = false

    fun writeEntry(
        entryName: String,
        sizeBytes: Long,
        lastModifiedMillis: Long = System.currentTimeMillis(),
        inputStream: InputStream,
        onChunkCheckPauseOrCancel: (() -> Unit)? = null
    ) {
        require(sizeBytes >= 0L) { "Tar entry size must be non-negative: $sizeBytes" }
        val sanitizedName = entryName
            .replace('\\', '/')
            .trimStart('/')
            .ifBlank { "file" }

        val header = buildUstarHeader(
            name = sanitizedName,
            size = sizeBytes,
            mtimeSeconds = (lastModifiedMillis / 1000L).coerceAtLeast(0L)
        )
        out.write(header)

        var remaining = sizeBytes
        var writtenBytes = 0L
        while (remaining > 0L) {
            onChunkCheckPauseOrCancel?.invoke()
            val toRead = minOf(copyBuffer.size.toLong(), remaining).toInt()
            val read = inputStream.read(copyBuffer, 0, toRead)
            if (read < 0) {
                throw IllegalStateException(
                    "Unexpected EOF while writing tar entry '$sanitizedName' ($remaining bytes short)"
                )
            }
            if (read == 0) continue
            out.write(copyBuffer, 0, read)
            writtenBytes += read.toLong()
            remaining -= read.toLong()
        }
        // The declared size must match the source EXACTLY. If the source grew
        // (or its recorded size was stale/wrong), extra bytes would otherwise
        // be silently dropped and the original could be deleted after commit.
        // This writer is used for a single-entry archive, so any byte left in
        // the stream is a size mismatch: fail instead of truncating.
        if (writtenBytes != sizeBytes || inputStream.read() != -1) {
            throw IllegalStateException(
                "Tar entry '$sanitizedName' size mismatch: declared $sizeBytes bytes " +
                    "but source has ${if (writtenBytes == sizeBytes) "more" else writtenBytes.toString()} bytes"
            )
        }

        val remainder = (sizeBytes % BLOCK_SIZE.toLong()).toInt()
        if (remainder != 0) {
            out.write(zeroBlock, 0, BLOCK_SIZE - remainder)
        }
    }

    fun finish() {
        if (!finished) {
            // End-of-archive marker: two consecutive 512-byte zero blocks
            out.write(zeroBlock)
            out.write(zeroBlock)
            out.flush()
            finished = true
        }
    }

    override fun close() {
        finish()
    }

    private fun buildUstarHeader(name: String, size: Long, mtimeSeconds: Long): ByteArray {
        val header = ByteArray(BLOCK_SIZE)
        val nameBytes = name.toByteArray(StandardCharsets.UTF_8)

        if (nameBytes.size <= 100) {
            System.arraycopy(nameBytes, 0, header, 0, nameBytes.size)
        } else {
            val slashIdx = name.lastIndexOf('/')
            val prefix = if (slashIdx > 0) name.substring(0, slashIdx) else ""
            val base = if (slashIdx > 0) name.substring(slashIdx + 1) else name
            val prefixBytes = prefix.toByteArray(StandardCharsets.UTF_8)
            val baseBytes = base.toByteArray(StandardCharsets.UTF_8)
            System.arraycopy(baseBytes, 0, header, 0, minOf(100, baseBytes.size))
            System.arraycopy(prefixBytes, 0, header, 345, minOf(155, prefixBytes.size))
        }

        writeOctal(header, 100, 8, 0b110_100_100L) // mode 0644
        writeOctal(header, 108, 8, 0L) // uid
        writeOctal(header, 116, 8, 0L) // gid
        writeSizeField(header, 124, 12, size)
        writeOctal(header, 136, 12, mtimeSeconds)

        // Checksum placeholder: 8 ASCII spaces
        for (i in 148 until 156) {
            header[i] = ' '.code.toByte()
        }

        // Regular file flag '0'
        header[156] = '0'.code.toByte()

        // POSIX ustar magic & version
        val magic = "ustar\u0000".toByteArray(StandardCharsets.US_ASCII)
        System.arraycopy(magic, 0, header, 257, magic.size)
        header[263] = '0'.code.toByte()
        header[264] = '0'.code.toByte()

        var checksum = 0L
        for (b in header) {
            checksum += (b.toInt() and 0xFF)
        }
        writeOctal(header, 148, 7, checksum)
        header[155] = ' '.code.toByte()

        return header
    }

    private fun writeOctal(buf: ByteArray, offset: Int, length: Int, value: Long) {
        val octalDigits = length - 1
        val formatted = value.toString(8).padStart(octalDigits, '0')
        val bytes = formatted.toByteArray(StandardCharsets.US_ASCII)
        val copyLen = minOf(octalDigits, bytes.size)
        System.arraycopy(bytes, bytes.size - copyLen, buf, offset + (octalDigits - copyLen), copyLen)
        buf[offset + length - 1] = 0
    }

    private fun writeSizeField(buf: ByteArray, offset: Int, length: Int, size: Long) {
        if (size <= MAX_OCTAL_SIZE) {
            writeOctal(buf, offset, length, size)
        } else {
            // POSIX/GNU base-256 binary extension for huge files (> 8 GiB)
            buf[offset] = 0x80.toByte()
            var v = size
            for (i in (offset + length - 1) downTo (offset + 1)) {
                buf[i] = (v and 0xFFL).toByte()
                v = v ushr 8
            }
        }
    }

    companion object {
        const val BLOCK_SIZE = 512
        private const val MAX_OCTAL_SIZE = 0x1FFFFFFFFL // 8 GiB - 1
    }
}
