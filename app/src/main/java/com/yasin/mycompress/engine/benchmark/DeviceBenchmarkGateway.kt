package com.yasin.mycompress.engine.benchmark

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.yasin.mycompress.diagnostics.CrashReporter
import com.yasin.mycompress.engine.image.ImageCompressionEngine
import com.yasin.mycompress.engine.image.MozJpegNative
import com.yasin.mycompress.ui.contract.BenchmarkGateway
import com.yasin.mycompress.ui.contract.CompressJobOptions
import com.yasin.mycompress.ui.contract.DualBenchmarkResult
import com.yasin.mycompress.ui.contract.MaxResolution
import com.yasin.mycompress.ui.contract.QualityPreset
import kotlinx.coroutines.CancellationException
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
 * Honest dual-engine on-device Benchmark (v0.2):
 * Generates 10 realistic camera-like Q95 photographic JPEGs outside the timed window,
 * then times BOTH:
 *  1) MozJPEG JNI (trellis + progressive Huffman)
 *  2) Turbo Mode (Android libjpeg-turbo SIMD)
 * separately across the 4-worker pool, verifying every output file and returning separate
 * MB/s speeds and measured saving ratios to calibrate the live UI savings estimator.
 */
class DeviceBenchmarkGateway(
    private val context: Context,
    private val imageEngine: ImageCompressionEngine
) : BenchmarkGateway {

    @OptIn(ExperimentalCoroutinesApi::class)
    private val fourWorkerPool = Dispatchers.Default.limitedParallelism(4)

    override suspend fun runDualEngineBenchmark(quality: Int): DualBenchmarkResult =
        withContext(Dispatchers.Default) {
            val benchDir = File(context.cacheDir, "benchmark_${UUID.randomUUID()}").apply { mkdirs() }
            try {
                // Without the native library the "MozJPEG" pass would silently
                // run Turbo and report its numbers as MozJPEG. Fail honestly
                // (the caller shows "benchmark could not complete") instead.
                check(MozJpegNative.isNativeLoaded) {
                    "MozJPEG native library unavailable; benchmark cannot measure it"
                }
                val safeQ = quality.coerceIn(10, 100)
                val sampleFiles = (0 until SAMPLE_COUNT).map { idx ->
                    val srcFile = File(benchDir, "sample_$idx.jpg")
                    generatePhotographicSampleJpeg(srcFile, seedOffset = idx * 41)
                    srcFile
                }
                val totalInputBytes = sampleFiles.sumOf { it.length() }.coerceAtLeast(1L)
                CrashReporter.updateAction("benchmark_dual", "image/jpeg", totalInputBytes)

                val mozPass = runTimedPass(
                    benchDir = benchDir,
                    sampleFiles = sampleFiles,
                    totalInputBytes = totalInputBytes,
                    quality = safeQ,
                    turboMode = false,
                    prefix = "moz"
                )

                val turboPass = runTimedPass(
                    benchDir = benchDir,
                    sampleFiles = sampleFiles,
                    totalInputBytes = totalInputBytes,
                    quality = safeQ,
                    turboMode = true,
                    prefix = "turbo"
                )

                DualBenchmarkResult(
                    mozJpegMbPerSec = mozPass.mbPerSec,
                    mozJpegSavingRatio = mozPass.savingRatio,
                    mozJpegElapsedMs = mozPass.elapsedMs,
                    turboMbPerSec = turboPass.mbPerSec,
                    turboSavingRatio = turboPass.savingRatio,
                    turboElapsedMs = turboPass.elapsedMs,
                    sampleImagesCount = SAMPLE_COUNT
                )
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                CrashReporter.recordNonFatal("DeviceBenchmarkGateway", t)
                throw t
            } finally {
                CrashReporter.updateAction("idle")
                benchDir.listFiles()?.forEach { runCatching { it.delete() } }
                runCatching { benchDir.delete() }
            }
        }

    private data class SinglePassMetrics(
        val mbPerSec: Float,
        val savingRatio: Float,
        val elapsedMs: Long
    )

    private suspend fun runTimedPass(
        benchDir: File,
        sampleFiles: List<File>,
        totalInputBytes: Long,
        quality: Int,
        turboMode: Boolean,
        prefix: String
    ): SinglePassMetrics {
        val options = CompressJobOptions(
            preset = QualityPreset.CUSTOM,
            quality = quality,
            maxResolution = MaxResolution.ORIGINAL,
            turboModeEnabled = turboMode,
            convertPngToWebp = false,
            keepExif = false
        )
        val plan = imageEngine.buildEncodePlan("sample.jpg", "image/jpeg", options)

        val startNanos = System.nanoTime()
        val outputSizes = coroutineScope {
            sampleFiles.mapIndexed { idx, srcFile ->
                async(fourWorkerPool) {
                    val outTemp = File(benchDir, "${prefix}_out_$idx.jpg")
                    try {
                        val res = imageEngine.compressToTempFile(
                            sourceUri = Uri.fromFile(srcFile),
                            plan = plan,
                            options = options,
                            tempOutputFile = outTemp
                        )
                        check(imageEngine.verifyEncodedImage(outTemp)) {
                            "Benchmark output failed decode verification ($prefix #$idx)"
                        }
                        // The pass must have run the engine it claims: a
                        // MozJPEG failure now falls back to Turbo in the
                        // image engine, and that must not be timed/reported
                        // as MozJPEG (or vice versa).
                        val expectedLabel = if (turboMode) "Turbo" else "MozJPEG JNI"
                        check(res.engineLabel.startsWith(expectedLabel)) {
                            "Benchmark pass $prefix ran ${res.engineLabel}, expected $expectedLabel"
                        }
                        res.bytesWritten
                    } finally {
                        runCatching { outTemp.delete() }
                    }
                }
            }.awaitAll()
        }
        val elapsedNanos = (System.nanoTime() - startNanos).coerceAtLeast(1_000_000L)
        val elapsedMs = elapsedNanos / 1_000_000L
        val totalOutputBytes = outputSizes.sum()

        val inputMb = totalInputBytes.toDouble() / (1024.0 * 1024.0)
        val seconds = elapsedNanos.toDouble() / 1_000_000_000.0
        val mbPerSec = (inputMb / seconds).toFloat()
        // No false floor: if the output grew, the ratio is negative and is
        // reported as such (the old coerceIn(0.05f, …) claimed ≥5% saving
        // even when the benchmark output was larger than the input).
        val savingRatio = ((totalInputBytes - totalOutputBytes).toDouble() / totalInputBytes.toDouble())
            .toFloat()
            .coerceAtMost(0.92f)

        return SinglePassMetrics(
            mbPerSec = mbPerSec,
            savingRatio = savingRatio,
            elapsedMs = elapsedMs
        )
    }

    private fun generatePhotographicSampleJpeg(targetFile: File, seedOffset: Int) {
        val width = 1920
        val height = 1440
        val pixels = IntArray(width * height)
        var rng = (0x9E3779B9.toInt() xor seedOffset)
        for (y in 0 until height) {
            val rowOffset = y * width
            val baseR = (y * 210) / height
            val baseB = 235 - (y * 180) / height
            for (x in 0 until width) {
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
                bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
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
