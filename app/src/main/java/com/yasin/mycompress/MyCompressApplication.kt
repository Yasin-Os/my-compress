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
import com.yasin.mycompress.engine.video.VideoCompressionEngine
import com.yasin.mycompress.ui.viewmodel.MyCompressViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MyCompressApplication : Application() {

    lateinit var database: MyCompressDatabase
        private set

    lateinit var settingsGateway: DataStoreSettingsGateway
        private set

    lateinit var autoCompressGateway: DefaultAutoCompressGateway
        private set

    lateinit var viewModelFactory: MyCompressViewModel.Factory
        private set

    private val appInitScope = CoroutineScope(
        SupervisorJob() +
            Dispatchers.IO +
            CrashReporter.coroutineExceptionHandler("AppInit")
    )

    override fun onCreate() {
        // Install global uncaught-exception flight recorder before anything else runs
        CrashReporter.install(this)
        super.onCreate()

        database = MyCompressDatabase.getInstance(this)
        val dao = database.dao()

        settingsGateway = DataStoreSettingsGateway(this)
        val storageGateway = DeviceStorageStatsGateway(dao)
        val trashGateway = TrashManagerGateway(this, dao)
        val safeFileReplacer = SafeFileReplacer(this, trashGateway)

        val imageEngine = ImageCompressionEngine(this)
        val videoEngine = VideoCompressionEngine(this)
        val archiveEngine = ArchiveCompressionEngine(this)
        val benchmarkGateway = DeviceBenchmarkGateway(this, imageEngine)
        val batchGateway = DefaultBatchCompressionGateway(
            context = this,
            imageEngine = imageEngine,
            videoEngine = videoEngine,
            archiveEngine = archiveEngine,
            safeFileReplacer = safeFileReplacer,
            dao = dao
        )
        autoCompressGateway = DefaultAutoCompressGateway(
            context = this,
            dao = dao,
            settingsGateway = settingsGateway,
            batchGateway = batchGateway
        )

        viewModelFactory = MyCompressViewModel.Factory(
            batchGateway = batchGateway,
            storageGateway = storageGateway,
            settingsGateway = settingsGateway,
            trashGateway = trashGateway,
            autoCompressGateway = autoCompressGateway,
            benchmarkGateway = benchmarkGateway
        )

        appInitScope.launch {
            val s = settingsGateway.settings.first()
            autoCompressGateway.syncWorkSchedule(s.autoChargingOnly, s.autoIdleOnly)
        }
    }
}
