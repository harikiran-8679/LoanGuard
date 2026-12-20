package com.yukthi.loanguard

import com.yukthi.loanguard.core.EvidenceChain
import com.yukthi.loanguard.core.EvidenceJson
import com.yukthi.loanguard.core.EvidenceRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Day 11: the worked examples in docs/EVIDENCE_SECURITY.md, made with the app's real EvidenceChain and EvidenceJson.
 * Synthetic records with fictional lender names only. Writes the JSON files to app/build/d11-evidence/ so the
 * independent tools/verify_evidence.py can be run on them by hand (commands are in the document).
 */
class Day11EvidenceExamplesTest {
    private val out = File("build/d11-evidence").apply { mkdirs() }

    private fun intact(): List<EvidenceRecord> {
        var c = emptyList<EvidenceRecord>()
        c = EvidenceChain.append(c, T0, MANUAL_SOURCE, TEXT0)
        c = EvidenceChain.append(c, T1, SOURCE1, TEXT1)
        c = EvidenceChain.append(c, T2, LINK_GUARD_SOURCE, TEXT2)
        return c
    }

    private fun write(name: String, records: List<EvidenceRecord>) =
        File(out, "$name.json").writeText(EvidenceJson.encode(records, "1.0", "2026-12-01T05:00:00Z"))

    @Test
    fun documentedHashesComeFromTheRealCode() {
        val c = intact()
        write("intact", c)
        assertEquals(EvidenceChain.GENESIS, c[0].prevHash)
        assertEquals(H0, c[0].hash)
        assertEquals(H1, c[1].hash)
        assertEquals(H2, c[2].hash)
        assertEquals(c[0].hash, c[1].prevHash)
        assertEquals(c[1].hash, c[2].prevHash)
        assertEquals(H2, EvidenceJson.headHash(c))
        assertTrue(EvidenceChain.verify(c))
    }

    @Test
    fun tamperedCopiesBehaveAsDocumented() {
        val c = intact()
        // Text of record 1 changed, stored hashes left as they were.
        val edited = c.toMutableList().also { it[1] = it[1].copy(text = TEXT1.replace("today", "next month")) }
        assertFalse(EvidenceChain.verify(edited))
        write("edited", edited)

        val timeEdited = c.toMutableList().also { it[1] = it[1].copy(timestampMillis = T1 + 3_600_000) }
        assertFalse(EvidenceChain.verify(timeEdited))
        write("time-edited", timeEdited)

        val reordered = listOf(c[0], c[2], c[1])
        assertFalse(EvidenceChain.verify(reordered))
        write("reordered", reordered)

        val middleDeleted = listOf(c[0], c[2])
        assertFalse(EvidenceChain.verify(middleDeleted))
        write("middle-deleted", middleDeleted)

        // The newest record removed: what is left is a valid chain. Only a head hash noted earlier shows it.
        val truncated = c.take(2)
        assertTrue(EvidenceChain.verify(truncated))
        assertEquals(H1, EvidenceJson.headHash(truncated))
        write("truncated", truncated)

        // Everything rewritten consistently with changed text: valid again, with a different head hash.
        var rebuilt = emptyList<EvidenceRecord>()
        rebuilt = EvidenceChain.append(rebuilt, T0, MANUAL_SOURCE, TEXT0)
        rebuilt = EvidenceChain.append(rebuilt, T1, SOURCE1, TEXT1.replace("today", "next month"))
        rebuilt = EvidenceChain.append(rebuilt, T2, LINK_GUARD_SOURCE, TEXT2)
        assertTrue(EvidenceChain.verify(rebuilt))
        assertFalse(rebuilt.last().hash == H2)
        write("rebuilt", rebuilt)
    }

    @Test
    fun aLaterChainKeepsTheEarlierHeadAsAnAncestor() {
        val c = intact()
        val later = EvidenceChain.append(c, T2 + 60_000, MANUAL_SOURCE, "Fictional QuickRupee Loans: final notice (synthetic).")
        assertTrue(EvidenceChain.verify(later))
        assertEquals(H2, later[2].hash)
        assertEquals(H2, later[3].prevHash)
        assertFalse(EvidenceJson.headHash(later) == H2)
        write("later", later)
    }

    companion object {
        const val T0 = 1796099400000L // 1 Dec 2026, 10:00 IST
        const val T1 = 1796099700000L // 10:05 IST
        const val T2 = 1796100120000L // 10:12 IST
        const val SOURCE1 = "Messages (notification) - FakeLend Demo"
        const val TEXT0 = "Fictional QuickRupee Loans: pay Rs 1999 processing fee before we release your loan (synthetic)."
        const val TEXT1 = "FakeLend Demo: repay today or we will message everyone in your contacts (synthetic)."
        const val TEXT2 = "Fictional Paisa Turant: send Rs 500 now or we share your photos (synthetic)."
        const val H0 = "acb2a0b5c12f5aafb820993532cf944646aab1baf90efa08ae50ba7e9d50a03d"
        const val H1 = "ad2cacb652040ee47a82e6fee85223ce50a3981bba262be3ca81f92aca2116f5"
        const val H2 = "13cadafd405b16796066ed028d9f1050024ea6298814c0dd806cbcabbb0bc322"
    }
}
