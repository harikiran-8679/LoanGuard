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

    private const val MAX_LENGTH = 200
    private const val MAX_FRAGMENTS = 8
    private val urlSafe = Regex("^[A-Za-z0-9._~:/?#\\[\\]@!$&'()*+,;=%-]+$")
    private val linkStart = Regex("(?i)https?://(?:www\\.)?|www\\.")
    private const val CONNECTORS = "./-_=?&#:%+~@"

    /**
     * Day 11 (C): the vivo read "https://bit . ly/ demo1 23", with several spaces, which [suggest] does not cover.
     * Offered only when the WHOLE recognised text is one link candidate: it starts with the only "http(s)://" or
     * "www." in it, has 2 to [MAX_FRAGMENTS] fragments and at most [MAX_LENGTH] characters, every fragment uses only
     * characters allowed in a link, and no fragment looks like an ordinary word (letters only, not right after a
     * ".", "/" or similar, or a capitalised word). The candidate is the text with all whitespace removed; it must be a
     * whole link for [LinkAnalyzer.isWellFormedUrl] whose host ends in an ending LoanGuard already knows. Returns null
     * otherwise. A suggestion only: the user sees it, taps to use it, and can still edit it. Nothing is opened.
     */
    fun suggestJoined(text: String): String? {
        val t = text.trim()
        if (t.isEmpty() || t.length > MAX_LENGTH) return null
        val parts = t.split(Regex("\\s+"))
        if (parts.size < 2 || parts.size > MAX_FRAGMENTS) return null
        if (parts.any { !urlSafe.matches(it) }) return null
        val starts = linkStart.findAll(t).toList()
        if (starts.size != 1 || starts[0].range.first != 0) return null
        for (i in 1 until parts.size) {
            val p = parts[i]
            if (p.length < 2 || !p.all { it.isLetter() }) continue
            val word = parts[i - 1].last() !in CONNECTORS
            val capitalised = p[0].isUpperCase() && p.drop(1).all { it.isLowerCase() }
            if (word || capitalised) return null
        }
        val joined = parts.joinToString("")
        if (joined == text || linkStart.findAll(joined).count() != 1) return null
        if (joined.trimEnd('.', ',', ')', ';', '!', '?', ']') != joined || !LinkAnalyzer.isWellFormedUrl(joined)) return null
        return if (UrlParts.parse(joined).host.substringAfterLast('.') in endings) joined else null
    }
}
