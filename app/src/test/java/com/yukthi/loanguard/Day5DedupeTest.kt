package com.yukthi.loanguard

import com.yukthi.loanguard.core.Dedupe
import com.yukthi.loanguard.core.EvidenceChain
import com.yukthi.loanguard.core.EvidenceCodec
import com.yukthi.loanguard.core.withinWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class MemoryStore(var content: String? = null) : EvidenceStore {
    override fun read(): ReadResult = content?.let { ReadResult.Ok(it) } ?: ReadResult.Empty
    override fun write(plaintext: String) { content = plaintext }
    override fun delete(): Boolean {
        content = null
        return true
    }
}

private const val MINUTE = 60_000L
private const val NOW = 1_800_000_000_000L
private const val TEXT = "Pay now or we will call your family"

/** Repeats are judged by how far apart two times are, in either order. */
class Day5DedupeTest {
    private fun logWith(time: Long): EvidenceLog =
        EvidenceLog(MemoryStore()).apply { assertEquals(AddResult.Saved, add("SMS", TEXT, time)) }

    @Test
    fun laterRepeatIsDuplicateOnlyInsideTheWindow() {
        assertEquals(AddResult.Duplicate, logWith(NOW).add("SMS", TEXT, NOW + 5 * MINUTE))
        assertEquals(AddResult.Saved, logWith(NOW).add("SMS", TEXT, NOW + 11 * MINUTE))
    }

    @Test
    fun outOfOrderDeliveryIsJudgedByDistance() {
        assertEquals(AddResult.Duplicate, logWith(NOW).add("SMS", TEXT, NOW - 5 * MINUTE))
        assertEquals(AddResult.Saved, logWith(NOW).add("SMS", TEXT, NOW - 11 * MINUTE))
    }

    @Test
    fun recordDatedInTheFutureDoesNotSuppressLaterMessages() {
        val year = 365L * 24 * 60 * MINUTE
        val log = logWith(NOW + year)
        assertEquals(AddResult.Saved, log.add("SMS", TEXT, NOW))
        assertEquals(AddResult.Saved, log.add("SMS", TEXT, NOW + 11 * MINUTE))
    }

    @Test
    fun inboxLinesUseADayInEitherDirection() {
        val day = 24 * 60 * MINUTE
        fun add(time: Long) = logWith(NOW).add("SMS", TEXT, time, Dedupe.LINE_HISTORY)
        assertEquals(AddResult.Duplicate, add(NOW - day + MINUTE))
        assertEquals(AddResult.Saved, add(NOW - day - MINUTE))
        assertEquals(AddResult.Duplicate, add(NOW + day - MINUTE))
        assertEquals(AddResult.Saved, add(NOW + day + MINUTE))
    }

    @Test
    fun differentTextAtTheSameTimeIsKept() {
        val log = logWith(NOW)
        assertEquals(AddResult.Saved, log.add("SMS", "Pay today or else", NOW))
        assertEquals(2, log.state.value.records.size)
    }

    @Test
    fun extremeTimesDoNotOverflow() {
        val times = listOf(Long.MIN_VALUE, -1L, 0L, NOW, Long.MAX_VALUE)
        for (a in times) for (b in times) {
            // Only equal times, or -1 and 0, are close together.
            val close = a == b || setOf(a, b) == setOf(-1L, 0L)
            assertEquals("$a $b", close, withinWindow(a, b, 10 * MINUTE))
        }
        assertFalse(withinWindow(Long.MIN_VALUE, Long.MAX_VALUE, Long.MAX_VALUE))
        assertFalse(withinWindow(Long.MIN_VALUE, 0L, Long.MAX_VALUE))
        for (first in times) for (second in times) {
            val log = logWith(first)
            log.add("SMS", TEXT, second)
            assertTrue(EvidenceChain.verify(log.state.value.records))
        }
    }

    @Test
    fun savedRecordsAreNotRewrittenAndOldChainsStillVerify() {
        var old = EvidenceChain.append(emptyList(), NOW, "SMS", TEXT)
        old = EvidenceChain.append(old, NOW - 60 * MINUTE, "SMS", "an older message")
        val store = MemoryStore(EvidenceCodec.encode(old))
        val log = EvidenceLog(store).apply { load() }
        assertTrue(log.state.value.chainIntact)
        assertEquals(AddResult.Saved, log.add("SMS", TEXT, NOW - 2 * MINUTE))
        val after = EvidenceCodec.decode(store.content!!)!!
        assertEquals(old, after.take(old.size))
        assertTrue(EvidenceChain.verify(after))
    }
}
