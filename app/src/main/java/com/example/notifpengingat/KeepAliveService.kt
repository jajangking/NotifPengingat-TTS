package com.example.notifpengingat

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.notifpengingat.util.HeartbeatScheduler

/**
 * Layanan penjaga: menjaga proses tetap hidup supaya NotificationListenerService
 * tidak terputus saat aplikasi di-swipe dari recent apps.
 */
class KeepAliveService : Service() {

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startAsForeground()
        HeartbeatScheduler.schedule(this)
        return START_STICKY
    }

    override fun onBind(intent: Intent?): Nothing? = null

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Dipanggil saat kartu aplikasi di-swipe. Pasang ulang layanan.
        val restart = Intent(applicationContext, KeepAliveService::class.java)
        ContextCompat.startForegroundService(applicationContext, restart)
        HeartbeatScheduler.schedule(applicationContext)
        super.onTaskRemoved(rootIntent)
    }

    private fun startAsForeground() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(CHANNEL) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL,
                        "Pembaca notifikasi",
                        NotificationManager.IMPORTANCE_LOW,
                    ).apply { description = "Menjaga pembaca notifikasi tetap aktif" },
                )
            }
        }
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_alarm)
            .setContentTitle("Pembaca notifikasi siap")
            .setContentText("Notifikasi akan tetap dibacakan walau aplikasi ditutup")
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(ID, notification)
        }
    }

    companion object {
        private const val CHANNEL = "listener"
        private const val ID = 2002

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, KeepAliveService::class.java))
        }
    }
}
