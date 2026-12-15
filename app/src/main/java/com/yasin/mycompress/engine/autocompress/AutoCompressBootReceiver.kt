package com.yasin.mycompress.engine.autocompress

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.yasin.mycompress.MyCompressApplication
import com.yasin.mycompress.diagnostics.CrashReporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Restores Target-Folder Auto-Compress WorkManager periodic & content-URI trigger schedules
 * after device reboot (`ACTION_BOOT_COMPLETED`) or app upgrade (`ACTION_MY_PACKAGE_REPLACED`).
 */
class AutoCompressBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }
        val app = context.applicationContext as? MyCompressApplication ?: return
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val settings = app.settingsGateway.settings.first()
                app.autoCompressGateway.syncWorkSchedule(
                    chargingOnly = settings.autoChargingOnly,
                    idleOnly = settings.autoIdleOnly
                )
            } catch (c: CancellationException) {
                // P1-29: propagate cancellation (finally still finishes).
                throw c
            } catch (t: Throwable) {
                CrashReporter.recordNonFatal("AutoCompressBootReceiver", t)
            } finally {
                runCatching { pendingResult.finish() }
            }
        }
    }
}
