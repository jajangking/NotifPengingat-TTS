package com.example.notifpengingat.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.room.migration.Migration
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "notifications")
data class NotifEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val postedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "reminders")
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val note: String = "",
    val triggerAt: Long,
    val createdAt: Long = System.currentTimeMillis(),
    val done: Boolean = false,
    val repeat: String = "none", // "none" atau "daily"
)

@Dao
interface NotifDao {
    @Query("SELECT * FROM notifications ORDER BY postedAt DESC LIMIT 500")
    fun observeNotifications(): Flow<List<NotifEntity>>

    @Insert
    suspend fun insert(item: NotifEntity)

    @Query("DELETE FROM notifications")
    suspend fun clear()
}

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders ORDER BY triggerAt ASC")
    fun observeReminders(): Flow<List<ReminderEntity>>

    @Insert
    suspend fun insert(item: ReminderEntity): Long

    @Update
    suspend fun update(item: ReminderEntity)

    @Delete
    suspend fun delete(item: ReminderEntity)

    @Query("SELECT * FROM reminders WHERE id = :id")
    suspend fun find(id: Long): ReminderEntity?

    @Query("SELECT * FROM reminders WHERE done = 0 AND triggerAt > :now ORDER BY triggerAt ASC")
    suspend fun upcoming(now: Long = System.currentTimeMillis()): List<ReminderEntity>
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE reminders ADD COLUMN repeat TEXT NOT NULL DEFAULT 'none'")
    }
}

@Database(entities = [NotifEntity::class, ReminderEntity::class], version = 2, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun notifDao(): NotifDao
    abstract fun reminderDao(): ReminderDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room
                    .databaseBuilder(context.applicationContext, AppDatabase::class.java, "notif-pengingat.db")
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { instance = it }
            }
    }
}
