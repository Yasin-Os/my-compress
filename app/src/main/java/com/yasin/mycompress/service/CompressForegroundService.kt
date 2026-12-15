package com.yasin.mycompress.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat

/** Keeps compression running in background with a visible notification. */
class CompressForegroundService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Compression", NotificationManager.IMPORTANCE_LOW)
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("My Compressor")
            .setContentText("Compressing in background…")
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(ID, notification)
        }
        // NOT_STICKY: if the process is killed mid-batch there is no work
        // left to resume, so the service must not resurrect itself with a
        // permanent "Compressing…" notification.
        return START_NOT_STICKY
    }

    companion object {
        private const val CHANNEL = "compress_bg"
        private const val ID = 4201
        fun start(context: Context) {
            runCatching {
                val intent = Intent(context, CompressForegroundService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else context.startService(intent)
            }
        }
        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, CompressForegroundService::class.java))
            }
        }
    }
}
