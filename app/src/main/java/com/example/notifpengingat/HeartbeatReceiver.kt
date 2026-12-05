package com.example.notifpengingat

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.util.Log
import com.example.notifpengingat.util.AppSettings
import com.example.notifpengingat.util.HeartbeatScheduler

/**
 * Dijalankan oleh alarm denyut. Tugasnya: membangunkan proses yang sedang
 * dibekukan XOS, mengecek notifikasi aktif, lalu menjadwalkan denyut berikutnya.
 */
class HeartbeatReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val isWatchdog = intent.action == ACTION_WATCHDOG
        if (intent.action != ACTION && !isWatchdog) return
        val label = if (isWatchdog) "watchdog" else "heartbeat"

        val app = context.applicationContext
        if (!AppSettings.heartbeatEnabled(app)) {
            HeartbeatScheduler.cancel(app)
            Log.i(TAG, "$label dimatikan")
            return
        }

        // Jadwalkan lebih dulu supaya rantai alarm tidak putus kalau pengecekan lambat.
        HeartbeatScheduler.schedule(app)

        val pendingResult = goAsync()
        val powerManager = app.getSystemService(PowerManager::class.java)
        val wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "NotifPengingat:heartbeat",
        )
        wakeLock.setReferenceCounted(false)
        runCatching { wakeLock.acquire(15_000L) }

        val service = NotificationReaderService.instance
        if (service == null) {
            Log.w(TAG, "$label: listener belum siap, minta rebind")
            NotificationReaderService.rebind(app)
            runCatching { KeepAliveService.start(app) }
            if (wakeLock.isHeld) wakeLock.release()
            pendingResult.finish()
            return
        }

        Thread {
            try {
                Log.i(TAG, "$label: " + service.pollOnceAndSpeak())
            } catch (t: Throwable) {
                Log.w(TAG, "$label gagal", t)
            } finally {
                if (wakeLock.isHeld) wakeLock.release()
                pendingResult.finish()
            }
        }.start()
    }

    companion object {
        const val ACTION = "com.example.notifpengingat.HEARTBEAT"
        const val ACTION_WATCHDOG = "com.example.notifpengingat.HEARTBEAT_WATCHDOG"
        private const val TAG = "Heartbeat"
    }
}
