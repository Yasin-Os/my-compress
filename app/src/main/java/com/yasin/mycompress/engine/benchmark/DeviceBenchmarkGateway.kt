package com.yasin.mycompress.engine.benchmark

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.yasin.mycompress.engine.image.ImageCompressionEngine
import com.yasin.mycompress.engine.image.MozJpegNative
import com.yasin.mycompress.ui.contract.BenchmarkGateway
import com.yasin.mycompress.ui.contract.BenchmarkResult
import com.yasin.mycompress.ui.contract.CompressJobOptions
import com.yasin.mycompress.ui.contract.MaxResolution
import com.yasin.mycompress.ui.contract.QualityPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * Compresses 10 realistic 1080p high-entropy photographic sample images across the 4-worker
 * image pool and measures real device throughput in MB/s.
 */
class DeviceBenchmarkGateway(
    private val context: Context,
    private val imageEngine: ImageCompressionEngine
) : BenchmarkGateway {

    @OptIn(ExperimentalCoroutinesApi::class)
    private val fourWorkerPool = Dispatchers.Default.limitedParallelism(4)

    override suspend fun runTenImageBenchmark(
        turboMode: Boolean,
        quality: Int
    ): BenchmarkResult = withContext(Dispatchers.Default) {
        val benchDir = File(context.cacheDir, "benchmark_${UUID.randomUUID()}").apply { mkdirs() }
        try {
            // Step 1: Prepare 10 realistic camera-like Q96 baseline JPEG files outside timed window
            val sampleFiles = (0 until SAMPLE_COUNT).map { idx ->
                val srcFile = File(benchDir, "sample_$idx.jpg")
                generatePhotographicSampleJpeg(srcFile, seedOffset = idx * 37)
                srcFile
            }
            val totalInputBytes = sampleFiles.sumOf { it.length() }

            val options = CompressJobOptions(
                preset = QualityPreset.CUSTOM,
                quality = quality.coerceIn(1, 100),
                maxResolution = MaxResolution.ORIGINAL,
                turboModeEnabled = turboMode,
                convertPngToWebp = false,
                keepExif = false
            )
            val plan = imageEngine.buildEncodePlan("sample.jpg", "image/jpeg", options)

            // Step 2: Timed 10-image compression + decode verification across 4 parallel workers
            val startNanos = System.nanoTime()
            val outputSizes = coroutineScope {
                sampleFiles.mapIndexed { idx, srcFile ->
                    async(fourWorkerPool) {
                        val outTemp = File(benchDir, "out_$idx.jpg")
                        val res = imageEngine.compressToTempFile(
                            sourceUri = Uri.fromFile(srcFile),
                            plan = plan,
                            options = options,
                            tempOutputFile = outTemp
                        )
                        check(imageEngine.verifyEncodedImage(outTemp)) {
                            "Benchmark output failed decode verification"
                        }
                        res.bytesWritten
                    }
                }.awaitAll()
            }
            val elapsedNanos = (System.nanoTime() - startNanos).coerceAtLeast(1_000_000L)
            val elapsedMillis = elapsedNanos / 1_000_000L
            val totalOutputBytes = outputSizes.sum()

            val inputMegabytes = totalInputBytes.toDouble() / (1024.0 * 1024.0)
            val seconds = elapsedNanos.toDouble() / 1_000_000_000.0
            val mbPerSec = (inputMegabytes / seconds).toFloat()

            val actualEngine = if (!turboMode && MozJpegNative.isNativeLoaded) {
                "MozJPEG JNI"
            } else {
                "Turbo (libjpeg-turbo)"
            }

            BenchmarkResult(
                throughputMbPerSec = mbPerSec,
                engineLabel = actualEngine,
                totalInputBytes = totalInputBytes,
                totalOutputBytes = totalOutputBytes,
                elapsedMillis = elapsedMillis
            )
        } finally {
            benchDir.listFiles()?.forEach { runCatching { it.delete() } }
            runCatching { benchDir.delete() }
        }
    }

    private fun generatePhotographicSampleJpeg(targetFile: File, seedOffset: Int) {
        val width = 1600
        val height = 1200
        val pixels = IntArray(width * height)
        var rng = (0x9E3779B9.toInt() xor seedOffset)
        for (y in 0 until height) {
            val rowOffset = y * width
            val baseR = (y * 210) / height
            val baseB = 235 - (y * 180) / height
            for (x in 0 until width) {
                // Fast xorshift grain + multi-frequency spatial detail to exercise DCT & trellis
                rng = rng xor (rng shl 13)
                rng = rng xor (rng ushr 17)
                rng = rng xor (rng shl 5)
                val grain = (rng and 0x1F) - 16
                val wave = (((x * 3 + y * 5 + seedOffset) and 0x3F) - 32)
                val r = (baseR + wave + grain).coerceIn(0, 255)
                val g = (((x * 190) / width) + (wave / 2) + grain).coerceIn(0, 255)
                val b = (baseB - (wave / 2) + grain).coerceIn(0, 255)
                pixels[rowOffset + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        val bitmap = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
        try {
            BufferedOutputStream(FileOutputStream(targetFile), 64 * 1024).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 96, out)
                out.flush()
            }
        } finally {
            bitmap.recycle()
        }
    }

    private companion object {
        const val SAMPLE_COUNT = 10
    }
}
