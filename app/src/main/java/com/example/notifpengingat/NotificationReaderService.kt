package com.example.notifpengingat

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.example.notifpengingat.data.AppRepository
import com.example.notifpengingat.util.AppSettings
import com.example.notifpengingat.util.NotificationSpeaker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Mendengarkan semua notifikasi yang muncul (termasuk WhatsApp).
 * Izin "Notification access" harus diaktifkan manual oleh pengguna lewat Setting.
 */
class NotificationReaderService : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onListenerConnected() {
        super.onListenerConnected()
        startAsForeground()
        // Ambil juga notifikasi yang sudah aktif saat izin baru diaktifkan.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT_WATCH) {
            activeNotifications?.forEach { save(it) }
        }
    }

    /** Menjaga proses tetap hidup saat aplikasi di-swipe dari recent apps. */
    private fun startAsForeground() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(CHANNEL_LISTENER) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_LISTENER,
                        "Pembaca notifikasi",
                        NotificationManager.IMPORTANCE_LOW,
                    ).apply { description = "Menjaga pembaca notifikasi tetap aktif" },
                )
            }
        }
        val notification = NotificationCompat.Builder(this, CHANNEL_LISTENER)
            .setSmallIcon(R.drawable.ic_stat_alarm)
            .setContentTitle("Pembaca notifikasi aktif")
            .setContentText("Notifikasi masuk dibacakan lewat TTS")
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                FOREGROUND_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(FOREGROUND_ID, notification)
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        save(sbn)
    }

    private fun save(sbn: StatusBarNotification) {
        // Jangan menyimpan notifikasi pengingat dari aplikasi ini sendiri.
        if (sbn.packageName == packageName) return

        val extras = sbn.notification.extras
        val title = (extras.getCharSequence(Notification.EXTRA_TITLE)
            ?: extras.getCharSequence(Notification.EXTRA_TITLE_BIG))?.toString().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT))?.toString().orEmpty()

        if (title.isBlank() && text.isBlank()) return

        val appName = try {
            val applicationInfo = packageManager.getApplicationInfo(sbn.packageName, 0)
            packageManager.getApplicationLabel(applicationInfo).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            sbn.packageName
        }

        scope.launch {
            runCatching {
                AppRepository.getInstance(applicationContext).saveNotification(
                    packageName = sbn.packageName,
                    appName = appName,
                    title = title,
                    text = text,
                )
            }.onFailure { Log.e(TAG, "Gagal menyimpan notifikasi", it) }

            // Bacakan notifikasi masuk lewat TTS (untuk dipakai dengan headset saat berkendara).
            val allowedByFilter = AppSettings.shouldSpeak(applicationContext, sbn.packageName)
            val canSpeakNow = AppSettings.canSpeakNow(applicationContext)
            if (allowedByFilter && canSpeakNow) {
                val spoken = buildString {
                    append(appName).append(": ")
                    if (title.isNotBlank()) append(title).append(". ")
                    if (text.isNotBlank()) append(text)
                }.trim()
                NotificationSpeaker.speak(applicationContext, spoken)
            } else {
                Log.i(
                    TAG,
                    "TTS dilewati: pkg=${sbn.packageName} filter=$allowedByFilter bisaBicara=$canSpeakNow",
                )
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val TAG = "NotificationReader"
        const val CHANNEL_LISTENER = "listener"
        const val FOREGROUND_ID = 2001
    }
}
