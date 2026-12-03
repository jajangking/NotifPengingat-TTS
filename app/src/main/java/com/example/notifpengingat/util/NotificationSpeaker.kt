package com.example.notifpengingat.util

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

data class VoiceOption(val name: String, val language: String, val quality: Int)

private data class PendingSpeech(val text: String, val delayMs: Long)
private data class Utterance(val text: String, val attempts: Int)

/**
 * Menuturkan isi notifikasi lewat TextToSpeech.
 * Inisialisasi dilakukan di main thread karena TextToSpeech membutuhkan Looper.
 */
object NotificationSpeaker {

    private var tts: TextToSpeech? = null
    private var ready = false
    private val waiting = ArrayDeque<PendingSpeech>()
    private val initCallbacks = mutableListOf<(Boolean) -> Unit>()
    private val handler = Handler(Looper.getMainLooper())
    private val utterances = ConcurrentHashMap<String, Utterance>()
    private var appContext: Context? = null
    private var activeUtterances = 0
    private var focusRequest: AudioFocusRequest? = null

    fun speak(context: Context, text: String, delayMs: Long = DEFAULT_DELAY_MS) {
        if (text.isBlank()) return
        Log.i(TAG, "TTS dipanggil: $text")
        synchronized(this) {
            ensureInitialized(context)
            if (ready) {
                scheduleSpeak(context, text, delayMs)
            } else {
                waiting.addLast(PendingSpeech(text, delayMs))
            }
        }
    }

    private fun scheduleSpeak(context: Context, text: String, delayMs: Long) {
        if (delayMs <= 0) {
            speakNow(context, text)
        } else {
            handler.postDelayed({ speakNow(context, text) }, delayMs)
        }
    }

    /** Inisialisasi TTS kalau belum, lalu panggil callback. */
    fun prepare(context: Context, callback: (Boolean) -> Unit) {
        synchronized(this) {
            if (ready) {
                callback(true)
            } else {
                initCallbacks.add(callback)
                ensureInitialized(context)
            }
        }
    }

    /** Versi blocking, dipakai CLI. */
    fun prepareBlocking(context: Context, timeoutMs: Long = 6_000): Boolean {
        val latch = CountDownLatch(1)
        val result = booleanArrayOf(false)
        prepare(context) { ok ->
            result[0] = ok
            latch.countDown()
        }
        return try {
            latch.await(timeoutMs, TimeUnit.MILLISECONDS)
            result[0]
        } catch (_: InterruptedException) {
            false
        }
    }

    private fun ensureInitialized(context: Context) {
        if (tts != null) return
        handler.post {
            synchronized(this) {
                if (tts == null) {
                    tts = TextToSpeech(context.applicationContext) { status ->
                        onInitialized(context, status)
                    }
                }
            }
        }
    }

