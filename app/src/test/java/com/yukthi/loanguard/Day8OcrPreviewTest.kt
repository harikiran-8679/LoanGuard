package com.yukthi.loanguard

import com.yukthi.loanguard.core.AnalyseAction
import com.yukthi.loanguard.core.OcrOption
import com.yukthi.loanguard.core.OcrPreview
import com.yukthi.loanguard.core.OcrQualityLevel
import com.yukthi.loanguard.core.TextOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Day 8 A3: typed or pasted text on the image screen is not held to OCR quality rules. */
class Day8OcrPreviewTest {
    private val userDevice by lazy {
        File(javaClass.classLoader!!.getResource("ocr/user_device_telugu_ocr_output.txt")!!.toURI()).readText()
    }

    private fun typed(option: OcrOption, text: String) = OcrPreview.typed(option).edit(text)

    @Test
    fun typedUrlShortTextAndTeluguAreAnalysable() {
        for (t in listOf("https://bit.ly/abc123", "Pay Rs 500 fee", "OTP 482913", "కాల్ చేయి")) {
            for (o in OcrOption.values()) {
                val p = typed(o, t)
                assertEquals(TextOrigin.TYPED, p.origin)
                assertEquals("$t / $o", AnalyseAction.ANALYSE, p.action)
                assertTrue("$t / $o reasons", p.reasons.isEmpty())
                assertTrue(!p.qualityRulesApply)
            }
        }
        assertEquals(AnalyseAction.NONE, typed(OcrOption.TELUGU, "   ").action)
    }

    @Test
    fun typedAfterClearingGarbageIsAnalysable() {
        val p = OcrPreview.fromRead(userDevice, OcrOption.AUTO, null, false)
        assertEquals(AnalyseAction.NONE, p.action)
        val t = p.edit("").edit("https://bit.ly/abc123")
        assertEquals(TextOrigin.TYPED, t.origin)
        assertEquals(AnalyseAction.ANALYSE, t.action)
    }

    @Test
    fun ocrTextKeepsItsRules() {
        val p = OcrPreview.fromRead(userDevice, OcrOption.AUTO, null, false)
        assertNotEquals(OcrQualityLevel.GOOD, p.effective)
        assertTrue(p.qualityRulesApply)
        val edited = p.edit(userDevice + " ok")
        assertEquals(TextOrigin.OCR, edited.origin)
        assertNotEquals(AnalyseAction.ANALYSE, edited.action)
        // A short OCR read is still gated.
        val short = OcrPreview.fromRead("OTP 482913", OcrOption.ENGLISH, listOf(0.9f), false)
        assertNotEquals(AnalyseAction.ANALYSE, short.action)
        // A fresh read replaces typed text completely (Re-scan or a language change builds a new preview).
        val reread = OcrPreview.fromRead(userDevice, OcrOption.HINDI, null, true)
        assertEquals(TextOrigin.OCR, reread.origin)
        assertTrue(reread.qualityRulesApply)
    }
}
