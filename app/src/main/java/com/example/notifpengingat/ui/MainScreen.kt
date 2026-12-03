package com.example.notifpengingat.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.material3.ExperimentalMaterial3Api

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(viewModel: AppViewModel, startTab: Int = 0) {
    var selectedTab by remember { mutableIntStateOf(startTab) }

    // Pasang ulang alarm yang masih akan datang setiap kali aplikasi dibuka.
    LaunchedEffect(Unit) { viewModel.rescheduleUpcoming() }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Baca Notif & Pengingat") })
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Filled.Notifications, contentDescription = null) },
                    label = { Text("Notifikasi") },
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Filled.Alarm, contentDescription = null) },
                    label = { Text("Pengingat") },
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                    label = { Text("Suara") },
                )
            }
        },
    ) { innerPadding ->
        when (selectedTab) {
            0 -> NotificationsTab(viewModel, Modifier.padding(innerPadding))
            1 -> RemindersTab(viewModel, Modifier.padding(innerPadding))
            2 -> VoiceTab(viewModel, Modifier.padding(innerPadding))
        }
    }
}
