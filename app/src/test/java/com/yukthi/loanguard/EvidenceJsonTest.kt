package com.yukthi.loanguard

import com.yukthi.loanguard.core.EvidenceChain
import com.yukthi.loanguard.core.EvidenceJson
import com.yukthi.loanguard.core.EvidenceRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.text.Normalizer
import java.util.concurrent.TimeUnit

/**
 * O4: JSON export and tools/verify_evidence.py, checked against each other. Synthetic records only.
 * The verifier runs with the system python3; the tests that need it are skipped (not passed) without it.
 */
class EvidenceJsonTest {
    private val dir = File("build/evidence-json-test").apply { deleteRecursively(); mkdirs() }
    private val verifier = File("../tools/verify_evidence.py")

    private fun chain(vararg texts: String): List<EvidenceRecord> {
        var c = emptyList<EvidenceRecord>()
        texts.forEachIndexed { i, t -> c = EvidenceChain.append(c, 1_766_000_000_000L + i * 60_000L, "SMS · LoanX", t) }
        return c
    }

    private val sample = chain(
        "Pay today or we will send your photos to all your contacts",
        "आज भुगतान करो वरना तुम्हारे संपर्कों को बताएंगे",
        "ఈరోజు కట్టకపోతే మీ కాంటాక్ట్‌లకు ఫోటోలు పంపుతాం \"quoted\" \\ back\tslash\nnew line",
        // Day 8: the lone surrogate moved to Day8VerifierTest, where it gives the qualified result (exit 3), not OK.
        "Emoji 😡 and a pair end",
        "Final reminder"
    )

    private fun json(records: List<EvidenceRecord>) = EvidenceJson.encode(records, "1.0", "2026-12-19T10:00:00Z")

    private data class Run(val code: Int, val out: String)

    private fun verify(text: String, vararg extra: String): Run {
        assumeTrue("python3 not available", python())
        val f = File(dir, "e${System.nanoTime()}.json").apply { writeText(text, Charsets.UTF_8) }
        val p = ProcessBuilder(listOf("python3", "-I", verifier.path, f.path) + extra).redirectErrorStream(true).start()
        val out = p.inputStream.readBytes().toString(Charsets.UTF_8)
        assertTrue(p.waitFor(60, TimeUnit.SECONDS))
        return Run(p.exitValue(), out)
    }

    private fun python(): Boolean = try {
        ProcessBuilder("python3", "--version").start().waitFor(20, TimeUnit.SECONDS)
    } catch (e: Exception) {
        false
    }

    /** Edits a record line of the export (records are one per line). */
    private fun editLines(text: String, f: (MutableList<String>) -> Unit): String {
        val lines = text.split('\n').toMutableList()
        val recs = lines.withIndex().filter { it.value.startsWith("    {\"index\"") }.map { it.index }
        val sub = recs.map { lines[it].removeSuffix(",") }.toMutableList()
        f(sub)
        val rebuilt = lines.filterIndexed { i, _ -> i !in recs }.toMutableList()
        val at = recs.first()
        rebuilt.addAll(at, sub.mapIndexed { i, s -> if (i < sub.size - 1) "$s," else s })
        return rebuilt.joinToString("\n")
    }

    private fun assertNoRecordText(out: String) {
        for (r in sample) {
            for (word in r.text.split(' ').filter { it.length > 5 }) assertFalse("verifier printed record text", out.contains(word))
        }
        assertFalse(out.contains("LoanX"))
    }

    @Test
    fun exportHasEveryFieldAndKeepsHashes() {
        val text = json(sample)
        for (k in listOf("format", "version", "appVersion", "exportedAt", "genesis", "hashing", "records", "headHash")) {
            assertTrue(k, text.contains("\"$k\": "))
        }
        assertTrue(text.contains("\"headHash\": \"${sample.last().hash}\""))
        assertEquals(sample.last().hash, EvidenceJson.headHash(sample))
        assertEquals(EvidenceChain.GENESIS, EvidenceJson.headHash(emptyList()))
        assertTrue(EvidenceChain.verify(sample))
        // Lone surrogate and control characters escaped, so the file is valid UTF-8.
        assertTrue(json(chain("lone \uD83D end")).contains("\\ud83d"))
        assertTrue(text.toByteArray(Charsets.UTF_8).toString(Charsets.UTF_8) == text)
    }

