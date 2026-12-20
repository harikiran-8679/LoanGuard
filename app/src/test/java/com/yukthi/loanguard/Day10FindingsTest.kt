package com.yukthi.loanguard

import com.yukthi.loanguard.core.LinkAnalyzer
import com.yukthi.loanguard.core.OcrText
import com.yukthi.loanguard.core.ResultSummary
import com.yukthi.loanguard.core.ResultView
import com.yukthi.loanguard.core.RiskLevel
import com.yukthi.loanguard.core.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Day 10 findings A, B, C and E (manual testing on the vivo). Team-written cases, written AFTER seeing the failures;
 * they are regression checks, NOT independent evaluation data, and are not part of any dev or holdout set.
 * Every positive has lending context, a payment demand and the payment placed before the funds.
 */
class Day10FindingsTest {
    private fun fee(t: String) = LinkAnalyzer.analyze(t).let { r ->
        r.findings.any { it.code == "ADVANCE_FEE" } && (r.level == RiskLevel.MEDIUM || r.level == RiskLevel.HIGH)
    }

    private fun misses(cases: List<String>) = cases.filterNot { fee(it) }

    /** A: payment before the amount is released / disbursed / credited / transferred / sent. */
    private val findingA = listOf(
        "Your 45000 loan is ready. Deposit 650 before the amount is released.",
        "Your loan of ₹45,000 is approved. Pay ₹ 650 before the money is disbursed.",
        "Congratulations, your Rs 45,000 loan is sanctioned. Send Rs650 processing fee before the funds are credited.",
        "LOAN READY - INR 45000. Transfer INR 650 verification charge before the amount gets transferred to you.",
        "your loan of 45,000 is approved. remit 650 rupees before the loan amount will be sent to your bank.",
        "Your ₹2 lakh loan is approved. Deposit Rs. 650/- clearance fee prior to the amount being released.",
    )

    /** B: funds move after / once / only after you pay; credit wording as the lending context. */
    private val findingB = listOf(
        "The approved credit amount will be transferred after you pay the activation charge of ₹450.",
        "Your approved credit limit of ₹50,000 will be released once you pay the insurance fee of INR 999.",
        "The loan amount will be credited only after you deposit Rs. 450/- as registration charge.",
        "Your credit amount of ₹30,000 is approved and will be sent after you send the ₹ 450 verification fee.",
        "Loan approved! The money will be disbursed once you remit 450 rupees towards the release charge.",
        "APPROVED CREDIT AMOUNT WILL BE CREDITED AFTER YOU PAY THE UNLOCK CHARGE OF RS 450",
    )

    /** C: the rupee sign dropped by the recognizer, so only a bare amount is left after the payment verb. */
    private val findingC = listOf(
        "Pay 800 before receiving the loan.",
        "Pay ₹800 before receiving the loan.",
        "Pay Rs800 first to get loan",
        "pay  800 before receiving the LOAN .",
        "Kindly deposit 1500 before getting your loan.",
        "Transfer 2,500 prior to receiving the loan.",
        "Send 999 only before the loan is disbursed.",
    )

    @Test
    fun findingA_payBeforeAmountReleased() {
        assertTrue("missed: ${misses(findingA)}", misses(findingA).isEmpty())
    }

    @Test
    fun findingB_fundsMoveOnlyAfterYouPay() {
        assertTrue("missed: ${misses(findingB)}", misses(findingB).isEmpty())
    }

    @Test
    fun findingC_bareAmountAfterPayVerb() {
        assertTrue("missed: ${misses(findingC)}", misses(findingC).isEmpty())
    }

    @Test
    fun findingC_pictureTextWithBreaksAndSpaces() {
        val ocr = listOf("Pay 800 before\nreceiving the loan.", "Pay 800 before receiving the loan.   ",
            "Deposit 650\nbefore the amount is released. Your 45000 loan is ready.")
        val missed = ocr.filterNot { fee(OcrText.forAnalysis(it)) }
        assertTrue("missed: $missed", missed.isEmpty())
    }

    @Test
    fun noFeeCaseIsPushedToHighByTheFeeAlone() {
        for (t in findingA + findingB + findingC) {
            val r = LinkAnalyzer.analyze(t)
            if (r.findings.any { it.code == "ADVANCE_FEE" } && r.findings.none { it.points >= 25 && it.code != "ADVANCE_FEE" })
                assertEquals(t, RiskLevel.MEDIUM, r.level)
        }
    }

    /** E: a plain loan advert is a loan message ("loans" plural), but no warning sign and no score change. */
    @Test
    fun findingE_pluralLoanAdvertIsLoanRelatedWithoutRaising() {
        val adverts = listOf(
            "Personal loans available up to ₹2 lakh. Apply today to check your eligibility.",
            "Home loans at attractive rates. Visit any branch to know more.",
            "Loans for salaried customers up to Rs 5,00,000. Check your eligibility in the app.",
            "Two-wheeler loans now available. Ask at the branch.",
        )
        for (t in adverts) {
            val r = LinkAnalyzer.analyze(t)
            assertTrue("$t not loan related", r.loanRelated)
            assertEquals(t, RiskLevel.LOW, r.level)
            assertFalse(t, r.findings.any { it.code == "ADVANCE_FEE" })
            assertEquals(t, Verdict.NO_OBVIOUS_SIGNS, ResultSummary.verdict(r, ResultView.NORMAL))
        }
        // The reported advert: same score as before the fix (no finding is added by recognising "loans").
        assertEquals(0, LinkAnalyzer.analyze(adverts[0]).score)
    }

    /**
     * Parity: typed text and picture text that differ only by what the recognizer dropped or added (rupee sign,
     * trailing spaces, line breaks) go through the same analyser and give the same finding codes.
     */
    @Test
    fun typedAndPictureTextGiveTheSameFindings() {
        val pairs = listOf(
            "Pay ₹800 before receiving the loan." to "Pay 800 before\nreceiving the loan.  ",
            "Your 45000 loan is ready. Deposit ₹650 before the amount is released." to
                "Your 45000 loan is ready. Deposit 650 before\nthe amount is released.",
            "The approved credit amount will be transferred after you pay the activation charge of ₹450." to
                "The approved credit amount will be transferred after\nyou pay the activation charge of 450.",
        )
        for ((typed, picture) in pairs) {
            val a = LinkAnalyzer.analyze(typed).findings.map { it.code }.toSet()
            val b = LinkAnalyzer.analyze(OcrText.forAnalysis(picture)).findings.map { it.code }.toSet()
            assertEquals(typed, a, b)
            assertTrue(typed, "ADVANCE_FEE" in a)
        }
    }
}
