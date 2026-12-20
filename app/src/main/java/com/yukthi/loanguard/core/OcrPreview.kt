package com.yukthi.loanguard.core

/** Language choice on the image screen. TELUGU does not run OCR (Telugu is not read from pictures yet). */
enum class OcrOption {
    AUTO, ENGLISH, HINDI, TELUGU;

    /** The recognizer language, or null when no OCR runs for this choice. */
    val language: OcrLanguage?
        get() = when (this) {
            AUTO -> OcrLanguage.AUTO
            ENGLISH -> OcrLanguage.ENGLISH
            HINDI -> OcrLanguage.HINDI
            TELUGU -> null
        }
}

/** Where the text in the preview came from. */
enum class TextOrigin { OCR, TYPED }

/** What the image screen offers for the current text. */
enum class AnalyseAction { ANALYSE, ANALYSE_ANYWAY, NONE }

fun worse(a: OcrQualityLevel, b: OcrQualityLevel): OcrQualityLevel = if (a.ordinal >= b.ordinal) a else b

/**
 * The text on the image screen and where it came from. One object, replaced as a whole: a fresh read (Re-scan or a
 * language change) builds a new one, so a stale GOOD never carries over. Held in memory only, never saved.
 *
 * Rules: editing OCR text keeps [origin] = OCR, and the effective quality is the worse of the original read and the
 * current text; the origin becomes TYPED only when the field is empty (emptied by the user, or nothing was read) and
 * the user then types or pastes.
 */
data class OcrPreview(
    val text: String,
    val origin: TextOrigin,
    val option: OcrOption,
    /** Quality of the original read (with ML Kit confidences); null for typed text. */
    val original: OcrAssessment?,
    /** Quality of the text as it is now. */
    val current: OcrAssessment,
) {
    /**
     * Day 8: OCR quality rules (banners, TOO_SHORT, NUMBERS_AND_UI_ONLY, "Analyse anyway") apply only to text that came
     * from a picture. Typed or pasted text gets ordinary Link Guard validation: not blank (the Link Guard box then
     * checks at most [LinkAnalyzer.MAX_INPUT] characters and says so).
     */
    val qualityRulesApply: Boolean get() = origin == TextOrigin.OCR

    /**
     * Day 10 (D): the original read no longer counts when the text is now one whole link (accepted suggestion or a
     * hand correction) and the read was doubted only for its shape: no sentences, too short, noise-like tokens (a
     * link split by a space), numbers only. Low confidence, an unknown script or mostly symbols still count.
     */
    private val originalCounts: Boolean
        get() = origin == TextOrigin.OCR && original != null &&
            !(original.reasons.all { it in SHAPE_ONLY } && OcrQuality.isUrlOnly(text))

    val effective: OcrQualityLevel
        get() = if (originalCounts) worse(original!!.level, current.level) else current.level

    /** Reasons to show: those of the original read (while the text still comes from OCR) and of the current text. */
    val reasons: List<OcrQualityReason>
        get() = if (!qualityRulesApply) emptyList() else LinkedHashSet<OcrQualityReason>().apply {
            if (originalCounts && original!!.level != OcrQualityLevel.GOOD) addAll(original.reasons)
            if (current.level != OcrQualityLevel.GOOD) addAll(current.reasons)
        }.toList()

    val action: AnalyseAction
        get() = when {
            text.isBlank() -> AnalyseAction.NONE
            !qualityRulesApply -> AnalyseAction.ANALYSE
            effective == OcrQualityLevel.GOOD -> AnalyseAction.ANALYSE
            effective == OcrQualityLevel.DOUBTFUL -> AnalyseAction.ANALYSE_ANYWAY
            else -> AnalyseAction.NONE
        }

    fun edit(newText: String): OcrPreview {
        // An empty field (emptied by the user, or a read that found nothing) means what follows is typed.
        val nextOrigin = if (newText.isEmpty() || text.isEmpty()) TextOrigin.TYPED else origin
        return copy(
            text = newText,
            origin = nextOrigin,
            original = if (nextOrigin == TextOrigin.OCR) original else null,
            current = OcrQuality.assess(newText),
        )
    }

    companion object {
        private val SHAPE_ONLY = setOf(
            OcrQualityReason.NO_SENTENCES, OcrQualityReason.TOO_SHORT, OcrQualityReason.GIBBERISH_LATIN,
            OcrQualityReason.NUMBERS_AND_UI_ONLY,
        )

        fun fromRead(text: String, option: OcrOption, confidences: List<Float>?, devanagari: Boolean): OcrPreview {
            val first = OcrQuality.assess(text, confidences, devanagari)
            return OcrPreview(text, TextOrigin.OCR, option, first, first)
        }

        /** An empty box to type or paste into (the Telugu choice). */
        fun typed(option: OcrOption): OcrPreview =
            OcrPreview("", TextOrigin.TYPED, option, null, OcrQuality.assess(""))
    }
}

/** How a Link Guard result is shown, given where its text came from. Display only: scores are never changed. */
enum class ResultView {
    /** Typed or pasted text: as before. */
    NORMAL,

    /** OCR text, HIGH or MEDIUM: shown normally, with "Read from a picture. Check the text." */
    OCR_WITH_NOTE,

    /** OCR text of good quality, LOW or not loan related: "No warning signs found in the text that was read...". */
    OCR_NO_SIGNS,

    /** OCR text of doubtful quality, LOW or not loan related: "Not enough readable text to judge" instead of LOW. */
    OCR_NOT_ENOUGH,
}

object OcrResult {
    /** [ocrQuality] is the effective quality of OCR-derived text, or null for typed text. */
    fun view(level: RiskLevel, ocrQuality: OcrQualityLevel?): ResultView = when {
        ocrQuality == null -> ResultView.NORMAL
        level == RiskLevel.HIGH || level == RiskLevel.MEDIUM -> ResultView.OCR_WITH_NOTE
        ocrQuality == OcrQualityLevel.GOOD -> ResultView.OCR_NO_SIGNS
        else -> ResultView.OCR_NOT_ENOUGH
    }

    /**
     * Quality of OCR-derived text after an edit in the main Link Guard box. Emptying the box makes it typed (null);
     * otherwise the worse of the quality it had and the quality of the new text.
     */
    fun afterEdit(previous: OcrQualityLevel?, newText: String): OcrQualityLevel? = when {
        previous == null -> null
        newText.isEmpty() -> null
        else -> worse(previous, OcrQuality.assess(newText).level)
    }
}
