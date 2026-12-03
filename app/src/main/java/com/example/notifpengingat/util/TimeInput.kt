package com.example.notifpengingat.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Parser jam sederhana: "19.00" atau "19:00". */
object TimeInput {

    fun format(timeMillis: Long): String =
        SimpleDateFormat("HH.mm", Locale.getDefault()).format(Date(timeMillis))

    /**
     * Mengubah "19.00" menjadi epoch millis.
     * Kalau jam itu sudah lewat hari ini, dipasang untuk besok.
     */
    fun parse(input: String, now: Long = System.currentTimeMillis()): Long? {
        val cleaned = input.trim().replace(':', '.')
        val parts = cleaned.split('.')
        if (parts.size != 2) return null

        val hour = parts[0].toIntOrNull() ?: return null
        val minute = parts[1].toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null

        val calendar = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (calendar.timeInMillis <= now) {
            calendar.add(Calendar.DAY_OF_YEAR, 1)
        }
        return calendar.timeInMillis
    }
}
