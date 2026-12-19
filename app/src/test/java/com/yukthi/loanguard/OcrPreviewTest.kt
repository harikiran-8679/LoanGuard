package com.yukthi.loanguard

import com.yukthi.loanguard.core.AnalyseAction
import com.yukthi.loanguard.core.LinkAnalyzer
import com.yukthi.loanguard.core.OcrOption
import com.yukthi.loanguard.core.OcrPreview
import com.yukthi.loanguard.core.OcrQualityLevel
import com.yukthi.loanguard.core.OcrResult
import com.yukthi.loanguard.core.ResultView
import com.yukthi.loanguard.core.RiskLevel
import com.yukthi.loanguard.core.TextOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/** Provenance rules for text on the image screen, and how OCR-derived results are shown (display only). */
class OcrPreviewTest {
    private val good = "Congratulations! Your instant loan of Rs 50,000 is approved. Pay Rs 999 processing fee now."
    private val goodConf = listOf(0.86f, 0.88f)
    private val userDevice by lazy {
        File(javaClass.classLoader!!.getResource("ocr/user_device_telugu_ocr_output.txt")!!.toURI()).readText()
    }

    @Test
    fun editingOcrTextKeepsOcrAndTakesTheWorseQuality() {
        val p = OcrPreview.fromRead(userDevice, OcrOption.AUTO, null, false)
        assertEquals(OcrQualityLevel.UNREADABLE, p.effective)
        // Typing a clean sentence on top of the garbled read does not make it GOOD: the original read still counts.
        val edited = p.edit(userDevice + " Please pay the processing fee today to release your loan amount")
        assertEquals(TextOrigin.OCR, edited.origin)
        assertEquals(OcrQualityLevel.UNREADABLE, edited.effective)
        // A good read edited into garbage becomes worse.
        val g = OcrPreview.fromRead(good, OcrOption.ENGLISH, goodConf, false)
        assertEquals(OcrQualityLevel.GOOD, g.effective)
        assertEquals(AnalyseAction.ANALYSE, g.action)
        val worse = g.edit("sU? swoKT 30oso@. á Jos3")
        assertEquals(TextOrigin.OCR, worse.origin)
        assertNotEquals(OcrQualityLevel.GOOD, worse.effective)
    }

    @Test
    fun clearingThenTypingMakesItTyped() {
        val p = OcrPreview.fromRead(userDevice, OcrOption.AUTO, null, false)
        val cleared = p.edit("")
        assertEquals(TextOrigin.TYPED, cleared.origin)
        assertEquals(AnalyseAction.NONE, cleared.action)
        val typed = cleared.edit("Pay Rs 999 processing fee today to release your loan, or we will call your family")
        assertEquals(TextOrigin.TYPED, typed.origin)
        assertEquals(OcrQualityLevel.GOOD, typed.effective)
        assertEquals(AnalyseAction.ANALYSE, typed.action)
    }

    @Test
    fun emptyReadThenTypingIsTyped() {
        val empty = OcrPreview.fromRead("", OcrOption.ENGLISH, emptyList(), false)
        assertEquals(OcrQualityLevel.UNREADABLE, empty.effective)
        val typed = empty.edit("Pay Rs 999 processing fee today to release your loan, or we will call your family")
        assertEquals(TextOrigin.TYPED, typed.origin)
        assertEquals(AnalyseAction.ANALYSE, typed.action)
    }

    @Test
    fun freshReadReplacesTheWholeState() {
        // Re-scan or a language change builds a new preview from the new read: nothing of the old one is kept.
        val old = OcrPreview.fromRead(good, OcrOption.AUTO, goodConf, false)
        val rescan = OcrPreview.fromRead(userDevice, OcrOption.ENGLISH, null, false)
        assertEquals(OcrOption.ENGLISH, rescan.option)
        assertEquals(OcrQualityLevel.UNREADABLE, rescan.effective)
        assertNotEquals(old.effective, rescan.effective)
        // And the other way: a bad read followed by a good re-read is judged only on the new read.
        val reread = OcrPreview.fromRead(good, OcrOption.AUTO, goodConf, false)
        assertEquals(OcrQualityLevel.GOOD, reread.effective)
    }