    @Test
    fun untouchedExportVerifies() {
        val r = verify(json(sample))
        assertEquals(r.out, 0, r.code)
        assertTrue(r.out.contains("OK: 5 records verified"))
        assertTrue(r.out.contains(sample.last().hash))
        assertNoRecordText(r.out)
        val h = verify(json(sample), "--head", sample.last().hash)
        assertEquals(h.out, 0, h.code)
    }

    @Test
    fun everyTamperIsDetected() {
        val base = json(sample)
        val cases = mapOf(
            "edit text" to base.replace("Final reminder", "Final reminded"),
            "edit time" to base.replace("1766000240000", "1766000240001"),
            "delete middle" to editLines(base) { it.removeAt(2) },
            "reorder" to editLines(base) { val a = it[1]; it[1] = it[2]; it[2] = a },
            "swap hashes" to base.replace(sample[1].hash, "X").replace(sample[2].hash, sample[1].hash).replace("X", sample[2].hash),
            "duplicate" to editLines(base) { it.add(2, it[1]) },
            "edit source" to base.replace("LoanX", "LoanY"),
        )
        for ((name, text) in cases) {
            assertNotEquals("$name changed nothing", base, text)
            val r = verify(text)
            assertEquals("$name: ${r.out}", 1, r.code)
            assertTrue(name, r.out.startsWith("FAIL"))
            assertEquals("$name: one line", 1, r.out.trim().lines().size)
            assertNoRecordText(r.out)
        }
    }

    @Test
    fun deletingTheNewestIsCaughtOnlyWithHead() {
        val shorter = json(sample.dropLast(1))
        val plain = verify(shorter)
        assertEquals(plain.out, 0, plain.code) // honest limit: without --head it looks fine
        val withHead = verify(shorter, "--head", sample.last().hash)
        assertEquals(withHead.out, 1, withHead.code)
        assertTrue(withHead.out.contains("FAIL: the head hash"))
        // Rewriting the whole chain after an edit also passes without --head: tamper-evident, not tamper-proof.
        val rebuilt = json(chain("Pay today or we will send your photos to all your contacts", "changed"))
        assertEquals(0, verify(rebuilt).code)
        assertEquals(1, verify(rebuilt, "--head", sample.last().hash).code)
    }

    @Test
    fun unicodeIsHashedAsStoredWithoutNormalisation() {
        val nfc = Normalizer.normalize("Café ని", Normalizer.Form.NFC)
        val nfd = Normalizer.normalize("Café ని", Normalizer.Form.NFD)
        assertNotEquals(nfc, nfd)
        val a = chain(nfc)
        val b = chain(nfd)
        assertNotEquals(a.single().hash, b.single().hash)
        assertEquals(0, verify(json(a)).code)
        assertEquals(0, verify(json(b)).code)
        // Swapping NFD text into the NFC record is a change.
        val swapped = json(a).replace(EvidenceJson.str(nfc), EvidenceJson.str(nfd))
        assertEquals(1, verify(swapped).code)
    }

    @Test
    fun unusableFilesGiveOneLineErrors() {
        val base = json(sample)
        val bad = listOf(
            "not json", "[]", base.replace("loanguard-evidence", "other"),
            base.replace("\"version\": 1", "\"version\": 2"),
            base.replace("\"index\": 0", "\"index\": \"0\""),
            base.replace("\"headHash\": \"${sample.last().hash}\"", "\"headHash\": \"abc\""),
            json(emptyList())
        )
        for (t in bad) {
            val r = verify(t)
            assertEquals(r.out, 2, r.code)
            assertTrue(r.out, r.out.startsWith("ERROR: "))
            assertEquals(1, r.out.trim().lines().size)
        }
        val badHead = verify(base, "--head", "nothex")
        assertEquals(2, badHead.code)
    }
}
