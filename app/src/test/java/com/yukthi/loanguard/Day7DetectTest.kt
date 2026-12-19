package com.yukthi.loanguard

import com.yukthi.loanguard.core.LinkAnalyzer
import com.yukthi.loanguard.core.RiskLevel
import com.yukthi.loanguard.core.ThreatClassifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** O3: the new general rules, and what they must not catch. Synthetic examples. */
class Day7DetectTest {
    private fun codes(t: String) = LinkAnalyzer.analyze(t).findings.map { it.code }

    @Test
    fun urlChecklist() {
        assertTrue("ODD_TLD" in codes("Apply at quickloan.top/form today"))
        assertTrue("LOOKALIKE_HOST" in codes("Verify at hdfc-kyc-update.com now"))
        assertTrue("PUNYCODE_HOST" in codes("Login at https://xn--sbi-xyz.com/kyc"))
        assertTrue("USERINFO_LINK" in codes("Open http://www.sbi.co.in@203.0.113.7/login"))
        // Not links, or not look-alikes.
        assertTrue(codes("Your loan.Click here for details from the bank").none { it == "ODD_TLD" })
        assertTrue(codes("Mail me at friend@example.top about the trip").isEmpty())
        assertFalse("LOOKALIKE_HOST" in codes("Visit onlinesbi.sbi or sbi.co.in for your account"))
        assertFalse("LOOKALIKE_HOST" in codes("See hdfcbank.com/loans for rates"))
        assertEquals(RiskLevel.LOW, LinkAnalyzer.analyze("Report fraud at cybercrime.gov.in or call 1930").level)
    }

    @Test
    fun remoteAccessAndPin() {
        assertTrue("REMOTE_ACCESS" in codes("Please download TeamViewer QuickSupport to finish your loan form"))
        assertTrue("REMOTE_ACCESS" in codes("Share your screen with our agent to get the loan"))
        assertFalse("REMOTE_ACCESS" in codes("I use TeamViewer at work every day"))
        assertTrue("PIN_REQUEST" in codes("Send your UPI PIN to receive the cashback"))
        assertTrue("PIN_REQUEST" in codes("Enter your UPI PIN to receive Rs 5000"))
        assertTrue("PIN_REQUEST" in codes("Apna UPI PIN batao, loan abhi credit hoga"))
        assertFalse("PIN_REQUEST" in codes("Never share your UPI PIN with anyone. Bank staff will never ask for it."))
        assertFalse("PIN_REQUEST" in codes("Can you send me the wifi password?"))
    }

    @Test
    fun romanisedTeluguFeeThenMoney() {
        assertTrue("ADVANCE_FEE" in codes("Loan approve ayindi. 999 rupees fee pampandi, amount ventane vastundi."))
        // A friend saying money will come, with no fee demanded.
        assertFalse("ADVANCE_FEE" in codes("Salary repu vastundi, loan EMI tarvata kadatha."))
    }

    @Test
    fun newThreatWordings() {
        assertTrue(ThreatClassifier.classify("Pay the dues or you will die.").isThreat)
        assertTrue(ThreatClassifier.classify("We know where you live. Pay the loan today.").isThreat)
        assertTrue(ThreatClassifier.classify("Your colleagues will get a message that you are a fraud.").isThreat)
        assertTrue(ThreatClassifier.classify("पैसे भेजो वरना तुम्हारी फोटो इंटरनेट पर डाल देंगे।").isThreat)
        // Without money talk these are not loan threats.
        assertFalse(ThreatClassifier.classify("I will kill you if you eat my cake, haha").isThreat)
        assertFalse(ThreatClassifier.classify("We know where you live now, see you at dinner!").isThreat)
        assertFalse(ThreatClassifier.classify("I'll upload the photos from the trip tonight.").isThreat)
    }
}
