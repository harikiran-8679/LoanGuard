package com.yukthi.loanguard

import com.yukthi.loanguard.core.AnalyseAction
import com.yukthi.loanguard.core.LinkAnalyzer
import com.yukthi.loanguard.core.OcrOption
import com.yukthi.loanguard.core.OcrPreview
import com.yukthi.loanguard.core.OcrQuality
import com.yukthi.loanguard.core.OcrQualityLevel
import com.yukthi.loanguard.core.OcrUrlRepair
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Day 11 (C): the vivo read "https://bit . ly/ demo1 23" (the screenshot said https://bit.ly/demo123). Team-written
 * variants, written after seeing the failure; regression checks, NOT independent evaluation data. The suggestion is
 * only shown; the text changes only on the user's tap, and the OCR gate is unchanged. Writes build/d11-url-cases.txt.
 */
class Day11OcrUrlTest {
    private val vivo = "https://bit . ly/ demo1 23"
    private fun read(t: String, conf: List<Float>? = null) = OcrPreview.fromRead(t, OcrOption.AUTO, conf, false)

    private val suggested = linkedMapOf(
        vivo to "https://bit.ly/demo123",
        "https://bit . ly/demo123" to "https://bit.ly/demo123",
        "https://bit.ly/ demo123" to "https://bit.ly/demo123",
        "https://bit.ly/demo1 23" to "https://bit.ly/demo123",
        "https://bit\t.\tly/demo123" to "https://bit.ly/demo123",
        "https://bit .\nly/ demo123" to "https://bit.ly/demo123",
        "  https://bit . ly/ demo1 23  " to "https://bit.ly/demo123",
        "https://exam ple.com/x" to "https://example.com/x",
        "www. example. com/apply" to "www.example.com/apply",
        "https://tinyurl . com/ abc12" to "https://tinyurl.com/abc12",
        "HTTPS://BIT . LY/DEMO123" to "HTTPS://BIT.LY/DEMO123",
        "https://bit . ly/Demo" to "https://bit.ly/Demo",
    )

    private val notSuggested = listOf(
        "Click https://bit . ly/ demo1 23 now",            // prose around the link
        "https://bit . ly/demo please",                     // an ordinary word after the link
        "https://bit . ly/demo. Call us",                   // a sentence after it
        "https://bit . ly/ Demo",                           // a separate capitalised word: could be prose
        "https://bit . ly/a https://tinyurl . com/b",       // two links
        "https://bit . ly/a www.example.com",               // two links
        "bit . ly/ demo1 23",                               // no scheme and no www.
        "https://example . notatld/x",                      // ending LoanGuard does not know
        "https://bit . ly/ demo1 23 ₹500",                  // a character that is not part of a link
        "https://b i t . l y / d e m o",                    // too many fragments
        "https://bit . ly/" + "a".repeat(200) + " 1",       // too long
        "https://bit.ly/demo123",                           // nothing to join
        "https://",
        "",
    )

    @Test
    fun vivoReadIsReproducedAndGetsASuggestion() {
        // Before (unchanged behaviour): unreadable, Analyse disabled, the Day 10 one-space suggestion does not apply.
        val p = read(vivo)
        assertEquals(vivo, p.text)
        assertEquals(OcrQualityLevel.UNREADABLE, OcrQuality.assess(vivo).level)
        assertEquals(AnalyseAction.NONE, p.action)
        assertNull(OcrUrlRepair.suggest(vivo))
        // After: a possible correction is offered; the preview text itself is not changed.
        assertEquals("https://bit.ly/demo123", OcrUrlRepair.suggestJoined(p.text))
        assertEquals(vivo, p.text)
        // The tap puts it in the editable box; then the existing gate decides, and SHORT_LINK fires.
        val after = p.edit(OcrUrlRepair.suggestJoined(p.text)!!)
        assertEquals(AnalyseAction.ANALYSE, after.action)
        assertTrue(LinkAnalyzer.analyze(after.text).findings.any { it.code == "SHORT_LINK" })
    }

    @Test
    fun variants() {
        val report = StringBuilder("input\tgate before\tDay 10 suggest\tDay 11 suggestJoined\taction after tap\n")
        for ((input, expected) in suggested) {
            val s = OcrUrlRepair.suggestJoined(input)
            assertEquals(input, expected, s)
            val after = read(input).edit(s!!)
            // Analyse is enabled after the tap only if the corrected text passes the unchanged gate.
            assertEquals(input, OcrQuality.assess(s).level == OcrQualityLevel.GOOD, after.action == AnalyseAction.ANALYSE)
            report.appendLine(row(input, s, after.action.name))
        }
        for (input in notSuggested) {
            assertNull(input, OcrUrlRepair.suggestJoined(input))
            report.appendLine(row(input, null, "-"))
        }
        File("build/d11-url-cases.txt").writeText(report.toString())
    }

    private fun row(input: String, s: String?, action: String) =
        "${input.replace("\t", "\\t").replace("\n", "\\n").take(60)}\t${OcrQuality.assess(input).level}\t" +
            "${OcrUrlRepair.suggest(input) ?: "-"}\t${s ?: "-"}\t$action"

    @Test
    fun gateIsNotWeakened() {
        // The raw reads keep exactly the gate verdict they had: the suggestion does not touch OcrQuality.
        for (t in listOf(vivo, "https://bit . ly/demo123", "xQz 7#k@ lMn0p", "%%% ### @@@", "bit. ly"))
            assertNotEquals(t, OcrQualityLevel.GOOD, OcrQuality.assess(t).level)
        // Low recognition confidence still blocks the corrected link.
        assertNotEquals(OcrQualityLevel.GOOD, OcrQuality.assess("https://bit.ly/demo123", listOf(0.4f, 0.5f)).level)
        // Typed text gets no suggestion (the UI offers it for picture text only), and blank text none at all.
        assertNull(OcrUrlRepair.suggestJoined("   "))
    }

    /** The gate's verdict for every OCR fixture text, in the Day 10 table format, for a before/after diff. */
    @Test
    fun writeFixtureGateTable() {
        val res = File("src/test/resources/ocr")
        val rows = res.walk().onEnter { !it.name.contains("holdout", ignoreCase = true) }
            .filter { it.isFile && it.name.endsWith(".txt") && !it.name.contains("holdout", ignoreCase = true) }
            .sortedBy { it.path }
            .map { f ->
                val text = f.readText(Charsets.UTF_8)
                val a = OcrQuality.assess(text)
                "${f.relativeTo(res).path}\t${a.level}\t${a.reasons.joinToString(",")}\t${OcrUrlRepair.suggestJoined(text) ?: "-"}"
            }.toList()
        File("build/d11-ocr-gate.txt").writeText(rows.joinToString("\n") + "\n")
        assertTrue(rows.isNotEmpty())
    }
}
