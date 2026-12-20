package com.yukthi.loanguard

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import com.yukthi.loanguard.ui.theme.SecondaryButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.yukthi.loanguard.core.ChainCheck
import com.yukthi.loanguard.core.EvidenceChain
import com.yukthi.loanguard.core.EvidenceRecord
import com.yukthi.loanguard.core.RbiDirectory
import com.yukthi.loanguard.core.LockState
import com.yukthi.loanguard.core.RiskLevel
import com.yukthi.loanguard.core.ThreatClassifier
import com.yukthi.loanguard.core.VaultOp
import com.yukthi.loanguard.ui.theme.riskBg
import com.yukthi.loanguard.ui.theme.riskFg
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private tailrec fun Context.findActivity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Blocks screenshots and the recents thumbnail while this screen is shown. */
@Composable
private fun SecureWindow() {
    val activity = LocalContext.current.findActivity()
    DisposableEffect(activity) {
        if (Config.SECURE_SCREENS) activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

/** The tab: secure window always, content only when unlocked. */
@Composable
fun EvidenceScreen(directory: RbiDirectory?, onWatchChanged: () -> Unit = {}) {
    SecureWindow()
    val context = LocalContext.current
    val activity = context.findActivity() as? FragmentActivity
    val lock by EvidenceLock.state.collectAsState()
    var checked by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        EvidenceLock.refresh(context)
        checked = true
    }
    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) EvidenceLock.refresh(context)
        }
        activity?.lifecycle?.addObserver(observer)
        onDispose { activity?.lifecycle?.removeObserver(observer) }
    }

    // Show nothing until it is known whether this phone has a screen lock.
    if (!checked || activity == null) return
    if (lock.contentVisible) EvidenceContent(lock, directory, onWatchChanged) else LockCard(activity)
}

