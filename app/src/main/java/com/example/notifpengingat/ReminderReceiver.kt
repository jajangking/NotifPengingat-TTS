package com.example.notifpengingat

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.notifpengingat.data.AppRepository
import com.example.notifpengingat.util.AlarmScheduler
import com.example.notifpengingat.util.ReminderAnnouncer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Dijalankan AlarmManager tepat pada jam pengingat. */
class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_SHOW) return

        val id = intent.getLongExtra(EXTRA_ID, -1L)
        if (id == -1L) return

        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "Pengingat" }
        val note = intent.getStringExtra(EXTRA_NOTE).orEmpty()
        val repeat = intent.getStringExtra(EXTRA_REPEAT).orEmpty()

        Notifier(context).showReminder(id, title, note)
        ReminderAnnouncer.announce(context, title, note)

        val pendingResult = goAsync()
        scope.launch {
            try {
                val repository = AppRepository.getInstance(context)
                if (repeat == "daily") {
                    // Pengingat harian: geser ke hari berikutnya lalu pasang ulang.
                    val current = repository.findReminder(id)
                    if (current != null) {
                        var next = current.triggerAt
                        val day = 24 * 60 * 60 * 1_000L
                        while (next <= System.currentTimeMillis()) next += day
                        val updated = current.copy(triggerAt = next, done = false, repeat = "daily")
                        repository.updateReminder(updated)
                        AlarmScheduler(context).schedule(updated)
                    }
                } else {
                    repository.markDone(id)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Gagal memproses pengingat", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_SHOW = "com.example.notifpengingat.SHOW_REMINDER"
        const val EXTRA_ID = "reminder_id"
        const val EXTRA_TITLE = "reminder_title"
        const val EXTRA_NOTE = "reminder_note"
        const val EXTRA_TRIGGER_AT = "reminder_trigger_at"
        const val EXTRA_REPEAT = "reminder_repeat"

        private const val TAG = "ReminderReceiver"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
