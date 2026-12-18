package com.yukthi.loanguard

import com.yukthi.loanguard.core.EvidenceChain
import com.yukthi.loanguard.core.EvidenceCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeStore(var content: String? = null) : EvidenceStore {
    var unreadable = false
    var failWrites = false
    override fun read(): ReadResult = when {
        unreadable -> ReadResult.Corrupted
        else -> content?.let { ReadResult.Ok(it) } ?: ReadResult.Empty
    }
    override fun write(plaintext: String) {
        if (failWrites) throw java.io.IOException("disk full")
        content = plaintext
    }
    override fun delete(): Boolean {
        content = null
        unreadable = false
        return true
    }
}

class EvidenceLogTest {
    @Test
    fun savesAndReloads() {
        val store = FakeStore()
        assertEquals(AddResult.Saved, EvidenceLog(store).add("manual", "pay now", 1L))
        val log = EvidenceLog(store).apply { load() }
        assertEquals(1, log.state.value.records.size)
        assertEquals(RepoStatus.Ok, log.state.value.status)
        assertTrue(log.state.value.chainIntact)
    }

    @Test
    fun sameThreatTwiceInARowIsSavedOnce() {
        val log = EvidenceLog(FakeStore())
        assertEquals(AddResult.Saved, log.add("SMS", "threat", 1L))
        assertNotEquals(AddResult.Saved, log.add("SMS", "threat", 2L))
        assertEquals(AddResult.Saved, log.add("WhatsApp", "threat", 3L))
        assertEquals(2, log.state.value.records.size)
    }

    @Test
    fun longTextIsLimitedAndStillDeduplicated() {
        val log = EvidenceLog(FakeStore())
        assertEquals(AddResult.Saved, log.add("manual", "a".repeat(5000), 1L))
        assertEquals("a".repeat(2000) + "\n[truncated: original 5000 characters]", log.state.value.records[0].text)
        assertNotEquals(AddResult.Saved, log.add("manual", "a".repeat(5000), 2L))
        assertEquals(1999, EvidenceLog.limit("a".repeat(1999) + "\uD83D\uDE00").substringBefore('\n').length)
    }

    @Test
    fun invalidDataIsCorruptedAndLeftUntouched() {
        val store = FakeStore("not an evidence file")
        val log = EvidenceLog(store).apply { load() }
        assertEquals(RepoStatus.Corrupted, log.state.value.status)
        assertNotEquals(AddResult.Saved, log.add("SMS", "threat", 1L))
        assertEquals("not an evidence file", store.content)
    }

    @Test
    fun unreadableFileIsNeverOverwritten() {
        val store = FakeStore("secret").apply { unreadable = true }
        val log = EvidenceLog(store)
        assertNotEquals(AddResult.Saved, log.add("SMS", "threat", 1L))
        assertEquals(RepoStatus.Corrupted, log.state.value.status)
        assertEquals("secret", store.content)
    }

    @Test
    fun brokenChainIsShownButNotExtended() {
        var chain = EvidenceChain.append(emptyList(), 1L, "SMS", "first")
        chain = listOf(chain[0].copy(text = "edited"))
        val original = EvidenceCodec.encode(chain)
        val store = FakeStore(original)
        val log = EvidenceLog(store).apply { load() }
        assertFalse(log.state.value.chainIntact)
        assertEquals(1, log.state.value.records.size)
        assertNotEquals(AddResult.Saved, log.add("SMS", "threat", 2L))
        assertEquals(original, store.content)
    }

    @Test
    fun failedWriteChangesNothing() {
        val store = FakeStore()
        val log = EvidenceLog(store)
        store.failWrites = true
        assertNotEquals(AddResult.Saved, log.add("SMS", "threat", 1L))
        assertTrue(log.state.value.records.isEmpty())
    }

    @Test
    fun clearResetsACorruptedState() {
        val store = FakeStore("garbage")
        val log = EvidenceLog(store).apply { load() }
        assertTrue(log.clear())
        assertEquals(RepoStatus.Empty, log.state.value.status)
        assertEquals(AddResult.Saved, log.add("SMS", "threat", 1L))
    }
}
