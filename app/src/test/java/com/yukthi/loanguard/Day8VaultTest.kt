package com.yukthi.loanguard

import com.yukthi.loanguard.core.EvidenceChain
import com.yukthi.loanguard.core.EvidenceRecord
import com.yukthi.loanguard.core.ExportArtefact
import com.yukthi.loanguard.core.ExportRun
import com.yukthi.loanguard.core.VaultCoordinator
import com.yukthi.loanguard.core.VaultOp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Day 8 B1: export and Delete All coordination, rules (a) to (e). Synthetic records only. Latches, never sleeps,
 * order the threads; every wait has a timeout so a deadlock fails the test instead of hanging it.
 */
class Day8VaultTest {
    private class MemStore(var content: String? = null) : EvidenceStore {
        override fun read(): ReadResult = content?.let { ReadResult.Ok(it) } ?: ReadResult.Empty
        override fun write(plaintext: String) { content = plaintext }
        override fun delete(): Boolean { content = null; return true }
    }

    private class FakeFile(val records: List<EvidenceRecord>) : ExportArtefact {
        @Volatile var discarded = false
        @Volatile var published = false
        override fun discard() { discarded = true }
    }

    private fun synthetic(n: Int): EvidenceLog = EvidenceLog(MemStore()).apply {
        load()
        for (i in 1..n) add("manual", "synthetic record $i", 1_000L * i)
    }

    private val pool = Executors.newCachedThreadPool()

    /** Starts an export on another thread whose writer waits for [release]; returns once the writer is inside. */
    private fun blockedExport(
        c: VaultCoordinator, records: List<EvidenceRecord>, release: CountDownLatch,
        beforePublish: (() -> Boolean) -> Unit = {}
    ): Pair<java.util.concurrent.Future<ExportRun<FakeFile>>, () -> FakeFile?> {
        val inside = CountDownLatch(1)
        var made: FakeFile? = null
        val f = pool.submit<ExportRun<FakeFile>> {
            c.export(records, 42L) { snap, _, stillWanted ->
                val file = FakeFile(snap).also { made = it }
                inside.countDown()
                assertTrue(release.await(10, TimeUnit.SECONDS))
                beforePublish(stillWanted)
                if (!stillWanted()) { file.discard(); null } else file.also { it.published = true }
            }
        }
        assertTrue("writer did not start", inside.await(10, TimeUnit.SECONDS))
        return f to { made }
    }

    @Test
    fun a_deleteIsRefusedWhileExporting() {
        val c = VaultCoordinator()
        val log = synthetic(3)
        val release = CountDownLatch(1)
        val (future, _) = blockedExport(c, log.state.value.records, release)
        assertEquals(VaultOp.EXPORTING, c.current)
        var deleted = false
        assertNull(c.delete { deleted = log.clear(); true })
        assertFalse(deleted)
        assertEquals(3, log.state.value.records.size)
        release.countDown()
        assertTrue(future.get(10, TimeUnit.SECONDS) is ExportRun.Finished)
        assertEquals(VaultOp.IDLE, c.current)
        assertEquals(true, c.delete { log.clear() })
        assertTrue(log.state.value.records.isEmpty())
    }

    @Test
    fun b_epochChangeDuringExportAbandonsAndRemovesTheFile() {
        // Simulated: the vault is cleared by another path while the export is writing (delete itself is refused).
        val c = VaultCoordinator()
        val log = synthetic(2)
        val release = CountDownLatch(1)
        val (future, made) = blockedExport(c, log.state.value.records, release)
        c.vaultCleared()
        release.countDown()
        assertSame(ExportRun.Abandoned, future.get(10, TimeUnit.SECONDS))
        assertTrue(made()!!.discarded)
        assertFalse(made()!!.published)
    }

    @Test
    fun b_secondExportRefusedAndWriterChecksBeforePublishing() {
        val c = VaultCoordinator()
        val release = CountDownLatch(1)
        // The writer publishes, then the vault is cleared before the coordinator's final check.
        val (future, made) = blockedExport(c, synthetic(1).state.value.records, release) { _ -> }
        val run = pool.submit<ExportRun<FakeFile>> {
            c.export(synthetic(1).state.value.records, 1L) { s, _, _ -> FakeFile(s) }
        }.get(10, TimeUnit.SECONDS)
        assertSame("second export while one runs", ExportRun.Refused, run)
        c.vaultCleared()
        release.countDown()
        // The writer saw stillWanted() == false and cleaned up by itself.
        assertSame(ExportRun.Abandoned, future.get(10, TimeUnit.SECONDS))
        assertTrue(made()!!.discarded)
    }

