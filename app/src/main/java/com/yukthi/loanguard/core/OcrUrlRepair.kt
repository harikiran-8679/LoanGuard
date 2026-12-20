package com.yukthi.loanguard.core

/**
 * Day 10 finding D: a picture can be read with a space inside a link ("https://bit. ly/demo123"). This only SUGGESTS
 * the joined link; the app shows the suggestion and changes the text only when the user taps it, and the user can
 * still edit it before analysing. Nothing is opened or resolved.
 *
 * Offered only in one unambiguous shape: a token that starts with http(s):// or www. and ends in "." right after a
 * letter or digit, one or more spaces, then a lower-case token "[label.]ending" whose ending is one LoanGuard already
 * knows (the bare-site endings of [LinkAnalyzer] and the endings of its shortener hosts), followed by "/", "?", "#"
 * or the end of the text. The joined token must be a whole link for [LinkAnalyzer.isWellFormedUrl]. Exactly one such
 * place may exist; with two or more, nothing is suggested. Only the spaces are removed; path and query stay as read.
 */
object OcrUrlRepair {
    private val head = Regex("(?i)^(https?://|www\\.)\\S*[a-z0-9]\\.$")
    private val tail = Regex("^(?:[a-z0-9-]{1,24}\\.)?([a-z]{2,})([/?#]\\S*)?$")
    private val endings: Set<String> by lazy {
        LinkAnalyzer.siteEndings.toSet() + LinkAnalyzer.shorteners.map { it.substringAfterLast('.') }
    }

    fun suggest(text: String): String? {
        val tokens = Regex("\\S+").findAll(text).toList()
        val fixes = ArrayList<IntRange>()
        for (i in 0 until tokens.size - 1) {
            val a = tokens[i]
            val b = tokens[i + 1]
            val gap = text.substring(a.range.last + 1, b.range.first)
            if (gap.isEmpty() || gap.any { it != ' ' }) continue
            if (!head.matches(a.value)) continue
            val m = tail.matchEntire(b.value) ?: continue
            if (m.groupValues[1] !in endings) continue
            // Without a path, the ending must close the text, so "https://bit. ly demo" is not guessed at.
            if (m.groupValues[2].isEmpty() && i + 1 != tokens.size - 1) continue
            if (!LinkAnalyzer.isWellFormedUrl(a.value + b.value)) continue
            fixes += (a.range.last + 1) until b.range.first
        }
        if (fixes.size != 1) return null
        return text.removeRange(fixes.single())
    }
}
