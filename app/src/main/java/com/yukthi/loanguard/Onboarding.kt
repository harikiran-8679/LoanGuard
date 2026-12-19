package com.yukthi.loanguard

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.yukthi.loanguard.core.ExistingUserSignals
import com.yukthi.loanguard.core.OnboardingFlags
import com.yukthi.loanguard.core.OnboardingFlow
import com.yukthi.loanguard.core.RiskLevel
import com.yukthi.loanguard.core.ShieldState
import com.yukthi.loanguard.core.ShieldStatus
import com.yukthi.loanguard.ui.theme.riskBg
import com.yukthi.loanguard.ui.theme.riskFg
import kotlinx.coroutines.delay
import java.io.File

// ---------------------------------------------------------------- storage and signals

/** Day 9: the first-run guide's two flags, in the "onboarding" preferences file. Written with commit. */
object OnboardingStore {
    private const val PREFS = "onboarding"
    private const val DONE = "done"
    private const val IN_PROGRESS = "in_progress"
    private const val VERSION = "version"
    private const val CURRENT_VERSION = 1

    private class Flags(context: Context) : OnboardingFlags {
        private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        override var done: Boolean
            get() = prefs.getBoolean(DONE, false)
            set(value) = prefs.edit(commit = true) {
                putBoolean(DONE, value)
                if (value) putInt(VERSION, CURRENT_VERSION)
            }
        override var inProgress: Boolean
            get() = prefs.getBoolean(IN_PROGRESS, false)
            set(value) = prefs.edit(commit = true) { putBoolean(IN_PROGRESS, value) }
    }

    fun flow(context: Context): OnboardingFlow = OnboardingFlow(Flags(context))

    /**
     * Signs of an install that was in use before. Existence checks only: no evidence is read or decrypted, and the
     * evidence key is not touched.
     */
    fun signals(context: Context): ExistingUserSignals {
        val prefsDir = File(context.dataDir, "shared_prefs")
        fun prefsFile(name: String) = File(prefsDir, "$name.xml").exists()
        val updated = try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            info.lastUpdateTime > info.firstInstallTime
        } catch (e: Exception) {
            false
        }
        val evidenceFiles = context.filesDir.list().orEmpty().any { it.startsWith("evidence.bin") }
        return ExistingUserSignals(
            updatedInPlace = updated,
            languageSaved = AppLanguage.saved(context) != null,
            watchedAppsChosen = WatchedApps.get(context).watched.isNotEmpty(),
            evidenceDataExists = evidenceFiles || prefsFile("capture") || prefsFile("lock"),
            notificationAccessGranted = accessGranted(context),
            protectionTicksExist = prefsFile("protection")
        )
    }
}

private tailrec fun Context.componentActivity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.componentActivity()
    else -> null
}

/**
 * Whether notification access is granted, asked of the system service directly where it can be (API 27+). The settings
 * list that [hasNotificationAccess] reads was seen to stay stale for some seconds after returning from Settings on the
 * emulator, which left the status on "off" while the listener was already connected. API 26 uses [hasNotificationAccess].
 */
private fun accessGranted(context: Context): Boolean = try {
    if (Build.VERSION.SDK_INT >= 27) {
        context.getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(ComponentName(context, ThreatNotificationService::class.java))
    } else {
        hasNotificationAccess(context)
    }
} catch (e: Exception) {
    hasNotificationAccess(context)
}

private fun notificationSettings() = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)

private fun appInfo(context: Context) =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))

// ---------------------------------------------------------------- status

/**
 * The Threat Shield state for display. Re-read when the screen resumes and when [refreshKey] changes; follows the
 * listener's connection as it changes. One grace timer: granted but not connected shows as connecting for
 * [ShieldStatus.GRACE_MILLIS], then as not connected. It restarts only when access or connection changes.
 */
@Composable
fun rememberShieldState(refreshKey: Any?, restartOnResume: Boolean = false): ShieldState {
    val context = LocalContext.current
    val running by CaptureStatus.running.collectAsState()
    var access by remember { mutableStateOf(accessGranted(context)) }
    var apps by remember { mutableIntStateOf(WatchedApps.get(context).watched.size) }
    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(refreshKey) {
        access = accessGranted(context)
        apps = WatchedApps.get(context).watched.size
    }
    // The system can store the access change a moment after the screen resumes; when the listener connects or
    // disconnects, read access again so the line never stays on "off" while the listener is connected.
    LaunchedEffect(running) { access = accessGranted(context) }
    val activity = context.componentActivity()
    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                access = accessGranted(context)
                apps = WatchedApps.get(context).watched.size
                if (restartOnResume) restartCaptureIfStopped(context)
            }
        }
        activity?.lifecycle?.addObserver(observer)
        onDispose { activity?.lifecycle?.removeObserver(observer) }
    }
    LaunchedEffect(access, running) {
        waited = false
        if (access && !running) {
            delay(ShieldStatus.GRACE_MILLIS)
            waited = true
        }
    }
    return ShieldStatus.of(access, running, apps, waited)
}

