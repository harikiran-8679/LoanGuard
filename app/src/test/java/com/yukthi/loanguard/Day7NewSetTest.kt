package com.yukthi.loanguard

import com.yukthi.loanguard.core.LinkAnalyzer
import com.yukthi.loanguard.core.RbiDirectory
import com.yukthi.loanguard.core.RiskLevel
import com.yukthi.loanguard.core.ThreatClassifier
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * O3: messages newly written on Day 7 (synthetic, by the team), then used for fixes. Not independent accuracy.
 * scam -> Link Guard should flag (MEDIUM or HIGH); threat -> Threat Shield should flag; benign -> neither.
 * Writes build/day7-new-report.txt.
 */
class Day7NewSetTest {
    private class Case(val id: String, val lang: String, val kind: String, val text: String)

    private val directory = RbiDirectory.parseCsv(File("src/main/assets/rbi_dla.csv").readText(Charsets.UTF_8))

    private fun cases() = javaClass.getResource("/eval/day7_new.tsv")!!.readText(Charsets.UTF_8)
        .lines().drop(1).filter { it.isNotBlank() }
        .map { it.split('\t') }.map { Case(it[0], it[1], it[2], it[3]) }

    class Report(val text: String, val scamCaught: Int, val scams: Int, val threatCaught: Int, val threats: Int,
                 val lgFalse: Int, val tsFalse: Int, val benign: Int)

    fun report(): Report {
        val cases = cases()
        val out = StringBuilder("Newly written, then used for fixes; not independent accuracy.\n")
        var sc = 0; var tc = 0; var lf = 0; var tf = 0
        for (c in cases) {
            val lg = LinkAnalyzer.analyze(c.text, directory)
            val ts = ThreatClassifier.classify(c.text)
            val lgFlag = lg.level != RiskLevel.LOW
            val ok = when (c.kind) {
                "scam" -> lgFlag.also { if (it) sc++ }
                "threat" -> ts.isThreat.also { if (it) tc++ }
                else -> {
                    if (lgFlag) lf++
                    if (ts.isThreat) tf++
                    !lgFlag && !ts.isThreat
                }
            }
            out.appendLine("${if (ok) "ok  " else "BAD "} ${c.id} [${c.lang}] ${c.kind} LG=${lg.level} ${lg.score} " +
                "${lg.findings.filter { it.points > 0 }.map { it.code }} TS=${ts.isThreat} ${ts.score} ${ts.hits.map { it.category.name }}")
        }
        val n = cases.groupingBy { it.kind }.eachCount()
        val summary = "scam caught by Link Guard $sc/${n["scam"]} | threats caught by Threat Shield $tc/${n["threat"]} | " +
            "benign: Link Guard false alarms $lf/${n["benign"]}, Threat Shield false alarms $tf/${n["benign"]}"
        out.insert(0, summary + "\n")
        return Report(out.toString(), sc, n["scam"]!!, tc, n["threat"]!!, lf, tf, n["benign"]!!)
    }

    @Test
    fun score() {
        val r = report()
        println(r.text)
        File("build/day7-new-report.txt").writeText(r.text)
        // Recorded after the Day 7 fixes (before: 14/18, 14/18, 0/32, 0/32). Must not get worse.
        assertTrue(r.text, r.scamCaught >= 18 && r.threatCaught >= 18 && r.lgFalse == 0 && r.tsFalse == 0)
    }
}
