package com.yukthi.loanguard

import com.yukthi.loanguard.core.LinkAnalyzer
import com.yukthi.loanguard.core.RbiDirectory
import com.yukthi.loanguard.core.ResultSummary
import com.yukthi.loanguard.core.ResultView
import com.yukthi.loanguard.core.RiskResult
import com.yukthi.loanguard.core.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Day 11 (E): the neutral lender wording is chosen in the presentation layer only. For every development message
 * used by the detection dump (never the holdout), findings, points, explanations, levels and scores are identical
 * before and after the display decision, and only the shown string resource differs, and only for NO_LENDER_NAMED /
 * LENDER_UNVERIFIABLE under the two lowest headings. Writes build/d11-wording.txt.
 */
class Day11FindingWordingTest {
    private val directory = RbiDirectory.parseCsv(File("src/main/assets/rbi_dla.csv").readText(Charsets.UTF_8))
    private val res = File("src/test/resources")

    private fun tsv(name: String, textColumn: Int): List<String> =
        File(res, "eval/$name").readLines(Charsets.UTF_8).filter { it.isNotBlank() && !it.startsWith("#") }
            .mapNotNull { l -> l.split('\t').let { c -> if (c.size <= textColumn || c[0] == "id") null else c[textColumn] } }

    private fun messages(): List<String> {
        @Suppress("UNCHECKED_CAST")
        val dev60 = (DevJson(File(res, "eval/real_dev60.json").readText(Charsets.UTF_8)).value() as Map<*, *>)["cases"] as List<Map<*, *>>
        return dev60.map { it["message"] as String } + tsv("dev.tsv", 3) + tsv("day7_new.tsv", 3) +
            tsv("day8_threat_pairs.tsv", 3) + tsv("day8_fee_cases.tsv", 3) +
            File(res, "regression/benign_notifications_12.tsv").readLines(Charsets.UTF_8).filter { it.isNotBlank() } +
            REPAYMENT + ANTI_SCAM
    }

    private fun snapshot(r: RiskResult) = Triple(r.level, r.score, r.findings.map { listOf(it.code, it.points, it.explanation, it.args) })

    @Test
    fun onlyTheDisplayedStringChanges() {
        var neutral = 0
        var messages = 0
        val report = StringBuilder()
        for (text in messages()) {
            val before = LinkAnalyzer.analyze(text, directory)
            val verdict = ResultSummary.verdict(before, ResultView.NORMAL)
            val shown = before.findings.map { Localized.findingRes(it, verdict) }
            val after = LinkAnalyzer.analyze(text, directory)
            assertEquals("analysis changed for a message", snapshot(before), snapshot(after))
            var changed = false
            before.findings.forEachIndexed { i, f ->
                val original = Localized.findingRes(f)
                if (shown[i] != original) {
                    changed = true
                    assertTrue(f.code in ResultSummary.NEUTRAL_LENDER_CODES)
                    assertTrue(verdict == Verdict.NO_OBVIOUS_SIGNS || verdict == Verdict.WEAK_SIGNALS)
                }
                if (verdict == Verdict.HIGH_RISK || verdict == Verdict.BE_CAREFUL) assertEquals(original, shown[i])
            }
            messages++
            if (changed) neutral++
        }
        report.appendLine("messages $messages, shown with neutral lender wording $neutral")
        File("build/d11-wording.txt").writeText(report.toString())
        println(report)
        assertTrue(neutral > 0)
    }

    @Test
    fun repaymentReminderAndWarningGetTheNeutralWording() {
        for (text in listOf(REPAYMENT, ANTI_SCAM)) {
            val r = LinkAnalyzer.analyze(text, directory)
            val verdict = ResultSummary.verdict(r, ResultView.NORMAL)
            assertEquals(text, Verdict.NO_OBVIOUS_SIGNS, verdict)
            val f = r.findings.first { it.code == "NO_LENDER_NAMED" }
            // The stored explanation is the analyser's own text, unchanged.
            assertTrue(f.explanation.startsWith("Offers a loan but names no bank"))
            assertEquals(R.string.finding_no_lender_named_neutral, Localized.findingRes(f, verdict))
        }
        // The original wording stays for Be careful and High risk.
        val f = LinkAnalyzer.analyze(REPAYMENT, directory).findings.first { it.code == "NO_LENDER_NAMED" }
        assertEquals(R.string.finding_no_lender_named, Localized.findingRes(f, Verdict.BE_CAREFUL))
        assertEquals(R.string.finding_no_lender_named, Localized.findingRes(f, Verdict.HIGH_RISK))
        assertEquals(R.string.finding_no_lender_named, Localized.findingRes(f, null))
    }

    companion object {
        // Equivalents of the two Day 10 vivo observations (team-written, synthetic).
        const val REPAYMENT = "Your loan repayment of Rs 3,000 is due tomorrow. Please pay on time to avoid late charges."
        const val ANTI_SCAM = "Never pay an advance fee to receive a loan. Do not share your OTP with anyone."
    }
}
