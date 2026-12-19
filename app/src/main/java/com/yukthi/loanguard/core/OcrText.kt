package com.yukthi.loanguard.core

/**
 * Day 8 (device report): the text LoanGuard ANALYSES when it was read from a picture. The text the person sees, edits
 * and saves is never changed; this only undoes two things the recognizer does that typed text never has.
 *
 * 1. Line wrap. ML Kit puts a line break wherever the picture wrapped the text, so "Pay a 750 release charge" and
 *    "before receiving the funds." arrive as two lines, and every sentence rule treats them as two sentences. A single
 *    line break after a line that does not end a sentence is joined with a space. A blank line, and a line ending in
 *    . ! ? : or the Devanagari danda, stays a break, so separate messages are not merged across an empty line.
 * 2. The rupee sign read as Devanagari "श" ("श350", "श्350"). No Hindi word is that letter glued to digits, so it is
 *    read back as "₹" only there: the letter must stand alone (no letter or sign before it) and touch a digit.
 *
 * Measured on emulator renders of team-written messages (tools/ocr_samples/fee), not on real screenshots.
 */
object OcrText {
    private val softWrap = Regex("(?<=[^\\n.!?:\u0964|])[ \\t]*\\n(?=[ \\t]*\\S)")
    private val rupeeAsSha = Regex("(?<![\\p{L}\\p{M}\\p{N}])\u0936\u094D?(?=\\d)")

    fun forAnalysis(ocrText: String): String = rupeeAsSha.replace(softWrap.replace(ocrText, " "), "\u20B9")
}
