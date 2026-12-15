package com.yasin.mycompress.engine.autocompress

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkerParameters
import androidx.work.WorkManager
import com.yasin.mycompress.MyCompressApplication
import com.yasin.mycompress.diagnostics.CrashReporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

class AutoCompressWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? MyCompressApplication ?: return Result.success()
        return try {
            // P1-34: propagate scan failures so WorkManager can retry with
            // backoff instead of this worker reporting success on error.
            app.autoCompressGateway.scanAllEnabledFolders(propagateErrors = true)
            reArmContentTrigger(app)
            Result.success()
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            CrashReporter.recordNonFatal("AutoCompressWorker", t)
            // Keep the fast trigger alive for the next new file even when
            // this run failed; the 15-minute periodic work is the backstop.
            // P1-29: never swallow cancellation of the worker itself.
            try {
                reArmContentTrigger(app)
            } catch (c: CancellationException) {
                throw c
            } catch (reArmError: Throwable) {
                CrashReporter.recordNonFatal("AutoCompressWorker.reArm", reArmError)
            }
            if (runAttemptCount < MAX_ATTEMPTS - 1) Result.retry() else Result.failure()
        }
    }

    private suspend fun reArmContentTrigger(app: MyCompressApplication) {
        val settings = app.settingsGateway.settings.first()
        if (app.database.dao().getEnabledWatchedFolders().isNotEmpty()) {
            // P1-33: APPEND_OR_REPLACE, never REPLACE — this worker may itself
            // be the unique content-trigger work, and REPLACE would cancel
            // the currently running instance (self-cancel). Appending queues
            // the next trigger to run after this one finishes.
            app.autoCompressGateway.armMediaContentTriggerWork(
                workManager = WorkManager.getInstance(applicationContext),
                chargingOnly = settings.autoChargingOnly,
                idleOnly = settings.autoIdleOnly,
                policy = ExistingWorkPolicy.APPEND_OR_REPLACE
            )
        }
    }

    private companion object {
        const val MAX_ATTEMPTS = 3
    }
}
