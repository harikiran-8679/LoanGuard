package com.yukthi.loanguard

import com.yukthi.loanguard.core.ChainCheck
import com.yukthi.loanguard.core.EvidenceChain
import com.yukthi.loanguard.core.EvidenceCodec
import com.yukthi.loanguard.core.EvidenceRecord
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Day 11 (B): the Evidence screen's chain-check status. It is computed from the records shown, by
 * EvidenceChain.verify, for every new record list; success is never a default and never carried over.
 * Synthetic records only.
 */
class Day11ChainCheckTest {
    private class Store(var content: String? = null) : EvidenceStore {
        var unavailable = false
        override fun read(): ReadResult = when {
            unavailable -> ReadResult.TemporaryFailure
            else -> content?.let { ReadResult.Ok(it) } ?: ReadResult.Empty
        }
        override fun write(plaintext: String) { content = plaintext }
        override fun delete(): Boolean { content = null; return true }
    }

    /** What EvidenceScreen computes: readable = status Ok or Empty. */
    private fun screen(log: EvidenceLog): ChainCheck {
        val s = log.state.value
        return ChainCheck.of(s.records, s.status == RepoStatus.Ok || s.status == RepoStatus.Empty)
    }

    private fun chain(n: Int): List<EvidenceRecord> {
        var c = emptyList<EvidenceRecord>()
        repeat(n) { c = EvidenceChain.append(c, 1_796_099_400_000L + it * 60_000L, MANUAL_SOURCE, "Synthetic threat $it from FakeLend Demo") }
        return c
    }

    @Test
    fun neverPassesByDefault() {
        assertEquals(ChainCheck.NO_RECORDS, ChainCheck.of(emptyList(), readable = true))
        assertEquals(ChainCheck.NOT_RUN, ChainCheck.of(emptyList(), readable = false))
        // Records that cannot be trusted as read are not checked and not passed.
        assertEquals(ChainCheck.NOT_RUN, ChainCheck.of(chain(2), readable = false))
        // A fresh repository, before anything is loaded.
        assertEquals(ChainCheck.NO_RECORDS, screen(EvidenceLog(Store())))
    }

    @Test
    fun passesAndFailsOnExactlyTheRecordsGiven() {
        val good = chain(3)
        assertEquals(ChainCheck.PASSED, ChainCheck.of(good, true))
        val edited = good.toMutableList().also { it[1] = it[1].copy(text = "changed") }
        assertEquals(ChainCheck.FAILED, ChainCheck.of(edited, true))
        assertEquals(ChainCheck.FAILED, ChainCheck.of(listOf(good[0], good[2]), true))
        // The earlier pass is not carried into another record set.
        assertEquals(ChainCheck.PASSED, ChainCheck.of(good, true))
    }

    @Test
    fun followsLoadSaveDeleteAndUnavailable() {
        val store = Store()
        val log = EvidenceLog(store)
        log.load()
        assertEquals(ChainCheck.NO_RECORDS, screen(log))
        log.add(MANUAL_SOURCE, "Synthetic: pay now or we call your family (FakeLend Demo)", 1_796_099_400_000L)
        assertEquals(ChainCheck.PASSED, screen(log))

        // The stored chain is changed behind the app's back: the next load shows a failure, not the earlier pass.
        val tampered = EvidenceCodec.decode(store.content!!)!!.map { it.copy(text = it.text + " edited") }
        store.content = EvidenceCodec.encode(tampered)
        log.load()
        assertEquals(ChainCheck.FAILED, screen(log))

        log.clear()
        assertEquals(ChainCheck.NO_RECORDS, screen(log))

        store.content = EvidenceCodec.encode(chain(2))
        store.unavailable = true
        log.load()
        assertEquals(ChainCheck.NOT_RUN, screen(log))
        store.unavailable = false
        log.load()
        assertEquals(ChainCheck.PASSED, screen(log))
    }
}
