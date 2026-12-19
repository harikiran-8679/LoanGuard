package com.yukthi.loanguard

import com.yukthi.loanguard.core.LinkAnalyzer
import com.yukthi.loanguard.core.RiskLevel
import org.junit.Assert.assertEquals
import org.junit.Test

/** A warning or a reassurance may only cancel what is inside its own clause. All messages are made up. */
class Day5WarningTest {
    private fun analyze(t: String) = LinkAnalyzer.analyze(t)
    private fun codes(t: String) = analyze(t).findings.map { it.code }

    private fun has(code: String, vararg texts: String) =
        assertEquals("missing $code", emptyList<String>(), texts.filter { code !in codes(it) })

    @Test
    fun warningBeforeAFeeDemandDoesNotHideIt() = has(
        "ADVANCE_FEE",
        "We never ask for OTP. Send Rs 999 fee first to release your loan.",
        "We never ask for OTP, send Rs 999 fee first to release your loan.",
        "हम कभी ओटीपी नहीं मांगते। लोन जारी करने के लिए पहले ₹999 शुल्क भेजें।",
        "మేము ఎప్పుడూ OTP అడగము. మీ లోన్ విడుదల కోసం ముందుగా ₹999 ఫీజు చెల్లించండి.",
        "Hum kabhi OTP nahi maangte. Loan release ke liye pehle Rs 999 fee bhejo.",
        "Memu OTP adagamu. Loan kosam mundu Rs 999 fee kattandi."
    )

    @Test
    fun safetyClaimsDoNotHideAFeeDemand() {
        val texts = arrayOf(
            "This is a safe and RBI-regulated offer, no hidden charges, but pay Rs 500 registration first.",
            "यह सुरक्षित और RBI-regulated लोन ऑफर है, कोई छिपा शुल्क नहीं, लेकिन पहले ₹500 रजिस्ट्रेशन फीस भेजें।",
            "ఇది సురక్షితమైన RBI-regulated లోన్ ఆఫర్, దాచిన ఛార్జీలు లేవు, కానీ ముందుగా ₹500 రిజిస్ట్రేషన్ ఫీజు చెల్లించండి.",
            "Yeh safe aur RBI-regulated loan offer hai, koi hidden charge nahi, lekin pehle Rs 500 registration fee bhejo."
        )
        has("ADVANCE_FEE", *texts)
        has("RBI_REGULATED_CLAIM", *texts)
    }

    @Test
    fun anRbiClaimAloneAsksForNothing() {
        val texts = listOf(
            "We are an RBI registered NBFC. No registration fee is charged.",
            "Our bank is regulated by RBI. Visit your nearest branch."
        )
        has("RBI_REGULATED_CLAIM", *texts.toTypedArray())
        assertEquals(emptyList<String>(), texts.filter { "ADVANCE_FEE" in codes(it) || analyze(it).score >= 20 })
    }

    @Test
    fun warningAboutFakeAppsKeepsTheApkFinding() {
        val link = "http://x.example.invalid/a.apk"
        has(
            "APK_LINK",
            "Beware of fake loan apps. Install our APK from $link",
            "फर्जी लोन ऐप से सावधान। हमारा APK यहाँ से इंस्टॉल करें $link",
            "నకిలీ లోన్ యాప్‌ల పట్ల జాగ్రత్త. మా APK ఇక్కడ ఇన్‌స్టాల్ చేయండి $link",
            "Fake loan app se savdhan. Humara APK yahan se install karo $link"
        )
        has(
            "APK_FILE_MENTION",
            "Beware of fake loan apps. Install our APK to get your loan.",
            "फर्जी लोन ऐप से सावधान। हमारा APK इंस्टॉल करें।",
            "నకిలీ లోన్ యాప్‌ల పట్ల జాగ్రత్త. మా APK ఇన్‌స్టాల్ చేయండి.",
            "Fake loan app se savdhan. Humara APK install karo."
        )
    }

    @Test
    fun warningsAndScamNewsAloneAreNotScams() {
        val texts = listOf(
            "Never share OTP with anyone",
            "Banks never ask for your PIN",
            "News: police arrested a gang running fake loan apps that demanded advance fees.",
            "ओटीपी किसी को न बताएं",
            "बैंक कभी आपका पिन नहीं मांगता",
            "खबर: पुलिस ने फर्जी लोन ऐप गिरोह को पकड़ा जो पहले फीस मांगता था।",
            "OTP ఎవరికీ చెప్పకండి",
            "బ్యాంకు ఎప్పుడూ మీ PIN అడగదు",
            "వార్త: ముందుగా ఫీజు అడిగే నకిలీ లోన్ యాప్ ముఠాను పోలీసులు పట్టుకున్నారు.",
            "OTP kisi ko mat batao",
            "Bank kabhi aapka PIN nahi maangta",
            "News: fake loan app wale pehle fee maangte the, police ne pakda."
        )
        assertEquals(emptyList<String>(), texts.filter { analyze(it).level != RiskLevel.LOW })
        val demands = setOf("ADVANCE_FEE", "OTP_REQUEST", "CONTACT_ACCESS", "APK_FILE_MENTION", "APK_LINK")
        assertEquals(emptyList<String>(), texts.filter { t -> codes(t).any { it in demands } })
    }

    @Test
    fun reassuranceNeverLowersAScore() {
        val scams = listOf(
            "Pay Rs 999 processing fee first to get your loan",
            "Instant loan, no documents. Download http://x.example.invalid/a.apk",
            "Share your OTP to release the loan",
            "लोन के लिए पहले ₹499 शुल्क जमा करें",
            "లోన్ కోసం ముందుగా ₹499 ఫీజు చెల్లించండి",
            "Loan chahiye toh pehle Rs 499 bhejo"
        )
        val reassurance = listOf(
            "100% safe", "trusted", "guaranteed", "100% safe, trusted and guaranteed",
            "पूरी तरह सुरक्षित", "పూర్తిగా సురక్షితం", "bilkul safe aur trusted"
        )
        val lowered = ArrayList<String>()
        for (scam in scams) {
            val before = analyze(scam).score
            for (word in reassurance) {
                for (text in listOf("$word. $scam", "$scam. $word", "$word, $scam", "$scam, $word", "$word $scam", "$scam $word")) {
                    if (analyze(text).score < before) lowered.add(text)
                }
            }
        }
        assertEquals(emptyList<String>(), lowered)
    }
}
