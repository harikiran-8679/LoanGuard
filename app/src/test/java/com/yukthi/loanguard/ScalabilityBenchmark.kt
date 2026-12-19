package com.yukthi.loanguard

import com.yukthi.loanguard.core.ChatCapture
import com.yukthi.loanguard.core.Dedupe
import com.yukthi.loanguard.core.EvidenceChain
import com.yukthi.loanguard.core.EvidenceCodec
import com.yukthi.loanguard.core.EvidenceRecord
import com.yukthi.loanguard.core.IncomingMessage
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Day 7 M2: synthetic scalability of the evidence log and the notification path, on the JVM (build machine).
 * Runs only with `./gradlew :app:testDebugUnitTest -Plg.bench=true --tests '*ScalabilityBenchmark*'`.
 * Made-up records only, in memory (an in-memory store; no Keystore encryption, no file). Each test is capped at
 * 120 s and the JVM heap at 512 MB; sizes grow 100, 1,000, 10,000 and stop at the first step over 60 s.
 * Prints "BENCH ..." lines with timings only.
 */
class ScalabilityBenchmark {
    private fun bench() = assumeTrue(System.getProperty("lg.bench") == "true")

    private fun text(i: Int) = "Synthetic record $i: pay Rs ${1000 + i} today or we will call all your contacts. " +
        "డబ్బు కట్టండి. पैसे भेजें।"

    /**
     * Builds n records with EvidenceChain.append. append itself copies the list (what the app pays per add), so to
     * keep the build linear each call sees a read-only view of the records built so far.
     */
    private fun build(n: Int): List<EvidenceRecord> {
        val out = ArrayList<EvidenceRecord>(n)
        val view = object : AbstractList<EvidenceRecord>() {
            override val size get() = out.size
            override fun get(index: Int) = out[index]
        }
        for (i in 0 until n) {
            out += EvidenceChain.append(view, 1_700_000_000_000L + i * 60_000L, "WhatsApp (notification) - Agent", text(i)).last()
        }
        return out
    }

    private fun ms(start: Long) = (System.nanoTime() - start) / 1_000_000.0

    private class MemStore(var data: String? = null) : EvidenceStore {
        override fun read(): ReadResult = data?.let { ReadResult.Ok(it) } ?: ReadResult.Empty
        override fun write(plaintext: String) { data = plaintext }
        override fun delete(): Boolean { data = null; return true }
    }

    @Test(timeout = 120_000)
    fun evidenceLog() {
        bench()
        val rt = Runtime.getRuntime()
        for (n in listOf(100, 1_000, 10_000)) {
            val stepStart = System.nanoTime()
            val chain = build(n)
            val buildMs = ms(stepStart)
            var t = System.nanoTime()
            val encoded = EvidenceCodec.encode(chain)
            val encodeMs = ms(t)
            val store = MemStore(encoded)
            val log = EvidenceLog(store) { 1_800_000_000_000L }
            t = System.nanoTime()
            log.load()
            val loadMs = ms(t)
            t = System.nanoTime()
            val ok = EvidenceChain.verify(chain)
            val verifyMs = ms(t)
            // One more add at this size: dedupe check, append (copies the list), encode of the whole chain, write.
            val adds = ArrayList<Double>()
            repeat(5) { k ->
                t = System.nanoTime()
                log.add("WhatsApp (notification) - Agent", "New synthetic threat $k at size $n", 1_800_000_000_000L + k)
                adds += ms(t)
            }
            val used = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)
            println(
                "BENCH evidence n=$n build_ms=%.0f encode_ms=%.1f bytes=%d load_ms=%.1f verify_ms=%.1f verified=%s add_ms_median=%.2f heap_used_mb=%d"
                    .format(buildMs, encodeMs, encoded.length, loadMs, verifyMs, ok, adds.sorted()[2], used)
            )
            if (ms(stepStart) > 60_000) {
                println("BENCH evidence stopped after n=$n (step over 60 s)")
                break
            }
        }
    }

    @Test(timeout = 120_000)
    fun notificationPath() {
        bench()
        val bodies = listOf(
            "Pay today or we will send your photos to all your contacts",
            "Did you reach home? Call me when you are free",
            "Your EMI of Rs 2,500 is due on 5 January",
            "आज पैसे नहीं दिए तो घर आ जाएंगे और पुलिस केस करेंगे",
            "రేపు సాయంత్రం సినిమాకి వెళ్దామా?",
            "Last warning. Pay now or your family will know everything",
        )
        val times = DoubleArray(10_000)
        var threats = 0
        repeat(1_000) { ChatCapture.threats(listOf(IncomingMessage("Agent", bodies[it % bodies.size])), 1_800_000_000_000L) }
        for (i in 0 until 10_000) {
            val m = IncomingMessage("Sender $i", bodies[i % bodies.size] + " ($i)", 1_800_000_000_000L + i)
            val t = System.nanoTime()
            threats += ChatCapture.threats(listOf(m), 1_800_000_000_000L + i).size
            times[i] = (System.nanoTime() - t) / 1000.0
        }
        times.sort()
        println("BENCH notification messages=10000 threats=$threats median_us=%.1f p95_us=%.1f max_us=%.1f".format(times[5_000], times[9_500], times[9_999]))

        // Duplicate lookup over a large store (a miss scans every record: the worst case).
        val chain = build(10_000)
        val look = DoubleArray(200)
        for (i in 0 until 200) {
            val t = System.nanoTime()
            EvidenceChain.containsMessage(chain, "WhatsApp (notification) - Agent", "not stored $i", 1_900_000_000_000L + i)
            look[i] = (System.nanoTime() - t) / 1000.0
        }
        look.sort()
        println("BENCH dedupe store=10000 lookups=200 median_us=%.1f max_us=%.1f (Dedupe.${Dedupe.MESSAGE_TIME})".format(look[100], look[199]))
    }
}
