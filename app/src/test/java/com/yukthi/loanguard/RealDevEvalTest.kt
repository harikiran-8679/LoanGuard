package com.yukthi.loanguard

import com.yukthi.loanguard.core.LinkAnalyzer
import com.yukthi.loanguard.core.RbiDirectory
import com.yukthi.loanguard.core.RiskLevel
import com.yukthi.loanguard.core.ThreatClassifier
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** Just enough JSON for the data file, so no library is needed. */
internal class DevJson(private val s: String) {
    private var i = 0

    fun value(): Any? {
        space()
        return when (s[i]) {
            '{' -> obj()
            '[' -> list()
            '"' -> string()
            else -> literal()
        }
    }

    private fun space() {
        while (i < s.length && s[i].isWhitespace()) i++
    }

    private fun obj(): Map<String, Any?> {
        val out = LinkedHashMap<String, Any?>()
        i++
        space()
        while (s[i] != '}') {
            space()
            val key = string()
            space()
            require(s[i++] == ':')
            out[key] = value()
            space()
            if (s[i] == ',') i++
        }
        i++
        return out
    }

    private fun list(): List<Any?> {
        val out = ArrayList<Any?>()
        i++
        space()
        while (s[i] != ']') {
            out.add(value())
            space()
            if (s[i] == ',') i++
            space()
        }
        i++
        return out
    }

    private fun string(): String {
        require(s[i++] == '"')
        val b = StringBuilder()
        while (s[i] != '"') {
            var c = s[i++]
            if (c == '\\') {
                c = when (val e = s[i++]) {
                    'n' -> '\n'
                    't' -> '\t'
                    'r' -> '\r'
                    'b' -> '\b'
                    'f' -> '\u000C'
                    'u' -> s.substring(i, i + 4).toInt(16).toChar().also { i += 4 }
                    else -> e
                }
            }
            b.append(c)
        }
        i++
        return b.toString()
    }

    private fun literal(): Any? {
        val start = i
        while (i < s.length && s[i] !in ",}] \n\r\t") i++
        val word = s.substring(start, i)
        return if (word == "null") null else word
    }
}

/**
 * Scores both modules on the development cases, each with its own denominators. It prints and never fails on accuracy.
 * The rules may be tuned on this file, so its numbers say nothing about independent accuracy.
 */
class RealDevEvalTest {
    private class Case(
        val id: String, val message: String, val link: String, val threat: String,
        val category: String, val language: String, val provenance: String
    )

    private class Scored(val case: Case, val positive: Boolean, val flagged: Boolean, val detail: String)

    private fun cases(): List<Case> {
        val text = javaClass.getResource("/eval/real_dev60.json")!!.readText(Charsets.UTF_8)
        val root = DevJson(text).value() as Map<*, *>
        return (root["cases"] as List<*>).map {
            val c = it as Map<*, *>
            fun f(name: String) = c[name] as String
            Case(
                f("id"), f("message"), f("expected_link_guard"), f("expected_threat_shield"),
                f("category"), f("language"),
                when (f("provenance")) {
                    "synthetic" -> "synthetic"
                    "public_corpus_text" -> "public corpus"
                    else -> "reported reconstruction"
                }
            )
        }
    }

    private val directory = RbiDirectory.parseCsv(File("src/main/assets/rbi_dla.csv").readText(Charsets.UTF_8))

    private fun link(c: Case) = LinkAnalyzer.analyze(c.message, directory)

    @Test
    fun score() {
        val cases = cases()
        assertEquals(60, cases.size)
        val out = StringBuilder()

        val links = cases.filter { it.link == "flag" || it.link == "no_strong_signal" }.map {
            val r = link(it)
            Scored(it, it.link == "flag", r.level != RiskLevel.LOW, "${r.level} ${r.score} ${r.findings.map { f -> f.code }}")
        }
        table(out, "Link Guard (flagged = MEDIUM or HIGH)", links)
        out.appendLine("Ambiguous (manual_review), excluded from both denominators:")
        for (c in cases.filter { it.link == "manual_review" }) {
            val r = link(c)
            out.appendLine("  ${c.id} ${r.level} ${r.score} ${r.findings.map { it.code }}")
        }
        out.appendLine()

        val threats = cases.filter { it.threat == "flag" || it.threat == "no_flag" }.map {
            val r = ThreatClassifier.classify(it.message)
            Scored(it, it.threat == "flag", r.isThreat, "score ${r.score} ${r.hits.map { h -> h.category.name + "=" + h.phrase }}")
        }
        table(out, "Threat Shield (flagged = threat)", threats)

        println(out)
        File("build/real-dev-report.txt").writeText(out.toString())
    }

    private fun table(out: StringBuilder, title: String, rows: List<Scored>) {
        fun count(list: List<Scored>): String {
            val pos = list.filter { it.positive }
            val neg = list.filter { !it.positive }
            return "caught ${pos.count { it.flagged }}/${pos.size} | false alarms ${neg.count { it.flagged }}/${neg.size}"
        }
        out.appendLine("== $title")
        out.appendLine("denominators: ${rows.count { it.positive }} positives, ${rows.count { !it.positive }} negatives")
        out.appendLine("all: ${count(rows)}")
        val groups = listOf<Pair<String, (Scored) -> String>>(
            "category" to { it.case.category }, "language" to { it.case.language }, "provenance" to { it.case.provenance }
        )
        for ((name, key) in groups) {
            out.appendLine("by $name:")
            for ((value, list) in rows.groupBy(key).toSortedMap()) out.appendLine("  $value: ${count(list)}")
        }
        for (r in rows) {
            if (r.positive != r.flagged) {
                out.appendLine("${if (r.flagged) "FALSE ALARM" else "MISS"} ${r.case.id} [${r.case.language}] ${r.case.message} -> ${r.detail}")
            }
        }
        out.appendLine()
    }
}
