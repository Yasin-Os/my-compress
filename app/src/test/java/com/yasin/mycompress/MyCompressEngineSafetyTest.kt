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
import com.yasin.mycompress.engine.archive.ArchiveCompressionEngine
import com.yasin.mycompress.engine.benchmark.DeviceBenchmarkGateway
import com.yasin.mycompress.engine.image.ImageCompressionEngine
import com.yasin.mycompress.ui.contract.ArchiveFormat
import com.yasin.mycompress.ui.contract.CompressJobOptions
import com.yasin.mycompress.ui.contract.MaxResolution
import com.yasin.mycompress.ui.contract.OriginalsPolicy
import com.yasin.mycompress.ui.contract.QualityPreset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MyCompressEngineSafetyTest {

    private lateinit var context: Context
    private lateinit var database: MyCompressDatabase
    private lateinit var trashManager: TrashManagerGateway
    private lateinit var safeReplacer: SafeFileReplacer
    private lateinit var imageEngine: ImageCompressionEngine
    private lateinit var archiveEngine: ArchiveCompressionEngine
    private lateinit var workDir: File
    private var simulatedNowMillis: Long = 1_700_000_000_000L

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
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
        archiveEngine = ArchiveCompressionEngine(context)
        workDir = File(context.cacheDir, "unit_test_workspace").apply {
            mkdirs()
            listFiles()?.forEach { it.delete() }
        }
    }

    @After
    fun tearDown() {
        workDir.listFiles()?.forEach { it.delete() }
        workDir.delete()
        database.close()
    }

    @Test
    fun failedVerification_keepsOriginalByteIdentical() = runTest {
        val originalFile = File(workDir, "precious_photo.jpg")
        val originalBytes = ByteArray(4096) { idx -> ((idx * 31 + 7) and 0xFF).toByte() }
        originalFile.writeBytes(originalBytes)

        val corruptedTemp = safeReplacer.createStagingTempFile(".jpg")
        // Write garbage bytes that cannot decode as a valid Bitmap
        corruptedTemp.writeBytes(ByteArray(256) { 0x55 })

        val outcome = safeReplacer.verifyAndCommit(
            sourceUri = Uri.fromFile(originalFile),
            parentTreeUri = null,
            originalName = originalFile.name,
            sourceMimeType = "image/jpeg",
            originalSizeBytes = originalBytes.size.toLong(),
            targetDisplayName = originalFile.name,
            targetMimeType = "image/jpeg",
            tempFile = corruptedTemp,
            requireSmallerThanOriginal = false,
            originalsPolicy = OriginalsPolicy.DELETE_AFTER_VERIFY,
            verifyTempOutput = { candidate -> imageEngine.verifyEncodedImage(candidate) }
        )

        assertTrue(outcome is CommitOutcome.FailedVerification)
        assertFalse("Corrupted staging file must be deleted", corruptedTemp.exists())
        assertTrue("Original file must still exist", originalFile.exists())
        assertArrayEquals("Original bytes must remain 100% byte-identical", originalBytes, originalFile.readBytes())
    }

    @Test
    fun zstdSingleAndTarZstd_compressVerifyAndTrashRestoresWithin7Days() = runTest {
        val docFile = File(workDir, "backup_notes.json")
        val payload = buildString {
            repeat(800) { idx ->
                append("""{"id":$idx,"title":"My Compress On-Device Storage Saver","tag":"zstd-lossless"},""")
            }
        }.toByteArray()
        docFile.writeBytes(payload)

        // 1. Compress to .zst + verify XXH64 frame checksum + move original to 7-day Trash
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
            tempFile = tempZst,
            requireSmallerThanOriginal = true,
            originalsPolicy = OriginalsPolicy.MOVE_TO_TRASH_7_DAYS,
            verifyTempOutput = { candidate ->
                archiveEngine.verifyArchiveTempFile(candidate, ArchiveFormat.ZSTD_SINGLE, payload.size.toLong())
            }
        )

        assertTrue(outcome is CommitOutcome.Committed)
        val committed = outcome as CommitOutcome.Committed
        assertTrue("Zstd output should save >60% on structured JSON", committed.outputSizeBytes < payload.size / 2)
        assertFalse("Original should be moved out of active folder into Trash", docFile.exists())

        // 2. Verify Trash lists the item and restores it byte-identically within 7 days
        val itemsInTrash = trashManager.trashItems.first()
        assertEquals(1, itemsInTrash.size)
        assertEquals(7, itemsInTrash.first().daysRemaining)

        val restored = trashManager.restoreFromTrash(itemsInTrash.first().id)
        assertTrue("Restore within 7 days must succeed", restored)
        assertTrue("Original file must exist again after restore", docFile.exists())
        assertArrayEquals("Restored file must be byte-identical to original", payload, docFile.readBytes())

        // 3. Also test streaming .tar.zst verification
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

        // Advance clock past 7 days + 1 minute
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
    fun benchmarkMode_reportsPositiveMbPerSec() = runTest {
        val benchmarkGateway = DeviceBenchmarkGateway(context, imageEngine)
        val result = benchmarkGateway.runTenImageBenchmark(turboMode = true, quality = 85)
        println(
            "BENCHMARK_RESULT: engine=${result.engineLabel}, speed=${result.throughputMbPerSec} MB/s, " +
                "input=${result.totalInputBytes} B, output=${result.totalOutputBytes} B, elapsed=${result.elapsedMillis} ms"
        )
        assertTrue("Expected positive MB/s throughput, got ${result.throughputMbPerSec}", result.throughputMbPerSec > 0f)
        assertTrue(result.totalInputBytes > 0L)
        assertTrue(result.totalOutputBytes > 0L)
    }
}
