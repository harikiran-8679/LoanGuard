package com.yukthi.loanguard.core

/**
 * "Pay something before you get the loan": a payment word, a word that puts it up front, and a demand,
 * all in one sentence. A statement that only mentions a charge has no demand. The caller checks loan context.
 */
object AdvanceFee {
    private val noun = Regex(
        "(?i)\\b(fees?|charges?|deposit|payment|amount|tax|gst)\\b|(\u20B9|\\brs\\b\\.?|\\binr\\b)\\s*\\d|शुल्क|फीस|फ़ीस|రుసుము|ఫీజు|డిపాజిట్"
    )

    // "Pay before 5 July" is an ordinary reminder, so "before" must point at the loan being paid out.
    private val upfront = Regex(
        "(?i)\\b(advance|processing|registration|refundable|security|upfront|pehle|pahle|mundu|munde)\\b|" +
            "\\bfirst\\b(?!\\s+(emi|installment|instalment|month|payment))|" +
            "\\bbefore\\s+(we|approval|disbursal|disbursement|the loan|your loan|loan|release|releasing|processing|you get|funds)\\b|" +
            // Day 8 (device report): "before receiving the funds", and fees named after the payout itself.
            "\\bbefore\\s+(receiving|getting|crediting|disbursing|transferring|you receive)\\b|" +
            "\\b(release|disbursal|disbursement|unlock)\\s+(fee|charge)s?\\b|" +
            // Romanised Telugu "-mundu" ("raakamundu": before it arrives).
            "\\b\\w+mundu\\b|" +
            "पहले|एडवांस|ముందు|అడ్వాన్స్|प्रोसेसिंग|ప్రాసెసింగ్|" +
            // Day 7: "send the fee, then the money arrives" puts the payment before the loan in any language.
            "\\b(vastundi|vasthundi|vastayi|padutundi|aa jayega|aa jaega|aa jaayega|mil jayega|mil jaega)\\b|" +
            "आ जाएगा|मिल जाएगा|వస్తుంది|జమ అవుతుంది"
    )
    private val demand = Regex(
        "(?i)\\b(send|pay|transfer|remit|required|must|compulsory|mandatory|bhejo|bhejein|bhejiye|jama karo|jama karein|" +
            "deni hogi|dena hoga|dena padega|bharna hoga|karna hoga|kattandi|kattali|chellinchandi|chellinchali|pampandi|pampali|pampinchandi)\\b|" +
            "\\bthen\\b[^.!?\\n]{0,15}?\\b(money|loan|cash|amount)\\b|" +
            "\\bdeposit (?=(rs|inr|\u20B9|the|a|an|\\d))|जमा करें|भेजें|देना होगा|चुकाना होगा|भरें|भरो|भरिए|చెల్లించాలి|చెల్లించండి|కట్టాలి|కట్టండి|pay చేయ"
    )
    // Day 8: "we send you" / "we will send" is the lender's action, not a demand on the reader.
    private val ourAction = Regex("(?i)\\b(we|i|they)\\s+(will\\s+|shall\\s+|'ll\\s+)?(send|transfer|pay|remit)\\b")

    // Day 8: a fee taken out of the loan amount is not paid up front. Such a sentence counts only with an explicit
    // order to pay ("Pay 999 now; it will be adjusted later" still counts); "mandatory" or "required" alone does not.
    private val deducted = Regex(
        "(?i)\\b(deduct\\w*|adjusted\\s+(from|against|in)|taken\\s+from|cut\\s+from|kaat\\w*|kat\\s+(li|di)?\\s*ja\\w*|minahay\\w*)\\b|" +
            "काट|कट जा|మినహాయి|తగ్గిస్త|తగ్గించ"
    )
    private val payOrder = Regex(
        "(?i)\\b(send|pay|transfer|remit|deposit|bhejo|bhejein|bhejiye|jama karo|jama karein|kattandi|chellinchandi|pampandi|pampinchandi)\\b|" +
            "जमा करें|भेजें|भरें|भरो|చెల్లించండి|కట్టండి|pay చేయ"
    )

    private val sentenceEnd = Regex("(?<![Rr][Ss])[.!?\u0964]+(?=\\s|$)|\\n")

    /** [demands] is the text with warning clauses already removed. */
    fun demanded(demands: String): Boolean = demands.split(sentenceEnd).any { raw ->
        val it = ourAction.replace(raw, " ")
        noun.containsMatchIn(it) && upfront.containsMatchIn(it) &&
            (if (deducted.containsMatchIn(it)) payOrder.containsMatchIn(it) else demand.containsMatchIn(it))
    }
}
