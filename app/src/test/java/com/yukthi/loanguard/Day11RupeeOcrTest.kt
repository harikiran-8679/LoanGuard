package com.yukthi.loanguard

import com.yukthi.loanguard.core.LinkAnalyzer
import com.yukthi.loanguard.core.OcrText
import com.yukthi.loanguard.core.RiskLevel
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Day 11 (D): no new rule. ML Kit sometimes drops "₹" or reads "₹800" as "7800". Nothing converts a 7 into ₹ or
 * guesses an amount; these checks pin that the Day 10 bare-amount cases behave exactly as at detection-frozen-v6,
 * typed or after the picture-text clean-up. Team-written, synthetic.
 */
class Day11RupeeOcrTest {
    private fun out(t: String) = LinkAnalyzer.analyze(t).let { Triple(it.level, it.score, it.findings.map { f -> f.code }) }

    @Test
    fun bareAmountCasesUnchanged() {
        val fee = Triple(RiskLevel.MEDIUM, 35, listOf("ADVANCE_FEE", "NO_LENDER_NAMED"))
        for (t in listOf(
            "Pay 7800 before receiving the loan",
            "Pay 800 before receiving the loan",
            "Pay ₹800 before receiving the loan",
            "Loan approved. Pay 7800 processing fee before disbursal.",
        )) {
            assertEquals(t, fee, out(t))
            assertEquals(t, fee, out(OcrText.forAnalysis(t)))
        }
        // A misread amount in a repayment reminder is not turned into a fee demand.
        assertEquals(Triple(RiskLevel.LOW, 10, listOf("NO_LENDER_NAMED")), out("Your EMI of 7800 is due on 5 January."))
    }

    @Test
    fun theTextIsNeverRewritten() {
        // The amount stays as read: no ₹ is inserted and 7800 is not changed to 800.
        assertEquals("Pay 7800 before receiving the loan", OcrText.forAnalysis("Pay 7800 before receiving the loan"))
    }
}
