package com.yukthi.loanguard

import com.yukthi.loanguard.core.LinkAnalyzer
import com.yukthi.loanguard.core.OcrText
import com.yukthi.loanguard.core.RiskLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Day 8 device report: a payment demanded before the loan is paid out ("release charge before receiving the funds")
 * was missed in English, and in Hindi only when read from a picture. Cases are team-written (eval/day8_fee_cases.tsv);
 * the OCR files are the emulator's real ML Kit output for renders of them (tools/ocr_samples/fee).
 */
class Day8FeeTest {
    private fun fee(t: String) = LinkAnalyzer.analyze(t).findings.any { it.code == "ADVANCE_FEE" }
    private val ocr = File("src/test/resources/ocr/fee")
    private fun ocrText(name: String) = File(ocr, name).readText()

    @Test
    fun typedCases() {
        val rows = File("src/test/resources/eval/day8_fee_cases.tsv").readLines()
            .filter { it.isNotBlank() && !it.startsWith("#") }.map { it.split('\t') }
        val wrong = rows.filter { (_, _, expect, text) -> fee(text) != (expect == "fee") }.map { it[0] }
        assertTrue("wrong: $wrong", wrong.isEmpty())
        assertEquals(26, rows.size)
        // No case is pushed to High risk by this finding alone.
        for ((id, _, expect, text) in rows) if (expect == "fee") {
            assertEquals(id, RiskLevel.MEDIUM, LinkAnalyzer.analyze(text).level)
        }
    }

    @Test
    fun pictureTextIsCaughtAfterUnwrapping() {
        // Root cause, kept as a check: the raw recognizer text misses it (rupee read as "श", line wrap mid-sentence).
        assertTrue(ocrText("hi_release_narrow.deva.txt").contains("श350"))
        assertTrue(ocrText("hi_release_wide.deva.txt").contains("श्350"))
        assertFalse(fee(ocrText("hi_release_narrow.deva.txt")))
        assertFalse(fee(ocrText("hi_release_wide.deva.txt")))
        for (n in listOf("hi_release_narrow.deva.txt", "hi_release_wide.deva.txt", "en_release_narrow.latin.txt",
            "en_release_wide.latin.txt")) {
            assertTrue(n, fee(OcrText.forAnalysis(ocrText(n))))
        }
        // Fees taken from the loan amount stay unflagged on the picture path too.
        for (n in listOf("hi_deducted_narrow.deva.txt", "en_deducted_narrow.latin.txt")) {
            assertFalse(n, fee(OcrText.forAnalysis(ocrText(n))))
        }
    }

    @Test
    fun ocrTextOnlyUndoesWrapAndTheMisreadRupee() {
        assertEquals("Pay a 750 release charge before receiving the funds.",
            OcrText.forAnalysis("Pay a 750 release charge\nbefore receiving the funds."))
        // Sentence ends, blank lines and the danda keep their breaks: separate messages are not merged.
        assertEquals("Hi.\nSee you", OcrText.forAnalysis("Hi.\nSee you"))
        assertEquals("Rahul\n\nPay now", OcrText.forAnalysis("Rahul\n\nPay now"))
        assertEquals("ऋण तैयार है।\nजमा करें", OcrText.forAnalysis("ऋण तैयार है।\nजमा करें"))
        assertEquals("Time:\n10:42", OcrText.forAnalysis("Time:\n10:42"))
        // The rupee repair touches only a lone "श" glued to digits.
        assertEquals("पहले ₹350 जमा", OcrText.forAnalysis("पहले श350 जमा"))
        assertEquals("पहले ₹350 जमा", OcrText.forAnalysis("पहले श्350 जमा"))
        for (t in listOf("शहर 350", "विशेष5", "श 350", "देश2", "प्रवेश 12")) assertEquals(t, OcrText.forAnalysis(t))
        assertEquals("", OcrText.forAnalysis(""))
    }

    @Test
    fun lineWrapAloneHidesTheTrigger() {
        // Only the wrap separates "Pay ₹750 now" from "before receiving the funds". Typed text with a real line
        // break is analysed as written (the app applies OcrText to picture text only).
        val wrapped = "Your loan is ready. Pay ₹750 now\nbefore receiving the funds."
        assertFalse(fee(wrapped))
        assertTrue(fee(OcrText.forAnalysis(wrapped)))
    }
}
