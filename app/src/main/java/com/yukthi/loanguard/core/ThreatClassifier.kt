package com.yukthi.loanguard.core

import java.time.Instant
import java.time.ZoneId

enum class ThreatCategory { CONTACT_THREAT, SHAMING_OR_IMAGES, LEGAL_INTIMIDATION, PAYMENT_PRESSURE }

data class ThreatHit(val category: ThreatCategory, val phrase: String)

data class ThreatResult(
    val score: Int,
    val hits: List<ThreatHit>,
    val isThreat: Boolean,
    /** true if sent before 8:00 or from 19:00 (local); null when no timestamp was given. */
    val outsideRecoveryHours: Boolean?
)

/**
 * Rule-based baseline for recovery-agent threats. It is deliberately simple and explainable:
 * every hit shows the matched phrase. An on-device ML model can be layered on top later.
 */
object ThreatClassifier {
    private val IST: ZoneId = ZoneId.of("Asia/Kolkata")

    private class Cat(val category: ThreatCategory, val weight: Int, val phrases: List<String>)

    private val lexicon = listOf(
        Cat(ThreatCategory.CONTACT_THREAT, 40, listOf(
            "send to your contacts", "send this to your contacts", "message all your contacts",
            "call all your contacts", "all your contacts", "inform your family", "tell your family",
            "tell your relatives", "inform your office", "tell your office", "share with your contacts",
            "we will call your", "we will message your", "we will inform your", "your contacts will know",
            "contacts ko", "sabko bhej", "ghar walon ko", "rishtedaron ko", "family ko bata", "office me bata",
            "आपके कॉन्टैक्ट", "आपके रिश्तेदारों", "परिवार को बता", "घरवालों को",
            "మీ కాంటాక్ట్స్", "మీ బంధువులకు", "మీ ఫ్యామిలీకి", "మీ ఇంట్లో వాళ్లకు")),
        Cat(ThreatCategory.SHAMING_OR_IMAGES, 40, listOf(
            "make your photos viral", "photos viral", "viral kar", "morphed", "your photos", "your photo",
            "nude", "obscene", "defame", "defamation", "public shaming", "post on social media",
            "put on social media", "वायरल", "मॉर्फ", "आपकी फोटो", "ఫోటోలు వైరల్", "మీ ఫోటోలు", "వైరల్")),
        Cat(ThreatCategory.LEGAL_INTIMIDATION, 25, listOf(
            "police case", "police complaint", "fir", "legal action", "court notice", "arrest", "warrant",
            "jail", "legal notice", "fraud case", "पुलिस केस", "गिरफ्तार", "कानूनी कार्रवाई", "जेल",
            "పోలీస్ కేసు", "అరెస్ట్", "జైలు")),
        Cat(ThreatCategory.PAYMENT_PRESSURE, 15, listOf(
            "pay immediately", "pay now", "pay today", "last warning", "final warning", "final notice",
            "within 1 hour", "within 2 hours", "within 24 hours", "repay now", "jaldi pay", "abhi pay",
            "turant pay", "तुरंत भुगतान", "आखिरी चेतावनी", "వెంటనే చెల్లించ", "చివరి హెచ్చరిక"))
    )

    fun classify(text: String, timestampMillis: Long? = null, zone: ZoneId = IST): ThreatResult {
        val nt = TextNorm.normalize(text)
        val hits = ArrayList<ThreatHit>()
        var score = 0
        for (c in lexicon) {
            val p = c.phrases.firstOrNull { TextNorm.containsPhrase(nt, it) }
            if (p != null) {
                hits.add(ThreatHit(c.category, p))
                score += c.weight
            }
        }
        val outside = timestampMillis?.let {
            val h = Instant.ofEpochMilli(it).atZone(zone).hour
            h < 8 || h >= 19
        }
        return ThreatResult(score.coerceAtMost(100), hits, score >= 40 || hits.size >= 2, outside)
    }
}
