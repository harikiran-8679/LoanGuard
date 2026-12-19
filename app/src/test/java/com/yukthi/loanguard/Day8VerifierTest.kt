package com.yukthi.loanguard

import com.yukthi.loanguard.core.EvidenceChain
import com.yukthi.loanguard.core.EvidenceJson
import com.yukthi.loanguard.core.EvidenceRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Day 8 B5: tools/verify_evidence.py rejects duplicate keys, qualifies unpaired surrogates (exit 3) and never prints
 * private text. Synthetic records only. Skipped (not passed) without python3.
 */
class Day8VerifierTest {
    private val dir = File("build/day8-verifier-test").apply { deleteRecursively(); mkdirs() }
    private val verifier = File("../tools/verify_evidence.py")

    private fun chain(vararg texts: String, source: String = "SMS · LoanX"): List<EvidenceRecord> {
        var c = emptyList<EvidenceRecord>()
        texts.forEachIndexed { i, t -> c = EvidenceChain.append(c, 1_766_000_000_000L + i * 60_000L, source, t) }
        return c
    }

    private fun json(records: List<EvidenceRecord>) = EvidenceJson.encode(records, "1.0", "2026-12-19T10:00:00Z")

    private data class Run(val code: Int, val out: String)

    private fun verifyBytes(bytes: ByteArray, vararg extra: String): Run {
        assumeTrue("python3 not available", python())
        val f = File(dir, "v${System.nanoTime()}.json").apply { writeBytes(bytes) }
        val p = ProcessBuilder(listOf("python3", "-I", verifier.path, f.path) + extra).redirectErrorStream(true).start()
        val out = p.inputStream.readBytes().toString(Charsets.UTF_8)
        assertTrue(p.waitFor(60, TimeUnit.SECONDS))
        return Run(p.exitValue(), out)
    }

    private fun verify(text: String, vararg extra: String) = verifyBytes(text.toByteArray(Charsets.UTF_8), *extra)

    private fun python(): Boolean = try {
        ProcessBuilder("python3", "--version").start().waitFor(20, TimeUnit.SECONDS)
    } catch (e: Exception) {
        false
    }

    private val secrets = listOf("PRIVATE-ALPHA-7731", "PRIVATE-BRAVO-0042", "Ravi Kumar 98480 12345", "private.person@example.com")
    private val privateChain = chain(
        "Message with ${secrets[0]} inside", "Second ${secrets[1]}", "From ${secrets[2]}", "Mail ${secrets[3]}",
        source = "Chat · ${secrets[2]}"
    )

    private fun assertNothingPrivate(out: String) {
        for (s in secrets + listOf("Message with", "Second", "Mail")) assertFalse("verifier printed '$s': $out", out.contains(s))
    }

    @Test
    fun duplicateKeysAreRejectedWithoutEchoingValues() {
        val base = json(privateChain)
        val top = base.replaceFirst("\"appVersion\": \"1.0\",", "\"appVersion\": \"1.0\",\n  \"appVersion\": \"${secrets[0]}\",")
        val inRecord = base.replaceFirst("\"text\": ", "\"text\": \"${secrets[1]}\", \"text\": ")
        val nested = base.replaceFirst("\"hashing\": ", "\"hashing\": {\"a\": \"${secrets[2]}\", \"a\": 1}, \"x\": ")
        for ((name, t) in listOf("top" to top, "record" to inRecord, "nested" to nested)) {
            val r = verify(t)
            assertEquals("$name: ${r.out}", 2, r.code)
            assertTrue("$name: ${r.out}", r.out.startsWith("ERROR: ") && r.out.contains("duplicate key"))
            assertEquals(1, r.out.trim().lines().size)
            assertNothingPrivate(r.out)
        }
    }

    @Test
    fun unpairedSurrogatesGiveTheQualifiedResult() {
        val cases = listOf("high alone \uD83D end", "low alone \uDE21 end", "low then high \uDE21\uD83D end", "\uD83D")
        for (t in cases) {
            val records = chain("first record", t, "third record")
            assertTrue(EvidenceChain.verify(records))
            val r = verify(json(records))
            assertEquals(r.out, 3, r.code)
            assertTrue(r.out, r.out.contains("CHAIN CONSISTENT, BUT NOT FULLY VERIFIED: 1 record(s) contain unpaired surrogate characters"))
            assertTrue(r.out, r.out.contains("#1"))
            assertFalse(r.out, r.out.contains("OK:"))
        }
        // A tampered chain is still a plain failure (exit 1), even with a surrogate somewhere.
        val records = chain("first record", "lone \uD83D", "third record")
        assertEquals(1, verify(json(records).replace("third record", "third recorD")).code)
    }

    @Test
    fun validEmojiPairsAreFullyVerified() {
        val r = verify(json(chain("Emoji 😡 pair", "Telugu ఫోటో and Hindi फोटो", "flag 🇮🇳")))
        assertEquals(r.out, 0, r.code)
        assertTrue(r.out.startsWith("OK: 3 records verified"))
    }

    @Test
    fun outputNeverContainsPrivateText() {
        val base = json(privateChain)
        val variants = listOf(
            base, base.replace("PRIVATE-BRAVO", "PRIVATE-BRAVX"), base.replaceFirst("\"index\": 0", "\"index\": \"${secrets[0]}\""),
            base.replaceFirst("\"text\": ", "\"${secrets[3]}\": 1, \"text\": "), base + "\n${secrets[1]}",
            json(chain("lone \uD83D ${secrets[0]}", source = secrets[2])),
        )
        for (v in variants) {
            val r = verify(v)
            assertNothingPrivate(r.out)
            assertEquals(1, r.out.trim().lines().size)
            val h = verify(v, "--head", "0".repeat(64))
            assertNothingPrivate(h.out)
        }
    }

    @Test
    fun hostileFilesGiveOneLineErrors() {
        val base = json(privateChain)
        val bad = mapOf(
            "deep nesting" to "[".repeat(200_000) + "]".repeat(200_000),
            "deep object" to "{\"a\":".repeat(100_000) + "1" + "}".repeat(100_000),
            "trailing garbage" to base + "\n}}garbage",
            "NaN" to base.replaceFirst("\"index\": 0", "\"index\": NaN"),
            "Infinity" to base.replaceFirst("\"timestampMillis\": ", "\"timestampMillis\": Infinity, \"t2\": "),
            "-Infinity in nested" to base.replaceFirst("\"hashing\": ", "\"hashing\": [-Infinity], \"x\": "),
        )
        for ((name, t) in bad) {
            val r = verify(t)
            assertEquals("$name: ${r.out}", 2, r.code)
            assertTrue("$name: ${r.out}", r.out.startsWith("ERROR: "))
            assertEquals(name, 1, r.out.trim().lines().size)
            assertFalse(name, r.out.contains("Traceback"))
        }
        // A byte-order mark is a clear error too, not a crash.
        val bom = verifyBytes(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + base.toByteArray(Charsets.UTF_8))
        assertEquals(bom.out, 2, bom.code)
        assertTrue(bom.out.contains("byte-order mark"))
    }
}