@Composable
private fun EvidenceContent(lock: LockState, directory: RbiDirectory?, onWatchChanged: () -> Unit) {
    val context = LocalContext.current
    val res = LocalResources.current
    val scope = rememberCoroutineScope()
    val state by remember { EvidenceRepository.state(context) }.collectAsState()

    var accessOn by remember { mutableStateOf(hasNotificationAccess(context)) }
    val running by CaptureStatus.running.collectAsState()
    var settingsMessage by remember { mutableStateOf<String?>(null) }
    var shown by remember { mutableStateOf(0) }
    var watching by remember { mutableStateOf(WatchedApps.get(context).watched.isNotEmpty()) }
    var text by remember { mutableStateOf("") }
    var saveMessage by remember { mutableStateOf<String?>(null) }
    var exportMessage by remember { mutableStateOf<String?>(null) }
    // Day 8: export and delete state lives in EvidenceExports (process level), not in this screen.
    val op by EvidenceExports.op.collectAsState()
    val exporting = op != VaultOp.IDLE
    val outcome by EvidenceExports.last.collectAsState()
    val screenId = remember { EvidenceExports.newScreenId() }
    var copied by remember { mutableStateOf<String?>(null) }
    var confirmSave by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmDamaged by remember { mutableStateOf(false) }
    var confirmJson by remember { mutableStateOf(false) }
    val dropped by remember { EvidenceRepository.dropped(context) }.collectAsState()
    // Day 11 (B): the chain is checked again for every new record list (load, save, delete) and whenever this screen
    // is composed again after a lock, so a pass is never carried over to other records. Read-only.
    val readable = state.status == RepoStatus.Ok || state.status == RepoStatus.Empty
    val check = remember(state.records, readable) { ChainCheck.of(state.records, readable) }
    var details by rememberSaveable { mutableStateOf(false) }

    // Damage is acted on only after it is seen twice, a few seconds apart.
    fun reload() {
        scope.launch(Dispatchers.IO) {
            EvidenceRepository.load(context)
            if (EvidenceRepository.needsConfirmation(context)) {
                delay(EvidenceLog.CONFIRM_MILLIS + 200)
                EvidenceRepository.load(context)
            }
        }
    }
    LaunchedEffect(Unit) { reload() }

    // The user turns access on in system settings, so check again on return.
    val activity = context.findActivity()
    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                accessOn = hasNotificationAccess(context)
                shown++
                reload()
            }
        }
        activity?.lifecycle?.addObserver(observer)
        onDispose { activity?.lifecycle?.removeObserver(observer) }
    }

    fun save() {
        val message = text.trim()
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                EvidenceRepository.addThreat(context, MANUAL_SOURCE, message, System.currentTimeMillis())
            }
            if (result == AddResult.Saved) text = ""
            saveMessage = res.getString(Localized.saveResultRes(result))
        }
    }

    /** Exports a snapshot of the current records, or those of a set-aside file named [damagedName]. */
    fun export(damagedName: String? = null) {
        exportMessage = null
        copied = null
        val snapshot = state
        if (damagedName == null) {
            if (!EvidenceExports.start(context, screenId, EvidenceExports.Kind.PDF, snapshot.records, snapshot.chainIntact))
                exportMessage = res.getString(R.string.ev_export_busy)
            return
        }
        scope.launch {
            val old = withContext(Dispatchers.IO) { EvidenceRepository.damagedRecords(context, damagedName) }
            if (old == null) exportMessage = res.getString(R.string.ev_damaged_unreadable)
            else if (!EvidenceExports.start(context, screenId, EvidenceExports.Kind.DAMAGED_PDF, old, EvidenceChain.verify(old)))
                exportMessage = res.getString(R.string.ev_export_busy)
        }
    }

    /** JSON copy of the current records, only after the confirmation dialog. */
    fun exportJson() {
        exportMessage = null
        copied = null
        if (!EvidenceExports.start(context, screenId, EvidenceExports.Kind.JSON, state.records, state.chainIntact))
            exportMessage = res.getString(R.string.ev_export_busy)
    }

    // A finished export opens the share sheet (below Android 10 only) from the screen that started it, while that
    // screen is resumed and nothing was deleted meanwhile; never from a recreated screen.
    val lifecycleOwner = activity
    LaunchedEffect(outcome?.id) {
        val o = outcome ?: return@LaunchedEffect
        if (o.shareHandled) return@LaunchedEffect
        val uri = o.shareUri
        if (uri == null) {
            EvidenceExports.shareHandled(o.id)
            return@LaunchedEffect
        }
        val resumed = lifecycleOwner?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) == true
        if (EvidenceExports.coordinator.mayShare(o.epoch, o.owner == screenId, resumed)) {
            val send = Intent(Intent.ACTION_SEND)
                .setType(if (o.kind == EvidenceExports.Kind.JSON) "application/json" else "application/pdf")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val title = res.getString(if (o.kind == EvidenceExports.Kind.JSON) R.string.ev_json_share else R.string.ev_share_report)
            context.startActivity(Intent.createChooser(send, title))
        } else {
            exportMessage = res.getString(R.string.ev_export_reopen)
        }
        EvidenceExports.shareHandled(o.id)
    }

    fun copyHash(hash: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        // Only the hash, never record text.
        clipboard?.setPrimaryClip(ClipData.newPlainText("LoanGuard hash", hash))
        copied = hash
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { IntegrityCard(state, check, onRetry = { reload() }) }

        if (state.damaged.isNotEmpty()) {
            item {
                Section(stringResource(R.string.ev_damaged_title)) {
                    Text(
                        stringResource(R.string.ev_damaged_body),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    for (name in state.damaged) {
                        Muted(name)
                        TextButton(onClick = { export(name) }, enabled = !exporting) {
                            Text(stringResource(R.string.ev_damaged_export))
                        }
                    }
                }
            }
        }

        item {
            if (lock.hasAuthenticator) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                        value = lock.requireUnlock, role = Role.Switch,
                        onValueChange = { EvidenceLock.setRequireUnlock(context, it) }
                    ),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.ev_require_unlock), Modifier.weight(1f))
                    Switch(checked = lock.requireUnlock, onCheckedChange = null)
                }
            } else {
                NoScreenLockCard()
            }
        }

        if (dropped > 0) {
            item {
                Section(stringResource(R.string.ev_not_saved_title)) {
                    Text(
                        pluralStringResource(R.plurals.ev_not_saved_count, dropped, dropped),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    TextButton(onClick = { EvidenceRepository.clearDropped(context) }) { Text(stringResource(R.string.ev_clear_count)) }
                }
            }
        }

        item {
            Section(stringResource(R.string.ev_capture_title)) {
                Muted(stringResource(R.string.ev_capture_body))
                Text(
                    stringResource(
                        when {
                            !accessOn -> R.string.ev_access_off
                            running && !watching -> R.string.ev_no_apps
                            running -> R.string.ev_running
                            else -> R.string.ev_not_running
                        }
                    ),
                    fontWeight = FontWeight.SemiBold,
                    color = if (accessOn && !running) riskFg(RiskLevel.HIGH) else MaterialTheme.colorScheme.onSurface
                )
                if (accessOn && !running) {
                    Button(onClick = { restartCaptureIfStopped(context) }, shape = RoundedCornerShape(14.dp)) {
                        Text(stringResource(R.string.ev_restart))
                    }
                }
                SecondaryButton(
                    onClick = {
                        settingsMessage = if (openFirstScreen(context, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))) null
                        else res.getString(R.string.ev_access_failed)
                    },
                    shape = RoundedCornerShape(14.dp)
                ) { Text(stringResource(R.string.ev_open_access)) }
                Muted(stringResource(R.string.ev_restricted))
                settingsMessage?.let { Muted(it) }
            }
        }

        item {
            Section(stringResource(R.string.ev_watch_title)) {
                AppsToWatch(shown) {
                    watching = WatchedApps.get(context).watched.isNotEmpty()
                    onWatchChanged()
                }
            }
        }

        // The list below opens in place; export is on this screen already.
        item { WhatToDoButton(onEvidence = {}) }

        item {
            Section(stringResource(R.string.ev_alive_title)) {
                Muted(stringResource(R.string.ev_alive_body))
                var batteryMessage by remember { mutableStateOf<String?>(null) }
                SecondaryButton(
                    onClick = {
                        val opened = openFirstScreen(
                            context,
                            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                        )
                        batteryMessage = if (opened) null else res.getString(R.string.ev_battery_failed)
                    },
                    shape = RoundedCornerShape(14.dp)
                ) { Text(stringResource(R.string.ev_battery)) }
                batteryMessage?.let { Muted(it) }
            }
        }

        item {
            Section(stringResource(R.string.ev_manual_title)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it; saveMessage = null },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp),
                    shape = RoundedCornerShape(16.dp),
                    placeholder = { Text(stringResource(R.string.ev_manual_placeholder)) }
                )
                if (text.length > EvidenceLog.MAX_TEXT) Muted(stringResource(R.string.ev_manual_limit))
                Button(
                    onClick = {
                        if (ThreatClassifier.classify(text, System.currentTimeMillis()).isThreat) save()
                        else confirmSave = true
                    },
                    enabled = text.isNotBlank() && state.canAppend,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = RoundedCornerShape(14.dp)
                ) { Text(stringResource(R.string.ev_save), fontWeight = FontWeight.SemiBold) }
                if (!state.canAppend) {
                    Muted(
                        stringResource(
                            when (state.status) {
                                RepoStatus.Unavailable -> R.string.ev_unavailable
                                RepoStatus.Corrupted -> R.string.ev_cannot_save_unreadable
                                else -> R.string.ev_cannot_save_changed
                            }
                        )
                    )
                }
                saveMessage?.let { Muted(it) }
            }
        }

        item {
            Section(stringResource(R.string.ev_export_section)) {
                // Integrity status: only what EvidenceChain.verify returned for these records, never a default pass.
                Text(
                    stringResource(
                        when (check) {
                            ChainCheck.PASSED -> R.string.ev_check_passed
                            ChainCheck.FAILED -> R.string.ev_check_failed
                            ChainCheck.NO_RECORDS -> R.string.ev_check_no_records
                            ChainCheck.NOT_RUN -> R.string.ev_check_not_run
                        }
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = when (check) {
                        ChainCheck.PASSED -> riskFg(RiskLevel.LOW)
                        ChainCheck.FAILED -> riskFg(RiskLevel.HIGH)
                        else -> MaterialTheme.colorScheme.onSurface
                    }
                )
                Button(
                    onClick = { export() },
                    enabled = state.records.isNotEmpty() && !exporting,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(stringResource(if (exporting) R.string.ev_creating_pdf else R.string.ev_export_pdf), fontWeight = FontWeight.SemiBold)
                }
                Muted(stringResource(R.string.ev_export_pdf_line))
                SecondaryButton(
                    onClick = { confirmJson = true },
                    enabled = state.records.isNotEmpty() && !exporting,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp)
                ) { Text(stringResource(R.string.ev_export_json)) }
                Muted(stringResource(R.string.ev_export_json_line))
                // Always visible, next to the export buttons.
                Text(stringResource(R.string.ev_export_privacy), style = MaterialTheme.typography.bodyMedium)
                exportMessage?.let { Muted(it) }
                // "This export": facts of the snapshot that was exported, not of the live vault.
                val mine = outcome?.takeIf { it.owner == screenId || it.facts != null }
                if (mine?.owner == screenId) Muted(mine.message)
                if (exporting) Muted(stringResource(R.string.ev_export_busy))

                Expander(stringResource(R.string.ev_tech_details), details) { details = !details }
                if (details) {
                    Muted(stringResource(R.string.ev_hash_explain))
                    state.records.lastOrNull()?.let { last ->
                        Muted(stringResource(R.string.ev_head_hash, last.hash))
                        SecondaryButton(
                            onClick = { copyHash(last.hash) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) { Text(stringResource(R.string.ev_copy_vault_hash)) }
                    }
                    mine?.facts?.let { f ->
                        Muted(stringResource(R.string.ev_export_facts, f.recordCount, formatIst(f.exportedAtMillis), f.headHash))
                        SecondaryButton(
                            onClick = { copyHash(f.headHash) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) { Text(stringResource(R.string.ev_copy_export_hash)) }
                    }
                }
                copied?.let { Text(stringResource(R.string.ev_hash_copied), fontWeight = FontWeight.SemiBold) }
                // Day 8: Delete All is disabled while an export or delete runs (and EvidenceExports refuses it too).
                TextButton(
                    onClick = { confirmDelete = true },
                    enabled = !exporting &&
                        (state.records.isNotEmpty() || state.status == RepoStatus.Corrupted || state.damaged.isNotEmpty()),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text(stringResource(R.string.ev_delete_all)) }
            }
        }

        if (state.records.isEmpty() && state.status == RepoStatus.Empty) {
            item { Muted(stringResource(R.string.ev_empty)) }
        }
        items(state.records.asReversed(), key = { it.index }) { RecordCard(it, directory) }
    }

    if (confirmSave) {
        AlertDialog(
            onDismissRequest = { confirmSave = false },
            text = { Text(stringResource(R.string.ev_confirm_save)) },
            confirmButton = { TextButton(onClick = { confirmSave = false; save() }) { Text(stringResource(R.string.ev_save_anyway)) } },
            dismissButton = { TextButton(onClick = { confirmSave = false }) { Text(stringResource(R.string.ev_cancel)) } }
        )
    }
    if (confirmJson) {
        AlertDialog(
            onDismissRequest = { confirmJson = false },
            title = { Text(stringResource(R.string.ev_json_title)) },
            text = { Text(stringResource(R.string.ev_json_body)) },
            confirmButton = {
                TextButton(onClick = { confirmJson = false; exportJson() }) { Text(stringResource(R.string.ev_json_yes)) }
            },
            dismissButton = { TextButton(onClick = { confirmJson = false }) { Text(stringResource(R.string.ev_cancel)) } }
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.ev_delete_title)) },
            text = { Text(stringResource(R.string.ev_delete_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    saveMessage = null
                    copied = null
                    scope.launch {
                        val cleared = withContext(Dispatchers.IO) { EvidenceExports.deleteAll(context) }
                        exportMessage = when (cleared) {
                            null -> res.getString(R.string.ev_export_busy)
                            true -> null
                            false -> res.getString(R.string.ev_delete_failed)
                        }
                        if (cleared == true && state.damaged.isNotEmpty()) confirmDamaged = true
                    }
                }) { Text(stringResource(R.string.ev_delete_all), color = riskFg(RiskLevel.HIGH)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.ev_cancel)) } }
        )
    }
    if (confirmDamaged) {
        AlertDialog(
            onDismissRequest = { confirmDamaged = false },
            title = { Text(stringResource(R.string.ev_damaged_delete_title)) },
            text = { Text(stringResource(R.string.ev_damaged_delete_body) + "\n" + state.damaged.joinToString("\n")) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDamaged = false
                    scope.launch {
                        val done = withContext(Dispatchers.IO) { EvidenceRepository.deleteDamaged(context) }
                        exportMessage = if (done) null else res.getString(R.string.ev_delete_failed)
                    }
                }) { Text(stringResource(R.string.ev_delete_copies), color = riskFg(RiskLevel.HIGH)) }
            },
            dismissButton = { TextButton(onClick = { confirmDamaged = false }) { Text(stringResource(R.string.ev_keep_them)) } }
        )
    }
}

