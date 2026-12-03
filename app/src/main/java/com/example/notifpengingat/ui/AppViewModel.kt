package com.example.notifpengingat.ui

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.notifpengingat.data.AppRepository
import com.example.notifpengingat.data.ReminderEntity
import com.example.notifpengingat.util.AlarmScheduler
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AppViewModel(
    private val repository: AppRepository,
    private val application: Application,
) : ViewModel() {

    val notifications = repository.notifications.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    val reminders = repository.reminders.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    fun addReminder(title: String, note: String, triggerAt: Long, repeat: String = "none") {
        viewModelScope.launch {
            val reminder = repository.addReminder(title, note, triggerAt, repeat)
            AlarmScheduler(application).schedule(reminder)
        }
    }

    fun deleteReminder(reminder: ReminderEntity) {
        viewModelScope.launch {
            AlarmScheduler(application).cancel(reminder.id)
            repository.deleteReminder(reminder)
        }
    }

    fun clearNotifications() {
        viewModelScope.launch { repository.clearNotifications() }
    }

    fun rescheduleUpcoming() {
        viewModelScope.launch {
            repository.rescheduleUpcoming(AlarmScheduler(application))
        }
    }
}

@Suppress("UNCHECKED_CAST")
class AppViewModelFactory(private val application: Application) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(AppViewModel::class.java)) {
            return AppViewModel(AppRepository.getInstance(application), application) as T
        }
        throw IllegalArgumentException("ViewModel tidak dikenal: ${modelClass.name}")
    }
}
