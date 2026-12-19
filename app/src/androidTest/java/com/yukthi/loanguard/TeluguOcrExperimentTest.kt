package com.yukthi.loanguard

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Rect
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.googlecode.tesseract.android.TessBaseAPI
import com.yukthi.loanguard.core.LinkAnalyzer
import com.yukthi.loanguard.core.OcrQuality
import com.yukthi.loanguard.core.OcrQualityLevel
import com.yukthi.loanguard.core.RiskLevel
import com.yukthi.loanguard.core.ThreatClassifier
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Day 7 O1: Telugu OCR experiment with Tesseract on team-written renders. EMULATOR ONLY (needs `-e o1 true`).
 * Arguments: set (tuning | untuned), model (fast | best), langs (tel | tel+eng | eng+tel), psm (3 | 4 | 6 | 11),
 * pre (comma list: gray, inv, up2, stretch, otsu, adaptive, deskew, denoise), route (none | line).
 * Writes one TSV of metrics per run into the app's external files folder (`o1/`) and logs a one-line summary
 * (tag LG_O1). The OCR text itself is never logged or written.
 * Outcome = same Link Guard level AND same threat decision as the drawn text. "Dangerous" = the drawn text is flagged
 * (MEDIUM/HIGH or a threat) but the OCR text passes the M1 gate as GOOD and is neither.
 */