private fun chipText(state: ShieldState) = when (state) {
    ShieldState.ACTIVE -> R.string.shield_active
    ShieldState.NO_APPS -> R.string.shield_no_apps
    ShieldState.CONNECTING -> R.string.shield_connecting
    ShieldState.NOT_CONNECTED -> R.string.shield_not_connected
    ShieldState.OFF -> R.string.shield_off
}

/** The compact status in the header. Tapping it opens one small dialog; nothing ever pops up on its own. */
@Composable
fun ShieldChip(state: ShieldState, onChooseApps: () -> Unit) {
    // Not saved: after a restart or rotation the dialog never reappears on its own.
    var open by remember { mutableStateOf(false) }
    val warn = state == ShieldState.NOT_CONNECTED
    val bg = when {
        warn -> riskBg(RiskLevel.MEDIUM)
        state == ShieldState.ACTIVE -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val fg = when {
        warn -> riskFg(RiskLevel.MEDIUM)
        state == ShieldState.ACTIVE -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(
        stringResource(chipText(state)),
        style = MaterialTheme.typography.labelMedium,
        color = fg,
        modifier = Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(50))
            .clickable(role = Role.Button) { open = true }
            .background(bg).padding(horizontal = 12.dp, vertical = 14.dp)
            .semantics { liveRegion = LiveRegionMode.Polite }
    )
    if (open) ShieldDialog(state, onClose = { open = false }, onChooseApps = {
        open = false
        onChooseApps()
    })
}

@Composable
private fun ShieldDialog(state: ShieldState, onClose: () -> Unit, onChooseApps: () -> Unit) {
    val context = LocalContext.current
    val res = LocalResources.current
    var failed by remember { mutableStateOf<String?>(null) }
    fun openSettings() {
        failed = if (openFirstScreen(context, notificationSettings())) null else res.getString(R.string.ev_access_failed)
        if (failed == null) onClose()
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(chipText(state))) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(
                        when (state) {
                            ShieldState.OFF -> R.string.shield_info_off
                            ShieldState.CONNECTING -> R.string.shield_info_connecting
                            ShieldState.NOT_CONNECTED -> R.string.shield_info_not_connected
                            ShieldState.NO_APPS -> R.string.shield_info_no_apps
                            ShieldState.ACTIVE -> R.string.shield_info_active
                        }
                    )
                )
                failed?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                when (state) {
                    ShieldState.OFF -> TextButton(onClick = { openSettings() }) { Text(stringResource(R.string.ob_open_settings)) }
                    ShieldState.CONNECTING, ShieldState.NOT_CONNECTED -> {
                        TextButton(onClick = {
                            restartCaptureIfStopped(context)
                            onClose()
                        }) { Text(stringResource(R.string.shield_try_again)) }
                        TextButton(onClick = { openSettings() }) { Text(stringResource(R.string.ob_open_settings)) }
                    }
                    ShieldState.NO_APPS -> TextButton(onClick = onChooseApps) { Text(stringResource(R.string.shield_choose_apps)) }
                    ShieldState.ACTIVE -> {}
                }
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.ob_close)) } }
    )
}

// ---------------------------------------------------------------- the guide

/**
 * The three-step guide. [firstRun] is false when it was reopened from the menu: then it changes no onboarding flag.
 * [onFinish] gets true when the user asked to go to the Evidence tab.
 */
@Composable
fun OnboardingScreen(firstRun: Boolean, step: Int, onStep: (Int) -> Unit, onFinish: (Boolean) -> Unit) {
    // Back goes to the previous step. On step 1 of the first run it behaves as usual; a reopened guide just closes.
    BackHandler(enabled = step > 1 || !firstRun) { if (step > 1) onStep(step - 1) else onFinish(false) }
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                stringResource(R.string.ob_step, step),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            when (step) {
                1 -> WelcomeStep(firstRun)
                2 -> ShieldStep(firstRun, onSkip = { onStep(3) })
                else -> StartStep(onFinish)
            }
            if (step < 3) {
                Button(
                    onClick = { onStep(step + 1) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    shape = RoundedCornerShape(14.dp)
                ) { Text(stringResource(R.string.ob_next)) }
            }
            if (step > 1) {
                TextButton(onClick = { onStep(step - 1) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.ob_back))
                }
            }
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.semantics { heading() }
    )
}

