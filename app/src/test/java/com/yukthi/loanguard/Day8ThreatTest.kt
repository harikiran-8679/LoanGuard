package com.yukthi.loanguard

import com.yukthi.loanguard.core.ThreatClassifier
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Day 8 A1: contextual coercion. 40 threat/benign pairs in eval/day8_threat_pairs.tsv, newly written on Day 8 by the
 * team (synthetic; not taken from the outside review and not from any holdout), then used for fixes; not
 * independent accuracy. Writes build/day8-threat-report.txt.
 */
class Day8ThreatTest {
    private class Case(val id: String, val lang: String, val kind: String, val text: String)

    private fun cases() = javaClass.getResource("/eval/day8_threat_pairs.tsv")!!.readText(Charsets.UTF_8)
        .lines().drop(1).filter { it.isNotBlank() }.map { it.split('\t') }.map { Case(it[0], it[1], it[2], it[3]) }

    private fun threat(t: String) = ThreatClassifier.classify(t).isThreat

    @Test
    fun pairs() {
        val cases = cases()
        val out = StringBuilder()
        var caught = 0; var falseAlarms = 0
        for (c in cases) {
            val r = ThreatClassifier.classify(c.text)
            val ok = if (c.kind == "threat") r.isThreat.also { if (it) caught++ } else (!r.isThreat).also { if (!it) falseAlarms++ }
            out.appendLine("${if (ok) "ok  " else "BAD "} ${c.id} [${c.lang}] ${c.kind} TS=${r.isThreat} ${r.score} ${r.hits.map { it.category.name }}")
        }
        val n = cases.groupingBy { it.kind }.eachCount()
        val summary = "Newly written, then used for fixes; not independent accuracy.\n" +
            "threats caught $caught of ${n["threat"]}, false alarms $falseAlarms of ${n["benign"]}"
        out.insert(0, summary + "\n")
        println(out)
        File("build/day8-threat-report.txt").writeText(out.toString())
        assertTrue(n["threat"]!! >= 40 && n["benign"]!! >= 40)
        assertTrue(out.toString(), caught == n["threat"] && falseAlarms == 0)
    }

    @Test
    fun paymentInOneSentenceDoesNotSwitchOnAnother() {
        // Newly written. A demand or penalty sentence, then an unrelated sentence about photos or family.
        assertFalse(threat("Please clear the society dues today or a fine is added. I will send the picnic photos to your family tonight."))
        assertFalse(threat("Your EMI is due on Monday. We will share the album with your relatives at the function."))
        assertFalse(threat("Pay the school fee by Friday. I'll call your brother about the cricket match."))
        assertFalse(threat("Bijli ka bill aaj bharo. Shaadi ki photos rishtedaron ko bhej denge."))
    }

    @Test
    fun conditionWithoutPaymentIsNotCoercion() {
        // Newly written, same class as the 12 benign messages: a condition about something other than money.
        assertFalse(threat("If you don't pick up tonight, I'll call your parents."))
        assertFalse(threat("If you do not reply, we will forward the wedding pics to your relatives."))
        assertFalse(threat("Agar tum nahi aaye to mummy papa ko bata denge."))
    }

    @Test
    fun directThreatWithoutPaymentStillDetected() {
        assertTrue(threat("I will send your private photos to all your contacts."))
        assertTrue(threat("We will post your morphed pictures online for your office to see."))
        assertTrue(threat("Your colleagues will get a message that you are a fraud."))
    }

    @Test
    fun linkedPairAcrossSentencesDetected() {
        assertTrue(threat("If you do not repay by Monday. Then your pictures go to your boss."))
        assertTrue(threat("Aaj paise bhejo warna. Phir teri photos office walon ko dikha denge."))
        // A demand that is already complete, then a sentence starting "That": not linked.
        assertFalse(threat("Return the books by Monday or else the fine applies. That photo of your boss is in the album."))
    }
}
