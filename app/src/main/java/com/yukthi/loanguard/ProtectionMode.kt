package com.yukthi.loanguard

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.core.content.edit
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.yukthi.loanguard.ui.theme.SecondaryButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yukthi.loanguard.core.AppReport
import com.yukthi.loanguard.core.AppRiskScorer
import com.yukthi.loanguard.core.InstalledApp
import com.yukthi.loanguard.core.ProtectStep
import com.yukthi.loanguard.core.ProtectionProgress
import com.yukthi.loanguard.core.RbiDirectory
import com.yukthi.loanguard.core.SensitiveAccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Saves only the tick bitmask. No app names, no message content. */
object ProtectionPrefs {
    private const val PREFS = "protection"
    private const val TICKS = "ticks"

    fun load(context: Context): ProtectionProgress = try {
        ProtectionProgress.restore(
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(TICKS, null)
        )
    } catch (e: Exception) {
        ProtectionProgress()
    }

    fun save(context: Context, progress: ProtectionProgress) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString(TICKS, progress.save()) }
    }
}

/** The last Device Scan result, in memory only, so Protection Mode can offer the same apps. */
object LastScan {
    var apps by mutableStateOf<List<InstalledApp>?>(null)
    var reports by mutableStateOf<List<AppReport>?>(null)
}

enum class Opened { SCREEN, FALLBACK, NONE }

/** The Settings screens Protection Mode opens. Each list is tried in order before the main Settings screen. */
object ProtectionIntents {
    private fun packageUri(pkg: String): Uri = Uri.fromParts("package", pkg, null)

    fun appInfo(pkg: String) = listOf(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri(pkg)))

    fun accessibility() = listOf(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))

    fun overlay(pkg: String?) = listOfNotNull(
        pkg?.let { Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, packageUri(it)) },
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
    )

    fun unknownApps(pkg: String?) = listOfNotNull(
        pkg?.let { Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, packageUri(it)) },
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
    )

    /** Tries each screen in turn, then the phone's main Settings. A missing screen never crashes. */
    fun open(context: Context, intents: List<Intent>): Opened {
        fun start(intent: Intent) {
            if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
        for (intent in intents) {
            try {
                start(intent)
                return Opened.SCREEN
            } catch (e: Exception) {
                // Phones differ: this screen may not exist here.
            }
        }
        return try {
            start(Intent(Settings.ACTION_SETTINGS))
            Opened.FALLBACK
        } catch (e: Exception) {
            Opened.NONE
        }
    }
}

/** Reads what the phone says is allowed for [pkg] right now. Null when the app is no longer installed. */
@Suppress("DEPRECATION")
private fun grantedNow(context: Context, pkg: String): Set<String>? = try {
    val pi = context.packageManager.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS)
    val names = pi.requestedPermissions ?: emptyArray()
    val flags = pi.requestedPermissionsFlags ?: IntArray(0)
    names.indices.filter { it < flags.size && flags[it] and PackageInfo.REQUESTED_PERMISSION_GRANTED != 0 }
        .map { names[it] }.toSet()
} catch (e: Exception) {
    null
}

@StringRes
private fun accessName(a: SensitiveAccess): Int = when (a) {
    SensitiveAccess.CONTACTS -> R.string.access_contacts
    SensitiveAccess.SMS -> R.string.access_sms
    SensitiveAccess.CALL_LOG -> R.string.access_call_log
    SensitiveAccess.PHONE -> R.string.access_phone
    SensitiveAccess.PHOTOS_FILES -> R.string.access_photos_files
    SensitiveAccess.CAMERA -> R.string.access_camera
    SensitiveAccess.MICROPHONE -> R.string.access_microphone
    SensitiveAccess.LOCATION -> R.string.access_location
    SensitiveAccess.CALENDAR -> R.string.access_calendar
}

