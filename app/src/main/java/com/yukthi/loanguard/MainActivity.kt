package com.yukthi.loanguard

import android.content.Intent
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import com.yukthi.loanguard.core.sharedMessage
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.LinearProgressIndicator
import androidx.activity.enableEdgeToEdge
import android.provider.Settings
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.fragment.app.FragmentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yukthi.loanguard.core.AppReport
import com.yukthi.loanguard.core.AppRiskScorer
import com.yukthi.loanguard.core.Access
import com.yukthi.loanguard.core.AppVerdict
import com.yukthi.loanguard.core.Exposure
import com.yukthi.loanguard.core.LinkAnalyzer
import com.yukthi.loanguard.core.CheckView
import com.yukthi.loanguard.core.DIRECTORY_SNAPSHOT_DATE
import com.yukthi.loanguard.core.DirectoryLoad
import com.yukthi.loanguard.core.checkView
import com.yukthi.loanguard.core.RiskLevel
import com.yukthi.loanguard.core.RiskResult
import com.yukthi.loanguard.ui.theme.LoanGuardTheme
import com.yukthi.loanguard.ui.theme.riskBg
import com.yukthi.loanguard.ui.theme.riskFg

class MainActivity : FragmentActivity() {
    // Text shared from WhatsApp, SMS or a browser, waiting to be put into Link Guard.
    private var shared by mutableStateOf<String?>(null)
    // An image shared from the gallery or a chat app, waiting to be read. Only its address is held.
    private var sharedImage by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // After a rotation or process death the screen restores its own text; do not apply the share again.
        if (savedInstanceState == null) {
            shared = sharedText(intent)
            sharedImage = sharedImage(intent)
            OcrEngine.clearLeftovers(this)
        }
        setContent {
            LoanGuardTheme {
                LoanGuardApp(
                    shared = shared, onSharedUsed = { shared = null },
                    sharedImage = sharedImage, onSharedImageUsed = { sharedImage = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        sharedText(intent)?.let { shared = it }
        sharedImage(intent)?.let { sharedImage = it }
    }

    @Suppress("DEPRECATION")
    private fun sharedImage(intent: Intent?): Uri? {
        if (intent?.action != Intent.ACTION_SEND || intent.type?.startsWith("image/") != true) return null
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
        return try {
            intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
        } catch (e: Exception) {
            null
        }
    }

    private fun sharedText(intent: Intent?): String? {
        if (intent?.action != Intent.ACTION_SEND) return null
        // Reopened from the recent apps list: the old share is not a new one.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
        return sharedMessage(
            intent.getCharSequenceExtra(Intent.EXTRA_TEXT), intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT)
        )
    }

    override fun onResume() {
        super.onResume()
        restartCaptureIfStopped(this)
    }

    override fun onStop() {
        super.onStop()
        // A rotation recreates the screen; that is not the user leaving.
        if (!isChangingConfigurations) EvidenceLock.lock()
    }
}

// ---------------------------------------------------------------- shell

@Composable
fun LoanGuardApp(shared: String?, onSharedUsed: () -> Unit, sharedImage: Uri?, onSharedImageUsed: () -> Unit) {
    val context = LocalContext.current
    val rbi = remember { DirectoryLoader.load(context) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    // Link Guard state lives here so it survives tab changes, rotation and process death.
    var text by rememberSaveable { mutableStateOf("") }
    var checked by rememberSaveable { mutableStateOf<String?>(null) }
    var truncated by rememberSaveable { mutableStateOf(false) }
    fun setText(value: String) {
        truncated = value.length > LinkAnalyzer.MAX_INPUT
        text = value.take(LinkAnalyzer.MAX_INPUT)
    }
    // The image being read. Held in memory only, never in saved state.
    var ocr by remember { mutableStateOf<OcrSession?>(null) }
    var retake by remember { mutableIntStateOf(0) }
    LaunchedEffect(sharedImage) {
        if (sharedImage != null) {
            ocr = OcrSession(sharedImage, null)
            EvidenceLock.lock()
            tab = 0
            onSharedImageUsed()
        }
    }
    ocr?.let { session ->
        OcrDialog(
            session,
            onAnalyse = {
                setText(it)
                checked = text
                tab = 0
                ocr = null
            },
            onClose = { ocr = null },
            onRetake = {
                ocr = null
                tab = 0
                retake++
            }
        )
    }
    LaunchedEffect(shared) {
        if (shared != null) {
            setText(shared)
            checked = text
            EvidenceLock.lock()
            tab = 0
            onSharedUsed()
        }
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            BottomTabs(tab) {
                if (it != 2) EvidenceLock.lock()
                tab = it
            }
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Header()
            when (tab) {
                0 -> LinkGuardScreen(
                    rbi, text, checked, truncated,
                    onText = { setText(it) },
                    onCheck = { checked = text },
                    onClear = { setText(""); checked = null },
                    onEvidence = { tab = 2 },
                    onImage = { ocr = it },
                    retake = retake
                )
                1 -> DeviceScanScreen(rbi, onEvidence = { tab = 2 })
                else -> EvidenceScreen(rbi.directory)
            }
        }
    }
}

@Composable
fun Header() {
    Column(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            "LoanGuard",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground
        )
        Pill("Works offline  \u00B7  nothing leaves this phone")
    }
}

@Composable
fun Pill(text: String) {
    Box(
        Modifier.clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.primaryContainer)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@Composable
fun BottomTabs(selected: Int, onSelect: (Int) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp) {
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TabPill("Link Guard", selected == 0, { onSelect(0) }, Modifier.weight(1f))
            TabPill("Device Scan", selected == 1, { onSelect(1) }, Modifier.weight(1f))
            TabPill("Evidence", selected == 2, { onSelect(2) }, Modifier.weight(1f))
        }
    }
}

