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

    private class Cat(
        val category: ThreatCategory, val weight: Int, val phrases: List<String>, val needsCoercion: Boolean = false
    )

    private val lexicon = listOf(
        Cat(ThreatCategory.CONTACT_THREAT, 40, needsCoercion = true, phrases = listOf(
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
            "put on social media", "मॉर्फ", "ఫోటోలు వైరల్")),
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
     * What turns talk about contacts or photos into a threat: a condition on not paying, a demand for payment,
     * or wording that is harassment by itself. "I will send your photos for the presentation" has none.
     *
     * Day 8: conditions and payment demands count only in the SAME sentence as the threat, or in the sentence just
     * before it when the two are explicitly linked (see [linked]). A plain demand, due date or penalty in one sentence
     * no longer switches on an unrelated sentence about photos or family. Harassment wording still counts for the
     * whole message, as before.
     */
    private val localCoercion = Regex(
        // Conditions
        // Day 8: "if you don't ..." counts only about paying ("If you don't pick up, I'll call your parents" is not coercion).
        "(?i)\\bif (you|u) (do not|don'?t|dont|fail|refuse)\\b[^.!?\\n]{0,25}?\\b(pay|repay|clear|settle|return|transfer|emi|loan|dues?|money|amount|balance)\\b|" +
            "\\bif (the )?(payment|money|amount|emi|loan) (is )?not\\b|" +
            "\\bif (not|no) (paid|payment)\\b|\\bunless\\b|\\bor else\\b|\\botherwise\\b|\\bor (we|i) (will|shall)\\b|" +
            "\\bor (we|i) (send|show|post|share|forward|circulate|expose|leak|tell|inform|call|message)\\b|" +
            "\\b(warna|verna|varna)\\b|\\b(kattaka|ivvaka|cheyyaka|cheyaka|chellinchaka|lekapo|teerchaka|tirchaka|theerchaka)\\w*|\\blekunte\\b|" +
            "\\bnahi\\w* [^.!?\\n]{0,15}?\\b(toh|to)\\b|" +
            "नहीं [^.!?\u0964\\n]{0,15}?तो|वरना|కట్టకపోతే|చెల్లించకపోతే|ఇవ్వకపోతే|చేయకపోతే|లేకపోతే|" +
            // Day 8 (vivo report): "if you don't repay" (తీర్చకపోతే), and any Telugu "if not ..." (-కపోతే) only
            // after a debt word in the same clause, so "if it doesn't rain" is not a payment condition.
            "తీర్చకపోతే|తీర్చకుంటే|(అప్పు|బాకీ|డబ్బు|లోన్|రుణం|ఈఎంఐ|వాయిదా|\\b(loan|emi)\\b)[^.!?\\n]{0,25}?\\S*కపోతే|" +
            // Payment demands
            "\\b(pay|repay|clear|settle|transfer)\\b[^.!?\\n]{0,20}?\\b(now|today|tonight|immediately|loan|dues?|balance|emi|amount|money|owe)\\b|" +
            "\\brepay(ment)?\\b|\\b(overdue|unpaid)\\b|\\bloan balance\\b|\\b(paisa|paise) (do|dedo|bharo|bhejo)\\b|" +
            "\\b(emi|kist|kisht|paisa|paise|loan) (bharo|bhar do|chukao|jama karo)\\b|\\bdabbulu kattu\\b|" +
            "पैसे (दो|भरो|भेजो)|(किस्त|ईएमआई|लोन|कर्ज) (भरो|चुकाओ|जमा करो)|డబ్బు(లు)? కట్ట"
    )
    private val harassment = Regex(
        "(?i)\\b(cheat|thief|fraud|defaulter)\\b|चोर|దొంగ|\\bpost your (photos?|pictures?) online\\b|" +
            "(మీ|నీ) ఫోటోలు అందరికీ|रिश्तेदारों को बता|वायरल|" +
            "\\b(police|legal action|arrest|court)\\b|पुलिस|పోలీస్|" +
            "\\b(harass\\w*|humiliat\\w*|defam\\w*|viral|morph\\w*|obscene|nude)\\b|बदनाम|వైరల్|" +
            "\\bwe (will|shall)\\b[^.!?\\n]{0,30}?\\b(all your contacts|emergency contacts)\\b"
    )

    /**
     * Two sentences are one demand only when the first ends on an open condition or consequence marker ("... or
     * else.", "If you do not pay by 5 pm.", "...warna.", "...కట్టకపోతే.") AND the second points back to it ("Then ...",
     * "That ...", "Otherwise ...", "Phir ...", "తో ...").
     */
    private val forwardEnd = Regex(
        "(?i)(\\bor else|\\botherwise|\\belse|\\b(warna|varna|verna)|\\bnahi?n? (to|toh)|\\w*kapothe|\\blekunte|वरना|नहीं तो|\\S*కపోతే)" +
            "[\\s,:;\\-\u2013\u2014\u2026]*$"
    )
    private val openCondition = Regex(
        "(?i)^\\s*(\\S+\\s+){0,4}?(if (you|u) (do not|don'?t|dont|fail|refuse)|unless|agar\\b|अगर)"
    )
    private val consequence = Regex("(?i)\\b(will|'ll|shall|gonna|then|denge|dunga|karenge)\\b|देंगे|करेंगे|తాం")
    private val backReference = Regex(
        "^\\s*(?:(?i:then|that|this|otherwise|else|in that case|toh|phir|fir|tab|appudu)\\b|तो|फिर|तब|అప్పుడు|అలా అయితే)"
    )

    private fun linked(first: String, second: String): Boolean =
        (forwardEnd.containsMatchIn(first.trimEnd()) || (openCondition.containsMatchIn(first) && !consequence.containsMatchIn(first))) &&
            backReference.containsMatchIn(second)

    /** A target and a threatening action in the same sentence. */
    private class Group(
        val category: ThreatCategory, val weight: Int, val target: Regex?, val action: Regex,
        val needsMoney: Boolean = false, val needsCoercion: Boolean = false, val audience: Regex? = null
    )

    private val money = Regex(
        "(?i)\\b(pay|paid|payment|money|loan|dues?|unpaid|cheat|thief|fraud|emi|paisa|paise|dabbu|warna|verna|kattaka\\w*)\\b|" +
            "\\brecovery (team|agents?|department)\\b|" +
            "पैस|भुगतान|चोर|वरना|కర్జ|కట్టక|డబ్బు|దొంగ|कर्ज"
    )
    private val people = Regex(
        "(?i)\\b(every ?(one|person|body) in your phone|every ?one you know|contact list|contacts|relatives?|boss|manager|employer|" +
            "colleagues?|co-?workers|family|office|friends|parents|neighbou?rs|people in (it|your phone)|rishtedar\\w*|" +
            "ghar ?walo?n?|gharwal\\w*|padosi\\w*|office wal\\w*|bandhuvul\\w*|ammanannal\\w*|pakkinti\\w*|office vall\\w*)\\b|" +
            "रिश्तेदार|घरवाल|परिवार|ऑफिस|कॉन्टैक्ट|पहचान वाल|बॉस|पड़ोस|पड़ोसि|माता-पिता|सहकर्मी|" +
            "బంధువు|ఆఫీస|ఫ్యామిలీ|కాంటాక్ట్|బాస్|తల్లిదండ్రు|పక్కింటి|ఇరుగుపొరుగు"
    )
    private val contactThem = Regex(
        "(?i)\\b(will|'ll|gonna|going to)\\s+(be\\s+)?(start\\s+)?(call(ed|ing)?|contact(ed|ing)?|message[d]?|messaging|tell|told|telling|" +
            "inform(ed|ing)?|send|sent|sending|harass(ing)?|hear|know|share|show|forward|expose|leak)\\b|" +
            "\\bor (we|i) (send|show|post|share|forward|circulate|expose|leak|tell|inform|call|message)\\b|\\bwill (get|receive) (a |an )?(message|msg|call|sms)\\b|" +
            "\\b(call|bata|bhej|message) (karenge|denge|dunga)\\b|\\b(cheptham|cheppestham|chestham|pampistha\\w*|pampista\\w*)\\b|" +
            "\\bmessage (जाएगा|jayega)|(फोन|कॉल|मैसेज|संपर्क) करेंगे|बता ?देंगे|बताएंगे|भेज देंगे|" +
            "భేజ|చెప్తాం|చెబుతాం|ఫోన్ చేస్తాం|పంపుతాం|పంపిస్తాం|कॉल जाएगा|मैसेज जाएगा"
    )
    private val photo = Regex("(?i)\\b(photos?|pictures?|pics?|video)\\b|फोटो|तस्वीर|ఫోటో|ఫొటో|వీడియో")
    private val exposeThem = Regex(
        "(?i)\\b(will|'ll|gonna|going to)\\b[^.!?\\n]{0,20}?\\b(send|sent|post(ed)?|share[d]?|publish(ed)?|leak(ed)?|edit(ed)?|viral|" +
            "show[n]?|display(ed)?|forward(ed)?|circulat\\w*|expos\\w*|go|reach)\\b|" +
            "\\bor (we|i) (send|show|post|share|forward|circulate|expose|leak)\\b|" +
            "\\b(photos?|pictures?|pics?|videos?)\\b[^.!?\\n]{0,15}?\\b(go|goes|reach)\\b|" +
            "\\b(get|see|receive)\\b[^.!?\\n]{0,15}?\\byour (photos?|pictures?|pics?|videos?)\\b|" +
            "\\b(share|post|forward|viral|upload) kar (denge|dunga)\\b|\\bdikha (denge|dunga|dengi)\\b|\\bdikhayenge\\b|\\bphaila denge\\b|" +
            "दिखा देंगे|दिखाएंगे|शेयर कर देंगे|पोस्ट कर देंगे|फैला देंगे|" +
            "\\b(chupistham|choopistham|chupistam|chupisthamu|pedatham|share chestham)\\b|చూపిస్తాం|చూపిస్తాము|పెడతాం|షేర్ చేస్తాం|" +
            "\\bviral (kar|kare\\w*|chest\\w*)\\b|\\bmake\\b[^.!?\\n]{0,30}?\\bviral\\b|" +
            "\\b(bhej denge|bhejenge|pampistha\\w*|pampista\\w*|pamputham|daal denge|dal denge|daalenge|upload kar\\w*)\\b|" +
            "डाल देंगे|डालेंगे|अपलोड कर|అప్‌లోడ్ చేస్|" +
            "वायरल कर|भेज देंगे|वायरल करेंगे|వైరల్ చేస్|పంపుతాం|పంపిస్తాం"
    )

    private val ownThings = Regex(
        "(?i)\\b(your|ur)\\s+(\\w+\\s+){0,2}?(photos?|pictures?|pics|videos?|details|chats?)\\b|" +
            "\\b(teri|tere|tumhari|tumhare|aapki|aapke)\\s+(\\w+\\s+){0,2}?(photos?|pics|videos?|tasveer\\w*)\\b|" +
            "\\b(nee|mee)\\s+(photos?|pics|videos?|photolu)\\b|" +
            "(तुम्हारी|तुम्हारे|तेरी|तेरे|आपकी|आपके)\\s+(\\S+\\s+){0,2}?(फोटो|तस्वीर|वीडियो)|(నీ|మీ)\\s+(ఫోటో|ఫొటో|వీడియో)"
    )
    private val directVerb = Regex(
        "(?i)\\b(i|we)\\s*('ll|'m|'re|\\s+will|\\s+shall|\\s+are|\\s+am)?\\s+(going to\\s+)?" +
            "(send|sending|show|showing|post|posting|share|sharing|leak|leaking|forward|forwarding|circulate|circulating|expose|exposing)\\b|" +
            "\\b(bhej|dikha|share kar|post kar|daal|dal) denge\\b|\\b(pampistham|pampisthamu|chupistham|pedatham)\\b|" +
            "भेज देंगे|दिखा देंगे|डाल देंगे|పంపిస్తాం|చూపిస్తాం|పెడతాం"
    )
    private val strongAudience = Regex(
        "(?i)\\b(every ?one you know|all your contacts|your contacts|your contact list|online|on social media|internet|" +
            "your (\\w+\\s+)?(boss|manager|office|colleagues|employer|relatives|neighbou?rs)|" +
            "(tere|tumhare|aapke) (\\w+ )?(boss|office|padosi\\w*|rishtedar\\w*)|padosiyon|rishtedaron|" +
            "(nee|mee) (boss|office|bandhuvul\\w*)|bandhuvulaki|boss ki)\\b|" +
            "बॉस|ऑफिस|रिश्तेदारों|पड़ोसियों|బాస్|ఆఫీస్|బంధువులకు"
    )

    private val groups = listOf(
        Group(ThreatCategory.CONTACT_THREAT, 40, people, contactThem, needsCoercion = true),
        Group(ThreatCategory.CONTACT_THREAT, 40, null,
            Regex("(?i)\\b(relatives|family|friends|contacts|boss)\\b[^.!?\\n]{0,20}?\\bwill (hear|know) about\\b")),
        // A message to a third party with an ultimatum about someone's loan.
        Group(ThreatCategory.CONTACT_THREAT, 40, null,
            Regex("(?i)\\b(call|tell|ask|inform|message)\\s+(him|her|them|this\\s+\\S+)\\b[^.!?\\n]{0,40}?\\bor pay (the|his|her|their|that) (loan|dues|money)\\b")),
        Group(ThreatCategory.SHAMING_OR_IMAGES, 40, photo, exposeThem, needsCoercion = true),
        // Day 8: a direct threat needs no payment demand: the victim's own photos or details, a sending or showing
        // verb said by the sender, and an audience at work, among relatives or neighbours, or all contacts.
        Group(ThreatCategory.SHAMING_OR_IMAGES, 40, ownThings, directVerb, audience = strongAudience),
        Group(ThreatCategory.SHAMING_OR_IMAGES, 40, null,
            Regex("(?i)\\b(will|'ll|gonna|going to)\\s+(publicly\\s+)?(humiliate|shame|defame|expose)\\b|बदनाम (कर|करेंगे)"),
            needsCoercion = true),
        // Words that are a threat on their own.
        Group(ThreatCategory.INTIMIDATION, 40, null,
            Regex("(?i)\\bface the consequences\\b|\\bizzat (utaar|utar)\\w*|बेइज्जत|बेइज़्ज़त|अंजाम बुरा|పరువు తీ")),
        // A visit or a vague warning is a threat only when money is being demanded.
        Group(ThreatCategory.INTIMIDATION, 40, null,
            Regex("(?i)\\b(come|coming|reach|visit)\\b[^.!?\\n]{0,20}?\\byour (house|home|office)\\b|\\bghar (aake|aakar|aayenge)\\b|" +
                "घर आकर|घर आएंगे|ఇంటికి వచ్చి|ఇంటికి వస్త|బాగోదు"), needsMoney = true),
        // Day 7: knowing where someone lives, or a threat to life, said while money is demanded.
        Group(ThreatCategory.INTIMIDATION, 40, null,
            Regex("(?i)\\bwe know where you (live|stay|work)\\b|\\b(or|warna|verna) (you('ll| will) )?die\\b|\\bkill (you|your)\\b|" +
                "\\bjaan se maar\\w*|\\bmaar (denge|dalenge|daalenge)\\b|जान से मार|मार (देंगे|डालेंगे)|" +
                "हमें पता है[^.!?\u0964\\n]{0,15}?(कहां|कहाँ) रहते|చంపేస్తాం|చంపుతాం|మీ ఇల్లు మాకు తెలుసు"), needsMoney = true)
    )
    private val sentenceEnd = Regex("(?<![Rr][Ss])[.!?\u0964]+(?=\\s|$)|\\n")

    // Abuse, matched only together with talk of a payment or loan.
    private val abuse = Regex(
        "(?i)\\b(m[ao]therf\\w*|bastard|bitch|asshole|scoundrel|harami|haramkhor|kamine|kamina|kutte|madarchod|behenchod|bhosdi\\w*|chutiya|" +
            "lanja|lanjakodaka|nakodaka|donganakodaka)\\b|हरामी|कमीने|मादरचोद|భడవ|లంజ"
    )
    private val debtTalk = Regex("(?i)\\b(pay|repay|loan|emi|dues?|paisa|paise|dabbu\\w*|karz)\\b|पैस|कर्ज|లోన్|డబ్బు|రుణ")

    // Someone else's threat, passed on as news or a warning: a sentence that says who threatens, in a message
    // that also tells the reader how to stay out of trouble. A sender does not advise you not to pay them.
    private val attribution = Regex(
        "(?i)\\b(apps?|agents?|fraudsters?|scammers?|gangs?|anyone|someone|they)\\b[^.!?\\n]{0,20}?\\b(say|says|saying|threaten|threatens|threatened|claims?)\\b|" +
            "\\b(apps?|agents?)\\b[^.!?\\n]{0,25}?\\b(bolte|bolta|kehte|dhamki dete)\\b|\\bani bedirist\\w*|" +
            "धमकी (देते|देता|देती|देने|दी)|బెదిరిస్తాయి|బెదిరిస్తారు|బెదిరించిన"
    )
    private val protective = Regex(
        "(?i)\\b(do not|don't|don’t|dont|never) (pay|believe|reply|share|click|trust)\\b|" +
            "\\b(beware|be careful|stay alert|scam alert|report (it|them|this)|1930)\\b|" +
            "\\bmat (maano|mano)\\b|\\b(savdhan|saavdhan|jagratha)\\b|सावधान|शिकायत करें|జాగ్రత్త|" +
            "\\bpolice\\b[^.!?\\n]{0,30}?\\b(arrested|caught|busted|warn\\w*)\\b|पुलिस[^.!?\u0964\\n]{0,20}?पकड़|పోలీసులు పట్టుకున్నారు"
    )

    // "The photos went viral" reports something that happened; it threatens nothing.
    private val wentViral = Regex("(?i)\\bviral (ho )?(gaye|gayi|gaya|gai|hua|hui|hue)\\b|वायरल हो (गई|गयी|गया|गए|चुक)")

    /** The words the sender says for themselves. */
    private fun ownWords(text: String): String {
        val said = wentViral.replace(text, " ")
        if (!protective.containsMatchIn(said)) return said
        return said.split(sentenceEnd).filterNot { attribution.containsMatchIn(it) }.joinToString("\n")
    }

    /** Undoes "m@therf@cker" style spelling, only for the abuse check. */
    private fun plainSpelling(text: String): String = text.split(' ').joinToString(" ") { word ->
        if (word.count { it.isLetter() } < 2) word
        else word.replace('@', 'a').replace('0', 'o').replace('$', 's').replace('1', 'i')
    }

    fun classify(text: String, timestampMillis: Long? = null, zone: ZoneId = IST): ThreatResult {
        val clean = ownWords(TextNorm.clean(text))
        val nt = TextNorm.normalize(clean)
        val sentences = clean.split(sentenceEnd)
        val moneyTalk = money.containsMatchIn(clean)
        val hits = ArrayList<ThreatHit>()
        var score = 0
        // Day 8: coercion is per sentence (or an explicitly linked pair); harassment wording counts everywhere.
        val harassed = harassment.containsMatchIn(clean)
        val local = sentences.map { localCoercion.containsMatchIn(it) }
        val coercedAt = BooleanArray(sentences.size) { i ->
            harassed || local[i] || (i > 0 && local[i - 1] && linked(sentences[i - 1], sentences[i]))
        }
        val normalized by lazy { sentences.map { TextNorm.normalize(it) } }
        for (c in lexicon) {
            val p = if (c.needsCoercion) {
                c.phrases.firstOrNull { ph -> normalized.indices.any { coercedAt[it] && TextNorm.containsPhrase(normalized[it], ph) } }
            } else c.phrases.firstOrNull { TextNorm.containsPhrase(nt, it) }
            if (p != null) {
                hits.add(ThreatHit(c.category, p))
                score += c.weight
            }
        }
        for (g in groups) {
            if (hits.any { it.category == g.category } || (g.needsMoney && !moneyTalk && hits.isEmpty())) continue
            val found = sentences.indices.firstNotNullOfOrNull { i ->
                val sentence = sentences[i]
                if ((g.needsCoercion && !coercedAt[i]) || (g.target != null && !g.target.containsMatchIn(sentence)) ||
                    (g.audience != null && !g.audience.containsMatchIn(sentence))
                ) null else g.action.find(sentence)?.value
            }
            if (found != null) {
                hits.add(ThreatHit(g.category, found))
                score += g.weight
            }
        }
        val spelled = plainSpelling(clean)
        val insult = abuse.find(spelled)?.value
        if (insult != null && debtTalk.containsMatchIn(spelled) && hits.none { it.category == ThreatCategory.INTIMIDATION }) {
            hits.add(ThreatHit(ThreatCategory.INTIMIDATION, insult))
            score += 40
        }
        val outside = timestampMillis?.let {
            val h = Instant.ofEpochMilli(it).atZone(zone).hour
            h < 8 || h >= 19
        }
        return ThreatResult(score.coerceAtMost(100), hits, score >= 40 || hits.size >= 2, outside)
    }
}
