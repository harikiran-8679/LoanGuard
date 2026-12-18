package com.yukthi.loanguard

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.yukthi.loanguard.core.ThreatClassifier
import java.util.concurrent.Executors

/**
 * Looks at each notification on this phone and saves only the threatening ones.
 * Anything else is dropped at once. Notification content is never logged.
 */
class ThreatNotificationService : NotificationListenerService() {
    private val worker = Executors.newSingleThreadExecutor()

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null || sbn.packageName == packageName || sbn.isOngoing) return
        val notification = sbn.notification ?: return
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val body = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        val text = listOf(title, body).filter { it.isNotBlank() }.joinToString(": ")
        if (text.isEmpty() || !ThreatClassifier.classify(text, sbn.postTime).isThreat) return

        val appContext = applicationContext
        val source = sbn.packageName
        val time = sbn.postTime
        worker.execute {
            val label = try {
                val pm = appContext.packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(source, 0)).toString()
            } catch (e: Exception) {
                source
            }
            try {
                EvidenceRepository.addThreat(appContext, "$label (notification)", text, time)
            } catch (e: Exception) {
                // Never crash the listener. The message is not logged.
            }
        }
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }
}
