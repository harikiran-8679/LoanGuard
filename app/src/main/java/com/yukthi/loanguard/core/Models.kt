package com.yukthi.loanguard.core

import java.text.Normalizer

enum class RiskLevel { LOW, MEDIUM, HIGH }

/**
 * One explainable reason behind a risk score. points = 0 means informational only.
 * [explanation] is the English text. [args] are the values inside it (a host, a name), so the app can show the same
 * reason in another language from [code] and [args]. They never change the score.
 */
data class Finding(val code: String, val points: Int, val explanation: String, val args: List<String> = emptyList())

/**
 * loanRelated = false means the text had no loan offer and no risk signal at all,
 * so the UI should say "not a loan message" instead of showing a risk verdict.
 */
data class RiskResult(
    val score: Int,
    val level: RiskLevel,
    val findings: List<Finding>,
    val loanRelated: Boolean = true
) {
    companion object {
        fun from(findings: List<Finding>, loanRelated: Boolean = true): RiskResult {
            val score = findings.sumOf { it.points }.coerceIn(0, 100)
            val level = when {
                score >= 60 -> RiskLevel.HIGH
                score >= 20 -> RiskLevel.MEDIUM
                else -> RiskLevel.LOW
            }
            return RiskResult(score, level, findings.sortedByDescending { it.points }, loanRelated)
        }
    }
}

/** Shared text helpers: lower-case, keep letters/marks/digits of every script, everything else becomes one space. */
object TextNorm {
    private val nonWord = Regex("[^\\p{L}\\p{M}\\p{N}]+")

    // Zero-width characters can hide inside a word; NFKC turns full-width letters into ordinary ones.
    private val zeroWidth = Regex("[\\u00AD\\u200B-\\u200D\\u2060\\uFEFF]")

    fun clean(s: String): String = zeroWidth.replace(Normalizer.normalize(s, Normalizer.Form.NFKC), "")

    fun normalize(s: String): String = " " + nonWord.replace(clean(s).lowercase(), " ").trim() + " "

    fun tokens(s: String): Set<String> =
        normalize(s).trim().split(' ').filter { it.isNotEmpty() }.toSet()

    /**
     * ASCII phrases must match whole words. Indic-script phrases match as substrings,
     * because Telugu/Hindi attach suffixes directly to words.
     */
    fun containsPhrase(normalizedText: String, phrase: String): Boolean {
        val p = normalize(phrase).trim()
        if (p.isEmpty()) return false
        val ascii = p.all { it.code < 128 }
        return if (ascii) normalizedText.contains(" $p ") else normalizedText.contains(p)
    }
}