@Composable
private fun Muted(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        content()
    }
}

@Composable
private fun IntegrityCard(state: RepoState, check: ChainCheck, onRetry: () -> Unit) {
    val unreadable = state.status == RepoStatus.Corrupted
    val unavailable = state.status == RepoStatus.Unavailable
    val broken = !state.chainIntact || check == ChainCheck.FAILED
    // Day 11 (B): "Chain intact" only after a check that passed on these records; an empty vault is neutral.
    val level = when {
        unreadable || broken -> RiskLevel.HIGH
        unavailable -> RiskLevel.MEDIUM
        check == ChainCheck.PASSED -> RiskLevel.LOW
        else -> null
    }
    val badge = stringResource(
        when {
            unavailable -> R.string.ev_badge_unavailable
            unreadable -> R.string.ev_badge_unreadable
            broken -> R.string.ev_badge_broken
            check == ChainCheck.PASSED -> R.string.ev_badge_intact
            else -> R.string.ev_badge_empty
        }
    )
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(level?.let { riskBg(it) } ?: MaterialTheme.colorScheme.surface).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            badge, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
            color = level?.let { riskFg(it) } ?: MaterialTheme.colorScheme.onSurface
        )
        if (unavailable) {
            Text(stringResource(R.string.ev_unavailable), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onRetry) { Text(stringResource(R.string.ev_try_again)) }
        } else if (unreadable) {
            Text(stringResource(R.string.ev_checking_again), style = MaterialTheme.typography.bodyMedium)
        } else {
            Text(
                pluralStringResource(R.plurals.ev_record_count, state.records.size, state.records.size),
                style = MaterialTheme.typography.bodyMedium
            )
        }
        Muted(stringResource(R.string.ev_tamper_evident))
    }
}

