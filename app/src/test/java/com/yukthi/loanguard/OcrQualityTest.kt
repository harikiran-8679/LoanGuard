package com.yukthi.loanguard

import com.yukthi.loanguard.core.Ocr
import com.yukthi.loanguard.core.OcrLanguage
import com.yukthi.loanguard.core.OcrQuality
import com.yukthi.loanguard.core.OcrQualityLevel
import com.yukthi.loanguard.core.OcrQualityReason
import com.yukthi.loanguard.core.OcrSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * OCR trust gate on fixtures: raw ML Kit output (bundled Latin and Devanagari recognizers, emulator Pixel 8 API 37)
 * for team-written renders in tools/ocr_samples, written by OcrFixtureDumpTest. Thresholds were tuned on this
 * small team-made set; real-world reliability is unknown.
 */
class OcrQualityTest {
    data class Fixture(val name: String, val latin: String, val deva: String, val latinConf: List<Float>, val devaConf: List<Float>) {
        val auto get() = Ocr.choose(latin, deva, OcrLanguage.AUTO)
        val autoConf get() = if (auto.source == OcrSource.DEVANAGARI) devaConf else latinConf
        fun level() = OcrQuality.assess(auto.text, autoConf, auto.source == OcrSource.DEVANAGARI).level
    }

    private fun dir(name: String) = File(javaClass.classLoader!!.getResource("ocr/$name")!!.toURI())

    private fun load(group: String): List<Fixture> = dir(group).listFiles()!!
        .filter { it.name.endsWith(".conf.tsv") }.sortedBy { it.name }.map { conf ->
            val base = conf.name.removeSuffix(".conf.tsv")
            val c = conf.readLines().filter { it.isNotBlank() }.associate { line ->
                val (k, v) = line.split('\t', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
                k to v.split(',').mapNotNull { it.trim().toFloatOrNull() }
            }
            fun txt(tag: String) = File(conf.parentFile, "$base.$tag.txt").takeIf { it.exists() }?.readText() ?: ""
            Fixture(base, txt("latin"), txt("deva"), c["latin"].orEmpty(), c["deva"].orEmpty())
        }

    @Test
    fun userDeviceTeluguRegressionIsNotGood() {
        // The exact text LoanGuard showed for the user's real Telugu loan-scam screenshot (redacted by the user).
        val text = File(javaClass.classLoader!!.getResource("ocr/user_device_telugu_ocr_output.txt")!!.toURI()).readText()
        val a = OcrQuality.assess(text)
        assertNotEquals("user-device regression must not be GOOD: ${a.reasons}", OcrQualityLevel.GOOD, a.level)
        // Same with the line ending variants a copy can add, and when the user trims it.
        assertNotEquals(OcrQualityLevel.GOOD, OcrQuality.assess(text.replace("\n", "\r\n")).level)
        assertNotEquals(OcrQualityLevel.GOOD, OcrQuality.assess(text.trim()).level)
        println("OCRGATE user-device level=${a.level} reasons=${a.reasons}")
    }

    @Test
    fun teluguGarbageIsNotGood() {
        val fx = load("telugu_garbage")
        assertEquals(12, fx.size)
        val good = fx.filter { it.level() == OcrQualityLevel.GOOD }.map { it.name }
        // Each recognizer on its own too (the user can choose English or Hindi for a Telugu image).
        val latinGood = fx.filter { OcrQuality.assess(it.latin, it.latinConf).isGood }.map { it.name }
        val devaGood = fx.filter { OcrQuality.assess(it.deva, it.devaConf, true).isGood }.map { it.name }
        println("OCRGATE telugu notGood=${12 - good.size}/12 good=$good latinGood=$latinGood devaGood=$devaGood")
        println("OCRGATE telugu levels " + fx.joinToString { "${it.name}=${it.level()}" })
        assertTrue("Telugu garbage GOOD: $good", good.size <= 1)
        assertTrue("Latin-only GOOD: $latinGood", latinGood.size <= 1)
        assertTrue("Devanagari-only GOOD: $devaGood", devaGood.size <= 1)
    }

    @Test
    fun cleanEnglishAndHindiAreGood() {
        val fx = load("clean")
        assertEquals(10, fx.size)
        for (f in fx) {
            val a = OcrQuality.assess(f.auto.text, f.autoConf, f.auto.source == OcrSource.DEVANAGARI)
            assertEquals("${f.name}: ${a.reasons}", OcrQualityLevel.GOOD, a.level)
        }
    }

    /** Character error rate of [got] against [want] (edit distance / length of want). */
    private fun cer(got: String, want: String): Double {
        val a = got.replace(Regex("\\s+"), " ").trim()
        val b = want.replace(Regex("\\s+"), " ").trim()
        if (b.isEmpty()) return if (a.isEmpty()) 0.0 else 1.0
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) {
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            prev = cur
        }
        return prev[b.length].toDouble() / b.length
    }

