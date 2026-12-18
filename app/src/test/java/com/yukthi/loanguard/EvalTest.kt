package com.yukthi.loanguard

import com.yukthi.loanguard.core.LinkAnalyzer
import com.yukthi.loanguard.core.RbiDirectory
import com.yukthi.loanguard.core.RiskLevel
import com.yukthi.loanguard.core.ThreatClassifier
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

/**
 * Scores the rules on synthetic data. It prints results and does not fail on accuracy.
 * The holdout set is scored only when EVAL_HOLDOUT=1, so routine runs cannot leak it into tuning:
 *   EVAL_HOLDOUT=1 ./gradlew testDebugUnitTest --tests '*EvalTest' --rerun
 */
class EvalTest {
    private class Row(val expected: String, val language: String, val kind: String, val text: String)

    private fun load(name: String): List<Row> =
        javaClass.getResource("/eval/$name.tsv")!!.readText(Charsets.UTF_8).lines()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map {
                val p = it.split('\t')
                require(p.size == 4) { "bad line in $name: $it" }
                Row(p[0], p[1], p[2], p[3])
            }

    private val directory = RbiDirectory.parseCsv(File("src/main/assets/rbi_dla.csv").readText(Charsets.UTF_8))

    @Test
    fun evaluate() {
        val dev = load("dev")
        val holdout = load("holdout")
        for ((rows, link, threat) in listOf(Triple(dev, 120, 60), Triple(holdout, 80, 40))) {
            assertTrue(rows.count { it.expected == "SCAM" || it.expected == "BENIGN" } >= link)
            assertTrue(rows.count { it.expected == "THREAT" || it.expected == "OK" } >= threat)
        }
        val out = StringBuilder()
        report(out, "dev", dev)
        if (System.getenv("EVAL_HOLDOUT") == "1") report(out, "holdout", holdout)
        println(out)
        File("build/eval-report.txt").writeText(out.toString())
    }

    private fun report(out: StringBuilder, name: String, rows: List<Row>) {
        section(out, "$name: Link Guard (flagged = MEDIUM or HIGH)", rows, "SCAM", "BENIGN") { row ->
            val r = LinkAnalyzer.analyze(row.text, directory)
            Pair(r.level != RiskLevel.LOW, "${r.level} ${r.score} ${r.findings.map { it.code }}")
        }
        section(out, "$name: threat classifier", rows, "THREAT", "OK") { row ->
            val r = ThreatClassifier.classify(row.text)
            Pair(r.isThreat, "score ${r.score} ${r.hits.map { it.category.name + "=" + it.phrase }}")
        }
    }

    private fun section(
        out: StringBuilder, title: String, rows: List<Row>, positive: String, negative: String,
        judge: (Row) -> Pair<Boolean, String>
    ) {
        val results = rows.filter { it.expected == positive || it.expected == negative }.map { it to judge(it) }
        val tp = results.count { it.first.expected == positive && it.second.first }
        val fn = results.count { it.first.expected == positive && !it.second.first }
        val fp = results.count { it.first.expected == negative && it.second.first }
        val tn = results.count { it.first.expected == negative && !it.second.first }
        out.appendLine("== $title")
        out.appendLine("actual \\ predicted | flagged | not flagged")
        out.appendLine("$positive | $tp | $fn")
        out.appendLine("$negative | $fp | $tn")
        out.appendLine("language | recall | false-alarm rate")
        for (lang in listOf("en", "hi", "te", "ro", "mix", "all")) {
            val sel = results.filter { lang == "all" || it.first.language == lang }
            val pos = sel.filter { it.first.expected == positive }
            val neg = sel.filter { it.first.expected == negative }
            out.appendLine("$lang | ${rate(pos.count { it.second.first }, pos.size)} | ${rate(neg.count { it.second.first }, neg.size)}")
        }
        for ((row, res) in results) {
            val wrong = (row.expected == positive) != res.first
            if (wrong) {
                val label = if (res.first) "FALSE ALARM" else "MISS"
                out.appendLine("$label [${row.language}, ${row.kind}] ${row.text} -> ${res.second}")
            }
        }
    }

    private fun rate(n: Int, of: Int): String =
        if (of == 0) "-" else String.format(Locale.US, "%d/%d (%.0f%%)", n, of, 100.0 * n / of)
}