/** Home entry point. */
@Composable
fun ProtectionCard(directory: RbiDirectory?, onEvidence: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(stringResource(R.string.protect_card_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(stringResource(R.string.protect_card_body), style = MaterialTheme.typography.bodyMedium)
        ProtectionModeButton(directory, onEvidence)
    }
}

/** Opens Protection Mode, with [app] already chosen when it comes from a Device Scan card. */
@Composable
fun ProtectionModeButton(directory: RbiDirectory?, onEvidence: () -> Unit, app: InstalledApp? = null) {
    var open by remember { mutableStateOf(false) }
    SecondaryButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
        Text(stringResource(R.string.protect_open))
    }
    if (open) {
        Dialog(onDismissRequest = { open = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            ProtectionMode(directory, app, onClose = { open = false }, onEvidence = { open = false; onEvidence() })
        }
    }
}

@Composable
private fun ProtectionMode(directory: RbiDirectory?, initial: InstalledApp?, onClose: () -> Unit, onEvidence: () -> Unit) {
    val context = LocalContext.current
    var progress by remember { mutableStateOf(ProtectionProgress.restore(null)) }
    LaunchedEffect(Unit) { progress = withContext(Dispatchers.IO) { ProtectionPrefs.load(context) } }
    // The chosen app is kept in memory only.
    var app by remember { mutableStateOf(initial) }
    var picking by remember { mutableStateOf(false) }
    var granted by remember { mutableStateOf<Set<String>?>(null) }
    var message by remember { mutableStateOf<Int?>(null) }

    fun refresh() {
        granted = app?.let { grantedNow(context, it.packageName) }
    }
    LaunchedEffect(app) { refresh() }

    fun go(intents: List<Intent>) {
        message = when (ProtectionIntents.open(context, intents)) {
            Opened.SCREEN -> null
            Opened.FALLBACK -> R.string.protect_open_failed
            Opened.NONE -> R.string.protect_open_failed_none
        }
    }

    fun forApp(action: (String) -> Unit) {
        val pkg = app?.packageName
        if (pkg == null) message = R.string.protect_need_app else action(pkg)
    }

    fun toggle(step: ProtectStep) {
        progress = progress.toggle(step)
        ProtectionPrefs.save(context, progress)
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TextButton(onClick = onClose) { Text(stringResource(R.string.protect_close)) }
            Text(stringResource(R.string.protect_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.protect_intro), style = MaterialTheme.typography.bodyMedium)
            ListenButton(protectionLines())
            Text(
                pluralStringResource(R.plurals.protect_progress, progress.total, progress.done, progress.total),
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold
            )
            LinearProgressIndicator(
                progress = { progress.done / progress.total.toFloat() }, modifier = Modifier.fillMaxWidth()
            )
            Muted(stringResource(R.string.protect_progress_note))
            message?.let { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }

            for (step in ProtectStep.entries) {
                StepCard(step, progress.isDone(step), onTick = { toggle(step) }) {
                    when (step) {
                        ProtectStep.EVIDENCE ->
                            Action(R.string.protect_step_evidence_action) { onEvidence() }

                        ProtectStep.APP_INFO -> {
                            app?.let {
                                Text(stringResource(R.string.protect_step_app_chosen, it.label), fontWeight = FontWeight.SemiBold)
                                Muted(it.packageName)
                                Muted(stringResource(R.string.protect_step_app_not_saved))
                            }
                            Action(if (app == null) R.string.protect_step_app_pick else R.string.protect_step_app_change) {
                                picking = true
                            }
                            if (app != null) Action(R.string.protect_step_app_action) { forApp { go(ProtectionIntents.appInfo(it)) } }
                        }

                        ProtectStep.PERMISSIONS -> {
                            val now = granted
                            if (app != null && now != null) {
                                val allowed = SensitiveAccess.allowed(now)
                                if (allowed.isEmpty()) {
                                    Muted(stringResource(R.string.protect_step_permissions_none))
                                } else {
                                    Text(stringResource(R.string.protect_step_permissions_now), style = MaterialTheme.typography.bodyMedium)
                                    for (a in allowed) FindingRow(stringResource(accessName(a)), MaterialTheme.colorScheme.error, small = true)
                                }
                                TextButton(onClick = { refresh() }) { Text(stringResource(R.string.protect_step_permissions_refresh)) }
                            }
                            Action(R.string.protect_step_permissions_action) { forApp { go(ProtectionIntents.appInfo(it)) } }
                        }

                        ProtectStep.ACCESSIBILITY_OVERLAY -> {
                            Action(R.string.protect_step_access_accessibility) {
                                go(ProtectionIntents.accessibility())
                            }
                            Action(R.string.protect_step_access_overlay) {
                                go(ProtectionIntents.overlay(app?.packageName))
                            }
                        }

                        ProtectStep.UNKNOWN_APPS -> {
                            if (app != null) Action(R.string.protect_step_unknown_app) {
                                forApp { go(ProtectionIntents.unknownApps(it)) }
                            }
                            Action(R.string.protect_step_unknown_all) { go(ProtectionIntents.unknownApps(null)) }
                        }

                        ProtectStep.UNINSTALL ->
                            Action(R.string.protect_step_uninstall_action) { forApp { go(ProtectionIntents.appInfo(it)) } }

                        ProtectStep.ACCOUNTS -> {
                            for (line in listOf(
                                R.string.protect_step_accounts_bank, R.string.protect_step_accounts_pin,
                                R.string.protect_step_accounts_forward, R.string.protect_step_accounts_helpline
                            )) FindingRow(stringResource(line), MaterialTheme.colorScheme.primary, small = true)
                        }

                        ProtectStep.REPORT -> {
                            Muted(stringResource(R.string.protect_step_report_care))
                            Action(R.string.protect_step_report_action) { onEvidence() }
                        }
                    }
                }
            }
            TextButton(onClick = {
                progress = progress.reset()
                ProtectionPrefs.save(context, progress)
            }) { Text(stringResource(R.string.protect_reset)) }
            Muted(stringResource(R.string.protect_footer))
        }
    }

    if (picking) {
        Dialog(onDismissRequest = { picking = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            AppPicker(directory, onPick = { app = it; picking = false; message = null }, onCancel = { picking = false })
        }
    }
}

/** The fixed text of every step, for Listen. The chosen app's name is not included. */
@Composable
private fun protectionLines(): List<String> {
    val lines = mutableListOf(stringResource(R.string.protect_intro))
    for (step in ProtectStep.entries) {
        val (title, why) = stepText(step)
        lines += stringResource(R.string.protect_step_number, step.ordinal + 1) + ". " + stringResource(title) + "."
        lines += stringResource(why)
        if (step == ProtectStep.ACCOUNTS) {
            lines += stringResource(R.string.protect_step_accounts_bank)
            lines += stringResource(R.string.protect_step_accounts_pin)
            lines += stringResource(R.string.protect_step_accounts_forward)
            lines += stringResource(R.string.protect_step_accounts_helpline)
        }
        if (step == ProtectStep.REPORT) lines += stringResource(R.string.protect_step_report_care)
    }
    return lines
}

private fun stepText(step: ProtectStep): Pair<Int, Int> = when (step) {
        ProtectStep.EVIDENCE -> R.string.protect_step_evidence_title to R.string.protect_step_evidence_why
        ProtectStep.APP_INFO -> R.string.protect_step_app_title to R.string.protect_step_app_why
        ProtectStep.PERMISSIONS -> R.string.protect_step_permissions_title to R.string.protect_step_permissions_why
        ProtectStep.ACCESSIBILITY_OVERLAY -> R.string.protect_step_access_title to R.string.protect_step_access_why
        ProtectStep.UNKNOWN_APPS -> R.string.protect_step_unknown_title to R.string.protect_step_unknown_why
        ProtectStep.UNINSTALL -> R.string.protect_step_uninstall_title to R.string.protect_step_uninstall_why
        ProtectStep.ACCOUNTS -> R.string.protect_step_accounts_title to R.string.protect_step_accounts_why
        ProtectStep.REPORT -> R.string.protect_step_report_title to R.string.protect_step_report_why
    }

@Composable
private fun StepCard(step: ProtectStep, done: Boolean, onTick: () -> Unit, actions: @Composable () -> Unit) {
    val (title, why) = stepText(step)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Muted(stringResource(R.string.protect_step_number, step.ordinal + 1))
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(stringResource(why), style = MaterialTheme.typography.bodyMedium)
        actions()
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .toggleable(value = done, role = Role.Checkbox, onValueChange = { onTick() }),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = done, onCheckedChange = null, modifier = Modifier.padding(12.dp))
            Text(stringResource(R.string.protect_mark_done))
        }
    }
}

