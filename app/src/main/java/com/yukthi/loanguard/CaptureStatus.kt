package com.yukthi.loanguard

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Whether the system has the notification listener connected right now. False until it says so. */
object CaptureStatus {
    private val mutable = MutableStateFlow(false)
    val running: StateFlow<Boolean> = mutable.asStateFlow()

    fun set(connected: Boolean) {
        mutable.value = connected
    }
}

fun hasNotificationAccess(context: Context): Boolean =
    context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

/** Asks the system to reconnect the listener, only when access is on and it is not connected. */
fun restartCaptureIfStopped(context: Context) {
    if (!hasNotificationAccess(context) || CaptureStatus.running.value) return
    try {
        NotificationListenerService.requestRebind(ComponentName(context, ThreatNotificationService::class.java))
    } catch (e: Exception) {
        // Not supported on this phone. The screen keeps saying capture is not running.
    }
}

/** Opens the first of these screens that the phone has. False if none opens. */
fun openFirstScreen(context: Context, vararg intents: Intent): Boolean {
    for (intent in intents) {
        try {
            context.startActivity(intent)
            return true
        } catch (e: Exception) {
            // Not every phone has every settings screen.
        }
    }
    return false
}
