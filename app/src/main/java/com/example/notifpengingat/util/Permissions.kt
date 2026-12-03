package com.example.notifpengingat.util

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import com.example.notifpengingat.NotificationReaderService

object Permissions {

    fun isNotificationListenerEnabled(context: Context): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners",
        ).orEmpty()

        val ownComponent = ComponentName(context, NotificationReaderService::class.java).flattenToString()
        return enabled.split(":").any { it == ownComponent }
    }
}
