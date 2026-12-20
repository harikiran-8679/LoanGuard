package com.yukthi.loanguard.core

/**
 * Day 8 D1: what the default (short) result view shows. Display only: it reads a [RiskResult] and never changes a
 * level, score or finding, so it is not part of detection.
 */
enum class Verdict {
    /** Replaces "Low risk" in the headline. Never a safety guarantee; the line below says so. */
    NO_OBVIOUS_SIGNS,

    /**
     * Day 10 (F): LOW, but with at least one finding that has points and is not only about the lender's identity.
     * "Some minor warning signs": neither reassurance nor an alarm, and no main action.
     */
    WEAK_SIGNALS,
    BE_CAREFUL,
    HIGH_RISK,

    /** Doubtful or unreadable picture text, or too little readable text. */
    UNABLE_TO_ASSESS,
}

/** The one reason category a HIGH or MEDIUM explanation may name. Never quotes message text, links or names. */
enum class ReasonCategory { FEE_FIRST, APP_FILE, CODE_OR_PIN, REMOTE_CONTROL, CONTACTS, RISKY_LINK, FALSE_CLAIM, LENDER_UNCLEAR, PRESSURE }

object ResultSummary {
    fun verdict(result: RiskResult, view: ResultView): Verdict = when (view) {
        ResultView.OCR_NOT_ENOUGH -> Verdict.UNABLE_TO_ASSESS
        ResultView.OCR_NO_SIGNS -> lowVerdict(result)
        ResultView.NORMAL, ResultView.OCR_WITH_NOTE -> when {
            !result.loanRelated -> Verdict.NO_OBVIOUS_SIGNS
            result.level == RiskLevel.HIGH -> Verdict.HIGH_RISK
            result.level == RiskLevel.MEDIUM -> Verdict.BE_CAREFUL
            else -> lowVerdict(result)
        }
    }

    /**
     * Findings that only say the lender could not be identified. Alone they do not make the weak heading: on the
     * development sets 90 of 308 LOW results have one, which would make the heading meaningless.
     */
    private val LENDER_ONLY = setOf("NO_LENDER_NAMED", "LENDER_UNVERIFIABLE", "NAMED_APP_NOT_IN_DIRECTORY")

    /** Link findings: when one of these makes the weak heading, the explanation names the link sign. */
    val LINK_SIGNS = setOf("SHORT_LINK", "USERINFO_LINK", "IP_HOST", "ODD_TLD", "PUNYCODE_HOST", "LOOKALIKE_HOST", "PLAIN_HTTP")

    private fun weakSigns(result: RiskResult) = result.findings.filter { it.points > 0 && it.code !in LENDER_ONLY }

    private fun lowVerdict(result: RiskResult) =
        if (weakSigns(result).isEmpty()) Verdict.NO_OBVIOUS_SIGNS else Verdict.WEAK_SIGNALS

    /**
     * For [Verdict.WEAK_SIGNALS] caused by a link sign: that sign's code (the strongest one), so the explanation can
     * say in plain words what is wrong with the link. Null otherwise.
     */
    fun weakLinkSign(result: RiskResult, verdict: Verdict): String? =
        if (verdict != Verdict.WEAK_SIGNALS) null
        else weakSigns(result).filter { it.code in LINK_SIGNS }.maxByOrNull { it.points }?.code

