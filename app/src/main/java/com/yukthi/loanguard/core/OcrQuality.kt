package com.yukthi.loanguard.core

/**
 * How far text read from a picture can be trusted. This is a plausibility check on the text, not a detector:
 * it never decides whether a message is risky. Thresholds were tuned on a small team-made set (renders of team-written
 * English, Hindi and Telugu messages and degraded copies); real-world reliability is unknown.
 */
enum class OcrQualityLevel { GOOD, DOUBTFUL, UNREADABLE }

enum class OcrQualityReason {
    /** No text, or fewer than [OcrQuality.MIN_LETTERS] letters outside chat-app labels. */
    TOO_SHORT,

    /** Letters are a small part of the non-space characters. */
    MOSTLY_SYMBOLS,

    /** Only digits, amounts, times and chat-app labels such as "Message" or "PM". */
    NUMBERS_AND_UI_ONLY,

    /** Many words look like recognizer noise: odd capitals inside a word, letters mixed with digits, accented Latin. */
    GIBBERISH_LATIN,

    /** Letters of a script LoanGuard does not read from pictures (for example Bengali shapes from a Telugu image). */
    UNKNOWN_SCRIPT,

    /** ML Kit's own average line confidence is low. */
    LOW_CONFIDENCE,

    /** Fewer than three words that look like real words. */
    NO_SENTENCES,
}

data class OcrAssessment(val level: OcrQualityLevel, val reasons: List<OcrQualityReason>) {
    val isGood get() = level == OcrQualityLevel.GOOD
}

object OcrQuality {
    const val MIN_LETTERS = 12

    /** Share of noisy word tokens at or above which the text is UNREADABLE, and DOUBTFUL. */
    const val GIBBERISH_UNREADABLE = 0.5
    const val GIBBERISH_DOUBTFUL = 0.2

    /** Share of letters in a script other than Latin, Devanagari or Telugu. */
    const val OTHER_SCRIPT_UNREADABLE = 0.3
    const val OTHER_SCRIPT_DOUBTFUL = 0.1

    /** Letters per non-space, non-digit character below which the text is mostly symbols. */
    const val MIN_LETTER_SHARE = 0.5

    /**
     * Average ML Kit line confidence below which the read is DOUBTFUL. On the team-made fixtures, Telugu images read
     * by the Latin or Devanagari recognizer averaged 0.29 to 0.70 and clean or degraded English and Hindi 0.76 to 0.90.
     */
    const val LOW_CONFIDENCE = 0.72

    /** A line below [LOW_LINE] counts as weak; a share of weak lines at or above [LOW_LINE_SHARE] is DOUBTFUL. */
    const val LOW_LINE = 0.6f
    const val LOW_LINE_SHARE = 0.2

    /** Fewer real-looking words than this is "no sentences". */
    const val MIN_WORDS = 3

    /**
     * Chat-app labels and time words that appear around a message in a screenshot. They are not message content.
     * English only, lower case. Kept short on purpose.
     */
    private val UI_WORDS = setOf(
        "message", "messages", "type", "pm", "am", "online", "typing", "today", "yesterday", "last", "seen",
        "read", "delivered", "sent", "edited", "forwarded", "reply", "you", "photo", "video", "audio", "call",
        "missed", "voice", "chat", "chats", "status", "calls", "communities", "unread",
    )

