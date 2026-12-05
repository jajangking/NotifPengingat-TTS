package com.example.notifpengingat

import android.content.BroadcastReceiver
import android.content.Context
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.service.notification.NotificationListenerService
import com.example.notifpengingat.data.AppRepository
import com.example.notifpengingat.util.AlarmScheduler
import com.example.notifpengingat.util.HeartbeatScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Pasang ulang alarm setelah HP dinyalakan atau aplikasi diperbarui. */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val actions = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            "android.intent.action.LOCKED_BOOT_COMPLETED",
            Intent.ACTION_MY_PACKAGE_REPLACED,
        )
        if (intent.action !in actions) return

        KeepAliveService.start(context)
        HeartbeatScheduler.schedule(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            NotificationListenerService.requestRebind(
                ComponentName(context, NotificationReaderService::class.java),
            )
        }

        val pendingResult = goAsync()
        scope.launch {
            try {
                AppRepository.getInstance(context).rescheduleUpcoming(AlarmScheduler(context))
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
