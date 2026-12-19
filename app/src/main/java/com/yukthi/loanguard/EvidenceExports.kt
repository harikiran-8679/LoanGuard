package com.yukthi.loanguard

import android.content.Context
import android.net.Uri
import com.yukthi.loanguard.core.EvidenceChain
import com.yukthi.loanguard.core.EvidenceRecord
import com.yukthi.loanguard.core.ExportFacts
import com.yukthi.loanguard.core.ExportRun
import com.yukthi.loanguard.core.VaultCoordinator
import com.yukthi.loanguard.core.VaultOp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

/**
 * Day 8: process-level owner of evidence exports and Delete All. Exports run in this object's scope, not in a screen's,
 * so recreating the Evidence screen (rotation, language or theme change) cannot lose a running export; the one
 * [VaultCoordinator] keeps export and delete apart. Holds no record text after an export ends.
 */
object EvidenceExports {
    enum class Kind { PDF, JSON, DAMAGED_PDF }

    /** The result of one export, for the screen that started it ([owner]). */
    data class Outcome(
        val id: Long, val owner: Long, val kind: Kind, val message: String, val facts: ExportFacts?,
        val shareUri: Uri?, val epoch: Long, val shareHandled: Boolean = false
    )

    private val mutableOp = MutableStateFlow(VaultOp.IDLE)
    val op: StateFlow<VaultOp> = mutableOp.asStateFlow()
    val coordinator = VaultCoordinator { mutableOp.value = it }

    private val mutableLast = MutableStateFlow<Outcome?>(null)
    val last: StateFlow<Outcome?> = mutableLast.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ids = AtomicLong()

    /** A new id for each Evidence screen instance; a recreated screen gets a new one and never shares an old export. */
    fun newScreenId(): Long = ids.incrementAndGet()

    /** Starts an export of [records] (a snapshot), or returns false when an export or a delete is running. */
    fun start(context: Context, owner: Long, kind: Kind, records: List<EvidenceRecord>, chainIntact: Boolean): Boolean {
        // Taken here, at the tap: from now on Delete All and a second export are refused.
        val ticket = coordinator.beginExport() ?: return false
        // The app context with the screen's configuration: messages keep the in-app language, and the running export
        // holds no reference to the activity, which may be recreated meanwhile.
        val app = context.applicationContext.createConfigurationContext(context.resources.configuration)
        val res = app.resources
        scope.launch {
            val run = coordinator.exportWith(ticket, records, System.currentTimeMillis()) { snap, facts, stillWanted ->
                when (kind) {
                    Kind.PDF -> PdfExporter.export(app, snap, chainIntact, facts.exportedAtMillis, stillWanted)
                    Kind.DAMAGED_PDF -> PdfExporter.export(app, snap, EvidenceChain.verify(snap), facts.exportedAtMillis, stillWanted)
                    Kind.JSON -> JsonExporter.export(app, snap, facts.exportedAtMillis, stillWanted)
                }
            }
            val id = ids.incrementAndGet()
            mutableLast.value = when (run) {
                is ExportRun.Finished -> when (val r = run.value) {
                    is ExportResult.Done -> Outcome(id, owner, kind, r.message, run.facts, r.shareUri, run.epoch)
                    is ExportResult.Failed -> Outcome(id, owner, kind, r.message, null, null, run.epoch, shareHandled = true)
                }
                ExportRun.Abandoned -> Outcome(id, owner, kind, res.getString(R.string.ev_export_stopped), null, null, -1, true)
                ExportRun.Refused -> Outcome(id, owner, kind, res.getString(R.string.ev_export_busy), null, null, -1, true)
                is ExportRun.Failed -> Outcome(
                    id, owner, kind, res.getString(if (kind == Kind.JSON) R.string.ev_json_failed else R.string.pdf_failed),
                    null, null, -1, true
                )
            }
        }
        return true
    }

    /** Called by the screen once it has decided about the share sheet for [id] (opened it, or not allowed to). */
    fun shareHandled(id: Long) {
        val o = mutableLast.value ?: return
        if (o.id == id) mutableLast.value = o.copy(shareHandled = true)
    }

    /**
     * Delete All: refused (null) while an export runs. Removes the cached export copies and the vault, and forgets the
     * last export's facts. Files already saved to Downloads or shared are NOT removed (the dialog says so).
     */
    fun deleteAll(context: Context): Boolean? = coordinator.delete {
        PdfExporter.deleteCached(context)
        mutableLast.value = null
        EvidenceRepository.clearAll(context)
    }

    /** At start-up: remove share copies left by an earlier run, when nothing is exporting. */
    fun cleanStartup(context: Context) {
        if (coordinator.current == VaultOp.IDLE) PdfExporter.deleteCached(context)
    }
}