    /**
     * A small list of common words used only to judge whether a Latin token is a real word: common English words,
     * words seen in loan messages, and common romanised Hindi and Telugu words. Not a detection list. A word outside
     * the list is not noise by itself; it only stops counting as "known".
     */
    private val COMMON_WORDS = (
        // English, most common function words and verbs
        "the be to of and a in that have i it for not on with he as you do at this but his by from they we say her " +
            "she or an will my one all would there their what so up out if about who get which go me when make can " +
            "like time no just him know take people into year your good some could them see other than then now look " +
            "only come its over think also back after use two how our work first well way even new want because any " +
            "these give day most us is are was were been has had did does am pm sir madam dear hi hello ok okay yes " +
            "please thank thanks sorry today tomorrow tonight morning evening night week month home house call reach " +
            "free buy milk bread way dinner lunch see meet station six seven eight nine ten five four three " +
            "number message did mom dad brother sister friend family office photos photo contacts contact all last " +
            "warning full amount by send will pay paid due on through official app branch ignore already customer " +
            "your this if not we our account bank money amount rupees rs inr " +
            // loan and scam vocabulary (English)
            "loan loans instant approved approve approval processing fee fees charge charges release install download " +
            "link share otp kyc upi emi interest repay repayment overdue recovery agent legal police case court " +
            "action notice penalty deposit refund refundable gst tax insurance verify verification update blocked " +
            "documents document lending finance credit limit cash quick congratulations sample demo written team " +
            "desk out pending outstanding balance due date immediately urgent now final settle settlement " +
            // romanised Hindi
            "aap aapka aapki aapke tum tumhara tumhari hum hamara mera meri mere hai hain tha thi ho hoga hogi kar " +
            "karo karna karein kariye karenge nahi nahin mat paisa paise rupaye abhi jaldi kal aaj ghar aa aayenge " +
            "jayenge jaenge bhej bhejo bhejenge sabko sab log chuka chukao chukana warna varna ke ki ka ko se mein " +
            "par aur ya bhi lekin kya kyun kaise kab kahan wala wali bhai didi beta maa papa ji haan theek " +
            // romanised Telugu
            "mee meeru nenu memu mana miku naaku ledu ledhu undi unnadi ayindi avutundi cheyandi cheyyandi " +
            "kattandi kattali kattakapote dabbu dabbulu intiki vastam vastamu pampistam rendi randi emi enti " +
            "ela eppudu ippudu repu ninna eeroju amma nanna anna akka thammudu chelli baaga sare"
        ).split(' ').filter { it.isNotBlank() }.toSet()

    private val NUMBER_TOKEN = Regex("""^[₹$€£+\-]?[\d.,:/\-₹%]+(st|nd|rd|th|am|pm|k|l|km|kg|gb|mb|x)?$""", RegexOption.IGNORE_CASE)
    private val MONEY_PREFIX = Regex("""^(rs|inr)\.?\d[\d,.]*$""", RegexOption.IGNORE_CASE)
    private val CAMEL = Regex("""^[A-Z]?[a-z]+([A-Z][a-z]+)+$""")
    private val TRIM = Regex("""^[\p{P}\p{S}]+|[\p{P}\p{S}]+$""")
    private val VOWELS = "aeiouy"

    private fun isUrlLike(token: String) =
        token.contains("://") || token.contains(":/") || token.startsWith("www.", true) ||
            Regex("""[a-z0-9-]+\.[a-z]{2,}(/|$)""", RegexOption.IGNORE_CASE).containsMatchIn(token) ||
            token.contains('@') && Regex("""^[\w.+-]+@[\w-]+\.[\w.]+$""").matches(token)

    private enum class Kind { NUMBER, UI, WORD, INDIC, NOISE, NEUTRAL }

    private fun scriptOf(cp: Int): OcrScript = Ocr.script(cp)

    private fun isAsciiLetter(c: Char) = c in 'a'..'z' || c in 'A'..'Z'

