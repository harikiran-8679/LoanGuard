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
 * Day 10 finding D: a link read from a picture as "https://bit. ly/demo123". Team-written cases, written after seeing
 * the failure; regression checks, NOT independent evaluation data. The text is never changed without the user's tap,
 * and no link is opened or resolved.
 */
class Day10OcrUrlTest {
    private val broken = "https://bit. ly/demo123"
    private val fixed = "https://bit.ly/demo123"
    private fun read(t: String, conf: List<Float>? = null) = OcrPreview.fromRead(t, OcrOption.AUTO, conf, false)

    @Test
    fun brokenReadIsShownUnchangedAndNotAnalysedSilently() {
        val p = read(broken)
        assertEquals(broken, p.text)
        assertNotEquals(AnalyseAction.ANALYSE, p.action)
    }

    @Test
    fun splitLinkGetsAConfirmableSuggestion() {
        assertEquals(fixed, OcrUrlRepair.suggest(broken))
        assertEquals("Check https://bit.ly/demo123 now", OcrUrlRepair.suggest("Check https://bit. ly/demo123 now"))
        assertEquals("www.example.com/path?a=1", OcrUrlRepair.suggest("www.example. com/path?a=1"))
        assertEquals("https://tinyurl.com", OcrUrlRepair.suggest("https://tinyurl. com"))
        // The suggestion only removes that one space: path and query are kept exactly.
        val s = OcrUrlRepair.suggest("https://bit. ly/AbC-12?x=Y#z")
        assertEquals("https://bit.ly/AbC-12?x=Y#z", s)
    }

    @Test
    fun noSuggestionWhenNotUnambiguous() {
        val none = listOf(
            "see https://example. Then we can talk",
            "https://example .com",
            "https://bit. lyx/demo",
            "https://bit. ly.",
            "https://bit. ly demo",
            "Pay now. ly/abc",
            "https://bit.ly/demo123",
            "https://bit. ly/a https://tinyurl. com/b",
            "https://bit. LY/demo",
            "https://bit. notatld/demo",
            "",
        )
        for (t in none) assertNull(t, OcrUrlRepair.suggest(t))
    }

    @Test
    fun acceptedSuggestionIsAnalysableAndShortLinkFires() {
        val p = read(broken)
        val after = p.edit(OcrUrlRepair.suggest(p.text)!!)
        assertEquals(fixed, after.text)
        assertEquals(AnalyseAction.ANALYSE, after.action)
        assertTrue(LinkAnalyzer.analyze(after.text).findings.any { it.code == "SHORT_LINK" })
    }

    @Test
    fun handCorrectedOrDirectlyReadUrlIsAnalysable() {
        assertEquals(AnalyseAction.ANALYSE, read(broken).edit(fixed).action)
        assertEquals(AnalyseAction.ANALYSE, read(fixed).action)
        assertEquals(OcrQualityLevel.GOOD, OcrQuality.assess(fixed).level)
        assertEquals(OcrQualityLevel.GOOD, OcrQuality.assess("www.example.com/apply").level)
        assertEquals(OcrQualityLevel.GOOD, OcrQuality.assess("https://bit.ly/demo123 10:42 PM").level)
    }

    @Test
    fun otherReasonsStillApply() {
        // Low ML Kit confidence still makes a URL-only read doubtful.
        assertNotEquals(OcrQualityLevel.GOOD, OcrQuality.assess(fixed, listOf(0.4f, 0.5f)).level)
        // Not URL-only: noise next to the link keeps its old verdict.
        val noisy = "https://bit.ly/demo123 xQz7 kLm9q Zr4t"
        assertNotEquals(AnalyseAction.ANALYSE, read(noisy).action)
        // Broken URLs and random text stay rejected.
        for (t in listOf("https://", "ly/demo123", "xQz 7#k@ lMn0p", "%%% ### @@@", "bit. ly"))
            assertNotEquals(t, OcrQualityLevel.GOOD, OcrQuality.assess(t).level)
        // An edit of an unreadable read that is not a whole, well-formed link stays blocked.
        val garbled = read("xQz7 kLm9q Zr4t wQ8p")
        assertNotEquals(AnalyseAction.ANALYSE, garbled.edit("xQz7 kLm9q Zr4t wQ8 hello").action)
    }

    /** Writes the gate's verdict for every OCR fixture text, for the Day 10 before/after table. */
    @Test
    fun writeFixtureGateTable() {
        val res = File("src/test/resources/ocr")
        val rows = res.walk().onEnter { !it.name.contains("holdout", ignoreCase = true) }
            .filter { it.isFile && it.name.endsWith(".txt") && !it.name.contains("holdout", ignoreCase = true) }
            .sortedBy { it.path }
            .map { f ->
                val a = OcrQuality.assess(f.readText(Charsets.UTF_8))
                "${f.relativeTo(res).path}\t${a.level}\t${a.reasons.joinToString(",")}"
            }.toList()
        File("build/d10-ocr-gate.txt").writeText(rows.joinToString("\n") + "\n")
        assertTrue(rows.isNotEmpty())
    }
}
