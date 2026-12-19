package com.yukthi.loanguard

import com.yukthi.loanguard.core.AnalyseAction
import com.yukthi.loanguard.core.Finding
import com.yukthi.loanguard.core.LinkAnalyzer
import com.yukthi.loanguard.core.OcrOption
import com.yukthi.loanguard.core.OcrPreview
import com.yukthi.loanguard.core.ReasonCategory
import com.yukthi.loanguard.core.ResultSummary
import com.yukthi.loanguard.core.ResultView
import com.yukthi.loanguard.core.RiskResult
import com.yukthi.loanguard.core.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Day 8 D1/D6: the short result view's logic and the wording rules, in English, Hindi and Telugu. */
class Day8ResultTest {
    private val langs = listOf("values", "values-hi", "values-te").associateWith {
        Regex("<string name=\"([^\"]+)\"[^>]*>([^<]*)</string>").findAll(File("src/main/res/$it/strings.xml").readText())
            .associate { m -> m.groupValues[1] to m.groupValues[2].replace("\\'", "'").replace("\\\"", "\"") }
    }

    private fun result(vararg f: Finding, loan: Boolean = true) = RiskResult.from(f.toList(), loanRelated = loan)

    @Test
    fun verdictMapping() {
        val high = result(Finding("ADVANCE_FEE", 25, ""), Finding("APK_LINK", 40, ""))
        val medium = result(Finding("URGENCY", 20, ""), Finding("NO_LENDER_NAMED", 5, ""))
        val low = result(Finding("NO_LENDER_NAMED", 5, ""))
        val notLoan = result(loan = false)
        assertEquals(Verdict.HIGH_RISK, ResultSummary.verdict(high, ResultView.NORMAL))
        assertEquals(Verdict.BE_CAREFUL, ResultSummary.verdict(medium, ResultView.NORMAL))
        assertEquals(Verdict.NO_OBVIOUS_SIGNS, ResultSummary.verdict(low, ResultView.NORMAL))
        assertEquals(Verdict.NO_OBVIOUS_SIGNS, ResultSummary.verdict(notLoan, ResultView.NORMAL))
        assertEquals(Verdict.HIGH_RISK, ResultSummary.verdict(high, ResultView.OCR_WITH_NOTE))
        assertEquals(Verdict.NO_OBVIOUS_SIGNS, ResultSummary.verdict(low, ResultView.OCR_NO_SIGNS))
        // Doubtful or unreadable picture text is never a calm verdict.
        assertEquals(Verdict.UNABLE_TO_ASSESS, ResultSummary.verdict(low, ResultView.OCR_NOT_ENOUGH))
        assertEquals(Verdict.UNABLE_TO_ASSESS, ResultSummary.verdict(notLoan, ResultView.OCR_NOT_ENOUGH))
        assertTrue(ResultSummary.hasMainAction(Verdict.HIGH_RISK) && ResultSummary.hasMainAction(Verdict.BE_CAREFUL))
        assertFalse(ResultSummary.hasMainAction(Verdict.NO_OBVIOUS_SIGNS) || ResultSummary.hasMainAction(Verdict.UNABLE_TO_ASSESS))
        assertFalse(ResultSummary.DETAILS_OPEN_BY_DEFAULT)
    }

    @Test
    fun mainReasonIsTheStrongestCategorisedSign() {
        val high = result(Finding("ADVANCE_FEE", 25, ""), Finding("APK_LINK", 40, ""), Finding("LOAN_LIKE", 0, ""))
        assertEquals(ReasonCategory.APP_FILE, ResultSummary.mainReason(high, Verdict.HIGH_RISK))
        val fee = result(Finding("ADVANCE_FEE", 25, ""), Finding("SHORT_LINK", 15, ""))
        assertEquals(ReasonCategory.FEE_FIRST, ResultSummary.mainReason(fee, Verdict.BE_CAREFUL))
        assertNull(ResultSummary.mainReason(fee, Verdict.NO_OBVIOUS_SIGNS))
        assertNull(ResultSummary.mainReason(result(Finding("SOMETHING_NEW", 30, "")), Verdict.HIGH_RISK))
        // Every category has a string in every language.
        for (c in ReasonCategory.values()) for ((l, m) in langs) assertTrue("$l $c", m.containsKey("reason_" + c.name.lowercase()))
    }

