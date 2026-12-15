package com.yasin.mycompress

import android.app.Application
import com.yasin.mycompress.data.db.MyCompressDatabase
import com.yasin.mycompress.data.safety.SafeFileReplacer
import com.yasin.mycompress.data.safety.TrashManagerGateway
import com.yasin.mycompress.data.settings.DataStoreSettingsGateway
import com.yasin.mycompress.data.storage.DeviceStorageStatsGateway
import com.yasin.mycompress.diagnostics.CrashReporter
import com.yasin.mycompress.engine.archive.ArchiveCompressionEngine
import com.yasin.mycompress.engine.autocompress.DefaultAutoCompressGateway
import com.yasin.mycompress.engine.batch.DefaultBatchCompressionGateway
import com.yasin.mycompress.engine.benchmark.DeviceBenchmarkGateway
import com.yasin.mycompress.engine.image.ImageCompressionEngine
import com.yasin.mycompress.engine.update.DefaultAppUpdateGateway
import com.yasin.mycompress.engine.video.VideoCompressionEngine
import com.yasin.mycompress.ui.viewmodel.MyCompressViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MyCompressApplication : Application() {

    val database: MyCompressDatabase by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        MyCompressDatabase.getInstance(this)
    }

    val settingsGateway: DataStoreSettingsGateway by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        DataStoreSettingsGateway(this)
    }

    private val trashGateway: TrashManagerGateway by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        TrashManagerGateway(this, database.dao())
    }

    private val safeFileReplacer: SafeFileReplacer by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        SafeFileReplacer(this, trashGateway)
    }

    private val imageEngine: ImageCompressionEngine by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        ImageCompressionEngine(this)
    }

    private val videoEngine: VideoCompressionEngine by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        VideoCompressionEngine(this)
    }

    private val archiveEngine: ArchiveCompressionEngine by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        ArchiveCompressionEngine(this)
    }

    private val batchGateway: DefaultBatchCompressionGateway by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        DefaultBatchCompressionGateway(
            context = this,
            imageEngine = imageEngine,
            videoEngine = videoEngine,
            archiveEngine = archiveEngine,
            safeFileReplacer = safeFileReplacer,
            dao = database.dao()
        )
    }

    val autoCompressGateway: DefaultAutoCompressGateway by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        DefaultAutoCompressGateway(
            context = this,
            dao = database.dao(),
            settingsGateway = settingsGateway,
            batchGateway = batchGateway
        )
    }

    private val appUpdateGateway: DefaultAppUpdateGateway by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        DefaultAppUpdateGateway(this)
    }

    val viewModelFactory: MyCompressViewModel.Factory by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        MyCompressViewModel.Factory(
            batchGateway = batchGateway,
            storageGateway = DeviceStorageStatsGateway(database.dao(), this),
            settingsGateway = settingsGateway,
            trashGateway = trashGateway,
            autoCompressGateway = autoCompressGateway,
            benchmarkGateway = DeviceBenchmarkGateway(this, imageEngine),
            appUpdateGateway = appUpdateGateway,
            initialSettingsSeed = { settingsGateway.peekWarmThemeSnapshotOrDefault() }
        )
    }

    private val appInitScope = CoroutineScope(
        SupervisorJob() +
            Dispatchers.IO +
            CrashReporter.coroutineExceptionHandler("AppInit")
    )

    override fun onCreate() {
        CrashReporter.install(this)
        super.onCreate()

        appInitScope.launch {
            // P1-38: startup housekeeping off the main thread (this used to
            // query/insert MediaStore synchronously in onCreate). Stale
            // staging from a previous process and expired trash are cleaned
            // here too; staging cleanup never touches registered in-flight
            // files, so it is safe even if a worker starts concurrently.
            runCatching { trashGateway.ensurePublicTrashFolder() }
                .onFailure { CrashReporter.recordNonFatal("ensurePublicTrashFolder", it) }
            runCatching { trashGateway.purgeExpiredTrash() }
                .onFailure { err ->
                    // P1-29: never swallow cancellation.
                    if (err is kotlinx.coroutines.CancellationException) throw err
                    CrashReporter.recordNonFatal("purgeExpiredTrash", err)
                }
            runCatching { safeFileReplacer.cleanupAllStagingFiles() }
                .onFailure { CrashReporter.recordNonFatal("cleanupAllStagingFiles", it) }
            settingsGateway.prewarmThemeSnapshot()
            // Defer WorkManager & engine graph initialization until after the ~1s launch splash
            // so cold start and first-frame rendering have zero background contention.
            kotlinx.coroutines.delay(1_400L)
            val s = settingsGateway.settings.first()
            autoCompressGateway.syncWorkSchedule(s.autoChargingOnly, s.autoIdleOnly)
        }
    }
}
