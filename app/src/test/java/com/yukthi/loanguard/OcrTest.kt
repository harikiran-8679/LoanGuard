package com.yukthi.loanguard

import com.yukthi.loanguard.core.Ocr
import com.yukthi.loanguard.core.OcrLanguage
import com.yukthi.loanguard.core.OcrSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrTest {
    private val english = "Your loan of Rs 50,000 is approved. Pay Rs 999 processing fee now."
    private val hindi = "आपका लोन मंजूर हो गया है। पहले ₹999 फीस भेजें।"

    // ---------------------------------------------------------------- script chooser
    @Test
    fun autoPrefersDevanagariWhenItHasDevanagariLetters() {
        val c = Ocr.choose("Aapka lon ...", hindi, OcrLanguage.AUTO)
        assertEquals(OcrSource.DEVANAGARI, c.source)
        assertEquals(hindi, c.text)
    }

    @Test
    fun autoPrefersLatinForEnglish() {
        val c = Ocr.choose(english, english.replace("o", "0"), OcrLanguage.AUTO)
        assertEquals(OcrSource.LATIN, c.source)
        assertEquals(english, c.text)
    }

    @Test
    fun autoKeepsMixedHindiEnglishWithDevanagari() {
        val mixed = "Loan ready है, GST charge ₹450 first pay करें।"
        assertEquals(OcrSource.DEVANAGARI, Ocr.choose("Loan ready, GST charge 450 first pay", mixed, OcrLanguage.AUTO).source)
    }

    @Test
    fun manualOverrideWins() {
        assertEquals(OcrSource.LATIN, Ocr.choose(english, hindi, OcrLanguage.ENGLISH).source)
        assertEquals(OcrSource.DEVANAGARI, Ocr.choose(english, hindi, OcrLanguage.HINDI).source)
    }

    @Test
    fun missingRecognizerFallsBack() {
        assertEquals(OcrSource.LATIN, Ocr.choose(english, null, OcrLanguage.AUTO).source)
        assertEquals(OcrSource.DEVANAGARI, Ocr.choose(null, hindi, OcrLanguage.AUTO).source)
        assertEquals(OcrSource.DEVANAGARI, Ocr.choose(null, hindi, OcrLanguage.ENGLISH).source)
        assertEquals(OcrSource.NONE, Ocr.choose(null, null, OcrLanguage.AUTO).source)
        assertEquals("", Ocr.choose("", "", OcrLanguage.AUTO).text)
    }

    // ---------------------------------------------------------------- downsample and tiles
    private fun assertWithinBudget(w: Int, h: Int) {
        val p = Ocr.plan(w, h)
        val s = p.sample
        assertEquals("power of two for $w x $h", 0, s and (s - 1))
        for (t in p.tiles) {
            val tw = w.toLong() / s
            val th = (t.last - t.first + 1).toLong() / s
            assertTrue("pixels $w x $h tile $t sample $s", tw * th <= Ocr.MAX_PIXELS)
            assertTrue("width $w x $h sample $s", tw <= Ocr.MAX_SIDE)
            if (p.tiles.size == 1) assertTrue("height $w x $h sample $s", th <= Ocr.MAX_SIDE)
        }
    }

    @Test
    fun planHandlesZeroAndNegative() {
        for ((w, h) in listOf(0 to 0, -5 to 100, 100 to 0, 100 to -1)) {
            assertEquals(Ocr.Plan(1, emptyList()), Ocr.plan(w, h))
        }
    }

    @Test
    fun planKeepsNormalImagesWithinLimits() {
        assertEquals(1, Ocr.plan(1080, 2400).sample)
        assertEquals(2, Ocr.plan(4000, 3000).sample)
        for ((w, h) in listOf(
            1 to 1, 4000 to 3000, 12000 to 9000, 50000 to 50000, 100_000 to 1, Int.MAX_VALUE to Int.MAX_VALUE
        )) assertWithinBudget(w, h)
    }

    @Test
    fun rotatedPhotoIsDecodedWholeWithinLimits() {
        val p = Ocr.plan(1080, 12000, allowTiles = false)
        assertEquals(1, p.tiles.size)
        assertTrue(12000 / p.sample <= Ocr.MAX_SIDE)
        assertTrue((1080L / p.sample) * (12000L / p.sample) <= Ocr.MAX_PIXELS)
    }

    @Test
    fun phoneScreenshotIsOneTile() {
        assertEquals(listOf(0 until 2400), Ocr.plan(1080, 2400).tiles)
        assertEquals(listOf(0 until 1000), Ocr.plan(4000, 1000).tiles)
    }

    @Test
    fun tallScreenshotKeepsItsWidth() {
        // A long chat screenshot stays sharp: it is cut into bands, not shrunk.
        assertEquals(1, Ocr.plan(1080, 12000).sample)
        assertEquals(1, Ocr.plan(1080, 40000).sample)
        for ((w, h) in listOf(1080 to 12000, 1080 to 40000, 1 to 1_000_000_000, 300 to 1_000_000, 8000 to 200_000)) {
            assertWithinBudget(w, h)
        }
    }

    @Test
    fun tallImageTilesCoverEverythingWithOverlap() {
        for ((w, h) in listOf(1080 to 12000, 720 to 2200, 1 to 100_000, 300 to 1_000_000, 1080 to 3241, 1 to Int.MAX_VALUE)) {
            val tiles = Ocr.tiles(w, h)
            assertTrue("$w x $h: ${tiles.size}", tiles.size in 2..Ocr.MAX_TILES)
            assertEquals(0, tiles.first().first)
            assertEquals(h - 1, tiles.last().last)
            for (i in 1 until tiles.size) {
                assertTrue("overlap $w x $h at $i", tiles[i].first <= tiles[i - 1].last)
                assertTrue("progress $w x $h at $i", tiles[i].first > tiles[i - 1].first)
            }
        }
    }

    @Test
    fun joinTilesDropsOverlapLines() {
        val a = "Hello\nPay 500 now\nor we call"
        val b = "or we call\nyour family"
        assertEquals("Hello\nPay 500 now\nor we call\nyour family", Ocr.joinTiles(listOf(a, b)))
        assertEquals("a\nb\nc\nd", Ocr.joinTiles(listOf("a\nb", "c\nd")))
        assertEquals("", Ocr.joinTiles(emptyList()))
        assertEquals("x", Ocr.joinTiles(listOf("", "x", "")))
    }

    // ---------------------------------------------------------------- cleanup
    @Test
    fun cleanKeepsIndicJoinersAndNukta() {
        val zwnj = "क्\u200Cष"
        val zwj = "र्\u200Dय"
        val nukta = "फ़\u093C ज़"
        val telugu = "నీ ఫోటోలు పంపించు"
        for (s in listOf(zwnj, zwj, nukta, telugu, hindi)) assertEquals(s, Ocr.clean(s))
        assertEquals("$zwnj\n$zwj", Ocr.clean("  $zwnj   \r\n$zwj\u0000  \r\n\n\n\n"))
    }

    @Test
    fun cleanTidiesLinesOnly() {
        assertEquals("a\n\nb", Ocr.clean("a\r\n\r\n\r\n\r\nb"))
        assertEquals("one two", Ocr.clean("\u0007one two\u0001"))
        assertEquals("", Ocr.clean("   \n\n  "))
    }

    // ---------------------------------------------------------------- weak OCR
    @Test
    fun weakTextIsFlagged() {
        assertTrue(Ocr.isWeak(""))
        assertTrue(Ocr.isWeak("   "))
        assertTrue(Ocr.isWeak("Hi there"))
        assertTrue(Ocr.isWeak("@#%&*!~^@#%&*!~^ ab |||| // ab"))
        assertTrue(Ocr.isWeak("1234 5678 9999 0000 ₹₹"))
    }

    @Test
    fun normalTextIsNotWeak() {
        assertFalse(Ocr.isWeak(english))
        assertFalse(Ocr.isWeak(hindi))
        assertFalse(Ocr.isWeak("నీ ఫోటోలు పంపించు. అందరికీ చూపిస్తాను."))
    }
}
