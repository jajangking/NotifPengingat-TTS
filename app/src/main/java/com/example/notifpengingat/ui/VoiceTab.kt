package com.example.notifpengingat.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.notifpengingat.util.AppSettings
import com.example.notifpengingat.util.NotificationSpeaker
import com.example.notifpengingat.util.VoiceOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun VoiceTab(viewModel: AppViewModel, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var voices by remember { mutableStateOf<List<VoiceOption>>(emptyList()) }
    var currentVoice by remember { mutableStateOf(NotificationSpeaker.currentVoiceName()) }
    var langFilter by remember { mutableStateOf(AppSettings.ttsLanguageFilter(context)) }
    var ttsEnabled by remember { mutableStateOf(AppSettings.ttsEnabled(context)) }
    var musicPause by remember { mutableStateOf(AppSettings.ttsPauseMusic(context)) }
    var headsetMode by remember { mutableStateOf(AppSettings.ttsHeadsetMode(context)) }
    val powerManager = context.getSystemService(PowerManager::class.java)
    var ignoringBattery by remember {
        mutableStateOf(powerManager.isIgnoringBatteryOptimizations(context.packageName))
    }
    var message by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        val ok = withContext(Dispatchers.IO) { NotificationSpeaker.prepareBlocking(context) }
        if (ok) {
            voices = NotificationSpeaker.voiceOptions()
            currentVoice = NotificationSpeaker.currentVoiceName()
        } else {
            message = "TTS gagal diinisialisasi. Cek mesin TTS di HP."
        }
    }

    val shownVoices = if (langFilter) {
        voices.filter {
            it.language.equals("id", ignoreCase = true) || it.language.startsWith("id-")
        }
    } else {
        voices
    }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Suara & Bahasa TTS", style = MaterialTheme.typography.titleLarge)

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Tetap jalan saat aplikasi ditutup", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Matikan Battery optimization / aktifkan Auto-start di pengaturan HP " +
                        "(di Infinix/Transsion: Keamanan → Auto-start). Jangan Force stop dari Settings.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(8.dp))
                Button(onClick = {
                    val uri = Uri.parse("package:${context.packageName}")
                    val intent = if (!ignoringBattery && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).setData(uri)
                    } else {
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(uri)
                    }
                    runCatching { context.startActivity(intent) }
                        .onFailure { message = "Tidak bisa membuka pengaturan HP ini." }
                }) {
                    Text(if (ignoringBattery) "Buka pengaturan aplikasi" else "Izinkan background")
                }
                if (ignoringBattery) {
                    Text("Battery optimization: sudah dimatikan", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Bacakan notifikasi", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Matikan kalau tidak ingin notifikasi dibacakan",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Switch(
                        checked = ttsEnabled,
                        onCheckedChange = {
                            ttsEnabled = it
                            AppSettings.setTtsEnabled(context, it)
                        },
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Jeda musik (bukan ducking)", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Matikan = musik tetap jalan, volume diturunkan saat TTS",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Switch(
                        checked = musicPause,
                        onCheckedChange = {
                            musicPause = it
                            AppSettings.setTtsPauseMusic(context, it)
                        },
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Hanya Bahasa Indonesia", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Daftar suara hanya menampilkan suara id",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Switch(
                        checked = langFilter,
                        onCheckedChange = {
                            langFilter = it
                            AppSettings.setTtsLanguageFilter(context, it)
                        },
                    )
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                modifier = Modifier.weight(1f),
                onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) { NotificationSpeaker.prepareBlocking(context) }
                        val voice = NotificationSpeaker.indonesianVoice()
                        if (voice != null && NotificationSpeaker.applyVoice(voice.name)) {
                            AppSettings.setTtsVoiceName(context, voice.name)
                            AppSettings.setTtsLanguageFilter(context, true)
                            langFilter = true
                            currentVoice = voice.name
                            message = "Memakai suara ${voice.name} (${voice.language})"
                        } else {
                            message = "Suara Bahasa Indonesia tidak tersedia di HP ini."
                        }
                    }
                },
            ) {
                Text("Pakai suara ID")
            }
            OutlinedButton(
                modifier = Modifier.weight(1f),
                onClick = {
                    NotificationSpeaker.speak(context, "Halo, ini contoh suara Bahasa Indonesia.")
                    message = "Mencoba membacakan teks..."
                },
            ) {
                Text("Tes suara")
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Kapan TTS bersuara", style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = headsetMode == "always",
                        onClick = {
                            headsetMode = "always"
                            AppSettings.setTtsHeadsetMode(context, "always")
                        },
                        label = { Text("Selalu") },
                    )
                    FilterChip(
                        selected = headsetMode == "headset",
                        onClick = {
                            headsetMode = "headset"
                            AppSettings.setTtsHeadsetMode(context, "headset")
                        },
                        label = { Text("Headset") },
                    )
                    FilterChip(
                        selected = headsetMode == "bluetooth",
                        onClick = {
                            headsetMode = "bluetooth"
                            AppSettings.setTtsHeadsetMode(context, "bluetooth")
                        },
                        label = { Text("Bluetooth saja") },
                    )
                }
                Text(
                    "Notifikasi tetap tersimpan; hanya suaranya yang menunggu perangkat terhubung.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        Text(
            "Suara saat ini: ${currentVoice ?: "bawaan sistem"}",
            style = MaterialTheme.typography.bodyMedium,
        )
        if (message.isNotBlank()) {
            Text(message, style = MaterialTheme.typography.bodySmall)
        }

        Text(
            "Daftar suara (${shownVoices.size})",
            style = MaterialTheme.typography.titleMedium,
        )
        if (shownVoices.isEmpty()) {
            Text(
                "Tidak ada suara yang cocok. Matikan filter Bahasa Indonesia untuk melihat semua suara.",
                style = MaterialTheme.typography.bodyMedium,
            )
        } else {
            shownVoices.forEach { voice ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(12.dp),
                    ) {
                        RadioButton(
                            selected = currentVoice == voice.name,
                            onClick = {
                                scope.launch {
                                    withContext(Dispatchers.IO) { NotificationSpeaker.prepareBlocking(context) }
                                    if (NotificationSpeaker.applyVoice(voice.name)) {
                                        AppSettings.setTtsVoiceName(context, voice.name)
                                        currentVoice = voice.name
                                        message = "Memakai suara ${voice.name}"
                                    } else {
                                        message = "Gagal mengubah suara."
                                    }
                                }
                            },
                        )
                        Column(Modifier.weight(1f)) {
                            Text(voice.name, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "${voice.language} • kualitas ${voice.quality}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }
    }
}
