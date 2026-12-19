package com.yukthi.loanguard

import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yukthi.loanguard.core.AppRiskScorer
import com.yukthi.loanguard.core.EvidenceChain
import com.yukthi.loanguard.core.EvidenceRecord
import com.yukthi.loanguard.core.LinkAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Timings on the device, written to logcat as "LG_TIMING <name> ms=<n>". Only timings and counts are logged.
 * All records here are made up; the saved evidence is never read or changed.
 */
@RunWith(AndroidJUnit4::class)
class TimingTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun <T> timed(name: String, block: () -> T): T {
        val start = SystemClock.elapsedRealtime()
        val result = block()
        Log.i("LG_TIMING", "LG_TIMING $name ms=${SystemClock.elapsedRealtime() - start}")
        return result
    }

    private fun records(count: Int): List<EvidenceRecord> {
        var chain = emptyList<EvidenceRecord>()
        repeat(count) {
            chain = EvidenceChain.append(
                chain, 1_700_000_000_000L + it, "Test (notification)",
                "Synthetic record $it: pay now or we will call all your contacts. డబ్బు కట్టండి। पैसे भेजें।"
            )
        }
        return chain
    }

    @Test
    fun linkAnalyzer1000Calls() {
        val directory = DirectoryLoader.load(context).directory
        val message = "Pay Rs 99 processing fee to get your loan today, download app from bit.ly/x1"
        timed("link_analyze_x1000") { repeat(1000) { LinkAnalyzer.analyze(message, directory) } }
    }

    @Test
    fun deviceScan() {
        val directory = DirectoryLoader.load(context).directory
        val count = timed("device_scan") {
            val apps = InstalledAppsReader.read(context)
            AppRiskScorer.scan(apps, directory)
            apps.size
        }
        Log.i("LG_TIMING", "LG_TIMING device_scan apps=$count")
        assertTrue(count > 0)
    }

    private fun export(count: Int) {
        val records = records(count)
        val file = File(context.cacheDir, "timing-$count.pdf")
        try {
            val pages = timed("pdf_export_$count") {
                file.outputStream().use { PdfExporter.write(records, true, it) }
            }
            Log.i("LG_TIMING", "LG_TIMING pdf_export_$count pages=$pages")
            PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use {
                assertEquals(pages, it.pageCount)
                assertTrue(pages > 1)
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun pdfExport50Records() = export(50)

    @Test
    fun pdfExport500Records() = export(500)

    /** Day 7 scalability step, emulator only: runs only with `-e pdf2000 true`, capped at 120 s. */
    @Test(timeout = 120_000)
    fun pdfExport2000Records() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("pdf2000") == "true")
        export(2000)
    }
}