    private fun classify(raw: String): Kind {
        if (isUrlLike(raw)) return Kind.NEUTRAL
        val token = raw.replace(TRIM, "")
        if (token.isEmpty()) return Kind.NEUTRAL
        if (NUMBER_TOKEN.matches(token) || MONEY_PREFIX.matches(token)) return Kind.NUMBER
        val lower = token.lowercase()
        if (lower in UI_WORDS && token.all { isAsciiLetter(it) }) return Kind.UI

        var ascii = 0
        var otherLatin = 0
        var indic = 0
        var other = 0
        var digits = 0
        var otherDigits = 0
        token.codePoints().forEach { cp ->
            when {
                cp < 128 && Character.isLetter(cp) -> ascii++
                cp in '0'.code..'9'.code -> digits++
                Character.isDigit(cp) -> otherDigits++
                Character.isLetter(cp) || Character.getType(cp).let {
                    it == Character.NON_SPACING_MARK.toInt() || it == Character.COMBINING_SPACING_MARK.toInt()
                } -> when (scriptOf(cp)) {
                    OcrScript.LATIN -> otherLatin++
                    OcrScript.DEVANAGARI, OcrScript.TELUGU -> indic++
                    else -> if (cp == 0x200C || cp == 0x200D) Unit else other++
                }
            }
        }
        if (cp0IsJoinerOnly(token)) return Kind.NEUTRAL
        if (other > 0 || otherDigits > 0 || otherLatin > 0) return Kind.NOISE
        if (indic > 0) return if (ascii > 0 || digits > 0) Kind.NOISE else Kind.INDIC
        if (ascii == 0) return Kind.NEUTRAL
        if (digits > 0) return Kind.NOISE
        if (lower in COMMON_WORDS) return Kind.WORD
        // Lower case followed by a capital, unless it is a CamelCase name such as QuickCash or PhonePe.
        val oddCase = token.zipWithNext().any { (a, b) -> a.isLowerCase() && b.isUpperCase() } && !CAMEL.matches(token)
        if (oddCase) return Kind.NOISE
        if (token.length == 1) return if (lower == "a" || lower == "i") Kind.WORD else Kind.NOISE
        val allCaps = token.all { it.isUpperCase() }
        if (allCaps && token.length <= 6) return Kind.WORD // an acronym such as HDFC, NBFC
        if (token.length >= 4 && lower.none { it in VOWELS }) return Kind.NOISE
        return Kind.WORD
    }

    /** At least one whole, well-formed link, and nothing else but numbers and chat-app labels. */
    private fun isUrlOnly(tokens: List<String>, kinds: List<Kind>): Boolean =
        tokens.indices.any { LinkAnalyzer.isWellFormedUrl(tokens[it]) } &&
            tokens.indices.all { LinkAnalyzer.isWellFormedUrl(tokens[it]) || kinds[it] == Kind.NUMBER || kinds[it] == Kind.UI }

    /** Day 10 (D): the text is one or more whole links, with at most numbers and chat-app labels around them. */
    fun isUrlOnly(text: String): Boolean {
        val tokens = text.split(Regex("""\s+""")).filter { it.isNotEmpty() }
        return isUrlOnly(tokens, tokens.map { classify(it) })
    }

    private fun cp0IsJoinerOnly(token: String) = token.all { it == '\u200C' || it == '\u200D' }

