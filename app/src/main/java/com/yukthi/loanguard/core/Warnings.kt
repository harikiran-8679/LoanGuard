package com.yukthi.loanguard.core

/**
 * "Never share your OTP" and "share your OTP" use the same words. This separates warnings from demands, so that
 * demand rules (fee, OTP, contacts, APK) only read sentences that are not warnings.
 */
object Warnings {
    // A dot inside "loan.apk" or "Rs.299" is not the end of a sentence.
    private val splitter = Regex("(?<![Rr][Ss])[.!?\u0964]+(?=\\s|$)|\\n")

    private val warning = listOf(
        // English: the negation must govern a risky verb, so "don't miss out, share" and "do not delay, pay" stay demands.
        Regex("(?i)\\b(never|do not|don't|dont|avoid)\\b(?:\\s+(?!(?:miss|delay|wait|worry|forget|hesitate)\\b)[\\w']+){0,3}?\\s+(share|shares|sharing|tell|disclose|pay|paying|send|sending|deposit|transfer|download|downloading|install|installing|allow|give|click|ask|asks)\\b"),
        Regex("(?i)\\bno (genuine|real|legitimate)\\b[^.!?\\n]{0,30}?\\b(needs?|asks?|requires?)\\b"),
        // Hindi
        Regex("(?<![\\p{L}\\p{M}])(न|ना|मत)\\s+(करें|करो|करना|बताएं|बताएँ|बताओ|बताना|दें|दो|देना|भेजें|भेजो|भरें|भरो)"),
        Regex("नहीं (मांगता|माँगता|मांगती|मांगते)|सावधान"),
        // Telugu
        Regex("(?<!ఆలస్యం )(చేయవద్దు|చెల్లించవద్దు|పంచుకోవద్దు|ఇవ్వవద్దు|చెప్పొద్దు|కట్టవద్దు|పంపవద్దు)"),
        Regex("చెప్పకండి|పంపకండి|ఇవ్వకండి|కట్టకండి|చెల్లించకండి|అడగదు|జాగ్రత్త"),
        // Romanised Hindi and Telugu
        Regex("(?i)\\b(bhejo|batana|batao|share|do|dena) mat\\b|\\bmat (bhejo|batana|batao|share|dena|bharo)\\b"),
        Regex("(?i)\\b(ivvakandi|ivvakundi|cheppakandi|pampakandi|kattakandi|savdhan|saavdhan)\\b")
    )

    /** A sentence that talks about a scam, inside a message that also warns, is describing the demand. */
    private val aboutScams = Regex("(?i)\\b(fake|scam|scammers?|fraud)\\b|ठगी|फर्जी|మోస|నకిలీ")

    fun isWarning(sentence: String): Boolean = warning.any { it.containsMatchIn(sentence) }

    /** The text with warning sentences removed. */
    fun demands(text: String): String {
        val sentences = text.split(splitter).filter { it.isNotBlank() }
        val anyWarning = sentences.any { isWarning(it) }
        return sentences
            .filterNot { isWarning(it) || (anyWarning && aboutScams.containsMatchIn(it)) }
            .joinToString("\n")
    }
}
