package com.yukthi.loanguard.core

/** What the evidence vault is doing that conflicts with other operations. */
enum class VaultOp { IDLE, EXPORTING, DELETING }

/** Facts about one export, taken from the snapshot it was made from (not from the live vault). */
data class ExportFacts(val headHash: String, val recordCount: Int, val exportedAtMillis: Long) {
    companion object {
        fun of(records: List<EvidenceRecord>, exportedAtMillis: Long) =
            ExportFacts(EvidenceJson.headHash(records), records.size, exportedAtMillis)
    }
}

/** A file an export made. [discard] removes it when the export must be abandoned. */
interface ExportArtefact {
    fun discard()
}

class ExportTicket internal constructor(val id: Long, val epoch: Long)

sealed interface ExportRun<out T> {
    /** Another export or a delete was running; nothing was written. */
    data object Refused : ExportRun<Nothing>

    /** The vault was deleted while this export ran; anything it wrote was removed. */
    data object Abandoned : ExportRun<Nothing>

    data class Failed(val error: Throwable) : ExportRun<Nothing>

    /** [epoch] is the delete epoch the export belongs to: share only while it is still current. */
    data class Finished<T>(val value: T, val facts: ExportFacts, val epoch: Long) : ExportRun<T>
}

/**
 * Day 8: one coordinator for export and Delete All (single flight: IDLE, EXPORTING or DELETING), plus an epoch counter
 * that every delete increments. Pure Kotlin; the app keeps ONE process-level instance, so recreating a screen cannot
 * lose track of a running export.
 *
 * Rules: (a) Delete All is refused while an export runs; (b) an export whose epoch changed before it finished removes
 * what it wrote and reports [ExportRun.Abandoned]; (c) an export is refused while a delete runs; (d) capture is not
 * blocked: an export works on its own immutable snapshot; (e) a finished export may be shared only by the screen that
 * started it, and only while its epoch is still current ([mayShare]).
 */
class VaultCoordinator(private val onChange: (VaultOp) -> Unit = {}) {
    private val lock = Any()
    private var op = VaultOp.IDLE
    private var epoch = 0L
    private var nextId = 0L
    private var active: ExportTicket? = null

    val current: VaultOp get() = synchronized(lock) { op }
    val epochNow: Long get() = synchronized(lock) { epoch }

    fun beginExport(): ExportTicket? {
        val t = synchronized(lock) {
            if (op != VaultOp.IDLE) return null
            op = VaultOp.EXPORTING
            ExportTicket(++nextId, epoch).also { active = it }
        }
        onChange(VaultOp.EXPORTING)
        return t
    }

    /** True while [ticket] is the running export and no delete happened since it started. */
    fun stillCurrent(ticket: ExportTicket): Boolean = synchronized(lock) { active === ticket && epoch == ticket.epoch }

    fun endExport(ticket: ExportTicket) {
        val changed = synchronized(lock) {
            if (active !== ticket) return
            active = null
            op = VaultOp.IDLE
            true
        }
        if (changed) onChange(VaultOp.IDLE)
    }

    /** Marks the vault as cleared by any path; running exports become stale. */
    fun vaultCleared() {
        synchronized(lock) { epoch++ }
    }

    /** Runs [block] as the only operation, or returns null when an export or another delete is running. */
    fun <R> delete(block: () -> R): R? {
        synchronized(lock) {
            if (op != VaultOp.IDLE) return null
            op = VaultOp.DELETING
            epoch++
        }
        onChange(VaultOp.DELETING)
        try {
            return block()
        } finally {
            synchronized(lock) { op = VaultOp.IDLE }
            onChange(VaultOp.IDLE)
        }
    }

    /**
     * Exports [snapshot] with [write], which gets the snapshot's facts and a `stillWanted` check to call before it
     * makes its file visible. The coordinator checks again afterwards and discards the file if the vault was deleted.
     * [write] returns null when it abandoned and cleaned up by itself.
     */
    fun <T : ExportArtefact> export(
        snapshot: List<EvidenceRecord>, nowMillis: Long, write: (List<EvidenceRecord>, ExportFacts, () -> Boolean) -> T?
    ): ExportRun<T> {
        val ticket = beginExport() ?: return ExportRun.Refused
        return exportWith(ticket, snapshot, nowMillis, write)
    }

    /**
     * As [export], for a [ticket] taken earlier with [beginExport] (the app takes it on the main thread at the tap,
     * so Delete All is refused from that moment, before the background work starts). Always ends the ticket.
     */
    fun <T : ExportArtefact> exportWith(
        ticket: ExportTicket, snapshot: List<EvidenceRecord>, nowMillis: Long,
        write: (List<EvidenceRecord>, ExportFacts, () -> Boolean) -> T?
    ): ExportRun<T> {
        try {
            val records = snapshot.toList()
            val facts = ExportFacts.of(records, nowMillis)
            val made = try {
                write(records, facts) { stillCurrent(ticket) }
            } catch (e: Exception) {
                return ExportRun.Failed(e)
            } ?: return ExportRun.Abandoned
            if (!stillCurrent(ticket)) {
                made.discard()
                return ExportRun.Abandoned
            }
            return ExportRun.Finished(made, facts, ticket.epoch)
        } finally {
            endExport(ticket)
        }
    }

    /** A share sheet may open only from the live screen that started the export, and only if nothing was deleted. */
    fun mayShare(exportEpoch: Long, startedByThisScreen: Boolean, screenActive: Boolean): Boolean = synchronized(lock) {
        startedByThisScreen && screenActive && op != VaultOp.DELETING && epoch == exportEpoch
    }
}