@Composable
fun TabPill(label: String, active: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val bg = if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    val fg = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier.clip(RoundedCornerShape(14.dp)).background(bg).clickable(onClick = onClick).padding(vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = fg, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal)
    }
}

// ---------------------------------------------------------------- Link Guard

@Composable
fun LinkGuardScreen(
    rbi: DirectoryLoad,
    text: String,
    checked: String?,
    truncated: Boolean,
    onText: (String) -> Unit,
    onCheck: () -> Unit,
    onClear: () -> Unit,
    onEvidence: () -> Unit,
    onImage: (OcrSession) -> Unit,
    retake: Int
) {
    val view = checkView(text, checked)
    val result = remember(checked) { checked?.let { LinkAnalyzer.analyze(it, rbi.directory) } }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            "Got a loan offer? Check it first.",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            "Paste or share the message. It is read as text on this phone. Nothing is opened or sent.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedTextField(
            value = text,
            onValueChange = onText,
            modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp, max = 280.dp),
            shape = RoundedCornerShape(16.dp),
            placeholder = { Text("Paste message or link here") }
        )
        Button(
            onClick = onCheck,
            enabled = text.isNotBlank(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = RoundedCornerShape(14.dp)
        ) { Text("Check", fontWeight = FontWeight.SemiBold) }
        if (text.isNotBlank() || result != null) {
            TextButton(onClick = onClear) { Text("Clear") }
        }
        if (truncated) {
            Text(
                "Only the first 20,000 characters were checked.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        // A verdict is shown only for the exact text it was made from.
        val r = result
        if (view == CheckView.STALE) {
            Text("Press Check to update", style = MaterialTheme.typography.bodyMedium)
        } else if (r != null) {
            if (r.loanRelated) ResultCard(r) else NotLoanCard()
            if (r.level == RiskLevel.HIGH && checked != null) {
                SaveAsEvidence(checked)
                WhatToDoButton(onEvidence)
                ProtectionModeButton(rbi.directory, onEvidence)
            }
        }
        ReadImageCard(onImage, retake)
        ProtectionCard(rbi.directory, onEvidence)
        DirectoryNote(rbi)
    }
}

/** Works while the Evidence tab is locked: saving shows nothing that is already stored. */
@Composable
fun SaveAsEvidence(message: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember(message) { mutableStateOf<String?>(null) }
    OutlinedButton(
        onClick = {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    EvidenceRepository.addThreat(context, LINK_GUARD_SOURCE, message, System.currentTimeMillis())
                }
                status = saveResultText(result)
            }
        },
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        shape = RoundedCornerShape(14.dp)
    ) { Text("Save as evidence") }
    status?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---------------------------------------------------------------- Device Scan

@Composable
fun DeviceScanScreen(rbi: DirectoryLoad, onEvidence: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Kept in memory for this run of the app, so Protection Mode can offer the same apps.
    val reports = LastScan.reports
    var failed by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("Scan this phone", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Looks only at the app list, where each app came from, and its permissions. Never app contents.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        enabled = !scanning,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        shape = RoundedCornerShape(14.dp),
                        onClick = {
                            scanning = true
                            failed = false
                            scope.launch {
                                val read = withContext(Dispatchers.IO) {
                                    try {
                                        val apps = InstalledAppsReader.read(context)
                                        apps to AppRiskScorer.scan(apps, rbi.directory)
                                    } catch (e: Exception) {
                                        null
                                    }
                                }
                                LastScan.apps = read?.first
                                LastScan.reports = read?.second
                                failed = read == null
                                scanning = false
                            }
                        }
                    ) { Text(if (scanning) "Scanning..." else "Scan", fontWeight = FontWeight.SemiBold) }
                    if (scanning) LinearProgressIndicator(Modifier.fillMaxWidth())
                    val message = when {
                        failed -> "Could not scan this phone. Try again."
                        reports?.none { it.result.score > 0 } == true -> "No risky loan apps found. This is not a guarantee."
                        else -> null
                    }
                    message?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    DirectoryNote(rbi)
                }
            }
            items(reports.orEmpty()) { r -> AppCard(r, rbi, onEvidence) }
        }
    }
}

// ---------------------------------------------------------------- shared pieces

