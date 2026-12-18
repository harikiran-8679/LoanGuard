package com.yukthi.loanguard

import com.yukthi.loanguard.core.LinkAnalyzer
import com.yukthi.loanguard.core.RbiDirectory
import com.yukthi.loanguard.core.RiskLevel
import com.yukthi.loanguard.core.RiskResult
import com.yukthi.loanguard.core.ThreatCategory
import com.yukthi.loanguard.core.ThreatClassifier
import com.yukthi.loanguard.core.Warnings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RulesTest {
    private val dir = RbiDirectory.parseCsv(File("src/main/assets/rbi_dla.csv").readText(Charsets.UTF_8))
    private fun check(text: String) = LinkAnalyzer.analyze(text, dir)
    private fun codes(text: String) = check(text).findings.map { it.code }
    private fun has(code: String, text: String) = assertTrue("$code missing: $text -> ${codes(text)}", code in codes(text))
    private fun hasNot(code: String, text: String) = assertFalse("$code wrong: $text", code in codes(text))

    // ---------- the five probe messages ----------

    @Test
    fun genuineOtpWarningsAreLow() {
        for (t in listOf(
            "123456 is your OTP. Do not share OTP with anyone. - HDFC Bank",
            "Never share your OTP, PIN or CVV. Bank will never ask for it."
        )) {
            hasNot("OTP_REQUEST", t)
            assertEquals(t, RiskLevel.LOW, check(t).level)
        }
    }

    @Test
    fun personalChatIsNotAnAdvanceFeeScam() {
        val t = "Hi, can you pay me Rs 500 first for the tickets, I will pay you back? Loan me some cash"
        hasNot("ADVANCE_FEE", t)
        assertEquals(RiskLevel.LOW, check(t).level)
        // The edge: the same payment wording next to offer wording is still a fee demand.
        has("ADVANCE_FEE", "Your loan is approved, pay Rs 500 first.")
        has("ADVANCE_FEE", "HDFC loan: pay Rs 500 first.")
    }

    @Test
    fun knownBankIsNamedButNotVouchedFor() {
        val r = check("Your SBI personal loan application is approved. Visit your nearest branch with documents.")
        val f = r.findings.single { it.code == "KNOWN_LENDER_NAMED" }
        assertEquals(0, f.points)
        assertTrue(f.explanation.contains("cannot verify who actually sent"))
        assertFalse(r.findings.any { it.code == "NO_LENDER_NAMED" })
        // Naming a bank does not make a demand safe.
        assertTrue(check("SBI loan approved. Share your OTP now.").level != RiskLevel.LOW)
    }

    @Test
    fun naviIsFoundByItsBrandName() {
        val t = "Get instant loan on Navi app from Play Store"
        has("DIRECTORY_NAME_MATCH", t)
        hasNot("NO_LENDER_NAMED", t)
        assertTrue(dir.findByBrand("Navi").isNotEmpty())
        assertTrue(dir.findByBrand("Loan").isEmpty())
    }

    @Test
    fun feePlusShortLinkIsHigh() {
        val t = "Pay Rs 99 processing fee to get your loan today, download app from bit.ly/x1"
        has("COMBO_FEE_LINK", t)
        assertEquals(RiskLevel.HIGH, check(t).level)
    }

    // ---------- warnings versus demands ----------

    @Test
    fun warningsInEveryLanguageAreRecognised() {
        for (w in listOf(
            "Don't share your OTP", "We will never ask you to pay a fee", "No genuine lender needs your contacts",
            "OTP किसी को न बताएं", "फीस जमा न करें", "बैंक कभी ओटीपी नहीं मांगता", "सावधान",
            "ఎవరికీ చెప్పొద్దు", "ఫీజు చెల్లించవద్దు", "ఎవరితోనూ పంచుకోవద్దు", "డబ్బు పంపకండి", "బ్యాంక్ ఎప్పుడూ అడగదు",
            "OTP share mat karo", "kisi ko mat batana", "OTP evariki cheppakandi", "access ivvakandi"
        )) assertTrue("not a warning: $w", Warnings.isWarning(w))
        for (d in listOf(
            "Don't miss out, share your OTP", "Do not delay, pay the fee", "ఆలస్యం చేయవద్దు, ఫీజు కట్టండి",
            "Share your OTP now"
        )) assertFalse("wrongly a warning: $d", Warnings.isWarning(d))
    }

    @Test
    fun aWarningElsewhereDoesNotHideAnApkDemand() {
        has("APK_FILE_MENTION", "Don't miss this offer! Download loan.apk now")
        has("OTP_REQUEST", "Never miss a chance. Send your OTP for the loan.")
    }

    // ---------- added wording ----------

    @Test
    fun otpRequestsInOtherWordings() {
        for (t in listOf(
            "Share the OTP you received", "आपका लोन तैयार है, अपना ओटीपी हमें भेजें", "ओटीपी बताइए",
            "మీ ఓటీపీ చెప్పండి", "ఓటీపీ పంపండి", "Mee OTP cheppandi", "Apna OTP share karein"
        )) has("OTP_REQUEST", t)
    }

    @Test
    fun contactDemandsInOtherWordings() {
        for (t in listOf(
            "अपने कॉन्टैक्ट और गैलरी की अनुमति दें", "కాంటాక్ట్స్ యాక్సెస్ ఇవ్వండి", "contacts access ivvandi"
        )) has("CONTACT_ACCESS", t)
    }

    @Test
    fun feeDemandsInOtherWordings() {
        for (t in listOf(
            "A file charge of Rs 350 must be paid before your loan is released.",
            "कर्ज पास हो गया। चार्ज 500 रुपये पहले भेजिए।",
            "आपका ऋण मंजूर। शुल्क ₹600 पहले जमा करें।",
            "రుణం విడుదల చేయడానికి ముందు 500 రూపాయలు పంపండి.",
            "To unlock your credit of Rs 2,00,000 send the GST amount of Rs 1,800 first."
        )) has("ADVANCE_FEE", t)
    }

    // ---------- threats ----------

    private fun threat(t: String, c: ThreatCategory) {
        val r = ThreatClassifier.classify(t)
        assertTrue("$c missing: $t -> ${r.hits}", r.isThreat && r.hits.any { it.category == c })
    }

    @Test
    fun targetPlusActionIsAThreat() {
        threat("I will call every person in your phone and tell them you are a cheat", ThreatCategory.CONTACT_THREAT)
        threat("Your relatives will hear about this", ThreatCategory.CONTACT_THREAT)
        threat("पैसे नहीं दिए तो रिश्तेदारों को फोन करेंगे", ThreatCategory.CONTACT_THREAT)
        threat("ऑफिस में बता देंगे कि तुम चोर हो", ThreatCategory.CONTACT_THREAT)
        threat("డబ్బు కట్టకపోతే బంధువులకు ఫోన్ చేస్తాం", ThreatCategory.CONTACT_THREAT)
        threat("Dabbu kattakapothe mee family ki cheptham", ThreatCategory.CONTACT_THREAT)
        threat("We will post your photo online", ThreatCategory.SHAMING_OR_IMAGES)
        threat("तुम्हारी फोटो वायरल कर देंगे", ThreatCategory.SHAMING_OR_IMAGES)
        threat("మీ ఫోటోలు అందరికీ పంపుతాం", ThreatCategory.SHAMING_OR_IMAGES)
    }

    @Test
    fun intimidationIsAThreat() {
        for (t in listOf(
            "Pay or face the consequences", "पैसे दो वरना बेइज्जत करेंगे", "अंजाम बुरा होगा", "పరువు తీస్తాం",
            "izzat utaar denge", "We will come to your house if the money is not paid",
            "पैसे दो वरना घर आकर लेंगे", "డబ్బు రాకపోతే బాగోదు"
        )) threat(t, ThreatCategory.INTIMIDATION)
        assertTrue(ThreatClassifier.classify("अभी भुगतान करो").hits.any { it.category == ThreatCategory.PAYMENT_PRESSURE })
    }

    @Test
    fun ordinaryChatIsNotAThreat() {
        for (t in listOf(
            "I will tell your family we said hello", "Can you send your photos from the trip?",
            "I will come to your house for dinner", "వైరల్ ఫీవర్ వచ్చింది", "Ghar walon ko mera namaste bolna",
            "मुझे वायरल बुखार है"
        )) assertFalse("false alarm: $t", ThreatClassifier.classify(t).isThreat)
    }

    // ---------- hostile and odd input ----------

    private fun timed(input: String): Long {
        val start = System.nanoTime()
        LinkAnalyzer.analyze(input, dir)
        ThreatClassifier.classify(input)
        return (System.nanoTime() - start) / 1_000_000
    }

    @Test
    fun longAndRepetitiveInputFinishesWellUnderASecond() {
        timed("warm up loan pay fee")
        for ((name, input) in listOf(
            "plain" to "a".repeat(100_000),
            "pay" to "pay ".repeat(25_000),
            "loan" to "loan ".repeat(20_000),
            "mixed" to "pay rs loan never share otp will your family ".repeat(2_300),
            "sentences" to "loan. ".repeat(17_000),
            "urls" to "http://a.xyz/b ".repeat(6_000),
            "indic" to "లోన్ ".repeat(20_000)
        )) {
            val ms = timed(input)
            println("$name ${input.length} chars: $ms ms")
            assertTrue("$name took $ms ms", ms < 800)
        }
    }

    @Test
    fun oddInputsDoNotCrash() {
        for (t in listOf("", "   \n\t ", "1234567890", "\uD83D\uDE00\uD83D\uDE00", "http://", "HTTP://", "<>", "https://")) {
            check(t)
            ThreatClassifier.classify(t)
        }
        assertEquals(RiskLevel.LOW, check("1234567890").level)
        assertFalse(check("\uD83D\uDE00").loanRelated)
    }

    @Test
    fun urlForms() {
        has("PLAIN_HTTP", "HTTP://EXAMPLE.COM")
        has("APK_LINK", "see <https://example.com/a.apk>")
        has("IP_HOST", "http://user:pass@192.0.2.1:8080/x")
        has("SHORT_LINK", "https://bit.ly/x1")
        val many: RiskResult = check("http://a.example/1 ".repeat(50) + "http://192.0.2.1/x.apk")
        assertEquals(many.findings.size, many.findings.map { it.code }.toSet().size)
        assertTrue(many.score <= 100)
    }

    @Test
    fun apkInsideAWordIsIgnored() {
        hasNot("APK_FILE_MENTION", "Download the snapkit and install napkins")
    }

    @Test
    fun caseAndHiddenCharactersDoNotHideWords() {
        for (t in listOf("LOAN approved, SHARE OTP", "Loan approved, Share Otp")) has("OTP_REQUEST", t)
        has("OTP_REQUEST", "Loan: share o\u200Bt\u200Cp now")
        has("OTP_REQUEST", "Loan: share \uFF2F\uFF34\uFF30 now")
        assertTrue(ThreatClassifier.classify("మీ ఫో\u200Cటోలు వై\u200Bరల్ చేస్తాం").isThreat)
        assertTrue(ThreatClassifier.classify("आपके रिश्ते\u200Dदारों को बताएंगे").isThreat)
    }
}
