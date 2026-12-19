package com.yukthi.loanguard

import com.yukthi.loanguard.core.ChatCapture
import com.yukthi.loanguard.core.IncomingMessage
import com.yukthi.loanguard.core.ThreatClassifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * The 12 benign messages the team lead sent to the vivo through WhatsApp (user-reported: none was stored).
 * Development regression cases, not holdout data. Each one goes through ChatCapture.threats, the function
 * ThreatNotificationService calls to decide what to store, shaped like a WhatsApp chat message
 * (a sender and its own time).
 */
class BenignNotifications12Test {
    private val messages: List<String> =
        javaClass.classLoader!!.getResourceAsStream("regression/benign_notifications_12.tsv")!!
            .bufferedReader(Charsets.UTF_8).readLines().filter { it.isNotBlank() }

    private fun at(hour: Int): Long =
        ZonedDateTime.of(2026, 12, 18, hour, 15, 0, 0, ZoneId.of("Asia/Kolkata")).toInstant().toEpochMilli()

    private fun stored(text: String, time: Long) =
        ChatCapture.threats(listOf(IncomingMessage("Friend", text, time)), time)

    @Test
    fun fileHasTwelveMessages() {
        assertEquals(12, messages.size)
    }

    @Test
    fun noneIsStoredAsThreatEvidence() {
        val failures = mutableListOf<String>()
        for ((i, text) in messages.withIndex()) {
            for (hour in listOf(14, 22)) {
                val saved = stored(text, at(hour))
                val hits = ThreatClassifier.classify(text, at(hour)).hits.joinToString { "${it.category}=${it.phrase}" }
                println("benign12 #${i + 1} hour=$hour stored=${saved.size} hits=[$hits]")
                if (saved.isNotEmpty()) failures += "#${i + 1} at $hour:00 [$hits]"
            }
        }
        assertTrue("stored as threats: $failures", failures.isEmpty())
    }
}