    @Test
    fun teluguOptionRunsNoOcrAndStartsTyped() {
        assertNull(OcrOption.TELUGU.language)
        val t = OcrPreview.typed(OcrOption.TELUGU)
        assertEquals(TextOrigin.TYPED, t.origin)
        assertEquals(AnalyseAction.NONE, t.action)
        val typed = t.edit("మీ లోన్ ఆమోదించబడింది. ముందుగా ప్రాసెసింగ్ ఫీజు ₹999 కట్టండి.")
        assertEquals(AnalyseAction.ANALYSE, typed.action)
    }

    @Test
    fun actionsPerQuality() {
        assertEquals(AnalyseAction.NONE, OcrPreview.fromRead(userDevice, OcrOption.AUTO, null, false).action)
        val doubtful = OcrPreview.fromRead(good, OcrOption.AUTO, listOf(0.4f, 0.5f), false)
        assertEquals(OcrQualityLevel.DOUBTFUL, doubtful.effective)
        assertEquals(AnalyseAction.ANALYSE_ANYWAY, doubtful.action)
    }

    @Test
    fun userDeviceRegressionCannotGiveACalmVerdict() {
        // The user's real Telugu screenshot read: not GOOD, no normal Analyse button.
        val p = OcrPreview.fromRead(userDevice, OcrOption.AUTO, null, false)
        assertNotEquals(OcrQualityLevel.GOOD, p.effective)
        assertNotEquals(AnalyseAction.ANALYSE, p.action)
        // Even if the text reached Link Guard (for example after "Analyse anyway" on a less garbled read), a LOW result
        // is shown as "Not enough readable text to judge", never as a level.
        val level = LinkAnalyzer.analyze(userDevice, null).level
        val view = OcrResult.view(level, p.effective)
        assertNotEquals(ResultView.NORMAL, view)
        assertNotEquals(ResultView.OCR_NO_SIGNS, view)
    }

    @Test
    fun resultViewByOrigin() {
        assertEquals(ResultView.NORMAL, OcrResult.view(RiskLevel.LOW, null))
        assertEquals(ResultView.NORMAL, OcrResult.view(RiskLevel.HIGH, null))
        assertEquals(ResultView.OCR_WITH_NOTE, OcrResult.view(RiskLevel.HIGH, OcrQualityLevel.GOOD))
        assertEquals(ResultView.OCR_WITH_NOTE, OcrResult.view(RiskLevel.MEDIUM, OcrQualityLevel.DOUBTFUL))
        assertEquals(ResultView.OCR_NO_SIGNS, OcrResult.view(RiskLevel.LOW, OcrQualityLevel.GOOD))
        assertEquals(ResultView.OCR_NOT_ENOUGH, OcrResult.view(RiskLevel.LOW, OcrQualityLevel.DOUBTFUL))
        assertEquals(ResultView.OCR_NOT_ENOUGH, OcrResult.view(RiskLevel.LOW, OcrQualityLevel.UNREADABLE))
    }

    @Test
    fun mainBoxEditsKeepOcrOriginUntilCleared() {
        assertNull(OcrResult.afterEdit(null, "anything"))
        assertNull(OcrResult.afterEdit(OcrQualityLevel.GOOD, ""))
        assertEquals(OcrQualityLevel.DOUBTFUL, OcrResult.afterEdit(OcrQualityLevel.DOUBTFUL, good))
        assertNotEquals(OcrQualityLevel.GOOD, OcrResult.afterEdit(OcrQualityLevel.GOOD, "sU? swoKT 30oso@. á Jos3"))
    }
}