@Composable
private fun Action(@StringRes label: Int, onClick: () -> Unit) {
    SecondaryButton(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(stringResource(label))
    }
}

@Composable
private fun Muted(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun AppPicker(directory: RbiDirectory?, onPick: (InstalledApp) -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    var failed by remember { mutableStateOf(false) }
    var showAll by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (LastScan.apps == null) {
            val read = withContext(Dispatchers.IO) {
                try {
                    val apps = InstalledAppsReader.read(context)
                    apps to AppRiskScorer.scan(apps, directory)
                } catch (e: Exception) {
                    null
                }
            }
            if (read == null) failed = true else {
                LastScan.apps = read.first
                LastScan.reports = read.second
            }
        }
    }
    val apps = LastScan.apps
    val flagged = LastScan.reports.orEmpty().map { it.app }
    val all = apps.orEmpty().filter { !it.isSystem }.sortedBy { it.label.lowercase() }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.safeDrawingPadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TextButton(onClick = onCancel) { Text(stringResource(R.string.pick_cancel)) }
            Text(stringResource(R.string.pick_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            when {
                failed -> Text(stringResource(R.string.pick_failed))
                apps == null -> {
                    Text(stringResource(R.string.pick_loading))
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                else -> {
                    if (!showAll && flagged.isEmpty()) Muted(stringResource(R.string.pick_none_flagged))
                    if (!showAll) {
                        TextButton(onClick = { showAll = true }) { Text(stringResource(R.string.pick_show_all)) }
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!showAll && flagged.isNotEmpty()) item { Muted(stringResource(R.string.pick_flagged)) }
                        items(if (showAll) all else flagged, key = { it.packageName }) { a ->
                            PickRow(a) { onPick(a) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PickRow(app: InstalledApp, onClick: () -> Unit) {
    val allowed = SensitiveAccess.allowed(app.granted).size
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surface)
            .clickable(role = Role.Button, onClick = onClick).padding(14.dp)
    ) {
        Text(app.label, fontWeight = FontWeight.SemiBold)
        Muted(app.packageName)
        if (allowed > 0) Muted(pluralStringResource(R.plurals.pick_allowed_count, allowed, allowed))
    }
}