    private val categories: Map<String, ReasonCategory> = mapOf(
        "ADVANCE_FEE" to ReasonCategory.FEE_FIRST, "COMBO_FEE_APK" to ReasonCategory.FEE_FIRST,
        "COMBO_FEE_LINK" to ReasonCategory.FEE_FIRST,
        "APK_LINK" to ReasonCategory.APP_FILE, "APK_FILE_MENTION" to ReasonCategory.APP_FILE,
        "OTP_REQUEST" to ReasonCategory.CODE_OR_PIN, "PIN_REQUEST" to ReasonCategory.CODE_OR_PIN,
        "KYC_PHISH" to ReasonCategory.CODE_OR_PIN,
        "REMOTE_ACCESS" to ReasonCategory.REMOTE_CONTROL,
        "CONTACT_ACCESS" to ReasonCategory.CONTACTS,
        "SHORT_LINK" to ReasonCategory.RISKY_LINK, "IP_HOST" to ReasonCategory.RISKY_LINK,
        "ODD_TLD" to ReasonCategory.RISKY_LINK, "PUNYCODE_HOST" to ReasonCategory.RISKY_LINK,
        "USERINFO_LINK" to ReasonCategory.RISKY_LINK, "LOOKALIKE_HOST" to ReasonCategory.RISKY_LINK,
        "PLAIN_HTTP" to ReasonCategory.RISKY_LINK, "KYC_LINK_UNNAMED" to ReasonCategory.RISKY_LINK,
        "APPROVAL_LINK_UNNAMED" to ReasonCategory.RISKY_LINK,
        "RBI_APPROVED_CLAIM" to ReasonCategory.FALSE_CLAIM, "RBI_REGULATED_CLAIM" to ReasonCategory.FALSE_CLAIM,
        "NO_LENDER_NAMED" to ReasonCategory.LENDER_UNCLEAR, "LENDER_UNVERIFIABLE" to ReasonCategory.LENDER_UNCLEAR,
        "NAMED_APP_NOT_IN_DIRECTORY" to ReasonCategory.LENDER_UNCLEAR,
        "URGENCY" to ReasonCategory.PRESSURE, "INSTANT_HOOK" to ReasonCategory.PRESSURE, "NO_DOCS" to ReasonCategory.PRESSURE,
    )

    /**
     * The single most important reason category for HIGH, MEDIUM and (Day 10) the weak heading: the finding with the
     * most points that has a category (the first one on a tie, in the analyser's order). Null for other verdicts or
     * when none applies.
     */
    fun mainReason(result: RiskResult, verdict: Verdict): ReasonCategory? {
        if (verdict != Verdict.HIGH_RISK && verdict != Verdict.BE_CAREFUL && verdict != Verdict.WEAK_SIGNALS) return null
        val pool = if (verdict == Verdict.WEAK_SIGNALS) weakSigns(result) else result.findings
        return pool.filter { it.points > 0 && it.code in categories }
            .maxByOrNull { it.points }?.let { categories.getValue(it.code) }
    }

    /** The detail view's score line. Never a percentage and never a probability. */
    fun scoreText(template: String, score: Int): String = template.replace("%1\$d", score.coerceIn(0, 100).toString())

    /** "Why this result?" starts closed, so the default view stays short. */
    const val DETAILS_OPEN_BY_DEFAULT = false

    /**
     * Day 11 (E), display only: lender-identity findings whose wording assumes a loan offer. For the two lowest
     * headings ("No obvious warning signs", "Some minor warning signs") the result screen shows a neutral variant
     * instead, because such messages are often repayment reminders or warnings. The finding itself (code, points,
     * explanation) and the score are never changed. NAMED_APP_NOT_IN_DIRECTORY is already neutral ("a signal, not
     * proof") and keeps its wording.
     */
    val NEUTRAL_LENDER_CODES = setOf("NO_LENDER_NAMED", "LENDER_UNVERIFIABLE")

    fun neutralFindingWording(f: Finding, verdict: Verdict): Boolean =
        f.code in NEUTRAL_LENDER_CODES && (verdict == Verdict.NO_OBVIOUS_SIGNS || verdict == Verdict.WEAK_SIGNALS)

    /** HIGH and MEDIUM get the main action button ("What to do now") and one-tap Protection Mode. */
    fun hasMainAction(verdict: Verdict): Boolean = verdict == Verdict.HIGH_RISK || verdict == Verdict.BE_CAREFUL
}
