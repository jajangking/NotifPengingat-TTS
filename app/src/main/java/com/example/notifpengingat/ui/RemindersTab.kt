package com.example.notifpengingat.ui

import android.app.AlarmManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.notifpengingat.data.ReminderEntity
import com.example.notifpengingat.util.TimeInput
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RemindersTab(viewModel: AppViewModel, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val reminders by viewModel.reminders.collectAsState(initial = emptyList())
    var showAddDialog by remember { mutableStateOf(false) }

    val alarmManager = context.getSystemService(AlarmManager::class.java)
    val canScheduleExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        alarmManager.canScheduleExactAlarms()
    } else {
        true
    }

    Box(modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(16.dp)
                .padding(bottom = 72.dp),
        ) {
            if (!canScheduleExact) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Izin alarm belum aktif", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Aktifkan alarm pasang agar pengingat muncul tepat pada jam yang dipilih.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        TextButton(onClick = {
                            context.startActivity(
                                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                                    .setData(Uri.parse("package:${context.packageName}")),
                            )
                        }) {
                            Text("Buka pengaturan alarm")
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            Text(
                "Pengingat saya (${reminders.size})",
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(12.dp))

            if (reminders.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "Belum ada pengingat.\nTekan tombol + untuk membuat pengingat pada jam tertentu.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(reminders, key = { it.id }) { reminder ->
                        ReminderCard(
                            reminder = reminder,
                            onDelete = { viewModel.deleteReminder(reminder) },
                        )
                    }
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = { showAddDialog = true },
            icon = { Icon(Icons.Filled.Add, contentDescription = null) },
            text = { Text("Pengingat") },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp),
        )
    }

    if (showAddDialog) {
        AddReminderDialog(
            onDismiss = { showAddDialog = false },
            onSave = { title, note, timeMillis, repeat ->
                viewModel.addReminder(title, note, timeMillis, repeat)
                showAddDialog = false
            },
        )
    }
}

@Composable
private fun ReminderCard(reminder: ReminderEntity, onDelete: () -> Unit) {
    val format = SimpleDateFormat("EEE, dd MMM yyyy • HH:mm", Locale.getDefault())
    val status = when {
        reminder.done -> "Selesai"
        reminder.triggerAt <= System.currentTimeMillis() -> "Lewat"
        else -> "Akan datang"
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(reminder.title, style = MaterialTheme.typography.bodyLarge)
                Text(
                    format.format(Date(reminder.triggerAt)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (reminder.note.isNotBlank()) {
                    Text(reminder.note, style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    status + if (reminder.repeat == "daily") " • ulang harian" else "",
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = "Hapus pengingat")
            }
        }
    }
}

@Composable
private fun AddReminderDialog(
    onDismiss: () -> Unit,
    onSave: (title: String, note: String, triggerAt: Long, repeat: String) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var timeInput by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("none") }
    var error by remember { mutableStateOf<String?>(null) }

    fun saveAt(timeMillis: Long) {
        if (title.isBlank()) {
            error = "Judul pengingat wajib diisi"
            return
        }
        onSave(title.trim(), note.trim(), timeMillis, repeat)
    }

    fun saveFromInput() {
        val triggerAt = TimeInput.parse(timeInput)
        if (triggerAt == null) {
            error = "Format jam salah. Contoh: 19.00"
            return
        }
        saveAt(triggerAt)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pengingat baru") },
        text = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it; error = null },
                    label = { Text("Judul") },
                    placeholder = { Text("Minum obat") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Catatan (opsional)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = timeInput,
                    onValueChange = { timeInput = it; error = null },
                    label = { Text("Jam") },
                    placeholder = { Text("19.00") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "Tulis jam seperti 19.00 atau 21.00. Kalau sudah lewat, dipasang besok.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(
                        onClick = { saveAt(System.currentTimeMillis() + 5 * 60_000L) },
                        label = { Text("+5 menit") },
                    )
                    AssistChip(
                        onClick = { saveAt(System.currentTimeMillis() + 60 * 60_000L) },
                        label = { Text("+1 jam") },
                    )
                    FilterChip(
                        selected = repeat == "daily",
                        onClick = { repeat = if (repeat == "daily") "none" else "daily" },
                        label = { Text("Ulangi tiap hari") },
                    )
                }
                error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { saveFromInput() }) { Text("Simpan") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        },
    )
}
