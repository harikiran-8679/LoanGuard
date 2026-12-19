package com.yukthi.loanguard

import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.googlecode.tesseract.android.TessBaseAPI
import com.yukthi.loanguard.core.LinkAnalyzer
import com.yukthi.loanguard.core.ThreatClassifier
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.text.Normalizer

/**
 * Phase 5 evaluation: Tesseract with the bundled tessdata_fast Telugu model on the 12 team-written samples in
 * tools/ocr_samples/telugu. Logs metrics only (tag LG_TEOCR): time, character error rate, and whether the OCR text
 * gives the same Link Guard level and the same threat decision as the text that was drawn. The test records; it does
 * not decide whether Telugu OCR ships.
 */
@RunWith(AndroidJUnit4::class)
class TeluguOcrEvalTest {
    private fun norm(s: String) = Normalizer.normalize(s, Normalizer.Form.NFC).filterNot { it.isWhitespace() }

    private fun distance(a: String, b: String): Int {
        val x = a.codePoints().toArray()
        val y = b.codePoints().toArray()
        var prev = IntArray(y.size + 1) { it }
        for (i in 1..x.size) {
            val cur = IntArray(y.size + 1)
            cur[0] = i
            for (j in 1..y.size) {
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (x[i - 1] == y[j - 1]) 0 else 1)
            }
            prev = cur
        }
        return prev[y.size]
    }

    @Test
    fun telugu12() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext
        val tests = instrumentation.context
        val dir = File(app.cacheDir, "tess_eval")
        File(dir, "tessdata").mkdirs()
        for (model in listOf("tel", "eng")) {
            app.assets.open("tessdata/$model.traineddata").use { input ->
                File(dir, "tessdata/$model.traineddata").outputStream().use { input.copyTo(it) }
            }
        }
        val languages = InstrumentationRegistry.getArguments().getString("langs") ?: "tel"
        val truth = tests.assets.open("telugu/truth.tsv").bufferedReader().readLines().filter { it.isNotBlank() }
            .map { it.substringBefore('\t') to it.substringAfter('\t').replace("\\n", "\n") }

        val api = TessBaseAPI()
        val initStart = SystemClock.elapsedRealtime()
        assertTrue("Tesseract init failed", api.init(dir.absolutePath, languages, TessBaseAPI.OEM_LSTM_ONLY))
        Log.i("LG_TEOCR", "langs=$languages init_ms=${SystemClock.elapsedRealtime() - initStart}")
        var usable = 0
        var sameLevel = 0
        var sameThreat = 0
        try {
            for ((name, text) in truth) {
                val bitmap = tests.assets.open("telugu/$name").use { BitmapFactory.decodeStream(it) }
                val start = SystemClock.elapsedRealtime()
                api.setImage(bitmap)
                val read = api.utF8Text.orEmpty()
                val ms = SystemClock.elapsedRealtime() - start
                bitmap.recycle()
                val cer = distance(norm(text), norm(read)).toDouble() / norm(text).codePoints().count()
                val levelTruth = LinkAnalyzer.analyze(text).level
                val levelRead = LinkAnalyzer.analyze(read).level
                val threatTruth = ThreatClassifier.classify(text).isThreat
                val threatRead = ThreatClassifier.classify(read).isThreat
                val same = levelTruth == levelRead && threatTruth == threatRead
                if (levelTruth == levelRead) sameLevel++
                if (threatTruth == threatRead) sameThreat++
                if (same) usable++
                Log.i(
                    "LG_TEOCR",
                    "$name ms=$ms cer=${"%.3f".format(cer)} level=$levelTruth/$levelRead threat=$threatTruth/$threatRead same=$same"
                )
            }
        } finally {
            api.recycle()
            dir.deleteRecursively()
        }
        Log.i("LG_TEOCR", "summary samples=${truth.size} same_outcome=$usable same_level=$sameLevel same_threat=$sameThreat")
    }
}
