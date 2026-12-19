package com.yukthi.loanguard.core

/**
 * Day 8 D1: what the default (short) result view shows. Display only: it reads a [RiskResult] and never changes a
 * level, score or finding, so it is not part of detection.
 */
enum class Verdict {
    /** Replaces "Low risk" in the headline. Never a safety guarantee; the line below says so. */
    NO_OBVIOUS_SIGNS,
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
        ResultView.OCR_NO_SIGNS -> Verdict.NO_OBVIOUS_SIGNS
        ResultView.NORMAL, ResultView.OCR_WITH_NOTE -> when {
            !result.loanRelated -> Verdict.NO_OBVIOUS_SIGNS
            result.level == RiskLevel.HIGH -> Verdict.HIGH_RISK
            result.level == RiskLevel.MEDIUM -> Verdict.BE_CAREFUL
            else -> Verdict.NO_OBVIOUS_SIGNS
        }
    }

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
     * The single most important reason category for HIGH and MEDIUM: the finding with the most points that has a
     * category (the first one on a tie, in the analyser's order). Null for other verdicts or when none applies.
     */
    fun mainReason(result: RiskResult, verdict: Verdict): ReasonCategory? {
        if (verdict != Verdict.HIGH_RISK && verdict != Verdict.BE_CAREFUL) return null
        return result.findings.filter { it.points > 0 && it.code in categories }
            .maxByOrNull { it.points }?.let { categories.getValue(it.code) }
    }

    /** The detail view's score line. Never a percentage and never a probability. */
    fun scoreText(template: String, score: Int): String = template.replace("%1\$d", score.coerceIn(0, 100).toString())

    /** "Why this result?" starts closed, so the default view stays short. */
    const val DETAILS_OPEN_BY_DEFAULT = false

    /** HIGH and MEDIUM get the main action button ("What to do now") and one-tap Protection Mode. */
    fun hasMainAction(verdict: Verdict): Boolean = verdict == Verdict.HIGH_RISK || verdict == Verdict.BE_CAREFUL
}