    @Test
    fun c_exportIsRefusedWhileDeleting() {
        val c = VaultCoordinator()
        val log = synthetic(2)
        var inner: ExportRun<FakeFile>? = null
        c.delete {
            inner = c.export(log.state.value.records, 1L) { s, _, _ -> FakeFile(s) }
            log.clear()
        }
        assertSame(ExportRun.Refused, inner)
    }

    @Test
    fun d_captureKeepsWorkingDuringExport() {
        val c = VaultCoordinator()
        val log = synthetic(5)
        val snapshot = log.state.value.records
        val release = CountDownLatch(1)
        val (future, made) = blockedExport(c, snapshot, release)
        // A background "notification service" appends while the export is blocked.
        val appended = pool.submit<Int> {
            (1..40).count { log.add("com.example.chat", "synthetic capture $it", 100_000L + it) == AddResult.Saved }
        }.get(10, TimeUnit.SECONDS)
        assertEquals(40, appended)
        release.countDown()
        val run = future.get(10, TimeUnit.SECONDS)
        assertTrue(run is ExportRun.Finished)
        run as ExportRun.Finished
        // The export holds exactly the snapshot; the vault holds everything, once, with an intact chain.
        assertEquals(snapshot, made()!!.records)
        assertEquals(5, run.facts.recordCount)
        assertEquals(snapshot.last().hash, run.facts.headHash)
        assertEquals(42L, run.facts.exportedAtMillis)
        val all = log.state.value.records
        assertEquals(45, all.size)
        assertEquals(45, all.map { it.hash }.toSet().size)
        assertTrue(EvidenceChain.verify(all))
        val reloaded = EvidenceLog(MemStore(com.yukthi.loanguard.core.EvidenceCodec.encode(all))).apply { load() }
        assertEquals(45, reloaded.state.value.records.size)
    }

    @Test
    fun e_staleCompletionAndRecreatedScreenNeverShare() {
        val c = VaultCoordinator()
        val run = c.export(synthetic(2).state.value.records, 7L) { s, _, _ -> FakeFile(s) }
        run as ExportRun.Finished
        assertTrue(c.mayShare(run.epoch, startedByThisScreen = true, screenActive = true))
        // A recreated screen (new instance) or a stopped one never opens the share sheet.
        assertFalse(c.mayShare(run.epoch, startedByThisScreen = false, screenActive = true))
        assertFalse(c.mayShare(run.epoch, startedByThisScreen = true, screenActive = false))
        // Delete All after the export finished but before the share: stale.
        c.delete { true }
        assertFalse(c.mayShare(run.epoch, startedByThisScreen = true, screenActive = true))
    }

    @Test
    fun failedWriterLeavesTheCoordinatorIdle() {
        val c = VaultCoordinator()
        val run = c.export(emptyList(), 1L) { _, _, _ -> throw java.io.IOException("synthetic failure") }
        assertTrue(run is ExportRun.Failed)
        assertEquals(VaultOp.IDLE, c.current)
        assertEquals(true, c.delete { true })
    }

    @Test
    fun ticketTakenAtTheTapBlocksDeleteBeforeWorkStarts() {
        val c = VaultCoordinator()
        val ticket = c.beginExport()!!
        // The background work has not started yet, but Delete All is already refused.
        assertNull(c.delete { true })
        val run = c.exportWith(ticket, synthetic(1).state.value.records, 5L) { s, _, _ -> FakeFile(s) }
        assertTrue(run is ExportRun.Finished)
        assertEquals(VaultOp.IDLE, c.current)
    }

    @Test
    fun stateChangesAreReported() {
        val seen = mutableListOf<VaultOp>()
        val c = VaultCoordinator { seen += it }
        c.export(emptyList(), 1L) { s, _, _ -> FakeFile(s) }
        c.delete { true }
        assertEquals(listOf(VaultOp.EXPORTING, VaultOp.IDLE, VaultOp.DELETING, VaultOp.IDLE), seen)
    }
}
