package com.yukthi.loanguard

import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectable
import android.content.Context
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yukthi.loanguard.core.AppReport
import com.yukthi.loanguard.core.AppRiskScorer
import com.yukthi.loanguard.core.AppVerdict
import com.yukthi.loanguard.core.InstallSource
import com.yukthi.loanguard.core.LinkAnalyzer
import com.yukthi.loanguard.core.OcrQualityLevel
import com.yukthi.loanguard.core.OcrResult
import com.yukthi.loanguard.core.ResultView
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
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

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
            // Day 8: share copies of evidence exports left by an earlier run.
            EvidenceExports.cleanStartup(this)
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
    // Where the text and the checked text came from: the effective OCR quality name, or null for typed text. Saved
    // together with the text, so an OCR-derived result is never shown without its "read from a picture" wording.
    var textOcr by rememberSaveable { mutableStateOf<String?>(null) }
    var checkedOcr by rememberSaveable { mutableStateOf<String?>(null) }
    fun setText(value: String) {
        truncated = value.length > LinkAnalyzer.MAX_INPUT
        text = value.take(LinkAnalyzer.MAX_INPUT)
    }
    fun ocrLevel(name: String?) = name?.let { n -> OcrQualityLevel.entries.firstOrNull { it.name == n } ?: OcrQualityLevel.UNREADABLE }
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
            onAnalyse = { value, quality ->
                setText(value)
                textOcr = quality?.name
                checked = text
                checkedOcr = textOcr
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
            textOcr = null
            checked = text
            checkedOcr = null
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
                    rbi, text, checked, truncated, ocrLevel(checkedOcr),
                    onText = {
                        setText(it)
                        textOcr = OcrResult.afterEdit(ocrLevel(textOcr), text)?.name
                    },
                    onCheck = {
                        checked = text
                        checkedOcr = textOcr
                    },
                    onClear = {
                        setText("")
                        checked = null
                        textOcr = null
                        checkedOcr = null
                    },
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
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f)
            )
            LanguageButton()
        }
        Pill(stringResource(R.string.header_offline))
    }
}

/** Each language is always shown in its own script. */
@Composable
fun LanguageButton() {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    val names = mapOf(
        "en" to stringResource(R.string.language_english),
        "hi" to stringResource(R.string.language_hindi),
        "te" to stringResource(R.string.language_telugu)
    )
    val current = remember { AppLanguage.current(context) }
    Box {
        TextButton(onClick = { open = true }) { Text(names[current] ?: names.getValue("en")) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for ((tag, name) in names) {
                DropdownMenuItem(
                    text = { Text(name, fontWeight = if (tag == current) FontWeight.SemiBold else FontWeight.Normal) },
                    onClick = {
                        open = false
                        if (tag != current) {
                            AppLanguage.set(context, tag)
                            context.findActivityOrNull()?.recreate()
                        }
                    }
                )
            }
        }
    }
}

private tailrec fun Context.findActivityOrNull(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivityOrNull()
    else -> null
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
            TabPill(stringResource(R.string.tab_link_guard), selected == 0, { onSelect(0) }, Modifier.weight(1f))
            TabPill(stringResource(R.string.tab_device_scan), selected == 1, { onSelect(1) }, Modifier.weight(1f))
            TabPill(stringResource(R.string.tab_evidence), selected == 2, { onSelect(2) }, Modifier.weight(1f))
        }
    }
}

@Composable
fun TabPill(label: String, active: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val bg = if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    val fg = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).background(bg)
            .selectable(selected = active, role = Role.Tab, onClick = onClick).padding(horizontal = 4.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        // One line at any font size: the label shrinks a little instead of wrapping (font scale 2.0, hi and te).
        val style = MaterialTheme.typography.bodyLarge
        BasicText(
            label,
            style = style.copy(color = fg, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal, textAlign = TextAlign.Center),
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp)
        )
    }
}

// ---------------------------------------------------------------- Link Guard

