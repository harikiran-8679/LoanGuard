package com.yukthi.loanguard

import com.yukthi.loanguard.core.ChatCapture
import com.yukthi.loanguard.core.IncomingMessage
import com.yukthi.loanguard.core.ThreatClassifier
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Day 8 vivo report: a Telugu WhatsApp threat ("if you don't repay the debt today, we'll send your personal photos to
 * your relatives") was not saved. Cases are team-written (eval/day8_telugu_threat_cases.tsv).
 */
class Day8TeluguThreatTest {
    private val rows = File("src/test/resources/eval/day8_telugu_threat_cases.tsv").readLines()
        .filter { it.isNotBlank() && !it.startsWith("#") }.map { it.split('\t') }

    @Test
    fun classifier() {
        val report = StringBuilder()
        val wrong = rows.filter { (id, lang, expect, text) ->
            val r = ThreatClassifier.classify(text, null)
            report.appendLine("$id\t$lang\t$expect\tthreat=${r.isThreat}\t${r.score}\t${r.hits.map { it.category }}")
            expect != "known-fp" && r.isThreat != (expect == "threat")
        }.map { it[0] }
        File("build/day8-telugu-threat-report.txt").writeText(report.toString())
        assertTrue("wrong: $wrong\n$report", wrong.isEmpty())
        // Known gap, kept visible: Hindi "नहीं ... तो" counts as a condition without any money word (b08).
        assertTrue(ThreatClassifier.classify(rows.first { it[0] == "b08" }[3], null).isThreat)
    }

    @Test
    fun capturePathSavesTheThreatAndDropsTheHarmless() {
        // The notification listener saves only what ChatCapture.threats returns.
        for ((id, _, expect, text) in rows.filter { it[2] != "known-fp" }) {
            val saved = ChatCapture.threats(listOf(IncomingMessage("Recovery", text)), System.currentTimeMillis()).isNotEmpty()
            assertTrue("$id expected ${expect == "threat"} got $saved", saved == (expect == "threat"))
        }
    }
}