@RunWith(AndroidJUnit4::class)
class TeluguOcrExperimentTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private val tests = instrumentation.context
    private val args = InstrumentationRegistry.getArguments()

    private fun norm(s: String) = Normalizer.normalize(s, Normalizer.Form.NFC).filterNot { it.isWhitespace() }

    private fun distance(a: String, b: String): Int {
        val x = a.codePoints().toArray()
        val y = b.codePoints().toArray()
        var prev = IntArray(y.size + 1) { it }
        for (i in 1..x.size) {
            val cur = IntArray(y.size + 1)
            cur[0] = i
            for (j in 1..y.size) cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (x[i - 1] == y[j - 1]) 0 else 1)
            prev = cur
        }
        return prev[y.size]
    }

    // ------------------------------------------------------------------ preprocessing (one step at a time)

    private fun gray(src: Bitmap): IntArray {
        val px = IntArray(src.width * src.height)
        src.getPixels(px, 0, src.width, 0, 0, src.width, src.height)
        for (i in px.indices) {
            val c = px[i]
            px[i] = (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)).roundToInt()
        }
        return px
    }

    private fun toBitmap(g: IntArray, w: Int, h: Int): Bitmap {
        val px = IntArray(g.size) { val v = g[it].coerceIn(0, 255); Color.rgb(v, v, v) }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun otsu(g: IntArray): Int {
        val hist = IntArray(256)
        g.forEach { hist[it.coerceIn(0, 255)]++ }
        val total = g.size
        var sum = 0.0
        for (i in 0..255) sum += i * hist[i].toDouble()
        var sumB = 0.0
        var wB = 0
        var best = 0.0
        var threshold = 127
        for (t in 0..255) {
            wB += hist[t]
            if (wB == 0) continue
            val wF = total - wB
            if (wF == 0) break
            sumB += t * hist[t].toDouble()
            val mB = sumB / wB
            val mF = (sum - sumB) / wF
            val between = wB.toDouble() * wF * (mB - mF) * (mB - mF)
            if (between > best) { best = between; threshold = t }
        }
        return threshold
    }

    private fun preprocess(input: Bitmap, steps: List<String>): Bitmap {
        var bmp = input
        var w = bmp.width
        var h = bmp.height
        var g: IntArray? = null
        fun grayNow(): IntArray = g ?: gray(bmp).also { g = it }
        for (step in steps) {
            when (step) {
                "gray" -> grayNow()
                "inv" -> { // white text on a dark background becomes dark on light
                    val a = grayNow()
                    if (a.average() < 128) for (i in a.indices) a[i] = 255 - a[i]
                }
                "up2" -> if (w < 1600) {
                    val cur = g?.let { toBitmap(it, w, h) } ?: bmp
                    bmp = Bitmap.createScaledBitmap(cur, w * 2, h * 2, true)
                    w *= 2; h *= 2
                    g = if (g != null) gray(bmp) else null
                }
                "stretch" -> {
                    val a = grayNow()
                    val sorted = a.copyOf().also { it.sort() }
                    val lo = sorted[(sorted.size * 0.02).toInt()]
                    val hi = sorted[min(sorted.size - 1, (sorted.size * 0.98).toInt())]
                    if (hi > lo) for (i in a.indices) a[i] = ((a[i] - lo) * 255 / (hi - lo)).coerceIn(0, 255)
                }
                "otsu" -> {
                    val a = grayNow()
                    val t = otsu(a)
                    for (i in a.indices) a[i] = if (a[i] > t) 255 else 0
                }
                "adaptive" -> {
                    val a = grayNow()
                    val integral = LongArray((w + 1) * (h + 1))
                    for (y in 0 until h) {
                        var row = 0L
                        for (x in 0 until w) {
                            row += a[y * w + x]
                            integral[(y + 1) * (w + 1) + x + 1] = integral[y * (w + 1) + x + 1] + row
                        }
                    }
                    val r = 15
                    val out = IntArray(a.size)
                    for (y in 0 until h) for (x in 0 until w) {
                        val x0 = max(0, x - r); val x1 = min(w - 1, x + r); val y0 = max(0, y - r); val y1 = min(h - 1, y + r)
                        val s = integral[(y1 + 1) * (w + 1) + x1 + 1] - integral[y0 * (w + 1) + x1 + 1] -
                            integral[(y1 + 1) * (w + 1) + x0] + integral[y0 * (w + 1) + x0]
                        val mean = s.toDouble() / ((x1 - x0 + 1) * (y1 - y0 + 1))
                        out[y * w + x] = if (a[y * w + x] > mean - 10) 255 else 0
                    }
                    g = out
                }
                "denoise" -> {
                    val a = grayNow()
                    val out = a.copyOf()
                    val win = IntArray(9)
                    for (y in 1 until h - 1) for (x in 1 until w - 1) {
                        var k = 0
                        for (dy in -1..1) for (dx in -1..1) win[k++] = a[(y + dy) * w + x + dx]
                        win.sort(); out[y * w + x] = win[4]
                    }
                    g = out
                }
                "deskew" -> {
                    // Projection-profile search over -5..5 degrees on a small dark-pixel map.
                    val a = grayNow()
                    val t = otsu(a)
                    val step = max(1, w / 400)
                    var bestAngle = 0.0
                    var bestScore = -1.0
                    var angle = -5.0
                    while (angle <= 5.0) {
                        val rad = Math.toRadians(angle)
                        val rows = HashMap<Int, Int>()
                        for (y in 0 until h step step) for (x in 0 until w step step) {
                            if (a[y * w + x] < t) {
                                val ry = (y * kotlin.math.cos(rad) - x * kotlin.math.sin(rad)).roundToInt() / step
                                rows.merge(ry, 1, Int::plus)
                            }
                        }
                        val score = rows.values.sumOf { it.toDouble() * it }
                        if (score > bestScore) { bestScore = score; bestAngle = angle }
                        angle += 0.5
                    }
                    if (abs(bestAngle) >= 0.5) {
                        val cur = toBitmap(a, w, h)
                        val m = Matrix().apply { postRotate(-bestAngle.toFloat()) }
                        bmp = Bitmap.createBitmap(cur, 0, 0, w, h, m, true)
                        // Fill the new corners white by drawing onto a white canvas.
                        val canvasBmp = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
                        canvasBmp.eraseColor(Color.WHITE)
                        android.graphics.Canvas(canvasBmp).drawBitmap(bmp, 0f, 0f, null)
                        bmp = canvasBmp
                        w = bmp.width; h = bmp.height
                        g = gray(bmp)
                    }
                }
                else -> error("unknown step $step")
            }
        }
        return g?.let { toBitmap(it, w, h) } ?: bmp
    }

    // ------------------------------------------------------------------ the run

    private fun flagged(text: String) =
        LinkAnalyzer.analyze(text).level != RiskLevel.LOW || ThreatClassifier.classify(text).isThreat

    @Test(timeout = 600_000)
    fun experiment() {
        assumeTrue(args.getString("o1") == "true")
        val set = args.getString("set") ?: "tuning"
        val model = args.getString("model") ?: "fast"
        val langs = args.getString("langs") ?: "tel"
        val psm = (args.getString("psm") ?: "3").toInt()
        val pre = (args.getString("pre") ?: "").split(',').filter { it.isNotBlank() }
        val route = args.getString("route") ?: "none"
        val label = args.getString("label") ?: "run"

        val dir = File(app.cacheDir, "o1_tess")
        File(dir, "tessdata").mkdirs()
        for (m in langs.split('+')) {
            tests.assets.open("tessdata_$model/$m.traineddata").use { input ->
                File(dir, "tessdata/$m.traineddata").outputStream().use { input.copyTo(it) }
            }
        }
        // (image asset path, base name for the truth row)
        val truthFile = if (set == "untuned") "telugu_untuned/truth.tsv" else "telugu/truth.tsv"
        val truth = tests.assets.open(truthFile).bufferedReader().readLines().filter { it.isNotBlank() }.associate { line ->
            val parts = line.split('\t')
            parts[0].removeSuffix(".png") to parts.last().replace("\\n", "\n")
        }
        val images = ArrayList<Pair<String, String>>()
        if (set == "untuned") {
            truth.keys.sorted().forEach { images += "telugu_untuned/$it.png" to it }
            tests.assets.list("telugu_untuned/degraded").orEmpty().sorted().forEach { images += "telugu_untuned/degraded/$it" to it.substringBefore("__") }
        } else {
            truth.keys.sorted().forEach { images += "telugu/$it.png" to it }
            tests.assets.list("gate/degraded_te").orEmpty().sorted().forEach { images += "gate/degraded_te/$it" to it.substringBefore("__") }
        }

        val api = TessBaseAPI()
        check(api.init(dir.absolutePath, langs, TessBaseAPI.OEM_LSTM_ONLY)) { "Tesseract init failed" }
        api.pageSegMode = psm
        val latin = if (route == "line") TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) else null
        val out = StringBuilder("image\tclean\tms\tcer\tlevel_truth\tlevel_read\tthreat_truth\tthreat_read\tsame\tflag_truth\tflag_read\tgate\tdangerous\n")
        var n = 0; var same = 0; var cleanN = 0; var cleanSame = 0
        var riskyClean = 0; var riskyCleanFlag = 0; var riskyDeg = 0; var riskyDegFlag = 0; var dangerous = 0
        val times = ArrayList<Long>()
        try {
            for ((path, base) in images) {
                val text = truth.getValue(base)
                val clean = !path.contains("degraded")
                val original = tests.assets.open(path).use { BitmapFactory.decodeStream(it) }
                val start = SystemClock.elapsedRealtime()
                val img = preprocess(original, pre)
                api.setImage(img)
                var read = api.utF8Text.orEmpty()
                if (latin != null) {
                    // Line routing: a Tesseract line that ML Kit's Latin recognizer reads confidently as Latin text is
                    // replaced by ML Kit's reading; Telugu lines stay with Tesseract.
                    val mk = Tasks.await(latin.process(InputImage.fromBitmap(img, 0)))
                    val mkLines = mk.textBlocks.flatMap { it.lines }.filter { l ->
                        l.confidence >= 0.8f && l.text.count { it in 'a'..'z' || it in 'A'..'Z' } >= l.text.count { it.isLetter() } * 0.9
                    }
                    val it = api.resultIterator
                    val lines = ArrayList<String>()
                    if (it != null) {
                        it.begin()
                        do {
                            val t = it.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE) ?: continue
                            val box = it.getBoundingRect(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE)
                            val match = mkLines.firstOrNull { l -> l.boundingBox?.let { overlap(it, box) > 0.5 } == true }
                            lines += match?.text ?: t.trim()
                        } while (it.next(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE))
                        it.delete()
                    }
                    read = lines.joinToString("\n")
                }
                val ms = SystemClock.elapsedRealtime() - start
                if (img !== original) img.recycle()
                original.recycle()
                times += ms
                val cer = distance(norm(text), norm(read)).toDouble() / max(1, norm(text).codePoints().count().toInt())
                val lt = LinkAnalyzer.analyze(text).level
                val lr = LinkAnalyzer.analyze(read).level
                val tt = ThreatClassifier.classify(text).isThreat
                val tr = ThreatClassifier.classify(read).isThreat
                val ok = lt == lr && tt == tr
                val ft = flagged(text)
                val fr = flagged(read)
                val gate = OcrQuality.assess(read).level
                val danger = ft && !fr && gate == OcrQualityLevel.GOOD
                n++; if (ok) same++
                if (clean) { cleanN++; if (ok) cleanSame++ }
                if (ft && clean) { riskyClean++; if (fr) riskyCleanFlag++ }
                if (ft && !clean) { riskyDeg++; if (fr) riskyDegFlag++ }
                if (danger) dangerous++
                out.append("${path.substringAfterLast('/')}\t$clean\t$ms\t${"%.3f".format(cer)}\t$lt\t$lr\t$tt\t$tr\t$ok\t$ft\t$fr\t$gate\t$danger\n")
            }
        } finally {
            api.recycle()
            latin?.close()
            dir.deleteRecursively()
        }
        times.sort()
        val summary = "label=$label set=$set model=$model langs=$langs psm=$psm pre=${pre.joinToString("+").ifEmpty { "none" }} route=$route " +
            "clean_same=$cleanSame/$cleanN all_same=$same/$n" +
            " risky_clean_flagged=$riskyCleanFlag/$riskyClean risky_degraded_flagged=$riskyDegFlag/$riskyDeg dangerous=$dangerous median_ms=${times[times.size / 2]}"
        val folder = File(app.getExternalFilesDir(null), "o1").apply { mkdirs() }
        File(folder, "$label.tsv").writeText("# $summary\n$out")
        Log.i("LG_O1", "LG_O1 $summary")
    }

    private fun overlap(a: Rect, b: Rect): Double {
        val i = Rect()
        if (!i.setIntersect(a, b)) return 0.0
        val inter = i.width().toDouble() * i.height()
        return inter / min(a.width().toDouble() * a.height(), b.width().toDouble() * b.height()).coerceAtLeast(1.0)
    }
}