@Composable
fun LinkGuardScreen(
    rbi: DirectoryLoad,
    text: String,
    checked: String?,
    truncated: Boolean,
    /** Effective OCR quality of [checked], or null when it was typed. */
    checkedOcr: OcrQualityLevel?,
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
            stringResource(R.string.lg_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            stringResource(R.string.lg_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedTextField(
            value = text,
            onValueChange = onText,
            modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp, max = 280.dp),
            shape = RoundedCornerShape(16.dp),
            placeholder = { Text(stringResource(R.string.lg_placeholder)) }
        )
        Button(
            onClick = onCheck,
            enabled = text.isNotBlank(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = RoundedCornerShape(14.dp)
        ) { Text(stringResource(R.string.lg_check), fontWeight = FontWeight.SemiBold) }
        if (text.isNotBlank() || result != null) {
            TextButton(onClick = onClear) { Text(stringResource(R.string.lg_clear)) }
        }
        if (truncated) {
            Text(
                stringResource(R.string.lg_truncated),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        // A verdict is shown only for the exact text it was made from.
        val r = result
        if (view == CheckView.STALE) {
            Text(stringResource(R.string.lg_stale), style = MaterialTheme.typography.bodyMedium)
        } else if (r != null) {
            // Display only: an OCR-derived LOW or not-loan result never reads as calm. Scores are unchanged.
            when (OcrResult.view(if (r.loanRelated) r.level else RiskLevel.LOW, checkedOcr)) {
                ResultView.NORMAL -> if (r.loanRelated) ResultCard(r) else NotLoanCard()
                ResultView.OCR_WITH_NOTE -> ResultCard(r, fromPicture = true)
                ResultView.OCR_NO_SIGNS -> OcrNoticeCard(R.string.lg_ocr_no_signs_title, R.string.lg_ocr_no_signs_body)
                ResultView.OCR_NOT_ENOUGH -> OcrNoticeCard(R.string.lg_ocr_not_enough_title, R.string.lg_ocr_not_enough_body)
            }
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
    val res = LocalResources.current
    val scope = rememberCoroutineScope()
    var status by remember(message) { mutableStateOf<String?>(null) }
    OutlinedButton(
        onClick = {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    EvidenceRepository.addThreat(context, LINK_GUARD_SOURCE, message, System.currentTimeMillis())
                }
                status = res.getString(Localized.saveResultRes(result))
            }
        },
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        shape = RoundedCornerShape(14.dp)
    ) { Text(stringResource(R.string.lg_save_evidence)) }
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
                    Text(stringResource(R.string.scan_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text(
                        stringResource(R.string.scan_body),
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
                    ) { Text(stringResource(if (scanning) R.string.scan_scanning else R.string.scan_button), fontWeight = FontWeight.SemiBold) }
                    if (scanning) LinearProgressIndicator(Modifier.fillMaxWidth())
                    val message = when {
                        failed -> stringResource(R.string.scan_failed)
                        reports?.none { it.result.score > 0 } == true -> stringResource(R.string.scan_none)
                        else -> null
                    }
                    message?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    DirectoryNote(rbi)
                    ScanLimits()
                }
            }
            items(reports.orEmpty()) { r -> AppCard(r, rbi, onEvidence) }
        }
    }
}

/** Honest limits of Device Scan, always shown above the results. */
@Composable
fun ScanLimits() {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.scan_limits_title), style = MaterialTheme.typography.labelLarge)
        for (line in listOf(
            R.string.scan_limit_offline, R.string.scan_limit_permissions, R.string.scan_limit_rbi,
            R.string.scan_limit_identity, R.string.scan_limit_behaviour
        )) FindingRow(stringResource(line), MaterialTheme.colorScheme.outline, small = true)
    }
}

// ---------------------------------------------------------------- shared pieces

