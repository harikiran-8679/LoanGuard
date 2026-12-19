package com.yukthi.loanguard

import android.os.Build
import android.provider.MediaStore
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yukthi.loanguard.core.EvidenceChain
import com.yukthi.loanguard.core.EvidenceRecord
import com.yukthi.loanguard.core.VaultOp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Day 8 B1 on a device: export versus Delete All, capture during export, and an epoch change during export.
 * DESTRUCTIVE (it clears the vault), so it runs ONLY on the emulator: on any real phone every test is skipped.
 * Synthetic records only.
 */
@RunWith(AndroidJUnit4::class)
class Day8ExportEmulatorTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun emulator() = Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish" || Build.PRODUCT.startsWith("sdk_")

    @Before
    fun onlyOnTheEmulator() {
        assumeTrue("destructive test: emulator only", emulator())
    }

    private fun synthetic(count: Int): List<EvidenceRecord> {
        var chain = emptyList<EvidenceRecord>()
        repeat(count) {
            chain = EvidenceChain.append(chain, 1_700_000_000_000L + it, "Synthetic (test)", "Synthetic export record $it")
        }
        return chain
    }

    private fun evidenceDownloads(): Int = context.contentResolver.query(
        MediaStore.Downloads.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.Downloads._ID),
        "${MediaStore.Downloads.DISPLAY_NAME} LIKE ?", arrayOf("LoanGuard-evidence-%"), null
    )?.use { it.count } ?: 0

    private fun waitIdle() {
        val end = SystemClock.elapsedRealtime() + 120_000
        while (EvidenceExports.op.value != VaultOp.IDLE && SystemClock.elapsedRealtime() < end) SystemClock.sleep(20)
        assertEquals(VaultOp.IDLE, EvidenceExports.op.value)
    }

    @Test
    fun deleteIsRefusedAndCaptureWorksDuringExport() {
        assertEquals(true, EvidenceExports.deleteAll(context))
        EvidenceRepository.load(context)
        val records = synthetic(1500)
        val before = evidenceDownloads()
        assertTrue(EvidenceExports.start(context, 1, EvidenceExports.Kind.PDF, records, true))
        // While it runs: Delete All is refused, a second export is refused, capture still saves.
        assertNull(EvidenceExports.deleteAll(context))
        assertTrue(!EvidenceExports.start(context, 1, EvidenceExports.Kind.JSON, records, true))
        assertEquals(AddResult.Saved, EvidenceRepository.addThreat(context, "Synthetic (test)", "synthetic capture during export", 1L))
        assertEquals(VaultOp.EXPORTING, EvidenceExports.op.value)
        waitIdle()
        val o = EvidenceExports.last.value
        assertNotNull(o)
        assertEquals(1500, o!!.facts!!.recordCount)
        assertEquals(records.last().hash, o.facts!!.headHash)
        assertEquals(before + 1, evidenceDownloads())
        assertEquals(1, EvidenceRepository.state(context).value.records.size)
        assertTrue(EvidenceRepository.state(context).value.chainIntact)
        // After the export, Delete All works.
        assertEquals(true, EvidenceExports.deleteAll(context))
        assertTrue(EvidenceRepository.state(context).value.records.isEmpty())
    }

    @Test
    fun pdfKeepsTheComplaintGuidanceAndSnapshotFacts() {
        val records = synthetic(3)
        val text = PdfExporter.reportText(records, true, 1_766_000_000_000L).joinToString("\n")
        for (must in listOf("1930", "cybercrime.gov.in", "Tele-MANAS 14416", "This export: 3 records",
            "This export's head hash: ${records.last().hash}", "Times come from this phone's clock.")) {
            assertTrue(must, text.contains(must))
        }
    }

    @Test
    fun epochChangeDuringExportLeavesNoFile() {
        val records = synthetic(1500)
        val before = evidenceDownloads()
        assertTrue(EvidenceExports.start(context, 2, EvidenceExports.Kind.PDF, records, true))
        // Simulated: the vault is cleared by another path while the report is being written.
        EvidenceExports.coordinator.vaultCleared()
        waitIdle()
        val o = EvidenceExports.last.value!!
        assertNull(o.facts)
        assertNull(o.shareUri)
        assertEquals(before, evidenceDownloads())
    }
}
