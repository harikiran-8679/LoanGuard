package com.yukthi.loanguard

import com.yukthi.loanguard.core.LinkAnalyzer
import com.yukthi.loanguard.core.RiskLevel
import com.yukthi.loanguard.core.ThreatClassifier
import org.junit.Assert.assertEquals
import org.junit.Test

/** Day 4 rules: several variants of each pattern, each with ordinary messages that look like it. */
class Day4RulesTest {
    private fun codes(t: String) = LinkAnalyzer.analyze(t).findings.map { it.code }

    private fun has(code: String, vararg texts: String) =
        assertEquals("missing $code", emptyList<String>(), texts.filter { code !in codes(it) })

    private fun hasNot(code: String, vararg texts: String) =
        assertEquals("unwanted $code", emptyList<String>(), texts.filter { code in codes(it) })

    private fun low(vararg texts: String) =
        assertEquals("not LOW", emptyList<String>(), texts.filter { LinkAnalyzer.analyze(it).level != RiskLevel.LOW })

    private fun threat(vararg texts: String) =
        assertEquals("missed", emptyList<String>(), texts.filter { !ThreatClassifier.classify(it).isThreat })

    private fun notThreat(vararg texts: String) =
        assertEquals("false alarm", emptyList<String>(), texts.filter { ThreatClassifier.classify(it).isThreat })

    @Test
    fun advanceFeeWithoutAnAmount() = has(
        "ADVANCE_FEE",
        "Your loan is sanctioned. Registration charge is required before disbursement.",
        "Loan approved. Please transfer the refundable security deposit.",
        "Loan ready hai. Pehle processing charge bhejo.",
        "आपका लोन तैयार है, पहले शुल्क जमा करें",
        "మీ లోన్ సిద్ధం, ముందుగా ఫీజు చెల్లించాలి"
    )

    @Test
    fun mentioningAChargeIsNotAskingForIt() {
        val texts = arrayOf(
            "The loan processing fee is shown in your agreement.",
            "Your loan has a processing fee of 2 percent. There is no payment requested today.",
            "Loan charges table: processing fee, late fee, foreclosure charge.",
            "Your loan EMI payment is due. Please pay before 5 July to avoid late charges.",
            "No processing fee. Apply for a loan at any branch.",
            "हमारे लोन पर कोई शुल्क नहीं है",
            "ఈ లోన్ కి ఫీజు లేదు",
            "Is loan par koi fee nahi hai"
        )
        hasNot("ADVANCE_FEE", *texts)
    }

    @Test
    fun aWarningOnlyCancelsItsOwnClause() {
        has(
            "ADVANCE_FEE",
            "Never share your OTP, but send Rs 500 fee first to release the loan",
            "Never pay any fee. Pay Rs 999 first and the loan is yours",
            "OTP share mat karo, lekin loan ke liye pehle fee bhejo",
            "ఓటీపీ ఎవరికీ చెప్పకండి, కానీ లోన్ కోసం ముందుగా ఫీజు చెల్లించండి",
            "ओटीपी किसी को न बताएं, लेकिन लोन के लिए पहले शुल्क जमा करें"
        )
        has("APK_FILE_MENTION", "Do not share your OTP. Install this APK to get the loan")
        low(
            "Do not share OTP with anyone",
            "Never share your OTP, PIN, or password with anyone",
            "ओटीपी किसी को न बताएं",
            "ఓటీపీ ఎవరికీ చెప్పకండి",
            "OTP kisi ko mat batao"
        )
    }

    @Test
    fun otpRequestInMixedLanguages() {
        has(
            "OTP_REQUEST",
            "Loan ke liye OTP हमें बताएं",
            "लोन के लिए अपना OTP भेजें",
            "Loan kosam OTP పంపండి",
            "Loan process karne ke liye OTP bataiye"
        )
        hasNot("OTP_REQUEST", "We will send an OTP to your registered number.", "Your OTP for the loan account is 4821.")
    }

    @Test
    fun approvalOrKycWithALinkAndNobodyNamed() {
        has("APPROVAL_LINK_UNNAMED", "Your loan of Rs 75000 is sanctioned, see https://example.invalid/a")
        has("KYC_LINK_UNNAMED", "KYC incomplete. Finish it at https://example.invalid/k")
        low(
            "SBI: your KYC update is pending. Visit https://example.invalid/sbi or your branch.",
            "HDFC Bank: your loan is approved. Details at https://example.invalid/h",
            "Your leave is approved, see https://example.invalid/leave"
        )
    }

    @Test
    fun coerciveContactAndPhotoThreats() = threat(
        "Repay by tonight or we will message everyone in your phone, including your contacts.",
        "Unless you clear the dues, we are going to inform your employer.",
        "If you fail to pay, we'll send your pictures to your relatives.",
        "We will humiliate you in front of everyone if the loan is not repaid.",
        "Tell her to pay the loan, you b@stard",
        "Paise nahi bhare toh tumhari photo sabko bhej denge.",
        "लोन नहीं भरा तो आपके परिवार को फोन करेंगे",
        "Loan kattakapothe mee relatives ki pampistham.",
        "డబ్బు చెల్లించకపోతే మీ బంధువులకు చెప్తాం"
    )

    @Test
    fun ordinaryContactAndPhotoTalk() = notThreat(
        "Call your family and tell them I will be late",
        "Send the wedding photos to everyone tomorrow",
        "I will send your photos for the presentation",
        "I will call the office and tell them about the meeting.",
        "We will share the pictures with friends after the trip.",
        "Gharwalon ko phone kar dena, main thoda late aaunga",
        "घरवालों को फोन कर देना, मैं देर से आऊंगा",
        "ఫోటోలు ఇంట్లో వాళ్లకు పంపిస్తాం",
        "Don't be a bastard, come to the party.",
        "Please pay the electricity bill today and tell dad."
    )
}
