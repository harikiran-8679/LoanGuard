package com.yukthi.loanguard

import com.yukthi.loanguard.core.ChatCapture
import com.yukthi.loanguard.core.Dedupe
import com.yukthi.loanguard.core.DropCounter
import com.yukthi.loanguard.core.EvidenceChain
import com.yukthi.loanguard.core.IncomingMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val THREAT = "Pay now or we will call all your contacts"
private const val TELUGU = "డబ్బు కట్టకపోతే మీ ఫోటోలు వైరల్ చేస్తాం. మీ బంధువులకు చెప్తాం"
private const val HINDI = "पैसे नहीं दिए तो पुलिस केस करेंगे और आपके रिश्तेदारों को बताएंगे"

private fun msg(text: String?, time: Long, sender: String? = "Agent", fromUser: Boolean = false) =
    IncomingMessage(sender, text, time, fromUser)

class ChatCaptureTest {
    private val source = ChatCapture.source("Chat", null)

    private fun EvidenceLog.capture(messages: List<IncomingMessage>, postTime: Long, history: Boolean = false) {
        for (t in ChatCapture.threats(messages, postTime, history)) add(source, t.text, t.timestampMillis, t.dedupe)
    }

    private fun log() = EvidenceLog(object : EvidenceStore {
        var content: String? = null
        override fun read() = content?.let { ReadResult.Ok(it) } ?: ReadResult.Empty
        override fun write(plaintext: String) { content = plaintext }
        override fun delete(): Boolean { content = null; return true }
    })

    private val bundle = listOf(
        msg("Hello", 1), msg("Are you there?", 2), msg(THREAT, 3), msg("Reply soon", 4), msg("Good night", 5)
    )

    @Test
    fun onlyTheThreatInABundleIsSavedAndRepostsAddNothing() {
        val log = log()
        log.capture(bundle, 100)
        log.capture(bundle + msg("Still waiting", 6), 200)
        assertEquals(1, log.state.value.records.size)
        assertEquals("Agent: $THREAT", log.state.value.records[0].text)
        assertEquals(3L, log.state.value.records[0].timestampMillis)
    }

    @Test
    fun olderThreatsAreNotSavedAgainWhenANewOneArrives() {
        val log = log()
        val two = bundle + msg("We will tell your family and file a police case", 6)
        log.capture(bundle, 100)
        log.capture(two, 200)
        log.capture(two, 300)
        assertEquals(2, log.state.value.records.size)
    }

    @Test
    fun sameWordsSentAgainLaterAreSaved() {
        val log = log()
        log.capture(listOf(msg(THREAT, 3)), 100)
        log.capture(listOf(msg(THREAT, 3), msg(THREAT, 900)), 1000)
        assertEquals(2, log.state.value.records.size)
    }

    @Test
    fun usersOwnReplyIsNotSaved() {
        assertTrue(ChatCapture.threats(listOf(msg(THREAT, 1, fromUser = true)), 10).isEmpty())
    }

    @Test
    fun emptyAndMissingValuesDoNotCrash() {
        val odd = listOf(msg(null, 1), msg("", 2), msg("   ", 3), msg(THREAT, 0, sender = null))
        val threats = ChatCapture.threats(odd, 50)
        assertEquals(1, threats.size)
        assertEquals(THREAT, threats[0].text)
        assertEquals(50L, threats[0].timestampMillis)
        assertEquals(Dedupe.LAST, threats[0].dedupe)
        assertTrue(ChatCapture.threats(emptyList(), 50).isEmpty())
    }

    @Test
    fun inboxLinesAreNotSavedAgainOnRepost() {
        val log = log()
        val lines = listOf(msg(THREAT, 0), msg("We will tell your family and file a police case", 0))
        log.capture(lines, 100, history = true)
        log.capture(lines + msg("ok", 0), 200, history = true)
        assertEquals(2, log.state.value.records.size)
    }

    @Test
    fun longMessageIsTruncatedWithoutSplittingAnEmoji() {
        val log = log()
        // "Agent: " is 7 characters, so the emoji straddles the 2,000 character limit.
        val long = THREAT + " " + "a".repeat(1999 - 7 - THREAT.length - 1) + "\uD83D\uDE00 tail"
        log.capture(listOf(msg(long, 1)), 10)
        // The note about what was cut follows on its own line.
        val stored = log.state.value.records[0].text.substringBefore('\n')
        assertEquals(1999, stored.length)
        assertFalse(stored.last().isHighSurrogate())
    }

    @Test
    fun teluguAndHindiThreatsInsideABundleAreSaved() {
        val log = log()
        log.capture(listOf(msg("Hi", 1), msg(TELUGU, 2), msg(HINDI, 3)), 10)
        assertEquals(2, log.state.value.records.size)
    }

    @Test
    fun fiftyMessageBundleIsFast() {
        val many = (1L..50L).map { msg(if (it % 10 == 0L) "$THREAT $it" else "ordinary message $it", it) }
        val log = log()
        val start = System.nanoTime()
        log.capture(many, 100)
        assertEquals(5, log.state.value.records.size)
        assertTrue((System.nanoTime() - start) / 1_000_000 < 1000)
    }

    @Test
    fun containsMessageNeedsSameSourceTextAndTime() {
        val chain = EvidenceChain.append(emptyList(), 5L, "s", "t")
        assertTrue(EvidenceChain.containsMessage(chain, "s", "t", 5L))
        assertFalse(EvidenceChain.containsMessage(chain, "s", "t", 6L))
        assertFalse(EvidenceChain.containsMessage(chain, "x", "t", 5L))
        assertFalse(EvidenceChain.containsMessage(chain, "s", "x", 5L))
    }

    @Test
    fun sourceCarriesTheConversationTitleWithoutItsMessageCount() {
        assertEquals("WhatsApp (notification)", ChatCapture.source("WhatsApp", null))
        assertEquals("WhatsApp (notification) - Loan group", ChatCapture.source("WhatsApp", "Loan group (3 messages)"))
    }

    @Test
    fun droppedThreatsAreCountedOnceEach() {
        var stored = 0
        val counter = DropCounter({ stored }, { stored = it })
        val threats = ChatCapture.threats(listOf(msg(THREAT, 1), msg(THREAT, 2)), 10)
        threats.forEach { counter.record("s", it) }
        threats.forEach { counter.record("s", it) }
        assertEquals(2, counter.count)
        counter.reset()
        assertEquals(0, counter.count)
    }
}
