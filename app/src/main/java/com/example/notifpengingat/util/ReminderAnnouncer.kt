package com.example.notifpengingat.util

import android.content.Context

/** Membacakan pengingat yang sudah tiba lewat TTS. */
object ReminderAnnouncer {

    fun announce(context: Context, title: String, note: String) {
        if (!AppSettings.canSpeakNow(context)) return
        val time = TimeInput.format(System.currentTimeMillis())
        val detail = note.ifBlank { "" }
        val text = buildString {
            append("Sekarang jam ").append(time).append(". ")
            append(title)
            if (detail.isNotBlank()) append(". ").append(detail)
        }.trim()
        // Jeda sedikit lebih lama agar suara notifikasi pengingat selesai dulu.
        NotificationSpeaker.speak(context, text, delayMs = 1_200L)
    }
}