    /**
     * Assesses [text]. [confidences] are ML Kit line confidences when the text came straight from the recognizer
     * (null or empty after the user edits it). [devanagariChosen] marks a read from the Devanagari recognizer.
     */
    fun assess(text: String, confidences: List<Float>? = null, devanagariChosen: Boolean = false): OcrAssessment {
        val reasons = LinkedHashSet<OcrQualityReason>()
        val tokens = text.split(Regex("""\s+""")).filter { it.isNotEmpty() }
        val kinds = tokens.map { classify(it) }
        val content = kinds.count { it == Kind.WORD || it == Kind.INDIC || it == Kind.NOISE }
        val noise = kinds.count { it == Kind.NOISE }
        val words = kinds.count { it == Kind.WORD || it == Kind.INDIC }
        // Day 10 (D): a picture of a link alone ("https://bit.ly/demo123", maybe with a time stamp) has no sentences.
        // Such text is not judged on sentences or length; every other reason below still applies.
        val urlOnly = isUrlOnly(tokens, kinds)

        // Letters by script, outside chat-app labels.
        var letters = 0
        var otherScript = 0
        var devanagari = 0
        var countedChars = 0
        tokens.zip(kinds).filter { it.second != Kind.UI }.forEach { (tok, _) ->
            tok.codePoints().forEach { cp ->
                if (Character.isWhitespace(cp) || Character.isDigit(cp) && cp < 128) return@forEach
                countedChars++
                val letterLike = Character.isLetter(cp) || Character.getType(cp).let {
                    it == Character.NON_SPACING_MARK.toInt() || it == Character.COMBINING_SPACING_MARK.toInt()
                }
                if (letterLike) {
                    letters++
                    when (scriptOf(cp)) {
                        OcrScript.LATIN, OcrScript.TELUGU -> Unit
                        OcrScript.DEVANAGARI -> devanagari++
                        OcrScript.OTHER -> otherScript++
                    }
                } else if (Character.isDigit(cp)) {
                    otherScript++ // a digit of another script, such as a Bengali digit
                }
            }
        }

        if (text.isBlank() || content == 0 && !urlOnly) {
            reasons += if (tokens.isEmpty()) OcrQualityReason.TOO_SHORT else OcrQualityReason.NUMBERS_AND_UI_ONLY
            return OcrAssessment(OcrQualityLevel.UNREADABLE, reasons.toList())
        }

        var level = OcrQualityLevel.GOOD
        fun raise(to: OcrQualityLevel, why: OcrQualityReason) {
            reasons += why
            if (to.ordinal > level.ordinal) level = to
        }

        val noiseShare = if (content == 0) 0.0 else noise.toDouble() / content
        if (noiseShare >= GIBBERISH_UNREADABLE) raise(OcrQualityLevel.UNREADABLE, OcrQualityReason.GIBBERISH_LATIN)
        else if (noiseShare >= GIBBERISH_DOUBTFUL) raise(OcrQualityLevel.DOUBTFUL, OcrQualityReason.GIBBERISH_LATIN)

        val otherShare = if (letters == 0) 1.0 else otherScript.toDouble() / letters
        if (otherShare >= OTHER_SCRIPT_UNREADABLE) raise(OcrQualityLevel.UNREADABLE, OcrQualityReason.UNKNOWN_SCRIPT)
        else if (otherShare >= OTHER_SCRIPT_DOUBTFUL) raise(OcrQualityLevel.DOUBTFUL, OcrQualityReason.UNKNOWN_SCRIPT)

        if (countedChars > 0 && letters.toDouble() / countedChars < MIN_LETTER_SHARE) {
            raise(OcrQualityLevel.UNREADABLE, OcrQualityReason.MOSTLY_SYMBOLS)
        }
        if (devanagariChosen && letters > 0 && devanagari.toDouble() / letters < Ocr.DEVANAGARI_SHARE) {
            raise(OcrQualityLevel.DOUBTFUL, OcrQualityReason.UNKNOWN_SCRIPT)
        }

        if (letters < MIN_LETTERS && !urlOnly) {
            raise(if (words == 0) OcrQualityLevel.UNREADABLE else OcrQualityLevel.DOUBTFUL, OcrQualityReason.TOO_SHORT)
        }
        if (words < MIN_WORDS && !urlOnly) {
            raise(if (words <= noise) OcrQualityLevel.UNREADABLE else OcrQualityLevel.DOUBTFUL, OcrQualityReason.NO_SENTENCES)
        }

        if (!confidences.isNullOrEmpty() && (
                confidences.average() < LOW_CONFIDENCE ||
                    confidences.count { it < LOW_LINE }.toDouble() / confidences.size >= LOW_LINE_SHARE
                )
        ) {
            raise(OcrQualityLevel.DOUBTFUL, OcrQualityReason.LOW_CONFIDENCE)
        }
        return OcrAssessment(level, reasons.toList())
    }
}
