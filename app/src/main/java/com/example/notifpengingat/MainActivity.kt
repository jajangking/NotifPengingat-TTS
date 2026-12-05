package com.example.notifpengingat

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.notifpengingat.ui.AppViewModel
import com.example.notifpengingat.ui.AppViewModelFactory
import com.example.notifpengingat.ui.MainScreen
import com.example.notifpengingat.ui.NotifPengingatTheme
import com.example.notifpengingat.util.HeartbeatScheduler
import com.example.notifpengingat.util.NotificationSpeaker

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Panaskan mesin TTS & layanan penjaga sejak aplikasi dibuka.
        NotificationSpeaker.prepare(applicationContext) { }
        KeepAliveService.start(this)
        HeartbeatScheduler.schedule(this)

        val startTab = if (intent.getStringExtra(Notifier.EXTRA_OPEN_TAB) == Notifier.TAB_REMINDER) 1 else 0

        setContent {
            NotifPengingatTheme {
                val application = LocalContext.current.applicationContext as Application
                val viewModel: AppViewModel = viewModel(factory = AppViewModelFactory(application))
                MainScreen(viewModel = viewModel, startTab = startTab)
            }
        }
    }
}
