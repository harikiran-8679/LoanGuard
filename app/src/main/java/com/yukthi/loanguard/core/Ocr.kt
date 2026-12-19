package com.yukthi.loanguard.core

import kotlin.math.max
import kotlin.math.min

/** The language the user picked for reading a screenshot. AUTO runs both recognizers and picks one. */
enum class OcrLanguage { AUTO, ENGLISH, HINDI }

enum class OcrScript { LATIN, DEVANAGARI, TELUGU, OTHER }

/** Which recognizer's text was used. */
enum class OcrSource { LATIN, DEVANAGARI, NONE }

data class OcrChoice(val text: String, val source: OcrSource)

/** Pure helpers for on-device text recognition. No Android imports. */
object Ocr {
    /** Longest side after downsampling (the shorter side for a tall image, which is cut into tiles instead). */
    const val MAX_SIDE = 3000

    /** Pixel budget for one decoded image, about 48 MB as ARGB_8888. */
    const val MAX_PIXELS = 12_000_000L

    /** Height more than this many times the width counts as a tall chat screenshot (a phone screen is about 2.2). */
    const val TALL_RATIO = 3

    const val MAX_TILES = 20

    /** Share of Devanagari letters in the Devanagari result that makes AUTO prefer it. */
    const val DEVANAGARI_SHARE = 0.15

    /** Fewer letters than this is too little text to trust. */
    const val MIN_LETTERS = 12

    fun isTall(width: Int, height: Int): Boolean =
        width > 0 && height > 0 && height.toLong() > width.toLong() * TALL_RATIO

    /** Bands to decode one at a time, in original pixels, and the inSampleSize for each. */
    data class Plan(val sample: Int, val tiles: List<IntRange>)

    /**
     * How to read an image of [width] x [height] (original pixels): the bands [top, bottom) to decode one at a time,
     * and the power-of-two inSampleSize for each. A normal image is one band, its longest side at most [MAX_SIDE].
     * A tall screenshot is cut into overlapping bands and keeps its width up to [MAX_SIDE], so the text stays sharp.
     * Every decoded band stays within [MAX_PIXELS]. Empty for a zero or negative size. With [allowTiles] false (a
     * rotated photo, which is decoded whole) the image is always one band.
     */
    fun plan(width: Int, height: Int, allowTiles: Boolean = true): Plan {
        if (width <= 0 || height <= 0) return Plan(1, emptyList())
        val tiles = if (allowTiles) tiles(width, height) else listOf(0 until height)
        val tallest = tiles.maxOf { it.last - it.first + 1 }
        val tall = tiles.size > 1
        var sample = 1
        while (sample < (1 shl 30)) {
            val w = width.toLong() / sample
            val h = tallest.toLong() / sample
            val side = if (tall) w else maxOf(w, h)
            if (side <= MAX_SIDE && w * h <= MAX_PIXELS) break
            sample *= 2
        }
        return Plan(sample, tiles)
    }

    /** Overlapping vertical bands for a tall image; one band otherwise. In original pixels. */
    fun tiles(width: Int, height: Int): List<IntRange> {
        if (width <= 0 || height <= 0) return emptyList()
        if (!isTall(width, height)) return listOf(0 until height)
        var tile = max(width.toLong() * 2, 400L).coerceAtMost(height.toLong()).toInt()
        while (true) {
            val overlap = max(tile / 12, 1)
            val step = tile - overlap
            val out = ArrayList<IntRange>()
            var top = 0L
            while (true) {
                val bottom = min(top + tile, height.toLong())
                out += top.toInt() until bottom.toInt()
                if (bottom >= height || out.size > MAX_TILES) break
                top += step
            }
            if (out.size <= MAX_TILES) return out
            tile = (tile.toLong() * 5 / 4 + 1).coerceAtMost(height.toLong()).toInt()
        }
    }

    /** Joins the text of tiles in order, dropping lines repeated because tiles overlap. */
    fun joinTiles(parts: List<String>): String {
        val lines = ArrayList<String>()
        for (part in parts) {
            val next = part.lines().filter { it.isNotBlank() }
            var drop = 0
            for (k in min(5, min(lines.size, next.size)) downTo 1) {
                val tail = lines.subList(lines.size - k, lines.size).map { it.trim() }
                if (tail == next.subList(0, k).map { it.trim() }) {
                    drop = k
                    break
                }
            }
            lines += next.drop(drop)
        }
        return lines.joinToString("\n")
    }

    /**
     * Tidies recognizer output without changing any letter: line ends, control characters, trailing spaces and runs
     * of blank lines. Zero-width joiners (U+200C, U+200D) and the nukta (U+093C) are kept, because the Indic rules
     * depend on them.
     */
    fun clean(raw: String): String =
        raw.replace("\r\n", "\n").replace('\r', '\n')
            .filter { it == '\n' || it == '\t' || !it.isISOControl() }
            .lines().joinToString("\n") { it.trimEnd() }
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()

    fun script(codePoint: Int): OcrScript = when (Character.UnicodeScript.of(codePoint)) {
        Character.UnicodeScript.LATIN -> OcrScript.LATIN
        Character.UnicodeScript.DEVANAGARI -> OcrScript.DEVANAGARI
        Character.UnicodeScript.TELUGU -> OcrScript.TELUGU
        else -> OcrScript.OTHER
    }

    private fun letterLike(codePoint: Int): Boolean = Character.isLetter(codePoint) ||
        Character.getType(codePoint).let {
            it == Character.NON_SPACING_MARK.toInt() || it == Character.COMBINING_SPACING_MARK.toInt()
        }

    /** Letters (and vowel signs) per script. */
    fun scriptCounts(text: String): Map<OcrScript, Int> {
        val counts = HashMap<OcrScript, Int>()
        text.codePoints().forEach { cp -> if (letterLike(cp)) counts.merge(script(cp), 1, Int::plus) }
        return counts
    }

    /** Picks the recognizer output to show. A null input means that recognizer was not run or failed. */
    fun choose(latin: String?, devanagari: String?, language: OcrLanguage): OcrChoice {
        fun latinChoice() = latin?.let { OcrChoice(it, OcrSource.LATIN) }
        fun devaChoice() = devanagari?.let { OcrChoice(it, OcrSource.DEVANAGARI) }
        val none = OcrChoice("", OcrSource.NONE)
        return when (language) {
            OcrLanguage.ENGLISH -> latinChoice() ?: devaChoice() ?: none
            OcrLanguage.HINDI -> devaChoice() ?: latinChoice() ?: none
            OcrLanguage.AUTO -> {
                if (devanagari == null) return latinChoice() ?: none
                if (latin == null) return devaChoice() ?: none
                val counts = scriptCounts(devanagari)
                val total = counts.values.sum()
                val deva = counts[OcrScript.DEVANAGARI] ?: 0
                when {
                    total > 0 && deva.toDouble() / total >= DEVANAGARI_SHARE -> devaChoice()!!
                    latin.isNotBlank() -> latinChoice()!!
                    devanagari.isNotBlank() -> devaChoice()!!
                    else -> latinChoice()!!
                }
            }
        }
    }

    /** True when the text is empty, very short, or mostly symbols: the user should check it before analysing. */
    fun isWeak(text: String): Boolean {
        var letters = 0
        var counted = 0
        text.codePoints().forEach { cp ->
            if (Character.isWhitespace(cp) || Character.isDigit(cp)) return@forEach
            counted++
            if (letterLike(cp)) letters++
        }
        if (letters < MIN_LETTERS) return true
        return letters.toDouble() / counted < 0.5
    }
}
