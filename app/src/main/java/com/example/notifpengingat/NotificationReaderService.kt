package com.example.notifpengingat

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import android.util.LruCache
import com.example.notifpengingat.data.AppRepository
import com.example.notifpengingat.util.AppSettings
import com.example.notifpengingat.util.HeartbeatScheduler
import com.example.notifpengingat.util.NotificationSpeaker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Mendengarkan semua notifikasi yang muncul (termasuk WhatsApp).
 * Izin "Notification access" harus diaktifkan manual oleh pengguna lewat Setting.
 */
class NotificationReaderService : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pollJob: Job? = null
    private val heartbeatPollInFlight = java.util.concurrent.atomic.AtomicBoolean(false)

    /** True setelah listener benar-benar terhubung dan cache awal sudah diisi. */
    @Volatile
    private var listenerConnected = false

    /** Kunci notifikasi yang sudah diproses: key + postTime. */
    private val seen = object : LruCache<String, Long>(MAX_SEEN) {
        @Synchronized
        fun markSeen(id: String): Boolean {
            if (get(id) != null) return false
            put(id, System.currentTimeMillis())
            return true
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        Log.i(TAG, "onCreate")
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        Log.i(TAG, "onListenerConnected")
        startAsForeground()
        // Ambil notifikasi yang sudah aktif saat izin baru diaktifkan. Yang lama
        // hanya disimpan; yang masih baru (mis. masuk saat proses mati) dibacakan.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT_WATCH) {
            val recentCutoff = System.currentTimeMillis() - RECENT_SPEAK_WINDOW_MS
            activeNotifications?.forEach {
                processNotification(it, "connect", speak = it.postTime >= recentCutoff)
            }
        }
        startPolling()
        HeartbeatScheduler.schedule(this)
        listenerConnected = true
    }

    override fun onListenerDisconnected() {
        listenerConnected = false
        Log.w(TAG, "onListenerDisconnected")
        // Jangan matikan polling: activeNotifications akan null selama terputus,
        // lalu otomatis bekerja lagi setelah rebind berhasil.
        startPolling()
        Handler(Looper.getMainLooper()).postDelayed({
            runCatching {
                requestRebind(ComponentName(this, NotificationReaderService::class.java))
                Log.i(TAG, "requestRebind dikirim")
            }.onFailure { Log.w(TAG, "requestRebind gagal", it) }
        }, REBIND_DELAY_MS)
        super.onListenerDisconnected()
    }

    /**
     * XOS/Transsion sering tidak mengirim callback onNotificationPosted ke aplikasi
     * yang sedang di latar belakang. Polling ini memakai binder sync (activeNotifications)
     * sehingga notifikasi baru tetap terdeteksi selama proses masih hidup.
     */
    private fun startPolling() {
        if (pollJob?.isActive == true) return
        Log.i(TAG, "polling dimulai")
        pollJob = scope.launch {
            var cycles = 0
            while (isActive) {
                delay(POLL_INTERVAL_MS)
                cycles++
                runCatching {
                    val active = activeNotifications
                    if (active == null) {
                        if (cycles % 15 == 0) Log.w(TAG, "polling: activeNotifications null")
                    } else {
                        if (cycles % 15 == 0) {
                            Log.i(TAG, "polling hidup: ${active.size} notifikasi aktif")
                        }
                        active.forEach { processNotification(it, "poll") }
                    }
                }.onFailure { Log.w(TAG, "polling gagal", it) }
            }
        }
    }

    /** Dipakai CLI untuk memeriksa kondisi listener dari luar. */
    fun debugPollNow(): String {
        val executor = java.util.concurrent.Executors.newSingleThreadExecutor()
        return try {
            val future = executor.submit<String> {
                val active = activeNotifications
                if (active == null) {
                    "poll: activeNotifications=null"
                } else {
                    val detail = active.joinToString("; ") { "${it.packageName}/${it.id}" }
                    "poll: ${active.size} aktif [$detail]"
                }
            }
            try {
                future.get(3, java.util.concurrent.TimeUnit.SECONDS)
            } catch (_: java.util.concurrent.TimeoutException) {
                "poll TIMEOUT: binder activeNotifications macet"
            }
        } catch (e: Exception) {
            "poll ERROR: ${e.javaClass.simpleName}: ${e.message}"
        } finally {
            executor.shutdownNow()
        }
    }

    /**
     * Cek notifikasi aktif sekali dan bacakan yang baru. Dipakai oleh alarm
     * denyut saat proses dibangunkan dari kondisi beku.
     */
    fun pollOnceAndSpeak(): String {
        if (!listenerConnected) {
            return "listener belum terhubung"
        }
        if (!heartbeatPollInFlight.compareAndSet(false, true)) {
            return "pengecekan sebelumnya masih berjalan"
        }
        return try {
            val active = activeNotifications
            if (active == null) {
                "activeNotifications=null"
            } else {
                active.forEach { processNotification(it, "heartbeat") }
                "${active.size} notifikasi aktif diproses"
            }
        } catch (t: Throwable) {
            "ERROR: ${t.javaClass.simpleName}: ${t.message}"
        } finally {
            heartbeatPollInFlight.set(false)
        }
    }

    private fun processNotification(
        sbn: StatusBarNotification,
        source: String,
        speak: Boolean = true,
    ) {
        // Sertakan isi notifikasi supaya update pesan pada key yang sama tetap terbaca.
        val extras = sbn.notification.extras
        val fingerprint = buildString {
            append(extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty())
            append('|')
            append(extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty())
        }.hashCode()
        val id = "${sbn.key}@${sbn.postTime}@$fingerprint"
        if (!seen.markSeen(id)) return
        if (source != "callback") {
            Log.i(TAG, "$source menemukan pkg=${sbn.packageName} key=${sbn.key} speak=$speak")
        }
        save(sbn, speak)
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
        Log.i(TAG, "onNotificationPosted pkg=${sbn.packageName} key=${sbn.key}")
        processNotification(sbn, "callback")
    }

    private fun save(sbn: StatusBarNotification, speak: Boolean) {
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
            if (speak && allowedByFilter && canSpeakNow) {
                val spoken = buildString {
                    append(appName).append(": ")
                    if (title.isNotBlank()) append(title).append(". ")
                    if (text.isNotBlank()) append(text)
                }.trim()
                NotificationSpeaker.speak(applicationContext, spoken)
            } else {
                Log.i(
                    TAG,
                    "TTS dilewati: pkg=${sbn.packageName} minta=$speak filter=$allowedByFilter bisaBicara=$canSpeakNow",
                )
            }
        }
    }

    override fun onDestroy() {
        listenerConnected = false
        Log.w(TAG, "onDestroy")
        pollJob?.cancel()
        pollJob = null
        if (instance === this) instance = null
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        @Volatile
        var instance: NotificationReaderService? = null
            private set

        /** Minta sistem memasang ulang listener setelah proses dibangunkan. */
        fun rebind(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                runCatching {
                    NotificationListenerService.requestRebind(
                        ComponentName(context, NotificationReaderService::class.java),
                    )
                }.onFailure { Log.w(TAG, "requestRebind gagal", it) }
            }
        }

        private const val TAG = "NotificationReader"
        private const val CHANNEL_LISTENER = "listener"
        private const val FOREGROUND_ID = 2001
        private const val POLL_INTERVAL_MS = 2_000L
        private const val REBIND_DELAY_MS = 3_000L
        private const val RECENT_SPEAK_WINDOW_MS = 120_000L
        private const val MAX_SEEN = 500
    }
}
