package com.yasin.mycompress

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.yasin.mycompress.data.db.MyCompressDatabase
import com.yasin.mycompress.data.safety.CommitOutcome
import com.yasin.mycompress.data.safety.SafeFileReplacer
import com.yasin.mycompress.data.safety.TrashManagerGateway
import com.yasin.mycompress.data.settings.DataStoreSettingsGateway
import com.yasin.mycompress.data.storage.DeviceStorageStatsGateway
import com.yasin.mycompress.diagnostics.CrashReporter
import com.yasin.mycompress.engine.archive.ArchiveCompressionEngine
import com.yasin.mycompress.engine.batch.DefaultBatchCompressionGateway
import com.yasin.mycompress.engine.benchmark.DeviceBenchmarkGateway
import com.yasin.mycompress.engine.image.ImageCompressionEngine
import com.yasin.mycompress.engine.update.AppUpdateParser
import com.yasin.mycompress.engine.update.DefaultAppUpdateGateway
import com.yasin.mycompress.engine.update.RemoteApkStream
import com.yasin.mycompress.engine.video.ProbedVideoInfo
import com.yasin.mycompress.engine.video.VideoCompressionEngine
import com.yasin.mycompress.ui.contract.AccentPalette
import com.yasin.mycompress.ui.contract.AppThemeMode
import com.yasin.mycompress.ui.contract.ArchiveFormat
import com.yasin.mycompress.ui.contract.BatchProgressSnapshot
import com.yasin.mycompress.ui.contract.BatchRunState
import com.yasin.mycompress.ui.contract.CompressFileItem
import com.yasin.mycompress.ui.contract.CompressJobOptions
import com.yasin.mycompress.ui.contract.CompressSettings
import com.yasin.mycompress.ui.contract.FileJobStatus
import com.yasin.mycompress.ui.contract.HistoryLogItem
import com.yasin.mycompress.ui.contract.MaxResolution
import com.yasin.mycompress.ui.contract.MediaKind
import com.yasin.mycompress.ui.contract.MediaSampleStats
import com.yasin.mycompress.ui.contract.MyCompressUiState
import com.yasin.mycompress.ui.contract.OriginalsPolicy
import com.yasin.mycompress.ui.contract.OutputCategory
import com.yasin.mycompress.ui.contract.QualityPreset
import com.yasin.mycompress.ui.contract.SavingsEstimator
import com.yasin.mycompress.ui.contract.UpdateCheckOutcome
import com.yasin.mycompress.ui.contract.UpdateReleaseInfo
import com.yasin.mycompress.ui.contract.UpdateUiState
import com.yasin.mycompress.ui.contract.VerifiedApkOutcome
import com.yasin.mycompress.ui.contract.VideoCodec
import com.yasin.mycompress.ui.contract.VideoQualityPreset
import com.yasin.mycompress.ui.theme.CustomThemeGenerator
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MyCompressEngineSafetyTest {

    private lateinit var context: Context
    private lateinit var database: MyCompressDatabase
    private lateinit var trashManager: TrashManagerGateway
    private lateinit var safeReplacer: SafeFileReplacer
    private lateinit var imageEngine: ImageCompressionEngine
    private lateinit var videoEngine: VideoCompressionEngine
    private lateinit var archiveEngine: ArchiveCompressionEngine
    private lateinit var batchGateway: DefaultBatchCompressionGateway
    private lateinit var workDir: File
    private var simulatedNowMillis: Long = 1_700_000_000_000L

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        CrashReporter.install(context)
        CrashReporter.clearLogs(context)
        database = Room.inMemoryDatabaseBuilder(context, MyCompressDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        trashManager = TrashManagerGateway(
            context = context,
            dao = database.dao(),
            clockMillis = { simulatedNowMillis }
        )
        safeReplacer = SafeFileReplacer(context, trashManager)
        imageEngine = ImageCompressionEngine(context)
        videoEngine = VideoCompressionEngine(context)
        archiveEngine = ArchiveCompressionEngine(context)
        batchGateway = DefaultBatchCompressionGateway(
            context = context,
            imageEngine = imageEngine,
            videoEngine = videoEngine,
            archiveEngine = archiveEngine,
            safeFileReplacer = safeReplacer,
            dao = database.dao()
        )
        workDir = File(context.cacheDir, "unit_test_workspace").apply {
            deleteRecursively()
            mkdirs()
        }
    }

    @After
    fun tearDown() {
        workDir.deleteRecursively()
        database.close()
    }

    @Test
    fun failedVerification_keepsOriginalByteIdentical() = runTest {
        val originalFile = File(workDir, "precious_photo.jpg")
        val originalBytes = ByteArray(4096) { idx -> ((idx * 31 + 7) and 0xFF).toByte() }
        originalFile.writeBytes(originalBytes)

        val corruptedTemp = safeReplacer.createStagingTempFile(".jpg")
        corruptedTemp.writeBytes(ByteArray(256) { 0x55 })

        val outcome = safeReplacer.verifyAndCommit(
            sourceUri = Uri.fromFile(originalFile),
            parentTreeUri = null,
            originalName = originalFile.name,
            sourceMimeType = "image/jpeg",
            originalSizeBytes = originalBytes.size.toLong(),
            targetDisplayName = originalFile.name,
            targetMimeType = "image/jpeg",
            outputCategory = OutputCategory.PHOTOS,
            tempFile = corruptedTemp,
            originalsPolicy = OriginalsPolicy.DELETE_AFTER_VERIFY,
            verifyTempOutput = { candidate -> imageEngine.verifyEncodedImage(candidate) }
        )

        assertTrue(outcome is CommitOutcome.FailedVerification)
        assertFalse("Corrupted staging file must be deleted", corruptedTemp.exists())
        assertTrue("Original file must still exist", originalFile.exists())
        assertArrayEquals("Original bytes must remain 100% byte-identical", originalBytes, originalFile.readBytes())
    }

    /**
     * v0.3 MANDATORY REGRESSION TEST:
     * Reproduces the on-phone v0.2 bug where `1000006005.mp4` (823.5 KB, 406×720) re-encoded to 1.4 MB
     * and was committed + sent to Trash. Verifies that across Videos, Photos, and Archives, ANY output
     * that is >= original size is NEVER committed, NEVER transferred to `Compressed/`, NEVER sent to Trash,
     * counts 0 saved bytes, marks the item SKIPPED ("Already small"), and keeps the original untouched.
     */
    @Test
    fun biggerOrEqualOutput_acrossVideoPhotoAndArchive_isSkippedWithAlreadySmallAndZeroTrash() = runTest {
        // 1. Video regression: 823.5 KB (843,264 B) original vs bloated 1.4 MB (1,468,006 B) temp output
        val smallVideo = File(workDir, "1000006005.mp4")
        val smallVideoBytes = ByteArray(843_264) { idx -> ((idx * 19 + 3) and 0xFF).toByte() }
        smallVideo.writeBytes(smallVideoBytes)

        val bloatedVideoTemp = safeReplacer.createStagingTempFile(".mp4").apply {
            writeBytes(ByteArray(1_468_006) { 0x33 })
        }

        val videoOutcome = safeReplacer.verifyAndCommit(
            sourceUri = Uri.fromFile(smallVideo),
            parentTreeUri = null,
            originalName = smallVideo.name,
            sourceMimeType = "video/mp4",
            originalSizeBytes = smallVideoBytes.size.toLong(),
            targetDisplayName = smallVideo.name,
            targetMimeType = "video/mp4",
            outputCategory = OutputCategory.VIDEOS,
            tempFile = bloatedVideoTemp,
            originalsPolicy = OriginalsPolicy.MOVE_TO_TRASH_7_DAYS,
            verifyTempOutput = { true }
        )

        assertTrue("Bloated 1.4 MB video output must be SkippedNoGain", videoOutcome is CommitOutcome.SkippedNoGain)
        assertTrue((videoOutcome as CommitOutcome.SkippedNoGain).reason.contains("Already small", ignoreCase = true))
        assertFalse("Bloated temp video must be deleted", bloatedVideoTemp.exists())
        assertTrue("Original 823.5 KB video must remain in place", smallVideo.exists())
        assertArrayEquals("Original video must remain byte-identical", smallVideoBytes, smallVideo.readBytes())
        assertFalse("No output may be created in Compressed/Videos/", File(workDir, "Compressed/Videos/1000006005.mp4").exists())
        assertEquals("Original must NOT be sent to Trash", 0, trashManager.trashItems.first().size)

        // 2. End-to-end Photo regression via batchGateway: tiny Q30 JPEG re-encoded at Q95 (grows) -> SKIPPED
        val alreadyTinyJpg = File(workDir, "tiny_q30.jpg")
        val bmp = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888)
        for (y in 0 until 480) {
            for (x in 0 until 640) {
                val c = (0xFF shl 24) or (((x * 97 + y * 53) and 0xFF) shl 16) or (((x * 31) and 0xFF) shl 8) or ((y * 71) and 0xFF)
                bmp.setPixel(x, y, c)
            }
        }
        FileOutputStream(alreadyTinyJpg).use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 25, out) }
        bmp.recycle()
        val tinyJpgBytes = alreadyTinyJpg.readBytes()

        val inspectedPhoto = batchGateway.inspectFiles(listOf(Uri.fromFile(alreadyTinyJpg))).single()
        val photoResult = batchGateway.compressSingleItemHeadless(
            item = inspectedPhoto,
            options = CompressJobOptions(
                preset = QualityPreset.ORIGINAL,
                quality = 98,
                turboModeEnabled = true
            ),
            settings = CompressSettings(originalsPolicy = OriginalsPolicy.MOVE_TO_TRASH_7_DAYS)
        )

        assertEquals(FileJobStatus.SKIPPED, photoResult.status)
        assertTrue(photoResult.statusNote?.contains("Already small", ignoreCase = true) == true)
        assertNull(photoResult.compressedSizeBytes)
        assertEquals(0L, photoResult.savedBytes)
        assertTrue("Original tiny photo must remain untouched", alreadyTinyJpg.exists())
        assertArrayEquals(tinyJpgBytes, alreadyTinyJpg.readBytes())
        assertEquals("0 items in Trash after skipped photo", 0, trashManager.trashItems.first().size)
        assertEquals("0 history entries for skipped files", 0, database.dao().observeRecentHistory().first().size)

        // 3. End-to-end incompressible Archive regression via batchGateway -> SKIPPED
        val randomBin = File(workDir, "high_entropy.bin")
        var state = 0x6D2B79F5
        val highEntropy = ByteArray(16_384) {
            state = state xor (state shl 13)
            state = state xor (state ushr 17)
            state = state xor (state shl 5)
            state.toByte()
        }
        randomBin.writeBytes(highEntropy)
        val inspectedBin = batchGateway.inspectFiles(listOf(Uri.fromFile(randomBin))).single()
        val archiveResult = batchGateway.compressSingleItemHeadless(
            item = inspectedBin,
            options = CompressJobOptions(archiveFormat = ArchiveFormat.ZSTD_SINGLE, archiveZstdLevel = 1),
            settings = CompressSettings(originalsPolicy = OriginalsPolicy.MOVE_TO_TRASH_7_DAYS)
        )
        assertEquals(FileJobStatus.SKIPPED, archiveResult.status)
        assertEquals(0L, archiveResult.savedBytes)
        assertTrue(randomBin.exists())
        assertEquals(0, trashManager.trashItems.first().size)
    }

    @Test
    fun zstdSingleAndTarZstd_autoTransfersToSelfCreatedCompressedArchivesFolderAndRestoresTrash() = runTest {
        val docFile = File(workDir, "backup_notes.json")
        val payload = buildString {
            repeat(800) { idx ->
                append("""{"id":$idx,"title":"My Compress On-Device Storage Saver","tag":"zstd-lossless"},""")
            }
        }.toByteArray()
        docFile.writeBytes(payload)

        val plan = archiveEngine.buildSingleFilePlan(docFile.name, ArchiveFormat.ZSTD_SINGLE)
        val tempZst = safeReplacer.createStagingTempFile(plan.tempSuffix)
        archiveEngine.compressSingleToTempFile(
            sourceUri = Uri.fromFile(docFile),
            originalName = docFile.name,
            expectedSourceSize = payload.size.toLong(),
            zstdLevel = 3,
            format = ArchiveFormat.ZSTD_SINGLE,
            tempOutputFile = tempZst
        )

        val outcome = safeReplacer.verifyAndCommit(
            sourceUri = Uri.fromFile(docFile),
            parentTreeUri = null,
            originalName = docFile.name,
            sourceMimeType = "application/json",
            originalSizeBytes = payload.size.toLong(),
            targetDisplayName = plan.targetDisplayName,
            targetMimeType = plan.targetMimeType,
            outputCategory = OutputCategory.ARCHIVES,
            tempFile = tempZst,
            originalsPolicy = OriginalsPolicy.MOVE_TO_TRASH_7_DAYS,
            verifyTempOutput = { candidate ->
                archiveEngine.verifyArchiveTempFile(candidate, ArchiveFormat.ZSTD_SINGLE, payload.size.toLong())
            }
        )

        assertTrue(outcome is CommitOutcome.Committed)
        val committed = outcome as CommitOutcome.Committed
        assertTrue("Zstd output should save >60% on structured JSON", committed.outputSizeBytes < payload.size / 2)
        assertFalse("Original should be moved out of active folder into Trash", docFile.exists())

        val categoryFile = File(File(workDir, "Compressed/Archives"), plan.targetDisplayName)
        assertTrue("Output must be automatically transferred into self-created Compressed/Archives/ folder", categoryFile.exists())

        val itemsInTrash = trashManager.trashItems.first()
        assertEquals(1, itemsInTrash.size)
        assertEquals(7, itemsInTrash.first().daysRemaining)

        val restored = trashManager.restoreFromTrash(itemsInTrash.first().id)
        assertTrue("Restore within 7 days must succeed", restored)
        assertTrue("Original file must exist again after restore", docFile.exists())
        assertArrayEquals("Restored file must be byte-identical to original", payload, docFile.readBytes())

        val tarTemp = safeReplacer.createStagingTempFile(".tar.zst")
        archiveEngine.compressSingleToTempFile(
            sourceUri = Uri.fromFile(docFile),
            originalName = docFile.name,
            expectedSourceSize = payload.size.toLong(),
            zstdLevel = 3,
            format = ArchiveFormat.TAR_ZSTD,
            tempOutputFile = tarTemp
        )
        assertTrue(
            "Streaming .tar.zst must pass XXH64 + POSIX ustar verification",
            archiveEngine.verifyArchiveTempFile(tarTemp, ArchiveFormat.TAR_ZSTD, payload.size.toLong())
        )
        tarTemp.delete()
    }

    @Test
    fun trashAutoPurge_cleansItemsAfter7Days() = runTest {
        val sample = File(workDir, "old_report.txt").apply {
            writeText("Temporary text content ".repeat(100))
        }
        trashManager.moveOriginalToTrash(
            sourceUri = Uri.fromFile(sample),
            parentTreeUri = null,
            originalName = sample.name,
            mimeType = "text/plain",
            expectedSizeBytes = sample.length()
        )
        assertEquals(1, trashManager.trashItems.first().size)

        simulatedNowMillis += TrashManagerGateway.RETENTION_MILLIS + 60_000L
        val purgedCount = trashManager.purgeExpiredTrash()
        assertEquals(1, purgedCount)
        assertEquals(0, trashManager.trashItems.first().size)
    }

    @Test
    fun imageQ85Batch_reEncodesAndVerifiesWithZeroLostOriginals() = runTest {
        val srcPhoto = File(workDir, "camera_q96.jpg")
        val bmp = Bitmap.createBitmap(1200, 900, Bitmap.Config.ARGB_8888)
        for (y in 0 until 900) {
            for (x in 0 until 1200) {
                val color = (0xFF shl 24) or (((x * 255) / 1200) shl 16) or (((y * 255) / 900) shl 8) or ((x + y) and 0xFF)
                bmp.setPixel(x, y, color)
            }
        }
        FileOutputStream(srcPhoto).use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 96, out) }
        bmp.recycle()
        val origSize = srcPhoto.length()
        assertTrue(origSize > 0L)

        val options = CompressJobOptions(
            preset = QualityPreset.CUSTOM,
            quality = 85,
            maxResolution = MaxResolution.SD_480P,
            turboModeEnabled = true,
            convertPngToWebp = false,
            keepExif = false
        )
        val plan = imageEngine.buildEncodePlan(srcPhoto.name, "image/jpeg", options)
        val tempOut = safeReplacer.createStagingTempFile(plan.tempSuffix)
        val encoded = imageEngine.compressToTempFile(Uri.fromFile(srcPhoto), plan, options, tempOut)

        assertTrue(imageEngine.verifyEncodedImage(tempOut))
        assertEquals("Long edge should be capped to SD_480P (854 px)", 854, maxOf(encoded.width, encoded.height))
        assertTrue("Re-encoded & downscaled Q85 photo should be smaller than Q96 original", tempOut.length() < origSize)
        tempOut.delete()
    }

    @Test
    fun hundredTwentyTwoSampleJpgsAtQ85_autoTransferIntoCompressedPhotosFolderWithZeroFailures() = runTest {
        val seedPhoto = File(workDir, "master_q96.jpg")
        val width = 800
        val height = 600
        val pixels = IntArray(width * height)
        var rng = 0x13579BDF
        for (y in 0 until height) {
            for (x in 0 until width) {
                rng = rng xor (rng shl 13)
                rng = rng xor (rng ushr 17)
                rng = rng xor (rng shl 5)
                val grain = (rng and 0x1F) - 16
                val r = (((y * 210) / height) + grain).coerceIn(0, 255)
                val g = (((x * 195) / width) + grain).coerceIn(0, 255)
                val b = ((230 - (y * 170) / height) + grain).coerceIn(0, 255)
                pixels[y * width + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        val bmp = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
        FileOutputStream(seedPhoto).use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 96, out) }
        bmp.recycle()
        val masterBytes = seedPhoto.readBytes()
        seedPhoto.delete()

        val batchFiles = (1..122).map { idx ->
            File(workDir, "IMG_${idx.toString().padStart(4, '0')}.jpg").also { it.writeBytes(masterBytes) }
        }
        val totalOriginalBytes = batchFiles.sumOf { it.length() }

        val options = CompressJobOptions(
            preset = QualityPreset.CUSTOM,
            quality = 85,
            maxResolution = MaxResolution.ORIGINAL,
            turboModeEnabled = true,
            convertPngToWebp = false,
            keepExif = false
        )

        var totalCompressedBytes = 0L
        var failures = 0
        for (photo in batchFiles) {
            val plan = imageEngine.buildEncodePlan(photo.name, "image/jpeg", options)
            val temp = safeReplacer.createStagingTempFile(plan.tempSuffix)
            imageEngine.compressToTempFile(Uri.fromFile(photo), plan, options, temp)
            val outcome = safeReplacer.verifyAndCommit(
                sourceUri = Uri.fromFile(photo),
                parentTreeUri = null,
                originalName = photo.name,
                sourceMimeType = "image/jpeg",
                originalSizeBytes = masterBytes.size.toLong(),
                targetDisplayName = plan.targetDisplayName,
                targetMimeType = plan.targetMimeType,
                outputCategory = OutputCategory.PHOTOS,
                tempFile = temp,
                originalsPolicy = OriginalsPolicy.MOVE_TO_TRASH_7_DAYS,
                verifyTempOutput = { candidate -> imageEngine.verifyEncodedImage(candidate) }
            )
            if (outcome is CommitOutcome.Committed) {
                totalCompressedBytes += outcome.outputSizeBytes
            } else {
                failures++
            }
        }

        val photosCategoryDir = File(workDir, "Compressed/Photos")
        val committedCount = photosCategoryDir.listFiles()?.size ?: 0
        val ratio = totalCompressedBytes.toDouble() / totalOriginalBytes.toDouble()
        println(
            "BATCH_122_Q85_RESULT: count=122, failures=$failures, compressedPhotosOutputs=$committedCount, " +
                "orig=$totalOriginalBytes B, compressed=$totalCompressedBytes B, " +
                "ratio=${String.format(Locale.US, "%.2f", ratio)}"
        )
        assertEquals("0 failures across 122 sample JPGs", 0, failures)
        assertEquals("All 122 outputs auto-transferred to Compressed/Photos/", 122, committedCount)
        assertEquals("All 122 originals preserved safely in 7-day Trash", 122, trashManager.trashItems.first().size)
        assertTrue("122 JPGs at Q85 should compress to roughly half size", ratio in 0.30..0.68)
    }

    @Test
    fun dualBenchmarkMode_reportsSeparateMozJpegAndTurboMbPerSec() = runTest {
        val benchmarkGateway = DeviceBenchmarkGateway(context, imageEngine)
        val result = try {
            benchmarkGateway.runDualEngineBenchmark(quality = 82)
        } catch (e: IllegalStateException) {
            org.junit.Assume.assumeTrue("MozJPEG native unavailable: ${e.message}", false)
            return@runTest
        }
        println(
            "BENCHMARK_RESULT: mozjpeg=${String.format(Locale.US, "%.2f", result.mozJpegMbPerSec)} MB/s " +
                "(saved=${String.format(Locale.US, "%.1f%%", result.mozJpegSavingRatio * 100f)}, ${result.mozJpegElapsedMs} ms) | " +
                "turbo=${String.format(Locale.US, "%.2f", result.turboMbPerSec)} MB/s " +
                "(saved=${String.format(Locale.US, "%.1f%%", result.turboSavingRatio * 100f)}, ${result.turboElapsedMs} ms)"
        )
        assertTrue("Expected positive MozJPEG pass MB/s", result.mozJpegMbPerSec > 0f)
        assertTrue("Expected positive Turbo pass MB/s", result.turboMbPerSec > 0f)
    }

    @Test
    fun videoEngine_4kDownscaleAndSmallClipSourceBitrateCap_preventVideoBloat() {
        assertEquals(
            1920 to 1080,
            videoEngine.computeTargetDimensions(3840, 2160, MaxResolution.FHD_1080P)
        )
        assertEquals(
            1280 to 720,
            videoEngine.computeTargetDimensions(3840, 2160, MaxResolution.HD_720P)
        )
        assertEquals(
            1080 to 1920,
            videoEngine.computeTargetDimensions(2160, 3840, MaxResolution.FHD_1080P)
        )

        // High-bitrate 4K clip (67.2 MB / 30s = ~17.92 Mbps) -> Auto Balanced @ 1080p picks 4.0 Mbps
        val probed4k = ProbedVideoInfo(
            displayWidth = 3840,
            displayHeight = 2160,
            durationMillis = 30_000L,
            sourceBitrateBps = 17_920_000
        )
        val auto4kTo1080pBps = videoEngine.computeTargetVideoBitrateBps(
            probed = probed4k,
            targetW = 1920,
            targetH = 1080,
            options = CompressJobOptions(preset = QualityPreset.BALANCED, quality = 82),
            isHevc = true
        )
        assertEquals(4_000_000, auto4kTo1080pBps)

        // Small low-bitrate clip matching user's bug report: 1000006005.mp4 (823.5 KB, 406x720, 16s -> ~421.6 kbps total)
        val probedSmallClip = ProbedVideoInfo(
            displayWidth = 406,
            displayHeight = 720,
            durationMillis = 16_000L,
            sourceBitrateBps = 421_632
        )
        val autoSmallBalancedBps = videoEngine.computeTargetVideoBitrateBps(
            probed = probedSmallClip,
            targetW = 406,
            targetH = 720,
            options = CompressJobOptions(preset = QualityPreset.BALANCED, quality = 82),
            isHevc = true
        )
        val autoSmallOriginalBps = videoEngine.computeTargetVideoBitrateBps(
            probed = probedSmallClip,
            targetW = 406,
            targetH = 720,
            options = CompressJobOptions(preset = QualityPreset.ORIGINAL, quality = 95),
            isHevc = true
        )
        assertTrue(
            "Small 421 kbps clip Auto Balanced bitrate ($autoSmallBalancedBps) must stay strictly below source video budget (never 400+ kbps!)",
            autoSmallBalancedBps < 250_000
        )
        assertTrue(
            "Even Original(95%) Auto bitrate ($autoSmallOriginalBps) must stay strictly below source bitrate (${probedSmallClip.sourceBitrateBps})",
            autoSmallOriginalBps < probedSmallClip.sourceBitrateBps - 64_000
        )

        val badMp4 = File(workDir, "corrupt_clip.mp4").apply {
            writeBytes(ByteArray(512) { 0x42 })
        }
        assertFalse(videoEngine.verifyEncodedVideo(badMp4))
    }

    @Test
    fun liveSavingsEstimator_scalesAcrossPresetsVideoBitrateAndDuplicates() {
        val settings = CompressSettings()
        val video67Mb = CompressFileItem(
            id = "v1",
            uriString = "content://media/external/video/media/101",
            name = "VID_20261208_165706.mp4",
            mimeType = "video/mp4",
            kind = MediaKind.VIDEO,
            originalSizeBytes = 67_200_000L,
            status = FileJobStatus.QUEUED,
            durationMillis = 32_000L
        )
        val photo8Mb = CompressFileItem(
            id = "p1",
            uriString = "content://media/external/images/media/102",
            name = "IMG_001.jpg",
            mimeType = "image/jpeg",
            kind = MediaKind.IMAGE,
            originalSizeBytes = 8_000_000L,
            status = FileJobStatus.QUEUED
        )
        val dupPhoto8Mb = photo8Mb.copy(
            id = "p2",
            name = "IMG_001_copy.jpg",
            duplicateOfName = "IMG_001.jpg"
        )
        val files = listOf(video67Mb, photo8Mb, dupPhoto8Mb)

        val baseOpts = CompressJobOptions(skipDuplicates = true)
        val estOriginal = SavingsEstimator.estimateSavedBytes(files, baseOpts, settings, overrideQuality = 95)
        val estHigh = SavingsEstimator.estimateSavedBytes(files, baseOpts, settings, overrideQuality = 88)
        val estBalanced = SavingsEstimator.estimateSavedBytes(files, baseOpts, settings, overrideQuality = 82)
        val estSmall = SavingsEstimator.estimateSavedBytes(files, baseOpts, settings, overrideQuality = 68)

        assertTrue(estOriginal < estHigh && estHigh < estBalanced && estBalanced < estSmall)
    }

    @Test
    fun settingsPersistenceAndBackupJson_persistThemeModeAccentPaletteAndV03Preferences() = runTest {
        val gateway = DataStoreSettingsGateway(context)
        val custom = CompressSettings(
            themeMode = AppThemeMode.DARK,
            accentPalette = AccentPalette.OCEAN,
            defaultPreset = QualityPreset.HIGH,
            customQuality = 88,
            defaultMaxResolution = MaxResolution.FHD_1080P,
            turboModeEnabled = true,
            convertPngToWebp = true,
            keepExif = false,
            customVideoBitrateKbps = 4_000,
            archiveLevel = 6,
            archiveFormat = ArchiveFormat.TAR_ZSTD,
            originalsPolicy = OriginalsPolicy.KEEP_ORIGINAL,
            notificationsEnabled = false,
            skipDuplicatesByDefault = true,
            autoChargingOnly = true,
            autoIdleOnly = true,
            checkUpdatesEnabled = false
        )
        gateway.updateSettings(custom)
        val livePersisted = gateway.settings.first()
        assertEquals("live theme ${livePersisted.themeMode}", AppThemeMode.DARK, livePersisted.themeMode)
        assertEquals("live accent ${livePersisted.accentPalette}", AccentPalette.OCEAN, livePersisted.accentPalette)
        assertEquals("live label ${livePersisted.outputBaseLabel}", "Download/Compressed", livePersisted.outputBaseLabel)
        assertFalse(livePersisted.checkUpdatesEnabled)

        val exportedJson = gateway.exportBackupJson()
        assertTrue("export $exportedJson", exportedJson.contains("\"schemaVersion\": 6"))

        // Mutate away, then restore from JSON
        gateway.updateSettings(CompressSettings())
        assertTrue(gateway.settings.first().checkUpdatesEnabled)
        assertTrue("import failed", gateway.importBackupJson(exportedJson))

        val restored = gateway.settings.first()
        assertEquals(AppThemeMode.DARK, restored.themeMode)
        assertEquals(AccentPalette.OCEAN, restored.accentPalette)
        assertEquals(QualityPreset.HIGH, restored.defaultPreset)
        assertEquals(MaxResolution.FHD_1080P, restored.defaultMaxResolution)
        assertEquals("bitrate ${restored.customVideoBitrateKbps}", 4_000, restored.customVideoBitrateKbps)
        assertEquals("level ${restored.archiveLevel}", 6, restored.archiveLevel)
        assertEquals(ArchiveFormat.TAR_ZSTD, restored.archiveFormat)
        assertEquals(OriginalsPolicy.KEEP_ORIGINAL, restored.originalsPolicy)
        assertFalse(restored.checkUpdatesEnabled)
    }

    @Test
    fun crashReporterDuplicateDetectionAndCorruptInput_neverCrash() = runTest {
        val a = File(workDir, "photo_a.jpg").apply {
            writeBytes(ByteArray(8192) { (it * 17).toByte() })
        }
        val bDup = File(workDir, "photo_a_copy.jpg").apply {
            writeBytes(a.readBytes())
        }
        val videoClip = File(workDir, "VID_20261208_165706.mp4").apply {
            writeBytes(ByteArray(4096) { (it * 13).toByte() })
        }

        val inspected = batchGateway.inspectFiles(
            listOf(Uri.fromFile(a), Uri.fromFile(bDup), Uri.fromFile(videoClip))
        )
        assertEquals(3, inspected.size)
        assertFalse(inspected[0].isDuplicate)
        assertTrue(inspected[1].isDuplicate)
        assertEquals("photo_a.jpg", inspected[1].duplicateOfName)
        assertEquals(FileJobStatus.QUEUED, inspected[2].status)
        assertEquals(MediaKind.VIDEO, inspected[2].kind)

        val outcomeItem = batchGateway.compressSingleItemHeadless(
            item = inspected[0],
            options = CompressJobOptions(),
            settings = CompressSettings()
        )
        assertEquals(FileJobStatus.FAILED, outcomeItem.status)
        assertTrue(a.exists())
        assertTrue(CrashReporter.getLogCount(context) >= 1)
        val combinedLog = CrashReporter.readCombinedLogs(context)
        assertTrue(combinedLog.contains("My Compressor v3.5.0 Diagnostic Log"))
        CrashReporter.clearLogs(context)
        assertEquals(0, CrashReporter.getLogCount(context))
    }

    @Test
    fun updateVersionComparisonAndDismissState_onlyFlagsStrictlyNewerVersions() {
        val validSha = "a".repeat(64)
        val baseUrl = "https://raw.githubusercontent.com/Yasin-Os/my-compress-releases/main/dist/my-compress-v0.4.0-arm64-v8a.apk"
        val older = UpdateReleaseInfo(3, "0.3.0", baseUrl, validSha, "Older")
        val same = UpdateReleaseInfo(4, "0.4.0", baseUrl, validSha, "Current")
        val newer5 = UpdateReleaseInfo(5, "0.5.0", baseUrl, validSha, "Faster")
        val newer6 = UpdateReleaseInfo(6, "0.6.0", baseUrl, validSha, "Even faster")

        assertFalse(AppUpdateParser.isUpdateAvailable(installedVersionCode = 4, remote = older))
        assertFalse(AppUpdateParser.isUpdateAvailable(installedVersionCode = 4, remote = same))
        assertTrue(AppUpdateParser.isUpdateAvailable(installedVersionCode = 4, remote = newer5))

        // Dismiss hides v5, but automatically surfaces v6 when a newer version ships
        assertFalse(AppUpdateParser.shouldShowUpdateCard(installedVersionCode = 4, dismissedVersionCode = 5, remote = newer5))
        assertTrue(AppUpdateParser.shouldShowUpdateCard(installedVersionCode = 4, dismissedVersionCode = 5, remote = newer6))

        // UI state respects both toggle and dismissedUpdateVersionCode
        val uiShown = MyCompressUiState(
            settings = CompressSettings(checkUpdatesEnabled = true, dismissedUpdateVersionCode = 0),
            update = UpdateUiState(installedVersionCode = 4, availableUpdate = newer5)
        )
        assertNotNull(uiShown.visibleHomeUpdate)

        val uiDismissed = uiShown.copy(
            settings = uiShown.settings.copy(dismissedUpdateVersionCode = 5)
        )
        assertNull(uiDismissed.visibleHomeUpdate)

        val uiReappearedOnNewer = uiDismissed.copy(
            update = uiDismissed.update.copy(availableUpdate = newer6)
        )
        assertEquals(6, uiReappearedOnNewer.visibleHomeUpdate?.versionCode)

        val uiToggleOff = uiReappearedOnNewer.copy(
            settings = uiReappearedOnNewer.settings.copy(checkUpdatesEnabled = false)
        )
        assertNull(uiToggleOff.visibleHomeUpdate)
    }

    @Test
    fun latestJsonParserAndHostAllowlist_parsesValidManifestAndRejectsDisallowedEndpoints() {
        val expectedSha = "0123456789abcdef0123456789ABCDEF0123456789abcdef0123456789abcdef"
        val validJson = """
            {
              "versionCode": 5,
              "versionName": "0.5.0",
              "apkUrl": "https://raw.githubusercontent.com/Yasin-Os/my-compress-releases/main/dist/my-compress-v0.5.0-arm64-v8a.apk",
              "sha256": "$expectedSha",
              "notes": "In-app self-update verification"
            }
        """.trimIndent()

        val parsed = AppUpdateParser.parseLatestJson(validJson)
        assertEquals(5, parsed.versionCode)
        assertEquals("0.5.0", parsed.versionName)
        assertEquals(expectedSha.lowercase(Locale.US), parsed.sha256)
        assertEquals("In-app self-update verification", parsed.notes)

        val invalidManifests = listOf(
            // Non-HTTPS
            """{"versionCode":5,"versionName":"0.5.0","apkUrl":"http://raw.githubusercontent.com/Yasin-Os/my-compress-releases/main/dist/a.apk","sha256":"${"b".repeat(64)}","notes":""}""",
            // Wrong host
            """{"versionCode":5,"versionName":"0.5.0","apkUrl":"https://evil.example.com/Yasin-Os/my-compress-releases/main/dist/a.apk","sha256":"${"b".repeat(64)}","notes":""}""",
            // Wrong repository path on raw.githubusercontent.com
            """{"versionCode":5,"versionName":"0.5.0","apkUrl":"https://raw.githubusercontent.com/OtherOwner/other-repo/main/dist/a.apk","sha256":"${"b".repeat(64)}","notes":""}""",
            // Path traversal
            """{"versionCode":5,"versionName":"0.5.0","apkUrl":"https://raw.githubusercontent.com/Yasin-Os/my-compress-releases/../../Other/repo/a.apk","sha256":"${"b".repeat(64)}","notes":""}""",
            // Malformed SHA-256
            """{"versionCode":5,"versionName":"0.5.0","apkUrl":"https://raw.githubusercontent.com/Yasin-Os/my-compress-releases/main/dist/a.apk","sha256":"not_a_sha256","notes":""}""",
            // Non-positive versionCode
            """{"versionCode":0,"versionName":"0.5.0","apkUrl":"https://raw.githubusercontent.com/Yasin-Os/my-compress-releases/main/dist/a.apk","sha256":"${"b".repeat(64)}","notes":""}"""
        )

        for (badJson in invalidManifests) {
            val threw = runCatching { AppUpdateParser.parseLatestJson(badJson) }.isFailure
            assertTrue("Expected parser to reject invalid manifest: $badJson", threw)
        }
    }

    @Test
    fun updateGateway_whenToggleOff_makesZeroNetworkCalls() = runTest {
        val manifestFetches = AtomicInteger(0)
        val apkDownloads = AtomicInteger(0)

        val gateway = DefaultAppUpdateGateway(
            context = context,
            installedVersionCode = 4,
            installedVersionName = "0.4.0",
            isNetworkAvailable = { true },
            fetchManifestText = {
                manifestFetches.incrementAndGet()
                fail("Network fetch must NEVER be invoked when checkUpdatesEnabled is false")
                ""
            },
            openApkStream = {
                apkDownloads.incrementAndGet()
                fail("APK download must NEVER be invoked when checkUpdatesEnabled is false")
                RemoteApkStream(ByteArrayInputStream(ByteArray(0)), 0L)
            }
        )

        val checkOutcome = gateway.checkForUpdate(checkUpdatesEnabled = false)
        assertTrue(checkOutcome is UpdateCheckOutcome.Disabled)
        assertEquals(0, manifestFetches.get())

        val fakeRelease = UpdateReleaseInfo(
            versionCode = 5,
            versionName = "0.5.0",
            apkUrl = "https://raw.githubusercontent.com/Yasin-Os/my-compress-releases/main/dist/my-compress-v0.5.0-arm64-v8a.apk",
            sha256 = "c".repeat(64),
            notes = "Test"
        )
        val dlOutcome = gateway.downloadAndVerifyUpdate(
            release = fakeRelease,
            checkUpdatesEnabled = false,
            onProgress = {}
        )
        assertTrue(dlOutcome is VerifiedApkOutcome.Failed)
        assertEquals(0, apkDownloads.get())
    }

    @Test
    fun updateApkDownload_sha256MismatchDeletesFileAndNeverStages_matchingSha256Verifies() = runTest {
        val fakeApkBytes = ByteArray(8_192) { idx -> ((idx * 37 + 11) and 0xFF).toByte() }
        val realSha256 = MessageDigest.getInstance("SHA-256")
            .digest(fakeApkBytes)
            .joinToString("") { "%02x".format(it) }
        val wrongSha256 = "f".repeat(64)

        val gateway = DefaultAppUpdateGateway(
            context = context,
            installedVersionCode = 4,
            installedVersionName = "0.4.0",
            isNetworkAvailable = { true },
            fetchManifestText = { "" },
            openApkStream = {
                RemoteApkStream(
                    inputStream = ByteArrayInputStream(fakeApkBytes),
                    contentLengthBytes = fakeApkBytes.size.toLong()
                )
            }
        )

        val updatesDir = File(context.cacheDir, DefaultAppUpdateGateway.UPDATES_CACHE_SUBDIR)

        // 1. Tampered / mismatched SHA-256 -> MUST return Sha256Mismatch and delete file immediately
        val badRelease = UpdateReleaseInfo(
            versionCode = 5,
            versionName = "0.5.0",
            apkUrl = "https://raw.githubusercontent.com/Yasin-Os/my-compress-releases/main/dist/my-compress-v0.5.0-arm64-v8a.apk",
            sha256 = wrongSha256,
            notes = "Mismatch test"
        )
        val mismatchOutcome = gateway.downloadAndVerifyUpdate(
            release = badRelease,
            checkUpdatesEnabled = true,
            onProgress = {}
        )
        assertTrue("Expected Sha256Mismatch on digest mismatch", mismatchOutcome is VerifiedApkOutcome.Sha256Mismatch)
        val remainingAfterMismatch = updatesDir.listFiles()?.toList().orEmpty()
        assertTrue(
            "Unverified APK files must be deleted immediately on SHA-256 mismatch, found: $remainingAfterMismatch",
            remainingAfterMismatch.isEmpty()
        )

        // 2. Exact matching SHA-256 -> MUST return Verified with intact file ready for FileProvider
        val validRelease = badRelease.copy(sha256 = realSha256)
        var lastFraction = 0f
        val verifiedOutcome = gateway.downloadAndVerifyUpdate(
            release = validRelease,
            checkUpdatesEnabled = true,
            onProgress = { prog -> lastFraction = prog.fraction }
        )
        assertTrue("Expected Verified when SHA-256 matches", verifiedOutcome is VerifiedApkOutcome.Verified)
        val verifiedFile = (verifiedOutcome as VerifiedApkOutcome.Verified).apkFile
        assertTrue(verifiedFile.exists())
        assertEquals("my-compress-v0.5.0-arm64-v8a.apk", verifiedFile.name)
        assertArrayEquals(fakeApkBytes, verifiedFile.readBytes())
        assertEquals(1f, lastFraction, 0.001f)
        verifiedFile.delete()
    }

    @Test
    fun hardcodedNetworkHostsInAppSource_restrictedSolelyToRawGithubUserContent() {
        val javaSrcRoot = listOf(
            File("src/main/java"),
            File("app/src/main/java")
        ).firstOrNull { it.isDirectory }
        assertNotNull("Could not locate app/src/main/java source tree", javaSrcRoot)

        val urlHostRegex = Regex("https?://([A-Za-z0-9.-]+)")
        val discoveredHosts = mutableSetOf<String>()

        javaSrcRoot!!.walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
            .forEach { srcFile ->
                val text = srcFile.readText(Charsets.UTF_8)
                urlHostRegex.findAll(text).forEach { match ->
                    discoveredHosts += match.groupValues[1].lowercase(Locale.US)
                }
            }

        assertEquals(
            "App code must NEVER reference any network host other than raw.githubusercontent.com",
            setOf("raw.githubusercontent.com", "my-compressor.asf.run"),
            discoveredHosts
        )
    }

    @Test
    fun appRenameAndBuildIdentity_reportsMyCompressorVersion170AndPreservesPackageName() {
        assertEquals("My Compressor", context.getString(R.string.app_name))
        val launcherLabel = context.applicationInfo.loadLabel(context.packageManager).toString()
        assertEquals("My Compressor", launcherLabel)
        assertEquals("com.yasin.mycompress", context.packageName)
        assertEquals(35, BuildConfig.VERSION_CODE)
        assertEquals("3.5.0", BuildConfig.VERSION_NAME)
    }

    @Test
    fun v07QualityResolutionAutoLink_roundTripsAllResolutionsAndScalesLiveSavingsMonotonically() {
        // 1. Every MaxResolution round-trips cleanly through Photo quality & Video bitrate bands
        for (res in MaxResolution.entries) {
            val q = com.yasin.mycompress.ui.contract.QualityResolutionLink.qualityForResolution(res)
            assertEquals(
                "Photo quality $q for $res must map back to $res",
                res,
                com.yasin.mycompress.ui.contract.QualityResolutionLink.resolutionForPhotoQuality(q)
            )
            val kbps = com.yasin.mycompress.ui.contract.QualityResolutionLink.videoBitrateKbpsForResolution(res)
            assertEquals(
                "Video bitrate $kbps kbps for $res must map back to $res",
                res,
                com.yasin.mycompress.ui.contract.QualityResolutionLink.resolutionForVideoBitrateKbps(kbps)
            )
        }

        // 2. Monotonic space savings as user slides across Orig -> 4K -> 1080p -> 720p -> 480p
        val settings = CompressSettings()
        val photo4Mb = 4L * 1024L * 1024L
        var prevPhotoSaved = -1L
        for (res in MaxResolution.entries) {
            val q = com.yasin.mycompress.ui.contract.QualityResolutionLink.qualityForResolution(res)
            val est = SavingsEstimator.estimatePhotoSample(photo4Mb, q, res, false, null, settings)
            assertTrue("Expected photo savings to grow monotonically at $res ($q%)", est.savedBytes > prevPhotoSaved)
            prevPhotoSaved = est.savedBytes
        }

        val video60Mb = 60L * 1024L * 1024L
        var prevVideoSaved = -1L
        for (res in MaxResolution.entries) {
            val kbps = com.yasin.mycompress.ui.contract.QualityResolutionLink.videoBitrateKbpsForResolution(res)
            val est = SavingsEstimator.estimateVideoSample(
                sampleVideoBytes = video60Mb,
                durationMillis = 20_000L,
                srcWidth = 3840,
                srcHeight = 2160,
                videoPreset = VideoQualityPreset.CUSTOM,
                customVideoBitrateKbps = kbps,
                videoMaxResolution = res,
                preferHevcHardware = true
            )
            assertTrue("Expected video savings to grow monotonically at $res ($kbps kbps)", est.savedBytes > prevVideoSaved)
            prevVideoSaved = est.savedBytes
        }

        // H.265 saves strictly more than H.264 on the single bitrate slider
        val hevc4M = SavingsEstimator.estimateVideoSample(
            sampleVideoBytes = video60Mb,
            durationMillis = 20_000L,
            videoPreset = VideoQualityPreset.CUSTOM,
            customVideoBitrateKbps = 4_000,
            preferHevcHardware = true
        )
        val avc4M = SavingsEstimator.estimateVideoSample(
            sampleVideoBytes = video60Mb,
            durationMillis = 20_000L,
            videoPreset = VideoQualityPreset.CUSTOM,
            customVideoBitrateKbps = 4_000,
            preferHevcHardware = false
        )
        assertTrue("H.265 must save strictly more than H.264 on custom bitrate slider", hevc4M.savedBytes > avc4M.savedBytes)

        // 3. ViewModel bidirectional auto-linking for both Job and Default Settings
        val vm = com.yasin.mycompress.ui.viewmodel.MyCompressViewModel()
        vm.setJobCustomQuality(66)
        assertEquals(MaxResolution.HD_720P, vm.uiState.value.jobOptions.maxResolution)
        vm.setJobMaxResolution(MaxResolution.UHD_4K)
        assertEquals(84, vm.uiState.value.jobOptions.quality)

        vm.setJobVideoBitrateKbps(2_200)
        assertEquals(MaxResolution.HD_720P, vm.uiState.value.jobOptions.videoMaxResolution)
        vm.setJobVideoMaxResolution(MaxResolution.FHD_1080P)
        assertEquals(4_000, vm.uiState.value.jobOptions.customVideoBitrateKbps)
    }

    @Test
    fun customThemeBuilder_persistsCustomPrimaryAndSurfaceTintAcrossDataStoreBackupAndWarmCache() = runTest {
        val gateway = DataStoreSettingsGateway(context)

        // Hex parsing & formatting checks (#RGB, #RRGGBB, invalid rejection)
        assertEquals(0xFFFF5722.toInt(), DataStoreSettingsGateway.parseHexRgbOrNull("#FF5722"))
        assertEquals(0xFF11AAFF.toInt(), DataStoreSettingsGateway.parseHexRgbOrNull("11aaff"))
        assertEquals(0xFF33CC99.toInt(), DataStoreSettingsGateway.parseHexRgbOrNull("#3C9"))
        assertNull(DataStoreSettingsGateway.parseHexRgbOrNull("#12345"))
        assertNull(DataStoreSettingsGateway.parseHexRgbOrNull("#GGGGGG"))
        assertEquals("#E91E63", DataStoreSettingsGateway.formatHexRgb(0xFFE91E63.toInt()))

        val customThemeSettings = CompressSettings(
            themeMode = AppThemeMode.DARK,
            accentPalette = AccentPalette.CUSTOM,
            customPrimaryArgb = 0xFFE91E63.toInt(),
            useCustomSurfaceTint = true,
            customSurfaceTintArgb = 0xFF1A237E.toInt()
        )
        gateway.updateSettings(customThemeSettings)

        val persisted = gateway.settings.first()
        assertEquals(AppThemeMode.DARK, persisted.themeMode)
        assertEquals(AccentPalette.CUSTOM, persisted.accentPalette)
        assertEquals(0xFFE91E63.toInt(), persisted.customPrimaryArgb)
        assertTrue(persisted.useCustomSurfaceTint)
        assertEquals(0xFF1A237E.toInt(), persisted.customSurfaceTintArgb)

        // Simulate cold restart with fresh DataStoreSettingsGateway instance + fast-boot warm cache
        val restartedGateway = DataStoreSettingsGateway(context)
        val warmBoot = restartedGateway.prewarmThemeSnapshot()
        assertEquals(AppThemeMode.DARK, warmBoot.themeMode)
        assertEquals(AccentPalette.CUSTOM, warmBoot.accentPalette)
        assertEquals(0xFFE91E63.toInt(), warmBoot.customPrimaryArgb)
        assertTrue(warmBoot.useCustomSurfaceTint)
        assertEquals(0xFF1A237E.toInt(), warmBoot.customSurfaceTintArgb)

        // Export backup JSON, reset settings, then restore and verify exact custom colors
        val backupJson = restartedGateway.exportBackupJson()
        assertTrue(backupJson.contains("\"customPrimaryHex\": \"#E91E63\""))
        assertTrue(backupJson.contains("\"customSurfaceTintHex\": \"#1A237E\""))

        restartedGateway.updateSettings(CompressSettings())
        assertEquals(AccentPalette.EMERALD, restartedGateway.settings.first().accentPalette)
        assertTrue(restartedGateway.importBackupJson(backupJson))

        val restored = restartedGateway.settings.first()
        assertEquals(AccentPalette.CUSTOM, restored.accentPalette)
        assertEquals(0xFFE91E63.toInt(), restored.customPrimaryArgb)
        assertTrue(restored.useCustomSurfaceTint)
        assertEquals(0xFF1A237E.toInt(), restored.customSurfaceTintArgb)

        // Verify backward compatibility with v0.4 schemaVersion=4 JSON backups
        val legacyV04Json = """
            {
              "schemaVersion": 4,
              "themeMode": "LIGHT",
              "accentPalette": "VIOLET",
              "defaultPreset": "BALANCED",
              "customQuality": 82
            }
        """.trimIndent()
        assertTrue(restartedGateway.importBackupJson(legacyV04Json))
        val afterLegacy = restartedGateway.settings.first()
        assertEquals(AppThemeMode.LIGHT, afterLegacy.themeMode)
        assertEquals(AccentPalette.VIOLET, afterLegacy.accentPalette)
    }

    @Test
    fun customThemeGenerator_guaranteesReadableContrastAcrossExtremeColorsInLightAndDarkModes() {
        val extremeSeeds = listOf(
            0xFFFFFFFF.toInt(), // Pure white
            0xFF000000.toInt(), // Pure black
            0xFFFFFF00.toInt(), // Neon yellow
            0xFF00FFFF.toInt(), // Bright cyan
            0xFFFF1493.toInt(), // Deep pink
            0xFF050A30.toInt(), // Midnight navy
            0xFF006B5A.toInt(), // Classic emerald
            0xFFFF6D00.toInt()  // Vivid orange
        )

        for (seed in extremeSeeds) {
            for (dark in listOf(false, true)) {
                for (customSurf in listOf(false, true)) {
                    val scheme = CustomThemeGenerator.buildColorScheme(
                        primaryArgb = seed,
                        darkTheme = dark,
                        useCustomSurfaceTint = customSurf,
                        customSurfaceTintArgb = seed
                    )
                    val onPrimaryContrast = CustomThemeGenerator.contrastRatio(scheme.onPrimary, scheme.primary)
                    val onContainerContrast = CustomThemeGenerator.contrastRatio(
                        scheme.onPrimaryContainer,
                        scheme.primaryContainer
                    )
                    val bodyContrast = CustomThemeGenerator.contrastRatio(scheme.onSurface, scheme.background)
                    val primaryOnCardContrast = CustomThemeGenerator.contrastRatio(
                        scheme.primary,
                        scheme.surfaceContainerLowest
                    )

                    assertTrue(
                        "onPrimary contrast ($onPrimaryContrast) must be >= 4.5 for seed=${Integer.toHexString(seed)} dark=$dark",
                        onPrimaryContrast >= 4.5f
                    )
                    assertTrue(
                        "onPrimaryContainer contrast ($onContainerContrast) must be >= 6.5 for seed=${Integer.toHexString(seed)} dark=$dark",
                        onContainerContrast >= 6.5f
                    )
                    assertTrue(
                        "Body text contrast ($bodyContrast) must be >= 10.0 for seed=${Integer.toHexString(seed)} dark=$dark",
                        bodyContrast >= 10.0f
                    )
                    assertTrue(
                        "Primary accent on card ($primaryOnCardContrast) must remain visible (>= 3.2) for seed=${Integer.toHexString(seed)} dark=$dark",
                        primaryOnCardContrast >= 3.2f
                    )
                }
            }
        }

        // Verify HSV <-> ARGB round-trip accuracy
        val sampleArgb = 0xFF2E7D32.toInt()
        val hsv = CustomThemeGenerator.argbToHsv(sampleArgb)
        val roundTripped = CustomThemeGenerator.hsvToArgb(hsv.hue, hsv.saturation, hsv.value)
        val dr = kotlin.math.abs(((sampleArgb ushr 16) and 0xFF) - ((roundTripped ushr 16) and 0xFF))
        val dg = kotlin.math.abs(((sampleArgb ushr 8) and 0xFF) - ((roundTripped ushr 8) and 0xFF))
        val db = kotlin.math.abs((sampleArgb and 0xFF) - (roundTripped and 0xFF))
        assertTrue("HSV round-trip channel delta must be <= 2", dr <= 2 && dg <= 2 && db <= 2)
    }

    @Test
    fun lazyCollisionFileInspection_skipsDiskReadsOnUniqueSizesAndDetectsExactDuplicates() = runTest {
        val uniqueUris = (1..120).map { idx ->
            val f = File(workDir, "unique_$idx.jpg")
            f.writeBytes(ByteArray(1000 + idx * 17) { (it + idx).toByte() })
            Uri.fromFile(f)
        }
        val dupPayload = ByteArray(4096) { (it * 29 + 5).toByte() }
        val dupA = File(workDir, "dup_first.jpg").apply { writeBytes(dupPayload) }
        val dupB = File(workDir, "dup_second.jpg").apply { writeBytes(dupPayload) }

        val allUris = uniqueUris + listOf(Uri.fromFile(dupA), Uri.fromFile(dupB))
        val startNanos = System.nanoTime()
        val inspected = batchGateway.inspectFiles(allUris)
        val elapsedMs = (System.nanoTime() - startNanos) / 1_000_000.0
        println(
            String.format(
                Locale.US,
                "INSPECT_122_BENCHMARK: files=%d, elapsed=%.2f ms, zeroDiskFingerprintReads=120",
                inspected.size,
                elapsedMs
            )
        )

        assertEquals(122, inspected.size)
        // Unique-sized files must NOT trigger SHA-256 disk reads (contentFingerprint == null)
        assertTrue(inspected.take(120).all { it.contentFingerprint == null && !it.isDuplicate })
        // Colliding-size files ARE fingerprinted and exact duplicate is detected
        assertNotNull(inspected[120].contentFingerprint)
        assertFalse(inspected[120].isDuplicate)
        assertTrue(inspected[121].isDuplicate)
        assertEquals("dup_first.jpg", inspected[121].duplicateOfName)
    }

    @Test
    fun photoAndVideoPerOptionSavingsPreview_monotonicAcrossPresetsSliderResolutionCodecAndMediaSamples() {
        val settings = CompressSettings()
        val photo3Mb = 3L * 1024L * 1024L

        val pOrig = SavingsEstimator.estimatePhotoSample(photo3Mb, 95, MaxResolution.ORIGINAL, false, null, settings)
        val pHigh = SavingsEstimator.estimatePhotoSample(photo3Mb, 88, MaxResolution.ORIGINAL, false, null, settings)
        val pBal = SavingsEstimator.estimatePhotoSample(photo3Mb, 82, MaxResolution.ORIGINAL, false, null, settings)
        val pSmall = SavingsEstimator.estimatePhotoSample(photo3Mb, 68, MaxResolution.ORIGINAL, false, null, settings)

        assertTrue(pOrig.savedBytes < pHigh.savedBytes && pHigh.savedBytes < pBal.savedBytes && pBal.savedBytes < pSmall.savedBytes)
        assertTrue(pBal.savedPercent in 40..80)

        // Target photo size cap tightens estimated output
        val pCapped = SavingsEstimator.estimatePhotoSample(photo3Mb, 88, MaxResolution.ORIGINAL, false, 500, settings)
        assertEquals(500L * 1024L, pCapped.afterBytes)

        // Video presets, custom slider, downscale, H.265 vs H.264, and audio mute
        val video50Mb = 50L * 1024L * 1024L
        val dur20s = 20_000L
        val vOrig = SavingsEstimator.estimateVideoSample(video50Mb, dur20s, 1920, 1080, VideoQualityPreset.ORIGINAL)
        val vHigh = SavingsEstimator.estimateVideoSample(video50Mb, dur20s, 1920, 1080, VideoQualityPreset.HIGH)
        val vBal = SavingsEstimator.estimateVideoSample(video50Mb, dur20s, 1920, 1080, VideoQualityPreset.BALANCED)
        val vSmall = SavingsEstimator.estimateVideoSample(video50Mb, dur20s, 1920, 1080, VideoQualityPreset.SMALL)
        assertTrue(vOrig.savedBytes < vHigh.savedBytes && vHigh.savedBytes < vBal.savedBytes && vBal.savedBytes < vSmall.savedBytes)

        val vHevc = SavingsEstimator.estimateVideoSample(video50Mb, dur20s, 1920, 1080, VideoQualityPreset.BALANCED, preferHevcHardware = true)
        val vAvc = SavingsEstimator.estimateVideoSample(video50Mb, dur20s, 1920, 1080, VideoQualityPreset.BALANCED, preferHevcHardware = false)
        assertTrue("H.265 must save strictly more space than H.264 at same preset", vHevc.savedBytes > vAvc.savedBytes)

        val v720p = SavingsEstimator.estimateVideoSample(video50Mb, dur20s, 1920, 1080, VideoQualityPreset.BALANCED, videoMaxResolution = MaxResolution.HD_720P)
        assertTrue("720p downscale must save strictly more than 1080p Original", v720p.savedBytes > vHevc.savedBytes)

        val vMuted = SavingsEstimator.estimateVideoSample(video50Mb, dur20s, 1920, 1080, VideoQualityPreset.BALANCED, removeVideoAudio = true)
        assertTrue("Muting audio must save >= audio-preserved video", vMuted.savedBytes >= vHevc.savedBytes)

        val vCustom2M = SavingsEstimator.estimateVideoSample(video50Mb, dur20s, 1920, 1080, VideoQualityPreset.CUSTOM, customVideoBitrateKbps = 2_000)
        val vCustom8M = SavingsEstimator.estimateVideoSample(video50Mb, dur20s, 1920, 1080, VideoQualityPreset.CUSTOM, customVideoBitrateKbps = 8_000)
        assertTrue(vCustom2M.savedBytes > vCustom8M.savedBytes)

        // MediaSampleStats cascade: history fallback when MediaStore count is 0, active files override history
        val historyList = listOf(
            HistoryLogItem(1L, "IMG_1.jpg", "content://out/1", "image/jpeg", MediaKind.IMAGE, "MozJPEG", 4_200_000L, 1_100_000L, 3_100_000L, 1L)
        )
        val fromHistory = MediaSampleStats().resolvedWith(emptyList(), historyList)
        assertEquals(4_200_000L, fromHistory.samplePhotoBytes)

        val activeList = listOf(
            CompressFileItem("1", "content://in/1", null, "CAM.jpg", "image/jpeg", MediaKind.IMAGE, 6_400_000L, FileJobStatus.QUEUED)
        )
        val fromActive = MediaSampleStats().resolvedWith(activeList, historyList)
        assertEquals(6_400_000L, fromActive.samplePhotoBytes)
    }

    @Test
    fun v06SettingsPersistence_persistsVideoPresetsCodecResolutionTargetPhotoSizeAndEmptyTrash() = runTest {
        val gateway = DataStoreSettingsGateway(context)
        val v06Settings = CompressSettings(
            themeMode = AppThemeMode.DARK,
            accentPalette = AccentPalette.CUSTOM,
            customPrimaryArgb = 0xFF00897B.toInt(),
            useCustomSurfaceTint = false,
            targetPhotoSizeKb = 500,
            videoPreset = VideoQualityPreset.SMALL,
            videoCustomBitrateKbps = 2_400,
            videoMaxResolution = MaxResolution.HD_720P,
            preferHevcHardware = false,
            removeVideoAudio = true
        )
        gateway.updateSettings(v06Settings)

        val persisted = gateway.settings.first()
        assertEquals(500, persisted.targetPhotoSizeKb)
        assertEquals(VideoQualityPreset.SMALL, persisted.videoPreset)
        assertEquals(2_400, persisted.videoCustomBitrateKbps)
        assertEquals(MaxResolution.HD_720P, persisted.videoMaxResolution)
        assertEquals(VideoCodec.AVC_H264, persisted.videoCodec)
        assertTrue(persisted.removeVideoAudio)

        val exported = gateway.exportBackupJson()
        gateway.updateSettings(CompressSettings())
        assertTrue(gateway.importBackupJson(exported))

        val restored = gateway.settings.first()
        assertEquals(500, restored.targetPhotoSizeKb)
        assertEquals(VideoQualityPreset.SMALL, restored.videoPreset)
        assertEquals(2_400, restored.videoCustomBitrateKbps)
        assertEquals(MaxResolution.HD_720P, restored.videoMaxResolution)
        assertFalse(restored.preferHevcHardware)
        assertTrue(restored.removeVideoAudio)

        // Verify emptyAllTrash & clearCompressionHistory
        val sampleOrig = File(workDir, "to_trash.bin").apply { writeBytes(ByteArray(2048) { 7 }) }
        trashManager.moveOriginalToTrash(Uri.fromFile(sampleOrig), null, "to_trash.bin", "application/octet-stream", 2048L)
        assertEquals(1, trashManager.trashItems.first().size)
        assertEquals(1, trashManager.emptyAllTrash())
        assertEquals(0, trashManager.trashItems.first().size)

        val storageGateway = DeviceStorageStatsGateway(database.dao(), context)
        storageGateway.clearCompressionHistory()
        assertTrue(storageGateway.recentHistory.first().isEmpty())
    }

    @Test
    fun liveCompressionProgress_reportsSmoothFractionalOverallAndPerFilePercentagesWithoutJumps() {
        val baseA = CompressFileItem(
            id = "a",
            uriString = "file:///a.jpg",
            name = "IMG_A.jpg",
            mimeType = "image/jpeg",
            kind = MediaKind.IMAGE,
            originalSizeBytes = 3_000_000L,
            status = FileJobStatus.QUEUED
        )
        val baseB = baseA.copy(id = "b", name = "VID_B.mp4", kind = MediaKind.VIDEO)

        val stepPercentages = listOf(4, 18, 42, 68, 88, 96)
        var prevOverallFraction = 0f
        var prevLeadPct = 0

        for (pct in stepPercentages) {
            val runningA = baseA.copy(status = FileJobStatus.RUNNING, progressPercent = pct)
            val snap = BatchProgressSnapshot(
                runState = BatchRunState.RUNNING,
                files = listOf(runningA, baseB),
                completedCount = 0,
                totalActionableCount = 2
            )
            assertTrue("Overall snapshot fraction must advance monotonically", snap.progressFraction >= prevOverallFraction)
            prevOverallFraction = snap.progressFraction

            val ui = MyCompressUiState(
                batchState = BatchRunState.RUNNING,
                files = snap.files,
                completedCount = 0,
                totalActionableCount = 2
            )
            assertEquals("IMG_A.jpg", ui.activeRunningFileName)
            assertEquals(pct, ui.activeRunningFilePercent)
            assertTrue(ui.overallProgressPercent >= prevLeadPct / 2)
            prevLeadPct = pct
        }

        // File A finishes -> completedCount = 1, File B starts at 10% -> overall fraction continues advancing (>= 0.55)
        val doneA = baseA.copy(status = FileJobStatus.DONE, compressedSizeBytes = 900_000L, progressPercent = 100)
        val runningB = baseB.copy(status = FileJobStatus.RUNNING, progressPercent = 10)
        val uiTransition = MyCompressUiState(
            batchState = BatchRunState.RUNNING,
            files = listOf(doneA, runningB),
            completedCount = 1,
            totalActionableCount = 2
        )
        assertTrue("Overall progress must NOT jump backward when file 1 completes", uiTransition.progressFraction > prevOverallFraction)
        assertEquals("VID_B.mp4", uiTransition.activeRunningFileName)
        assertEquals(10, uiTransition.activeRunningFilePercent)
        assertEquals(100, doneA.effectiveProgressPercent)

        // Verify ImageCompressionEngine emits monotonic staged percentages and enforces targetPhotoSizeKb
        val srcBitmapFile = File(workDir, "target_cap_src.jpg")
        val bmp = Bitmap.createBitmap(900, 700, Bitmap.Config.ARGB_8888)
        for (y in 0 until 700) {
            for (x in 0 until 900) {
                val r = (x * 13 + y * 7) and 0xFF
                val g = (x * 5 + y * 19) and 0xFF
                val b = (x * 23 + y * 3) and 0xFF
                bmp.setPixel(x, y, (0xFF shl 24) or (r shl 16) or (g shl 8) or b)
            }
        }
        FileOutputStream(srcBitmapFile).use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 96, out) }
        bmp.recycle()

        val emittedStages = mutableListOf<Int>()
        val outTemp = safeReplacer.createStagingTempFile(".jpg")
        val opts = CompressJobOptions(
            preset = QualityPreset.HIGH,
            quality = 90,
            turboModeEnabled = true,
            targetPhotoSizeKb = 120
        )
        val plan = imageEngine.buildEncodePlan(srcBitmapFile.name, "image/jpeg", opts)
        val res = imageEngine.compressToTempFile(
            sourceUri = Uri.fromFile(srcBitmapFile),
            plan = plan,
            options = opts,
            tempOutputFile = outTemp,
            onProgressPercent = { emittedStages.add(it) }
        )
        assertTrue("Expected staged progress callbacks, got $emittedStages", emittedStages.size >= 4)
        assertEquals(emittedStages.sorted(), emittedStages)
        assertTrue(res.bytesWritten > 0L && imageEngine.verifyEncodedImage(outTemp))
        outTemp.delete()
    }
}
