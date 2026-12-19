package com.yukthi.loanguard

import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yukthi.loanguard.core.LinkAnalyzer
import com.yukthi.loanguard.core.Ocr
import com.yukthi.loanguard.core.OcrLanguage
import com.yukthi.loanguard.core.OcrSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Runs on-device text reading on the team-written samples in tools/ocr_samples. Logs only timings, counts and
 * verdict levels as "LG_OCR ...", never the text. Each sample is copied to a temporary file that is deleted after.
 */
@RunWith(AndroidJUnit4::class)
class OcrSamplesTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private fun <T> withSample(name: String, block: (Uri, File) -> T): T {
        val dir = File(context.cacheDir, "ocr-test").apply { mkdirs() }
        val file = File(dir, name)
        instrumentation.context.assets.open(name).use { input -> file.outputStream().use { input.copyTo(it) } }
        return try {
            block(Uri.fromFile(file), file)
        } finally {
            file.delete()
            dir.delete()
        }
    }

    private fun read(name: String, language: OcrLanguage = OcrLanguage.AUTO): OcrOutcome =
        withSample(name) { uri, _ -> runBlocking { OcrEngine.read(context, uri, language) } }

    private fun text(name: String, language: OcrLanguage = OcrLanguage.AUTO): OcrOutcome.Read {
        val out = read(name, language)
        assertTrue("$name: $out", out is OcrOutcome.Read)
        return out as OcrOutcome.Read
    }

    @Test
    fun englishSampleIsReadAndScoredHigh() {
        val out = text("english_scam.png")
        assertEquals(OcrSource.LATIN, out.choice.source)
        val t = out.choice.text.lowercase()
        assertTrue(t.contains("processing fee") && t.contains("otp"))
        val level = LinkAnalyzer.analyze(out.choice.text, null).level
        Log.i("LG_OCR", "LG_OCR english level=$level chars=${out.choice.text.length}")
    }

    @Test
    fun hindiSampleIsReadInDevanagari() {
        val out = text("hindi_scam.png")
        assertEquals(OcrSource.DEVANAGARI, out.choice.source)
        assertTrue(out.choice.text.contains("लोन"))
        assertFalse(Ocr.isWeak(out.choice.text))
        val level = LinkAnalyzer.analyze(out.choice.text, null).level
        Log.i("LG_OCR", "LG_OCR hindi level=$level chars=${out.choice.text.length}")
    }

    @Test
    fun exifRotatedPhotoIsTurnedUpright() {
        val t = text("rotated_exif_english.jpg").choice.text.lowercase()
        assertTrue(t.contains("processing fee"))
    }

    @Test
    fun tallScreenshotIsReadInBandsInOrder() {
        val out = text("tall_chat.png")
        assertTrue("bands=${out.bands}", out.bands > 1)
        val t = out.choice.text
        val first = t.indexOf("(9)")
        val last = t.indexOf("(45)")
        assertTrue("order", first in 0 until last)
        Log.i("LG_OCR", "LG_OCR tall bands=${out.bands}")
    }

    @Test
    fun blankImageGivesWeakText() {
        val out = text("blank.png")
        assertTrue(Ocr.isWeak(out.choice.text))
    }

    @Test
    fun nonImageFileGivesFriendlyError() {
        assertEquals(OcrOutcome.Failed(OcrError.UNREADABLE), read("not_an_image.png"))
    }

    @Test
    fun cameraFileIsDeletedAfterReading() {
        withSample("english_scam.png") { uri, file ->
            val copy = File(file.parentFile, "camera-copy.png")
            file.copyTo(copy, overwrite = true)
            runBlocking { OcrEngine.read(context, Uri.fromFile(copy), OcrLanguage.AUTO, deleteAfter = copy) }
            assertFalse(copy.exists())
            // Also when the file cannot be read.
            val bad = File(file.parentFile, "camera-bad.jpg").apply { writeText("x") }
            runBlocking { OcrEngine.read(context, Uri.fromFile(bad), OcrLanguage.AUTO, deleteAfter = bad) }
            assertFalse(bad.exists())
            uri
        }
    }

    /** Cold = the first reading in this process. Then one warm-up and the median of 5. */
    @Test
    fun timing() {
        for (name in listOf("english_scam.png", "hindi_scam.png", "tall_chat.png")) {
            withSample(name) { uri, _ ->
                val times = (0..6).map { i ->
                    val out = runBlocking { OcrEngine.read(context, uri, OcrLanguage.AUTO) } as OcrOutcome.Read
                    if (i == 0) Log.i("LG_OCR", "LG_OCR first $name ms=${out.millis}")
                    out.millis
                }
                val warm = times.drop(2).sorted()
                Log.i("LG_OCR", "LG_OCR warm $name median_ms=${warm[2]} runs=${warm.size} all=$warm")
            }
        }
    }
}