    @Test
    fun scoreTextIsNeverAPercentOrAProbability() {
        val negation = mapOf("values" to "This is not a probability", "values-hi" to "संभावना (probability) नहीं",
            "values-te" to "సంభావ్యత (probability) కాదు")
        for ((l, m) in langs) {
            val t = ResultSummary.scoreText(m.getValue("lg_technical_score"), 87)
            assertTrue("$l $t", t.contains("87") && t.contains("100"))
            assertFalse("$l $t", t.contains("%"))
            // The honest disclaimer must be there in every language.
            assertTrue("$l $t", t.contains(negation.getValue(l)))
        }
        assertEquals("Technical score: 100 of 100. This is not a probability.",
            ResultSummary.scoreText(langs.getValue("values").getValue("lg_technical_score"), 140))
        // No string puts a % next to a number (format codes aside).
        for ((l, m) in langs) for ((k, v) in m) {
            val plain = v.replace(Regex("%\\d\\$[sd]|%[sd]"), "")
            assertFalse("$l $k: $v", Regex("\\d\\s?%|%\\s?\\d|%%").containsMatchIn(plain))
        }
    }

    @Test
    fun noStringPromisesSafety() {
        val en = Regex("(?i)\\b(is safe|are safe|100% safe|completely safe|guaranteed|no risk|nothing to worry about|verified safe|" +
            "safe to (pay|install|click))\\b")
        val enNegation = Regex("(?i)\\b(not|no|never|cannot|can't|does not|doesn't)\\b")
        val sentence = Regex("(?<=[.!?\u0964])\\s+")
        val failures = mutableListOf<String>()
        for ((k, v) in langs.getValue("values")) for (s in v.split(sentence)) {
            if (en.containsMatchIn(s) && !enNegation.containsMatchIn(s)) failures += "en $k: $s"
        }
        for ((k, v) in langs.getValue("values-hi")) for (s in v.split(sentence)) {
            // A promise is "... सुरक्षित है" without a negation in the sentence ("मतलब यह नहीं कि", "साबित नहीं करते कि").
            if (Regex("सुरक्षित (है|हैं)|पूरी तरह सुरक्षित|कोई खतरा नहीं|गारंटी").containsMatchIn(s) && !s.contains("नहीं"))
                failures += "hi $k: $s"
        }
        for ((k, v) in langs.getValue("values-te")) for (s in v.split(sentence)) {
            // "సురక్షితం" (is safe) is a promise; "సురక్షితంగా ఉంచండి" (keep it safe) is an instruction.
            if (Regex("సురక్షితం(?!గా)|సురక్షితమే|ఎలాంటి ప్రమాదం లేదు|హామీ").containsMatchIn(s) && !s.contains("కాదు") &&
                !s.contains("లేదు")) failures += "te $k: $s"
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
        // The honest "does not mean the message is safe" disclaimer stays, in all three languages.
        for ((l, m) in langs) assertTrue(l, m.getValue("explain_no_signs").isNotBlank())
        assertTrue(langs.getValue("values").getValue("explain_no_signs").contains("does not mean the message is safe"))
        assertTrue(langs.getValue("values-hi").getValue("explain_no_signs").contains("मतलब यह नहीं कि संदेश सुरक्षित है"))
        assertTrue(langs.getValue("values-te").getValue("explain_no_signs").contains("సురక్షితమని కాదు"))
        // "Low risk" is no longer the Link Guard headline.
        assertFalse(langs.getValue("values").getValue("verdict_no_signs").contains("Low"))
    }

    @Test
    fun shortTypedTextIsAnalysableInBothBoxes() {
        for (t in listOf("https://bit.ly/abc123", "Pay Rs 500 fee")) {
            // Image screen: typed text gets Analyse.
            assertEquals(AnalyseAction.ANALYSE, OcrPreview.typed(OcrOption.ENGLISH).edit(t).action)
            // Link Guard box: the Check button needs only non-blank text; the analyser gives a normal result.
            assertTrue(t.isNotBlank())
            val r = LinkAnalyzer.analyze(t)
            ResultSummary.verdict(r, ResultView.NORMAL)
        }
        assertTrue("SHORT_LINK" in LinkAnalyzer.analyze("https://bit.ly/abc123").findings.map { it.code })
    }
}
