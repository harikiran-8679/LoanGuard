package com.yukthi.loanguard

import com.yukthi.loanguard.core.AppRiskScorer
import com.yukthi.loanguard.core.OcrText
import com.yukthi.loanguard.core.InstalledApp
import com.yukthi.loanguard.core.LinkAnalyzer
import com.yukthi.loanguard.core.RbiDirectory
import com.yukthi.loanguard.core.ThreatClassifier
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Day 8 A4: a per-message dump of detection output for every development set and fixture (never the holdout), so the
 * final gate can show that Phases D and E changed no detection. Writes build/detection-outputs.txt; the copy taken at
 * detection-frozen-v3 is builds/detection-outputs-v3.txt (git-ignored). Contains outputs only, no message text.
 */
class DetectionDumpTest {
    private val directory = RbiDirectory.parseCsv(File("src/main/assets/rbi_dla.csv").readText(Charsets.UTF_8))
    private val res = File("src/test/resources")

    private fun line(set: String, id: String, text: String): String {
        val lg = LinkAnalyzer.analyze(text, directory)
        val ts = ThreatClassifier.classify(text)
        return "$set\t$id\tLG=${lg.level} ${lg.score} ${lg.findings.map { it.code }}\tTS=${ts.isThreat} ${ts.score} " +
            "${ts.hits.map { it.category.name }}"
    }

    private fun tsv(name: String, textColumn: Int, idColumn: Int?): List<Pair<String, String>> =
        File(res, "eval/$name").readLines(Charsets.UTF_8).filter { it.isNotBlank() && !it.startsWith("#") }
            .mapIndexedNotNull { i, l ->
                val c = l.split('\t')
                if (c.size <= textColumn || (idColumn != null && c[idColumn] == "id")) null
                else (idColumn?.let { c[it] } ?: "#${i + 1}") to c[textColumn]
            }

    @Test
    fun dump() {
        // Only the named development files are read; any path whose name mentions a holdout is skipped unread.
        val out = ArrayList<String>()
        @Suppress("UNCHECKED_CAST")
        val dev60 = (DevJson(File(res, "eval/real_dev60.json").readText(Charsets.UTF_8)).value() as Map<*, *>)["cases"] as List<Map<*, *>>
        for (c in dev60) out += line("real_dev60", c["id"] as String, c["message"] as String)
        for ((id, t) in tsv("dev.tsv", 3, null)) out += line("day3_dev", id, t)
        for ((id, t) in tsv("day7_new.tsv", 3, 0)) out += line("day7_new", id, t)
        for ((id, t) in tsv("day8_threat_pairs.tsv", 3, 0)) out += line("day8_pairs", id, t)
        File(res, "regression/benign_notifications_12.tsv").readLines(Charsets.UTF_8).filter { it.isNotBlank() }
            .forEachIndexed { i, t -> out += line("benign12", "#${i + 1}", t) }
        // OCR fixtures: the recognised text files, analysed as text.
        File(res, "ocr").walk().onEnter { !it.name.contains("holdout", ignoreCase = true) }
            .filter { it.isFile && it.name.endsWith(".txt") && !it.path.contains("holdout", ignoreCase = true) }.sortedBy { it.path }
            .forEach { out += line("ocr", it.relativeTo(File(res, "ocr")).path, it.readText(Charsets.UTF_8)) }
        // Device Scan: made-up apps from every install source.
        val p = "android.permission."
        val perms = setOf(p + "READ_CONTACTS", p + "READ_SMS")
        val all = perms + (p + "SYSTEM_ALERT_WINDOW") + (p + "REQUEST_INSTALL_PACKAGES")
        val apps = listOf("DemoLoan Instant Cash" to "com.yukthi.demoloan", "Bright Torch" to "com.example.torch",
            "City Bank Mobile" to "com.example.citybank", "Rupee Fast Loan" to "com.example.rupeefast")
        for ((label, pkg) in apps) for ((src, inst) in listOf("store" to "com.android.vending", "other" to "com.example.store",
            "unknown" to null)) for ((g, granted) in listOf("granted" to perms, "asked" to emptySet())) {
            val r = AppRiskScorer.assess(InstalledApp(pkg, label, inst, false, all, granted), directory)
            out += "scan\t$label/$src/$g\t${r.verdict} ${r.result.score} ${r.result.findings.map { it.code }} ${r.identity}"
        }
        // Day 8 fee fix (v4): appended after the v3 lines so those stay comparable line by line.
        for ((id, t) in tsv("day8_fee_cases.tsv", 3, 0)) out += line("day8_fee", id, t)
        File(res, "ocr").walk().onEnter { !it.name.contains("holdout", ignoreCase = true) }
            .filter { it.isFile && it.name.endsWith(".txt") && !it.path.contains("holdout", ignoreCase = true) }.sortedBy { it.path }
            .forEach { out += line("ocrpath", it.relativeTo(File(res, "ocr")).path, OcrText.forAnalysis(it.readText(Charsets.UTF_8))) }
        // Day 8 Telugu threat fix (v5): appended after the v4 lines.
        for ((id, t) in tsv("day8_telugu_threat_cases.tsv", 3, 0)) out += line("day8_te_threat", id, t)
        File("build/detection-outputs.txt").writeText(out.joinToString("\n") + "\n")
        println("detection dump: ${out.size} lines")
        assertTrue(out.size > 300)
    }
}
