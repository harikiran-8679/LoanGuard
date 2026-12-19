package com.yukthi.loanguard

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
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.yukthi.loanguard.core.EvidenceChain
import com.yukthi.loanguard.core.EvidenceRecord
import com.yukthi.loanguard.core.RbiDirectory
import com.yukthi.loanguard.core.LockState
import com.yukthi.loanguard.core.RiskLevel
import com.yukthi.loanguard.core.ThreatClassifier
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
fun EvidenceScreen(directory: RbiDirectory?) {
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
    if (lock.contentVisible) EvidenceContent(lock, directory) else LockCard(activity)
}

@Composable
private fun EvidenceContent(lock: LockState, directory: RbiDirectory?) {
    val context = LocalContext.current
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
    var exporting by remember { mutableStateOf(false) }
    var confirmSave by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmDamaged by remember { mutableStateOf(false) }
    val dropped by remember { EvidenceRepository.dropped(context) }.collectAsState()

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
            saveMessage = saveResultText(result)
        }
    }

    /** Exports the current records, or those of a set-aside file named [damagedName]. */
    fun export(damagedName: String? = null) {
        exporting = true
        exportMessage = null
        val snapshot = state
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                val old = damagedName?.let { EvidenceRepository.damagedRecords(context, it) }
                if (damagedName == null) PdfExporter.export(context, snapshot.records, snapshot.chainIntact)
                else if (old == null) ExportResult.Failed("This damaged file cannot be read, so it cannot be exported.")
                else PdfExporter.export(context, old, EvidenceChain.verify(old))
            }
            exporting = false
            when (result) {
                is ExportResult.Failed -> exportMessage = result.message
                is ExportResult.Done -> {
                    exportMessage = result.message
                    result.shareUri?.let { uri ->
                        val send = Intent(Intent.ACTION_SEND)
                            .setType("application/pdf")
                            .putExtra(Intent.EXTRA_STREAM, uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        context.startActivity(Intent.createChooser(send, "Share report"))
                    }
                }
            }
        }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { IntegrityCard(state, onRetry = { reload() }) }

        if (state.damaged.isNotEmpty()) {
            item {
                Section("Damaged file kept") {
                    Text(
                        "Your saved evidence could not be read. The damaged file was kept. New evidence is saved to a new record list.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    for (name in state.damaged) {
                        Muted(name)
                        TextButton(onClick = { export(name) }, enabled = !exporting) {
                            Text("Export its records, if readable")
                        }
                    }
                }
            }
        }

        item {
            if (lock.hasAuthenticator) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Require unlock")
                    Switch(
                        checked = lock.requireUnlock,
                        onCheckedChange = { EvidenceLock.setRequireUnlock(context, it) }
                    )
                }
            } else {
                NoScreenLockCard()
            }
        }

        if (dropped > 0) {
            item {
                Section("Not saved") {
                    Text(
                        if (dropped == 1) "1 threatening message arrived while saving was not possible."
                        else "$dropped threatening messages arrived while saving was not possible.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    TextButton(onClick = { EvidenceRepository.clearDropped(context) }) { Text("Clear this count") }
                }
            }
        }

        item {
            Section("Automatic capture") {
                Muted("Reads notifications on this phone only. Only threatening messages are saved. Nothing leaves the phone.")
                Text(
                    when {
                        !accessOn -> "Notification access is off"
                        running && !watching -> "Capture is on, but no apps are chosen"
                        running -> "Capture is running"
                        else -> "Access is on but capture is not running"
                    },
                    fontWeight = FontWeight.SemiBold,
                    color = if (accessOn && !running) riskFg(RiskLevel.HIGH) else MaterialTheme.colorScheme.onSurface
                )
                if (accessOn && !running) {
                    Button(onClick = { restartCaptureIfStopped(context) }, shape = RoundedCornerShape(14.dp)) {
                        Text("Restart capture")
                    }
                }
                OutlinedButton(
                    onClick = {
                        settingsMessage = if (openFirstScreen(context, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))) null
                        else "Open the phone's Settings and search for notification access."
                    },
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Open notification access settings") }
                Muted("On Android 13+, a sideloaded app needs: Settings > Apps > LoanGuard > top-right menu > Allow restricted settings.")
                settingsMessage?.let { Muted(it) }
            }
        }

        item {
            Section("Apps to watch") {
                AppsToWatch(shown) { watching = WatchedApps.get(context).watched.isNotEmpty() }
            }
        }

        // The list below opens in place; export is on this screen already.
        item { WhatToDoButton(onEvidence = {}) }

        item {
            Section("Keep capture alive") {
                Muted("Some phones stop apps in the background. In the phone's battery settings, allow LoanGuard to run in the background and to start automatically.")
                var batteryMessage by remember { mutableStateOf<String?>(null) }
                OutlinedButton(
                    onClick = {
                        val opened = openFirstScreen(
                            context,
                            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                        )
                        batteryMessage = if (opened) null else "Open the phone's Settings and look for battery settings."
                    },
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Open battery settings") }
                batteryMessage?.let { Muted(it) }
            }
        }

        item {
            Section("Add manually") {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it; saveMessage = null },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp),
                    shape = RoundedCornerShape(16.dp),
                    placeholder = { Text("Paste the message here") }
                )
                if (text.length > EvidenceLog.MAX_TEXT) Muted("Only the first 2,000 characters will be saved.")
                Button(
                    onClick = {
                        if (ThreatClassifier.classify(text, System.currentTimeMillis()).isThreat) save()
                        else confirmSave = true
                    },
                    enabled = text.isNotBlank() && state.canAppend,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Save as evidence", fontWeight = FontWeight.SemiBold) }
                if (!state.canAppend) {
                    Muted(
                        when (state.status) {
                            RepoStatus.Unavailable -> "Saved evidence is temporarily unavailable. Try again."
                            RepoStatus.Corrupted -> "New messages cannot be saved while the file is unreadable."
                            else -> "New messages cannot be added to changed records."
                        }
                    )
                }
                saveMessage?.let { Muted(it) }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { export() },
                    enabled = state.records.isNotEmpty() && !exporting,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = RoundedCornerShape(14.dp)
                ) { Text(if (exporting) "Creating PDF..." else "Export PDF", fontWeight = FontWeight.SemiBold) }
                exportMessage?.let { Muted(it) }
                TextButton(
                    onClick = { confirmDelete = true },
                    enabled = state.records.isNotEmpty() || state.status == RepoStatus.Corrupted || state.damaged.isNotEmpty()
                ) { Text("Delete all") }
            }
        }

        if (state.records.isEmpty() && state.status == RepoStatus.Empty) {
            item { Muted("Nothing is saved yet. If a threatening message arrives, you can keep a record of it here.") }
        }
        items(state.records.asReversed(), key = { it.index }) { RecordCard(it, directory) }
    }

    if (confirmSave) {
        AlertDialog(
            onDismissRequest = { confirmSave = false },
            text = { Text("This does not look like a threat. Save anyway?") },
            confirmButton = { TextButton(onClick = { confirmSave = false; save() }) { Text("Save anyway") } },
            dismissButton = { TextButton(onClick = { confirmSave = false }) { Text("Cancel") } }
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete all evidence?") },
            text = {
                Text("Every record saved in this app will be removed. This cannot be undone. PDF files you already exported are not deleted.")
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    saveMessage = null
                    scope.launch {
                        val cleared = withContext(Dispatchers.IO) {
                            PdfExporter.deleteCached(context)
                            EvidenceRepository.clearAll(context)
                        }
                        exportMessage = if (cleared) null else "Could not delete the file. Try again."
                        if (cleared && state.damaged.isNotEmpty()) confirmDamaged = true
                    }
                }) { Text("Delete all", color = riskFg(RiskLevel.HIGH)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }
    if (confirmDamaged) {
        AlertDialog(
            onDismissRequest = { confirmDamaged = false },
            title = { Text("Also delete damaged copies?") },
            text = { Text("These files will be removed for good:\n" + state.damaged.joinToString("\n")) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDamaged = false
                    scope.launch {
                        val done = withContext(Dispatchers.IO) { EvidenceRepository.deleteDamaged(context) }
                        exportMessage = if (done) null else "Could not delete the file. Try again."
                    }
                }) { Text("Delete copies", color = riskFg(RiskLevel.HIGH)) }
            },
            dismissButton = { TextButton(onClick = { confirmDamaged = false }) { Text("Keep them") } }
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
private fun IntegrityCard(state: RepoState, onRetry: () -> Unit) {
    val unreadable = state.status == RepoStatus.Corrupted
    val unavailable = state.status == RepoStatus.Unavailable
    val level = when {
        unreadable || !state.chainIntact -> RiskLevel.HIGH
        unavailable -> RiskLevel.MEDIUM
        else -> RiskLevel.LOW
    }
    val badge = when {
        unavailable -> "Temporarily unavailable"
        unreadable -> "File unreadable"
        !state.chainIntact -> "Chain broken: records were changed"
        else -> "Chain intact"
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(riskBg(level)).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(badge, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = riskFg(level))
        if (unavailable) {
            Text("Saved evidence is temporarily unavailable. Try again.", style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onRetry) { Text("Try again") }
        } else if (unreadable) {
            Text("The saved file could not be read. Checking again.", style = MaterialTheme.typography.bodyMedium)
        } else {
            Text(
                if (state.records.size == 1) "1 record" else "${state.records.size} records",
                style = MaterialTheme.typography.bodyMedium
            )
        }
        Muted("Tamper-evident: each record is linked to the one before it, so later changes can be detected.")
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
                MANUAL_SOURCE -> "Added by hand"
                LINK_GUARD_SOURCE -> "Saved from Link Guard"
                else -> record.source
            },
            fontWeight = FontWeight.SemiBold
        )
        if (info.categories.isNotEmpty()) Muted(REANALYSED)
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            for (category in info.categories) {
                Chip(category, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (info.outsideHours) Chip("outside 8am-7pm", riskBg(RiskLevel.MEDIUM), riskFg(RiskLevel.MEDIUM))
        }
        Text(
            record.text,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = if (expanded) Int.MAX_VALUE else 3,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!expanded) long = it.hasVisualOverflow }
        )
        if (long) {
            TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Show less" else "Show more") }
        }
        WhatToDoButton(onEvidence = {})
    }
}
