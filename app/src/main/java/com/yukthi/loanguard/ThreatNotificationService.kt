package com.yukthi.loanguard

import android.app.Notification
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import com.yukthi.loanguard.core.ChatCapture
import com.yukthi.loanguard.core.IncomingMessage
import com.yukthi.loanguard.core.LineHistory
import java.util.concurrent.Executors

/**
 * Looks at each notification on this phone and saves only the threatening messages in it.
 * Anything else is dropped at once. Notification content is never logged.
 */
class ThreatNotificationService : NotificationListenerService() {
    private val worker = Executors.newSingleThreadExecutor()
    private val lineHistory = LineHistory()

    private class Read(val messages: List<IncomingMessage>, val conversation: String?, val history: Boolean)

    override fun onListenerConnected() {
        CaptureStatus.set(true)
        // Package names only, so apps already showing a notification can be offered.
        try {
            val list = WatchedApps.get(this)
            activeNotifications?.forEach { if (it.packageName != packageName) list.noteSeen(it.packageName) }
        } catch (e: Exception) {
            // The list fills up as notifications arrive.
        }
    }

    override fun onListenerDisconnected() {
        CaptureStatus.set(false)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null || sbn.packageName == packageName) return
        // Apps the user has not chosen are dropped here, before any of their text is looked at.
        val watch = WatchedApps.get(this)
        watch.noteSeen(sbn.packageName)
        if (!watch.isWatched(sbn.packageName) || sbn.isOngoing) return
        val notification = sbn.notification ?: return
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        // A malformed notification from another app must not crash the listener.
        val read = try {
            read(notification) ?: return
        } catch (e: Exception) {
            return
        }
        var messages = read.messages
        var newLines = false
        if (read.history) {
            // Compare with this notification's earlier post, so only added lines are looked at.
            val added = lineHistory.newLines(sbn.key, messages.map { it.text.orEmpty() })
            if (added != null) {
                newLines = true
                messages = added.map { IncomingMessage(messages.first().sender, it) }
            }
        }
        val threats = ChatCapture.threats(messages, sbn.postTime, read.history, newLines)
        if (threats.isEmpty()) return

        val appContext = applicationContext
        val app = sbn.packageName
        worker.execute {
            val label = try {
                val pm = appContext.packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(app, 0)).toString()
            } catch (e: Exception) {
                app
            }
            val source = ChatCapture.source(label, read.conversation)
            for (threat in threats) EvidenceRepository.capture(appContext, source, threat)
        }
    }

    /** Chat messages first, then inbox lines, then the single text of the notification. */
    private fun read(notification: Notification): Read? {
        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)
        if (style != null && style.messages.isNotEmpty()) {
            val user = style.user
            val messages = style.messages.map { message ->
                val person = message.person
                // By the Android contract a message with no sender was written by the phone's user.
                val fromUser = person == null ||
                    (person.key != null && person.key == user.key) ||
                    (person.name != null && person.name.toString() == user.name?.toString())
                IncomingMessage(person?.name?.toString(), message.text?.toString(), message.timestamp, fromUser)
            }
            return Read(messages, style.conversationTitle?.toString(), history = false)
        }

        val extras: Bundle = notification.extras ?: return null
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
        if (lines != null && lines.isNotEmpty()) {
            return Read(lines.map { IncomingMessage(title, it?.toString()) }, null, history = true)
        }
        val body = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString()
        return Read(listOf(IncomingMessage(title, body)), null, history = false)
    }

    override fun onDestroy() {
        CaptureStatus.set(false)
        worker.shutdown()
        super.onDestroy()
    }
}
