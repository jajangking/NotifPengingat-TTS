package com.example.notifpengingat

import android.Manifest
import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.notifpengingat.data.AppRepository
import com.example.notifpengingat.data.ReminderEntity
import com.example.notifpengingat.util.AlarmScheduler
import com.example.notifpengingat.util.AppSettings
import com.example.notifpengingat.util.HeartbeatScheduler
import com.example.notifpengingat.util.NotificationSpeaker
import com.example.notifpengingat.util.Permissions
import com.example.notifpengingat.util.ReminderAnnouncer
import com.example.notifpengingat.util.TimeInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * CLI lokal untuk debug lewat adb shell:
 *   adb shell am broadcast -a com.example.notifpengingat.CLI --es cmd "help"
 * Hasil bisa dibaca dengan: adb logcat -s NotifCLI:I
 *
 * Receiver ini sengaja diekspor agar bisa dipanggil shell, tetapi perintah
 * diabaikan pada build release (BuildConfig.DEBUG == false).
 */
class CliReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION || !BuildConfig.DEBUG) return

        val command = intent.getStringExtra(EXTRA_CMD).orEmpty()
        if (command.isBlank()) {
            log("Kirim perintah dengan --es cmd \"help\"")
            return
        }

        val pendingResult = goAsync()
        scope.launch {
            try {
                execute(context, command)
            } catch (e: Exception) {
                log("ERROR: ${e.javaClass.simpleName}: ${e.message}")
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun execute(context: Context, command: String) {
        val repo = AppRepository.getInstance(context)
        val parts = command.trim().split(Regex("\\s+"))

        fun arg(name: String): String? {
            val index = parts.indexOf("--$name")
            if (index < 0 || index + 1 >= parts.size) return null
            val value = StringBuilder()
            var cursor = index + 1
            while (cursor < parts.size && !parts[cursor].startsWith("--")) {
                if (value.isNotEmpty()) value.append(' ')
                value.append(parts[cursor])
                cursor++
            }
            return value.toString().ifBlank { null }
        }

        when (parts[0].lowercase()) {
            "help" -> log(
                "CMD: help | status | notif list [n] | notif clear | " +
                    "heartbeat on|off|status|now | " +
                    "reminder list | reminder add --title X [--note Y] [--repeat daily] " +
                    "(--time 19.00 | --in DETIK | --at MILLIS) | " +
                    "reminder fire ID | reminder delete ID | " +
                    "tts on|off|status|headset always|on|bluetooth | " +
                    "tts filter on|off|whatsapp|add --package X|list | " +
                    "tts voice list|set --name X|id | tts lang id|all | tts music pause|duck | tts test --text ...",
            )

            "status" -> {
                val postGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                        PackageManager.PERMISSION_GRANTED
                } else {
                    true
                }
                val exactGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
                } else {
                    true
                }
                val notifications = repo.notifications.first()
                val reminders = repo.reminders.first()
                log(
                    "listener=${Permissions.isNotificationListenerEnabled(context)} " +
                        "postNotification=$postGranted exactAlarm=$exactGranted " +
                        "notifications=${notifications.size} reminders=${reminders.size}",
                )
            }

            "notif" -> when (parts.getOrNull(1)?.lowercase()) {
                "list" -> {
                    val limit = parts.getOrNull(2)?.toIntOrNull() ?: 20
                    val items = repo.notifications.first().take(limit)
                    if (items.isEmpty()) log("notif: kosong")
                    items.forEach {
                        log("notif id=${it.id} app=${it.appName} title=${it.title} text=${it.text} at=${it.postedAt}")
                    }
                }

                "poll" -> log(
                    NotificationReaderService.instance?.debugPollNow()
                        ?: "poll: layanan pembaca notifikasi belum berjalan",
                )

                "clear" -> {
                    repo.clearNotifications()
                    log("notif: dihapus semua")
                }

                else -> log("CMD: notif list [n] | notif poll | notif clear")
            }

            "reminder" -> when (parts.getOrNull(1)?.lowercase()) {
                "list" -> {
                    val items = repo.reminders.first()
                    if (items.isEmpty()) log("reminder: kosong")
                    items.forEach {
                        log(
                            "reminder id=${it.id} title=${it.title} note=${it.note} " +
                                "triggerAt=${it.triggerAt} done=${it.done} repeat=${it.repeat}",
                        )
                    }
                }

                "add" -> {
                    val title = arg("title") ?: run { log("ERROR: --title wajib"); return }
                    val note = arg("note").orEmpty()
                    val triggerAt = arg("at")?.toLongOrNull()
                        ?: arg("time")?.let { TimeInput.parse(it) }
                        ?: arg("in")?.toLongOrNull()?.let { System.currentTimeMillis() + it * 1_000L }
                        ?: run { log("ERROR: butuh --time 19.00, --in DETIK, atau --at MILLIS"); return }
                    if (triggerAt <= System.currentTimeMillis()) {
                        log("ERROR: waktu sudah lewat")
                        return
                    }
                    val repeat = if (arg("repeat")?.lowercase() == "daily") "daily" else "none"
                    val reminder: ReminderEntity = repo.addReminder(title, note, triggerAt, repeat)
                    AlarmScheduler(context).schedule(reminder)
                    log(
                        "reminder added id=${reminder.id} title=${reminder.title} " +
                            "triggerAt=${reminder.triggerAt} repeat=${reminder.repeat}",
                    )
                }

                "fire" -> {
                    val id = parts.getOrNull(2)?.toLongOrNull()
                        ?: run { log("ERROR: reminder fire ID"); return }
                    val reminder = repo.reminders.first().find { it.id == id }
                        ?: run { log("ERROR: reminder id=$id tidak ada"); return }
                    Notifier(context).showReminder(id, reminder.title, reminder.note)
                    ReminderAnnouncer.announce(context, reminder.title, reminder.note)
                    repo.markDone(id)
                    log("reminder fired id=$id")
                }

                "delete" -> {
                    val id = parts.getOrNull(2)?.toLongOrNull()
                        ?: run { log("ERROR: reminder delete ID"); return }
                    val reminder = repo.reminders.first().find { it.id == id }
                        ?: run { log("ERROR: reminder id=$id tidak ada"); return }
                    AlarmScheduler(context).cancel(id)
                    repo.deleteReminder(reminder)
                    log("reminder deleted id=$id")
                }

                else -> log("CMD: reminder list | reminder add ... | reminder fire ID | reminder delete ID")
            }

            "tts" -> when (parts.getOrNull(1)?.lowercase()) {
                "on" -> {
                    AppSettings.setTtsEnabled(context, true)
                    log("tts: ON")
                }

                "off" -> {
                    AppSettings.setTtsEnabled(context, false)
                    log("tts: OFF")
                }

                "headset" -> {
                    val mode = when (parts.getOrNull(2)?.lowercase()) {
                        "on" -> "headset"
                        "off", "always" -> "always"
                        "bluetooth", "bt" -> "bluetooth"
                        else -> null
                    }
                    if (mode == null) {
                        log("CMD: tts headset always | tts headset on | tts headset bluetooth")
                    } else {
                        AppSettings.setTtsHeadsetMode(context, mode)
                        log(
                            "tts headsetMode=$mode (${
                                when (mode) {
                                    "bluetooth" -> "hanya Bluetooth"
                                    "headset" -> "headset kabel atau Bluetooth"
                                    else -> "selalu bersuara"
                                }
                            })",
                        )
                    }
                }

                "status" -> log(
                    "ttsEnabled=${AppSettings.ttsEnabled(context)} " +
                        "headsetMode=${AppSettings.ttsHeadsetMode(context)} " +
                        "filter=${AppSettings.ttsFilterEnabled(context)} " +
                        "packages=${AppSettings.ttsPackages(context).joinToString()} " +
                        "langFilter=${AppSettings.ttsLanguageFilter(context)} " +
                        "musicPause=${AppSettings.ttsPauseMusic(context)} " +
                        "voice=${NotificationSpeaker.currentVoiceName() ?: AppSettings.ttsVoiceName(context) ?: "bawaan"} " +
                        "canSpeakNow=${AppSettings.canSpeakNow(context)} " +
                        "engines=${NotificationSpeaker.engineInfo()}",
                )

                "filter" -> when (parts.getOrNull(2)?.lowercase()) {
                    "on" -> {
                        AppSettings.setTtsFilterEnabled(context, true)
                        log("tts filter: ON")
                    }

                    "off" -> {
                        AppSettings.setTtsFilterEnabled(context, false)
                        log("tts filter: OFF (semua notifikasi dibacakan)")
                    }

                    "whatsapp" -> {
                        AppSettings.useWhatsappFilter(context)
                        log("tts filter: WhatsApp saja")
                    }

                    "add" -> {
                        val packageName = arg("package") ?: parts.getOrNull(3)
                        if (packageName.isNullOrBlank()) {
                            log("ERROR: tts filter add --package com.whatsapp")
                        } else {
                            val updated = AppSettings.ttsPackages(context) + packageName
                            AppSettings.setTtsPackages(context, updated)
                            AppSettings.setTtsFilterEnabled(context, true)
                            log("tts filter ditambahkan: $packageName")
                        }
                    }

                    "list" -> log(
                        "tts filter=${AppSettings.ttsFilterEnabled(context)} " +
                            "packages=${AppSettings.ttsPackages(context).joinToString()}",
                    )

                    else -> log("CMD: tts filter on|off|whatsapp|add --package X|list")
                }

                "lang" -> {
                    val indonesianOnly = parts.getOrNull(2)?.lowercase() != "all"
                    AppSettings.setTtsLanguageFilter(context, indonesianOnly)
                    log("tts langFilter=${if (indonesianOnly) "id (Bahasa Indonesia saja)" else "semua bahasa"}")
                }

                "music" -> {
                    val pause = parts.getOrNull(2)?.lowercase() != "duck"
                    AppSettings.setTtsPauseMusic(context, pause)
                    log("tts music=${if (pause) "dijeda saat TTS" else "dikecilkan saat TTS"}")
                }

                "voice" -> when (parts.getOrNull(2)?.lowercase()) {
                    "list" -> {
                        if (!NotificationSpeaker.prepareBlocking(context)) {
                            log("ERROR: TTS gagal diinisialisasi")
                        } else {
                            val all = NotificationSpeaker.voiceOptions()
                            val shown = if (AppSettings.ttsLanguageFilter(context)) {
                                all.filter {
                                    it.language.equals("id", ignoreCase = true) ||
                                        it.language.startsWith("id-")
                                }
                            } else {
                                all
                            }
                            log("suara tersedia (${shown.size}):")
                            if (shown.isEmpty()) log("  tidak ada suara Indonesia; coba: tts lang all")
                            shown.forEach {
                                log("  ${it.name} | ${it.language} | quality=${it.quality}")
                            }
                        }
                    }

                    "set" -> {
                        val name = arg("name") ?: run { log("ERROR: tts voice set --name NAMA"); return }
                        if (!NotificationSpeaker.prepareBlocking(context)) {
                            log("ERROR: TTS gagal diinisialisasi")
                        } else if (NotificationSpeaker.applyVoice(name)) {
                            AppSettings.setTtsVoiceName(context, name)
                            log("suara dipilih: $name")
                        } else {
                            log("ERROR: suara '$name' tidak ditemukan")
                        }
                    }

                    "id" -> {
                        if (!NotificationSpeaker.prepareBlocking(context)) {
                            log("ERROR: TTS gagal diinisialisasi")
                        } else {
                            val voice = NotificationSpeaker.indonesianVoice()
                            if (voice == null) {
                                log("Tidak ada suara Bahasa Indonesia. Coba: tts lang all")
                            } else if (NotificationSpeaker.applyVoice(voice.name)) {
                                AppSettings.setTtsVoiceName(context, voice.name)
                                AppSettings.setTtsLanguageFilter(context, true)
                                log("suara Indonesia dipilih: ${voice.name} (${voice.language})")
                            }
                        }
                    }

                    else -> log("CMD: tts voice list | tts voice set --name X | tts voice id")
                }

                "test" -> {
                    val text = arg("text") ?: "Tes baca notifikasi dari CLI"
                    NotificationSpeaker.speak(context, text, delayMs = 0)
                    log("tts test: \"$text\"")
                }

                else -> log("CMD: tts on | tts off | tts headset on|off | tts status | tts test --text ...")
            }

            "heartbeat" -> when (parts.getOrNull(1)?.lowercase()) {
                "on" -> {
                    AppSettings.setHeartbeatEnabled(context, true)
                    HeartbeatScheduler.schedule(context)
                    log("heartbeat: ON (interval ${HeartbeatScheduler.INTERVAL_MS / 1000} detik)")
                }

                "off" -> {
                    AppSettings.setHeartbeatEnabled(context, false)
                    HeartbeatScheduler.cancel(context)
                    log("heartbeat: OFF")
                }

                "now" -> {
                    context.sendBroadcast(
                        Intent(context, HeartbeatReceiver::class.java)
                            .setAction(HeartbeatReceiver.ACTION),
                    )
                    log("heartbeat: broadcast dikirim")
                }

                "status" -> log(
                    "heartbeat=${AppSettings.heartbeatEnabled(context)} " +
                        "interval=${HeartbeatScheduler.INTERVAL_MS / 1000}s " +
                        "listener=${NotificationReaderService.instance != null}",
                )

                else -> log("CMD: heartbeat on|off|status|now")
            }

            else -> log("Perintah tidak dikenal: $command. Ketik help.")
        }
    }

    private fun log(message: String) {
        Log.i(TAG, message)
    }

    companion object {
        const val ACTION = "com.example.notifpengingat.CLI"
        const val EXTRA_CMD = "cmd"
        private const val TAG = "NotifCLI"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
