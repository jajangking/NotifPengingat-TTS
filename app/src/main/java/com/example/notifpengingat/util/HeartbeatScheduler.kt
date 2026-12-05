package com.example.notifpengingat.util

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.notifpengingat.HeartbeatReceiver

/**
 * Alarm "denyut" berkala. XOS/Hiber membekukan proses aplikasi saat idle,
 * sehingga callback notifikasi kadang tidak masuk. Alarm ini membangunkan
 * proses sebentar untuk mengecek notifikasi aktif dan membacakannya.
 *
 * Ada dua alarm:
 *  - denyut utama tiap 30 detik;
 *  - alarm pengawas tiap 5 menit, untuk memulihkan rantai denyut kalau
 *    satu alarm gagal terkirim saat proses sedang dibekukan.
 */
object HeartbeatScheduler {

    /** Interval antar denyut. Alarm exact saat idle bisa dibatasi sistem. */
    const val INTERVAL_MS = 30_000L

    /** Jarak alarm pengawas. Hanya berlaku kalau rantai denyut terputus. */
    const val WATCHDOG_INTERVAL_MS = 5 * 60_000L

    private const val REQUEST_CODE = 9091
    private const val WATCHDOG_REQUEST_CODE = 9092

    fun schedule(context: Context) {
        if (!AppSettings.heartbeatEnabled(context)) return

        val app = context.applicationContext
        scheduleHeartbeat(app)
        scheduleWatchdog(app)
    }

    fun cancel(context: Context) {
        val app = context.applicationContext
        val alarmManager = app.getSystemService(AlarmManager::class.java)
        alarmManager.cancel(heartbeatPendingIntent(app))
        alarmManager.cancel(watchdogPendingIntent(app))
    }

    private fun scheduleHeartbeat(context: Context) {
        scheduleAt(
            context = context,
            triggerAt = System.currentTimeMillis() + INTERVAL_MS,
            pendingIntent = heartbeatPendingIntent(context),
        )
    }

    private fun scheduleWatchdog(context: Context) {
        scheduleAt(
            context = context,
            triggerAt = System.currentTimeMillis() + WATCHDOG_INTERVAL_MS,
            pendingIntent = watchdogPendingIntent(context),
        )
    }

    private fun scheduleAt(context: Context, triggerAt: Long, pendingIntent: PendingIntent) {
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
            // Izin alarm exact belum ada: pakai alarm biasa yang tetap boleh saat idle.
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
        } else {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
        }
    }

    private fun heartbeatPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, HeartbeatReceiver::class.java)
            .setAction(HeartbeatReceiver.ACTION)
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun watchdogPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, HeartbeatReceiver::class.java)
            .setAction(HeartbeatReceiver.ACTION_WATCHDOG)
        return PendingIntent.getBroadcast(
            context,
            WATCHDOG_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