@Composable
fun DirectoryNote(rbi: DirectoryLoad) {
    val count = rbi.directory?.entries?.size
    Text(
        if (count == null) stringResource(R.string.directory_failed)
        else pluralStringResource(R.plurals.directory_snapshot, count, count, DIRECTORY_SNAPSHOT_DATE),
        style = MaterialTheme.typography.bodySmall,
        color = if (count == null) riskFg(RiskLevel.HIGH) else MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/** English level words, kept for the PDF, which stays in English. */
fun levelWord(level: RiskLevel): String = when (level) {
    RiskLevel.HIGH -> "High risk"
    RiskLevel.MEDIUM -> "Be careful"
    RiskLevel.LOW -> "Low risk"
}


@Composable
fun ResultCard(result: RiskResult, fromPicture: Boolean = false) {
    val fg = riskFg(result.level)
    var expanded by remember(result) { mutableStateOf(false) }
    val shown = if (expanded) result.findings else result.findings.take(3)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(riskBg(result.level)).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Localized.levelRes(result.level)), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = fg)
            Text(stringResource(R.string.score_out_of, result.score), style = MaterialTheme.typography.titleMedium, color = fg)
        }
        ScoreBar(result.score / 100f, fg)
        if (fromPicture) {
            Text(stringResource(R.string.lg_ocr_note), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        }
        Text(stringResource(Localized.adviceRes(result.level)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        if (result.level == RiskLevel.HIGH) {
            // Fixed advice only. The message and its reasons (which can quote a link or a name) are never spoken.
            ListenButton(listOf(stringResource(R.string.level_high), stringResource(R.string.advice_high)))
        }
        for (f in shown) {
            FindingRow(Localized.finding(resources(), f), if (f.points > 0) fg else MaterialTheme.colorScheme.outline)
        }
        if (result.findings.size > 3) {
            TextButton(onClick = { expanded = !expanded }) {
                Text(
                    if (expanded) stringResource(R.string.lg_show_fewer)
                    else pluralStringResource(R.plurals.lg_show_all_reasons, result.findings.size, result.findings.size)
                )
            }
        }
        Text(stringResource(R.string.lg_signals_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** For text read from a picture: neutral colours, no level word, never "safe". */
@Composable
fun OcrNoticeCard(title: Int, body: Int) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(stringResource(body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(R.string.lg_ocr_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun NotLoanCard() {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(stringResource(R.string.lg_not_loan_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(
            stringResource(R.string.lg_not_loan_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun ScoreBar(fraction: Float, color: Color) {
    // The score is also written as text next to the level, so the bar is read as a progress value only.
    Box(Modifier.fillMaxWidth().height(6.dp).semantics { progressBarRangeInfo = ProgressBarRangeInfo(fraction.coerceIn(0f, 1f), 0f..1f) }.clip(RoundedCornerShape(3.dp)).background(color.copy(alpha = 0.2f))) {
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
                    if (r.verdict == AppVerdict.REVIEW_PERMISSIONS) stringResource(R.string.scan_review_permissions)
                    else stringResource(R.string.level_with_score, stringResource(Localized.levelRes(r.result.level)), r.result.score),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (r.verdict == AppVerdict.REVIEW_PERMISSIONS) MaterialTheme.colorScheme.onSurfaceVariant
                    else riskFg(r.result.level)
                )
            }
        }
        Text(r.app.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            when (AppRiskScorer.installSource(r.app)) {
                InstallSource.STORE -> stringResource(R.string.scan_source_store, r.app.installer.orEmpty())
                InstallSource.OTHER_INSTALLER -> stringResource(R.string.scan_source_other, r.app.installer.orEmpty())
                InstallSource.UNKNOWN -> stringResource(R.string.scan_source_unknown)
                InstallSource.PREINSTALLED -> stringResource(R.string.scan_source_preinstalled)
            },
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (r.indicators.isNotEmpty()) {
            CardHeading(stringResource(R.string.scan_warning_signs))
            for (f in r.indicators) {
                val line = Localized.finding(resources(), f)
                FindingRow(
                    if (f.points > 0) stringResource(R.string.points_suffix, line, f.points) else line,
                    if (f.points > 0) accent else MaterialTheme.colorScheme.outline, small = true
                )
            }
        }
        if (r.exposure.isNotEmpty()) {
            CardHeading(stringResource(R.string.scan_what_access))
            for (e in r.exposure) {
                val line = Localized.exposure(resources(), e)
                FindingRow(if (e.points > 0) stringResource(R.string.points_suffix, line, e.points) else line, if (e.points > 0) accent else MaterialTheme.colorScheme.outline, small = true)
            }
        }
        Localized.identity(resources(), r)?.let {
            CardHeading(stringResource(R.string.scan_rbi_directory))
            FindingRow(it, MaterialTheme.colorScheme.outline, small = true)
        }
        if (r.result.score > 0 || r.verdict == AppVerdict.REVIEW_PERMISSIONS) {
            val context = LocalContext.current
            var failed by remember { mutableStateOf(false) }
            TextButton(onClick = {
                failed = !openFirstScreen(
                    context,
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", r.app.packageName, null))
                )
            }) { Text(stringResource(R.string.scan_review_app)) }
            if (failed) Text(stringResource(R.string.scan_review_failed), style = MaterialTheme.typography.bodySmall)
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