@Composable
fun DirectoryNote(rbi: DirectoryLoad) {
    val count = rbi.directory?.entries?.size
    Text(
        if (count == null) "RBI directory could not be loaded"
        else "RBI directory snapshot: $count apps (downloaded $DIRECTORY_SNAPSHOT_DATE)",
        style = MaterialTheme.typography.bodySmall,
        color = if (count == null) riskFg(RiskLevel.HIGH) else MaterialTheme.colorScheme.onSurfaceVariant
    )
}

fun levelWord(level: RiskLevel): String = when (level) {
    RiskLevel.HIGH -> "High risk"
    RiskLevel.MEDIUM -> "Be careful"
    RiskLevel.LOW -> "Low risk"
}

fun levelAdvice(level: RiskLevel): String = when (level) {
    RiskLevel.HIGH -> "Do not pay any fee, install the app, or share an OTP or your contacts."
    RiskLevel.MEDIUM -> "Be careful. Confirm the lender in RBI's directory before you go further."
    RiskLevel.LOW -> "No strong red flags, but this is not a guarantee. Confirm the lender in RBI's directory before sharing documents."
}

@Composable
fun ResultCard(result: RiskResult) {
    val fg = riskFg(result.level)
    var expanded by remember(result) { mutableStateOf(false) }
    val shown = if (expanded) result.findings else result.findings.take(3)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(riskBg(result.level)).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(levelWord(result.level), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = fg)
            Text("${result.score} / 100", style = MaterialTheme.typography.titleMedium, color = fg)
        }
        ScoreBar(result.score / 100f, fg)
        Text(levelAdvice(result.level), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        for (f in shown) {
            FindingRow(f.explanation, if (f.points > 0) fg else MaterialTheme.colorScheme.outline)
        }
        if (result.findings.size > 3) {
            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "Show fewer" else "Show all ${result.findings.size} reasons")
            }
        }
        Text("Signals, not a verdict.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun NotLoanCard() {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Not a loan message", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(
            "No loan offer or financial risk signals were found in this message.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun ScoreBar(fraction: Float, color: Color) {
    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(color.copy(alpha = 0.2f))) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().background(color))
    }
}

@Composable
fun FindingRow(text: String, dot: Color, small: Boolean = false) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.padding(top = 7.dp).size(6.dp).clip(CircleShape).background(dot))
        Text(
            text,
            style = if (small) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
fun AppCard(r: AppReport, rbi: DirectoryLoad, onEvidence: () -> Unit) {
    // "Review permissions" and a low result are information, so they carry no warning colour.
    val warning = r.verdict == AppVerdict.HIGH || r.verdict == AppVerdict.CAREFUL
    val accent = if (warning) riskFg(r.result.level) else MaterialTheme.colorScheme.outline
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(r.app.label, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            val pill = when (r.verdict) {
                AppVerdict.REVIEW_PERMISSIONS -> MaterialTheme.colorScheme.surfaceVariant
                else -> riskBg(r.result.level)
            }
            Box(Modifier.clip(RoundedCornerShape(50)).background(pill).padding(horizontal = 10.dp, vertical = 4.dp)) {
                Text(
                    if (r.verdict == AppVerdict.REVIEW_PERMISSIONS) "Review permissions"
                    else "${levelWord(r.result.level)} \u00B7 ${r.result.score}",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (r.verdict == AppVerdict.REVIEW_PERMISSIONS) MaterialTheme.colorScheme.onSurfaceVariant
                    else riskFg(r.result.level)
                )
            }
        }
        Text(r.app.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (r.indicators.isNotEmpty()) {
            CardHeading("Warning signs")
            for (f in r.indicators) {
                FindingRow(
                    if (f.points > 0) "${f.explanation} (+${f.points})" else f.explanation,
                    if (f.points > 0) accent else MaterialTheme.colorScheme.outline, small = true
                )
            }
        }
        if (r.exposure.isNotEmpty()) {
            CardHeading("What it can access")
            for (e in r.exposure) {
                FindingRow(exposureLine(e), if (e.points > 0) accent else MaterialTheme.colorScheme.outline, small = true)
            }
        }
        r.identityNote?.let {
            CardHeading("RBI directory")
            FindingRow(it, MaterialTheme.colorScheme.outline, small = true)
        }
        if (r.result.score > 0 || r.verdict == AppVerdict.REVIEW_PERMISSIONS) {
            val context = LocalContext.current
            var message by remember { mutableStateOf<String?>(null) }
            TextButton(onClick = {
                val opened = openFirstScreen(
                    context,
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", r.app.packageName, null))
                )
                message = if (opened) null else "Open the phone's Settings, then Apps, to review it."
            }) { Text("Review app") }
            message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
        if (r.verdict == AppVerdict.HIGH) ProtectionModeButton(rbi.directory, onEvidence, r.app)
    }
}

@Composable
private fun CardHeading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp)
    )
}

private fun exposureLine(e: Exposure): String {
    val line = when (e.access) {
        Access.ALLOWED -> "Allowed: ${e.what}."
        Access.ASKED_ONLY -> "Asked for, not allowed now: ${e.what}."
        Access.SPECIAL -> "Asks to ${e.what}. Check in Settings if it is on."
    }
    return if (e.points > 0) "$line (+${e.points})" else line
}
