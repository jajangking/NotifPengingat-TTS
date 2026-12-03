package com.example.notifpengingat.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.notifpengingat.data.NotifEntity
import com.example.notifpengingat.util.AppSettings
import com.example.notifpengingat.util.Permissions
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun NotificationsTab(viewModel: AppViewModel, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val notifications by viewModel.notifications.collectAsState(initial = emptyList())
    var listenerEnabled by remember { mutableStateOf(Permissions.isNotificationListenerEnabled(context)) }
    var onlyWhatsApp by remember { mutableStateOf(false) }
    var ttsFilter by remember { mutableStateOf(AppSettings.ttsFilterEnabled(context)) }

    val listenerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        listenerEnabled = Permissions.isNotificationListenerEnabled(context)
    }
    val postLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    LaunchedEffect(Unit) {
        val needPostPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        if (needPostPermission) postLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    val visible = if (onlyWhatsApp) {
        notifications.filter { it.packageName.contains("whatsapp", ignoreCase = true) }
    } else {
        notifications
    }

    Column(modifier.fillMaxSize().padding(16.dp)) {
        if (!listenerEnabled) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("Akses notifikasi belum aktif", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Aktifkan di Pengaturan agar aplikasi bisa membaca notifikasi masuk " +
                            "(termasuk WhatsApp) dan menyimpannya di sini.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(onClick = {
                        listenerLauncher.launch(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    }) {
                        Text("Buka pengaturan akses notifikasi")
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                "Notifikasi masuk (${visible.size})",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { viewModel.clearNotifications() }) { Text("Hapus semua") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = onlyWhatsApp,
                onClick = { onlyWhatsApp = !onlyWhatsApp },
                label = { Text("Lihat WhatsApp") },
            )
            FilterChip(
                selected = ttsFilter,
                onClick = {
                    val next = !ttsFilter
                    ttsFilter = next
                    AppSettings.setTtsFilterEnabled(context, next)
                    if (next) AppSettings.useWhatsappFilter(context)
                },
                label = { Text("Bacakan WhatsApp saja") },
            )
        }
        Spacer(Modifier.height(12.dp))

        if (visible.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "Belum ada notifikasi tersimpan.\nAktifkan akses notifikasi, lalu tunggu notifikasi masuk.",
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(visible, key = { it.id }) { notification ->
                    NotificationCard(notification)
                }
            }
        }
    }
}

@Composable
private fun NotificationCard(notification: NotifEntity) {
    val timeFormat = SimpleDateFormat("dd MMM yyyy, HH:mm:ss", Locale.getDefault())
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = notification.appName.ifBlank { notification.packageName },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = timeFormat.format(Date(notification.postedAt)),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            if (notification.title.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(notification.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2)
            }
            if (notification.text.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    notification.text,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