    private fun onInitialized(context: Context, status: Int) {
        synchronized(this) {
            appContext = context.applicationContext
            if (status != TextToSpeech.SUCCESS) {
                Log.e(TAG, "Gagal inisialisasi TTS: $status")
                initCallbacks.forEach { it(false) }
                initCallbacks.clear()
                return
            }

            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) {
                    utteranceId?.let { utterances.remove(it) }
                    utteranceFinished()
                }

                override fun onError(utteranceId: String?) {
                    utteranceFinished()
                    val failed = utteranceId?.let { utterances.remove(it) } ?: return
                    if (failed.attempts < 2) {
                        // Mesin TTS sering mati di HP OEM saat background: coba ulang.
                        handler.postDelayed({
                            synchronized(this) {
                                if (ready && appContext != null) {
                                    val newId = "notif-${System.currentTimeMillis()}-retry"
                                    utterances[newId] = failed.copy(attempts = failed.attempts + 1)
                                    tts?.speak(failed.text, TextToSpeech.QUEUE_ADD, Bundle(), newId)
                                    Log.i(TAG, "TTS retry ${failed.attempts + 1}")
                                }
                            }
                        }, 1_200)
                    } else {
                        Log.e(TAG, "TTS gagal setelah 3 percobaan: ${failed.text}")
                    }
                }
            })

            val savedName = AppSettings.ttsVoiceName(context)
            var voiceApplied = false
            if (!savedName.isNullOrBlank()) {
                val voice = tts?.voices?.find { it.name == savedName }
                if (voice != null) {
                    voiceApplied = tts?.setVoice(voice) == TextToSpeech.SUCCESS
                }
            }
            if (!voiceApplied) {
                val locale = Locale.Builder().setLanguage("id").setRegion("ID").build()
                val result = tts?.setLanguage(locale)
                if (result == TextToSpeech.LANG_MISSING_DATA ||
                    result == TextToSpeech.LANG_NOT_SUPPORTED
                ) {
                    tts?.setLanguage(Locale.getDefault())
                }
            }

            // USAGE_NOTIFICATION diizinkan OEM untuk audio latar belakang.
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            tts?.setAudioAttributes(attributes)

            ready = true
            while (waiting.isNotEmpty()) {
                val pending = waiting.removeFirst()
                scheduleSpeak(context, pending.text, pending.delayMs)
            }
            initCallbacks.forEach { it(true) }
            initCallbacks.clear()
        }
    }

    private fun speakNow(context: Context, text: String) {
        val instance = tts ?: return
        val audioManager = context.getSystemService(AudioManager::class.java)
        cachedAudioManager = audioManager
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val pauseMusic = AppSettings.ttsPauseMusic(context)
        val gain = if (pauseMusic) {
            AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
        } else {
            AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
        }
        synchronized(this) {
            // Minta focus sekali per sesi. Kalau masih ada suara lain, jangan menumpuk.
            if (activeUtterances == 0 && focusRequest == null) {
                val request = AudioFocusRequest.Builder(gain)
                    .setAudioAttributes(attributes)
                    .setOnAudioFocusChangeListener { }
                    .build()
                focusRequest = request
                val focusResult = audioManager.requestAudioFocus(request)
                Log.i(TAG, "audioFocus gain=$gain result=$focusResult")
            }
            activeUtterances++
        }
        val params = Bundle()
        val utteranceId = "notif-${System.currentTimeMillis()}-${activeUtterances}"
        utterances[utteranceId] = Utterance(text, 0)
        instance.speak(text, TextToSpeech.QUEUE_ADD, params, utteranceId)

        // Watchdog: kalau mesin TTS mati tanpa mengirim onDone/onError,
        // focus tetap dilepas supaya musik naik lagi volumenya.
        val timeoutMs = maxOf(4_000L, text.length * 90L + 2_000L)
        handler.postDelayed({
            synchronized(this) {
                if (utterances.remove(utteranceId) != null) utteranceFinished()
            }
        }, timeoutMs)
    }

    private fun utteranceFinished() {
        synchronized(this) {
            if (activeUtterances > 0) activeUtterances--
            if (activeUtterances == 0) {
                focusRequest?.let { request ->
                    val audioManager = getAudioManager()
                    audioManager?.abandonAudioFocusRequest(request)
                }
                focusRequest = null
            }
        }
    }

    private var cachedAudioManager: AudioManager? = null
    fun bindAudioManager(context: Context) {
        cachedAudioManager = context.applicationContext.getSystemService(AudioManager::class.java)
    }
    private fun getAudioManager(): AudioManager? = cachedAudioManager

    fun engineInfo(): String {
        val instance = tts ?: return "belum terinisialisasi"
        val engines = instance.engines
        return if (engines.isNullOrEmpty()) {
            "tidak ada"
        } else {
            engines.joinToString { "${it.label} (${it.name})" }
        }
    }

    fun voiceOptions(): List<VoiceOption> {
        val voices = tts?.voices ?: return emptyList()
        return voices
            .map { VoiceOption(it.name, it.locale.toLanguageTag(), it.quality) }
            .sortedWith(compareBy({ it.language }, { it.name }))
    }

    fun currentVoiceName(): String? = tts?.voice?.name

    fun applyVoice(name: String): Boolean {
        val voice = tts?.voices?.find { it.name == name } ?: return false
        return tts?.setVoice(voice) == TextToSpeech.SUCCESS
    }

    fun indonesianVoice(): VoiceOption? =
        voiceOptions()
            .filter { it.language.equals("id", ignoreCase = true) || it.language.startsWith("id-") }
            .maxByOrNull { it.quality }

    fun useIndonesianVoice(): Boolean {
        val voice = indonesianVoice() ?: return false
        return applyVoice(voice.name)
    }

    fun shutdown() {
        synchronized(this) {
            tts?.shutdown()
            tts = null
            ready = false
            waiting.clear()
            initCallbacks.clear()
            utterances.clear()
            activeUtterances = 0
            focusRequest = null
        }
    }

    const val DEFAULT_DELAY_MS = 900L
    private const val TAG = "NotificationSpeaker"
}
