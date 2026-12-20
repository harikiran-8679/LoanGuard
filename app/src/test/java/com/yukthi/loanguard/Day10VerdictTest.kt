package com.yukthi.loanguard

import com.yukthi.loanguard.core.Finding
import com.yukthi.loanguard.core.LinkAnalyzer
import com.yukthi.loanguard.core.ReasonCategory
import com.yukthi.loanguard.core.ResultSummary
import com.yukthi.loanguard.core.ResultView
import com.yukthi.loanguard.core.RiskResult
import com.yukthi.loanguard.core.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Day 10 finding F: a LOW result that explains a real warning sign must not be headed "No obvious warning signs".
 * Presentation only. Team-written cases, written after seeing the failure; NOT independent evaluation data.
 */
class Day10VerdictTest {
    private fun v(r: RiskResult, view: ResultView = ResultView.NORMAL) = ResultSummary.verdict(r, view).name
    private fun result(vararg f: Finding) = RiskResult.from(f.toList())

    @Test
    fun lowWithARealSignIsWeak() {
        assertEquals("WEAK_SIGNALS", v(LinkAnalyzer.analyze("https://bit.ly/demo123")))
        assertEquals("WEAK_SIGNALS", v(LinkAnalyzer.analyze("https://www.sbi.co.in@login-help.example/verify")))
        assertEquals("WEAK_SIGNALS", v(result(Finding("URGENCY", 15, ""))))
        assertEquals("WEAK_SIGNALS", v(LinkAnalyzer.analyze("https://bit.ly/demo123"), ResultView.OCR_NO_SIGNS))
    }

    @Test
    fun otherStatesUnchanged() {
        assertEquals("NO_OBVIOUS_SIGNS", v(LinkAnalyzer.analyze("https://example.com?email=test@example.com")))
        assertEquals("NO_OBVIOUS_SIGNS", v(result()))
        assertEquals("NO_OBVIOUS_SIGNS", v(result(Finding("NO_LENDER_NAMED", 10, ""))))
        assertEquals("NO_OBVIOUS_SIGNS", v(result(Finding("LENDER_UNVERIFIABLE", 10, ""), Finding("NAMED_APP_NOT_IN_DIRECTORY", 5, ""))))
        assertEquals("NO_OBVIOUS_SIGNS", v(result(Finding("SHORT_LINK_INFO", 0, ""))))
        assertEquals("BE_CAREFUL", v(result(Finding("SHORT_LINK", 15, ""), Finding("URGENCY", 20, ""))))
        assertEquals("HIGH_RISK", v(result(Finding("APK_LINK", 40, ""), Finding("ADVANCE_FEE", 25, ""))))
        assertEquals("UNABLE_TO_ASSESS", v(LinkAnalyzer.analyze("https://bit.ly/demo123"), ResultView.OCR_NOT_ENOUGH))
        // The reported A sentence before the fee fix had only the lender-unclear sign: not promoted to weak by that.
        assertEquals("NO_OBVIOUS_SIGNS", v(result(Finding("NO_LENDER_NAMED", 10, ""))))
    }

    @Test
    fun weakHasNoMainActionAndNamesTheLink() {
        val r = LinkAnalyzer.analyze("https://bit.ly/demo123")
        val weak = ResultSummary.verdict(r, ResultView.NORMAL)
        assertFalse(ResultSummary.hasMainAction(weak))
        assertEquals(ReasonCategory.RISKY_LINK, ResultSummary.mainReason(r, weak))
        // Shortened links and @-userinfo are not promoted to Be careful or High risk.
        assertTrue(weak != Verdict.BE_CAREFUL && weak != Verdict.HIGH_RISK)
    }

    @Test
    fun presentationNeverChangesTheResult() {
        val texts = listOf("https://bit.ly/demo123", "Your 45000 loan is ready. Deposit 650 before the amount is released.",
            "Pay Rs 500 fee", "https://example.com?email=test@example.com", "Hello")
        for (t in texts) {
            val before = LinkAnalyzer.analyze(t)
            val copy = before.copy(findings = before.findings.toList())
            for (view in ResultView.values()) {
                ResultSummary.verdict(before, view)
                ResultSummary.mainReason(before, ResultSummary.verdict(before, view))
            }
            assertEquals(t, copy, before)
            assertEquals(t, before, LinkAnalyzer.analyze(t))
        }
    }

    private fun load(dir: String): Map<String, String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/$dir/strings.xml"))
        val nodes = doc.getElementsByTagName("string")
        return (0 until nodes.length).associate { i -> nodes.item(i).attributes.getNamedItem("name").nodeValue to nodes.item(i).textContent }
    }

    private fun placeholders(s: String) = Regex("%(?:\\d+\\$)?[sd]").findAll(s).map { it.value }.sorted().toList()

    private val keys = listOf("verdict_weak", "explain_weak", "explain_weak_plain", "explain_weak_link", "weak_link_hidden",
        "weak_link_odd", "weak_link_http", "ocr_url_suggest", "ocr_url_use")

    @Test
    fun newStringsInAllLanguages() {
        val en = load("values")
        for (dir in listOf("values", "values-hi", "values-te")) {
            val t = load(dir)
            for (k in keys) {
                assertTrue("$dir missing $k", !t[k].isNullOrBlank())
                assertEquals("$dir placeholders in $k", placeholders(en.getValue(k)), placeholders(t.getValue(k)))
            }
        }
    }

    @Test
    fun weakWordingIsNeitherReassuringNorAlarming() {
        val en = load("values")
        for (k in listOf("verdict_weak", "explain_weak", "explain_weak_link")) {
            val s = en.getValue(k).lowercase()
            assertFalse(k, s.contains("no obvious") || s.contains("looks fine") || s.contains("high risk"))
        }
        for (k in listOf("explain_weak", "explain_weak_link")) assertTrue(k, en.getValue(k).contains("not confirmed safe"))
        assertTrue(en.getValue("explain_weak_link").contains("link"))
    }
}
