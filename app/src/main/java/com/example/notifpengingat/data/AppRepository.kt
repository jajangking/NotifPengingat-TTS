package com.example.notifpengingat.data

import android.content.Context
import com.example.notifpengingat.util.AlarmScheduler

class AppRepository private constructor(private val db: AppDatabase) {

    val notifications = db.notifDao().observeNotifications()
    val reminders = db.reminderDao().observeReminders()

    suspend fun saveNotification(packageName: String, appName: String, title: String, text: String) {
        db.notifDao().insert(
            NotifEntity(
                packageName = packageName,
                appName = appName,
                title = title,
                text = text,
            ),
        )
    }

    suspend fun clearNotifications() {
        db.notifDao().clear()
    }

    suspend fun addReminder(
        title: String,
        note: String,
        triggerAt: Long,
        repeat: String = "none",
    ): ReminderEntity {
        val entity = ReminderEntity(title = title, note = note, triggerAt = triggerAt, repeat = repeat)
        val id = db.reminderDao().insert(entity)
        return entity.copy(id = id)
    }

    suspend fun deleteReminder(reminder: ReminderEntity) {
        db.reminderDao().delete(reminder)
    }

    suspend fun updateReminder(reminder: ReminderEntity) {
        db.reminderDao().update(reminder)
    }

    suspend fun findReminder(id: Long): ReminderEntity? = db.reminderDao().find(id)

    suspend fun markDone(id: Long) {
        db.reminderDao().find(id)?.let { reminder ->
            db.reminderDao().update(reminder.copy(done = true))
        }
    }

    /** Menjadwalkan ulang pengingat yang belum lewat (dipakai setelah HP nyala ulang / app dibuka). */
    suspend fun rescheduleUpcoming(scheduler: AlarmScheduler) {
        db.reminderDao().upcoming().forEach { reminder -> scheduler.schedule(reminder) }
    }

    companion object {
        @Volatile
        private var instance: AppRepository? = null

        fun getInstance(context: Context): AppRepository =
            instance ?: synchronized(this) {
                instance ?: AppRepository(AppDatabase.getInstance(context)).also { instance = it }
            }
    }
}
