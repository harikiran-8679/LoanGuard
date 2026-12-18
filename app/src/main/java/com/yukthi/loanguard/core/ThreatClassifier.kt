package com.yukthi.loanguard.core

import java.time.Instant
import java.time.ZoneId

enum class ThreatCategory { CONTACT_THREAT, SHAMING_OR_IMAGES, LEGAL_INTIMIDATION, PAYMENT_PRESSURE, INTIMIDATION }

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
            "call all your contacts", "all your contacts", "inform your family", 
            "tell your relatives", "inform your office", "share with your contacts",
            "we will call your", "we will message your", "we will inform your", "your contacts will know",
            "contacts ko", "sabko bhej", "rishtedaron ko", "family ko bata", "office me bata",
            "आपके कॉन्टैक्ट", "आपके रिश्तेदारों", "परिवार को बता", "घरवालों को",
            "మీ కాంటాక్ట్స్", "మీ బంధువులకు", "మీ ఫ్యామిలీకి", "మీ ఇంట్లో వాళ్లకు")),
        Cat(ThreatCategory.SHAMING_OR_IMAGES, 40, listOf(
            "make your photos viral", "photos viral", "viral kar", "morphed", 
            "nude", "obscene", "defame", "defamation", "public shaming", "post on social media",
            "put on social media", "मॉर्फ", "आपकी फोटो", "ఫోటోలు వైరల్")),
        Cat(ThreatCategory.LEGAL_INTIMIDATION, 25, listOf(
            "police case", "police complaint", "fir", "legal action", "court notice", "arrest", "warrant",
            "jail", "legal notice", "fraud case", "पुलिस केस", "गिरफ्तार", "कानूनी कार्रवाई", "जेल",
            "పోలీస్ కేసు", "అరెస్ట్", "జైలు")),
        Cat(ThreatCategory.PAYMENT_PRESSURE, 15, listOf(
            "pay immediately", "pay now", "pay today", "last warning", "final warning", "final notice",
            "within 1 hour", "within 2 hours", "within 24 hours", "repay now", "jaldi pay", "abhi pay",
            "turant pay", "तुरंत भुगतान", "अभी भुगतान", "आखिरी चेतावनी", "వెంటనే చెల్లించ", "చివరి హెచ్చరిక"))
    )

    /**
     * A target and a threatening action in the same sentence, with money or another threat in the message. Words such as "family" or "photo" alone are ordinary chat.
     */
    private class Group(
        val category: ThreatCategory, val weight: Int, val target: Regex?, val action: Regex, val needsMoney: Boolean
    )

    private val money = Regex(
        "(?i)\\b(pay|paid|payment|money|loan|dues?|unpaid|cheat|thief|fraud|emi|paisa|paise|dabbu|warna|verna|kattaka\\w*)\\b|" +
            "पैस|भुगतान|चोर|वरना|డబ్బు|దొంగ|కట్టక"
    )
    private val people = Regex(
        "(?i)\\b(every ?(one|person|body) in your phone|contact list|contacts|relatives|boss|colleagues|family|office|friends|rishtedar\\w*|ghar ?walo?n?)\\b|" +
            "रिश्तेदार|घरवाल|परिवार|ऑफिस|कॉन्टैक्ट|బంధువు|ఆఫీస|ఫ్యామిలీ|కాంటాక్ట్"
    )
    private val tellThem = Regex(
        "(?i)\\b(will|gonna|going to)\\s+(be\\s+)?(call(ed)?|message[d]?|tell|told|inform(ed)?|send|sent|hear|know)\\b|" +
            "\\b(call|bata|bhej|message) (karenge|denge|dunga)\\b|\\b(cheptham|cheppestham|chestham)\\b|\\bmessage (जाएगा|jayega)|" +
            "(फोन|कॉल|मैसेज) करेंगे|बता ?देंगे|बताएंगे|భేజ|చెప్తాం|చెబుతాం|ఫోన్ చేస్తాం|कॉल जाएगा|मैसेज जाएगा"
    )
    private val photo = Regex("(?i)\\b(photos?|pictures?|pics?|video)\\b|फोटो|तस्वीर|ఫోటో|వీడియో")
    private val exposeThem = Regex(
        "(?i)\\b(will|gonna|going to)\\b[^.!?\\n]{0,20}?\\b(send|sent|post(ed)?|share[d]?|leak(ed)?|viral)\\b|" +
            "\\bviral (kar|kare\\w*|chest\\w*)\\b|\\bmake\\b[^.!?\\n]{0,30}?\\bviral\\b|" +
            "वायरल कर|भेज देंगे|वायरल करेंगे|వైరల్ చేస్|పంపుతాం|పంపిస్తాం"
    )

    private val groups = listOf(
        Group(ThreatCategory.CONTACT_THREAT, 40, people, tellThem, needsMoney = true),
        Group(ThreatCategory.CONTACT_THREAT, 40, null,
            Regex("(?i)\\b(relatives|family|friends|contacts|boss)\\b[^.!?\\n]{0,20}?\\bwill (hear|know) about\\b"), needsMoney = false),
        Group(ThreatCategory.SHAMING_OR_IMAGES, 40, photo, exposeThem, needsMoney = false),
        // Words that are a threat on their own.
        Group(ThreatCategory.INTIMIDATION, 40, null,
            Regex("(?i)\\bface the consequences\\b|\\bizzat (utaar|utar)\\w*|बेइज्जत|बेइज़्ज़त|अंजाम बुरा|పరువు తీ"), needsMoney = false),
        // A visit or a vague warning is a threat only when money is being demanded.
        Group(ThreatCategory.INTIMIDATION, 40, null,
            Regex("(?i)\\b(come|coming|reach|visit)\\b[^.!?\\n]{0,20}?\\byour (house|home|office)\\b|\\bghar (aake|aakar|aayenge)\\b|" +
                "घर आकर|घर आएंगे|ఇంటికి వచ్చి|ఇంటికి వస్త|బాగోదు"), needsMoney = true)
    )
    private val sentenceEnd = Regex("(?<![Rr][Ss])[.!?\u0964]+(?=\\s|$)|\\n")

    fun classify(text: String, timestampMillis: Long? = null, zone: ZoneId = IST): ThreatResult {
        val clean = TextNorm.clean(text)
        val nt = TextNorm.normalize(clean)
        val sentences = clean.split(sentenceEnd)
        val moneyTalk = money.containsMatchIn(clean)
        val hits = ArrayList<ThreatHit>()
        var score = 0
        for (c in lexicon) {
            val p = c.phrases.firstOrNull { TextNorm.containsPhrase(nt, it) }
            if (p != null) {
                hits.add(ThreatHit(c.category, p))
                score += c.weight
            }
        }
        for (g in groups) {
            if (hits.any { it.category == g.category } || (g.needsMoney && !moneyTalk && hits.isEmpty())) continue
            val found = sentences.firstNotNullOfOrNull { sentence ->
                if (g.target != null && !g.target.containsMatchIn(sentence)) null else g.action.find(sentence)?.value
            }
            if (found != null) {
                hits.add(ThreatHit(g.category, found))
                score += g.weight
            }
        }
        val outside = timestampMillis?.let {
            val h = Instant.ofEpochMilli(it).atZone(zone).hour
            h < 8 || h >= 19
        }
        return ThreatResult(score.coerceAtMost(100), hits, score >= 40 || hits.size >= 2, outside)
    }
}
