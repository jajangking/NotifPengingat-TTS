package com.example.notifpengingat.util

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager

/** Pengaturan sederhana yang disimpan lokal. */
object AppSettings {

    private const val PREF_NAME = "settings"
    private const val KEY_TTS_ENABLED = "tts_enabled"
    private const val KEY_TTS_HEADSET_ONLY = "tts_headset_only" // kompatibel dengan versi lama
    private const val KEY_TTS_HEADSET_MODE = "tts_headset_mode" // always | headset | bluetooth
    private const val KEY_TTS_FILTER_ENABLED = "tts_filter_enabled"
    private const val KEY_TTS_PACKAGES = "tts_packages"
    private const val KEY_TTS_VOICE_NAME = "tts_voice_name"
    private const val KEY_TTS_LANG_FILTER = "tts_lang_filter"
    private const val KEY_TTS_PAUSE_MUSIC = "tts_pause_music"
    private const val KEY_HEARTBEAT_ENABLED = "heartbeat_enabled"

    private val WHATSAPP_PACKAGES = setOf("com.whatsapp", "com.whatsapp.w4b")

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun ttsEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_TTS_ENABLED, true)

    fun setTtsEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_TTS_ENABLED, enabled).apply()
    }

    fun headsetOnly(context: Context): Boolean = ttsHeadsetMode(context) != "always"

    fun setHeadsetOnly(context: Context, enabled: Boolean) {
        setTtsHeadsetMode(context, if (enabled) "headset" else "always")
    }

    /** always | headset (kabel/BT) | bluetooth (khusus BT) */
    fun ttsHeadsetMode(context: Context): String {
        val saved = prefs(context).getString(KEY_TTS_HEADSET_MODE, null)
        if (saved != null) return saved
        return if (prefs(context).getBoolean(KEY_TTS_HEADSET_ONLY, false)) "headset" else "always"
    }

    fun setTtsHeadsetMode(context: Context, mode: String) {
        prefs(context).edit().putString(KEY_TTS_HEADSET_MODE, mode).apply()
    }

    /** Nama suara TTS yang dipilih (null = bawaan sistem). */
    fun ttsVoiceName(context: Context): String? =
        prefs(context).getString(KEY_TTS_VOICE_NAME, null)

    fun setTtsVoiceName(context: Context, name: String?) {
        prefs(context).edit().putString(KEY_TTS_VOICE_NAME, name).apply()
    }

    /** false = musik cuma dikecilkan (duck) dan lanjut jalan; true = musik dijeda. */
    fun ttsPauseMusic(context: Context): Boolean =
        prefs(context).getBoolean(KEY_TTS_PAUSE_MUSIC, false)

    fun setTtsPauseMusic(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_TTS_PAUSE_MUSIC, enabled).apply()
    }

    /**
     * Alarm denyut untuk membangunkan proses yang dibekukan XOS.
     * Default aktif supaya notifikasi tetap terbaca saat aplikasi di latar belakang.
     */
    fun heartbeatEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_HEARTBEAT_ENABLED, true)

    fun setHeartbeatEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_HEARTBEAT_ENABLED, enabled).apply()
    }

    /** Kalau true, daftar suara hanya menampilkan bahasa Indonesia (id). */
    fun ttsLanguageFilter(context: Context): Boolean =
        prefs(context).getBoolean(KEY_TTS_LANG_FILTER, true)

    fun setTtsLanguageFilter(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_TTS_LANG_FILTER, enabled).apply()
    }

    /** Filter TTS hanya untuk package tertentu. Default: WhatsApp. */
    fun ttsFilterEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_TTS_FILTER_ENABLED, true)

    fun setTtsFilterEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_TTS_FILTER_ENABLED, enabled).apply()
    }

    fun ttsPackages(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_TTS_PACKAGES, null) ?: WHATSAPP_PACKAGES

    fun setTtsPackages(context: Context, packages: Set<String>) {
        prefs(context).edit().putStringSet(KEY_TTS_PACKAGES, packages).apply()
    }

    fun useWhatsappFilter(context: Context) {
        setTtsPackages(context, WHATSAPP_PACKAGES)
        setTtsFilterEnabled(context, true)
    }

    /** Cek apakah notifikasi dari package ini boleh dibacakan. */
    fun shouldSpeak(context: Context, packageName: String): Boolean {
        if (!ttsFilterEnabled(context)) return true
        return ttsPackages(context).any { allowed ->
            packageName == allowed || packageName.startsWith("$allowed.")
        }
    }

    /** True kalau TTS boleh bersuara (selalu, atau hanya saat headset/bluetooth tersambung). */
    fun canSpeakNow(context: Context): Boolean {
        if (!ttsEnabled(context)) return false
        if (!headsetOnly(context)) return true

        val audioManager = context.getSystemService(AudioManager::class.java)
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val bluetoothTypes = setOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        )
        val headsetTypes = bluetoothTypes + setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        )
        return when (ttsHeadsetMode(context)) {
            "bluetooth" -> outputs.any { it.type in bluetoothTypes }
            "headset" -> outputs.any { it.type in headsetTypes }
            else -> true
        }
    }
}