@Composable
private fun Chip(text: String, background: Color, foreground: Color) {
    Box(Modifier.clip(RoundedCornerShape(50)).background(background).padding(horizontal = 10.dp, vertical = 4.dp)) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = foreground)
    }
}

@Composable
private fun RecordCard(record: EvidenceRecord, directory: RbiDirectory?) {
    val info = remember(record.hash) { details(record, directory) }
    var expanded by remember(record.hash) { mutableStateOf(false) }
    var long by remember(record.hash) { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Muted(formatIst(record.timestampMillis))
        Text(
            when (record.source) {
                MANUAL_SOURCE -> stringResource(R.string.ev_added_by_hand)
                LINK_GUARD_SOURCE -> stringResource(R.string.ev_saved_from_link_guard)
                else -> record.source
            },
            fontWeight = FontWeight.SemiBold
        )
        if (info.categories.isNotEmpty()) Muted(stringResource(R.string.ev_reanalysed))
        val res = resources()
        val tags = info.linkGuard?.let { lg ->
            listOf(stringResource(R.string.ev_link_guard_level, stringResource(Localized.levelRes(lg.level)))) +
                lg.findings.filter { it.points > 0 }.map { Localized.finding(res, it) }
        } ?: info.threats.map { stringResource(Localized.categoryRes(it)) }
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            for (category in tags) {
                Chip(category, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (info.outsideHours) Chip(stringResource(R.string.ev_outside_hours), riskBg(RiskLevel.MEDIUM), riskFg(RiskLevel.MEDIUM))
        }
        Text(
            record.text,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = if (expanded) Int.MAX_VALUE else 3,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!expanded) long = it.hasVisualOverflow }
        )
        if (long) {
            TextButton(onClick = { expanded = !expanded }) { Text(stringResource(if (expanded) R.string.ev_show_less else R.string.ev_show_more)) }
        }
        WhatToDoButton(onEvidence = {})
    }
}
