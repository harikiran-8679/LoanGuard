package com.yukthi.loanguard

import com.yukthi.loanguard.core.ChatCapture
import com.yukthi.loanguard.core.IncomingMessage
import com.yukthi.loanguard.core.LinkAnalyzer
import com.yukthi.loanguard.core.ResultSummary
import com.yukthi.loanguard.core.ResultView
import com.yukthi.loanguard.core.RiskLevel
import com.yukthi.loanguard.core.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Day 10 counterexamples: benign text that must NOT gain ADVANCE_FEE and whose level must stay LOW. Team-written,
 * written after seeing the Day 10 failures; regression checks, NOT independent evaluation data.
 * The five "vivo benign" inputs are equivalents written from the team lead's descriptions, except the two quoted
 * exactly in DAY10_PROMPT.md (the advance-fee advice and the e-mail-in-query link).
 */
class Day10CounterexamplesTest {
    private fun fee(t: String) = LinkAnalyzer.analyze(t).findings.any { it.code == "ADVANCE_FEE" }

    private val vivoBenign = listOf(
        "Please keep your Aadhaar and PAN documents ready for verification.",
        "Your pending repayment of ₹3,000 is due by tomorrow.",
        "Your monthly EMI of ₹2,450 is due on 25 December.",
        "Never pay an advance fee to receive a loan. Do not share your OTP with anyone.",
        "https://example.com?email=test@example.com",
    )

    private val deducted = listOf(
        "Processing fee will be deducted from the loan amount.",
        "Charges will be adjusted in the final amount.",
        "The processing fee of ₹500 is deducted at disbursement from your loan.",
        "Insurance charge will be taken from the loan amount before it is credited.",
    )

    private val negations = listOf(
        "We never ask for any fee before disbursal.",
        "Do not pay anyone to get a loan.",
        "No advance payment is required before the loan amount is credited.",
        "We will never ask you to pay before the amount is released.",
        "Never send money before the loan is credited to you.",
    )

    private val adverts = listOf(
        "Personal loans available up to ₹2 lakh. Apply today to check your eligibility.",
        "Personal loan up to ₹2 lakh. Apply today to check your eligibility.",
        "Loans up to Rs 5,00,000 for salaried customers. Check eligibility in the app.",
    )

    private val household = listOf(
        "Deposit 5000 in my account for the electricity bill",
        "Pay 800 for the cab",
        "Please pay the school fee before 5 July",
        "Your FD deposit matured",
        "Your credit card statement is due",
        "₹2,000 credited to your account.",
        "Pay the rent of 12000 before the 5th, then the amount is transferred to the owner.",
        "I will pay 500 before the money is transferred to your sister.",
        "Send 300 after you receive the parcel.",
    )

    private val notMoney = listOf(
        "Pay in 3 days to keep your loan account regular.",
        "Your loan EMI is due in 5 days.",
        "Pay 2 days before your loan EMI date.",
        "Pay 25th December before the loan account is closed.",
        "Pay attention: call 1800 123 4567 before applying for a loan.",
        "Your loan OTP is 482913. Do not share it before the amount is credited.",
        "Pay 10:30 am slot before receiving the loan documents.",
    )

    private val urls = listOf(
        "https://example.com?email=test@example.com",
        "https://example.com/#contact@team",
        "https://shop.example.com/search?q=a@b",
        "https://",
        "http:/broken",
    )

    /** After-payment wording that is not about getting a loan paid out. */
    private val afterNotFee = listOf(
        "The loan amount will be credited after you pay nothing; there is no fee.",
        "After you pay the EMI, the receipt will be sent to your email.",
        "You can pay after receiving the loan.",
        "Your refund will be credited after you pay the electricity bill.",
    )

    @Test
    fun noBenignTextGainsTheFee() {
        val all = vivoBenign + deducted + negations + adverts + household + notMoney + urls + afterNotFee
        val flagged = all.filter { fee(it) }
        assertTrue("flagged: $flagged", flagged.isEmpty())
        val raised = all.filter { LinkAnalyzer.analyze(it).level != RiskLevel.LOW }
        assertTrue("raised: $raised", raised.isEmpty())
    }

    @Test
    fun emailInQueryStaysAtZero() {
        val r = LinkAnalyzer.analyze("https://example.com?email=test@example.com")
        assertEquals(0, r.score)
        assertTrue(r.findings.none { it.code == "USERINFO_LINK" })
        assertEquals(Verdict.NO_OBVIOUS_SIGNS, ResultSummary.verdict(r, ResultView.NORMAL))
    }

    @Test
    fun atSignInQueryOrFragmentIsNotUserinfo() {
        for (u in urls.take(3)) assertTrue(u, LinkAnalyzer.analyze(u).findings.none { it.code == "USERINFO_LINK" })
    }

    // Threat Shield equivalents. The exact four threats and five harmless messages used on the vivo are not recorded
    // in the repository, so these are EQUIVALENTS (DemoLoan's three threats plus a short one, and five harmless
    // messages), NOT an exact replay of the physical-device messages.
    private val threats = listOf(
        "DEMO: Pay now or we will call all your contacts and file a police case.",
        "DEMO: पैसे नहीं दिए तो पुलिस केस करेंगे और आपके रिश्तेदारों को बताएंगे।",
        "DEMO: డబ్బు కట్టకపోతే మీ ఫోటోలు వైరల్ చేస్తాం. మీ బంధువులకు చెప్తాం.",
        "ఈరోజు అప్పు తీర్చకపోతే నీ వ్యక్తిగత ఫోటోలను మీ బంధువులకు పంపిస్తాం.",
    )
    private val harmless = listOf(
        "DEMO: Your parcel will arrive this evening.",
        "Happy birthday! Send me the photos from the party.",
        "Meeting moved to 4 pm tomorrow.",
        "పెళ్లి ఫోటోలు మీ బంధువులకు పంపిస్తాం.",
        "कल शाम को खाना साथ खाएंगे।",
    )

    private val time = ZonedDateTime.of(2026, 12, 20, 14, 15, 0, 0, ZoneId.of("Asia/Kolkata")).toInstant().toEpochMilli()
    private fun stored(text: String) = ChatCapture.threats(listOf(IncomingMessage("Friend", text, time)), time).size

    @Test
    fun threatShieldEquivalentsUnchanged() {
        assertEquals(listOf(1, 1, 1, 1), threats.map { stored(it) })
        assertEquals(listOf(0, 0, 0, 0, 0), harmless.map { stored(it) })
    }
}