@Composable
private fun Body(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
}

@Composable
private fun WelcomeStep(firstRun: Boolean) {
    val context = LocalContext.current
    val current = remember { AppLanguage.current(context) }
    Heading(stringResource(R.string.ob_welcome_title))
    Body(stringResource(R.string.ob_welcome_body))
    Text(
        stringResource(R.string.ob_language),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.semantics { heading() }
    )
    val names = listOf(
        "en" to stringResource(R.string.language_english),
        "hi" to stringResource(R.string.language_hindi),
        "te" to stringResource(R.string.language_telugu)
    )
    for ((tag, name) in names) {
        val onClick = {
            // The in-progress flag is written before the language, so a closed app resumes the guide.
            OnboardingStore.flow(context).beforeSetupChange(firstRun)
            AppLanguage.set(context, tag)
            if (tag != current) context.componentActivity()?.recreate()
        }
        val modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
        val shape = RoundedCornerShape(14.dp)
        if (tag == current) {
            Button(onClick = onClick, modifier = modifier, shape = shape) {
                Text(name, style = MaterialTheme.typography.titleMedium)
            }
        } else {
            OutlinedButton(onClick = onClick, modifier = modifier, shape = shape) {
                Text(name, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun ShieldStep(firstRun: Boolean, onSkip: () -> Unit) {
    val context = LocalContext.current
    val res = LocalResources.current
    // Saved, so it survives the process being stopped while the user is in Settings.
    var askedSettings by rememberSaveable { mutableStateOf(false) }
    var failed by rememberSaveable { mutableStateOf(false) }
    val state = rememberShieldState(Unit, restartOnResume = true)
    Heading(stringResource(R.string.ob_shield_title))
    Body(stringResource(R.string.ob_shield_body))
    Body(stringResource(R.string.ob_shield_apps))
    Body(stringResource(R.string.ob_shield_private))
    Text(
        stringResource(
            when (state) {
                ShieldState.OFF -> R.string.ob_access_off
                ShieldState.CONNECTING -> R.string.ob_access_connecting
                ShieldState.NOT_CONNECTED -> R.string.ob_access_not_connected
                ShieldState.NO_APPS, ShieldState.ACTIVE -> R.string.ob_access_connected
            }
        ),
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = FontWeight.SemiBold,
        color = if (state == ShieldState.NOT_CONNECTED) riskFg(RiskLevel.MEDIUM) else MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    )
    Button(
        onClick = {
            OnboardingStore.flow(context).beforeSetupChange(firstRun)
            askedSettings = true
            failed = !openFirstScreen(context, notificationSettings())
        },
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        shape = RoundedCornerShape(14.dp)
    ) { Text(stringResource(R.string.ob_open_settings)) }
    if (failed) Body(res.getString(R.string.ev_access_failed))
    // Android 13+ can grey out the switch for an app installed from a file; only shown when access is still off.
    if (askedSettings && state == ShieldState.OFF) {
        Text(stringResource(R.string.ev_restricted), style = MaterialTheme.typography.bodyMedium)
        OutlinedButton(
            onClick = { openFirstScreen(context, appInfo(context)) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = RoundedCornerShape(14.dp)
        ) { Text(stringResource(R.string.ob_open_app_info)) }
    }
    // Skipping is not an error and is never asked about again.
    TextButton(onClick = onSkip, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(stringResource(R.string.ob_skip), style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun StartStep(onFinish: (Boolean) -> Unit) {
    val state = rememberShieldState(Unit)
    Heading(stringResource(R.string.ob_start_title))
    for (row in listOf(R.string.ob_row_link, R.string.ob_row_scan, R.string.ob_row_evidence)) {
        Text(
            stringResource(row),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surface).padding(16.dp)
        )
    }
    Text(
        stringResource(chipText(state)),
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    )
    if (state == ShieldState.NO_APPS) {
        Body(stringResource(R.string.ob_choose_apps))
        OutlinedButton(
            onClick = { onFinish(true) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = RoundedCornerShape(14.dp)
        ) { Text(stringResource(R.string.ob_open_evidence)) }
    }
    Button(
        onClick = { onFinish(false) },
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        shape = RoundedCornerShape(14.dp)
    ) { Text(stringResource(R.string.ob_start)) }
}
