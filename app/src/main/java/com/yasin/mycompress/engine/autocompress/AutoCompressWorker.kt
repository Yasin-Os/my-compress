package com.yasin.mycompress.engine.autocompress

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.WorkManager
import com.yasin.mycompress.MyCompressApplication
import com.yasin.mycompress.diagnostics.CrashReporter
import kotlinx.coroutines.flow.first

class AutoCompressWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? MyCompressApplication ?: return Result.success()
        return try {
            app.autoCompressGateway.scanAllEnabledFolders()
            // Re-arm fast MediaStore content-URI trigger for the next new camera/download file
            val settings = app.settingsGateway.settings.first()
            if (app.database.dao().getEnabledWatchedFolders().isNotEmpty()) {
                app.autoCompressGateway.armMediaContentTriggerWork(
                    workManager = WorkManager.getInstance(applicationContext),
                    chargingOnly = settings.autoChargingOnly,
                    idleOnly = settings.autoIdleOnly
                )
            }
            Result.success()
        } catch (t: Throwable) {
            CrashReporter.recordNonFatal("AutoCompressWorker", t)
            Result.success()
        }
    }
}
