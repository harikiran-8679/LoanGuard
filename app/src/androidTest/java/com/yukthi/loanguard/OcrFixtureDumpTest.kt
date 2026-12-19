package com.yukthi.loanguard

import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yukthi.loanguard.core.OcrLanguage
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Day 7 M1: reads the team-written samples in tools/ocr_samples with each bundled recognizer and writes the raw
 * outputs as fixture files for the JVM OCR-quality tests. EMULATOR ONLY: it is skipped unless the runner argument
 * `dumpFixtures=true` is given, and it writes only into this app's external files folder (`ocr_fixtures/`), which is
 * pulled to the computer and then deleted. Logs only counts ("LG_GATE ..."), never the text.
 */
@RunWith(AndroidJUnit4::class)
class OcrFixtureDumpTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun dump() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("dumpFixtures") == "true")
        val out = File(context.getExternalFilesDir(null), "ocr_fixtures").apply { deleteRecursively(); mkdirs() }
        val assets = instrumentation.context.assets
        val jobs = ArrayList<Pair<String, String>>() // group to asset path
        for (n in listOf("english_scam.png", "hindi_scam.png", "tall_chat.png", "rotated_english.jpg")) jobs += "clean" to n
        for (dir in listOf("gate", "telugu", "gate/degraded", "gate/degraded_te", "fee")) {
            assets.list(dir).orEmpty().filter { it.endsWith(".png") || it.endsWith(".jpg") }.sorted()
                .forEach { jobs += dir.replace('/', '_') to "$dir/$it" }
        }
        val tmp = File(context.cacheDir, "ocr-dump").apply { mkdirs() }
        for ((group, path) in jobs) {
            val file = File(tmp, path.substringAfterLast('/'))
            assets.open(path).use { input -> file.outputStream().use { input.copyTo(it) } }
            try {
                val folder = File(out, group).apply { mkdirs() }
                val base = file.nameWithoutExtension
                val meta = StringBuilder()
                for ((lang, tag) in listOf(OcrLanguage.ENGLISH to "latin", OcrLanguage.HINDI to "deva")) {
                    val r = runBlocking { OcrEngine.read(context, Uri.fromFile(file), lang) }
                    if (r is OcrOutcome.Read) {
                        File(folder, "$base.$tag.txt").writeText(r.choice.text)
                        meta.append(tag).append('\t').append(r.confidences.joinToString(",")).append('\n')
                    } else {
                        meta.append(tag).append("\tFAILED ").append((r as OcrOutcome.Failed).error).append('\n')
                    }
                }
                File(folder, "$base.conf.tsv").writeText(meta.toString())
                Log.i("LG_GATE", "LG_GATE dumped group=$group file=${file.name}")
            } finally {
                file.delete()
            }
        }
        tmp.delete()
        Log.i("LG_GATE", "LG_GATE dumped total=${jobs.size}")
    }
}