    @Test
    fun degradedVariants() {
        val clean = load("clean").associateBy { it.name }
        val fx = load("degraded")
        assertEquals(45, fx.size)
        val counts = HashMap<OcrQualityLevel, Int>()
        var garbled = 0
        val dangerous = ArrayList<String>()
        for (f in fx) {
            val level = f.level()
            counts.merge(level, 1, Int::plus)
            val ref = clean.getValue(f.name.substringBefore("__")).auto.text
            if (cer(f.auto.text, ref) > 0.2) {
                garbled++
                if (level == OcrQualityLevel.GOOD) dangerous += f.name
            }
        }
        println(
            "OCRGATE degraded en/hi total=${fx.size} GOOD=${counts[OcrQualityLevel.GOOD] ?: 0} " +
                "DOUBTFUL=${counts[OcrQualityLevel.DOUBTFUL] ?: 0} UNREADABLE=${counts[OcrQualityLevel.UNREADABLE] ?: 0} " +
                "garbled(CER>0.2)=$garbled garbledGOOD=$dangerous"
        )
        println("OCRGATE degraded levels " + fx.joinToString { "${it.name}=${it.level()}" })
        assertTrue("garbled text classified GOOD: $dangerous", dangerous.isEmpty())

        val te = load("degraded_te")
        assertEquals(60, te.size)
        val teGood = te.filter { it.level() == OcrQualityLevel.GOOD }.map { it.name }
        val teLatinGood = te.filter { OcrQuality.assess(it.latin, it.latinConf).isGood }.map { it.name }
        println("OCRGATE degraded telugu total=60 GOOD(auto)=${teGood.size} $teGood GOOD(latin only)=${teLatinGood.size} $teLatinGood")
        assertTrue("degraded Telugu GOOD: $teGood", teGood.isEmpty())
        assertTrue("degraded Telugu GOOD (Latin only): $teLatinGood", teLatinGood.isEmpty())
    }

    @Test
    fun simpleCases() {
        assertEquals(OcrQualityLevel.UNREADABLE, OcrQuality.assess("").level)
        assertEquals(OcrQualityLevel.UNREADABLE, OcrQuality.assess("   \n ").level)
        assertEquals(OcrQualityLevel.UNREADABLE, OcrQuality.assess("2:46 PM\nMessage\n₹5,000").level)
        assertTrue(OcrQualityReason.NUMBERS_AND_UI_ONLY in OcrQuality.assess("2:46 PM\nMessage").reasons)
        // Typed text in the three languages is GOOD.
        assertEquals(OcrQualityLevel.GOOD, OcrQuality.assess("Pay Rs 999 processing fee today to release your loan").level)
        assertEquals(OcrQualityLevel.GOOD, OcrQuality.assess("आज रात तक पूरा पैसा जमा करो नहीं तो घर आ जाएंगे").level)
        assertEquals(OcrQualityLevel.GOOD, OcrQuality.assess("పోలీస్ కేసు పెడతాం. మీ ఇంటికి వస్తాం.").level)
        assertEquals(OcrQualityLevel.GOOD, OcrQuality.assess("paisa abhi bhejo warna ghar aa jayenge police case karenge").level)
        // A short real message needs the extra tap, but is not UNREADABLE.
        assertEquals(OcrQualityLevel.DOUBTFUL, OcrQuality.assess("ok see you").level)
        // Low recognizer confidence alone makes clean-looking text DOUBTFUL.
        val a = OcrQuality.assess("Pay Rs 999 processing fee today to release your loan", listOf(0.3f, 0.4f))
        assertEquals(OcrQualityLevel.DOUBTFUL, a.level)
        assertTrue(OcrQualityReason.LOW_CONFIDENCE in a.reasons)
    }

    /** Typed messages (the Day-3 team-written dev set, all languages) must never be UNREADABLE. */
    @Test
    fun typedDevMessagesAreNeverUnreadable() {
        val lines = File(javaClass.classLoader!!.getResource("eval/dev.tsv")!!.toURI()).readLines()
            .filter { it.isNotBlank() && !it.startsWith("#") }.map { it.split('\t')[3] }
        val levels = lines.map { OcrQuality.assess(it).level }
        val unreadable = lines.filterIndexed { i, _ -> levels[i] == OcrQualityLevel.UNREADABLE }
        println("OCRGATE typed dev total=${lines.size} GOOD=${levels.count { it == OcrQualityLevel.GOOD }} " +
            "DOUBTFUL=${levels.count { it == OcrQualityLevel.DOUBTFUL }} UNREADABLE=${unreadable.size}")
        assertTrue("typed text UNREADABLE: ${unreadable.size}", unreadable.isEmpty())
    }
}
